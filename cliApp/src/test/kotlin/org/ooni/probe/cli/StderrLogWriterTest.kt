package org.ooni.probe.cli

import co.touchlab.kermit.Severity
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StderrLogWriterTest {
    @Test
    fun writesSeverityAndMessageWithoutTag() {
        val buffer = ByteArrayOutputStream()
        StderrLogWriter(PrintStream(buffer, true)).log(Severity.Info, "Database: up-to-date", "", null)

        assertEquals("Info: Database: up-to-date", buffer.toString().trim())
    }

    @Test
    fun includesTagAndStackTrace() {
        val buffer = ByteArrayOutputStream()
        StderrLogWriter(PrintStream(buffer, true))
            .log(Severity.Warn, "boom", "Engine", IllegalStateException("cause"))

        val output = buffer.toString()
        assertTrue(output.startsWith("Warn: (Engine) boom"), output)
        assertTrue(output.contains("java.lang.IllegalStateException: cause"), output)
    }
}
