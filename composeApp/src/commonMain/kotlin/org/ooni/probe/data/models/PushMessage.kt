package org.ooni.probe.data.models

import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * A message received through push notifications.
 *
 * Wire format (FCM data message, all values are strings):
 * - `schema`: payload version, currently "1"
 * - `id`: unique message id, used to drop duplicates
 * - `title`, `body`: default text, already translated by the sender
 * - `title_intl`, `body_intl`: optional translations, as a JSON object string in the same format
 *   as the OONI Run descriptor `*_intl` fields, for example `{"fa":"…","pt_BR":"…"}`
 * - `action`: one of [PushAction.value], optional
 * - `target`: action argument (URL or descriptor id), optional
 * - `expires_at`: ISO-8601 instant after which the message is not shown, optional
 */
data class PushMessage(
    val id: String,
    val title: String,
    val body: String,
    val action: PushAction,
    val target: String?,
    val expiresAt: Instant?,
) {
    fun isExpired(now: Instant) = expiresAt != null && expiresAt <= now

    companion object {
        const val SUPPORTED_SCHEMA = "1"

        /**
         * Parses an FCM data payload. Returns null when it is not a valid message.
         *
         * [localize] picks the text for the app language from a translation map, the same way
         * descriptor names are picked. When it finds nothing, the default `title` or `body` is
         * used. Title and body are picked separately.
         */
        fun fromData(
            data: Map<String, String>,
            localize: (LocalizationString) -> String? = { it.getCurrent() },
        ): PushMessage? {
            val id = data["id"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            // The default title is required, so every app language has text to show
            val defaultTitle = data["title"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val title = data.localized("title_intl", localize) ?: defaultTitle
            val body = data.localized("body_intl", localize) ?: data["body"]?.trim().orEmpty()
            val schema = data["schema"] ?: SUPPORTED_SCHEMA
            val target = data["target"]?.trim()?.takeIf { it.isNotEmpty() }

            // Unknown schema versions still show their text, but run no action.
            val requestedAction = if (schema == SUPPORTED_SCHEMA) {
                PushAction.fromValue(data["action"])
            } else {
                PushAction.None
            }
            val action = if (requestedAction.isValidTarget(target)) requestedAction else PushAction.None

            return PushMessage(
                id = id,
                title = title,
                body = body,
                action = action,
                target = target.takeIf { action != PushAction.None },
                expiresAt = data["expires_at"]?.let { runCatching { Instant.parse(it) }.getOrNull() },
            )
        }

        private fun Map<String, String>.localized(
            key: String,
            localize: (LocalizationString) -> String?,
        ): String? {
            val translations = get(key)
                ?.let { runCatching { Json.decodeFromString<LocalizationString>(it) }.getOrNull() }
                ?.filterValues { it.isNotBlank() }
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            return localize(translations)?.trim()
        }
    }
}

enum class PushAction(
    val value: String,
) {
    /** Opens the app on its default screen. */
    None("none"),

    /** Opens an OONI web page in the browser. Only [ALLOWED_URL_HOSTS] are accepted. */
    OpenUrl("open_url"),

    /** Opens the "add OONI Run link" flow for the target descriptor id. */
    AddDescriptor("add_descriptor"),
    ;

    fun isValidTarget(target: String?): Boolean =
        when (this) {
            None -> true
            OpenUrl -> target != null && isAllowedOpenUrl(target)
            AddDescriptor -> target != null && DESCRIPTOR_ID_REGEX.matches(target)
        }

    companion object {
        fun fromValue(value: String?) = entries.firstOrNull { it.value == value } ?: None

        val ALLOWED_URL_HOSTS = listOf("ooni.org", "ooni.io")
        private val DESCRIPTOR_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

        // Plain DNS host names only: no user-info, port, percent-encoding or empty labels
        private val HOST_REGEX = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$")

        fun isAllowedOpenUrl(url: String): Boolean {
            if (!url.startsWith("https://", ignoreCase = true)) return false
            // Browsers read a backslash as '/' and drop tabs and newlines, so the host they open can
            // differ from the one parsed here. Reject those characters anywhere in the URL.
            if (url.any { it == '\\' || it.isWhitespace() || it.isISOControl() }) return false
            val host = url
                .substring("https://".length)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .lowercase()
            if (!HOST_REGEX.matches(host)) return false
            return ALLOWED_URL_HOSTS.any { host == it || host.endsWith(".$it") }
        }
    }
}
