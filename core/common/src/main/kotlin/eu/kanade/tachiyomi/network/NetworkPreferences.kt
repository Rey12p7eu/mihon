package eu.kanade.tachiyomi.network

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.system.WebViewUtil
import mihon.core.metro.IsDebugBuild
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class NetworkPreferences(
    preferenceStore: PreferenceStore,
    @IsDebugBuild isDebugBuild: Boolean,
) {

    val redactSensitiveHeaders: Preference<Boolean> = preferenceStore.getBoolean(
        "redact_sensitive_headers",
        true,
    )

    val verboseLogging: Preference<Boolean> = preferenceStore.getBoolean(
        "verbose_logging",
        isDebugBuild,
    )

    // Values match Mirza Stream's dns_key (see DohProviders.kt); 0 = system DNS.
    val dohProvider: Preference<Int> = preferenceStore.getInt("doh_provider", PREF_DNS_NONE)

    // Only used when dohProvider == PREF_DNS_CUSTOM.
    val customDnsUrl: Preference<String> = preferenceStore.getString("custom_dns_url", "")

    // Comma-separated bootstrap IPs used to reach the custom DoH server. Optional.
    val customDnsBootstrapIps: Preference<String> = preferenceStore.getString(
        "custom_dns_bootstrap_ips",
        "",
    )

    val defaultUserAgent: Preference<String> = preferenceStore.getString(
        "default_user_agent",
        WebViewUtil.getDefaultUserAgent(),
    )
}
