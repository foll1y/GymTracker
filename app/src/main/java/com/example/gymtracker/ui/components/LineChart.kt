package com.example.gymtracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun LineChart(
    values: List<Float>,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(170.dp),
    lineColor: Color = MaterialTheme.colorScheme.primary
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas

        val padX = 16.dp.toPx()
        val padY = 16.dp.toPx()
        val w = (size.width - padX * 2).coerceAtLeast(1f)
        val h = (size.height - padY * 2).coerceAtLeast(1f)

        // 3 horizontal subtle grid lines
        for (i in 0..2) {
            val y = padY + h * (i / 2f)
            drawLine(
                color = gridColor,
                start = Offset(padX, y),
                end = Offset(padX + w, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val minVal = values.minOrNull() ?: 0f
        val maxVal = values.maxOrNull() ?: 1f
        val range = (maxVal - minVal).takeIf { it > 0.01f } ?: 1f

        val points = values.mapIndexed { idx, v ->
            val x = if (values.size == 1) padX + w / 2f else padX + w * (idx.toFloat() / (values.size - 1))
            val norm = (v - minVal) / range
            val y = padY + h - norm * h
            Offset(x, y)
        }

        if (points.size >= 2) {
            val linePath = Path().apply {
                moveTo(points.first().x, points.first().y)
                for (i in 1 until points.size) {
                    lineTo(points[i].x, points[i].y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(points.last().x, padY + h)
                lineTo(points.first().x, padY + h)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                    startY = padY,
                    endY = padY + h
                )
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        points.forEach { pt ->
            drawCircle(color = surfaceColor, radius = 5.dp.toPx(), center = pt)
            drawCircle(color = lineColor, radius = 3.5.dp.toPx(), center = pt)
        }
    }
}
