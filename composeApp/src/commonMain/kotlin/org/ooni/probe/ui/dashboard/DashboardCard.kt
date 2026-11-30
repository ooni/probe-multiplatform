package org.ooni.probe.ui.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import ooniprobe.composeapp.generated.resources.Common_Dismiss
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Action
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Description
import ooniprobe.composeapp.generated.resources.Dashboard_TestsMoved_Title
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.ic_tests
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.ooni.probe.ui.theme.AppTheme
import org.ooni.probe.ui.theme.cardTitle

@Composable
fun DashboardCard(
    title: @Composable RowScope.() -> Unit,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    startActions: @Composable () -> Unit = {},
    endActions: @Composable () -> Unit = {},
    icon: Painter? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Box {
            icon?.let {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = LocalContentColor.current.copy(alpha = 0.075f),
                    modifier = Modifier
                        .size(88.dp)
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp),
                )
            }
            Column {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(top = 16.dp, bottom = 4.dp),
                ) {
                    title()
                }
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    content()
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 0.dp)
                        .padding(horizontal = 8.dp),
                ) {
                    startActions()
                    Spacer(Modifier.weight(1f))
                    endActions()
                }
            }
        }
    }
}

@Composable
@PreviewLightDark
fun DashboardCardPreview() {
    AppTheme {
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
                TextButton(onClick = { }) {
                    Text(
                        stringResource(Res.string.Common_Dismiss),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.66f),
                    )
                }
            },
            endActions = {
                TextButton(onClick = { }) {
                    Text(stringResource(Res.string.Dashboard_TestsMoved_Action))
                }
            },
            icon = painterResource(Res.drawable.ic_tests),
        )
    }
}
