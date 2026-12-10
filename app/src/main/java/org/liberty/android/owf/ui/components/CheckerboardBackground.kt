package org.liberty.android.owf.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

@Composable
fun CheckerboardBackground(
    modifier: Modifier = Modifier,
    cellSize: Dp = 8.dp,
    lightColor: Color = Color(0xFFE5E7EB),
    darkColor: Color = Color(0xFFC4C9D4)
) {
    Canvas(modifier = modifier) {
        val cellPx = cellSize.toPx().coerceAtLeast(4f)
        val cols = ceil(size.width / cellPx).toInt()
        val rows = ceil(size.height / cellPx).toInt()
        drawRect(color = lightColor)
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                if ((row + col) % 2 == 1) {
                    drawRect(
                        color = darkColor,
                        topLeft = Offset(col * cellPx, row * cellPx),
                        size = Size(cellPx, cellPx)
                    )
                }
            }
        }
    }
}
