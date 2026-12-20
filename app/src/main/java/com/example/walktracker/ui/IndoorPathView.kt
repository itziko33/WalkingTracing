package com.example.walktracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.walktracker.PdrPoint
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Draws the indoor (dead-reckoning) path on a metre grid, north up. */
@Composable
fun IndoorPathView(path: List<PdrPoint>, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(
        modifier
            .background(Color(0xFFF3F4F6), RoundedCornerShape(12.dp))
            .clipToBounds()
    ) {
        if (path.isEmpty()) return@Canvas

        val pad = 32.dp.toPx()
        val minX = path.minOf { it.x }; val maxX = path.maxOf { it.x }
        val minY = path.minOf { it.y }; val maxY = path.maxOf { it.y }
        val spanM = max(max(maxX - minX, maxY - minY), 10f)          // show at least 10 m
        val scale = min(size.width - 2 * pad, size.height - 2 * pad) / spanM   // px per metre
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f

        fun toPx(x: Float, y: Float) =
            Offset(size.width / 2f + (x - cx) * scale, size.height / 2f - (y - cy) * scale)

        // Grid
        val grid = niceStep(spanM / 5f)
        val left = cx - size.width / 2f / scale;  val right = cx + size.width / 2f / scale
        val bottom = cy - size.height / 2f / scale; val top = cy + size.height / 2f / scale
        val gridColor = Color(0xFFDDE1E6)
        var gx = floor(left / grid) * grid
        while (gx <= ceil(right / grid) * grid) {
            val px = toPx(gx, 0f).x
            drawLine(gridColor, Offset(px, 0f), Offset(px, size.height), 1.dp.toPx())
            gx += grid
        }
        var gy = floor(bottom / grid) * grid
        while (gy <= ceil(top / grid) * grid) {
            val py = toPx(0f, gy).y
            drawLine(gridColor, Offset(0f, py), Offset(size.width, py), 1.dp.toPx())
            gy += grid
        }

        // Path
        if (path.size > 1) {
            val line = Path().apply {
                val s = toPx(path[0].x, path[0].y)
                moveTo(s.x, s.y)
                for (i in 1 until path.size) {
                    val p = toPx(path[i].x, path[i].y)
                    lineTo(p.x, p.y)
                }
            }
            drawPath(
                line, Color(0xFF1E88E5),
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
        drawCircle(Color(0xFF43A047), 7.dp.toPx(), toPx(path.first().x, path.first().y))
        drawCircle(Color(0xFFD32F2F), 7.dp.toPx(), toPx(path.last().x, path.last().y))

        // Labels
        drawText(
            textMeasurer, "grid ${grid.toInt()} m",
            topLeft = Offset(12.dp.toPx(), size.height - 28.dp.toPx()),
            style = TextStyle(color = Color.Gray, fontSize = 12.sp)
        )
        drawText(
            textMeasurer, "↑ start direction",
            topLeft = Offset(size.width - 130.dp.toPx(), 12.dp.toPx()),
            style = TextStyle(color = Color(0xFFD32F2F), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        )
    }
}

private fun niceStep(raw: Float): Float =
    listOf(1f, 2f, 5f, 10f, 20f, 50f, 100f, 200f).firstOrNull { it >= raw } ?: 500f