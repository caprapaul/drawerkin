package com.paul.launcher.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** The Material 3 corner scale: 4, 8, 12, 16 and 28 dp. */
val LauncherShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** The corners of row [index] of [count] in a grouped list: 28 dp on the outer corners of the first and last row, 4 dp elsewhere. */
fun groupShape(index: Int, count: Int): CornerBasedShape {
    val outer = LauncherShapes.extraLarge.topStart
    val inner = LauncherShapes.extraSmall.topStart
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}
