package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TunedCarSpec
import com.example.physics.CockpitTelemetry
import com.example.physics.DragTimerPhase
import com.example.ui.formatCore
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun DualInstrumentCluster(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    totalOdometerKm: Double,
    compactMode: Boolean,
    onArmOrResetDrag: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var blinkerOnPhase by remember { mutableStateOf(false) }
    val anyIndicator = telemetry.leftIndicatorOn || telemetry.rightIndicatorOn || telemetry.hazardsOn

    LaunchedEffect(anyIndicator) {
        if (!anyIndicator) {
            blinkerOnPhase = false
        } else {
            while (true) {
                blinkerOnPhase = !blinkerOnPhase
                delay(360L)
            }
        }
    }

    val leftFlash = blinkerOnPhase && (telemetry.leftIndicatorOn || telemetry.hazardsOn)
    val rightFlash = blinkerOnPhase && (telemetry.rightIndicatorOn || telemetry.hazardsOn)

    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.5.dp,
                color = if (telemetry.isOverRevving || telemetry.isOverheating || telemetry.isEngineBlown) RacingCrimson else MetalBorder,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF0E1828), ObsidianBg)
                    )
                )
                .padding(horizontal = 12.dp, vertical = if (compactMode) 8.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactMode) 4.dp else 8.dp)
        ) {
            // Top Signal, Temp & Fuel Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Headlight / ABS / Wheelspin / Thermal LEDs
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusLedDot(active = telemetry.engineRunning, activeColor = EmeraldCore, label = "RUN")
                    StatusLedDot(active = telemetry.headlightsOn, activeColor = ElectricCyan, label = "LGT")
                    StatusLedDot(active = telemetry.handbrakeEngaged, activeColor = RacingCrimson, label = "BRK")
                    StatusLedDot(active = telemetry.absActive || telemetry.wheelSpinIntensity > 0.1f, activeColor = AmberGlow, label = if (telemetry.absActive) "ABS" else "TCS")
                    val tempColor = when {
                        telemetry.isOverheating -> RacingCrimson
                        telemetry.engineTempC >= 103f -> AmberGlow
                        else -> ElectricCyan
                    }
                    Text(
                        text = "${telemetry.engineTempC.roundToInt()}°C",
                        style = MaterialTheme.typography.labelSmall,
                        color = tempColor,
                        fontWeight = if (telemetry.isOverheating) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 9.sp
                    )
                }

                // Turn signal arrows
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Left turn indicator",
                        tint = if (leftFlash) EmeraldCore else CarbonElevated,
                        modifier = Modifier.size(20.dp)
                    )
                    // Segmented Fuel Bar
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalGasStation,
                            contentDescription = "Fuel gauge",
                            tint = if (telemetry.fuelPercent < 0.15f) RacingCrimson else ElectricCyan,
                            modifier = Modifier.size(14.dp)
                        )
                        val segments = 6
                        val filled = ceil(telemetry.fuelPercent * segments).toInt().coerceIn(0, segments)
                        for (s in 1..segments) {
                            Box(
                                modifier = Modifier
                                    .width(7.dp)
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        when {
                                            s > filled -> CarbonElevated
                                            telemetry.fuelPercent < 0.2f -> RacingCrimson
                                            else -> ElectricCyan
                                        }
                                    )
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Right turn indicator",
                        tint = if (rightFlash) EmeraldCore else CarbonElevated,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Live +§ earnings pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(EmeraldCore.copy(alpha = 0.14f))
                        .border(1.dp, EmeraldCore.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "+§${formatCore(telemetry.sessionEarnedCore)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldCore,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Dual Circular Gauges Row
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxSpeedScale = ((car.estimatedTopSpeedKmh / 20) + 1) * 20
                val dialHeight = if (compactMode) 124.dp else minOf(maxWidth * 0.44f, 192.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Dial: Speedometer
                    SpeedometerGauge(
                        speedKmh = telemetry.speedKmh,
                        maxSpeed = maxSpeedScale.coerceAtLeast(220),
                        headlightsDim = telemetry.headlightsOn,
                        modifier = Modifier
                            .size(dialHeight)
                            .aspectRatio(1f)
                    )

                    // Center 2nd telemetry column: Boost/Drivetrain, ODO, ENG/GBX Health, Drag Timer & Warnings
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.width(if (compactMode) 82.dp else 94.dp)
                    ) {
                        if (car.maxBoostPsi > 0.1) {
                            Text(
                                text = "BST %+.1f".format(telemetry.boostPsi),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (telemetry.boostPsi > 0f) ElectricCyan else SlateMuted,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        } else {
                            Text(
                                text = car.base.drivetrain.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }

                        // Compact ENG / GBX Health Bars
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            MiniHealthBar(
                                label = "ENG",
                                pct = telemetry.engineHealthPct,
                                modifier = Modifier.weight(1f)
                            )
                            MiniHealthBar(
                                label = "GBX",
                                pct = telemetry.gearboxHealthPct,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // 0-100 & 1/4 Mile Drag Timer Box
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(CarbonSurfaceVariant.copy(alpha = 0.85f))
                                .border(
                                    width = 1.dp,
                                    color = when (telemetry.dragPhase) {
                                        DragTimerPhase.RUNNING -> ElectricCyan
                                        DragTimerPhase.FINISHED -> EmeraldCore
                                        DragTimerPhase.ARMED -> AmberGlow.copy(alpha = 0.7f)
                                        DragTimerPhase.IDLE -> MetalBorder
                                    },
                                    shape = RoundedCornerShape(7.dp)
                                )
                                .clickable(onClick = onArmOrResetDrag)
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                                .testTag("drag_timer_button")
                        ) {
                            when (telemetry.dragPhase) {
                                DragTimerPhase.IDLE -> {
                                    Text(
                                        text = "DRAG · TAP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SlateMuted,
                                        fontSize = 8.sp,
                                        maxLines = 1
                                    )
                                }
                                DragTimerPhase.ARMED -> {
                                    Text(
                                        text = "DRAG READY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberGlow,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.sp,
                                        maxLines = 1
                                    )
                                }
                                DragTimerPhase.RUNNING -> {
                                    Text(
                                        text = "%.2fs".format(telemetry.dragElapsedSec),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = if (telemetry.dragZeroToHundredSec > 0.0) {
                                            "0-100 %.2fs".format(telemetry.dragZeroToHundredSec)
                                        } else {
                                            "RUN 1/4 MI"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldCore,
                                        fontSize = 8.sp,
                                        maxLines = 1
                                    )
                                }
                                DragTimerPhase.FINISHED -> {
                                    Text(
                                        text = if (telemetry.dragZeroToHundredSec > 0.0) {
                                            "0-100 %.2fs".format(telemetry.dragZeroToHundredSec)
                                        } else {
                                            "DONE"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ElectricCyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 8.sp,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "1/4 %.2fs".format(telemetry.dragQuarterMileSec),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldCore,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Text(
                            text = "ODO %.1f".format(totalOdometerKm + telemetry.sessionDistanceKm),
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        when {
                            telemetry.shiftWarning != null -> {
                                Text(
                                    text = telemetry.shiftWarning,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RacingCrimson,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            telemetry.isStalled -> {
                                Text(
                                    text = "STALLED",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RacingCrimson,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp
                                )
                            }
                            telemetry.shiftBonusPopup != null -> {
                                Text(
                                    text = telemetry.shiftBonusPopup,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldCore,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Right Dial: Tachometer + Central Gear Readout
                    TachometerGauge(
                        rpm = telemetry.rpm,
                        redlineRpm = car.effectiveRedlineRpm,
                        gearLabel = telemetry.gearLabel,
                        isStalled = telemetry.isStalled,
                        isCranking = telemetry.isCranking,
                        isOverRevving = telemetry.isOverRevving,
                        isEngineBlown = telemetry.isEngineBlown,
                        modifier = Modifier
                            .size(dialHeight)
                            .aspectRatio(1f)
                    )
                }
            }

            StreakAndContractStrip(
                car = car,
                telemetry = telemetry,
                compactMode = compactMode
            )
        }
    }
}

@Composable
private fun StreakAndContractStrip(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    compactMode: Boolean
) {
    val contract = telemetry.activeContract
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(CarbonSurfaceVariant.copy(alpha = 0.72f))
            .border(1.dp, MetalBorder.copy(alpha = 0.65f), RoundedCornerShape(9.dp))
            .padding(horizontal = 8.dp, vertical = if (compactMode) 3.dp else 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val streakActive = telemetry.streakMultiplier > 1.01f
        val multLabel = if (car.isRental) {
            "%.2fx½".format(car.effectiveEarningMultiplier)
        } else {
            "%.2fx".format(car.effectiveEarningMultiplier)
        }
        Text(
            text = "STRK %.2fx · %s".format(telemetry.streakMultiplier, multLabel),
            style = MaterialTheme.typography.labelSmall,
            color = if (streakActive) AmberGlow else ElectricCyan,
            fontWeight = FontWeight.Bold,
            fontSize = if (compactMode) 9.sp else 10.sp,
            maxLines = 1
        )

        if (contract != null) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = contract.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = PureWhite,
                    fontSize = if (compactMode) 9.sp else 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(CarbonElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(contract.progressFraction)
                            .height(4.dp)
                            .background(ElectricCyan)
                    )
                }
                Text(
                    text = "+§${formatCore(contract.rewardCore)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldCore,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (compactMode) 9.sp else 10.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun MiniHealthBar(
    label: String,
    pct: Float,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        pct <= 35f -> RacingCrimson
        pct <= 70f -> AmberGlow
        else -> EmeraldCore
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = SlateMuted,
                fontSize = 7.sp
            )
            Text(
                text = "${pct.roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = barColor,
                fontWeight = FontWeight.Bold,
                fontSize = 7.sp
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(CarbonElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((pct / 100f).coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(barColor)
            )
        }
    }
}

@Composable
private fun StatusLedDot(active: Boolean, activeColor: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (active) activeColor else CarbonElevated)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) activeColor else SlateMuted.copy(alpha = 0.55f),
            fontSize = 9.sp
        )
    }
}

@Composable
private fun SpeedometerGauge(
    speedKmh: Float,
    maxSpeed: Int,
    headlightsDim: Boolean,
    modifier: Modifier = Modifier
) {
    val speedFrac = (speedKmh / maxSpeed).coerceIn(0f, 1f)
    val startAngle = 135f
    val totalSweep = 270f
    val ringAlpha = if (headlightsDim) 1f else 0.72f

    val sweepBrush = remember(ringAlpha) {
        Brush.sweepGradient(
            listOf(ElectricCyan.copy(alpha = ringAlpha), CobaltBlue, RacingCrimson)
        )
    }
    val textPaint = remember {
        Paint().apply {
            color = PureWhite.toArgb()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = size.minDimension * 0.055f
            val pad = strokeW * 1.4f
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            val topLeft = Offset(pad, pad)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcSize.width / 2f

            // Outer glowing ring track
            drawArc(
                color = CobaltBlue.copy(alpha = 0.25f),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Active speed sweep arc
            if (speedFrac > 0.005f) {
                drawArc(
                    brush = sweepBrush,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * speedFrac,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            // Major speed ticks & numbers
            val steps = 10
            textPaint.textSize = size.minDimension * 0.085f

            for (i in 0..steps * 2) {
                val frac = i / (steps * 2f)
                val angleDeg = startAngle + totalSweep * frac
                val angleRad = angleDeg * (PI / 180.0)
                val isMajor = i % 2 == 0
                val innerR = radius * (if (isMajor) 0.77f else 0.84f)
                val outerR = radius * 0.92f
                val tickColor = if (frac > 0.78f) RacingCrimson else ElectricCyan.copy(alpha = 0.9f)

                drawLine(
                    color = tickColor,
                    start = Offset(
                        (center.x + innerR * cos(angleRad)).toFloat(),
                        (center.y + innerR * sin(angleRad)).toFloat()
                    ),
                    end = Offset(
                        (center.x + outerR * cos(angleRad)).toFloat(),
                        (center.y + outerR * sin(angleRad)).toFloat()
                    ),
                    strokeWidth = if (isMajor) 3.2f else 1.6f
                )

                if (isMajor) {
                    val labelVal = ((maxSpeed / steps) * (i / 2))
                    val textR = radius * 0.62f
                    val tx = (center.x + textR * cos(angleRad)).toFloat()
                    val ty = (center.y + textR * sin(angleRad)).toFloat() + textPaint.textSize * 0.35f
                    drawContext.canvas.nativeCanvas.drawText("$labelVal", tx, ty, textPaint)
                }
            }

            // Needle
            val needleAngleRad = (startAngle + totalSweep * speedFrac) * (PI / 180.0)
            drawLine(
                color = RacingCrimson,
                start = Offset(
                    (center.x + radius * 0.34f * cos(needleAngleRad)).toFloat(),
                    (center.y + radius * 0.34f * sin(needleAngleRad)).toFloat()
                ),
                end = Offset(
                    (center.x + radius * 0.86f * cos(needleAngleRad)).toFloat(),
                    (center.y + radius * 0.86f * sin(needleAngleRad)).toFloat()
                ),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${speedKmh.roundToInt()}",
                style = MaterialTheme.typography.displayMedium,
                color = PureWhite,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "KM/H",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
        }
    }
}

@Composable
private fun TachometerGauge(
    rpm: Float,
    redlineRpm: Int,
    gearLabel: String,
    isStalled: Boolean,
    isCranking: Boolean,
    isOverRevving: Boolean,
    isEngineBlown: Boolean,
    modifier: Modifier = Modifier
) {
    val maxScaleK = ceil((redlineRpm * 1.25) / 1000.0).toInt().coerceAtLeast(8)
    val maxRpm = maxScaleK * 1000f
    val rpmFrac = (rpm / maxRpm).coerceIn(0f, 1f)
    val redlineFrac = (redlineRpm / maxRpm).coerceIn(0.55f, 0.88f)
    val startAngle = 135f
    val totalSweep = 270f

    val textPaint = remember {
        Paint().apply {
            color = PureWhite.toArgb()
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = size.minDimension * 0.055f
            val pad = strokeW * 1.4f
            val arcSize = Size(size.width - pad * 2, size.height - pad * 2)
            val topLeft = Offset(pad, pad)
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = arcSize.width / 2f

            // Base arc
            drawArc(
                color = CobaltBlue.copy(alpha = 0.25f),
                startAngle = startAngle,
                sweepAngle = totalSweep * redlineFrac,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Redline + over-rev zone arc
            drawArc(
                color = if (isOverRevving) RacingCrimson else RacingCrimson.copy(alpha = 0.65f),
                startAngle = startAngle + totalSweep * redlineFrac,
                sweepAngle = totalSweep * (1f - redlineFrac),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Active RPM sweep
            if (rpmFrac > 0.005f) {
                val activeColor = when {
                    isOverRevving -> RacingCrimson
                    rpmFrac >= redlineFrac * 0.94f -> RacingCrimson
                    else -> ElectricCyan
                }
                drawArc(
                    color = activeColor,
                    startAngle = startAngle,
                    sweepAngle = totalSweep * rpmFrac,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            textPaint.textSize = size.minDimension * 0.092f

            for (i in 0..maxScaleK * 2) {
                val frac = i / (maxScaleK * 2f)
                val angleDeg = startAngle + totalSweep * frac
                val angleRad = angleDeg * (PI / 180.0)
                val isMajor = i % 2 == 0
                val innerR = radius * (if (isMajor) 0.77f else 0.84f)
                val outerR = radius * 0.92f
                val tickColor = if (frac >= redlineFrac) RacingCrimson else ElectricCyan

                drawLine(
                    color = tickColor,
                    start = Offset(
                        (center.x + innerR * cos(angleRad)).toFloat(),
                        (center.y + innerR * sin(angleRad)).toFloat()
                    ),
                    end = Offset(
                        (center.x + outerR * cos(angleRad)).toFloat(),
                        (center.y + outerR * sin(angleRad)).toFloat()
                    ),
                    strokeWidth = if (isMajor) 3.2f else 1.6f
                )

                if (isMajor) {
                    val labelVal = i / 2
                    val textR = radius * 0.62f
                    val tx = (center.x + textR * cos(angleRad)).toFloat()
                    val ty = (center.y + textR * sin(angleRad)).toFloat() + textPaint.textSize * 0.35f
                    drawContext.canvas.nativeCanvas.drawText("$labelVal", tx, ty, textPaint)
                }
            }

            // Needle
            val needleAngleRad = (startAngle + totalSweep * rpmFrac) * (PI / 180.0)
            drawLine(
                color = if (isOverRevving || rpmFrac >= redlineFrac * 0.95f) AmberGlow else RacingCrimson,
                start = Offset(
                    (center.x + radius * 0.34f * cos(needleAngleRad)).toFloat(),
                    (center.y + radius * 0.34f * sin(needleAngleRad)).toFloat()
                ),
                end = Offset(
                    (center.x + radius * 0.86f * cos(needleAngleRad)).toFloat(),
                    (center.y + radius * 0.86f * sin(needleAngleRad)).toFloat()
                ),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = when {
                    isEngineBlown -> "X"
                    isCranking -> "..."
                    isStalled -> "!"
                    else -> gearLabel
                },
                style = MaterialTheme.typography.displayMedium,
                color = when {
                    isEngineBlown || isOverRevving || isStalled -> RacingCrimson
                    rpm >= redlineRpm * 0.92f -> AmberGlow
                    else -> PureWhite
                },
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (isOverRevving) "OVER-REV!" else "GEAR / x1000",
                style = MaterialTheme.typography.labelSmall,
                color = if (isOverRevving) RacingCrimson else ElectricCyan,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
fun HardwareSwitchBar(
    telemetry: CockpitTelemetry,
    transmissionMode: com.example.model.TransmissionMode,
    isMuted: Boolean,
    onToggleIgnition: () -> Unit,
    onToggleLeft: () -> Unit,
    onToggleHazards: () -> Unit,
    onToggleRight: () -> Unit,
    onToggleLights: () -> Unit,
    onToggleHandbrake: () -> Unit,
    onToggleSport: () -> Unit,
    onToggleMute: () -> Unit,
    onRefuel: () -> Unit,
    onSwapTransmissionMode: (com.example.model.TransmissionMode) -> Unit,
    twoRowCompact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val chips: List<@Composable (Modifier) -> Unit> = listOf(
        { chipMod ->
            HardwareToggleChip(
                label = if (telemetry.engineRunning) "STOP" else "START",
                active = telemetry.engineRunning || telemetry.isCranking,
                activeColor = EmeraldCore,
                inactiveColor = RacingCrimson,
                onClick = onToggleIgnition,
                modifier = chipMod.testTag("ignition_toggle_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = "Engine ignition",
                    tint = if (telemetry.engineRunning) EmeraldCore else RacingCrimson,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        { chipMod ->
            val nextMode = if (transmissionMode == com.example.model.TransmissionMode.MANUAL) {
                com.example.model.TransmissionMode.AUTOMATIC
            } else {
                com.example.model.TransmissionMode.MANUAL
            }
            HardwareToggleChip(
                label = if (transmissionMode == com.example.model.TransmissionMode.MANUAL) "MAN" else "AUTO",
                active = true,
                activeColor = ElectricCyan,
                onClick = { onSwapTransmissionMode(nextMode) },
                modifier = chipMod.testTag("tx_mode_toggle")
            ) {
                Text(
                    text = if (transmissionMode == com.example.model.TransmissionMode.MANUAL) "M" else "A",
                    style = MaterialTheme.typography.titleSmall,
                    color = ElectricCyan,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = "L",
                active = telemetry.leftIndicatorOn,
                activeColor = EmeraldCore,
                onClick = onToggleLeft,
                modifier = chipMod.testTag("left_indicator_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Left indicator",
                    tint = if (telemetry.leftIndicatorOn) EmeraldCore else SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = "HAZ",
                active = telemetry.hazardsOn,
                activeColor = AmberGlow,
                onClick = onToggleHazards,
                modifier = chipMod.testTag("hazards_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Hazard lights",
                    tint = if (telemetry.hazardsOn) AmberGlow else SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = "R",
                active = telemetry.rightIndicatorOn,
                activeColor = EmeraldCore,
                onClick = onToggleRight,
                modifier = chipMod.testTag("right_indicator_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Right indicator",
                    tint = if (telemetry.rightIndicatorOn) EmeraldCore else SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = "H-BRK",
                active = telemetry.handbrakeEngaged,
                activeColor = RacingCrimson,
                onClick = onToggleHandbrake,
                modifier = chipMod.testTag("handbrake_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.PauseCircle,
                    contentDescription = "Handbrake",
                    tint = if (telemetry.handbrakeEngaged) RacingCrimson else SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = "SPORT",
                active = telemetry.sportModeOn,
                activeColor = AmberGlow,
                onClick = onToggleSport,
                modifier = chipMod.testTag("sport_mode_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = "Sport mode",
                    tint = if (telemetry.sportModeOn) AmberGlow else SlateMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        },
        { chipMod ->
            if (telemetry.fuelPercent < 0.35f) {
                HardwareToggleChip(
                    label = "FUEL",
                    active = true,
                    activeColor = ElectricCyan,
                    onClick = onRefuel,
                    modifier = chipMod.testTag("refuel_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalGasStation,
                        contentDescription = "Refuel",
                        tint = ElectricCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                HardwareToggleChip(
                    label = "LGT",
                    active = telemetry.headlightsOn,
                    activeColor = ElectricCyan,
                    onClick = onToggleLights,
                    modifier = chipMod.testTag("headlights_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LightMode,
                        contentDescription = "Headlights",
                        tint = if (telemetry.headlightsOn) ElectricCyan else SlateMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        { chipMod ->
            HardwareToggleChip(
                label = if (isMuted) "MUTE" else "SFX",
                active = !isMuted,
                activeColor = ElectricCyan,
                onClick = onToggleMute,
                modifier = chipMod.testTag("mute_audio_button")
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Toggle engine audio",
                    tint = if (isMuted) SlateMuted else ElectricCyan,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    )

    if (twoRowCompact) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CarbonSurface)
                .border(1.dp, MetalBorder, RoundedCornerShape(14.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chips.take(5).forEach { chip -> chip(Modifier.weight(1f)) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                chips.drop(5).forEach { chip -> chip(Modifier.weight(1f)) }
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CarbonSurface)
                .border(1.dp, MetalBorder, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            chips.forEach { chip -> chip(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun HardwareToggleChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    inactiveColor: Color = MetalBorder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    val borderCol by animateColorAsState(
        targetValue = if (active) activeColor else inactiveColor,
        label = "chipBorder"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) activeColor.copy(alpha = 0.14f) else CarbonSurfaceVariant)
            .border(1.dp, borderCol.copy(alpha = if (active) 0.85f else 0.45f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(2.dp)
    ) {
        icon()
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) activeColor else SlateMuted,
            fontSize = 8.sp,
            maxLines = 1
        )
    }
}
