package org.ooni.probe

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberDialogState
import androidx.compose.ui.window.rememberWindowState
import androidx.navigation.compose.rememberNavController
import co.touchlab.kermit.Logger
import io.github.kdroidfilter.platformtools.darkmodedetector.isSystemInDarkMode
import io.github.kdroidfilter.platformtools.darkmodedetector.windows.setWindowsAdaptiveTitleBar
import io.github.vinceglb.autolaunch.AutoLaunch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import ooniprobe.composeapp.generated.resources.Dashboard_Running_Preparing_Notice
import ooniprobe.composeapp.generated.resources.Dashboard_Running_Running
import ooniprobe.composeapp.generated.resources.Dashboard_Running_Stopping_Title
import ooniprobe.composeapp.generated.resources.Desktop_ForceQuit
import ooniprobe.composeapp.generated.resources.Desktop_OpenApp
import ooniprobe.composeapp.generated.resources.Desktop_Quit
import ooniprobe.composeapp.generated.resources.Modal_Cancel
import ooniprobe.composeapp.generated.resources.Modal_Hide
import ooniprobe.composeapp.generated.resources.Modal_Quite_Description
import ooniprobe.composeapp.generated.resources.Modal_Quite_Prompt
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.Results_UploadingMissing
import ooniprobe.composeapp.generated.resources.app_name
import ooniprobe.composeapp.generated.resources.ooni_colored_logo
import ooniprobe.composeapp.generated.resources.tray_icon_dark
import ooniprobe.composeapp.generated.resources.tray_icon_dark_running
import ooniprobe.composeapp.generated.resources.tray_icon_dark_update
import ooniprobe.composeapp.generated.resources.tray_icon_light
import ooniprobe.composeapp.generated.resources.tray_icon_light_running
import ooniprobe.composeapp.generated.resources.tray_icon_light_update
import ooniprobe.composeapp.generated.resources.tray_icon_windows_dark
import ooniprobe.composeapp.generated.resources.tray_icon_windows_dark_running
import ooniprobe.composeapp.generated.resources.tray_icon_windows_dark_update
import ooniprobe.composeapp.generated.resources.tray_icon_windows_light
import ooniprobe.composeapp.generated.resources.tray_icon_windows_light_running
import ooniprobe.composeapp.generated.resources.tray_icon_windows_light_update
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.engine.models.displayName
import org.ooni.probe.background.registerWindowsUrlScheme
import org.ooni.probe.data.models.DeepLink
import org.ooni.probe.data.models.RunBackgroundState
import org.ooni.probe.domain.UploadMissingMeasurements
import org.ooni.probe.shared.DeepLinkParser
import org.ooni.probe.shared.DesktopOS
import org.ooni.probe.shared.Distribution
import org.ooni.probe.shared.InstanceManager
import org.ooni.probe.shared.MacDockVisibility
import org.ooni.probe.shared.Platform
import org.ooni.probe.shared.UpdateState
import org.ooni.probe.shared.configureBundledNativeLibraries
import org.ooni.probe.shared.createUpdateManager
import org.ooni.probe.shared.rememberAltPressedState
import org.ooni.probe.ui.theme.AppTheme
import org.ooni.probe.update.DesktopUpdateController
import java.awt.Desktop
import java.awt.Dimension
import java.awt.desktop.AppReopenedListener
import java.awt.desktop.QuitEvent
import java.awt.desktop.QuitResponse
import kotlin.time.Duration.Companion.milliseconds

fun main(args: Array<String>) {
    configureBundledNativeLibraries()
    initialization(dependencies)

    runBlocking { dependencies.localeController.applyInitialLocale() }

    val autoLaunch = AutoLaunch(appPackageName = APP_ID)
    val instanceManager = InstanceManager(dependencies.platformInfo)
    val deepLinkFlow = MutableSharedFlow<DeepLink?>(extraBufferCapacity = 1)
    val activationFlow = MutableSharedFlow<Unit?>(extraBufferCapacity = 1)

    // Create update manager and controller
    val updateManager = createUpdateManager(dependencies.platformInfo.platform)
    val updateController = DesktopUpdateController(updateManager)

    CoroutineScope(Dispatchers.IO).launch {
        instanceManager.observeUrls().collectLatest {
            deepLinkFlow.tryEmit(DeepLinkParser(it))
        }
    }

    CoroutineScope(Dispatchers.IO).launch {
        instanceManager.observeActivation().collectLatest {
            activationFlow.tryEmit(Unit)
        }
    }

    instanceManager.initialize(args)

    // Allow views above SwingPanel for the webview
    // https://github.com/JetBrains/compose-multiplatform-core/pull/915
    System.setProperty("compose.interop.blending", "true")

    // Keep the OS "run at startup" login item in sync with the user's preference,
    // and enable it automatically when automated testing is turned on.
    dependencies.observeAndConfigureRunAtStartup()

    // Initialize update controller
    updateController.initialize(CoroutineScope(Dispatchers.Default))

    application {
        val appScope = rememberCoroutineScope()
        // Register shutdown callback for update installation when applicable
        updateController.registerShutdownHandler(this)
        var isWindowVisible by remember { mutableStateOf(!autoLaunch.isStartedViaAutostart()) }
        var showQuitPrompt by remember { mutableStateOf(false) }
        val isOptionPressed by rememberAltPressedState()

        // Set initial dock visibility based on window visibility
        MacDockVisibility.setDockIconVisible(isWindowVisible)
        val deepLink by deepLinkFlow.collectAsState(null)
        val activationEvent by activationFlow.collectAsState(null)
        val runBackgroundState by dependencies.runBackgroundStateManager
            .observeState()
            .sample(500.milliseconds)
            .collectAsState(RunBackgroundState.Idle)
        val areTestsRunning by remember {
            derivedStateOf { runBackgroundState !is RunBackgroundState.Idle }
        }

        // Observe update state for UI
        val updateState by updateController.state.collectAsState(UpdateState.IDLE)
        val trayIcon = trayIcon(updateState, areTestsRunning)

        fun showWindow() {
            isWindowVisible = true
            MacDockVisibility.showDockIcon()
            if (Desktop.isDesktopSupported() &&
                Desktop
                    .getDesktop()
                    .isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)
            ) {
                Desktop.getDesktop().requestForeground(true)
            }
            updateController.checkOnForeground()
        }

        fun promptQuit() {
            showWindow()
            showQuitPrompt = true
        }

        fun hideWindow(force: Boolean = false) {
            if (!force && Distribution.current == Distribution.MacAppStore) {
                promptQuit()
            } else {
                isWindowVisible = false
                MacDockVisibility.hideDockIcon()
            }
        }

        // Show window when activation event occurs (e.g., clicking desktop icon while app is in tray)
        LaunchedEffect(activationEvent) {
            activationEvent?.let {
                showWindow()
                activationFlow.tryEmit(null) // Reset the event
            }
        }

        Window(
            onCloseRequest = { hideWindow() },
            visible = isWindowVisible,
            icon = painterResource(Res.drawable.ooni_colored_logo),
            title = stringResource(Res.string.app_name),
            state = rememberWindowState(
                size = DpSize(480.dp, 800.dp),
            ),
        ) {
            window.setWindowsAdaptiveTitleBar()
            window.minimumSize = Dimension(320, 560)
            window.maximumSize = Dimension(1024, 1024)
            val languageTag = dependencies.localeController.currentLanguageTag()

            val navController = rememberNavController()
            key(languageTag) {
                AppTheme {
                    App(
                        dependencies = dependencies,
                        deepLink = deepLink,
                        onDeeplinkHandled = {
                            showWindow()
                            deepLink?.let {
                                deepLinkFlow.tryEmit(null)
                            }
                        },
                        navController = navController,
                    )
                }
            }

            if (showQuitPrompt) {
                AppTheme {
                    DialogWindow(
                        onCloseRequest = { showQuitPrompt = false },
                        undecorated = true,
                        transparent = true,
                        resizable = false,
                        alwaysOnTop = true,
                        state = rememberDialogState(position = WindowPosition(Alignment.Center)),
                    ) {
                        QuitPromptDialog(
                            onQuit = {
                                showQuitPrompt = false
                                onQuitApplicationClicked(updateController, instanceManager).invoke()
                            },
                            onHide = {
                                showQuitPrompt = false
                                hideWindow(force = true)
                            },
                            onDismiss = {
                                showQuitPrompt = false
                            },
                        )
                    }
                }
            }
        }

        Tray(
            icon = painterResource(trayIcon),
            tooltip = stringResource(Res.string.app_name),
            menu = {
                Item(
                    text = stringResource(Res.string.app_name),
                    enabled = false,
                    onClick = {},
                )
                if (areTestsRunning) {
                    Item(
                        text = runBackgroundState.text(),
                        enabled = false,
                        onClick = {},
                    )
                }
                Separator()
                Item(
                    stringResource(Res.string.Desktop_OpenApp),
                    onClick = { showWindow() },
                )
                // Only show update UI on Mac and Windows platforms
                if (updateController.supportsUpdates()) {
                    Item(
                        text = stringResource(updateController.getMenuText()),
                        enabled = updateState != UpdateState.CHECKING_FOR_UPDATES,
                        onClick = { updateController.checkNow() },
                    )
                }
                Separator()
                if (isOptionPressed) {
                    Item(
                        stringResource(Res.string.Desktop_ForceQuit),
                        onClick = {
                            onQuitApplicationClicked(updateController, instanceManager).invoke()
                        },
                    )
                } else {
                    Item(
                        stringResource(Res.string.Desktop_Quit),
                        onClick = { promptQuit() },
                    )
                }
            },
        )

        CoroutineScope(Dispatchers.Default).launch {
            registerWindowsUrlScheme()
        }

        LaunchedEffect(Unit) {
            runCatching {
                val desktop = Desktop.getDesktop()
                if (desktop.isSupported(Desktop.Action.APP_EVENT_FOREGROUND)) {
                    desktop.addAppEventListener(AppReopenedListener { showWindow() })
                }
                if (desktop.isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
                    desktop.setQuitHandler { _: QuitEvent?, response: QuitResponse ->
                        appScope.launch {
                            hideWindow()
                        }
                        response.cancelQuit()
                    }
                }
            }.onFailure {
                Logger.w("Failed to register dock reopen listener", it)
            }
        }
    }
}

private fun ApplicationScope.onQuitApplicationClicked(
    updateController: DesktopUpdateController,
    instanceManager: InstanceManager,
): () -> Unit =
    {
        Logger.i("Application shutdown initiated")
        CoroutineScope(Dispatchers.IO).launch {
            updateController.cleanup()
            exitApplication()
            instanceManager.shutdown()
        }
    }

@Composable
private fun trayIcon(updateState: UpdateState, areTestsRunning: Boolean): DrawableResource {
    val isDarkTheme = isSystemInDarkMode()
    val isWindows =
        (dependencies.platformInfo.platform as? Platform.Desktop)?.os == DesktopOS.Windows
    val isUpdateAvailable = updateState == UpdateState.UPDATE_AVAILABLE
    val (plain, running, update) = when {
        isWindows && isDarkTheme ->
            Triple(
                Res.drawable.tray_icon_windows_dark,
                Res.drawable.tray_icon_windows_dark_running,
                Res.drawable.tray_icon_windows_dark_update,
            )
        isWindows && !isDarkTheme ->
            Triple(
                Res.drawable.tray_icon_windows_light,
                Res.drawable.tray_icon_windows_light_running,
                Res.drawable.tray_icon_windows_light_update,
            )
        !isWindows && isDarkTheme ->
            Triple(
                Res.drawable.tray_icon_dark,
                Res.drawable.tray_icon_dark_running,
                Res.drawable.tray_icon_dark_update,
            )
        else ->
            Triple(
                Res.drawable.tray_icon_light,
                Res.drawable.tray_icon_light_running,
                Res.drawable.tray_icon_light_update,
            )
    }
    return when {
        isUpdateAvailable -> update
        areTestsRunning -> running
        else -> plain
    }
}

@Composable
private fun RunBackgroundState.text(): String =
    when (this) {
        RunBackgroundState.Preparing ->
            stringResource(Res.string.Dashboard_Running_Preparing_Notice)

        is RunBackgroundState.UploadingMissingResults ->
            stringResource(
                Res.string.Results_UploadingMissing,
                (this.state as? UploadMissingMeasurements.State.Uploading)?.progressText.orEmpty(),
            )

        is RunBackgroundState.RunningTests ->
            stringResource(Res.string.Dashboard_Running_Running) + " " + testType?.displayName

        RunBackgroundState.Stopping ->
            stringResource(Res.string.Dashboard_Running_Stopping_Title)

        else ->
            ""
    }

@Composable
private fun QuitPromptDialog(
    onQuit: () -> Unit,
    onHide: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.Modal_Quite_Prompt)) },
        text = { Text(stringResource(Res.string.Modal_Quite_Description)) },
        confirmButton = {
            TextButton(onClick = onQuit) { Text(stringResource(Res.string.Desktop_Quit)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onHide) { Text(stringResource(Res.string.Modal_Hide)) }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.Modal_Cancel)) }
            }
        },
    )
}
