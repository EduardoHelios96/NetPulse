package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.sp
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppStrings
import com.example.model.ChannelApSpectrumItem
import com.example.model.ChannelCongestionItem
import com.example.model.PingSample
import com.example.model.SignalQuality
import com.example.model.TrafficSample
import com.example.ui.theme.JetBrainsMonoFontFamily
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
    val isEnglish = LocalAppStrings.current.language == AppLanguage.EN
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
        modifier = modifier.size(140.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 12.dp.toPx()
            val inset = strokeWidth / 2f + 4.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)

            drawArc(
                color = telemetry.gridLine,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )

            if (animatedProgress > 0.01f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.24f),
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
                text = quality.localized(isEnglish),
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
    val validData = history.filter { it > -126 }
    val dataMin = validData.minOrNull()?.toFloat() ?: -90f
    val dataMax = validData.maxOrNull()?.toFloat() ?: -30f
    val isConstant = validData.size >= 2 && (dataMax - dataMin) <= 3f

    // Adaptive scale that always preserves -30 / -60 / -90 dBm guides,
    // expanding automatically if signal exceeds bounds or highlighting flat signals.
    val minDbm = minOf(-95f, dataMin - 5f)
    val maxDbm = maxOf(-25f, dataMax + 5f)
    val range = (maxDbm - minDbm).coerceAtLeast(10f)
    val guideLevels = listOf(-30, -60, -90)
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, telemetry.gridLine),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .width(50.dp)
                    .height(112.dp),
            ) {
                val totalHeight = maxHeight
                val vPad = 8.dp
                val usableHeight = (totalHeight - vPad * 2).coerceAtLeast(1.dp)
                guideLevels.forEach { dbm ->
                    val norm = ((dbm.toFloat() - minDbm) / range).coerceIn(0f, 1f)
                    val yDp = totalHeight - vPad - (usableHeight * norm) - 7.dp
                    Text(
                        text = "$dbm dBm",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(y = yDp.coerceIn(0.dp, totalHeight - 14.dp)),
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(112.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val vPad = 8.dp.toPx()
                    val usableHeight = (size.height - vPad * 2f).coerceAtLeast(1f)

                    fun dbmToY(dbm: Float): Float {
                        val norm = ((dbm.coerceIn(minDbm, maxDbm) - minDbm) / range).coerceIn(0f, 1f)
                        return size.height - vPad - norm * usableHeight
                    }

                    guideLevels.forEach { level ->
                        val y = dbmToY(level.toFloat())
                        drawLine(
                            color = guideColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                        )
                    }

                    if (validData.isEmpty()) return@Canvas

                    if (validData.size == 1) {
                        val y = dbmToY(validData.first().toFloat())
                        drawLine(
                            color = telemetry.cyan.copy(alpha = 0.6f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 2.4.dp.toPx(),
                        )
                        drawCircle(
                            color = telemetry.cyan,
                            radius = 5.dp.toPx(),
                            center = Offset(size.width - 4.dp.toPx(), y),
                        )
                        return@Canvas
                    }

                    val stepX = size.width / (validData.size - 1).coerceAtLeast(1)
                    val linePath = Path()
                    val fillPath = Path()
                    var lastPoint = Offset.Zero

                    validData.forEachIndexed { index, rssi ->
                        val x = index * stepX
                        val y = dbmToY(rssi.toFloat())
                        lastPoint = Offset(x, y)

                        if (index == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, size.height)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        if (index == validData.lastIndex) {
                            fillPath.lineTo(x, size.height)
                            fillPath.close()
                        }
                    }

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                telemetry.cyan.copy(alpha = if (isConstant) 0.44f else 0.36f),
                                telemetry.cyan.copy(alpha = 0.04f),
                            ),
                        ),
                    )
                    drawPath(
                        path = linePath,
                        color = telemetry.cyan.copy(alpha = 0.30f),
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = linePath,
                        color = telemetry.cyan,
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    drawCircle(
                        color = telemetry.cyan.copy(alpha = 0.32f),
                        radius = 7.dp.toPx(),
                        center = lastPoint,
                    )
                    drawCircle(
                        color = telemetry.cyan,
                        radius = 4.dp.toPx(),
                        center = lastPoint,
                    )
                }

                if (validData.isNotEmpty()) {
                    Text(
                        text = "${validData.last()} dBm",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = telemetry.cyan,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = 4.dp, top = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun TrafficRealtimeChart(
    samples: List<TrafficSample>,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val isEnglish = LocalAppStrings.current.language == AppLanguage.EN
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
                text = if (isEnglish) "Max scale: ${formatBytesPerSec(maxVal)}" else "Escala máx: ${formatBytesPerSec(maxVal)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (isEnglish) "● Rx Down" else "● Rx Descarga",
                    style = MaterialTheme.typography.labelSmall,
                    color = telemetry.cyan,
                )
                Text(
                    text = if (isEnglish) "● Tx Up" else "● Tx Subida",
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
    val isEnglish = LocalAppStrings.current.language == AppLanguage.EN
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
                text = if (isEnglish) "Ceiling: ${maxLatency.toInt()} ms · Spike: 150 ms" else "Techo: ${maxLatency.toInt()} ms · Umbral pico: 150 ms",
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
                    text = if (isEnglish) "■ Loss" else "■ Pérdida",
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
    val isEnglish = LocalAppStrings.current.language == AppLanguage.EN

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

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(252.dp, 174.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 16.dp.toPx()
                val arcDiameter = 196.dp.toPx()
                val radius = arcDiameter / 2f
                val topLeft = Offset((size.width - arcDiameter) / 2f, 14.dp.toPx())
                val arcSize = Size(arcDiameter, arcDiameter)
                val center = Offset(topLeft.x + radius, topLeft.y + radius)

                // Base arc (150° to 390°)
                drawArc(
                    color = telemetry.gridLine,
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )

                // Subtle inner safe-zone ring framing the central readout
                drawArc(
                    color = telemetry.gridLine.copy(alpha = 0.7f),
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius * 0.56f, center.y - radius * 0.56f),
                    size = Size(arcDiameter * 0.56f, arcDiameter * 0.56f),
                    style = Stroke(width = 1.dp.toPx()),
                )

                // Tick marks
                val tickOuter = radius - stroke * 0.72f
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

                // Outer pointer needle: starts cleanly outside the central readout zone (0.61R..0.88R)
                // so it never touches the speed digits or labels at any value from 0 to 1000 Mbps.
                val needleAngleRad = (150.0 + 240.0 * animatedFraction) * PI / 180.0
                val needleStartRadius = radius * 0.61f
                val needleEndRadius = radius - stroke * 0.62f
                val needleStart = Offset(
                    center.x + (needleStartRadius * cos(needleAngleRad)).toFloat(),
                    center.y + (needleStartRadius * sin(needleAngleRad)).toFloat(),
                )
                val needleTip = Offset(
                    center.x + (needleEndRadius * cos(needleAngleRad)).toFloat(),
                    center.y + (needleEndRadius * sin(needleAngleRad)).toFloat(),
                )
                drawLine(
                    color = accentColor,
                    start = needleStart,
                    end = needleTip,
                    strokeWidth = 3.5.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = accentColor,
                    radius = 3.5.dp.toPx(),
                    center = needleStart,
                )
            }

            // Centered purely inside the unobstructed 0.56R dial hub
            Text(
                text = String.format(Locale.US, "%.1f", speedMbps),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 88.dp),
            )
        }

        // Readout labels placed strictly below the dial arc so needle never overlaps them
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = if (isEnglish) "Mbps · Scale ${maxScale.toInt()}" else "Mbps · Escala ${maxScale.toInt()}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
        )
        Text(
            text = phaseLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
fun ChannelCongestionChart(
    items: List<ChannelCongestionItem>,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    if (items.isEmpty()) return
    val maxScore = items.maxOfOrNull { maxOf(it.overlappingScore, it.directApCount) }?.coerceAtLeast(2) ?: 2

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            drawLine(
                color = telemetry.gridLine,
                start = Offset(0f, size.height),
                end = Offset(size.width, size.height),
                strokeWidth = 1.dp.toPx(),
            )
            val slotWidth = size.width / items.size.toFloat()
            val barWidth = (slotWidth * 0.56f).coerceIn(8.dp.toPx(), 24.dp.toPx())

            items.forEachIndexed { idx, item ->
                val centerX = slotWidth * idx + slotWidth / 2f
                val score = maxOf(item.overlappingScore, item.directApCount)
                val barHeight = ((score.toFloat() / maxScore.toFloat()) * (size.height - 16.dp.toPx()))
                    .coerceAtLeast(if (item.isCurrentChannel || item.isRecommended) 10.dp.toPx() else 4.dp.toPx())
                val color = when {
                    item.isCurrentChannel && item.overlappingScore >= 3 -> telemetry.red
                    item.isCurrentChannel -> telemetry.cyan
                    item.isRecommended -> telemetry.emerald
                    score >= 3 -> telemetry.amber.copy(alpha = 0.7f)
                    else -> telemetry.textMuted.copy(alpha = 0.55f)
                }
                drawRect(
                    color = color,
                    topLeft = Offset(centerX - barWidth / 2f, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            items.forEach { item ->
                Text(
                    text = item.channel.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        item.isCurrentChannel -> telemetry.cyan
                        item.isRecommended -> telemetry.emerald
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
fun WifiChannelSpectrumChart(
    is24Ghz: Boolean,
    apItems: List<ChannelApSpectrumItem>,
    currentChannel: Int?,
    recommendedChannel: Int?,
    emptyNoticeText: String,
    modifier: Modifier = Modifier,
) {
    val telemetry = LocalTelemetryColors.current
    val neighborColors = listOf(
        telemetry.amber,
        MaterialTheme.colorScheme.secondary,
        telemetry.red,
        MaterialTheme.colorScheme.tertiary,
    )

    val displayChannels = if (is24Ghz) {
        (1..13).toList()
    } else {
        val detected = apItems.map { it.channel }
        val extras = listOfNotNull(
            currentChannel?.takeIf { it >= 36 },
            recommendedChannel?.takeIf { it >= 36 },
        )
        val combined = (detected + extras).distinct().sorted()
        if (combined.isEmpty()) {
            listOf(36, 40, 44, 48, 149, 153, 157, 161, 165)
        } else {
            combined
        }
    }

    val minDbm = -100f
    val maxDbm = -25f
    val dbmRange = maxDbm - minDbm
    val guideLevels = listOf(-30, -50, -70, -90, -100)
    val guideColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)

    // Draw neighboring APs first, connected network last so it stands out on top
    val sortedAps = apItems.sortedBy { it.isConnectedNetwork }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, telemetry.gridLine),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .width(46.dp)
                        .height(148.dp),
                ) {
                    val totalHeight = maxHeight
                    val topPad = 8.dp
                    val bottomPad = 6.dp
                    val usableHeight = (totalHeight - topPad - bottomPad).coerceAtLeast(1.dp)
                    guideLevels.forEach { dbm ->
                        val norm = ((dbm.toFloat() - minDbm) / dbmRange).coerceIn(0f, 1f)
                        val yDp = totalHeight - bottomPad - (usableHeight * norm) - 6.dp
                        Text(
                            text = if (dbm == -30) "-30 dBm" else "$dbm",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(y = yDp.coerceIn(0.dp, totalHeight - 13.dp)),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(148.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val topPad = 8.dp.toPx()
                        val bottomPad = 6.dp.toPx()
                        val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                        val baseY = size.height - bottomPad

                        fun dbmToY(dbm: Float): Float {
                            val norm = ((dbm.coerceIn(minDbm, maxDbm) - minDbm) / dbmRange).coerceIn(0f, 1f)
                            return baseY - norm * usableHeight
                        }

                        // Horizontal dBm guide lines
                        guideLevels.forEach { level ->
                            val y = dbmToY(level.toFloat())
                            drawLine(
                                color = if (level == -100) telemetry.gridLine else guideColor,
                                start = Offset(0f, y),
                                end = Offset(size.width, y),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = if (level == -100) null else PathEffect.dashPathEffect(floatArrayOf(7f, 6f)),
                            )
                        }

                        fun channelToX(channel: Int): Float {
                            return if (is24Ghz) {
                                // Map channels 1..13 across [-0.9 .. 14.9] so side-lobes of Ch 1 & 13 stay inside frame
                                val minCh = -0.9f
                                val maxCh = 14.9f
                                ((channel - minCh) / (maxCh - minCh)) * size.width
                            } else {
                                val idx = displayChannels.indexOf(channel).coerceAtLeast(0)
                                val count = displayChannels.size.coerceAtLeast(1)
                                ((idx + 1f) / (count + 1f)) * size.width
                            }
                        }

                        // Vertical channel markers
                        displayChannels.forEach { ch ->
                            val x = channelToX(ch)
                            val highlight = ch == currentChannel || ch == recommendedChannel
                            drawLine(
                                color = when (ch) {
                                    currentChannel -> telemetry.cyan.copy(alpha = 0.45f)
                                    recommendedChannel -> telemetry.emerald.copy(alpha = 0.35f)
                                    else -> telemetry.gridLine.copy(alpha = 0.45f)
                                },
                                start = Offset(x, topPad),
                                end = Offset(x, baseY),
                                strokeWidth = if (highlight) 1.4.dp.toPx() else 0.8.dp.toPx(),
                            )
                        }

                        // Parabolic channel lobes for each detected AP
                        sortedAps.forEachIndexed { index, ap ->
                            val centerX = channelToX(ap.channel)
                            val peakY = dbmToY(ap.rssiDbm.toFloat())
                            val halfWidthPx = if (is24Ghz) {
                                val unitsPerChannel = size.width / 15.8f
                                val channelRadius = if (ap.channelWidthMhz >= 40) 3.6f else 2.0f
                                unitsPerChannel * channelRadius
                            } else {
                                val slotW = size.width / (displayChannels.size + 1).coerceAtLeast(2)
                                val scale = when {
                                    ap.channelWidthMhz >= 160 -> 1.35f
                                    ap.channelWidthMhz >= 80 -> 1.1f
                                    ap.channelWidthMhz >= 40 -> 0.88f
                                    else -> 0.65f
                                }
                                (slotW * scale).coerceAtLeast(18.dp.toPx())
                            }

                            val strokeColor = if (ap.isConnectedNetwork) {
                                telemetry.cyan
                            } else {
                                neighborColors[index % neighborColors.size]
                            }

                            val linePath = Path()
                            val fillPath = Path()
                            val steps = 28
                            for (step in 0..steps) {
                                val t = -1f + (2f * step / steps.toFloat())
                                val x = (centerX + t * halfWidthPx).coerceIn(0f, size.width)
                                val y = peakY + (baseY - peakY) * (t * t)
                                if (step == 0) {
                                    linePath.moveTo(x, y)
                                    fillPath.moveTo(x, baseY)
                                    fillPath.lineTo(x, y)
                                } else {
                                    linePath.lineTo(x, y)
                                    fillPath.lineTo(x, y)
                                }
                                if (step == steps) {
                                    fillPath.lineTo(x, baseY)
                                    fillPath.close()
                                }
                            }

                            drawPath(
                                path = fillPath,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        strokeColor.copy(alpha = if (ap.isConnectedNetwork) 0.36f else 0.14f),
                                        strokeColor.copy(alpha = 0.02f),
                                    ),
                                ),
                            )
                            drawPath(
                                path = linePath,
                                color = strokeColor.copy(alpha = if (ap.isConnectedNetwork) 0.95f else 0.62f),
                                style = Stroke(
                                    width = if (ap.isConnectedNetwork) 2.8.dp.toPx() else 1.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                            drawCircle(
                                color = strokeColor,
                                radius = if (ap.isConnectedNetwork) 4.5.dp.toPx() else 2.8.dp.toPx(),
                                center = Offset(centerX, peakY),
                            )
                        }
                    }

                    if (apItems.isEmpty()) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 12.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, telemetry.gridLine),
                        ) {
                            Text(
                                text = emptyNoticeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // X-axis channel numbers aligned with the chart pane
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 52.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val visibleLabels = if (!is24Ghz && displayChannels.size > 9) {
                    displayChannels.filterIndexed { idx, ch ->
                        idx % 2 == 0 || ch == currentChannel || ch == recommendedChannel
                    }
                } else {
                    displayChannels
                }
                visibleLabels.forEach { ch ->
                    val labelColor = when (ch) {
                        currentChannel -> telemetry.cyan
                        recommendedChannel -> telemetry.emerald
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = ch.toString(),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = if (ch == currentChannel || ch == recommendedChannel) FontWeight.Bold else FontWeight.Normal,
                        color = labelColor,
                    )
                }
            }
        }
    }
}
