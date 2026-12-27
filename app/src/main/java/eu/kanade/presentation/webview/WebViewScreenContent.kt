package eu.kanade.presentation.webview

import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.kevinnzou.web.AccompanistWebChromeClient
import com.kevinnzou.web.AccompanistWebViewClient
import com.kevinnzou.web.LoadingState
import com.kevinnzou.web.WebContent
import com.kevinnzou.web.WebView
import com.kevinnzou.web.WebViewNavigator
import com.kevinnzou.web.WebViewState
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.WarningBanner
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.getHtml
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.setUserAgent
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBack
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.TabClose
import org.json.JSONArray
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import java.io.IOException
import java.util.UUID

class WebViewWindow(webContent: WebContent, val navigator: WebViewNavigator) {
    var state by mutableStateOf(WebViewState(webContent))
    var popupMessage: Message? = null
        private set
    var webView: WebView? = null

    constructor(popupMessage: Message, navigator: WebViewNavigator) : this(WebContent.NavigatorOnly, navigator) {
        this.popupMessage = popupMessage
    }
}

@Composable
fun WebViewScreenContent(
    onNavigateUp: () -> Unit,
    initialTitle: String?,
    url: String,
    defaultUserAgentProvider: () -> String,
    onShare: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onClearCookies: (String) -> Unit,
    headers: Map<String, String> = emptyMap(),
    onUrlChange: (String) -> Unit = {},
) {
    val coroutineScope = rememberCoroutineScope()

    val windowStack = remember {
        mutableStateListOf(
            WebViewWindow(
                WebContent.Url(url = url, additionalHttpHeaders = headers),
                WebViewNavigator(coroutineScope),
            ),
        )
    }

    val currentWindow = windowStack.last()
    val navigator = currentWindow.navigator

    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var currentUrl by remember { mutableStateOf(url) }
    // Last page that actually finished loading; a failed navigation away
    // from it (ad redirect) must not replace it with an error page.
    var lastGoodUrl by remember { mutableStateOf<String?>(null) }
    var lastBlockedToastAt by remember { mutableStateOf(0L) }
    var showCloudflareHelp by remember { mutableStateOf(false) }
    var isActive by remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        onDispose { isActive = false }
    }

    val headersHost = remember { url.toUri().host }

    val context = LocalContext.current
    val networkHelper = remember { context.appGraph.networkHelper }

    // Captured only inside the injected script's closure, so other
    // frames/scripts cannot call the form bridge.
    val formBridgeToken = remember { UUID.randomUUID().toString() }
    // URL of the error page we loaded ourselves; its own load must not be
    // treated as another failure.
    var showingErrorForUrl by remember { mutableStateOf<String?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    fun loadMainFrameErrorPage(view: WebView, failingUrl: String, detail: String) {
        showingErrorForUrl = failingUrl
        currentUrl = failingUrl
        onUrlChange(failingUrl)
        view.loadDataWithBaseURL(
            failingUrl,
            WebViewDnsInterceptor.mainFrameErrorHtml(failingUrl, IOException(detail)),
            "text/html",
            "utf-8",
            failingUrl,
        )
    }

    // Replays same-origin main-frame form POSTs (login submits) through the
    // DNS/ECH client. shouldInterceptRequest never sees POST bodies, so
    // without this the submit uses WebView's own networking with clear SNI.
    // Field values are never logged.
    val formBridge = remember {
        object {
            @JavascriptInterface
            fun postForm(token: String, action: String, enctype: String, fieldsJson: String): Boolean {
                if (!networkHelper.isDnsEnabled) return false
                if (token.isEmpty() || token != formBridgeToken) return false
                val actionUri = action.toUri()
                if (actionUri.scheme != "http" && actionUri.scheme != "https") return false
                // Same-origin only: cross-origin posts (payments etc.) keep
                // WebView's own handling, and a stray frame cannot make the
                // app POST with the user's cookies to another site.
                val pageHost = currentUrl.toUri().host ?: return false
                if (!actionUri.host.equals(pageHost, ignoreCase = true)) return false
                if (fieldsJson.length > 1_000_000) return false
                val fields = try {
                    val array = JSONArray(fieldsJson)
                    List(array.length()) { i ->
                        val pair = array.getJSONArray(i)
                        pair.getString(0) to pair.getString(1)
                    }
                } catch (_: Exception) {
                    return false
                }
                val webView = activeWebView ?: return false
                val userAgent = webView.settings.userAgentString
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            WebViewDnsInterceptor.executeFormPost(
                                networkHelper.webViewClient,
                                action,
                                enctype,
                                fields,
                                userAgent,
                            )
                        }
                        showingErrorForUrl = null
                        currentUrl = result.finalUrl
                        onUrlChange(result.finalUrl)
                        webView.loadDataWithBaseURL(
                            result.finalUrl,
                            String(result.body, charset(result.encoding)),
                            result.mimeType,
                            result.encoding,
                            result.finalUrl,
                        )
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "WebView form POST failed for $action" }
                        loadMainFrameErrorPage(
                            webView,
                            action,
                            listOfNotNull(e.javaClass.simpleName, e.message).joinToString(": "),
                        )
                    }
                }
                return true
            }
        }
    }

    val webClient = remember {
        object : AccompanistWebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                url?.let {
                    currentUrl = it
                    onUrlChange(it)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    if (url != showingErrorForUrl) {
                        lastGoodUrl = url
                    }
                    if (networkHelper.isDnsEnabled && url != showingErrorForUrl) {
                        // Capture same-origin POST form submits so they can
                        // be replayed through the DNS/ECH client. Runs in
                        // the bubble phase: if the site's own handler
                        // already prevented the submit (AJAX login), we
                        // leave it alone. File uploads are not replayed.
                        view.evaluateJavascript(
                            """
                            (function() {
                              var token = '$formBridgeToken';
                              if (window.__mirzaDnsFormHook) return;
                              window.__mirzaDnsFormHook = true;
                              document.addEventListener('submit', function(event) {
                                if (event.defaultPrevented) return;
                                var form = event.target;
                                if (!form || form.method.toLowerCase() !== 'post') return;
                                if (form.target && form.target !== '_self') return;
                                var action;
                                try { action = new URL(form.action || location.href, location.href); }
                                catch (e) { return; }
                                if (action.origin !== location.origin) return;
                                var fields = [];
                                var data = new FormData(form);
                                var hasFile = false;
                                data.forEach(function(value, name) {
                                  if (typeof value !== 'string') { hasFile = true; return; }
                                  fields.push([name, value]);
                                });
                                if (hasFile) return;
                                if (event.submitter && event.submitter.name) {
                                  fields.push([event.submitter.name, event.submitter.value || '']);
                                }
                                var accepted = false;
                                try {
                                  accepted = MirzaDnsBridge.postForm(
                                    token, action.href, form.enctype || '', JSON.stringify(fields));
                                } catch (e) { accepted = false; }
                                if (accepted) { event.preventDefault(); }
                              }, false);
                            })();
                            """.trimIndent(),
                            null,
                        )
                    }
                }
                scope.launch {
                    val html = view.getHtml()
                    showCloudflareHelp = "window._cf_chl_opt" in html || "Ray ID is" in html
                }
            }

            override fun doUpdateVisitedHistory(
                view: WebView,
                url: String?,
                isReload: Boolean,
            ) {
                super.doUpdateVisitedHistory(view, url, isReload)
                url?.let {
                    currentUrl = it
                    onUrlChange(it)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false

                // Ignore intents urls
                if (url.startsWith("intent://")) return true

                // Button on the DNS error page: open the page that failed
                // (kept in currentUrl, never taken from the link itself) in
                // the real browser, whose ECH may get past an SNI filter.
                if (url == WebViewDnsInterceptor.OPEN_IN_BROWSER_URL) {
                    if (currentUrl.startsWith("http://") || currentUrl.startsWith("https://")) {
                        onOpenInBrowser(currentUrl)
                    }
                    return true
                }

                // Only send source headers to the source itself
                if (!request.url.host.equals(headersHost, ignoreCase = true)) return false

                // Only open valid web urls
                if (url.startsWith("http") || url.startsWith("https")) {
                    if (url != view?.url) {
                        view?.loadUrl(url, headers)
                        return true
                    }
                }

                return false
            }

            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                // Force the in-app browser through the DNS provider selected
                // in Settings; WebView would otherwise use the system DNS.
                if (networkHelper.isDnsEnabled) {
                    WebViewDnsInterceptor.intercept(
                        networkHelper.webViewClient,
                        request,
                        initialHost = headersHost,
                        currentPageHost = lastGoodUrl?.toUri()?.host,
                        onCrossHostFailure = { host ->
                            // Called off the UI thread; restore the visible
                            // URL and tell the user, throttled so ad scripts
                            // retrying in a loop cannot spam toasts.
                            Handler(Looper.getMainLooper()).post {
                                lastGoodUrl?.let {
                                    currentUrl = it
                                    onUrlChange(it)
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastBlockedToastAt > 10_000L) {
                                    lastBlockedToastAt = now
                                    context.toast(
                                        "Navigasi ke $host gagal, tetap di halaman ini",
                                        Toast.LENGTH_LONG,
                                    )
                                }
                            }
                        },
                    )?.let { return it }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                super.onReceivedError(view, request, error)
                if (request == null || error == null) return
                // Failures in WebView's own networking (POST submits and
                // anything intercept cannot see) used to surface as a bare
                // Chromium "Webpage not available" page. Replace it with
                // our Indonesian error page, except for a failed navigation
                // away from the page being read (ad redirect), which goes
                // back instead of destroying that page.
                if (!request.isForMainFrame) return
                val failingUrl = request.url.toString()
                if (failingUrl == showingErrorForUrl) return
                val failingHost = request.url.host
                val lastGood = lastGoodUrl
                if (lastGood != null && failingHost != null &&
                    !failingHost.equals(headersHost, ignoreCase = true) &&
                    !failingHost.equals(lastGood.toUri().host, ignoreCase = true)
                ) {
                    if (view.canGoBack()) {
                        view.goBack()
                    } else {
                        view.loadUrl(lastGood)
                    }
                    val now = System.currentTimeMillis()
                    if (now - lastBlockedToastAt > 10_000L) {
                        lastBlockedToastAt = now
                        context.toast(
                            "Navigasi ke $failingHost gagal, tetap di halaman ini",
                            Toast.LENGTH_LONG,
                        )
                    }
                    return
                }
                loadMainFrameErrorPage(
                    view,
                    failingUrl,
                    "${error.errorCode}: ${error.description}",
                )
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Not handling it kills the app along with the page
                logcat(LogPriority.ERROR) {
                    "WebView renderer gone: crashed=${detail.didCrash()}, " +
                        "priority=${detail.rendererPriorityAtExit()}, url=$currentUrl"
                }
                view.context.toast(MR.strings.information_webview_crashed, Toast.LENGTH_LONG)
                onNavigateUp()
                return true
            }
        }
    }

    val webChromeClient = remember {
        object : AccompanistWebChromeClient() {
            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message,
            ): Boolean {
                // if it wasn't initiated by a user gesture, we should ignore it like a normal browser would
                if (isUserGesture) {
                    windowStack.add(WebViewWindow(resultMsg, WebViewNavigator(coroutineScope)))
                    return true
                }
                return false
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                if (!isActive) {
                    result.confirm()
                    return true
                }
                return super.onJsAlert(view, url, message, result)
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                if (!isActive) {
                    result.cancel()
                    return true
                }
                return super.onJsConfirm(view, url, message, result)
            }

            override fun onJsPrompt(
                view: WebView,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult,
            ): Boolean {
                if (!isActive) {
                    result.cancel()
                    return true
                }
                return super.onJsPrompt(view, url, message, defaultValue, result)
            }
        }
    }

    fun initializePopup(webView: WebView, message: Message): WebView {
        val transport = message.obj as WebView.WebViewTransport
        transport.webView = webView
        message.sendToTarget()
        return webView
    }

    val popState = remember<() -> Unit> {
        {
            if (windowStack.size == 1) {
                onNavigateUp()
            } else {
                windowStack.removeAt(windowStack.lastIndex)
            }
        }
    }

    BackHandler(windowStack.size > 1, popState)

    Scaffold(
        topBar = {
            Box {
                Column {
                    AppBar(
                        title = currentWindow.state.pageTitle ?: initialTitle,
                        subtitle = currentUrl,
                        navigateUp = onNavigateUp,
                        navigationIcon = MaterialSymbols.Rounded.Close,
                        actions = {
                            AppBarActions(
                                listOf(
                                    AppBar.Action(
                                        title = stringResource(MR.strings.action_webview_back),
                                        icon = MaterialSymbols.AutoMirroredRounded.ArrowBack,
                                        onClick = {
                                            if (navigator.canGoBack) {
                                                navigator.navigateBack()
                                            }
                                        },
                                        enabled = navigator.canGoBack,
                                    ),
                                    AppBar.Action(
                                        title = stringResource(MR.strings.action_webview_forward),
                                        icon = MaterialSymbols.AutoMirroredRounded.ArrowForward,
                                        onClick = {
                                            if (navigator.canGoForward) {
                                                navigator.navigateForward()
                                            }
                                        },
                                        enabled = navigator.canGoForward,
                                    ),
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.action_webview_refresh),
                                        onClick = { navigator.reload() },
                                    ),
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.action_share),
                                        onClick = { onShare(currentUrl) },
                                    ),
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.action_open_in_browser),
                                        onClick = { onOpenInBrowser(currentUrl) },
                                    ),
                                    AppBar.OverflowAction(
                                        title = stringResource(MR.strings.pref_clear_cookies),
                                        onClick = { onClearCookies(currentUrl) },
                                    ),
                                ).toMutableList().apply {
                                    if (windowStack.size > 1) {
                                        add(
                                            0,
                                            AppBar.Action(
                                                title = stringResource(MR.strings.action_webview_close_tab),
                                                icon = MaterialSymbols.Rounded.TabClose,
                                                onClick = popState,
                                            ),
                                        )
                                    }
                                },
                            )
                        },
                    )

                    if (showCloudflareHelp) {
                        Surface(
                            modifier = Modifier.padding(8.dp),
                        ) {
                            WarningBanner(
                                textRes = MR.strings.information_cloudflare_help,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        uriHandler.openUri(
                                            "https://mihon.app/docs/guides/troubleshooting/#cloudflare",
                                        )
                                    },
                            )
                        }
                    }
                }
                when (val loadingState = currentWindow.state.loadingState) {
                    is LoadingState.Initializing -> LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                    )
                    is LoadingState.Loading -> LinearProgressIndicator(
                        progress = { loadingState.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                    )
                    else -> {}
                }
            }
        },
    ) { contentPadding ->
        // We need to key the WebView composable to the window object since simply updating the WebView composable will
        // not cause it to re-invoke the WebView factory and render the new current window's WebView. This lets us
        // completely reset the WebView composable when the current window switches.
        key(currentWindow) {
            WebView(
                state = currentWindow.state,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                navigator = navigator,
                onCreated = { webView ->
                    webView.setDefaultSettings()
                    activeWebView = webView
                    webView.addJavascriptInterface(formBridge, "MirzaDnsBridge")

                    // Debug mode (chrome://inspect/#devices)
                    if (BuildConfig.DEBUG &&
                        0 != webView.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE
                    ) {
                        WebView.setWebContentsDebuggingEnabled(true)
                    }

                    // Header names keep the source's case, e.g. "User-Agent"
                    val userAgent = headers.entries
                        .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                        ?.value
                    webView.setUserAgent(userAgent ?: defaultUserAgentProvider())
                },
                onDispose = { webView ->
                    val window = windowStack.find { it.webView == webView }
                    if (window == null) {
                        // If we couldn't find any window on the stack that owns this WebView, it means that we can
                        // safely dispose of it because the window containing it has been closed.
                        webView.destroy()
                    } else {
                        // The composable is being disposed but the WebView object is not.
                        // When the WebView element is recomposed, we will want the WebView to resume from its state
                        // before it was unmounted, we won't want it to reset back to its original target.
                        window.state.content = WebContent.NavigatorOnly
                    }
                },
                client = webClient,
                chromeClient = webChromeClient,
                factory = { context ->
                    currentWindow.webView
                        ?: WebView(context).also { webView ->
                            currentWindow.webView = webView
                            currentWindow.popupMessage?.let {
                                val _ = initializePopup(webView, it)
                            }
                        }
                },
            )
        }
    }
}
