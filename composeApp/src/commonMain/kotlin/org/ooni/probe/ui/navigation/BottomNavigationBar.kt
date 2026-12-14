package org.ooni.probe.ui.navigation

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ooniprobe.composeapp.generated.resources.Dashboard_Tab_Label
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.Settings_Title
import ooniprobe.composeapp.generated.resources.TestResults
import ooniprobe.composeapp.generated.resources.Tests_Title
import ooniprobe.composeapp.generated.resources.ic_dashboard
import ooniprobe.composeapp.generated.resources.ic_history
import ooniprobe.composeapp.generated.resources.ic_settings
import ooniprobe.composeapp.generated.resources.ic_tests
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.probe.MAIN_NAVIGATION_SCREENS
import org.ooni.probe.ui.shared.applyIf
import org.ooni.probe.ui.shared.isHeightCompact
import org.ooni.probe.ui.theme.AppTheme

@Composable
fun BottomNavigationBar(
    state: BottomBarViewModel.State,
    navController: NavController,
) {
    val entry by navController.currentBackStackEntryAsState()

    val customMinHeightModifier =
        Modifier.applyIf(isHeightCompact()) { defaultMinSize(minHeight = 64.dp) }

    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = customMinHeightModifier,
    ) {
        MAIN_NAVIGATION_SCREENS.forEach { screen ->
            val isCurrentScreen = entry?.destination?.hasRoute(screen::class) == true
            NavigationBarItem(
                icon = {
                    NavigationBadgeBox(
                        state = state,
                        screen = screen,
                    ) {
                        if (
                            screen == Screen.Dashboard && !isCurrentScreen && state.areTestsRunning
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.padding(2.dp).size(20.dp),
                            )
                        } else {
                            Icon(
                                painterResource(screen.iconRes),
                                contentDescription = stringResource(screen.titleRes),
                            )
                        }
                    }
                },
                label = {
                    Text(
                        stringResource(screen.titleRes),
                        textAlign = TextAlign.Center,
                    )
                },
                selected = isCurrentScreen,
                onClick = { navController.navigateToMainScreen(screen) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.tertiaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
                modifier = customMinHeightModifier
                    .testTag(screen::class.simpleName.orEmpty().lowercase()),
            )
        }
    }
}

@Composable
private fun NavigationBadgeBox(
    state: BottomBarViewModel.State,
    screen: Screen,
    content: @Composable BoxScope.() -> Unit,
) {
    BadgedBox(
        badge = {
            if (
                (screen == Screen.Results && state.showNotViewedBadge) ||
                (screen == Screen.Descriptors && state.isDescriptorsReviewNecessary)
            ) {
                Badge()
            }
        },
        content = content,
    )
}

private val Screen.titleRes
    get() =
        when (this) {
            Screen.Dashboard -> Res.string.Dashboard_Tab_Label
            Screen.Descriptors -> Res.string.Tests_Title
            Screen.Results -> Res.string.TestResults
            Screen.Settings -> Res.string.Settings_Title
            else -> throw IllegalArgumentException("Only main screens allowed in bottom navigation")
        }

private val Screen.iconRes
    get() =
        when (this) {
            Screen.Dashboard -> Res.drawable.ic_dashboard
            Screen.Descriptors -> Res.drawable.ic_tests
            Screen.Results -> Res.drawable.ic_history
            Screen.Settings -> Res.drawable.ic_settings
            else -> throw IllegalArgumentException("Only main screens allowed in bottom navigation")
        }

@Preview
@Composable
fun BottomNavigationBarPreview() {
    AppTheme {
        BottomNavigationBar(
            state = BottomBarViewModel.State(),
            navController = rememberNavController(),
        )
    }
}

@Preview
@Composable
fun BottomNavigationBarWithBadgesPreview() {
    AppTheme {
        BottomNavigationBar(
            state = BottomBarViewModel.State(
                showNotViewedBadge = true,
                areTestsRunning = true,
                isDescriptorsReviewNecessary = true,
            ),
            navController = rememberNavController(),
        )
    }
}
