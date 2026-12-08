package org.ooni.probe.domain.push

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.ooni.probe.data.models.SettingsKey
import org.ooni.probe.data.repositories.PreferenceRepository
import org.ooni.testing.createPreferenceDataStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PushPreferencesTest {
    private lateinit var repository: PreferenceRepository
    private lateinit var subject: PushPreferences

    @BeforeTest
    fun before() {
        repository = PreferenceRepository(createPreferenceDataStore())
        subject = PushPreferences(repository, systemLanguageTag = { "de-AT" })
    }

    // The test data store is a file shared by every test
    @AfterTest
    fun after() =
        runTest {
            repository.clear()
        }

    @Test
    fun enabledDefaultsToFalse() =
        runTest {
            assertFalse(subject.isEnabled())
            repository.setValueByKey(SettingsKey.PUSH_NOTIFICATIONS_ENABLED, true)
            assertTrue(subject.isEnabled())
        }

    @Test
    fun languageFallsBackToSystem() =
        runTest {
            assertEquals("de-AT", subject.observeLanguageTag().first())
            // The language setting stores an empty string for "system default"
            repository.setValueByKey(SettingsKey.LANGUAGE_SETTING, "")
            assertEquals("de-AT", subject.observeLanguageTag().first())
            repository.setValueByKey(SettingsKey.LANGUAGE_SETTING, "pt-BR")
            assertEquals("pt-BR", subject.observeLanguageTag().first())
        }

    @Test
    fun storesTopicsAndSeenIds() =
        runTest {
            assertEquals(emptySet(), subject.getSubscribedTopics())
            subject.setSubscribedTopics(setOf("all", "cc_IT"))
            assertEquals(setOf("all", "cc_IT"), subject.getSubscribedTopics())

            assertNull(subject.getSeenMessageIds())
            subject.setSeenMessageIds("[\"msg-1\"]")
            assertEquals("[\"msg-1\"]", subject.getSeenMessageIds())
        }
}
