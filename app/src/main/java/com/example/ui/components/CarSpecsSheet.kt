package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.CarSpec
import com.example.model.OwnedCar
import com.example.model.TunedCarSpec
import com.example.ui.formatCore
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CarSpecsDialog(
    carSpec: CarSpec,
    ownedCar: OwnedCar?,
    coreBalance: Double,
    isMutating: Boolean,
    onDismiss: () -> Unit,
    onBuyCar: ((CarSpec) -> Unit)? = null,
    onDriveCar: ((OwnedCar) -> Unit)? = null,
    onTuneCar: ((OwnedCar) -> Unit)? = null
) {
    var showMechanicSpecs by remember { mutableStateOf(false) }

    val tuned = remember(carSpec, ownedCar) {
        TunedCarSpec(
            base = carSpec,
            owned = ownedCar ?: OwnedCar(carModelId = carSpec.id, transmissionMode = carSpec.defaultTransmission.name)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = CarbonSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .border(1.dp, MetalBorder, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpecBadge(carSpec.country.displayName.uppercase(), ElectricCyan)
                            SpecBadge(carSpec.carClass.displayName.uppercase(), AmberGlow)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${carSpec.year} ${carSpec.brand} ${carSpec.model}",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = carSpec.engineSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close specs",
                            tint = SlateMuted
                        )
                    }
                }

                // Price / Status Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CarbonSurfaceVariant)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ownedCar != null) "IN YOUR GARAGE" else "1:1 USD PRICE",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted
                    )
                    Text(
                        text = "§${formatCore(carSpec.priceCore)} core",
                        style = MaterialTheme.typography.titleMedium,
                        color = EmeraldCore,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Common Specs Grid
                Text(
                    text = "COMMON SPECIFICATIONS",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    maxItemsInEachRow = 2
                ) {
                    CommonSpecTile("Horsepower", "${tuned.effectivePeakHp} HP", Modifier.weight(1f))
                    CommonSpecTile("Torque", "${tuned.effectivePeakTorqueNm} Nm", Modifier.weight(1f))
                    CommonSpecTile("0–100 km/h", "%.2f s".format(tuned.estimatedZeroToHundredSec), Modifier.weight(1f))
                    CommonSpecTile("Top Speed", "${tuned.estimatedTopSpeedKmh} km/h", Modifier.weight(1f))
                    CommonSpecTile("Curb Weight", "${tuned.effectiveWeightKg} kg", Modifier.weight(1f))
                    CommonSpecTile("Drivetrain", carSpec.drivetrain.label, Modifier.weight(1f))
                    CommonSpecTile("Transmission", tuned.transmissionMode.displayName, Modifier.weight(1f))
                    CommonSpecTile("Gears", "${carSpec.gearRatios.size}-Speed + R", Modifier.weight(1f))
                }

                // Mechanic-level toggle
                Surface(
                    color = CarbonSurfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, if (showMechanicSpecs) ElectricCyan.copy(alpha = 0.6f) else MetalBorder, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Build,
                                contentDescription = null,
                                tint = ElectricCyan
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Mechanic-Level Specs",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Bore/stroke, gear ratios, aero Cd, rotors & dyno curve",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateMuted
                                )
                            }
                        }
                        Switch(
                            checked = showMechanicSpecs,
                            onCheckedChange = { showMechanicSpecs = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DarkTextOnCyan,
                                checkedTrackColor = ElectricCyan
                            ),
                            modifier = Modifier.testTag("mechanic_specs_toggle")
                        )
                    }
                }

                // Expandable Mechanic-Level Engineering Section
                AnimatedVisibility(
                    visible = showMechanicSpecs,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarbonElevated.copy(alpha = 0.55f))
                            .border(1.dp, MetalBorder, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "POWERTRAIN & DYNO TELEMETRY",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberGlow
                        )

                        DynoTorqueCurveChart(tuned = tuned)

                        MechanicRow("Engine Architecture", carSpec.engineType.label)
                        MechanicRow(
                            "Displacement",
                            if (carSpec.displacementCc > 0) "${carSpec.displacementCc} cc" else "Electric Drive"
                        )
                        if (carSpec.boreMm > 0) {
                            MechanicRow("Bore × Stroke", "${carSpec.boreMm} × ${carSpec.strokeMm} mm")
                        }
                        MechanicRow("Compression / Drive", carSpec.compressionRatio)
                        MechanicRow("Induction", carSpec.aspiration)
                        MechanicRow(
                            "Peak Boost Pressure",
                            if (tuned.maxBoostPsi > 0.1) "%.1f PSI".format(tuned.maxBoostPsi) else "Naturally Aspirated / EV"
                        )
                        MechanicRow("Idle / Redline", "${carSpec.idleRpm} / ${tuned.effectiveRedlineRpm} RPM")
                        MechanicRow(
                            "Peak Power / Torque RPM",
                            "${carSpec.peakPowerRpm} / ${carSpec.peakTorqueRpm} RPM"
                        )

                        HorizontalDivider(color = MetalBorder)
                        Text(
                            text = "GEARBOX & CHASSIS ENGINEERING",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )

                        val ratiosFormatted = carSpec.gearRatios.mapIndexed { idx, r ->
                            "${idx + 1}:${"%.2f".format(r)}"
                        }.joinToString("  ")
                        MechanicRow("Forward Ratios", ratiosFormatted)
                        MechanicRow("Reverse / Final Drive", "${"%.2f".format(carSpec.reverseRatio)} / ${"%.2f".format(tuned.effectiveFinalDrive)}")
                        MechanicRow("Drag Coeff (Cd) / Area", "${carSpec.dragCoefficient} / ${carSpec.frontalAreaM2} m²")
                        MechanicRow("Weight Dist (F / R)", "${carSpec.weightDistFrontPct}% / ${100 - carSpec.weightDistFrontPct}%")
                        MechanicRow("Brake Rotors (F / R)", "${carSpec.frontBrakeRotorMm} mm / ${carSpec.rearBrakeRotorMm} mm")
                        MechanicRow("Tire Compound & Grip", "${carSpec.tireCompound} (μ ${"%.2f".format(tuned.effectiveTireGripMu)})")
                        MechanicRow("Fuel / Energy Capacity", if (tuned.isElectric) "${carSpec.fuelTankLiters} kWh" else "${carSpec.fuelTankLiters} L")
                    }
                }

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (ownedCar == null && onBuyCar != null) {
                        val canAfford = coreBalance >= carSpec.priceCore
                        Button(
                            onClick = { onBuyCar(carSpec) },
                            enabled = canAfford && !isMutating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (canAfford) EmeraldCore else CarbonElevated,
                                contentColor = DarkTextOnCyan
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("buy_car_button_${carSpec.id}")
                        ) {
                            Text(
                                text = if (canAfford) "Buy Car — §${formatCore(carSpec.priceCore)}" else "Need §${formatCore(carSpec.priceCore - coreBalance)} more core",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (ownedCar != null) {
                        if (onTuneCar != null) {
                            OutlinedButton(
                                onClick = { onTuneCar(ownedCar) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("tune_from_specs_button")
                            ) {
                                Icon(Icons.Rounded.Build, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Tune")
                            }
                        }
                        if (onDriveCar != null) {
                            Button(
                                onClick = { onDriveCar(ownedCar) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = DarkTextOnCyan
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("drive_from_specs_button")
                            ) {
                                Icon(Icons.Rounded.DirectionsCar, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Drive", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpecBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CommonSpecTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CarbonSurfaceVariant)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = SlateMuted
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MechanicRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = SlateMuted,
            modifier = Modifier.weight(0.46f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.54f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
fun DynoTorqueCurveChart(tuned: TunedCarSpec) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(CarbonSurface)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "DYNO CURVE (${tuned.effectivePeakHp} HP / ${tuned.effectivePeakTorqueNm} Nm)",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan
            )
            Text(
                text = "${tuned.effectiveRedlineRpm} RPM MAX",
                style = MaterialTheme.typography.labelSmall,
                color = RacingCrimson
            )
        }
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
        ) {
            val steps = 28
            val maxTorque = tuned.effectivePeakTorqueNm.toFloat().coerceAtLeast(100f) * 1.08f
            val maxHp = tuned.effectivePeakHp.toFloat().coerceAtLeast(60f) * 1.08f
            val minRpm = tuned.base.idleRpm.toFloat()
            val maxRpm = tuned.effectiveRedlineRpm.toFloat().coerceAtLeast(minRpm + 1000f)

            // Subtle grid
            for (g in 1..3) {
                val y = size.height * (g / 4f)
                drawLine(
                    color = Color.White.copy(alpha = 0.08f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }

            val torquePath = Path()
            val hpPath = Path()

            for (i in 0..steps) {
                val frac = i / steps.toFloat()
                val rpm = minRpm + (maxRpm - minRpm) * frac
                val tq = tuned.torqueAtRpm(rpm).toFloat()
                val hp = (tq * rpm / 7127f).coerceAtMost(maxHp)

                val x = frac * size.width
                val yTq = size.height - (tq / maxTorque).coerceIn(0f, 1f) * size.height
                val yHp = size.height - (hp / maxHp).coerceIn(0f, 1f) * size.height

                if (i == 0) {
                    torquePath.moveTo(x, yTq)
                    hpPath.moveTo(x, yHp)
                } else {
                    torquePath.lineTo(x, yTq)
                    hpPath.lineTo(x, yHp)
                }
            }

            drawPath(
                path = torquePath,
                color = CobaltBlue,
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )
            drawPath(
                path = hpPath,
                color = ElectricCyan,
                style = Stroke(width = 4.5f, cap = StrokeCap.Round)
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("— Power (HP)", style = MaterialTheme.typography.labelSmall, color = ElectricCyan)
            Text("— Torque (Nm)", style = MaterialTheme.typography.labelSmall, color = CobaltBlue)
        }
    }
}
