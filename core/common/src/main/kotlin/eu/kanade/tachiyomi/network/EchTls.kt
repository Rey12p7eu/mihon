package eu.kanade.tachiyomi.network

import logcat.LogPriority
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import org.conscrypt.Conscrypt
import org.conscrypt.DomainEncryptionMode
import org.conscrypt.NetworkSecurityPolicy
import org.conscrypt.metrics.CertificateTransparencyVerificationReason
import tachiyomi.core.common.util.system.logcat
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Encrypted Client Hello (ECH) for the in-app browser client on Android < 17.
 *
 * OkHttp 5.5 already fetches HTTPS DNS records through [DnsOverHttps] and
 * carries the ECH config on each route, but only its Android 17 socket
 * adapter applies it; the Conscrypt adapter drops it. So on older Android the
 * SNI stays in clear text and an ISP filtering by SNI can cut the connection
 * even though DNS is encrypted.
 *
 * This fills the gap with the standalone Conscrypt provider, scoped to this
 * one client (never installed globally): sockets come from Conscrypt, and
 * before the handshake we look the host's ECH config up through the same
 * DNS-over-HTTPS resolver the user picked and hand it to
 * [Conscrypt.setEchConfigList]. Hosts without an ECH config, lookup failures
 * and timeouts all fall back to a plain TLS handshake.
 *
 * Two Conscrypt details make this work at all:
 * - The standalone provider's default network security policy reports
 *   [DomainEncryptionMode.UNKNOWN], which disables ECH even when a config is
 *   set. Conscrypt reads the policy reflectively from the trust manager, so
 *   [EchTrustManager] exposes one that enables ECH only for hosts we hold a
 *   config for (which also avoids sending GREASE ECH everywhere else).
 * - Certificate verification still delegates to the platform trust manager,
 *   so the network security config and user CAs keep applying.
 */
object EchTls {

    /** Hosts whose ECH handshake was rejected; skip ECH for them for a while. */
    private val rejectedUntil = ConcurrentHashMap<String, Long>()

    /** Hosts we recently handed an ECH config to, so failures can be retried plain. */
    private val appliedAt = ConcurrentHashMap<String, Long>()

    fun markApplied(hostname: String) {
        appliedAt[hostname.lowercase()] = System.currentTimeMillis()
    }

    fun wasApplied(hostname: String): Boolean {
        val at = appliedAt[hostname.lowercase()] ?: return false
        return System.currentTimeMillis() - at < APPLIED_WINDOW_MS
    }

    fun markRejected(hostname: String, ttlMs: Long = REJECTED_TTL_MS) {
        rejectedUntil[hostname.lowercase()] = System.currentTimeMillis() + ttlMs
        logcat(LogPriority.WARN) { "ECH rejected for $hostname, retrying without ECH" }
    }

    internal fun isRejected(hostname: String): Boolean {
        val until = rejectedUntil[hostname.lowercase()] ?: return false
        if (System.currentTimeMillis() > until) {
            rejectedUntil.remove(hostname.lowercase())
            return false
        }
        return true
    }

    private const val REJECTED_TTL_MS = 10 * 60 * 1000L
    private const val APPLIED_WINDOW_MS = 60 * 1000L
}

/**
 * Returns a copy of this client whose TLS sockets use ECH when the selected
 * DNS-over-HTTPS resolver publishes a config for the host. Returns the client
 * unchanged when ECH cannot be set up, so this can never break browsing.
 */
fun OkHttpClient.withEch(): OkHttpClient {
    val doh = dns as? DnsOverHttps ?: return this
    return try {
        if (!Conscrypt.isAvailable()) return this
        val resolver = EchConfigResolver(doh)
        val trustManager = EchTrustManager(platformTrustManager(), EchPolicy(resolver))
        val context = SSLContext.getInstance("TLS", Conscrypt.newProvider())
        context.init(null, arrayOf(trustManager), null)
        val factory = EchSocketFactory(context.socketFactory, resolver)
        newBuilder()
            .sslSocketFactory(factory, trustManager)
            .build()
    } catch (e: Exception) {
        logcat(LogPriority.ERROR, e) { "ECH setup failed, continuing without ECH" }
        this
    }
}

private fun platformTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
}

/**
 * Looks up ECH configs through the user's DNS-over-HTTPS resolver. OkHttp has
 * normally just resolved the same host (including its HTTPS record) to pick a
 * route, so this usually hits the resolver's cache; results are cached here
 * too, and any failure simply means "no ECH for this connection".
 */
private class EchConfigResolver(private val dns: Dns) {

    private data class Entry(val config: ByteArray?, val expiresAt: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    fun peek(hostname: String): ByteArray? = cache[hostname.lowercase()]
        ?.takeIf { System.currentTimeMillis() < it.expiresAt }
        ?.config

    fun lookup(hostname: String, port: Int): ByteArray? {
        val host = hostname.lowercase()
        cache[host]?.let { entry ->
            if (System.currentTimeMillis() < entry.expiresAt) return entry.config
        }
        val config = query(hostname, port)
        val ttl = if (config != null) POSITIVE_TTL_MS else NEGATIVE_TTL_MS
        cache[host] = Entry(config, System.currentTimeMillis() + ttl)
        return config
    }

    private fun query(hostname: String, port: Int): ByteArray? {
        val latch = CountDownLatch(1)
        var config: ByteArray? = null
        val call = try {
            dns.newCall(Dns.Request(hostname, port))
        } catch (e: Exception) {
            return null
        }
        call.enqueue(
            object : Dns.Callback {
                override fun onRecords(call: Dns.Call, last: Boolean, records: List<Dns.Record>) {
                    records.filterIsInstance<Dns.Record.ServiceMetadata>()
                        .firstNotNullOfOrNull { it.echConfigList }
                        ?.let { config = it.toByteArray() }
                    if (last) latch.countDown()
                }

                override fun onFailure(call: Dns.Call, e: IOException) {
                    latch.countDown()
                }
            },
        )
        if (!latch.await(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
            call.cancel()
            logcat(LogPriority.WARN) { "ECH config lookup timed out for $hostname" }
            return null
        }
        return config
    }

    private companion object {
        const val LOOKUP_TIMEOUT_MS = 4_000L
        const val POSITIVE_TTL_MS = 5 * 60 * 1000L
        const val NEGATIVE_TTL_MS = 60 * 1000L
    }
}

/**
 * Socket factory that applies the host's ECH config before the handshake.
 * OkHttp creates the TLS socket with the real hostname, which is exactly the
 * moment the config has to be set.
 */
private class EchSocketFactory(
    private val delegate: SSLSocketFactory,
    private val resolver: EchConfigResolver,
) : SSLSocketFactory() {

    override fun createSocket(socket: Socket?, host: String?, port: Int, autoClose: Boolean): Socket {
        val sslSocket = delegate.createSocket(socket, host, port, autoClose) as SSLSocket
        if (host != null && !isIpLiteral(host) && !EchTls.isRejected(host)) {
            try {
                resolver.lookup(host, port)?.let { config ->
                    Conscrypt.setEchConfigList(sslSocket, config)
                    EchTls.markApplied(host)
                    logcat(LogPriority.DEBUG) { "ECH config applied for $host" }
                }
            } catch (e: Exception) {
                // A bad config must not break the connection; plain TLS it is.
                logcat(LogPriority.WARN, e) { "Applying ECH config failed for $host" }
            }
        }
        return sslSocket
    }

    override fun createSocket(host: String?, port: Int): Socket = delegate.createSocket(host, port)

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket = delegate.createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress?, port: Int): Socket =
        delegate.createSocket(host, port)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = delegate.createSocket(address, port, localAddress, localPort)

    override fun createSocket(): Socket = delegate.createSocket()

    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') || host.all { it.isDigit() || it == '.' }
}

/**
 * Delegates verification to the platform trust manager and additionally
 * exposes the network security policy Conscrypt looks for reflectively.
 * The method name is part of that contract, so it is kept in
 * proguard-rules.pro.
 */
private class EchTrustManager(
    private val delegate: X509TrustManager,
    private val policy: NetworkSecurityPolicy,
) : X509ExtendedTrustManager() {

    private val extended = delegate as? X509ExtendedTrustManager

    // Read reflectively by Conscrypt's SSLParametersImpl; do not rename.
    @Suppress("unused")
    fun getNetworkSecurityPolicy(): NetworkSecurityPolicy = policy

    /**
     * Lets OkHttp's Android certificate chain cleaner keep using the platform
     * trust manager's host-aware check (network security config, pinning).
     */
    @Suppress("unused")
    @Throws(CertificateException::class)
    fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, hostname: String) {
        val method = try {
            delegate.javaClass.getMethod(
                "checkServerTrusted",
                Array<X509Certificate>::class.java,
                String::class.java,
                String::class.java,
            )
        } catch (e: NoSuchMethodException) {
            null
        }
        if (method == null) {
            delegate.checkServerTrusted(chain, authType)
        } else {
            try {
                method.invoke(delegate, chain, authType, hostname)
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException as? CertificateException
                    ?: CertificateException(e.targetException)
            }
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
        delegate.checkClientTrusted(chain, authType)

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) =
        delegate.checkServerTrusted(chain, authType)

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) {
        extended?.checkClientTrusted(chain, authType, socket)
            ?: delegate.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, socket: Socket) {
        extended?.checkServerTrusted(chain, authType, socket)
            ?: delegate.checkServerTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) {
        extended?.checkClientTrusted(chain, authType, engine)
            ?: delegate.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String, engine: SSLEngine) {
        extended?.checkServerTrusted(chain, authType, engine)
            ?: delegate.checkServerTrusted(chain, authType)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
}

private class EchPolicy(private val resolver: EchConfigResolver) : NetworkSecurityPolicy {
    override fun isCertificateTransparencyVerificationRequired(hostname: String?): Boolean = false

    override fun getCertificateTransparencyVerificationReason(
        hostname: String?,
    ): CertificateTransparencyVerificationReason = CertificateTransparencyVerificationReason.UNKNOWN

    override fun getDomainEncryptionMode(hostname: String?): DomainEncryptionMode =
        // ENABLED is what lets a config set on the socket take effect, but
        // enabling it unconditionally would also send GREASE ECH to hosts
        // without a config. The socket factory resolves and caches the
        // config before the handshake, so peek() knows by then.
        if (hostname != null && resolver.peek(hostname) != null) {
            DomainEncryptionMode.ENABLED
        } else {
            DomainEncryptionMode.DISABLED
        }
}
