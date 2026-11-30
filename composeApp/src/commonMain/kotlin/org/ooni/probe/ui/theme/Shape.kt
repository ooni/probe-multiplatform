package org.ooni.probe.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

private val InnerCornerSize = CornerSize(2.dp)

@Composable
internal fun itemShape(
    isFirst: Boolean,
    isLast: Boolean,
    isSelected: Boolean = false,
    shape: CornerBasedShape = MaterialTheme.shapes.small,
): Shape {
    // All corners are the same in our shapes, so let's just pick a random one
    val cornerSize = shape.topStart
    val topCornerSize = when {
        isFirst || isSelected -> cornerSize
        else -> InnerCornerSize
    }
    val bottomCornerSize = when {
        isLast || isSelected -> cornerSize
        else -> InnerCornerSize
    }
    return RoundedCornerShape(
        topStart = topCornerSize,
        topEnd = topCornerSize,
        bottomStart = bottomCornerSize,
        bottomEnd = bottomCornerSize,
    )
}
