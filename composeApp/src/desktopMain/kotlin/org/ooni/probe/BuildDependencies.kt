package org.ooni.probe

import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import co.touchlab.kermit.Logger
import dev.dirs.ProjectDirectories
import io.github.vinceglb.autolaunch.AutoLaunch
import kotlinx.coroutines.asCoroutineDispatcher
import okio.Path.Companion.toPath
import org.ooni.engine.DefaultResolverTypeFinder
import org.ooni.engine.DesktopNetworkTypeFinder
import org.ooni.engine.DesktopResolverTypeFinder
import org.ooni.engine.ResolverTypeMapper
import org.ooni.engine.NetworkTypeFinder
import org.ooni.engine.ResolverTypeFinder
import org.ooni.engine.OonimkallBridge
import org.ooni.engine.createDesktopSecureStorage
import org.ooni.probe.config.DesktopOrganizationConfig
import org.ooni.engine.DesktopOonimkallBridge
import org.ooni.passport.DesktopPassportBridge
import org.ooni.passport.passportUserAgent
import org.ooni.probe.config.OrganizationConfig
import org.ooni.probe.background.BackgroundWorkManager
import org.ooni.probe.config.BatteryOptimization
import org.ooni.probe.config.DesktopLegacyDirectoryManager
import org.ooni.probe.config.FlavorConfigInterface
import org.ooni.probe.config.LegacyDirectoryManager
import org.ooni.probe.config.OptionalFeature
import org.ooni.probe.config.ProxyConfig
import org.ooni.probe.data.buildDatabaseDriver
import org.ooni.probe.data.models.BatteryState
import org.ooni.probe.data.models.PlatformAction
import org.ooni.probe.di.ComposeDependencies
import org.ooni.probe.shared.DesktopOS
import org.ooni.probe.shared.Distribution
import org.ooni.probe.shared.LanguageSupport
import org.ooni.probe.shared.Platform
import org.ooni.probe.shared.PlatformInfo
import java.awt.ComponentOrientation
import java.awt.Desktop
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors

internal val projectDirectories = ProjectDirectories.from("org", "OONI", "Probe")

// Debug builds keep their data/cache under composeApp/build/ so they never touch a production
// install and are wiped by `gradle clean`. Release builds use the OS-standard user directories.
// Everything (DataStore, database, shared files) derives from these.
internal val baseDataDir: String =
    if (DesktopBuildConfig.IS_DEBUG) File(DesktopBuildConfig.BUILD_DIR, "debug-data").path else projectDirectories.dataDir
internal val baseCacheDir: String =
    if (DesktopBuildConfig.IS_DEBUG) File(DesktopBuildConfig.BUILD_DIR, "debug-cache").path else projectDirectories.cacheDir
private val osName = System.getProperty("os.name")
val platform = Platform.Desktop(osName)

private val autoLaunch by lazy { AutoLaunch(appPackageName = APP_ID) }

// Pin all SQLite access to a single dedicated thread. SQLDelight's JdbcSqliteDriver
// uses a per-thread `ThreadLocal<Connection>`; under `Dispatchers.IO.limitedParallelism(1)`
// the underlying physical IO thread can rotate, causing the driver to open a new SQLite
// connection per thread. That triggered intermittent "Results screen does not refresh"
// reports on Desktop where new test results were present in the DB but the Flow-backed UI
// kept showing a stale snapshot until app restart.
private val databaseDispatcher by lazy {
    Executors
        .newSingleThreadExecutor { runnable ->
            Thread(runnable, "ooni-database").apply { isDaemon = true }
        }.asCoroutineDispatcher()
}

/**
 * Registers or deregisters the OS "run at startup" login item, backed by the
 * cross-platform AutoLaunch library (macOS LaunchAgent, Windows Run key, Linux
 * autostart entry).
 */
internal suspend fun setRunAtStartup(enabled: Boolean) =
    try {
        if (enabled) autoLaunch.enable() else autoLaunch.disable()
    } catch (e: Exception) {
        Logger.e(e) { "Failed to set run at startup" }
    }

private val backgroundWorkManager: BackgroundWorkManager = BackgroundWorkManager(
    runBackgroundTaskProvider = { dependencies.runBackgroundTask },
    getDescriptorUpdateProvider = { dependencies.fetchDescriptorsUpdates },
)

val dependencies = buildDependencies(backgroundWorkManager = backgroundWorkManager)

/**
 * Builds the [ComposeDependencies] graph for the desktop app. Defaults match the production flavor; callers
 * (e.g. UI/screenshot tests) override only the pieces that need to differ.
 */
internal fun buildDependencies(
    dataDir: String = baseDataDir.also { File(it).mkdirs() },
    cacheDir: String = baseCacheDir.also { File(it).mkdirs() },
    platformInfo: PlatformInfo = buildPlatformInfo(),
    oonimkallBridge: OonimkallBridge = DesktopOonimkallBridge(),
    networkTypeFinder: NetworkTypeFinder = DesktopNetworkTypeFinder(),
    buildResolverTypeFinder: (NetworkTypeFinder, ResolverTypeMapper) -> ResolverTypeFinder = ::buildResolverTypeFinder,
    secureStorageAppId: String = DesktopOrganizationConfig.appId,
    dataStoreFile: File = File(dataDir).resolve("probe.preferences_pb"),
    batteryState: BatteryState = BatteryState.Unknown,
    backgroundWorkManager: BackgroundWorkManager? = null,
    isWebViewAvailable: () -> Boolean = { Distribution.current.embedsWebView },
    launchAction: (PlatformAction) -> Boolean = ::launchAction,
    legacyDirectoryManager: LegacyDirectoryManager = DesktopLegacyDirectoryManager(platform.os),
    flavorConfig: FlavorConfigInterface = DesktopFlavorConfig(),
    setRunAtStartup: suspend (Boolean) -> Unit = ::setRunAtStartup,
): ComposeDependencies =
    ComposeDependencies(
        platformInfo = platformInfo,
        oonimkallBridge = oonimkallBridge,
        passportBridge = DesktopPassportBridge(
            passportUserAgent(platformInfo.platform, OrganizationConfig.baseSoftwareName),
        ),
        baseFileDir = dataDir,
        cacheDir = cacheDir,
        databaseDriverFactory = { buildDatabaseDriver(dataDir) },
        networkTypeFinder = networkTypeFinder,
        buildResolverTypeFinder = buildResolverTypeFinder,
        secureStorage = createDesktopSecureStorage(platform.os, secureStorageAppId, DesktopOrganizationConfig.baseSoftwareName),
        buildDataStore = { PreferenceDataStoreFactory.create { dataStoreFile } },
        getBatteryState = { batteryState },
        startSingleRunInner = { backgroundWorkManager?.startSingleRun(it) },
        configureAutoRun = { backgroundWorkManager?.configureAutoRun(it) },
        configureDescriptorAutoUpdate = { backgroundWorkManager?.configureDescriptorAutoUpdate() ?: false },
        cancelDescriptorAutoUpdate = { backgroundWorkManager?.cancelDescriptorAutoUpdate() ?: false },
        startDescriptorsUpdate = { backgroundWorkManager?.startDescriptorsUpdate(it) },
        setRunAtStartup = setRunAtStartup,
        launchAction = launchAction,
        batteryOptimization = object : BatteryOptimization {},
        isWebViewAvailable = isWebViewAvailable,
        legacyDirectoryManager = legacyDirectoryManager,
        flavorConfig = flavorConfig,
        proxyConfig = ProxyConfig(isPsiphonSupported = false),
        getCountryNameByCode = ::getCountryNameByCode,
        getLanguageNameByCode = ::languageDisplayName,
        supportedLanguageTags = SharedBuildConfig.SUPPORTED_LANGUAGES,
        localeDirection = ::localeDirection,
        databaseContext = databaseDispatcher,
    )

internal fun localeDirection(): LayoutDirection =
    if (ComponentOrientation.getOrientation(Locale.getDefault()).isLeftToRight) {
        LayoutDirection.Ltr
    } else {
        LayoutDirection.Rtl
    }

internal fun buildPlatformInfo(): PlatformInfo {
    val osVersion = System.getProperty("os.version")
    val buildName = SharedBuildConfig.VERSION_NAME
    val buildNumber = SharedBuildConfig.VERSION_CODE.toString()
    val isDebug = DesktopBuildConfig.IS_DEBUG
    val environment = if (isDebug) "development" else "production"

    return PlatformInfo(
        buildName = buildName,
        buildNumber = buildNumber,
        platform = platform,
        osVersion = "$osName $osVersion",
        model = "",
        requestNotificationsPermission = false,
        knownBatteryState = false,
        knownNetworkType = false,
        languageSupport = LanguageSupport.IN_APP,
        hasDonations = Distribution.current.hasDonations,
        canPullToRefresh = false,
        supportsRunAtStartup = true,
        sentryDsn = "https://e33da707dc40ab9508198b62de9bc269@o155150.ingest.sentry.io/4509084408610816",
        sentryExtraTags = buildMap {
            put("os.name", osName)
            put("os.version", osVersion)
            put("os.arch", System.getProperty("os.arch"))
            put("locale", Locale.getDefault().toString())
            put("environment", environment)
            put("installerStore", Distribution.current.name)
        },
        installerStore = Distribution.current.name,
    )
}

/**
 * On macOS Private DNS is detected from the DNS transport observed by Network.framework.
 * Other desktop platforms fall back to [DefaultResolverTypeFinder].
 */
private fun buildResolverTypeFinder(
    networkTypeFinder: NetworkTypeFinder,
    resolverTypeMapper: ResolverTypeMapper,
): ResolverTypeFinder =
    if (platform.os == DesktopOS.Mac) {
        DesktopResolverTypeFinder(
            networkTypeFinder = networkTypeFinder,
            probeDomain = DesktopOrganizationConfig.resolverProbeDomain,
            mapper = resolverTypeMapper,
        )
    } else {
        DefaultResolverTypeFinder(networkTypeFinder)
    }

internal fun launchAction(action: PlatformAction): Boolean =
    when (action) {
        is PlatformAction.FileSharing -> shareFile(action)
        is PlatformAction.Mail -> sendMail(action)
        is PlatformAction.OpenUrl -> openUrl(action)
        is PlatformAction.Share -> false
        PlatformAction.VpnSettings -> openVpnSettings()
        PlatformAction.LanguageSettings -> false
    }

fun openVpnSettings(): Boolean = false

fun shareFile(action: PlatformAction.FileSharing): Boolean {
    return try {
        if (Desktop.isDesktopSupported() &&
            Desktop
                .getDesktop()
                .isSupported(Desktop.Action.APP_OPEN_FILE)
        ) {
            val file = baseDataDir
                .toPath()
                .resolve(action.filePath)
                .toFile()
            if (!file.exists()) {
                Logger.w("File to share does not exist: $file")
                return false
            }
            Desktop.getDesktop().open(file)
            true
        } else {
            false
        }
    } catch (e: Exception) {
        Logger.e(e) { "Failed to share file" }
        false
    }
}

fun openUrl(action: PlatformAction.OpenUrl): Boolean {
    if (Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
        Desktop.getDesktop().browse(URI(action.url))
        return true
    } else {
        return false
    }
}

fun sendMail(action: PlatformAction.Mail): Boolean =
    try {
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MAIL)) {
            val mailUri = buildMailUri(action)
            Desktop.getDesktop().mail(mailUri)
            true
        } else {
            false
        }
    } catch (e: Exception) {
        Logger.e(e) { "Failed to send mail" }
        false
    }

private fun getCountryNameByCode(countryCode: String) =
    Locale
        .Builder()
        .setRegion(countryCode)
        .build()
        .displayCountry
        .ifEmpty { countryCode }

/**
 * Native name of a language (autonym), e.g. "de" -> "Deutsch", "ja" -> "日本語".
 * Region-qualified tags include the country so variants are distinguishable, e.g.
 * "pt-BR" -> "Português (Brasil)", "zh-TW" -> "中文 (台灣)".
 * Falls back to the raw code if the JVM can't resolve a display name.
 */
internal fun languageDisplayName(code: String): String =
    Locale.forLanguageTag(code).let { locale ->
        val language = locale
            .getDisplayLanguage(locale)
            .replaceFirstChar { it.uppercase(locale) }
            .ifEmpty { code }
        val country = locale.getDisplayCountry(locale)
        if (country.isNotEmpty()) "$language ($country)" else language
    }

private fun buildMailUri(action: PlatformAction.Mail): URI {
    val subject = URLEncoder.encode(action.subject, StandardCharsets.UTF_8).replace("+", "%20")
    val body = URLEncoder
        .encode(action.body, StandardCharsets.UTF_8)
        .replace("+", "%20")
        .replace("%0A", "%0D%0A")
    return URI("mailto:${action.to}?subject=$subject&body=$body")
}

internal class DesktopFlavorConfig : FlavorConfigInterface {
    override val optionalFeatures = setOf(OptionalFeature.CrashReporting)
}
