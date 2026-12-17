package org.ooni.probe.domain.push

import org.ooni.probe.shared.Platform

/**
 * Builds the push topics this installation subscribes to.
 *
 * The sender targets messages with topic conditions, for example
 * `'cc_IR' in topics && 'lang_fa' in topics`.
 *
 * - `all`: every installation with push notifications enabled
 * - `platform_<name>`: `platform_android`, `platform_ios`
 * - `cc_<CC>`: ISO 3166-1 alpha-2 country of the last measured network, upper case
 * - `lang_<lang>`: primary language subtag of the app language, lower case
 */
object PushTopics {
    const val ALL = "all"

    fun build(
        platform: Platform,
        countryCode: String?,
        languageTag: String?,
    ): Set<String> =
        buildSet {
            add(ALL)
            platformTopic(platform)?.let(::add)
            countryTopic(countryCode)?.let(::add)
            languageTopic(languageTag)?.let(::add)
        }

    private fun platformTopic(platform: Platform) =
        when (platform) {
            Platform.Android -> "platform_android"
            Platform.Ios -> "platform_ios"
            is Platform.Desktop -> null
        }

    private fun countryTopic(countryCode: String?): String? {
        val code = countryCode?.trim()?.uppercase() ?: return null
        if (!COUNTRY_REGEX.matches(code)) return null
        // ZZ and XX mean "unknown" in OONI measurements
        if (code == "ZZ" || code == "XX") return null
        return "cc_$code"
    }

    private fun languageTopic(languageTag: String?): String? {
        val language = languageTag
            ?.trim()
            ?.split('-', '_')
            ?.firstOrNull()
            ?.lowercase()
            ?: return null
        if (!LANGUAGE_REGEX.matches(language)) return null
        return "lang_$language"
    }

    private val COUNTRY_REGEX = Regex("^[A-Z]{2}$")
    private val LANGUAGE_REGEX = Regex("^[a-z]{2,3}$")
}
