package org.ooni.probe

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.ooni.probe.config.AndroidUpdateMonitoring
import org.ooni.probe.config.OrganizationConfig
import org.ooni.probe.config.UpdateMonitoring
import org.ooni.probe.data.models.DeepLink
import org.ooni.probe.data.models.PlatformAction
import org.ooni.probe.data.models.PushAction
import org.ooni.probe.push.PushNotificationPresenter
import org.ooni.probe.ui.shared.showAppReview

class MainActivity : ComponentActivity() {
    private val deepLinkFlow = MutableSharedFlow<DeepLink?>(extraBufferCapacity = 1)
    private val app get() = applicationContext as AndroidApplication
    private val updateMonitoring: UpdateMonitoring = AndroidUpdateMonitoring()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Handle the launch intent only once. When the activity is recreated, or reopened from
        // Recents, Android delivers the original intent again, which would repeat its action.
        val launchIntent = intent?.takeIf { savedInstanceState == null && !it.isLaunchedFromHistory() }
        setContent {
            val deepLink by deepLinkFlow.collectAsState(null)
            val languageTag = app.dependencies.localeController.currentLanguageTag()

            val navController = rememberNavController()
            key(languageTag) {
                App(
                    dependencies = app.dependencies,
                    deepLink = deepLink,
                    onDeeplinkHandled = {
                        deepLink?.let {
                            deepLinkFlow.tryEmit(null)
                        }
                    },
                    navController = navController,
                )
            }

            LaunchedEffect(Unit) {
                if (app.dependencies.shouldShowAppReview()) {
                    showAppReview(
                        activity = this@MainActivity,
                        onShown = { app.dependencies.markAppReviewAsShown() },
                    )
                }
            }
            LaunchedEffect(launchIntent) {
                launchIntent?.let { manageIntent(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateMonitoring.onResume(this)
        // Opening the app resets the system's limit
        lifecycleScope.launch {
            app.dependencies.backgroundWorkLimit.reset()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        manageIntent(intent)
    }

    private fun Intent.isLaunchedFromHistory() = (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0

    private fun manageIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> manageOoniRun(intent)
            Intent.ACTION_SEND -> manageSend(intent)
            PushNotificationPresenter.ACTION_OPEN_PUSH_MESSAGE -> managePushMessage(intent)
            else -> return
        }
    }

    private fun managePushMessage(intent: Intent) {
        val action = PushAction.fromValue(intent.getStringExtra(PushNotificationPresenter.EXTRA_ACTION))
        val target = intent.getStringExtra(PushNotificationPresenter.EXTRA_TARGET)
        // MainActivity is exported, so validate again instead of trusting the extras
        if (target == null || !action.isValidTarget(target)) return
        when (action) {
            PushAction.None -> Unit
            PushAction.OpenUrl -> app.dependencies.launchAction(PlatformAction.OpenUrl(target))
            PushAction.RunUrls -> deepLinkFlow.tryEmit(DeepLink.RunUrls(target))
            PushAction.AddDescriptor -> deepLinkFlow.tryEmit(DeepLink.AddDescriptor(target))
        }
    }

    private fun manageSend(intent: Intent) {
        val url = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        deepLinkFlow.tryEmit(DeepLink.RunUrls(url))
    }

    private fun manageOoniRun(intent: Intent) {
        val uri = intent.data ?: return
        when (uri.host) {
            "runv2",
            OrganizationConfig.ooniRunDomain,
            -> {
                val id = uri.lastPathSegment ?: return
                deepLinkFlow.tryEmit(DeepLink.AddDescriptor(id))
            }

            else -> {
                deepLinkFlow.tryEmit(DeepLink.Error)
                Logger.e { "Unknown deep link: $uri" }
            }
        }
    }

    // Battery Optimization

    private var ignoreBatteryOptimizationCallback: (() -> Unit)? = null

    private val ignoreBatteryOptimizationContract =
        registerForActivityResult(object : ActivityResultContract<Unit, Unit>() {
            @SuppressLint("BatteryLife")
            override fun createIntent(
                context: Context,
                input: Unit,
            ) = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData("package:$packageName".toUri())

            override fun parseResult(
                resultCode: Int,
                intent: Intent?,
            ) {}
        }) { ignoreBatteryOptimizationCallback?.invoke() }

    fun requestIgnoreBatteryOptimization(callback: () -> Unit) {
        ignoreBatteryOptimizationCallback = callback
        ignoreBatteryOptimizationContract.launch(Unit)
    }
}
