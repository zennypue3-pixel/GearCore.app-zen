package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.PureWhite
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted

@Composable
fun TransmissionShifterConsole(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    clutchWarning: Boolean,
    onShiftUp: () -> Unit,
    onShiftDown: () -> Unit,
    onSelectManualGear: (Int) -> Unit,
    onSelectAutoGate: (AutoGate) -> Unit,
    onSwapTransmissionMode: (TransmissionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MetalBorder, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (car.transmissionMode == TransmissionMode.MANUAL) {
                        if (clutchWarning) "PRESS CLUTCH TO SHIFT" else "MANUAL ${car.base.gearRatios.size}-SPD + CLUTCH"
                    } else {
                        "AUTOMATIC TRANSMISSION"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (clutchWarning) RacingCrimson else ElectricCyan
                )

                // Live toggle between Manual & Automatic right on the console
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CarbonSurfaceVariant)
                        .border(1.dp, MetalBorder, RoundedCornerShape(8.dp))
                ) {
                    TransmissionMode.entries.forEach { mode ->
                        val selected = car.transmissionMode == mode
                        Box(
                            modifier = Modifier
                                .clickable { onSwapTransmissionMode(mode) }
                                .background(if (selected) ElectricCyan else Color.Transparent)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("tx_mode_${mode.name.lowercase()}")
                        ) {
                            Text(
                                text = if (mode == TransmissionMode.MANUAL) "MAN" else "AUTO",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) DarkTextOnCyan else SlateMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (car.transmissionMode == TransmissionMode.MANUAL) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quick Shift Down button
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CarbonElevated)
                            .border(1.dp, MetalBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onShiftDown)
                            .testTag("shift_down_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Shift down",
                            tint = AmberGlow
                        )
                    }

                    // Direct Gear Gate Row: R, N, 1..max
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val gears = listOf(-1, 0) + (1..car.base.gearRatios.size).toList()
                        gears.forEach { g ->
                            val isActive = telemetry.numericGear == g
                            val label = when (g) {
                                -1 -> "R"
                                0 -> "N"
                                else -> "$g"
                            }
                            val accent = when {
                                g == -1 -> RacingCrimson
                                g == 0 -> AmberGlow
                                else -> ElectricCyan
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (isActive) accent.copy(alpha = 0.24f) else CarbonSurfaceVariant)
                                    .border(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) accent else MetalBorder,
                                        shape = RoundedCornerShape(9.dp)
                                    )
                                    .clickable { onSelectManualGear(g) }
                                    .testTag("gear_gate_$label"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isActive) accent else SlateMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Quick Shift Up button
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CarbonElevated)
                            .border(1.dp, MetalBorder, RoundedCornerShape(10.dp))
                            .clickable(onClick = onShiftUp)
                            .testTag("shift_up_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Shift up",
                            tint = ElectricCyan
                        )
                    }
                }
            } else {
                // Automatic P - R - N - D - S Gate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoGate.entries.forEach { gate ->
                        val isActive = telemetry.autoGate == gate
                        val gateColor = when (gate) {
                            AutoGate.PARK -> SlateMuted
                            AutoGate.REVERSE -> RacingCrimson
                            AutoGate.NEUTRAL -> AmberGlow
                            AutoGate.DRIVE -> EmeraldCore
                            AutoGate.SPORT -> ElectricCyan
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isActive) gateColor.copy(alpha = 0.22f) else CarbonSurfaceVariant)
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) gateColor else MetalBorder,
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectAutoGate(gate) }
                                .testTag("auto_gate_${gate.label}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = gate.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isActive) gateColor else SlateMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class PedalType { CLUTCH, BRAKE, THROTTLE }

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

    // Store bounds of each pedal relative to root for accurate multi-finger hit testing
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
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0A0E16))
            .border(1.5.dp, MetalBorder, RoundedCornerShape(18.dp))
            .onGloballyPositioned { deckCoords = it }
            .pointerInput(isManual) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val rootOffset = deckCoords?.positionInRoot() ?: androidx.compose.ui.geometry.Offset.Zero

                        for (change in event.changes) {
                            if (!change.pressed) {
                                activePointers.remove(change.id)
                            } else {
                                val pointerRootX = rootOffset.x + change.position.x
                                val pointerRootY = rootOffset.y + change.position.y

                                // Find which pedal box this pointer is inside (or stick to previously pressed pedal for smooth drag)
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
                                        // Pressing lower/middle on pedal gives strong travel; sliding up feathers, sliding down floors it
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
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                title = "THROTTLE",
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
            .padding(10.dp)
    ) {
        // Vertical travel fill bar on left edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(6.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(3.dp))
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

        // Machined pedal grip ribs
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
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
                fontSize = 11.sp
            )
            Text(
                text = "${(pressure * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = if (pressed) accentColor else SlateMuted.copy(alpha = 0.7f)
            )
        }
    }
}
