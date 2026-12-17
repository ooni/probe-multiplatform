package org.ooni.probe.domain.push

import org.ooni.probe.shared.Platform
import kotlin.test.Test
import kotlin.test.assertEquals

class PushTopicsTest {
    @Test
    fun buildsAllTopics() {
        assertEquals(
            setOf("all", "platform_android", "cc_IT", "lang_it"),
            PushTopics.build(Platform.Android, "it", "it-IT"),
        )
    }

    @Test
    fun usesPrimaryLanguageSubtag() {
        assertEquals(
            setOf("all", "platform_android", "lang_pt"),
            PushTopics.build(Platform.Android, null, "pt_BR"),
        )
        assertEquals(
            setOf("all", "platform_ios", "lang_zh"),
            PushTopics.build(Platform.Ios, null, "zh-Hant-TW"),
        )
    }

    @Test
    fun skipsUnknownOrInvalidCountry() {
        listOf(null, "", "ZZ", "xx", "USA", "1A").forEach { country ->
            assertEquals(
                setOf("all", "platform_android", "lang_en"),
                PushTopics.build(Platform.Android, country, "en"),
                "country=$country",
            )
        }
    }

    @Test
    fun skipsInvalidLanguage() {
        assertEquals(setOf("all", "platform_android"), PushTopics.build(Platform.Android, null, ""))
        assertEquals(setOf("all", "platform_android"), PushTopics.build(Platform.Android, null, "und!"))
    }

    @Test
    fun desktopHasNoPlatformTopic() {
        assertEquals(setOf("all"), PushTopics.build(Platform.Desktop("Linux"), null, null))
    }
}
