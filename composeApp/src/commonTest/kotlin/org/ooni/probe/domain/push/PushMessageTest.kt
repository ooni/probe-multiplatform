package org.ooni.probe.domain.push

import org.ooni.probe.data.models.LocalizationString
import org.ooni.probe.data.models.PushAction
import org.ooni.probe.data.models.PushMessage
import org.ooni.probe.data.models.getCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class PushMessageTest {
    private val base = mapOf("id" to "msg-1", "title" to "Title", "body" to "Body")

    @Test
    fun parsesMinimalMessage() {
        val message = PushMessage.fromData(base)!!
        assertEquals("msg-1", message.id)
        assertEquals("Title", message.title)
        assertEquals("Body", message.body)
        assertEquals(PushAction.None, message.action)
        assertNull(message.target)
        assertNull(message.expiresAt)
    }

    @Test
    fun requiresIdAndTitle() {
        assertNull(PushMessage.fromData(base - "id"))
        assertNull(PushMessage.fromData(base - "title"))
        assertNull(PushMessage.fromData(base + ("id" to "  ")))
    }

    @Test
    fun parsesActionWithTarget() {
        val message = PushMessage.fromData(
            base + mapOf("action" to "add_descriptor", "target" to "10013"),
        )!!
        assertEquals(PushAction.AddDescriptor, message.action)
        assertEquals("10013", message.target)
    }

    @Test
    fun actionWithoutValidTargetFallsBackToNone() {
        val noTarget = PushMessage.fromData(base + ("action" to "add_descriptor"))!!
        assertEquals(PushAction.None, noTarget.action)

        val foreignUrl = PushMessage.fromData(
            base + mapOf("action" to "open_url", "target" to "https://example.com/ooni.org"),
        )!!
        assertEquals(PushAction.None, foreignUrl.action)
        assertNull(foreignUrl.target)
    }

    @Test
    fun unknownActionOrSchemaShowsTextOnly() {
        assertEquals(PushAction.None, PushMessage.fromData(base + ("action" to "self_destruct"))!!.action)
        // Removed action, still sent by old campaigns
        assertEquals(
            PushAction.None,
            PushMessage.fromData(base + mapOf("action" to "run_urls", "target" to "https://example.org"))!!.action,
        )
        val futureSchema = PushMessage.fromData(
            base + mapOf("schema" to "2", "action" to "add_descriptor", "target" to "10013"),
        )!!
        assertEquals(PushAction.None, futureSchema.action)
    }

    @Test
    fun parsesExpiry() {
        val message = PushMessage.fromData(base + ("expires_at" to "2026-12-03T00:00:00Z"))!!
        assertEquals(Instant.parse("2026-12-03T00:00:00Z"), message.expiresAt)
        assertTrue(message.isExpired(Instant.parse("2026-12-03T00:00:00Z")))
        assertFalse(message.isExpired(Instant.parse("2026-12-02T23:59:59Z")))

        assertNull(PushMessage.fromData(base + ("expires_at" to "tomorrow"))!!.expiresAt)
    }

    @Test
    fun openUrlAllowList() {
        assertTrue(PushAction.isAllowedOpenUrl("https://ooni.org/post/2026"))
        assertTrue(PushAction.isAllowedOpenUrl("https://explorer.ooni.org/chart/mat"))
        assertTrue(PushAction.isAllowedOpenUrl("https://api.ooni.io"))
        assertFalse(PushAction.isAllowedOpenUrl("http://ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://notooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://ooni.org.evil.com"))
        assertFalse(PushAction.isAllowedOpenUrl("https://ooni.org@evil.com"))
        assertFalse(PushAction.isAllowedOpenUrl("https://evil.com?ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("javascript:alert(1)"))
        // Browsers read a backslash as '/', so the real host is evil.com
        assertFalse(PushAction.isAllowedOpenUrl("https://evil.com\\.ooni.org/x"))
        assertFalse(PushAction.isAllowedOpenUrl("https://ooni.org\\@evil.com"))
        assertFalse(PushAction.isAllowedOpenUrl("https://evil.com%2f.ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://evil.com\t.ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://.ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://evil..ooni.org"))
        assertFalse(PushAction.isAllowedOpenUrl("https://ooni.org:8443"))
        assertFalse(PushAction.isAllowedOpenUrl("https://"))
    }

    @Test
    fun descriptorIdValidation() {
        assertTrue(PushAction.AddDescriptor.isValidTarget("abc_123-X"))
        assertFalse(PushAction.AddDescriptor.isValidTarget("../etc"))
        assertFalse(PushAction.AddDescriptor.isValidTarget(null))
    }

    private fun portuguese(region: String): (LocalizationString) -> String? = { it.getCurrent("pt", region) }

    @Test
    fun picksTranslationForAppLanguage() {
        val data = base + mapOf(
            "title_intl" to """{"pt":"Título","pt_BR":"Título BR","fa":"عنوان"}""",
            "body_intl" to """{"pt":"Corpo"}""",
        )

        val exact = PushMessage.fromData(data, portuguese("BR"))!!
        assertEquals("Título BR", exact.title)
        // Body has no pt_BR translation, so it falls back to the language
        assertEquals("Corpo", exact.body)

        assertEquals("Título", PushMessage.fromData(data, portuguese("PT"))!!.title)
        assertEquals("عنوان", PushMessage.fromData(data) { it.getCurrent("fa", "IR") }!!.title)
    }

    @Test
    fun fallsBackToDefaultText() {
        val data = base + mapOf("title_intl" to """{"es":"Título"}""", "body_intl" to """{"es":"  "}""")

        val other = PushMessage.fromData(data) { it.getCurrent("de", "DE") }!!
        assertEquals("Title", other.title)
        assertEquals("Body", other.body)

        // Blank translations are ignored
        assertEquals("Body", PushMessage.fromData(data) { it.getCurrent("es", "ES") }!!.body)
    }

    @Test
    fun invalidTranslationsAreIgnored() {
        val data = base + mapOf("title_intl" to "not json", "body_intl" to """["pt"]""")
        val message = PushMessage.fromData(data, portuguese("BR"))!!
        assertEquals("Title", message.title)
        assertEquals("Body", message.body)
    }

    @Test
    fun defaultTitleIsStillRequired() {
        assertNull(PushMessage.fromData(base - "title" + ("title_intl" to """{"es":"Título"}""")))
    }
}
