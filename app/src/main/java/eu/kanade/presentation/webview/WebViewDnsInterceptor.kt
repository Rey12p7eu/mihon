package eu.kanade.presentation.webview

import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import eu.kanade.tachiyomi.network.EchTls
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import org.conscrypt.EchRejectedException
import tachiyomi.core.common.util.system.logcat
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.net.ssl.SSLHandshakeException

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
 * Main-frame redirects are handed back to WebView instead of being followed
 * silently, so the visible URL and the base for relative resources stay
 * correct and the redirect target is intercepted again on its own.
 *
 * When a GET request fails through the DNS-configured client we return an
 * error response instead of falling back to WebView networking, so a blocked
 * domain cannot silently leak back to the system DNS.
 */
object WebViewDnsInterceptor {

    /** Link target of the error page button; handled in shouldOverrideUrlLoading. */
    const val OPEN_IN_BROWSER_URL = "mirza-open-browser://open"

    private val STRIPPED_REQUEST_HEADERS = setOf(
        // OkHttp sets these itself.
        "host",
        "content-length",
        "connection",
        // Let OkHttp negotiate gzip so it can transparently decompress.
        "accept-encoding",
        // Cookies come from the shared AndroidCookieJar/CookieManager instead,
        // forwarding WebView's copy too would send them twice.
        "cookie",
        // Chromium client hints and the WebView marker would describe a
        // browser that is not the one actually sending this request.
        "x-requested-with",
    )

    private val STRIPPED_RESPONSE_HEADERS = setOf(
        // Hop-by-hop headers describe the OkHttp connection, not the
        // response WebView is about to read; forwarding them can make
        // Chromium close the load with ERR_CONNECTION_CLOSED.
        "transfer-encoding",
        "connection",
        "keep-alive",
        "proxy-connection",
        "te",
        "trailer",
        "upgrade",
        // The body is buffered and already decompressed by OkHttp, so the
        // original length and encoding no longer describe it.
        "content-length",
        "content-encoding",
        // Points at the origin's other endpoints; WebView must not wander
        // off to them outside the selected DNS.
        "alt-svc",
        // Already stored by AndroidCookieJar; a joined Set-Cookie header
        // would be invalid anyway.
        "set-cookie",
    )

    /**
     * @param initialHost host of the page the user asked to open.
     * @param currentPageHost host of the last page that finished loading, if any.
     * @param onCrossHostFailure called when a main-frame navigation to some
     * other host (typically an ad redirect) fails and is dropped so the page
     * being read stays put instead of being replaced by an error page.
     */
    fun intercept(
        client: OkHttpClient,
        request: WebResourceRequest,
        initialHost: String? = null,
        currentPageHost: String? = null,
        onCrossHostFailure: (String) -> Unit = {},
    ): WebResourceResponse? {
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
                        val lowerName = name.lowercase()
                        // sec-ch-ua, sec-ch-ua-mobile, sec-ch-ua-platform and
                        // any high-entropy variants Chromium may add later.
                        if (lowerName !in STRIPPED_REQUEST_HEADERS && !lowerName.startsWith("sec-ch-ua")) {
                            try {
                                header(name, value)
                            } catch (_: IllegalArgumentException) {
                                // Skip headers OkHttp rejects instead of failing the load.
                            }
                        }
                    }
                }
                .build()
            // The derived client shares the cookie jar, connection pool and
            // DNS configuration, so cookies set by a redirect response are
            // still stored even though WebView performs the navigation.
            val effectiveClient = if (request.isForMainFrame) {
                client.newBuilder()
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .build()
            } else {
                client
            }
            executeWithEchRetry(effectiveClient, okRequest, url.host).use { response ->
                // Buffer the whole body here: a raw stream that fails
                // mid-read surfaces in WebView as a bare
                // ERR_CONNECTION_CLOSED, while reading it now turns the
                // failure into the controlled error response below.
                val contentType = response.body.contentType()
                val bytes = response.body.bytes()
                val mimeType = contentType?.let { "${it.type}/${it.subtype}" }
                    ?: if (request.isForMainFrame) "text/html" else "application/octet-stream"
                val encoding = contentType?.charset()?.name() ?: "utf-8"
                val headers = response.headers
                    .groupBy({ it.first }, { it.second })
                    .filterKeys { it.lowercase() !in STRIPPED_RESPONSE_HEADERS }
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
                    ByteArrayInputStream(bytes),
                )
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "WebView DNS request failed for $url" }
            val host = url.host
            if (request.isForMainFrame && host != null && currentPageHost != null &&
                !host.equals(initialHost, ignoreCase = true) &&
                !host.equals(currentPageHost, ignoreCase = true)
            ) {
                // A navigation away from the page being read (ad redirects do
                // this constantly) failed. Answering with an error page would
                // destroy the page the user is on; 204 tells WebView to stay
                // where it is. Nothing falls back to the system DNS.
                onCrossHostFailure(host)
                WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    204,
                    "No Content",
                    emptyMap(),
                    ByteArrayInputStream(ByteArray(0)),
                )
            } else if (request.isForMainFrame) {
                mainFrameErrorResponse(url.toString(), e)
            } else {
                WebResourceResponse(
                    "text/plain",
                    "utf-8",
                    502,
                    "Bad Gateway",
                    emptyMap(),
                    ByteArrayInputStream("Gagal memuat lewat DNS pilihan.".toByteArray()),
                )
            }
        }
    }

    /**
     * The server rejected our ECH config (for example it rotated keys since
     * the DNS answer was cached). Mark the host so the retry, and later
     * connections for a while, go without ECH instead of failing outright.
     */
    private fun executeWithEchRetry(
        client: OkHttpClient,
        request: Request,
        host: String?,
    ): okhttp3.Response {
        return try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            // Only GETs are intercepted, so one retry is safe. Retry plain
            // when ECH was actually applied to this host and the failure
            // looks like the server refusing it: an explicit rejection
            // (possibly wrapped by OkHttp), a handshake failure, or the
            // connection simply being closed. Explicit rejections suppress
            // ECH for a while; vaguer failures only long enough for this
            // retry, so a filtered host is not left sending clear SNI.
            if (host == null || !EchTls.wasApplied(host)) throw e
            val rejected = generateSequence(e as Throwable) { it.cause }
                .any { it is EchRejectedException }
            when {
                rejected || e is SSLHandshakeException -> EchTls.markRejected(host)
                else -> EchTls.markRejected(host, ttlMs = 60_000L)
            }
            client.newCall(request).execute()
        }
    }

    private fun mainFrameErrorResponse(url: String, error: Exception): WebResourceResponse {
        val detail = listOfNotNull(error.javaClass.simpleName, error.message)
            .joinToString(": ")
        val html = """
            <!DOCTYPE html>
            <html lang="id">
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Koneksi ditutup</title>
            <style>
            body { font-family: sans-serif; margin: 24px; line-height: 1.5; }
            code { word-break: break-all; }
            .detail { color: #666; font-size: 0.85em; }
            .button { display: inline-block; margin: 12px 0; padding: 12px 20px;
              background: #1565c0; color: #fff; border-radius: 8px;
              text-decoration: none; font-weight: bold; }
            </style>
            </head>
            <body>
            <h1>Koneksi ditutup</h1>
            <p>Halaman ini gagal dimuat lewat DNS pilihan di aplikasi: koneksinya
            ditutup di tengah jalan. Kemungkinan jaringan atau ISP kamu memutus
            koneksi ke situs ini.</p>
            <p>Alamat: <code>${escapeHtml(url.take(200))}${if (url.length > 200) "…" else ""}</code></p>
            <p><a class="button" href="$OPEN_IN_BROWSER_URL">Buka di browser asli</a></p>
            <h2>Coba ini:</h2>
            <ul>
            <li>Ganti DNS di Pengaturan &gt; Lanjutan, lalu muat ulang halaman ini.</li>
            <li>Buka halaman ini di browser asli lewat menu di kanan atas.</li>
            <li>Aktifkan Private DNS di pengaturan Android.</li>
            </ul>
            <p>Catatan: formulir login dan kiriman POST tidak bisa dialihkan lewat
            DNS pilihan oleh Android, jadi bagian itu tetap memakai jaringan
            WebView sendiri. Halaman ini sengaja tidak dialihkan diam-diam ke
            DNS sistem.</p>
            <p class="detail">Detail teknis: ${escapeHtml(detail)}</p>
            </body>
            </html>
        """.trimIndent()
        return WebResourceResponse(
            "text/html",
            "utf-8",
            502,
            "Bad Gateway",
            emptyMap(),
            ByteArrayInputStream(html.toByteArray()),
        )
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
