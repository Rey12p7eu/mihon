package eu.kanade.tachiyomi.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress

/**
 * DNS-over-HTTPS providers, ported from Mirza Stream (CloudStream fork) so both
 * apps offer the exact same DNS list. Values match Mirza Stream's `dns_key`:
 * 0 = none/system DNS, 10 = custom DoH server entered by the user.
 *
 * Based on https://github.com/square/okhttp/blob/ef5d0c83f7bbd3a0c0534e7ca23cbc4ee7550f3b/okhttp-dnsoverhttps/src/test/java/okhttp3/dnsoverhttps/DohProviders.java
 */

const val PREF_DNS_NONE = 0
const val PREF_DNS_GOOGLE = 1
const val PREF_DNS_CLOUDFLARE = 2
const val PREF_DNS_ADGUARD = 4
const val PREF_DNS_DNSWATCH = 5
const val PREF_DNS_QUAD9 = 6
const val PREF_DNS_DNSSB = 7
const val PREF_DNS_CANADIAN_SHIELD = 8
const val PREF_DNS_TIAR = 9
const val PREF_DNS_CUSTOM = 10
const val PREF_DNS_ADGUARD_DNS = 11
const val PREF_DNS_CENSURFRIDNS_ANYCAST = 12
const val PREF_DNS_CENSURFRIDNS_UNICAST = 13
const val PREF_DNS_CONTROLD_HAGEZI_PRO = 14
const val PREF_DNS_CONTROLD_P2 = 15
const val PREF_DNS_MULLVAD = 16
const val PREF_DNS_MULLVAD_ADBLOCK = 17
const val PREF_DNS_MULLVAD_BASE = 18
const val PREF_DNS_MULLVAD_EXTENDED = 19
const val PREF_DNS_MULLVAD_FAMILY = 20
const val PREF_DNS_MULLVAD_ALL = 21
const val PREF_DNS_ZFYSORA = 22
const val PREF_DNS_ANTIIKLAN = 23

fun OkHttpClient.Builder.addGenericDns(url: String, ips: List<String>) = dns(
    DnsOverHttps
        .Builder()
        .client(build())
        .url(url.toHttpUrl())
        .bootstrapDnsHosts(
            ips.map { InetAddress.getByName(it) },
        )
        .build(),
)

/**
 * Apply a user supplied DoH server. Returns false (and leaves the builder
 * untouched, so the client falls back to system DNS) when the URL or any
 * bootstrap IP is invalid, instead of crashing the app.
 */
fun OkHttpClient.Builder.addCustomDns(url: String, ips: List<String>): Boolean {
    val httpUrl = url.trim().toHttpUrlOrNull() ?: return false
    val hosts = try {
        ips.map { InetAddress.getByName(it) }
    } catch (e: Exception) {
        return false
    }
    return try {
        dns(
            DnsOverHttps
                .Builder()
                .client(build())
                .url(httpUrl)
                .bootstrapDnsHosts(hosts)
                .build(),
        )
        true
    } catch (e: Exception) {
        false
    }
}

/** Whether [url] is a usable custom DoH URL (used to decide if DNS is active). */
fun isValidCustomDnsUrl(url: String): Boolean = url.trim().toHttpUrlOrNull() != null

fun OkHttpClient.Builder.dohGoogle() = addGenericDns(
    "https://dns.google/dns-query",
    listOf("8.8.4.4", "8.8.8.8"),
)

fun OkHttpClient.Builder.dohCloudflare() = addGenericDns(
    "https://cloudflare-dns.com/dns-query",
    listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"),
)

fun OkHttpClient.Builder.dohAdGuard() = addGenericDns(
    "https://dns.adguard.com/dns-query",
    listOf("94.140.14.140", "94.140.14.141"),
)

fun OkHttpClient.Builder.dohDNSWatch() = addGenericDns(
    "https://resolver2.dns.watch/dns-query",
    listOf("84.200.69.80", "84.200.70.40"),
)

fun OkHttpClient.Builder.dohQuad9() = addGenericDns(
    "https://dns.quad9.net/dns-query",
    listOf("9.9.9.9", "149.112.112.112"),
)

fun OkHttpClient.Builder.dohDnsSb() = addGenericDns(
    "https://doh.dns.sb/dns-query",
    listOf("185.222.222.222", "45.11.45.11"),
)

fun OkHttpClient.Builder.dohCanadianShield() = addGenericDns(
    "https://private.canadianshield.cira.ca/dns-query",
    listOf("149.112.121.10", "149.112.122.10"),
)

fun OkHttpClient.Builder.dohTiar() = addGenericDns(
    "https://doh.tiar.app/dns-query",
    listOf("174.138.29.175"),
)

fun OkHttpClient.Builder.dohAdGuardDnsCom() = addGenericDns(
    "https://dns.adguard-dns.com/dns-query",
    listOf("94.140.14.14", "94.140.15.15"),
)

fun OkHttpClient.Builder.dohCensurfridnsAnycast() = addGenericDns(
    "https://anycast.censurfridns.dk/dns-query",
    listOf("91.239.100.100"),
)

fun OkHttpClient.Builder.dohCensurfridnsUnicast() = addGenericDns(
    "https://unicast.censurfridns.dk/dns-query",
    listOf("89.233.43.71"),
)

fun OkHttpClient.Builder.dohControlDHageziPro() = addGenericDns(
    "https://x-hagezi-pro.freedns.controld.com/dns-query",
    listOf("76.76.2.11"),
)

fun OkHttpClient.Builder.dohControlDP2() = addGenericDns(
    "https://p2.freedns.controld.com/dns-query",
    listOf("76.76.2.11"),
)

fun OkHttpClient.Builder.dohMullvad() = addGenericDns(
    "https://dns.mullvad.net/dns-query",
    listOf("194.242.2.2"),
)

fun OkHttpClient.Builder.dohMullvadAdblock() = addGenericDns(
    "https://adblock.dns.mullvad.net/dns-query",
    listOf("194.242.2.3"),
)

fun OkHttpClient.Builder.dohMullvadBase() = addGenericDns(
    "https://base.dns.mullvad.net/dns-query",
    listOf("194.242.2.4"),
)

fun OkHttpClient.Builder.dohMullvadExtended() = addGenericDns(
    "https://extended.dns.mullvad.net/dns-query",
    listOf("194.242.2.5"),
)

fun OkHttpClient.Builder.dohMullvadFamily() = addGenericDns(
    "https://family.dns.mullvad.net/dns-query",
    listOf("194.242.2.6"),
)

fun OkHttpClient.Builder.dohMullvadAll() = addGenericDns(
    "https://all.dns.mullvad.net/dns-query",
    listOf("194.242.2.9"),
)

fun OkHttpClient.Builder.dohZfysora() = addGenericDns(
    "https://dns.zfysora.com/dns-query",
    listOf("43.133.141.206"),
)

fun OkHttpClient.Builder.dohAntiIklan() = addGenericDns(
    "https://nama.antiiklan.netaver.my.id/dns-query",
    listOf("3.107.222.56"),
)
