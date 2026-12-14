package io.github.mgs1994.nodevigil.ui.components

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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun SparklineChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color = MaterialTheme.colorScheme.primary,
    maxValue: Float = 100f,
    showGrid: Boolean = false
) {
    if (values.size < 2) return

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(if (showGrid) 40.dp else 28.dp)
    ) {
        val w = size.width
        val h = size.height
        if (showGrid) {
            val gridColor = Color(0xFF94A3B8).copy(alpha = 0.14f)
            for (i in 1..2) {
                val y = h * (i / 3f)
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            for (j in 1..4) {
                val x = w * (j / 5f)
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            }
        }
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = w / (values.size - 1).coerceAtLeast(1)

        val points = values.mapIndexed { index, v ->
            val clamped = (v / safeMax).coerceIn(0f, 1f)
            Offset(
                x = index * stepX,
                y = h - (clamped * (h - 4f)) - 2f
            )
        }

        val strokePath = Path().apply {
            moveTo(points.first().x, points.first().y)
            for (i in 1 until points.size) {
                lineTo(points[i].x, points[i].y)
            }
        }

        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, h)
            lineTo(points.first().x, h)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )

        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 3f, cap = StrokeCap.Round)
        )
    }
}
