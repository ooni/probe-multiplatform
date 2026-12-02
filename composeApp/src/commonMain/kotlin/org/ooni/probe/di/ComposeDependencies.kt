package org.ooni.probe.di

import androidx.annotation.VisibleForTesting
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem
import okio.SYSTEM
import org.ooni.engine.NetworkTypeFinder
import org.ooni.engine.OonimkallBridge
import org.ooni.engine.ResolverTypeFinder
import org.ooni.engine.ResolverTypeMapper
import org.ooni.engine.SecureStorage
import org.ooni.passport.PassportBridge
import org.ooni.passport.PassportTimeouts
import org.ooni.probe.SharedBuildConfig
import org.ooni.probe.config.BatteryOptimization
import org.ooni.probe.config.CoreConfig
import org.ooni.probe.config.FlavorConfigInterface
import org.ooni.probe.config.LegacyDirectoryManager
import org.ooni.probe.config.OrganizationConfig
import org.ooni.probe.config.ProxyConfig
import org.ooni.probe.data.models.ArticleModel
import org.ooni.probe.data.models.AutoRunParameters
import org.ooni.probe.data.models.BatteryState
import org.ooni.probe.data.models.Descriptor
import org.ooni.probe.data.models.MeasurementModel
import org.ooni.probe.data.models.MeasurementsFilter
import org.ooni.probe.data.models.PlatformAction
import org.ooni.probe.data.models.ResultModel
import org.ooni.probe.data.models.RunSpecification
import org.ooni.probe.domain.BackgroundWorkLimit
import org.ooni.probe.domain.ClearStorage
import org.ooni.probe.domain.GetLastResultOfDescriptor
import org.ooni.probe.domain.GetRunAtStartupSettings
import org.ooni.probe.domain.GetSettings
import org.ooni.probe.domain.GetStats
import org.ooni.probe.domain.GetStorageUsed
import org.ooni.probe.domain.ObserveAndConfigureAutoUpdate
import org.ooni.probe.domain.ObserveAndConfigureRunAtStartup
import org.ooni.probe.domain.SendSupportEmail
import org.ooni.probe.domain.ShareLogFile
import org.ooni.probe.domain.ShouldShowVpnWarning
import org.ooni.probe.domain.appreview.MarkAppReviewAsShown
import org.ooni.probe.domain.appreview.ShouldShowAppReview
import org.ooni.probe.domain.articles.ArticlesRefreshStateManager
import org.ooni.probe.domain.articles.GetFindings
import org.ooni.probe.domain.articles.GetRSSFeed
import org.ooni.probe.domain.articles.RefreshArticles
import org.ooni.probe.domain.organizationPreferenceDefaults
import org.ooni.probe.domain.results.DismissLastRun
import org.ooni.probe.domain.results.GetLastRun
import org.ooni.probe.locale.LocaleController
import org.ooni.probe.shared.PlatformInfo
import org.ooni.probe.shared.currentDateFlow
import org.ooni.probe.shared.monitoring.AppLogger
import org.ooni.probe.shared.monitoring.CrashMonitoring
import org.ooni.probe.shared.monitoring.Instrumentation
import org.ooni.probe.shared.monitoring.createInstrumentationDelegate
import org.ooni.probe.ui.articles.ArticleViewModel
import org.ooni.probe.ui.articles.ArticlesViewModel
import org.ooni.probe.ui.choosewebsites.ChooseWebsitesViewModel
import org.ooni.probe.ui.dashboard.DashboardViewModel
import org.ooni.probe.ui.descriptor.DescriptorViewModel
import org.ooni.probe.ui.descriptor.add.AddDescriptorUrlViewModel
import org.ooni.probe.ui.descriptor.add.AddDescriptorViewModel
import org.ooni.probe.ui.descriptor.review.ReviewUpdatesViewModel
import org.ooni.probe.ui.descriptor.websites.DescriptorWebsitesViewModel
import org.ooni.probe.ui.descriptors.DescriptorsViewModel
import org.ooni.probe.ui.log.LogViewModel
import org.ooni.probe.ui.measurement.MeasurementRawViewModel
import org.ooni.probe.ui.measurement.MeasurementViewModel
import org.ooni.probe.ui.models.PreferenceCategoryKey
import org.ooni.probe.ui.navigation.BottomBarViewModel
import org.ooni.probe.ui.onboarding.OnboardingViewModel
import org.ooni.probe.ui.result.ResultViewModel
import org.ooni.probe.ui.results.ResultsViewModel
import org.ooni.probe.ui.run.RunViewModel
import org.ooni.probe.ui.running.RunningViewModel
import org.ooni.probe.ui.settings.SettingsViewModel
import org.ooni.probe.ui.settings.about.AboutViewModel
import org.ooni.probe.ui.settings.category.SettingsCategoryViewModel
import org.ooni.probe.ui.settings.credentials.AnonymousCredentialsViewModel
import org.ooni.probe.ui.settings.language.LanguageViewModel
import org.ooni.probe.ui.settings.proxy.AddProxyViewModel
import org.ooni.probe.ui.settings.proxy.ProxyViewModel
import org.ooni.probe.ui.settings.webcategories.WebCategoriesViewModel
import org.ooni.probe.ui.upload.UploadMeasurementsViewModel
import kotlin.coroutines.CoroutineContext

/**
 * Adds the Compose Multiplatform UI wiring (ViewModel factories, locale/webview/language
 * plumbing) on top of [CoreDependencies]. This is the class every Compose app shell
 * (Android/iOS/desktop) constructs; a future desktop CLI would construct [CoreDependencies]
 * directly instead.
 */
class ComposeDependencies(
    platformInfo: PlatformInfo,
    oonimkallBridge: OonimkallBridge,
    passportBridge: PassportBridge,
    baseFileDir: String,
    cacheDir: String,
    databaseDriverFactory: () -> SqlDriver,
    networkTypeFinder: NetworkTypeFinder,
    buildResolverTypeFinder: (NetworkTypeFinder, ResolverTypeMapper) -> ResolverTypeFinder,
    secureStorage: SecureStorage,
    buildDataStore: () -> DataStore<Preferences>,
    getBatteryState: () -> BatteryState,
    val startSingleRunInner: (RunSpecification) -> Unit,
    configureAutoRun: suspend (AutoRunParameters) -> Unit,
    val configureDescriptorAutoUpdate: suspend () -> Boolean,
    val cancelDescriptorAutoUpdate: suspend () -> Boolean,
    val startDescriptorsUpdate: suspend (List<Descriptor>?) -> Unit,
    private val setRunAtStartup: suspend (Boolean) -> Unit = {},
    val localeDirection: (() -> LayoutDirection)? = null,
    private val isWebViewAvailable: () -> Boolean,
    val launchAction: (PlatformAction) -> Boolean,
    val legacyDirectoryManager: LegacyDirectoryManager = object : LegacyDirectoryManager {},
    @get:VisibleForTesting
    val batteryOptimization: BatteryOptimization,
    val flavorConfig: FlavorConfigInterface,
    proxyConfig: ProxyConfig,
    val getCountryNameByCode: (String) -> String,
    val getLanguageNameByCode: (String) -> String = { it },
    val supportedLanguageTags: List<String> = SharedBuildConfig.SUPPORTED_LANGUAGES,
    @get:VisibleForTesting
    databaseContext: CoroutineContext = Dispatchers.IO,
) : CoreDependencies(
        coreConfig = CoreConfig(
            baseSoftwareName = OrganizationConfig.baseSoftwareName,
            ooniApiBaseUrl = OrganizationConfig.ooniApiBaseUrl,
            ooniApiFallbackUrl = OrganizationConfig.ooniApiFallbackUrl,
            passportVersion = SharedBuildConfig.PASSPORT_VERSION,
            preferenceDefaults = organizationPreferenceDefaults(),
        ),
        platformInfo = platformInfo,
        oonimkallBridge = oonimkallBridge,
        passportBridge = passportBridge,
        baseFileDir = baseFileDir,
        cacheDir = cacheDir,
        databaseDriverFactory = databaseDriverFactory,
        networkTypeFinder = networkTypeFinder,
        buildResolverTypeFinder = buildResolverTypeFinder,
        secureStorage = secureStorage,
        buildDataStore = buildDataStore,
        getBatteryState = getBatteryState,
        descriptorAssetProvider = ComposeDescriptorAssetProvider,
        proxyConfig = proxyConfig,
        configureAutoRun = configureAutoRun,
        databaseContext = databaseContext,
    ) {
    init {
        // Install the platform's real (Sentry-backed) instrumentation delegate into probeCore's
        // no-op Instrumentation. A CLI constructing only CoreDependencies leaves the no-op default
        // in place.
        Instrumentation.delegate = createInstrumentationDelegate()
    }

    // App-only use cases (UI state, app features, platform integrations)

    val localeController by lazy {
        LocaleController(
            getValueByKey = preferenceRepository::getValueByKey,
            languageSupport = platformInfo.languageSupport,
        )
    }
    val crashMonitoring by lazy { CrashMonitoring(preferenceRepository, platformInfo) }
    val appLogger by lazy {
        AppLogger(
            readFile = readFile,
            writeFile = writeFile,
            appendFile = appendFile,
            deleteFiles = deleteFiles,
            backgroundContext = backgroundContext,
        )
    }
    private val getStorageUsed by lazy {
        GetStorageUsed(
            backgroundContext = backgroundContext,
            baseFileDir = baseFileDir,
            cacheDir = cacheDir,
            fileSystem = FileSystem.SYSTEM,
        )
    }
    val backgroundWorkLimit by lazy {
        BackgroundWorkLimit(
            getPreference = preferenceRepository::getValueByKey,
            setPreference = preferenceRepository::setValueByKey,
            removePreference = preferenceRepository::remove,
        )
    }
    val dismissLastRun by lazy {
        DismissLastRun(
            getLastRun = getLastRun::invoke,
            setPreference = preferenceRepository::setValueByKey,
        )
    }
    val getLastResultOfDescriptor by lazy {
        GetLastResultOfDescriptor(
            getLastResultDoneByDescriptor = resultRepository::getLastDoneByDescriptor,
            getResultById = getResult::invoke,
        )
    }
    val getLastRun by lazy {
        GetLastRun(
            getLastRunResults = resultRepository::getLastRunResults,
            getLastResult = resultRepository::getLatest,
            getPreference = preferenceRepository::getValueByKey,
        )
    }
    val clearStorage by lazy {
        ClearStorage(
            backgroundContext = backgroundContext,
            deleteAllResults = deleteResults::all,
            clearLogs = appLogger::clear,
            updateStorageUsed = getStorageUsed::update,
            clearPreferences = preferenceRepository::clear,
        )
    }
    val getSettings by lazy {
        GetSettings(
            preferencesRepository = preferenceRepository,
            observeStorageUsed = getStorageUsed::observe,
            clearStorage = clearStorage::invoke,
            supportsCrashReporting = flavorConfig.isCrashReportingEnabled,
            knownNetworkType = platformInfo.knownNetworkType,
            knownBatteryState = platformInfo.knownBatteryState,
            languageSupport = platformInfo.languageSupport,
            supportsRunAtStartup = platformInfo.supportsRunAtStartup,
            hasDonations = platformInfo.hasDonations,
            isCleanUpRequired = legacyDirectoryManager::isCleanUpRequired,
            cleanupLegacyDirectories = legacyDirectoryManager::cleanUp,
        )
    }
    val getStats by lazy {
        GetStats(
            currentDate = ::currentDateFlow,
            countMeasurementsFromStartTime = measurementRepository::countFromStartTime,
            countNetworkAsns = networkRepository::countAsns,
            getNetworkCountries = networkRepository::listCountries,
            getCountryNameByCode = getCountryNameByCode,
        )
    }
    val markAppReviewAsShown by lazy {
        MarkAppReviewAsShown(setShownAt = appReviewRepository::setShownAt)
    }
    private val getRunAtStartupSettings by lazy {
        GetRunAtStartupSettings(preferenceRepository::getValueByKey)
    }
    val observeAndConfigureRunAtStartup by lazy {
        ObserveAndConfigureRunAtStartup(
            backgroundContext = backgroundContext,
            getRunAtStartupSettings = getRunAtStartupSettings::invoke,
            getAutoRunSettings = getAutoRunSettings::invoke,
            setPreference = preferenceRepository::setValueByKey,
            configureRunAtStartup = setRunAtStartup,
        )
    }
    val observeAndConfigureAutoUpdate by lazy {
        ObserveAndConfigureAutoUpdate(
            backgroundContext = backgroundContext,
            listAllInstalledTestDescriptors = testDescriptorRepository::listAll,
            configureDescriptorAutoUpdate = configureDescriptorAutoUpdate,
            cancelDescriptorAutoUpdate = cancelDescriptorAutoUpdate,
            startDescriptorsUpdate = startDescriptorsUpdate,
        )
    }
    val sendSupportEmail by lazy {
        SendSupportEmail(
            platformInfo = platformInfo,
            launchAction = launchAction,
            getAppLoggerFile = appLogger::getLogFilePath,
        )
    }
    val shareLogFile by lazy { ShareLogFile(launchAction, appLogger::getLogFilePath) }
    val shouldShowAppReview by lazy {
        ShouldShowAppReview(
            incrementLaunchTimes = appReviewRepository::incrementLaunchTimes,
            getLaunchTimes = appReviewRepository::getLaunchTimes,
            getShownAt = appReviewRepository::getShownAt,
            getFirstOpenAt = appReviewRepository::getFirstOpenAt,
            setFirstOpenAt = appReviewRepository::setFirstOpenAt,
        )
    }
    val shouldShowVpnWarning by lazy {
        ShouldShowVpnWarning(preferenceRepository, networkTypeFinder::invoke)
    }
    val refreshArticles by lazy {
        RefreshArticles(
            hasOoniNews = OrganizationConfig.hasOoniNews,
            // Articles are opportunistic content: a slow feed must never hold up app start.
            sources = listOf(
                GetRSSFeed(
                    passportGet = { url -> passportHttpClient.get(url, timeout = PassportTimeouts.PREFETCH_SECONDS) },
                    "https://ooni.org/blog/index.xml",
                    ArticleModel.Source.Blog,
                ),
                GetRSSFeed(
                    passportGet = { url -> passportHttpClient.get(url, timeout = PassportTimeouts.PREFETCH_SECONDS) },
                    "https://ooni.org/reports/index.xml",
                    ArticleModel.Source.Report,
                ),
                GetFindings(
                    passportGet = { url -> passportHttpClient.get(url, timeout = PassportTimeouts.PREFETCH_SECONDS) },
                    json,
                ),
            ),
            isOnline = connectivityMonitor::isOnline,
            refreshArticlesInDatabase = articleRepository::refresh,
            getPreference = preferenceRepository::getValueByKey,
            setPreference = preferenceRepository::setValueByKey,
            updateState = articlesRefreshStateManager::update,
        )
    }
    val articlesRefreshStateManager by lazy { ArticlesRefreshStateManager() }

    // ViewModels

    fun launchUpdateAction(): Boolean = OrganizationConfig.installUrl?.let { launchAction(PlatformAction.OpenUrl(it)) } ?: false

    fun aboutViewModel(onBack: () -> Unit) =
        AboutViewModel(onBack = onBack, launchUrl = {
            launchAction(PlatformAction.OpenUrl(it))
        }, platformInfo = platformInfo)

    fun addProxyViewModel(onBack: () -> Unit) =
        AddProxyViewModel(
            onBack = onBack,
            addCustomProxy = proxyManager::addCustom,
        )

    fun addDescriptorViewModel(
        onBack: () -> Unit,
        goToDescriptor: (Descriptor.Id) -> Unit,
        descriptorId: Descriptor.Id,
    ) = AddDescriptorViewModel(
        onBack = onBack,
        goToDescriptor = goToDescriptor,
        descriptorId = descriptorId,
        listDescriptorsByIds = testDescriptorRepository::listLatestByIds,
        fetchDescriptor = fetchDescriptor::invoke,
        saveTestDescriptors = saveTestDescriptors::invoke,
        preferenceRepository = preferenceRepository,
        startBackgroundRun = startSingleRunInner,
    )

    fun addDescriptorUrlViewModel(
        onClose: () -> Unit,
        goToAddDescriptor: (Descriptor.Id) -> Unit,
    ) = AddDescriptorUrlViewModel(
        onClose = onClose,
        goToAddDescriptor = goToAddDescriptor,
    )

    fun articleViewModel(
        url: ArticleModel.Url,
        onBack: () -> Unit,
    ) = ArticleViewModel(
        url = url,
        onBack = onBack,
        launchAction = launchAction::invoke,
        isWebViewAvailable = isWebViewAvailable,
    )

    fun articlesViewModel(
        onBack: () -> Unit,
        goToArticle: (ArticleModel.Url) -> Unit,
    ) = ArticlesViewModel(
        onBack = onBack,
        goToArticle = goToArticle,
        getArticles = articleRepository::list,
        refreshArticles = refreshArticles::invoke,
        canPullToRefresh = platformInfo.canPullToRefresh,
    )

    fun chooseWebsitesViewModel(
        initialUrl: String?,
        onBack: () -> Unit,
        goToDashboard: () -> Unit,
    ) = ChooseWebsitesViewModel(
        initialUrl = initialUrl,
        onBack = onBack,
        goToDashboard = goToDashboard,
        startBackgroundRun = startSingleRunInner,
        getPreference = preferenceRepository::getValueByKey,
        setPreference = preferenceRepository::setValueByKey,
    )

    fun dashboardViewModel(
        goToResults: () -> Unit,
        goToRunningTest: () -> Unit,
        goToRunTests: () -> Unit,
        goToTests: () -> Unit,
        goToTestSettings: () -> Unit,
        goToArticles: () -> Unit,
        goToArticle: (ArticleModel.Url) -> Unit,
    ) = DashboardViewModel(
        goToResults = goToResults,
        goToRunningTest = goToRunningTest,
        goToRunTests = goToRunTests,
        goToTests = goToTests,
        goToTestSettings = goToTestSettings,
        goToArticles = goToArticles,
        goToArticle = goToArticle,
        observeRunBackgroundState = runBackgroundStateManager::observeState,
        observeTestRunErrors = runBackgroundStateManager::observeErrors,
        observeUpdateRequired = updateRequiredStateManager::observeUpdateRequired,
        onUpdateClicked = ::launchUpdateAction,
        dismissUpdateRequired = updateRequiredStateManager::dismiss,
        shouldShowVpnWarning = shouldShowVpnWarning::invoke,
        getAutoRunSettings = getAutoRunSettings::invoke,
        getLastRun = getLastRun::invoke,
        dismissLastRun = dismissLastRun::invoke,
        getPreference = preferenceRepository::getValueByKey,
        setPreference = preferenceRepository::setValueByKey,
        getStats = getStats::invoke,
        getArticles = articleRepository::list,
        batteryOptimization = batteryOptimization,
    )

    fun descriptorsViewModel(
        goToDescriptor: (Descriptor.Id) -> Unit,
        goToReviewDescriptorUpdates: (List<Descriptor.Id>?) -> Unit,
        goToAddDescriptorUrl: () -> Unit,
    ) = DescriptorsViewModel(
        goToDescriptor = goToDescriptor,
        goToReviewDescriptorUpdates = goToReviewDescriptorUpdates,
        goToAddDescriptorUrl = goToAddDescriptorUrl,
        getTestDescriptors = getTestDescriptors::latest,
        startDescriptorsUpdates = startDescriptorsUpdate,
        dismissDescriptorsUpdateNotice = dismissDescriptorReviewNotice::invoke,
        observeDescriptorUpdateState = descriptorUpdateStateManager::observe,
        canPullToRefresh = platformInfo.canPullToRefresh,
        getPreference = preferenceRepository::getValueByKey,
        setPreference = preferenceRepository::setValueByKey,
    )

    fun descriptorViewModel(
        descriptorId: Descriptor.Id,
        onBack: () -> Unit,
        goToReviewDescriptorUpdates: (List<Descriptor.Id>?) -> Unit,
        goToChooseWebsites: () -> Unit,
        goToResult: (ResultModel.Id) -> Unit,
        goToDescriptorWebsites: (Descriptor.Id) -> Unit,
    ) = DescriptorViewModel(
        descriptorId = descriptorId,
        onBack = onBack,
        goToReviewDescriptorUpdates = goToReviewDescriptorUpdates,
        goToChooseWebsites = goToChooseWebsites,
        goToResult = goToResult,
        goToDescriptorWebsites = goToDescriptorWebsites,
        getTestDescriptor = getTestDescriptors::single,
        getLastResultOfDescriptor = getLastResultOfDescriptor::invoke,
        preferenceRepository = preferenceRepository,
        launchAction = launchAction::invoke,
        shouldShowVpnWarning = shouldShowVpnWarning::invoke,
        deleteTestDescriptor = deleteTestDescriptor::invoke,
        startDescriptorsUpdate = startDescriptorsUpdate,
        setAutoUpdate = testDescriptorRepository::setAutoUpdate,
        observeDescriptorsUpdateState = descriptorUpdateStateManager::observe,
        dismissDescriptorReviewNotice = dismissDescriptorReviewNotice::invoke,
        undoRejectedDescriptorUpdate = undoRejectedDescriptorUpdate::invoke,
        startBackgroundRun = startSingleRunInner,
        canPullToRefresh = platformInfo.canPullToRefresh,
    )

    fun descriptorWebsitesViewModel(
        descriptorId: Descriptor.Id,
        onBack: () -> Unit,
    ) = DescriptorWebsitesViewModel(
        descriptorId = descriptorId,
        onBack = onBack,
        getTestDescriptor = getTestDescriptors::single,
    )

    fun logViewModel(onBack: () -> Unit) =
        LogViewModel(
            onBack = onBack,
            readLog = appLogger::read,
            clearLog = appLogger::clear,
            shareLogFile = shareLogFile::invoke,
        )

    fun onboardingViewModel(
        goToDashboard: () -> Unit,
        goToSettings: () -> Unit,
    ) = OnboardingViewModel(
        goToDashboard = goToDashboard,
        goToSettings = goToSettings,
        platformInfo = platformInfo,
        preferenceRepository = preferenceRepository,
        launchUrl = { launchAction(PlatformAction.OpenUrl(it)) },
        batteryOptimization = batteryOptimization,
        supportsCrashReporting = flavorConfig.isCrashReportingEnabled,
        isCleanUpRequired = legacyDirectoryManager::isCleanUpRequired,
        cleanupLegacyDirectories = legacyDirectoryManager::cleanUp,
    )

    fun proxyViewModel(
        onBack: () -> Unit,
        goToAddProxy: () -> Unit,
    ) = ProxyViewModel(
        onBack = onBack,
        goToAddProxy = goToAddProxy,
        getProxyOptions = proxyManager::all,
        selectProxyOption = proxyManager::select,
        deleteProxyOption = proxyManager::deleteCustom,
        testProxy = testProxy::invoke,
    )

    fun resultsViewModel(
        goToResult: (ResultModel.Id) -> Unit,
        goToUpload: () -> Unit,
    ) = ResultsViewModel(
        goToResult = goToResult,
        goToUpload = goToUpload,
        getResults = getResults::invoke,
        getResultsStats = resultRepository::countByFilter,
        getDescriptors = getTestDescriptors::latest,
        getNetworks = networkRepository::list,
        deleteResultsByFilter = deleteResults::byFilter,
        deleteResults = deleteResults::byIds,
        markAsViewed = resultRepository::markAllAsViewed,
        observeRunBackgroundIsRunning = runBackgroundStateManager::observeIsRunning,
    )

    fun runningViewModel(
        onBack: () -> Unit,
        goToResults: () -> Unit,
    ) = RunningViewModel(
        onBack = onBack,
        goToResults = goToResults,
        observeRunBackgroundState = runBackgroundStateManager.observeState(),
        observeTestRunErrors = runBackgroundStateManager.observeErrors(),
        cancelTestRun = runBackgroundStateManager::cancel,
        getProxyOption = proxyManager::selected,
    )

    fun runViewModel(onBack: () -> Unit) =
        RunViewModel(
            onBack = onBack,
            getTestDescriptors = getTestDescriptors::latest,
            shouldShowVpnWarning = shouldShowVpnWarning::invoke,
            preferenceRepository = preferenceRepository,
            startBackgroundRun = startSingleRunInner,
            openVpnSettings = launchAction,
        )

    fun resultViewModel(
        resultId: ResultModel.Id,
        onBack: () -> Unit,
        goToMeasurement: (MeasurementModel.Id) -> Unit,
        goToMeasurementRaw: (MeasurementModel.Id) -> Unit,
        goToUpload: () -> Unit,
        goToDashboard: () -> Unit,
    ) = ResultViewModel(
        resultId = resultId,
        onBack = onBack,
        goToMeasurement = goToMeasurement,
        goToMeasurementRaw = goToMeasurementRaw,
        goToUpload = goToUpload,
        goToDashboard = goToDashboard,
        getResult = getResult::invoke,
        observeRunBackgroundIsRunning = runBackgroundStateManager::observeIsRunning,
        markResultAsViewed = resultRepository::markAsViewed,
        startBackgroundRun = startSingleRunInner,
    )

    fun measurementViewModel(
        measurementId: MeasurementModel.Id,
        onBack: () -> Unit,
    ) = MeasurementViewModel(
        measurementId = measurementId,
        onBack = onBack,
        getMeasurement = measurementRepository::getById,
        shareUrl = { launchAction(PlatformAction.Share(it)) },
        openUrl = { launchAction(PlatformAction.OpenUrl(it)) },
        isWebViewAvailable = isWebViewAvailable,
    )

    fun measurementRawViewModel(
        measurementId: MeasurementModel.Id,
        onBack: () -> Unit,
        goToUpload: (MeasurementModel.Id) -> Unit,
        goToMeasurement: (MeasurementModel.Id) -> Unit,
    ) = MeasurementRawViewModel(
        measurementId = measurementId,
        onBack = onBack,
        goToUpload = goToUpload,
        goToMeasurement = goToMeasurement,
        getMeasurement = measurementRepository::getById,
        readFile = readFile,
        shareFile = { launchAction(it) },
    )

    fun reviewUpdatesViewModel(
        descriptorIds: List<Descriptor.Id>?,
        onBack: () -> Unit,
    ) = ReviewUpdatesViewModel(
        ids = descriptorIds,
        onBack = onBack,
        observeDescriptorsUpdateState = descriptorUpdateStateManager::observe,
        acceptDescriptorUpdate = acceptDescriptorUpdate::invoke,
        rejectDescriptorUpdate = rejectDescriptorUpdate::invoke,
    )

    fun settingsCategoryViewModel(
        categoryKey: String,
        goToSettingsForCategory: (PreferenceCategoryKey) -> Unit,
        onBack: () -> Unit,
    ) = SettingsCategoryViewModel(
        categoryKey = categoryKey,
        onBack = onBack,
        goToSettingsForCategory = goToSettingsForCategory,
        preferenceRepository = preferenceRepository,
        getSettings = getSettings::invoke,
        batteryOptimization = batteryOptimization,
    )

    fun settingsViewModel(goToSettingsForCategory: (PreferenceCategoryKey) -> Unit) =
        SettingsViewModel(
            goToSettingsForCategory = goToSettingsForCategory,
            openAppLanguageSettings = { launchAction(PlatformAction.LanguageSettings) },
            getSettings = getSettings::invoke,
            languageSupport = platformInfo.languageSupport,
        )

    fun anonymousCredentialsViewModel(onBack: () -> Unit) =
        AnonymousCredentialsViewModel(
            onBack = onBack,
            getHealth = getAnonymousCredentialsHealth::invoke,
            clearCredential = clearCredential::invoke,
            registerCredential = { prepareAnonymousCredentials() != null },
        )

    fun languageViewModel(onBack: () -> Unit) =
        LanguageViewModel(
            onBack = onBack,
            supportedLanguages = supportedLanguageTags,
            getLanguageName = getLanguageNameByCode,
            getPreference = preferenceRepository::getValueByKey,
            setPreference = preferenceRepository::setValueByKey,
        )

    fun uploadMeasurementsViewModel(
        filter: MeasurementsFilter,
        onClose: () -> Unit,
    ) = UploadMeasurementsViewModel(
        filter = filter,
        onClose = onClose,
        uploadMissingMeasurements = uploadMissingMeasurements::invoke,
    )

    fun webCategoriesViewModel(onBack: () -> Unit) =
        WebCategoriesViewModel(
            onBack = onBack,
            getPreferencesByKeys = preferenceRepository::allSettings,
            setPreferenceValuesByKeys = preferenceRepository::setValuesByKey,
        )

    fun bottomBarViewModel() =
        BottomBarViewModel(
            countAllNotViewedFlow = resultRepository::countAllNotViewedFlow,
            observeRunBackgroundIsRunning = runBackgroundStateManager::observeIsRunning,
            observeDescriptorUpdateState = descriptorUpdateStateManager::observe,
        )
}
