package org.ooni.probe.cli

import co.touchlab.kermit.Logger
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    // Logs go to stderr; stdout is reserved for command output (including `--json`).
    Logger.setLogWriters(StderrLogWriter())
    val signals = CliSignals().apply { install() }
    val code = OoniprobeCli(
        runtime = CliRuntime.default(),
        coreGatewayFactory = ProductionCliCoreGatewayFactory,
        signals = signals,
    ).run(
        args = args,
        stdout = ::println,
        stderr = System.err::println,
    )
    exitProcess(code)
}
