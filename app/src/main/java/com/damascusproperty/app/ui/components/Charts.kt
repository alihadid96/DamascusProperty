package com.damascusproperty.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.damascusproperty.app.ui.LocalStr

data class Series(val name: String, val color: Color, val points: List<Pair<Long, Double>>)

val chartColors = listOf(Color(0xFF13294B), Color(0xFF0E8A6A), Color(0xFFB8913A), Color(0xFFB04A5A), Color(0xFF5B6BBF))

/** Simple time-series line chart (price history, market medians). */
@Composable
fun LineChart(series: List<Series>, modifier: Modifier = Modifier, format: (Double) -> String) {
    val s = LocalStr.current
    val all = series.flatMap { it.points }
    if (all.size < 2) {
        Text(s.t("Not enough history yet — the chart fills in as the collector keeps running.", "لا توجد بيانات تاريخية كافية بعد — يكتمل الرسم مع استمرار الجمع."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(vertical = 8.dp))
        return
    }
    val minX = all.minOf { it.first }; val maxX = all.maxOf { it.first }
    val minY = all.minOf { it.second }; val maxY = all.maxOf { it.second }
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier) {
        Row {
            Column(Modifier.height(150.dp).padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(format(maxY), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(format((maxY + minY) / 2), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(format(minY), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Canvas(Modifier.weight(1f).height(150.dp)) {
                val w = size.width; val h = size.height
                for (i in 0..2) drawLine(grid, Offset(0f, h * i / 2f), Offset(w, h * i / 2f), 1f)
                val dx = (maxX - minX).toFloat().coerceAtLeast(1f)
                val dy = (maxY - minY).toFloat().let { if (it == 0f) 1f else it }
                for (se in series) {
                    if (se.points.isEmpty()) continue
                    val path = Path()
                    se.points.sortedBy { it.first }.forEachIndexed { i, (x, y) ->
                        val px = if (maxX == minX) w / 2 else (x - minX) / dx * w
                        val py = h - ((y - minY).toFloat() / dy) * h * 0.9f - h * 0.05f
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        drawCircle(se.color, 4f, Offset(px, py))
                    }
                    drawPath(path, se.color, style = Stroke(width = 4f, cap = StrokeCap.Round))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(s.date(java.time.Instant.ofEpochMilli(minX).toString()), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(s.date(java.time.Instant.ofEpochMilli(maxX).toString()), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (series.size > 1) Legend(series.map { it.name to it.color })
    }
}

@Composable
fun Legend(items: List<Pair<String, Color>>) {
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { (n, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(c))
                Spacer(Modifier.width(4.dp))
                Text(n, fontSize = 11.sp)
            }
        }
    }
}

/** Horizontal bars with labels — counts by type, size buckets, coverage. */
@Composable
fun Bars(entries: List<Pair<String, Double>>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.secondary,
         valueText: (Double) -> String = { LocalStrNumber(it) }) {
    val max = entries.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1.0
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        entries.forEach { (label, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, fontSize = 12.sp, modifier = Modifier.width(110.dp), maxLines = 1)
                Box(Modifier.weight(1f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0.02f, 1f)).height(14.dp).clip(RoundedCornerShape(4.dp)).background(color))
                }
                Text(valueText(v), fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp).width(56.dp), maxLines = 1)
            }
        }
    }
}

private fun LocalStrNumber(v: Double): String = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(v.toLong())
