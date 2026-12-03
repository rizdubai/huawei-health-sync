package com.pixelhealth.huaweisync.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun EcgWaveformChart(
    waveformCsv: String,
    modifier: Modifier = Modifier
) {
    val samples = waveformCsv.split(",")
        .mapNotNull { it.trim().toFloatOrNull() }
        .take(1500)

    val lineColor = MaterialTheme.colorScheme.error
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        val w = size.width
        val h = size.height

        val cols = 12
        val rows = 6
        for (i in 1 until cols) {
            val x = w * i / cols
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
        }
        for (j in 1 until rows) {
            val y = h * j / rows
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        if (samples.size < 2) return@Canvas

        val minVal = samples.minOrNull() ?: 0f
        val maxVal = samples.maxOrNull() ?: 1f
        val range = (maxVal - minVal).takeIf { it > 0.0001f } ?: 1f

        val path = Path()
        samples.forEachIndexed { index, value ->
            val x = (index.toFloat() / (samples.size - 1)) * w
            val norm = (value - minVal) / range
            val y = h - (norm * h * 0.8f + h * 0.1f)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = 3f))
    }
}
