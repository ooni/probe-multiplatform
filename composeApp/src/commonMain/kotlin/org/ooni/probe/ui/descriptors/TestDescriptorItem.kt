package org.ooni.probe.ui.descriptors

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDateTime
import ooniprobe.composeapp.generated.resources.Res
import ooniprobe.composeapp.generated.resources.ic_chevron_right
import ooniprobe.composeapp.generated.resources.ooni_empty_state
import org.jetbrains.compose.resources.painterResource
import org.ooni.probe.data.models.Descriptor
import org.ooni.probe.data.models.DescriptorItem
import org.ooni.probe.data.models.UpdateStatus
import org.ooni.probe.ui.shared.DISABLED_ALPHA
import org.ooni.probe.ui.shared.ExpiredChip
import org.ooni.probe.ui.shared.ListDefaults
import org.ooni.probe.ui.shared.UpdatesChip
import org.ooni.probe.ui.theme.AppTheme
import org.ooni.probe.ui.theme.itemShape

@Composable
fun TestDescriptorItem(
    item: DescriptorItem,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
    onUpdateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentAlpha = if (item.enabled) 1f else DISABLED_ALPHA
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = itemShape(isFirst, isLast),
        modifier = modifier
            .testTag(item.key)
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Icon(
                painter = painterResource(item.icon ?: Res.drawable.ooni_empty_state),
                contentDescription = null,
                tint = item.color ?: Color.Unspecified,
                modifier = Modifier
                    .size(24.dp)
                    .alpha(contentAlpha),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    item.title(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alpha(contentAlpha),
                )
                item.shortDescription()?.let { shortDescription ->
                    Text(
                        shortDescription,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (item.updateStatus is UpdateStatus.Updatable) {
                UpdatesChip(onClick = onUpdateClick)
            }
            if (item.isExpired) {
                ExpiredChip()
            }
            Icon(
                painter = painterResource(Res.drawable.ic_chevron_right),
                contentDescription = null,
            )
        }
    }
}

@PreviewLightDark
@Composable
fun TestDescriptorItemPreview() {
    val items = listOf(
        DescriptorItem(
            descriptor = Descriptor(
                id = Descriptor.Id("00104"),
                name = "Websites",
                shortDescription = "Test the blocking of websites",
            ),
        ),
        DescriptorItem(
            descriptor = Descriptor(
                id = Descriptor.Id("1001"),
                name = "Custom test with a very long name that should be ellipsized",
                shortDescription = "An installed test with an update available",
            ),
            updateStatus = UpdateStatus.Updatable(
                updatedDescriptor = Descriptor(id = Descriptor.Id("1001"), name = "Custom test"),
            ),
        ),
        DescriptorItem(
            descriptor = Descriptor(
                id = Descriptor.Id("1002"),
                name = "Expired test",
                expirationDate = LocalDateTime(2020, 1, 1, 0, 0),
            ),
            enabled = false,
        ),
    )
    AppTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(ListDefaults.ItemGap),
            modifier = Modifier.padding(16.dp),
        ) {
            items.forEachIndexed { index, item ->
                TestDescriptorItem(
                    item = item,
                    isFirst = index == 0,
                    isLast = index == items.lastIndex,
                    onClick = {},
                    onUpdateClick = {},
                )
            }
        }
    }
}
