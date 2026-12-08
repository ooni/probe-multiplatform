package org.ooni.probe.domain.push

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.ooni.probe.data.models.PushMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ReceivePushMessageTest {
    private var enabled = true
    private var seenIds: String? = null
    private val shown = mutableListOf<PushMessage>()
    private var showFails = false
    private val now = Instant.parse("2026-12-01T12:00:00Z")

    private val subject = ReceivePushMessage(
        json = Json,
        isEnabled = { enabled },
        getSeenMessageIds = { seenIds },
        setSeenMessageIds = { seenIds = it },
        showMessage = {
            if (showFails) error("Notification failed")
            shown += it
        },
        now = { now },
    )

    private fun data(id: String = "msg-1") = mapOf("id" to id, "title" to "Title", "body" to "Body")

    @Test
    fun returnsValidMessage() =
        runTest {
            assertEquals("msg-1", subject(data())?.id)
            assertEquals(listOf("msg-1"), shown.map { it.id })
        }

    @Test
    fun dropsWhenDisabled() =
        runTest {
            enabled = false
            assertNull(subject(data()))
            assertNull(seenIds)
            assertTrue(shown.isEmpty())
        }

    @Test
    fun dropsInvalidPayload() =
        runTest {
            assertNull(subject(mapOf("title" to "No id")))
        }

    @Test
    fun dropsExpiredMessage() =
        runTest {
            assertNull(subject(data() + ("expires_at" to "2026-12-01T11:59:59Z")))
            assertNotNull(subject(data() + ("expires_at" to "2026-12-01T12:00:01Z")))
        }

    @Test
    fun dropsDuplicates() =
        runTest {
            assertNotNull(subject(data()))
            assertNull(subject(data()))
            assertNotNull(subject(data("msg-2")))
            assertEquals(listOf("msg-1", "msg-2"), shown.map { it.id })
        }

    @Test
    fun keepsOnlyRecentIds() =
        runTest {
            repeat(ReceivePushMessage.MAX_SEEN_IDS + 1) { assertNotNull(subject(data("msg-$it"))) }
            val stored = Json.decodeFromString<List<String>>(seenIds!!)
            assertEquals(ReceivePushMessage.MAX_SEEN_IDS, stored.size)
            // The oldest id was evicted, so it is accepted again
            assertNotNull(subject(data("msg-0")))
        }

    @Test
    fun recoversFromCorruptedSeenIds() =
        runTest {
            seenIds = "not json"
            assertNotNull(subject(data()))
            assertEquals(listOf("msg-1"), Json.decodeFromString<List<String>>(seenIds!!))
        }

    @Test
    fun failureToShowIsNotThrown() =
        runTest {
            showFails = true
            assertNull(subject(data()))
        }
}
