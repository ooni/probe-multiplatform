package org.ooni.probe.domain.credentials

import co.touchlab.kermit.Logger
import org.ooni.probe.data.models.SettingsKey

class ClearManifest(
    private val setPreference: suspend (SettingsKey, Any?) -> Unit,
) {
    suspend operator fun invoke() {
        try {
            setPreference(SettingsKey.MANIFEST, null)
            Logger.i("Cleared cached manifest")
        } catch (e: Exception) {
            Logger.w("Failed to clear cached manifest", e)
        }
    }
}
