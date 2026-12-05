package org.ooni.probe.domain

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import ooniprobe.composeapp.generated.resources.Modal_Cancel
import ooniprobe.composeapp.generated.resources.Modal_Clear_Legacy_Directories
import ooniprobe.composeapp.generated.resources.Modal_Delete
import ooniprobe.composeapp.generated.resources.Modal_DoYouWantToDeleteAllTests
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.Settings_About_Label
import ooniprobe.composeapp.generated.resources.Settings_AnonymousCredentials_Label
import ooniprobe.composeapp.generated.resources.Settings_Advanced_DebugLogs
import ooniprobe.composeapp.generated.resources.Settings_Advanced_Label
import ooniprobe.composeapp.generated.resources.Settings_Advanced_RecentLogs
import ooniprobe.composeapp.generated.resources.Settings_AutomatedTesting_RunAutomatically
import ooniprobe.composeapp.generated.resources.Settings_AutomatedTesting_RunAutomatically_ChargingOnly
import ooniprobe.composeapp.generated.resources.Settings_AutomatedTesting_RunAutomatically_Description
import ooniprobe.composeapp.generated.resources.Settings_AutomatedTesting_RunAutomatically_Footer
import ooniprobe.composeapp.generated.resources.Settings_AutomatedTesting_RunAutomatically_WiFiOnly
import ooniprobe.composeapp.generated.resources.Settings_Language_Label
import ooniprobe.composeapp.generated.resources.Settings_Legacy_Storage
import ooniprobe.composeapp.generated.resources.Settings_Privacy_Label
import ooniprobe.composeapp.generated.resources.Settings_Privacy_PushNotifications
import ooniprobe.composeapp.generated.resources.Settings_Privacy_PushNotifications_Description
import ooniprobe.composeapp.generated.resources.Settings_Privacy_SendCrashReports
import ooniprobe.composeapp.generated.resources.Settings_Proxy_Label
import ooniprobe.composeapp.generated.resources.Settings_Results_DeleteOldResults
import ooniprobe.composeapp.generated.resources.Settings_Results_DeleteOldResultsThreshold
import ooniprobe.composeapp.generated.resources.Settings_Results_DeleteOldResultsThreshold_Description
import ooniprobe.composeapp.generated.resources.Settings_Results_DeleteOldResultsThreshold_Unit
import ooniprobe.composeapp.generated.resources.Settings_RunAtStartup
import ooniprobe.composeapp.generated.resources.Settings_RunAtStartup_Description
import ooniprobe.composeapp.generated.resources.Settings_ShareApp
import ooniprobe.composeapp.generated.resources.Settings_Sharing_UploadResults
import ooniprobe.composeapp.generated.resources.Settings_Sharing_UploadResults_Description
import ooniprobe.composeapp.generated.resources.Settings_Storage_Clear
import ooniprobe.composeapp.generated.resources.Settings_Storage_Label
import ooniprobe.composeapp.generated.resources.Settings_Support_Label
import ooniprobe.composeapp.generated.resources.Settings_TestOptions_Label
import ooniprobe.composeapp.generated.resources.Settings_WarmVPNInUse_Label
import ooniprobe.composeapp.generated.resources.Settings_Websites_Categories_Description
import ooniprobe.composeapp.generated.resources.Settings_Websites_Categories_Label
import ooniprobe.composeapp.generated.resources.Settings_Websites_MaxRuntimeDuration
import ooniprobe.composeapp.generated.resources.Settings_Websites_MaxRuntimeDuration_Unit
import ooniprobe.composeapp.generated.resources.Settings_Websites_MaxRuntimeEnabled
import ooniprobe.composeapp.generated.resources.Settings_Websites_MaxRuntimeEnabled_Description
import ooniprobe.composeapp.generated.resources.advanced
import ooniprobe.composeapp.generated.resources.ic_language
import ooniprobe.composeapp.generated.resources.ic_settings
import ooniprobe.composeapp.generated.resources.ic_share
import ooniprobe.composeapp.generated.resources.ic_shield_check
import ooniprobe.composeapp.generated.resources.ic_support
import ooniprobe.composeapp.generated.resources.outline_info
import ooniprobe.composeapp.generated.resources.privacy
import ooniprobe.composeapp.generated.resources.proxy
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.engine.models.WebConnectivityCategory
import org.ooni.probe.config.OrganizationConfig
import org.ooni.probe.data.models.PreferenceCategoryKey
import org.ooni.probe.data.models.PreferenceItemType
import org.ooni.probe.data.models.SettingsCategoryItem
import org.ooni.probe.data.models.SettingsItem
import org.ooni.probe.data.models.SettingsKey
import org.ooni.probe.data.repositories.PreferenceRepository
import org.ooni.probe.domain.results.DeleteOldResults
import org.ooni.probe.shared.LanguageSupport
import org.ooni.probe.shared.formatDataUsage
import org.ooni.probe.ui.settings.category.SettingsDescription
import org.ooni.probe.ui.settings.donate.DONATE_SETTINGS_ITEM
import org.ooni.probe.ui.shared.format
import kotlin.time.Duration.Companion.seconds

class GetSettings(
    private val preferencesRepository: PreferenceRepository,
    private val clearStorage: suspend (Boolean) -> Unit,
    val observeStorageUsed: () -> Flow<Long>,
    private val supportsCrashReporting: Boolean,
    private val supportsPushNotifications: Boolean = false,
    private val knownNetworkType: Boolean,
    private val knownBatteryState: Boolean,
    private val languageSupport: LanguageSupport,
    private val supportsRunAtStartup: Boolean,
    private val hasDonations: Boolean,
    private val isCleanUpRequired: () -> Flow<Boolean>,
    private val cleanupLegacyDirectories: (suspend () -> Boolean),
) {
    operator fun invoke(): Flow<List<SettingsCategoryItem>> =
        combine(
            preferencesRepository.allSettings(
                WebConnectivityCategory.entries.mapNotNull { it.settingsKey } + listOf(
                    SettingsKey.UPLOAD_RESULTS,
                    SettingsKey.AUTOMATED_TESTING_ENABLED,
                    SettingsKey.MAX_RUNTIME_ENABLED,
                    SettingsKey.MAX_RUNTIME,
                    SettingsKey.DELETE_OLD_RESULTS,
                    SettingsKey.DELETE_OLD_RESULTS_THRESHOLD,
                ),
            ),
            observeStorageUsed(),
            isCleanUpRequired(),
        ) { preferences, storageUsed, isCleanUpRequired ->
            val enabledCategoriesCount =
                WebConnectivityCategory.entries.count { preferences[it.settingsKey] == true }
            buildSettings(
                hasWebsitesDescriptor = OrganizationConfig.hasWebsitesDescriptor,
                autoRunEnabled = preferences[SettingsKey.AUTOMATED_TESTING_ENABLED] == true,
                enabledCategoriesCount = enabledCategoriesCount,
                maxRuntimeEnabled = preferences[SettingsKey.MAX_RUNTIME_ENABLED] == true,
                maxRuntime = preferences[SettingsKey.MAX_RUNTIME] as? Int,
                deleteOldResults = preferences[SettingsKey.DELETE_OLD_RESULTS] == true,
                deleteOldResultsThreshold = preferences[SettingsKey.DELETE_OLD_RESULTS_THRESHOLD] as? Int,
                storageUsed = storageUsed,
                supportsCrashReporting = supportsCrashReporting,
                supportsPushNotifications = supportsPushNotifications,
                hasDonations = hasDonations,
                isCleanUpRequired = isCleanUpRequired,
            )
        }

    private fun buildSettings(
        hasWebsitesDescriptor: Boolean,
        autoRunEnabled: Boolean,
        enabledCategoriesCount: Int,
        maxRuntimeEnabled: Boolean,
        maxRuntime: Int?,
        deleteOldResults: Boolean,
        deleteOldResultsThreshold: Int?,
        storageUsed: Long,
        supportsCrashReporting: Boolean,
        supportsPushNotifications: Boolean,
        hasDonations: Boolean,
        isCleanUpRequired: Boolean,
    ): List<SettingsCategoryItem> =
        listOfNotNull(
            SettingsCategoryItem(
                icon = Res.drawable.ic_settings,
                title = Res.string.Settings_TestOptions_Label,
                route = PreferenceCategoryKey.TEST_OPTIONS,
                settings = listOfNotNull(
                    SettingsItem(
                        title = Res.string.Settings_Sharing_UploadResults,
                        key = SettingsKey.UPLOAD_RESULTS,
                        type = PreferenceItemType.SWITCH,
                        supportingContent = {
                            Text(
                                stringResource(Res.string.Settings_Sharing_UploadResults_Description),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                    ),
                    SettingsItem(
                        title = Res.string.Settings_AutomatedTesting_RunAutomatically,
                        key = SettingsKey.AUTOMATED_TESTING_ENABLED,
                        type = PreferenceItemType.SWITCH,
                        supportingContent = {
                            Text(
                                stringResource(Res.string.Settings_AutomatedTesting_RunAutomatically_Description),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        },
                    ),
                    if (autoRunEnabled && knownNetworkType) {
                        SettingsItem(
                            title = Res.string.Settings_AutomatedTesting_RunAutomatically_WiFiOnly,
                            key = SettingsKey.AUTOMATED_TESTING_WIFIONLY,
                            type = PreferenceItemType.SWITCH,
                            enabled = autoRunEnabled,
                            indentation = 1,
                        )
                    } else {
                        null
                    },
                    if (autoRunEnabled && knownBatteryState) {
                        SettingsItem(
                            title = Res.string.Settings_AutomatedTesting_RunAutomatically_ChargingOnly,
                            key = SettingsKey.AUTOMATED_TESTING_CHARGING,
                            type = PreferenceItemType.SWITCH,
                            enabled = autoRunEnabled,
                            indentation = 1,
                        )
                    } else {
                        null
                    },
                    if (hasWebsitesDescriptor) {
                        SettingsItem(
                            title = Res.string.Settings_Websites_MaxRuntimeEnabled,
                            key = SettingsKey.MAX_RUNTIME_ENABLED,
                            type = PreferenceItemType.SWITCH,
                            supportingContent = {
                                Text(
                                    stringResource(Res.string.Settings_Websites_MaxRuntimeEnabled_Description),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                        )
                    } else {
                        null
                    },
                    if (hasWebsitesDescriptor && maxRuntimeEnabled) {
                        SettingsItem(
                            title = Res.string.Settings_Websites_MaxRuntimeDuration,
                            key = SettingsKey.MAX_RUNTIME,
                            type = PreferenceItemType.INT,
                            supportingContent = {
                                maxRuntime?.let {
                                    Text(it.coerceAtLeast(0).seconds.format(abbreviated = false))
                                }
                            },
                            indentation = 1,
                            valuePickerSupportContent = {
                                Text(stringResource(Res.string.Settings_Websites_MaxRuntimeDuration_Unit))
                            },
                        )
                    } else {
                        null
                    },
                    if (hasWebsitesDescriptor) {
                        SettingsCategoryItem(
                            title = Res.string.Settings_Websites_Categories_Label,
                            route = PreferenceCategoryKey.WEBSITES_CATEGORIES,
                            supportingContent = {
                                Text(
                                    stringResource(
                                        Res.string.Settings_Websites_Categories_Description,
                                        enabledCategoriesCount,
                                    ),
                                )
                            },
                        )
                    } else {
                        null
                    },
                ),
                footerContent = {
                    SettingsDescription(
                        Res.string.Settings_AutomatedTesting_RunAutomatically_Footer,
                    )
                },
            ),
            if (supportsCrashReporting || supportsPushNotifications) {
                SettingsCategoryItem(
                    icon = Res.drawable.privacy,
                    title = Res.string.Settings_Privacy_Label,
                    route = PreferenceCategoryKey.PRIVACY,
                    settings = buildList {
                        if (supportsCrashReporting) {
                            add(
                                SettingsItem(
                                    title = Res.string.Settings_Privacy_SendCrashReports,
                                    key = SettingsKey.SEND_CRASH,
                                    type = PreferenceItemType.SWITCH,
                                ),
                            )
                        }
                        if (supportsPushNotifications) {
                            add(
                                SettingsItem(
                                    title = Res.string.Settings_Privacy_PushNotifications,
                                    key = SettingsKey.PUSH_NOTIFICATIONS_ENABLED,
                                    type = PreferenceItemType.SWITCH,
                                    supportingContent = {
                                        Text(
                                            stringResource(Res.string.Settings_Privacy_PushNotifications_Description),
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                ),
                            )
                        }
                    },
                )
            } else {
                null
            },
            SettingsCategoryItem(
                icon = Res.drawable.ic_shield_check,
                title = Res.string.Settings_AnonymousCredentials_Label,
                route = PreferenceCategoryKey.ANONYMOUS_CREDENTIALS,
            ),
            SettingsCategoryItem(
                icon = Res.drawable.proxy,
                title = Res.string.Settings_Proxy_Label,
                route = PreferenceCategoryKey.PROXY,
            ),
            if (languageSupport != LanguageSupport.NONE) {
                SettingsCategoryItem(
                    icon = Res.drawable.ic_language,
                    title = Res.string.Settings_Language_Label,
                    route = PreferenceCategoryKey.LANGUAGE,
                )
            } else {
                null
            },
            SettingsCategoryItem(
                icon = Res.drawable.advanced,
                title = Res.string.Settings_Advanced_Label,
                route = PreferenceCategoryKey.ADVANCED,
                settings = listOfNotNull(
                    SettingsCategoryItem(
                        title = Res.string.Settings_Advanced_RecentLogs,
                        route = PreferenceCategoryKey.SEE_RECENT_LOGS,
                    ),
                    SettingsItem(
                        title = Res.string.Settings_Advanced_DebugLogs,
                        key = SettingsKey.DEBUG_LOGS,
                        type = PreferenceItemType.SWITCH,
                    ),
                    if (supportsRunAtStartup) {
                        SettingsItem(
                            title = Res.string.Settings_RunAtStartup,
                            key = SettingsKey.RUN_AT_STARTUP,
                            type = PreferenceItemType.SWITCH,
                            // While automated testing is enabled it forces run at startup on,
                            // so the control is locked. We only disable the UI here; the
                            // automated testing preferences are never modified by this feature.
                            enabled = !autoRunEnabled,
                            supportingContent = {
                                Text(
                                    stringResource(Res.string.Settings_RunAtStartup_Description),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                        )
                    } else {
                        null
                    },
                    SettingsItem(
                        title = Res.string.Settings_Storage_Label,
                        key = SettingsKey.STORAGE_SIZE,
                        type = PreferenceItemType.BUTTON,
                        supportingContent = {
                            Text(storageUsed.formatDataUsage())
                        },
                        trailingContent = {
                            var showDialog by remember { mutableStateOf(false) }
                            if (showDialog) {
                                ClearStorageDialog(onClose = { showDialog = false })
                            }

                            Button(
                                onClick = { showDialog = true },
                            ) {
                                Text(stringResource(Res.string.Settings_Storage_Clear))
                            }
                        },
                    ),
                    SettingsItem(
                        title = Res.string.Settings_WarmVPNInUse_Label,
                        key = SettingsKey.WARN_VPN_IN_USE,
                        type = PreferenceItemType.SWITCH,
                    ),
                    SettingsItem(
                        title = Res.string.Settings_Results_DeleteOldResults,
                        key = SettingsKey.DELETE_OLD_RESULTS,
                        type = PreferenceItemType.SWITCH,
                    ),
                    if (deleteOldResults) {
                        SettingsItem(
                            title = Res.string.Settings_Results_DeleteOldResultsThreshold,
                            key = SettingsKey.DELETE_OLD_RESULTS_THRESHOLD,
                            type = PreferenceItemType.INT,
                            supportingContent = {
                                val value = (
                                    deleteOldResultsThreshold
                                        ?: DeleteOldResults.DELETE_OLD_RESULTS_THRESHOLD_DEFAULT_IN_MONTHS
                                ).coerceAtLeast(1)
                                Text(
                                    pluralStringResource(
                                        Res.plurals.Settings_Results_DeleteOldResultsThreshold_Description,
                                        value,
                                        value,
                                    ),
                                )
                            },
                            valuePickerSupportContent = {
                                Text(stringResource(Res.string.Settings_Results_DeleteOldResultsThreshold_Unit))
                            },
                            indentation = 1,
                        )
                    } else {
                        null
                    },
                    if (isCleanUpRequired) {
                        SettingsItem(
                            title = Res.string.Settings_Legacy_Storage,
                            key = SettingsKey.CLEAR_LEGACY_DIRECTORIES,
                            type = PreferenceItemType.BUTTON,
                            trailingContent = {
                                var showDialog by remember { mutableStateOf(false) }
                                if (showDialog) {
                                    ClearLegacyDirectoriesDialog(onClose = { showDialog = false })
                                }
                                Button(
                                    onClick = { showDialog = true },
                                ) {
                                    Text(stringResource(Res.string.Settings_Storage_Clear))
                                }
                            },
                        )
                    } else {
                        null
                    },
                ),
            ),
            SettingsCategoryItem(
                icon = Res.drawable.ic_support,
                title = Res.string.Settings_Support_Label,
                route = PreferenceCategoryKey.SUPPORT,
            ),
            if (hasDonations) DONATE_SETTINGS_ITEM else null,
            SettingsCategoryItem(
                icon = Res.drawable.outline_info,
                title = Res.string.Settings_About_Label,
                route = PreferenceCategoryKey.ABOUT_OONI,
            ),
            if (OrganizationConfig.installUrl != null) {
                SettingsCategoryItem(
                    icon = Res.drawable.ic_share,
                    title = Res.string.Settings_ShareApp,
                    route = PreferenceCategoryKey.SHARE,
                )
            } else {
                null
            },
        )

    @Composable
    private fun ClearStorageDialog(
        onClose: () -> Unit,
        fullReset: Boolean = false,
    ) {
        val coroutine = rememberCoroutineScope()

        AlertDialog(
            onDismissRequest = { onClose() },
            text = { Text(stringResource(Res.string.Modal_DoYouWantToDeleteAllTests)) },
            confirmButton = {
                var enabled by remember { mutableStateOf(true) }
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    enabled = enabled,
                    onClick = {
                        enabled = false
                        coroutine.launch {
                            clearStorage(fullReset)
                            onClose()
                        }
                    },
                ) {
                    Text(stringResource(Res.string.Modal_Delete))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onClose() },
                ) {
                    Text(stringResource(Res.string.Modal_Cancel))
                }
            },
        )
    }

    @Composable
    private fun ClearLegacyDirectoriesDialog(onClose: () -> Unit) {
        val coroutine = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { onClose() },
            text = { Text(stringResource(Res.string.Modal_Clear_Legacy_Directories)) },
            confirmButton = {
                var enabled by remember { mutableStateOf(true) }
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    enabled = enabled,
                    onClick = {
                        enabled = false
                        coroutine.launch {
                            cleanupLegacyDirectories()
                            onClose()
                        }
                    },
                ) {
                    Text(stringResource(Res.string.Settings_Storage_Clear))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { onClose() },
                ) {
                    Text(stringResource(Res.string.Modal_Cancel))
                }
            },
        )
    }
}
