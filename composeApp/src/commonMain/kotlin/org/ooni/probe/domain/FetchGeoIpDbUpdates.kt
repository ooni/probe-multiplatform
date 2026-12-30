package org.ooni.probe.domain

import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.GzipSource
import okio.Path
import okio.Path.Companion.toPath
import okio.use
import org.ooni.engine.Engine.MkException
import org.ooni.engine.models.Failure
import org.ooni.engine.models.Result
import org.ooni.engine.models.Success
import org.ooni.passport.models.PassportException
import org.ooni.passport.models.PassportHttpResponse
import org.ooni.probe.data.models.GetBytesException
import org.ooni.probe.data.models.SettingsKey
import org.ooni.probe.data.repositories.PreferenceRepository
import org.ooni.probe.shared.monitoring.Instrumentation
import org.ooni.probe.shared.monitoring.reportTransaction
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class FetchGeoIpDbUpdates(
    private val downloadFile: suspend (url: String, absoluteTargetPath: String) -> Result<Path, GetBytesException>,
    private val cacheDir: String,
    private val passportGet: suspend (url: String) -> Result<PassportHttpResponse, PassportException>,
    private val preferencesRepository: PreferenceRepository,
    private val json: Json,
    private val fileSystem: FileSystem,
    private val backgroundContext: CoroutineContext,
) {
    companion object {
        private const val GEOIP_DB_VERSION_DEFAULT: String = "20250801"
        private const val GEOIP_DB_REPO: String = "ooni/historical-geoip"
    }

    suspend operator fun invoke(): Result<Path?, MkException> {
        // Check if we've already checked today
        val lastCheckMillis = preferencesRepository.getValueByKey(SettingsKey.MMDB_LAST_CHECK).first() as? Long
        if (lastCheckMillis != null) {
            if (Clock.System.now() - Instant.fromEpochMilliseconds(lastCheckMillis) < 1.days) {
                // Less than a day has passed, skip the check
                return Success(null)
            }
        }

        return getLatestEngineVersion()
            .flatMap { version ->
                val latest: String =
                    version ?: return@flatMap Failure(MkException(IllegalStateException("Failed to fetch latest GeoIP DB release")))
                val (isLatest, latestVersion) = isGeoIpDbLatest(latest)
                if (isLatest) {
                    // Update last check time even when already at latest version
                    preferencesRepository.setValueByKey(
                        SettingsKey.MMDB_LAST_CHECK,
                        Clock.System.now().toEpochMilliseconds(),
                    )
                    Success(null)
                } else {
                    val url = buildGeoIpDbUrl(latestVersion)
                    val target = run {
                        val cacheDirPath = cacheDir.toPath()
                        if (!fileSystem.exists(cacheDirPath)) {
                            fileSystem.createDirectories(cacheDirPath)
                        }
                        cacheDirPath.resolve("$latestVersion.mmdb").toString()
                    }
                    downloadFile(url, "$target.gz")
                        .flatMap { downloadedPath ->
                            try {
                                withContext(backgroundContext) {
                                    GzipSource(fileSystem.source(downloadedPath)).use { source ->
                                        fileSystem.write(target.toPath()) { writeAll(source) }
                                    }
                                }
                            } catch (e: Exception) {
                                return@flatMap Failure(GetBytesException(e))
                            } finally {
                                fileSystem.delete(downloadedPath, mustExist = false)
                            }
                            withContext(backgroundContext) {
                                // Cleanup other mmdb files other than the latest
                                cleanupOldMmdbFiles(latestVersion)
                            }
                            preferencesRepository.setValueByKey(
                                SettingsKey.MMDB_VERSION,
                                latestVersion,
                            )
                            preferencesRepository.setValueByKey(
                                SettingsKey.MMDB_LAST_CHECK,
                                Clock.System.now().toEpochMilliseconds(),
                            )
                            Instrumentation.reportTransaction(
                                operation = "FetchGeoIpDbUpdates.Downloaded",
                                data = mapOf("version" to latestVersion),
                            )
                            Success(target.toPath())
                        }.mapError { downloadError ->
                            MkException(downloadError)
                        }
                }
            }
    }

    /**
     * Compare latest and current version integers and return pair of latest state and actual version number
     * @return Pair<Boolean, String> where the first element is true if the DB is the latest,
     * the second is the current version and the third is the latest version.
     */
    private suspend fun isGeoIpDbLatest(latestVersion: String): Pair<Boolean, String> {
        val currentGeoIpDbVersion: String =
            (
                preferencesRepository.getValueByKey(SettingsKey.MMDB_VERSION).first()
                    ?: GEOIP_DB_VERSION_DEFAULT
            ) as String
        val latestTag = normalize(latestVersion) ?: run {
            Logger.w("Unknown format for latest version $latestVersion")
            return true to latestVersion
        }
        val currentTag = normalize(currentGeoIpDbVersion) ?: run {
            Logger.w("Unknown format for current version $currentGeoIpDbVersion")
            return true to latestVersion
        }

        return Pair(
            currentTag >= latestTag,
            latestTag.toString(),
        )
    }

    private suspend fun getLatestEngineVersion(): Result<String?, MkException> {
        val url = "https://api.github.com/repos/${GEOIP_DB_REPO}/releases/latest"

        return passportGet(url)
            .mapError { MkException(it) }
            .map { response ->
                response.bodyText?.takeIf { response.isSuccessful }?.let { payload ->
                    try {
                        json.decodeFromString<GhRelease>(payload).tag
                    } catch (e: SerializationException) {
                        Logger.e(e) { "Failed to decode release info" }
                        null
                    } catch (e: IllegalArgumentException) {
                        Logger.e(e) { "Failed to decode  release info" }
                        null
                    }
                }
            }
    }

    private fun buildGeoIpDbUrl(version: String): String =
        "https://github.com/${GEOIP_DB_REPO}/releases/download/$version/$version-ip2country_as.mmdb.gz"

    private fun normalize(tag: String): Int? = tag.removePrefix("v").trim().toIntOrNull()

    /**
     * Delete all .mmdb files in the cache directory except for the specified version.
     * @param keepVersion The version of the mmdb file to keep (e.g., "20250801")
     */
    private fun cleanupOldMmdbFiles(keepVersion: String) {
        try {
            val cacheDirPath = cacheDir.toPath()
            if (!fileSystem.exists(cacheDirPath)) {
                return
            }

            val files = fileSystem.list(cacheDirPath)
            val keepFileName = "$keepVersion.mmdb"

            files.forEach { filePath ->
                val fileName = filePath.name
                if (fileName.endsWith(".mmdb") && fileName != keepFileName) {
                    try {
                        fileSystem.delete(filePath)
                        Logger.d { "Deleted old MMDB file: $fileName" }
                    } catch (e: Exception) {
                        Logger.e(e) { "Failed to delete old MMDB file: $fileName" }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e(e) { "Failed to cleanup old MMDB files" }
        }
    }

    @Serializable
    data class GhRelease(
        @SerialName("tag_name") val tag: String,
    )
}
