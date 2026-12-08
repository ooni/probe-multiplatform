package org.ooni.probe.domain.push

import androidx.compose.ui.text.intl.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.ooni.probe.data.models.SettingsKey
import org.ooni.probe.data.repositories.PreferenceRepository

/**
 * Push notification state stored in the app preferences.
 */
class PushPreferences(
    private val preferenceRepository: PreferenceRepository,
    private val systemLanguageTag: () -> String = { Locale.current.toLanguageTag() },
) {
    fun observeEnabled(): Flow<Boolean> =
        preferenceRepository
            .getValueByKey(SettingsKey.PUSH_NOTIFICATIONS_ENABLED)
            .map { it == true }

    suspend fun isEnabled(): Boolean = observeEnabled().first()

    /** The language picked in the app settings, or the system language when none is picked. */
    fun observeLanguageTag(): Flow<String> =
        preferenceRepository
            .getValueByKey(SettingsKey.LANGUAGE_SETTING)
            .map { (it as? String)?.takeIf(String::isNotBlank) ?: systemLanguageTag() }

    suspend fun getSubscribedTopics(): Set<String> {
        @Suppress("UNCHECKED_CAST")
        return (preferenceRepository.getValueByKey(SettingsKey.PUSH_SUBSCRIBED_TOPICS).first() as? Set<String>)
            .orEmpty()
    }

    suspend fun setSubscribedTopics(topics: Set<String>) {
        preferenceRepository.setValueByKey(SettingsKey.PUSH_SUBSCRIBED_TOPICS, topics)
    }

    suspend fun getSeenMessageIds(): String? = preferenceRepository.getValueByKey(SettingsKey.PUSH_SEEN_MESSAGE_IDS).first() as? String

    suspend fun setSeenMessageIds(value: String) {
        preferenceRepository.setValueByKey(SettingsKey.PUSH_SEEN_MESSAGE_IDS, value)
    }
}
