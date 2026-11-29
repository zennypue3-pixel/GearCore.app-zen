package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.GlobalCarCatalog
import com.example.model.OwnedCar
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.UpgradeCategory
import com.example.ui.components.CarSpecsDialog
import com.example.ui.components.DynoTorqueCurveChart
import com.example.ui.formatCore
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted

@Composable
fun GarageAndTuningScreen(
    ownedCars: List<OwnedCar>,
    activeCarId: String,
    coreBalance: Double,
    isMutating: Boolean,
    onSelectActiveCar: (String) -> Unit,
    onDriveCar: (String) -> Unit,
    onPurchaseUpgrade: (OwnedCar, UpgradeCategory, Int, Double) -> Unit,
    onSwapTransmission: (String, TransmissionMode) -> Unit,
    onOpenDealership: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tuningCarId by remember { mutableStateOf<String?>(null) }
    var inspectingCar by remember { mutableStateOf<OwnedCar?>(null) }

    val tuningCar = ownedCars.firstOrNull { it.id == tuningCarId }

    if (tuningCar != null) {
        BackHandler { tuningCarId = null }
        RealTimeTuningBay(
            tuned = TunedCarSpec(GlobalCarCatalog.findById(tuningCar.carModelId), tuningCar),
            coreBalance = coreBalance,
            isMutating = isMutating,
            onBack = { tuningCarId = null },
            onPurchaseUpgrade = { cat, stage, cost ->
                onPurchaseUpgrade(tuningCar, cat, stage, cost)
            },
            onSwapTransmission = { mode ->
                onSwapTransmission(tuningCar.id, mode)
            },
            onDrive = {
                onDriveCar(tuningCar.id)
            },
            modifier = modifier
        )
        return
    }

    if (ownedCars.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MetalBorder, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("No Cars in Garage", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Head to the Global Dealership to acquire your first vehicle with your §${formatCore(coreBalance)} core balance.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted
                    )
                    Button(
                        onClick = onOpenDealership,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DarkTextOnCyan),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Storefront, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Open Dealership", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(ownedCars, key = { it.id }) { owned ->
            val spec = GlobalCarCatalog.findById(owned.carModelId)
            val tuned = TunedCarSpec(spec, owned)
            val isActive = owned.id == activeCarId

            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) ElectricCyan else MetalBorder,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable { inspectingCar = owned }
                    .testTag("garage_car_${owned.id}")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isActive) {
                                    BadgeChip("ACTIVE COCKPIT", ElectricCyan)
                                }
                                BadgeChip(tuned.transmissionMode.displayName.uppercase(), AmberGlow)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = spec.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${tuned.effectivePeakHp} HP · ${tuned.effectivePeakTorqueNm} Nm · ${"%.1f".format(owned.odometerKm)} km · Tap for specs",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { tuningCarId = owned.id },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("tune_car_${owned.id}")
                        ) {
                            Icon(Icons.Rounded.Build, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Tune Live")
                        }
                        Button(
                            onClick = {
                                onSelectActiveCar(owned.id)
                                onDriveCar(owned.id)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = DarkTextOnCyan
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("drive_car_${owned.id}")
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

    inspectingCar?.let { owned ->
        val spec = GlobalCarCatalog.findById(owned.carModelId)
        CarSpecsDialog(
            carSpec = spec,
            ownedCar = owned,
            coreBalance = coreBalance,
            isMutating = isMutating,
            onDismiss = { inspectingCar = null },
            onDriveCar = {
                inspectingCar = null
                onSelectActiveCar(owned.id)
                onDriveCar(owned.id)
            },
            onTuneCar = {
                inspectingCar = null
                tuningCarId = owned.id
            }
        )
    }
}

@Composable
private fun RealTimeTuningBay(
    tuned: TunedCarSpec,
    coreBalance: Double,
    isMutating: Boolean,
    onBack: () -> Unit,
    onPurchaseUpgrade: (UpgradeCategory, Int, Double) -> Unit,
    onSwapTransmission: (TransmissionMode) -> Unit,
    onDrive: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("tuning_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to garage", tint = ElectricCyan)
                    }
                    Column {
                        Text("REAL-TIME TUNING BAY", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                        Text(tuned.base.fullName, style = MaterialTheme.typography.titleMedium)
                    }
                }
                Button(
                    onClick = onDrive,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = DarkTextOnCyan),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Test Drive", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Live Dyno Stats & Curve
        item {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MetalBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        DynoStat("PEAK HP", "${tuned.effectivePeakHp}", ElectricCyan)
                        DynoStat("TORQUE", "${tuned.effectivePeakTorqueNm} Nm", AmberGlow)
                        DynoStat("0–100", "%.2fs".format(tuned.estimatedZeroToHundredSec), EmeraldCore)
                        DynoStat("WEIGHT", "${tuned.effectiveWeightKg} kg", MaterialTheme.colorScheme.onSurface)
                    }
                    DynoTorqueCurveChart(tuned = tuned)
                }
            }
        }

        // Transmission Mode Selector (Manual vs Automatic)
        item {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MetalBorder, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Transmission Type", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Switches cockpit pedals between 3-pedal Manual & 2-pedal Automatic",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(CarbonSurfaceVariant)
                            .border(1.dp, MetalBorder, RoundedCornerShape(10.dp))
                    ) {
                        TransmissionMode.entries.forEach { mode ->
                            val selected = tuned.transmissionMode == mode
                            Box(
                                modifier = Modifier
                                    .clickable(enabled = !isMutating) { onSwapTransmission(mode) }
                                    .background(if (selected) ElectricCyan else Color.Transparent)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("tune_tx_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) DarkTextOnCyan else SlateMuted,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6 Upgrade Categories
        items(UpgradeCategory.entries) { category ->
            val currentStage = tuned.stageFor(category)
            val nextStage = currentStage + 1
            val isMaxed = currentStage >= 3
            val cost = if (!isMaxed) tuned.upgradeCostCore(category, nextStage) else 0.0
            val canAfford = coreBalance >= cost

            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MetalBorder, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(category.title, style = MaterialTheme.typography.titleMedium)
                        Text(category.subtitle, style = MaterialTheme.typography.bodyMedium, color = SlateMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (pip in 1..3) {
                                Box(
                                    modifier = Modifier
                                        .width(26.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (pip <= currentStage) ElectricCyan else CarbonElevated)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Stage $currentStage/3",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMaxed) EmeraldCore else SlateMuted
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Button(
                        onClick = { onPurchaseUpgrade(category, nextStage, cost) },
                        enabled = !isMaxed && canAfford && !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isMaxed) CarbonElevated else if (canAfford) EmeraldCore else CarbonElevated,
                            contentColor = DarkTextOnCyan
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("upgrade_${category.name.lowercase()}")
                    ) {
                        Text(
                            text = when {
                                isMaxed -> "MAXED"
                                canAfford -> "§${formatCore(cost)}"
                                else -> "Need §${formatCore(cost)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgeChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DynoStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = SlateMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
    }
}
