package org.ooni.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import java.io.File
import java.nio.file.Files
import java.util.UUID

// One temp directory per test JVM, removed when it exits.
private val dataStoreDir: File by lazy {
    Files.createTempDirectory("probe-test-datastore").toFile().also { dir ->
        Runtime.getRuntime().addShutdownHook(Thread { dir.deleteRecursively() })
    }
}

internal actual fun createPreferenceDataStore(): DataStore<Preferences> =
    PreferenceDataStoreFactory.create {
        dataStoreDir.resolve("probe-${UUID.randomUUID()}.preferences_pb")
    }
