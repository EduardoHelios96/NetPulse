package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.PingSample
import com.example.model.SignalQuality
import com.example.model.TrafficSample
import com.example.ui.theme.LocalTelemetryColors
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RssiSignalGauge(
    rssiDbm: Int,
    quality: SignalQuality,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val normalized = if (rssiDbm <= -126) {
        0f
    } else {
        ((rssiDbm + 100f) / 60f).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = normalized,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 240f),
        label = "rssiGauge",
    )

    val accentColor = when (quality) {
        SignalQuality.EXCELLENT, SignalQuality.GOOD -> telemetry.emerald
        SignalQuality.FAIR -> telemetry.cyan
        SignalQuality.WEAK -> telemetry.amber
        SignalQuality.CRITICAL, SignalQuality.DISCONNECTED -> telemetry.red
    }

    Box(
        modifier = modifier.size(144.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            // Background track
            drawArc(
                color = telemetry.gridLine,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )

            // Glow & active arc
            if (animatedProgress > 0.01f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.22f),
                    startAngle = 140f,
                    sweepAngle = 260f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth + 6.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(telemetry.red, telemetry.amber, telemetry.cyan, telemetry.emerald),
                    ),
                    startAngle = 140f,
                    sweepAngle = 260f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (rssiDbm <= -126) "--" else "$rssiDbm",
                style = MaterialTheme.typography.headlineMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "dBm",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = quality.label,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
fun RssiSparklineChart(
    history: List<Int>,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
    ) {
        val gridLines = 3
        for (i in 0..gridLines) {
            val y = size.height * (i / gridLines.toFloat())
            drawLine(
                color = telemetry.gridLine,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        if (history.size < 2) return@Canvas

        val minDbm = -95f
        val maxDbm = -35f
        val range = maxDbm - minDbm
        val stepX = size.width / (history.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()

        history.forEachIndexed { index, rssi ->
            val x = index * stepX
            val clamped = rssi.toFloat().coerceIn(minDbm, maxDbm)
            val norm = (clamped - minDbm) / range
            val y = size.height - (norm * (size.height - 12.dp.toPx()) + 6.dp.toPx())

            if (index == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (index == history.lastIndex) {
                fillPath.lineTo(x, size.height)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(telemetry.cyan.copy(alpha = 0.28f), Color.Transparent),
            ),
        )
        drawPath(
            path = linePath,
            color = telemetry.cyan,
            style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun TrafficRealtimeChart(
    samples: List<TrafficSample>,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val maxVal = samples.maxOfOrNull { maxOf(it.rxBytesPerSec, it.txBytesPerSec) }
        ?.coerceAtLeast(1024L) ?: 1024L

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Escala máx: ${formatBytesPerSec(maxVal)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "● Rx Descarga",
                    style = MaterialTheme.typography.labelSmall,
                    color = telemetry.cyan,
                )
                Text(
                    text = "● Tx Subida",
                    style = MaterialTheme.typography.labelSmall,
                    color = telemetry.emerald,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp),
        ) {
            val rows = 4
            for (i in 0..rows) {
                val y = size.height * (i / rows.toFloat())
                drawLine(
                    color = telemetry.gridLine,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            if (samples.size < 2) return@Canvas

            val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
            val rxPath = Path()
            val rxFill = Path()
            val txPath = Path()
            val txFill = Path()

            samples.forEachIndexed { index, sample ->
                val x = index * stepX
                val rxNorm = (sample.rxBytesPerSec.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val txNorm = (sample.txBytesPerSec.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
                val rxY = size.height - (rxNorm * (size.height - 12.dp.toPx()) + 4.dp.toPx())
                val txY = size.height - (txNorm * (size.height - 12.dp.toPx()) + 4.dp.toPx())

                if (index == 0) {
                    rxPath.moveTo(x, rxY)
                    rxFill.moveTo(x, size.height)
                    rxFill.lineTo(x, rxY)
                    txPath.moveTo(x, txY)
                    txFill.moveTo(x, size.height)
                    txFill.lineTo(x, txY)
                } else {
                    rxPath.lineTo(x, rxY)
                    rxFill.lineTo(x, rxY)
                    txPath.lineTo(x, txY)
                    txFill.lineTo(x, txY)
                }

                if (index == samples.lastIndex) {
                    rxFill.lineTo(x, size.height)
                    rxFill.close()
                    txFill.lineTo(x, size.height)
                    txFill.close()
                }
            }

            drawPath(
                path = rxFill,
                brush = Brush.verticalGradient(
                    colors = listOf(telemetry.cyan.copy(alpha = 0.25f), Color.Transparent),
                ),
            )
            drawPath(
                path = txFill,
                brush = Brush.verticalGradient(
                    colors = listOf(telemetry.emerald.copy(alpha = 0.18f), Color.Transparent),
                ),
            )
            drawPath(
                path = rxPath,
                color = telemetry.cyan,
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawPath(
                path = txPath,
                color = telemetry.emerald,
                style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

@Composable
fun StabilityLatencyChart(
    samples: List<PingSample>,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val maxLatency = (samples.mapNotNull { it.latencyMs }.maxOrNull() ?: 100.0)
        .coerceAtLeast(180.0)
        .toFloat()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Techo: ${maxLatency.toInt()} ms · Umbral pico: 150 ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "— Ping",
                    style = MaterialTheme.typography.labelSmall,
                    color = telemetry.cyan,
                )
                Text(
                    text = "■ Pérdida",
                    style = MaterialTheme.typography.labelSmall,
                    color = telemetry.red,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp),
        ) {
            val rows = 4
            for (i in 0..rows) {
                val y = size.height * (i / rows.toFloat())
                drawLine(
                    color = telemetry.gridLine,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            // 150 ms threshold dashed line
            val thresholdY = size.height - ((150f / maxLatency).coerceIn(0f, 1f) * (size.height - 14.dp.toPx()) + 7.dp.toPx())
            drawLine(
                color = telemetry.amber.copy(alpha = 0.65f),
                start = Offset(0f, thresholdY),
                end = Offset(size.width, thresholdY),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
            )

            if (samples.isEmpty()) return@Canvas

            val stepX = if (samples.size <= 1) size.width else size.width / (samples.size - 1).toFloat()
            val barWidth = (stepX * 0.45f).coerceIn(4.dp.toPx(), 12.dp.toPx())

            var currentPath = Path()
            var pathStarted = false

            samples.forEachIndexed { index, sample ->
                val x = if (samples.size == 1) size.width / 2f else index * stepX

                if (sample.isLost || sample.latencyMs == null) {
                    if (pathStarted) {
                        drawPath(
                            path = currentPath,
                            color = telemetry.cyan,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                        currentPath = Path()
                        pathStarted = false
                    }
                    // Red vertical loss bar + red top indicator dot
                    drawRect(
                        color = telemetry.red.copy(alpha = 0.35f),
                        topLeft = Offset(x - barWidth / 2f, 0f),
                        size = Size(barWidth, size.height),
                    )
                    drawLine(
                        color = telemetry.red,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 2.dp.toPx(),
                    )
                    drawCircle(
                        color = telemetry.red,
                        radius = 4.5.dp.toPx(),
                        center = Offset(x, 8.dp.toPx()),
                    )
                } else {
                    val norm = (sample.latencyMs.toFloat() / maxLatency).coerceIn(0f, 1f)
                    val y = size.height - (norm * (size.height - 14.dp.toPx()) + 7.dp.toPx())
                    if (!pathStarted) {
                        currentPath.moveTo(x, y)
                        pathStarted = true
                    } else {
                        currentPath.lineTo(x, y)
                    }
                    if (sample.isHighLatencySpike) {
                        drawCircle(
                            color = telemetry.amber,
                            radius = 4.dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                }
            }

            if (pathStarted) {
                drawPath(
                    path = currentPath,
                    color = telemetry.cyan,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

@Composable
fun SpeedometerGauge(
    speedMbps: Double,
    phaseLabel: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    // Adaptive dynamic scale: 0..100 or 0..300 or 0..1000 Mbps
    val maxScale = when {
        speedMbps > 300.0 -> 1000f
        speedMbps > 100.0 -> 300f
        else -> 100f
    }
    val targetFraction = (speedMbps.toFloat() / maxScale).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 180f),
        label = "speedometerNeedle",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .size(240.dp, 195.dp),
        ) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2f + 10.dp.toPx()
            val arcDiameter = minOf(size.width - inset * 2f, (size.height - inset) * 1.45f)
            val topLeft = Offset((size.width - arcDiameter) / 2f, 14.dp.toPx())
            val arcSize = Size(arcDiameter, arcDiameter)

            // Base arc
            drawArc(
                color = telemetry.gridLine,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )

            // Tick marks
            val center = Offset(topLeft.x + arcDiameter / 2f, topLeft.y + arcDiameter / 2f)
            val tickOuter = arcDiameter / 2f - stroke * 0.75f
            val tickInner = tickOuter - 8.dp.toPx()
            for (i in 0..12) {
                val angleDeg = 150.0 + (240.0 * i / 12.0)
                val rad = angleDeg * PI / 180.0
                val start = Offset(
                    center.x + (tickInner * cos(rad)).toFloat(),
                    center.y + (tickInner * sin(rad)).toFloat(),
                )
                val end = Offset(
                    center.x + (tickOuter * cos(rad)).toFloat(),
                    center.y + (tickOuter * sin(rad)).toFloat(),
                )
                drawLine(
                    color = if (i <= (animatedFraction * 12).toInt()) accentColor else telemetry.textMuted,
                    start = start,
                    end = end,
                    strokeWidth = if (i % 3 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(),
                )
            }

            // Progress sweep glow
            if (animatedFraction > 0.005f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.22f),
                    startAngle = 150f,
                    sweepAngle = 240f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke + 8.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    brush = Brush.horizontalGradient(listOf(telemetry.cyan, accentColor)),
                    startAngle = 150f,
                    sweepAngle = 240f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }

            // Needle
            val needleAngleRad = (150.0 + 240.0 * animatedFraction) * PI / 180.0
            val needleLen = arcDiameter / 2f - stroke * 1.4f
            val tip = Offset(
                center.x + (needleLen * cos(needleAngleRad)).toFloat(),
                center.y + (needleLen * sin(needleAngleRad)).toFloat(),
            )
            drawLine(
                color = accentColor,
                start = center,
                end = tip,
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = accentColor,
                radius = 6.dp.toPx(),
                center = center,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 68.dp),
        ) {
            Text(
                text = String.format(Locale.US, "%.1f", speedMbps),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Mbps · Escala ${maxScale.toInt()}",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
            )
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
