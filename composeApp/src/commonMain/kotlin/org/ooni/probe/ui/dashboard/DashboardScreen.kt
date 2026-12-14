package org.ooni.probe.ui.dashboard

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ooniprobe.composeapp.generated.resources.Common_Dismiss
import ooniprobe.composeapp.generated.resources.Dashboard_Articles_ReadMore
import ooniprobe.composeapp.generated.resources.Dashboard_Articles_Title
import ooniprobe.composeapp.generated.resources.Dashboard_AutoRun_Disabled
import ooniprobe.composeapp.generated.resources.Dashboard_AutoRun_Enabled
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Action
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Description
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Title
import ooniprobe.composeapp.generated.resources.Dashboard_UpdatePrompt_Action
import ooniprobe.composeapp.generated.resources.Dashboard_UpdatePrompt_Description
import ooniprobe.composeapp.generated.resources.Dashboard_UpdatePrompt_Title
import ooniprobe.composeapp.generated.resources.Modal_DisableVPN_Title
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.app_name
import ooniprobe.composeapp.generated.resources.dashboard_arc
import ooniprobe.composeapp.generated.resources.ic_auto_run
import ooniprobe.composeapp.generated.resources.ic_tests
import ooniprobe.composeapp.generated.resources.ic_warning
import ooniprobe.composeapp.generated.resources.logo_probe
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.probe.config.OrganizationConfig
import org.ooni.probe.data.models.ArticleModel
import org.ooni.probe.data.models.RunBackgroundState
import org.ooni.probe.ui.articles.ArticleCard
import org.ooni.probe.ui.shared.IgnoreBatteryOptimizationDialog
import org.ooni.probe.ui.shared.ListDefaults
import org.ooni.probe.ui.shared.TestRunErrorMessages
import org.ooni.probe.ui.shared.VerticalScrollbar
import org.ooni.probe.ui.shared.isHeightCompact
import org.ooni.probe.ui.theme.AppTheme
import org.ooni.probe.ui.theme.LocalCustomColors
import org.ooni.probe.ui.theme.cardTitle
import org.ooni.probe.ui.theme.dashboardSectionTitle

@Composable
fun DashboardScreen(
    state: DashboardViewModel.State,
    onEvent: (DashboardViewModel.Event) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.background)
            .fillMaxSize(),
    ) {
        // Colorful top background with logo
        Box(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(WindowInsets.statusBars.asPaddingValues())
                .height(if (isHeightCompact()) 64.dp else 112.dp),
        ) {
            Image(
                painterResource(Res.drawable.logo_probe),
                contentDescription = stringResource(Res.string.app_name),
                modifier = Modifier
                    .padding(vertical = if (isHeightCompact()) 4.dp else 20.dp)
                    .align(Alignment.Center)
                    .height(if (isHeightCompact()) 48.dp else 72.dp),
            )
        }

        // Run Section
        Box {
            Image(
                painterResource(Res.drawable.dashboard_arc),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primaryContainer),
                modifier = Modifier.fillMaxWidth().height(32.dp),
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            ) {
                RunBackgroundStateSection(state.runBackgroundState, onEvent)

                if (state.runBackgroundState is RunBackgroundState.Idle && !isHeightCompact()) {
                    AutoRunButton(isAutoRunEnabled = state.isAutoRunEnabled, onEvent)
                }
            }
        }

        // Scrollable Content
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            val scrollState = rememberScrollState()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(scrollState)
                    .padding(bottom = 16.dp)
                    .fillMaxSize(),
            ) {
                if (state.updateRequired) {
                    UpdateRequiredBanner(onEvent)
                }

                if (state.showVpnWarning) {
                    VpnWarning()
                }

                if (state.runBackgroundState is RunBackgroundState.Idle && state.lastRun != null) {
                    LastRunCard(state.lastRun, onEvent)
                }

                if (state.showTestsMovedNotice) {
                    TestsMoved(onEvent)
                }

                StatsSection(state.stats)
                ArticlesSection(state.articles, state.showReadMoreArticles, onEvent)
            }
            VerticalScrollbar(state = scrollState, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }

    TestRunErrorMessages(
        errors = state.testRunErrors,
        onErrorDisplayed = { onEvent(DashboardViewModel.Event.ErrorDisplayed(it)) },
    )

    if (state.showIgnoreBatteryOptimizationNotice) {
        IgnoreBatteryOptimizationDialog(
            onAccepted = { onEvent(DashboardViewModel.Event.IgnoreBatteryOptimizationAccepted) },
            onDismissed = { onEvent(DashboardViewModel.Event.IgnoreBatteryOptimizationDismissed) },
        )
    }

    LifecycleResumeEffect(Unit) {
        onEvent(DashboardViewModel.Event.Resumed)
        onPauseOrDispose { onEvent(DashboardViewModel.Event.Paused) }
    }
}

@Composable
private fun AutoRunButton(
    isAutoRunEnabled: Boolean,
    onEvent: (DashboardViewModel.Event) -> Unit,
) {
    TextButton(
        onClick = { onEvent(DashboardViewModel.Event.AutoRunClicked) },
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(Res.drawable.ic_auto_run),
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp).size(16.dp),
            )
            Text(
                text = autoRunText(isAutoRunEnabled),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun autoRunText(isAutoRunEnabled: Boolean): AnnotatedString {
    val baseString = stringResource(
        if (isAutoRunEnabled) {
            Res.string.Dashboard_AutoRun_Enabled
        } else {
            Res.string.Dashboard_AutoRun_Disabled
        },
    )
    val startSection = baseString.indexOf("<i>")
    val endSection = baseString.indexOf("</i>")
    val sectionColor = if (isAutoRunEnabled) {
        LocalCustomColors.current.success
    } else {
        MaterialTheme.colorScheme.error
    }
    return if (startSection != -1 && endSection != -1 && startSection + 3 < endSection) {
        buildAnnotatedString {
            append(baseString.take(startSection))
            withStyle(style = SpanStyle(color = sectionColor)) {
                append(baseString.substring(startSection + 3, endSection))
            }
            append(baseString.substring(endSection + 4, baseString.length))
        }
    } else {
        buildAnnotatedString { append(baseString) }
    }
}

@Composable
private fun VpnWarning() {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(8.dp)) {
            Icon(
                painterResource(Res.drawable.ic_warning),
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp),
            )
            Text(stringResource(Res.string.Modal_DisableVPN_Title))
        }
    }
}

@Composable
private fun TestsMoved(onEvent: (DashboardViewModel.Event) -> Unit) {
    DashboardCard(
        title = {
            Text(
                stringResource(Res.string.Dashboard_TestsMoved_Title),
                style = MaterialTheme.typography.cardTitle,
            )
        },
        content = {
            Text(stringResource(Res.string.Dashboard_TestsMoved_Description))
        },
        startActions = {
            TextButton(onClick = { onEvent(DashboardViewModel.Event.DismissTestsMovedClicked) }) {
                Text(
                    stringResource(Res.string.Common_Dismiss),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
                )
            }
        },
        endActions = {
            TextButton(onClick = { onEvent(DashboardViewModel.Event.SeeTestsClicked) }) {
                Text(stringResource(Res.string.Dashboard_TestsMoved_Action))
            }
        },
        icon = painterResource(Res.drawable.ic_tests),
    )
}

@Composable
private fun UpdateRequiredBanner(onEvent: (DashboardViewModel.Event) -> Unit) {
    DashboardCard(
        title = {
            Text(
                stringResource(Res.string.Dashboard_UpdatePrompt_Title),
                style = MaterialTheme.typography.cardTitle,
            )
        },
        content = {
            Text(stringResource(Res.string.Dashboard_UpdatePrompt_Description))
        },
        startActions = {
            TextButton(onClick = { onEvent(DashboardViewModel.Event.UpdateDismissed) }) {
                Text(
                    stringResource(Res.string.Common_Dismiss),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
                )
            }
        },
        endActions = {
            TextButton(onClick = { onEvent(DashboardViewModel.Event.UpdateClicked) }) {
                Text(stringResource(Res.string.Dashboard_UpdatePrompt_Action))
            }
        },
        icon = painterResource(Res.drawable.ic_warning),
    )
}

@Composable
private fun ArticlesSection(
    articles: List<ArticleModel>,
    showReadMore: Boolean,
    onEvent: (DashboardViewModel.Event) -> Unit,
) {
    if (!OrganizationConfig.hasOoniNews || articles.isEmpty()) return

    HorizontalDivider(
        thickness = Dp.Hairline,
        modifier = Modifier.padding(vertical = 16.dp),
    )

    Text(
        stringResource(Res.string.Dashboard_Articles_Title),
        style = MaterialTheme.typography.dashboardSectionTitle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
    )

    Column(
        verticalArrangement = Arrangement.spacedBy(ListDefaults.ItemGap),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        articles.forEachIndexed { index, article ->
            ArticleCard(
                article = article,
                onClick = { onEvent(DashboardViewModel.Event.ArticleClicked(article)) },
                isFirst = index == 0,
                isLast = index == articles.lastIndex,
            )
        }
    }

    if (showReadMore) {
        TextButton(
            onClick = { onEvent(DashboardViewModel.Event.ReadMoreArticlesClicked) },
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Text(
                text = stringResource(Res.string.Dashboard_Articles_ReadMore),
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview
@Composable
fun DashboardScreenPreview() {
    AppTheme {
        DashboardScreen(
            state = DashboardViewModel.State(),
            onEvent = {},
        )
    }
}

@Preview
@Composable
fun VpnWarningPreview() {
    AppTheme {
        VpnWarning()
    }
}
