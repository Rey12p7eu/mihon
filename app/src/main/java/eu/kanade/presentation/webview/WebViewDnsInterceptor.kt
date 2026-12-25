package eu.kanade.presentation.webview

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import tachiyomi.core.common.util.system.logcat
import java.io.ByteArrayInputStream

/**
 * Forces in-app browser (WebView) requests through the app's OkHttp client so
 * they use the DNS-over-HTTPS provider selected in Settings, instead of the
 * system DNS WebView would otherwise use on its own.
 *
 * Android's WebView does not expose its DNS resolver, so the only way to
 * control it is intercepting requests in
 * [android.webkit.WebViewClient.shouldInterceptRequest] and fetching them
 * ourselves. Known limits of that API, which therefore still use WebView's
 * own networking:
 * - Non-GET requests: the request body is not exposed, so POST etc. cannot
 *   be replayed through OkHttp.
 * - WebSocket (ws/wss) connections are never intercepted.
 * - Service worker fetches may bypass interception on some WebView versions.
 *
 * When a GET request fails through the DNS-configured client we return an
 * error response instead of falling back to WebView networking, so a blocked
 * domain cannot silently leak back to the system DNS.
 */
object WebViewDnsInterceptor {

    private val STRIPPED_HEADERS = setOf(
        // OkHttp sets these itself.
        "host",
        "content-length",
        "connection",
        // Let OkHttp negotiate gzip so it can transparently decompress.
        "accept-encoding",
        // Cookies come from the shared AndroidCookieJar/CookieManager instead,
        // forwarding WebView's copy too would send them twice.
        "cookie",
    )

    fun intercept(client: OkHttpClient, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.scheme != "http" && url.scheme != "https") return null
        if (!request.method.equals("GET", ignoreCase = true)) return null

        return try {
            // Building the request can throw for URLs OkHttp rejects; it must
            // stay inside the try so a bad URL can never crash the app.
            val okRequest = Request.Builder()
                .url(url.toString())
                .apply {
                    request.requestHeaders.forEach { (name, value) ->
                        if (name.lowercase() !in STRIPPED_HEADERS) {
                            try {
                                header(name, value)
                            } catch (_: IllegalArgumentException) {
                                // Skip headers OkHttp rejects instead of failing the load.
                            }
                        }
                    }
                }
                .build()
            val response = client.newCall(okRequest).execute()
            val body = response.body
            val contentType = body.contentType()
            val mimeType = contentType?.let { "${it.type}/${it.subtype}" }
                ?: if (request.isForMainFrame) "text/html" else "application/octet-stream"
            val encoding = contentType?.charset()?.name() ?: "utf-8"
            val headers = response.headers
                .groupBy({ it.first }, { it.second })
                // Already stored by AndroidCookieJar; a joined Set-Cookie
                // header would be invalid anyway.
                .filterKeys { !it.equals("Set-Cookie", ignoreCase = true) }
                .mapValues { (_, values) -> values.joinToString(", ") }
            val reason = response.message
                .filter { it.code in 32..126 }
                .ifBlank { "HTTP ${response.code}" }
            WebResourceResponse(
                mimeType,
                encoding,
                response.code,
                reason,
                headers,
                body.byteStream(),
            )
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "WebView DNS request failed for $url" }
            WebResourceResponse(
                "text/plain",
                "utf-8",
                502,
                "Bad Gateway",
                emptyMap(),
                ByteArrayInputStream(
                    "Request failed through the selected DNS provider: ${e.message}"
                        .toByteArray(),
                ),
            )
        }
    }
}
