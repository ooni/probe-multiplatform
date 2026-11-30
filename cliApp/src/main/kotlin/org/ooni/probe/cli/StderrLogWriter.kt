package org.ooni.probe.cli

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Severity
import java.io.PrintStream

/**
 * Sends every Kermit log line (core, engine, and native-loader logs) to stderr, so stdout carries
 * only command output and `--json` output stays machine-parseable.
 */
internal class StderrLogWriter(
    private val stream: PrintStream = System.err,
) : LogWriter() {
    override fun log(
        severity: Severity,
        message: String,
        tag: String,
        throwable: Throwable?,
    ) {
        val prefix = if (tag.isBlank()) "$severity: " else "$severity: ($tag) "
        stream.println(prefix + message)
        throwable?.printStackTrace(stream)
    }
}
