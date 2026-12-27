package eu.kanade.tachiyomi.network

import android.content.Context
import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import kotlinx.coroutines.CoroutineScope
import mihon.core.metro.AppCoroutineScope
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Inject
@SingleIn(AppScope::class)
class NetworkHelper(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val context: Context,
    private val preferences: NetworkPreferences,
) {

    val cookieJar = AndroidCookieJar()

    private fun clientBuilder(): OkHttpClient.Builder = run {
        val builder = OkHttpClient.Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30.seconds)
            .readTimeout(30.seconds)
            .callTimeout(2.minutes)
            .cache(
                Cache(
                    directory = File(context.cacheDir, "network_cache"),
                    maxSize = 5L * 1024 * 1024, // 5 MiB
                ),
            )
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))

        if (preferences.verboseLogging.get()) {
            val httpLoggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.HEADERS
                if (preferences.redactSensitiveHeaders.get()) {
                    redactHeader("Authorization")
                    redactHeader("Auth")
                }
            }
            builder.addNetworkInterceptor(httpLoggingInterceptor)
        }

        when (preferences.dohProvider.get()) {
            PREF_DNS_GOOGLE -> builder.dohGoogle()
            PREF_DNS_CLOUDFLARE -> builder.dohCloudflare()
            PREF_DNS_ADGUARD -> builder.dohAdGuard()
            PREF_DNS_DNSWATCH -> builder.dohDNSWatch()
            PREF_DNS_QUAD9 -> builder.dohQuad9()
            PREF_DNS_DNSSB -> builder.dohDnsSb()
            PREF_DNS_CANADIAN_SHIELD -> builder.dohCanadianShield()
            PREF_DNS_TIAR -> builder.dohTiar()
            PREF_DNS_CUSTOM -> {
                // Invalid URL/IPs are ignored (system DNS) so a bad entry
                // can never break the app.
                val bootstrapIps = preferences.customDnsBootstrapIps.get()
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                builder.addCustomDns(preferences.customDnsUrl.get(), bootstrapIps)
                builder
            }
            PREF_DNS_ADGUARD_DNS -> builder.dohAdGuardDnsCom()
            PREF_DNS_CENSURFRIDNS_ANYCAST -> builder.dohCensurfridnsAnycast()
            PREF_DNS_CENSURFRIDNS_UNICAST -> builder.dohCensurfridnsUnicast()
            PREF_DNS_CONTROLD_HAGEZI_PRO -> builder.dohControlDHageziPro()
            PREF_DNS_CONTROLD_P2 -> builder.dohControlDP2()
            PREF_DNS_MULLVAD -> builder.dohMullvad()
            PREF_DNS_MULLVAD_ADBLOCK -> builder.dohMullvadAdblock()
            PREF_DNS_MULLVAD_BASE -> builder.dohMullvadBase()
            PREF_DNS_MULLVAD_EXTENDED -> builder.dohMullvadExtended()
            PREF_DNS_MULLVAD_FAMILY -> builder.dohMullvadFamily()
            PREF_DNS_MULLVAD_ALL -> builder.dohMullvadAll()
            PREF_DNS_ZFYSORA -> builder.dohZfysora()
            PREF_DNS_ANTIIKLAN -> builder.dohAntiIklan()
            else -> builder
        }
    }

    val client: OkHttpClient by lazy {
        clientBuilder()
            .addInterceptor(
                CloudflareInterceptor(context, cookieJar, scope, ::defaultUserAgentProvider),
            )
            .build()
    }

    /**
     * Whether a DNS-over-HTTPS provider is selected (and, for Custom, usable).
     * The in-app browser forces its requests through [webViewClient] only then.
     */
    val isDnsEnabled: Boolean
        get() = when (preferences.dohProvider.get()) {
            PREF_DNS_NONE -> false
            PREF_DNS_CUSTOM -> isValidCustomDnsUrl(preferences.customDnsUrl.get())
            in PREF_DNS_GOOGLE..PREF_DNS_ANTIIKLAN -> true
            else -> false
        }

    /**
     * Client for the in-app browser (WebView) requests. Same DNS-over-HTTPS
     * configuration as [client], but without the Cloudflare interceptor:
     * intercepting a WebView request must never spawn another WebView.
     */
    val webViewClient: OkHttpClient by lazy {
        val client = clientBuilder().build()
        // Android 17+ applies ECH itself through OkHttp; below that, add it
        // via standalone Conscrypt so the SNI is not visible to the network.
        if (Build.VERSION.SDK_INT < 37) client.withEch() else client
    }

    /**
     * @deprecated Since extension-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient get() = client

    fun defaultUserAgentProvider() = preferences.defaultUserAgent.get().trim()
}
