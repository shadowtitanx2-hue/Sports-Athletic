package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.WelcomeBorderSoft
import com.example.ui.theme.WelcomeElectricBlue
import com.example.ui.theme.WelcomeElectricCyan
import com.example.ui.theme.WelcomeElectricVioletBright
import com.example.ui.theme.WelcomeSurfaceElevated
import com.example.ui.theme.WelcomeTextMuted
import com.example.ui.theme.WelcomeTextPrimary
import com.example.ui.theme.WelcomeTextSecondary

/**
 * Native Jetpack Compose `Canvas` charts always using `DrawScope.size` (no hardcoded screen pixels).
 */
@Composable
fun SportLineChart(
    title: String,
    points: List<Pair<String, Double>>,
    maxValue: Double = 100.0,
    lineColor: Color = WelcomeElectricCyan,
    unitSuffix: String = "",
    modifier: Modifier = Modifier
) {
    SalDarkCard(modifier = modifier) {
        Text(title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        if (points.isEmpty()) {
            Text("Sin datos suficientes en el periodo seleccionado.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
            return@SalDarkCard
        }
        val safeMax = maxOf(maxValue, points.maxOf { it.second }, 1.0)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(vertical = 8.dp)
        ) {
            val w = size.width
            val h = size.height
            val padX = 12f
            val padY = 12f
            val plotW = (w - padX * 2).coerceAtLeast(1f)
            val plotH = (h - padY * 2).coerceAtLeast(1f)

            for (i in 0..3) {
                val y = padY + plotH * (i / 3f)
                drawLine(
                    color = WelcomeBorderSoft.copy(alpha = 0.14f),
                    start = Offset(padX, y),
                    end = Offset(w - padX, y),
                    strokeWidth = 1f
                )
            }
            val stepX = if (points.size <= 1) 0f else plotW / (points.size - 1)
            val path = Path()
            val coords = points.mapIndexed { idx, (_, v) ->
                val x = if (points.size == 1) w / 2f else padX + idx * stepX
                val ratio = (v / safeMax).toFloat().coerceIn(0f, 1f)
                val y = padY + plotH * (1f - ratio)
                Offset(x, y)
            }
            coords.forEachIndexed { idx, pt ->
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            if (coords.size >= 2) {
                drawPath(path, color = lineColor, style = Stroke(width = 4f, cap = StrokeCap.Round))
            }
            coords.forEach { pt ->
                drawCircle(color = lineColor, radius = 6f, center = pt)
                drawCircle(color = WelcomeSurfaceElevated, radius = 2.5f, center = pt)
            }
        }
        val visible = if (points.size > 6) points.takeLast(6) else points
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            visible.forEach { (label, v) ->
                Column(modifier = Modifier.weight(1f)) {
                    Text(label, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${"%.1f".format(v)}$unitSuffix", color = lineColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}

data class BarSeriesItem(
    val label: String,
    val primary: Double,
    val secondary: Double = 0.0
)

@Composable
fun SportBarChart(
    title: String,
    items: List<BarSeriesItem>,
    primaryLabel: String,
    secondaryLabel: String? = null,
    primaryColor: Color = WelcomeElectricVioletBright,
    secondaryColor: Color = GoldAccent,
    modifier: Modifier = Modifier
) {
    SalDarkCard(modifier = modifier) {
        Text(title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        if (items.isEmpty()) {
            Text("Sin datos disponibles.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
            return@SalDarkCard
        }
        val maxVal = items.maxOf { maxOf(it.primary, it.secondary) }.coerceAtLeast(1.0)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .padding(vertical = 8.dp)
        ) {
            val w = size.width
            val h = size.height
            val slotW = w / items.size.coerceAtLeast(1)
            val dual = secondaryLabel != null
            items.forEachIndexed { idx, item ->
                val centerX = idx * slotW + slotW / 2f
                val barW = if (dual) (slotW * 0.34f).coerceAtMost(28f) else (slotW * 0.56f).coerceAtMost(42f)
                val h1 = (item.primary / maxVal).toFloat().coerceIn(0f, 1f) * (h - 12f)
                drawRoundRect(
                    color = primaryColor,
                    topLeft = Offset(if (dual) centerX - barW - 2f else centerX - barW / 2f, h - h1),
                    size = Size(barW, h1.coerceAtLeast(3f)),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                if (dual) {
                    val h2 = (item.secondary / maxVal).toFloat().coerceIn(0f, 1f) * (h - 12f)
                    drawRoundRect(
                        color = secondaryColor,
                        topLeft = Offset(centerX + 2f, h - h2),
                        size = Size(barW, h2.coerceAtLeast(3f)),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            items.forEach { it ->
                Text(it.label, color = WelcomeTextMuted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("■ $primaryLabel", color = primaryColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            if (secondaryLabel != null) {
                Text("■ $secondaryLabel", color = secondaryColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun SportHorizontalBars(
    title: String,
    items: List<Pair<String, Double>>,
    accent: Color = WelcomeElectricBlue,
    valueFormatter: (Double) -> String = { "%.0f".format(it) },
    modifier: Modifier = Modifier
) {
    SalDarkCard(modifier = modifier) {
        Text(title, color = WelcomeTextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        if (items.isEmpty()) {
            Text("Sin datos disponibles.", color = WelcomeTextMuted, style = MaterialTheme.typography.bodySmall)
            return@SalDarkCard
        }
        val maxVal = items.maxOf { it.second }.coerceAtLeast(1.0)
        items.forEach { (label, value) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = WelcomeTextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(valueFormatter(value), color = WelcomeTextPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                LinearProgressIndicator(
                    progress = { (value / maxVal).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = accent,
                    trackColor = WelcomeSurfaceElevated
                )
            }
        }
    }
}
