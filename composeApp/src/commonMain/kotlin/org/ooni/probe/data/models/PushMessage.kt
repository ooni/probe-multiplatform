package org.ooni.probe.data.models

import kotlin.time.Instant

/**
 * A message received through push notifications.
 *
 * Wire format (FCM data message, all values are strings):
 * - `schema`: payload version, currently "1"
 * - `id`: unique message id, used to drop duplicates
 * - `title`, `body`: text already translated by the sender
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

        fun fromData(data: Map<String, String>): PushMessage? {
            val id = data["id"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val title = data["title"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val body = data["body"]?.trim().orEmpty()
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
    }
}

enum class PushAction(
    val value: String,
) {
    /** Opens the app on its default screen. */
    None("none"),

    /** Opens an OONI web page in the browser. Only [ALLOWED_URL_HOSTS] are accepted. */
    OpenUrl("open_url"),

    /** Opens the "run custom URLs" flow pre-filled with the target URL(s). */
    RunUrls("run_urls"),

    /** Opens the "add OONI Run link" flow for the target descriptor id. */
    AddDescriptor("add_descriptor"),
    ;

    fun isValidTarget(target: String?): Boolean =
        when (this) {
            None -> true
            OpenUrl -> target != null && isAllowedOpenUrl(target)
            RunUrls -> target != null
            AddDescriptor -> target != null && DESCRIPTOR_ID_REGEX.matches(target)
        }

    companion object {
        fun fromValue(value: String?) = entries.firstOrNull { it.value == value } ?: None

        val ALLOWED_URL_HOSTS = listOf("ooni.org", "ooni.io")
        private val DESCRIPTOR_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")

        fun isAllowedOpenUrl(url: String): Boolean {
            if (!url.startsWith("https://", ignoreCase = true)) return false
            val host = url
                .substring("https://".length)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .lowercase()
            // Reject user-info and explicit ports, which could hide the real host
            if (host.contains('@') || host.contains(':')) return false
            return ALLOWED_URL_HOSTS.any { host == it || host.endsWith(".$it") }
        }
    }
}
