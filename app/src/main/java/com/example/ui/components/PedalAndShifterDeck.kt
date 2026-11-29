package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.physics.AutoGate
import com.example.physics.CockpitTelemetry
import com.example.physics.PedalInput
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PedalType { CLUTCH, BRAKE, THROTTLE }

private data class HGateColumn(
    val topGear: Int?,    // -1 for R, 1..N for forward gears
    val bottomGear: Int?
)

private fun buildHGateLayout(forwardGearCount: Int): List<HGateColumn> {
    return when {
        forwardGearCount <= 4 -> listOf(
            HGateColumn(topGear = 1, bottomGear = 2),
            HGateColumn(topGear = 3, bottomGear = 4),
            HGateColumn(topGear = null, bottomGear = -1)
        )
        forwardGearCount == 5 -> listOf(
            HGateColumn(topGear = 1, bottomGear = 2),
            HGateColumn(topGear = 3, bottomGear = 4),
            HGateColumn(topGear = 5, bottomGear = -1)
        )
        forwardGearCount == 6 -> listOf(
            HGateColumn(topGear = -1, bottomGear = null),
            HGateColumn(topGear = 1, bottomGear = 2),
            HGateColumn(topGear = 3, bottomGear = 4),
            HGateColumn(topGear = 5, bottomGear = 6)
        )
        else -> listOf(
            HGateColumn(topGear = -1, bottomGear = null),
            HGateColumn(topGear = 1, bottomGear = 2),
            HGateColumn(topGear = 3, bottomGear = 4),
            HGateColumn(topGear = 5, bottomGear = 6),
            HGateColumn(topGear = 7, bottomGear = null)
        )
    }
}

private fun gearDisplayLabel(gear: Int): String = when (gear) {
    -1 -> "R"
    0 -> "N"
    else -> "$gear"
}

@Composable
fun TwoThumbDrivingDeck(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    clutchWarning: Boolean,
    pedalInput: PedalInput,
    onPedalInputChange: (PedalInput) -> Unit,
    onSelectManualGear: (Int) -> Boolean,
    onSelectAutoGate: (AutoGate) -> Unit,
    onClutchWarning: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isManual = car.transmissionMode == TransmissionMode.MANUAL

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left-Thumb & Center-Right Pedals: Clutch (Manual only), Brake, Throttle
        MultiTouchPedalDeck(
            transmissionMode = car.transmissionMode,
            pedalInput = pedalInput,
            onPedalInputChange = onPedalInputChange,
            modifier = Modifier
                .weight(if (isManual) 0.57f else 0.74f)
                .fillMaxHeight()
        )

        // Right-Thumb Interactive Gear Shift Lever (H-Pattern for Manual, P-R-N-D-S for Auto)
        GearShiftLever(
            car = car,
            telemetry = telemetry,
            clutchWarning = clutchWarning,
            onSelectManualGear = onSelectManualGear,
            onSelectAutoGate = onSelectAutoGate,
            onClutchWarning = onClutchWarning,
            modifier = Modifier
                .weight(if (isManual) 0.43f else 0.26f)
                .widthIn(min = if (isManual) 136.dp else 90.dp, max = if (isManual) 260.dp else 130.dp)
                .fillMaxHeight()
        )
    }
}

@Composable
fun GearShiftLever(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    clutchWarning: Boolean,
    onSelectManualGear: (Int) -> Boolean,
    onSelectAutoGate: (AutoGate) -> Unit,
    onClutchWarning: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isManual = car.transmissionMode == TransmissionMode.MANUAL
    val hColumns = remember(car.base.gearRatios.size) {
        buildHGateLayout(car.base.gearRatios.size)
    }

    val isGrinding = isManual && (telemetry.shiftWarning?.startsWith("GRIND") == true)
    val accentColor = when {
        telemetry.isGearboxBlown && !car.isElectric -> RacingCrimson
        isGrinding -> RacingCrimson
        clutchWarning && isManual -> RacingCrimson
        isManual && telemetry.numericGear == -1 -> RacingCrimson
        isManual && telemetry.numericGear == 0 -> AmberGlow
        isManual -> ElectricCyan
        telemetry.autoGate == AutoGate.PARK -> SlateMuted
        telemetry.autoGate == AutoGate.REVERSE -> RacingCrimson
        telemetry.autoGate == AutoGate.NEUTRAL -> AmberGlow
        telemetry.autoGate == AutoGate.DRIVE -> EmeraldCore
        else -> ElectricCyan
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A0E16))
            .border(
                width = if (clutchWarning || isGrinding || (telemetry.isGearboxBlown && !car.isElectric)) 2.dp else 1.5.dp,
                color = if (clutchWarning || isGrinding || (telemetry.isGearboxBlown && !car.isElectric)) RacingCrimson else MetalBorder,
                shape = RoundedCornerShape(18.dp)
            )
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .testTag("gear_shift_lever")
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        telemetry.isGearboxBlown && !car.isElectric -> "GBX BLOWN"
                        isGrinding -> "GRIND!"
                        clutchWarning && isManual -> "HOLD CLUTCH!"
                        isManual -> "H-GATE"
                        else -> "AUTO GATE"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (clutchWarning || isGrinding || (telemetry.isGearboxBlown && !car.isElectric)) RacingCrimson else SlateMuted,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    maxLines = 1
                )
                Text(
                    text = telemetry.gearLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            if (isManual) {
                HPatternShiftGate(
                    columns = hColumns,
                    activeGear = telemetry.numericGear,
                    knobColor = accentColor,
                    onSelectManualGear = onSelectManualGear,
                    onClutchWarning = onClutchWarning,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                AutoShiftGate(
                    activeGate = telemetry.autoGate,
                    knobColor = accentColor,
                    onSelectAutoGate = onSelectAutoGate,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun HPatternShiftGate(
    columns: List<HGateColumn>,
    activeGear: Int,
    knobColor: Color,
    onSelectManualGear: (Int) -> Boolean,
    onClutchWarning: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val latestActiveGear by rememberUpdatedState(activeGear)
    val latestOnSelectGear by rememberUpdatedState(onSelectManualGear)
    val latestOnClutchWarning by rememberUpdatedState(onClutchWarning)

    val colCount = columns.size.coerceAtLeast(1)
    val colSpacing = if (colCount > 1) 1f / (colCount - 1).toFloat() else 1f

    fun colXNorm(colIdx: Int): Float =
        if (colCount == 1) 0.5f else colIdx / (colCount - 1).toFloat()

    fun nearestColForX(xNorm: Float): Int =
        if (colCount == 1) 0 else (xNorm * (colCount - 1)).roundToInt().coerceIn(0, colCount - 1)

    fun minYForCol(colIdx: Int): Float =
        if (columns[colIdx].topGear != null) 0f else 0.5f

    fun maxYForCol(colIdx: Int): Float =
        if (columns[colIdx].bottomGear != null) 1f else 0.5f

    fun gearNormPos(gear: Int): Pair<Float, Float> {
        if (gear == 0) return 0.5f to 0.5f
        columns.forEachIndexed { idx, col ->
            val xFrac = colXNorm(idx)
            if (col.topGear == gear) return xFrac to 0f
            if (col.bottomGear == gear) return xFrac to 1f
        }
        return 0.5f to 0.5f
    }

    var isDragging by remember { mutableStateOf(false) }
    val initialPos = remember { gearNormPos(activeGear) }
    var knobNormX by remember { mutableFloatStateOf(initialPos.first) }
    var knobNormY by remember { mutableFloatStateOf(initialPos.second) }

    // Path-constrained settle toward activeGear whenever not dragging (never cuts diagonally across walls)
    androidx.compose.runtime.LaunchedEffect(isDragging, activeGear, columns) {
        if (isDragging) return@LaunchedEffect
        val (goalX, goalY) = gearNormPos(activeGear)
        var lastNanos = 0L
        while (!isDragging) {
            val done = androidx.compose.runtime.withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nanos
                val step = 7.5f * dt // smooth crisp travel speed strictly along H-channels

                val atGoalX = abs(knobNormX - goalX) <= 0.005f
                val atGoalY = abs(knobNormY - goalY) <= 0.005f
                if (atGoalX && atGoalY) {
                    knobNormX = goalX
                    knobNormY = goalY
                    true
                } else {
                    if (!atGoalX && abs(knobNormY - 0.5f) > 0.005f) {
                        // Step 1: Exit current gear leg vertically to Neutral crossbar first
                        val lockedCol = nearestColForX(knobNormX)
                        knobNormX = colXNorm(lockedCol)
                        val dy = 0.5f - knobNormY
                        knobNormY = if (abs(dy) <= step) 0.5f else knobNormY + kotlin.math.sign(dy) * step
                    } else if (!atGoalX) {
                        // Step 2: Slide horizontally along Neutral crossbar
                        knobNormY = 0.5f
                        val dx = goalX - knobNormX
                        knobNormX = if (abs(dx) <= step) goalX else knobNormX + kotlin.math.sign(dx) * step
                    } else {
                        // Step 3: Enter target gear leg vertically
                        knobNormX = goalX
                        val dy = goalY - knobNormY
                        knobNormY = if (abs(dy) <= step) goalY else knobNormY + kotlin.math.sign(dy) * step
                    }
                    false
                }
            }
            if (done) break
        }
    }

    val labelPaint = remember {
        Paint().apply {
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CarbonSurface)
            .border(1.dp, MetalBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .pointerInput(columns) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val knobPx = with(density) { 36.dp.toPx() }
                    val padX = (knobPx * 0.65f).coerceAtMost(w * 0.22f)
                    val topY = h * 0.24f
                    val botY = h * 0.76f
                    val spanX = (w - padX * 2f).coerceAtLeast(1f)
                    val spanY = (botY - topY).coerceAtLeast(1f)

                    isDragging = true
                    var lastRejectedGear: Int? = null
                    val entryTolerance = (colSpacing * 0.36f).coerceAtLeast(0.08f)
                    val neutralSnapHalfBand = 0.11f

                    fun stepKnobStrictlyInPath(px: Float, py: Float) {
                        val targetX = ((px - padX) / spanX).coerceIn(0f, 1f)
                        val targetY = ((py - topY) / spanY).coerceIn(0f, 1f)

                        val inVerticalLeg = abs(knobNormY - 0.5f) > 0.025f
                        if (inVerticalLeg) {
                            // Physically locked inside the current column's vertical channel
                            val lockedCol = nearestColForX(knobNormX)
                            val colX = colXNorm(lockedCol)
                            val minY = minYForCol(lockedCol)
                            val maxY = maxYForCol(lockedCol)

                            knobNormX = colX
                            val clampedY = targetY.coerceIn(minY, maxY)

                            // Prevent hopping directly from top leg to bottom leg in one tick without touching crossbar
                            val crossedCenter = (knobNormY < 0.5f && clampedY > 0.5f) || (knobNormY > 0.5f && clampedY < 0.5f)
                            knobNormY = when {
                                crossedCenter -> 0.5f
                                abs(clampedY - 0.5f) <= neutralSnapHalfBand -> 0.5f
                                else -> clampedY
                            }
                        } else {
                            // On the Neutral horizontal crossbar (y = 0.5f)
                            knobNormY = 0.5f
                            val wantsVertical = abs(targetY - 0.5f) > neutralSnapHalfBand

                            // Slide toward targetX, pausing at a column entry if thumb is aligned & pulling up/down
                            val targetCol = nearestColForX(targetX)
                            val targetColX = colXNorm(targetCol)
                            val alignedWithTargetCol = abs(knobNormX - targetColX) <= entryTolerance

                            if (wantsVertical && alignedWithTargetCol) {
                                val canGoUp = targetY < 0.5f && columns[targetCol].topGear != null
                                val canGoDown = targetY > 0.5f && columns[targetCol].bottomGear != null
                                if (canGoUp || canGoDown) {
                                    knobNormX = targetColX
                                    knobNormY = targetY.coerceIn(minYForCol(targetCol), maxYForCol(targetCol))
                                } else {
                                    knobNormX = targetX
                                    knobNormY = 0.5f
                                }
                            } else {
                                knobNormX = targetX
                                knobNormY = 0.5f
                            }
                        }

                        // Engage gear strictly based on knob's actual constrained position inside the H-gate
                        if (abs(knobNormY - 0.5f) <= 0.14f) {
                            lastRejectedGear = null
                            if (latestActiveGear != 0) {
                                if (latestOnSelectGear(0)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        } else {
                            val engagedCol = nearestColForX(knobNormX)
                            val candidateGear = when {
                                knobNormY <= 0.22f -> columns[engagedCol].topGear
                                knobNormY >= 0.78f -> columns[engagedCol].bottomGear
                                else -> null
                            }
                            if (candidateGear != null && latestActiveGear != candidateGear && lastRejectedGear != candidateGear) {
                                val ok = latestOnSelectGear(candidateGear)
                                if (ok) {
                                    lastRejectedGear = null
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else {
                                    lastRejectedGear = candidateGear
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnClutchWarning()
                                }
                            }
                        }
                    }

                    // Initial touch only nudges smoothly from current resting slot toward finger along valid path
                    stepKnobStrictlyInPath(down.position.x, down.position.y)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        stepKnobStrictlyInPath(change.position.x, change.position.y)
                        change.consume()
                    }

                    isDragging = false
                }
            }
    ) {
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val knobDp = 36.dp
        val knobPx = with(density) { knobDp.toPx() }
        val padX = (knobPx * 0.65f).coerceAtMost(wPx * 0.22f)
        val spanX = (wPx - padX * 2f).coerceAtLeast(1f)
        val topY = hPx * 0.24f
        val midY = hPx * 0.50f
        val botY = hPx * 0.76f

        val knobCenterX = padX + knobNormX * spanX
        val knobCenterY = topY + knobNormY * (botY - topY)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val firstX = padX
            val lastX = padX + spanX
            val slotStroke = 13f
            val railHighlight = 2.5f

            // Neutral horizontal crossbar channel
            drawLine(
                color = Color(0xFF05070C),
                start = Offset(firstX, midY),
                end = Offset(lastX, midY),
                strokeWidth = slotStroke,
                cap = StrokeCap.Round
            )
            drawLine(
                color = MetalBorder.copy(alpha = 0.55f),
                start = Offset(firstX, midY),
                end = Offset(lastX, midY),
                strokeWidth = railHighlight,
                cap = StrokeCap.Round
            )

            labelPaint.textSize = (size.minDimension * 0.125f).coerceIn(22f, 34f)

            columns.forEachIndexed { idx, col ->
                val cx = if (colCount == 1) size.width / 2f else padX + (idx / (colCount - 1).toFloat()) * spanX

                // Top gear leg
                col.topGear?.let { g ->
                    val isSelected = activeGear == g
                    val gColor = when {
                        g == -1 -> RacingCrimson
                        isSelected -> ElectricCyan
                        else -> PureWhite.copy(alpha = 0.78f)
                    }
                    drawLine(
                        color = Color(0xFF05070C),
                        start = Offset(cx, midY),
                        end = Offset(cx, topY),
                        strokeWidth = slotStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = if (isSelected) gColor else MetalBorder.copy(alpha = 0.55f),
                        start = Offset(cx, midY),
                        end = Offset(cx, topY),
                        strokeWidth = railHighlight,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = if (isSelected) gColor.copy(alpha = 0.35f) else Color(0xFF131B29),
                        radius = 11f,
                        center = Offset(cx, topY)
                    )
                    labelPaint.color = gColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        gearDisplayLabel(g),
                        cx,
                        (topY - knobPx * 0.56f).coerceAtLeast(labelPaint.textSize + 4f),
                        labelPaint
                    )
                }

                // Bottom gear leg
                col.bottomGear?.let { g ->
                    val isSelected = activeGear == g
                    val gColor = when {
                        g == -1 -> RacingCrimson
                        isSelected -> ElectricCyan
                        else -> PureWhite.copy(alpha = 0.78f)
                    }
                    drawLine(
                        color = Color(0xFF05070C),
                        start = Offset(cx, midY),
                        end = Offset(cx, botY),
                        strokeWidth = slotStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = if (isSelected) gColor else MetalBorder.copy(alpha = 0.55f),
                        start = Offset(cx, midY),
                        end = Offset(cx, botY),
                        strokeWidth = railHighlight,
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = if (isSelected) gColor.copy(alpha = 0.35f) else Color(0xFF131B29),
                        radius = 11f,
                        center = Offset(cx, botY)
                    )
                    labelPaint.color = gColor.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        gearDisplayLabel(g),
                        cx,
                        (botY + knobPx * 0.78f).coerceAtMost(size.height - 6f),
                        labelPaint
                    )
                }
            }

            // Brushed steel lever shaft: stays inside H-slot (from center -> crossbar -> knob)
            drawCircle(
                color = Color(0xFF1B2436),
                radius = 12f,
                center = Offset(size.width / 2f, midY)
            )
            drawLine(
                color = Color(0xFF8EA0BE),
                start = Offset(size.width / 2f, midY),
                end = Offset(knobCenterX, midY),
                strokeWidth = 8.5f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFF8EA0BE),
                start = Offset(knobCenterX, midY),
                end = Offset(knobCenterX, knobCenterY),
                strokeWidth = 8.5f,
                cap = StrokeCap.Round
            )
        }

        // Machined Spherical Shift Knob
        val knobLeftPx = (knobCenterX - knobPx / 2f).roundToInt()
        val knobTopPx = (knobCenterY - knobPx / 2f).roundToInt()
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(knobLeftPx, knobTopPx) }
                .size(knobDp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            knobColor.copy(alpha = 0.42f),
                            CarbonElevated,
                            Color(0xFF0B0F17)
                        )
                    )
                )
                .border(2.dp, knobColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = gearDisplayLabel(activeGear),
                style = MaterialTheme.typography.titleSmall,
                color = PureWhite,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun AutoShiftGate(
    activeGate: AutoGate,
    knobColor: Color,
    onSelectAutoGate: (AutoGate) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestOnSelectAutoGate by rememberUpdatedState(onSelectAutoGate)
    val latestAutoGate by rememberUpdatedState(activeGate)

    var isDragging by remember { mutableStateOf(false) }
    var autoDragNorm by remember { mutableFloatStateOf(0f) }

    val autoGateIndex = AutoGate.entries.indexOf(activeGate).coerceAtLeast(0)
    val autoTargetNorm = autoGateIndex / (AutoGate.entries.size - 1).toFloat()

    val animatedAutoNorm by animateFloatAsState(
        targetValue = if (isDragging) autoDragNorm else autoTargetNorm,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (isDragging) 1600f else 620f
        ),
        label = "autoLeverNorm"
    )

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(CarbonSurface)
            .border(1.dp, MetalBorder.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val trackHeight = size.height.toFloat().coerceAtLeast(1f)
                    val knobSizePx = with(density) { 42.dp.toPx() }
                    isDragging = true

                    fun updateFromY(py: Float) {
                        val frac = ((py - knobSizePx * 0.5f) /
                            (trackHeight - knobSizePx).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        autoDragNorm = frac
                        val idx = (frac * (AutoGate.entries.size - 1)).roundToInt()
                            .coerceIn(0, AutoGate.entries.lastIndex)
                        val gate = AutoGate.entries[idx]
                        if (gate != latestAutoGate) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSelectAutoGate(gate)
                        }
                    }

                    updateFromY(down.position.y)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        updateFromY(change.position.y)
                        change.consume()
                    }
                    isDragging = false
                }
            }
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }
        val knobSizeDp = 42.dp
        val knobSizePx = with(density) { knobSizeDp.toPx() }
        val knobCenterY = (knobSizePx / 2f) + animatedAutoNorm * (trackHeightPx - knobSizePx).coerceAtLeast(0f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val topSlot = knobSizePx * 0.45f
            val bottomSlot = size.height - knobSizePx * 0.45f

            drawLine(
                color = Color(0xFF06080D),
                start = Offset(centerX, topSlot),
                end = Offset(centerX, bottomSlot),
                strokeWidth = 12f,
                cap = StrokeCap.Round
            )

            AutoGate.entries.forEachIndexed { idx, _ ->
                val frac = idx / (AutoGate.entries.size - 1).toFloat()
                val notchY = (knobSizePx / 2f) + frac * (size.height - knobSizePx).coerceAtLeast(0f)
                drawLine(
                    color = MetalBorder,
                    start = Offset(centerX - 18f, notchY),
                    end = Offset(centerX + 18f, notchY),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start
        ) {
            AutoGate.entries.forEach { gate ->
                val active = activeGate == gate
                val gColor = when (gate) {
                    AutoGate.PARK -> SlateMuted
                    AutoGate.REVERSE -> RacingCrimson
                    AutoGate.NEUTRAL -> AmberGlow
                    AutoGate.DRIVE -> EmeraldCore
                    AutoGate.SPORT -> ElectricCyan
                }
                Text(
                    text = gate.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) gColor else SlateMuted.copy(alpha = 0.45f),
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 10.sp
                )
            }
        }

        val knobTopPx = (knobCenterY - knobSizePx / 2f).roundToInt()
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, knobTopPx) }
                .size(knobSizeDp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            knobColor.copy(alpha = 0.36f),
                            CarbonElevated,
                            Color(0xFF0C1018)
                        )
                    )
                )
                .border(2.dp, knobColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = activeGate.label,
                style = MaterialTheme.typography.titleSmall,
                color = PureWhite,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun MultiTouchPedalDeck(
    transmissionMode: TransmissionMode,
    pedalInput: PedalInput,
    onPedalInputChange: (PedalInput) -> Unit,
    modifier: Modifier = Modifier
) {
    val isManual = transmissionMode == TransmissionMode.MANUAL
    val latestOnChange by rememberUpdatedState(onPedalInputChange)
    val latestIsManual by rememberUpdatedState(isManual)

    val pedalCoords = remember { mutableMapOf<PedalType, LayoutCoordinates>() }
    val activePointers = remember { mutableStateMapOf<PointerId, Pair<PedalType, Float>>() }

    fun recomputePedals() {
        var clutch = 0f
        var brake = 0f
        var throttle = 0f
        activePointers.values.forEach { (type, pressure) ->
            when (type) {
                PedalType.CLUTCH -> if (latestIsManual) clutch = maxOf(clutch, pressure)
                PedalType.BRAKE -> brake = maxOf(brake, pressure)
                PedalType.THROTTLE -> throttle = maxOf(throttle, pressure)
            }
        }
        latestOnChange(PedalInput(clutch = clutch, brake = brake, throttle = throttle))
    }

    var deckCoords: LayoutCoordinates? = remember { null }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A0E16))
            .border(1.5.dp, MetalBorder, RoundedCornerShape(18.dp))
            .onGloballyPositioned { deckCoords = it }
            .pointerInput(isManual) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val rootOffset = deckCoords?.positionInRoot() ?: Offset.Zero

                        for (change in event.changes) {
                            if (!change.pressed) {
                                activePointers.remove(change.id)
                            } else {
                                val pointerRootX = rootOffset.x + change.position.x
                                val pointerRootY = rootOffset.y + change.position.y

                                val assignedType = activePointers[change.id]?.first ?: run {
                                    val candidates = if (latestIsManual) {
                                        listOf(PedalType.CLUTCH, PedalType.BRAKE, PedalType.THROTTLE)
                                    } else {
                                        listOf(PedalType.BRAKE, PedalType.THROTTLE)
                                    }
                                    candidates.firstOrNull { type ->
                                        val c = pedalCoords[type]
                                        if (c != null && c.isAttached) {
                                            val pos = c.positionInRoot()
                                            val w = c.size.width.toFloat()
                                            pointerRootX >= pos.x && pointerRootX <= pos.x + w
                                        } else false
                                    }
                                }

                                if (assignedType != null) {
                                    val c = pedalCoords[assignedType]
                                    val pressure = if (c != null && c.isAttached && c.size.height > 0) {
                                        val topY = c.positionInRoot().y
                                        val relY = (pointerRootY - topY) / c.size.height.toFloat()
                                        (0.45f + (1f - relY.coerceIn(0f, 1f)) * 0.55f).coerceIn(0.25f, 1f)
                                    } else 1f
                                    activePointers[change.id] = assignedType to pressure
                                }
                            }
                            change.consume()
                        }
                        recomputePedals()
                    }
                }
            }
            .padding(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            if (isManual) {
                PedalPlate(
                    title = "CLUTCH",
                    pressure = pedalInput.clutch,
                    accentColor = AmberGlow,
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight()
                        .onGloballyPositioned { pedalCoords[PedalType.CLUTCH] = it }
                        .testTag("pedal_clutch")
                )
            }

            PedalPlate(
                title = "BRAKE",
                pressure = pedalInput.brake,
                accentColor = RacingCrimson,
                modifier = Modifier
                    .weight(if (isManual) 1.0f else 1.1f)
                    .fillMaxHeight(if (isManual) 0.90f else 0.94f)
                    .onGloballyPositioned { pedalCoords[PedalType.BRAKE] = it }
                    .testTag("pedal_brake")
            )

            PedalPlate(
                title = "GAS",
                pressure = pedalInput.throttle,
                accentColor = ElectricCyan,
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { pedalCoords[PedalType.THROTTLE] = it }
                    .testTag("pedal_throttle")
            )
        }
    }
}

@Composable
private fun PedalPlate(
    title: String,
    pressure: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val pressed = pressure > 0.05f
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.verticalGradient(
                    colors = if (pressed) {
                        listOf(accentColor.copy(alpha = 0.28f), CarbonElevated)
                    } else {
                        listOf(CarbonSurfaceVariant, Color(0xFF101520))
                    }
                )
            )
            .border(
                width = if (pressed) 2.dp else 1.dp,
                color = if (pressed) accentColor else MetalBorder,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(5.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(CarbonSurface)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(pressure.coerceIn(0f, 1f))
                    .background(accentColor)
            )
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (pressed) accentColor.copy(alpha = 0.8f) else MetalBorder)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (pressed) PureWhite else SlateMuted,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "${(pressure * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (pressed) accentColor else SlateMuted.copy(alpha = 0.7f),
                fontSize = 10.sp,
                maxLines = 1
            )
        }
    }
}
