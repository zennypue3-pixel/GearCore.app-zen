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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.model.evaluateSoftlockStatus
import com.example.model.isEmptyGarageSoftlocked
import com.example.ui.components.CarSpecsDialog
import com.example.ui.components.DynoTorqueCurveChart
import com.example.ui.formatCore
import com.example.ui.formatCountdown
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CarbonSurfaceVariant
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
fun GarageAndTuningScreen(
    ownedCars: List<OwnedCar>,
    activeCarId: String,
    coreBalance: Double,
    nextRentalAllowedAtMs: Long = 0L,
    isMutating: Boolean,
    onSelectActiveCar: (String) -> Unit,
    onDriveCar: (String) -> Unit,
    onPurchaseUpgrade: (OwnedCar, UpgradeCategory, Int, Double) -> Unit,
    onRepairCar: (ownedCarId: String, repairEngine: Boolean, repairGearbox: Boolean, costCore: Double, targetHealthPct: Double) -> Unit,
    onSwapTransmission: (String, TransmissionMode) -> Unit,
    onSettleRental: (String) -> Unit = {},
    onOpenDealership: () -> Unit,
    onClaimRecoveryLoaner: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var tuningCarId by remember { mutableStateOf<String?>(null) }
    var inspectingCar by remember { mutableStateOf<OwnedCar?>(null) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val hasActiveRental = remember(ownedCars) { ownedCars.any { it.rentalPass } }
    LaunchedEffect(hasActiveRental) {
        if (hasActiveRental) {
            while (isActive) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val tuningCar = ownedCars.firstOrNull { it.id == tuningCarId }

    if (tuningCar != null) {
        BackHandler { tuningCarId = null }
        RealTimeTuningBay(
            tuned = TunedCarSpec(GlobalCarCatalog.findById(tuningCar.carModelId), tuningCar),
            ownedCars = ownedCars,
            coreBalance = coreBalance,
            nowMs = nowMs,
            isMutating = isMutating,
            onBack = { tuningCarId = null },
            onPurchaseUpgrade = { cat, stage, cost ->
                onPurchaseUpgrade(tuningCar, cat, stage, cost)
            },
            onRepairCar = { repairEng, repairGbx, cost, targetPct ->
                onRepairCar(tuningCar.id, repairEng, repairGbx, cost, targetPct)
            },
            onSwapTransmission = { mode ->
                onSwapTransmission(tuningCar.id, mode)
            },
            onSettleRental = {
                onSettleRental(tuningCar.id)
                tuningCarId = null
            },
            onDrive = {
                onDriveCar(tuningCar.id)
            },
            modifier = modifier
        )
        return
    }

    if (ownedCars.isEmpty()) {
        val emptySoftlocked = isEmptyGarageSoftlocked(ownedCars, coreBalance)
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
                        text = if (emptySoftlocked) {
                            "Your balance (§${formatCore(coreBalance)}) is below starter dealership pricing. Claim a free recovery loaner at 35% health to earn § core."
                        } else {
                            "Head to the Global Dealership to acquire your first vehicle with your §${formatCore(coreBalance)} core balance."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted
                    )
                    if (emptySoftlocked) {
                        Button(
                            onClick = onClaimRecoveryLoaner,
                            enabled = !isMutating,
                            colors = ButtonDefaults.buttonColors(containerColor = AmberGlow, contentColor = DarkTextOnCyan),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Build, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Claim Recovery Loaner (Free)", fontWeight = FontWeight.Bold)
                        }
                    } else {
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
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (isActive) {
                                    BadgeChip("ACTIVE", ElectricCyan)
                                }
                                if (owned.rentalPass) {
                                    val remMs = (owned.rentalExpiresAtMs - nowMs).coerceAtLeast(0L)
                                    BadgeChip("RENTAL · ${formatCountdown(remMs)}", ElectricCyan)
                                }
                                BadgeChip(tuned.transmissionMode.displayName.uppercase(), AmberGlow)
                                val engColor = healthColor(tuned.engineHealthPct)
                                BadgeChip("ENG ${tuned.engineHealthPct.roundToInt()}%", engColor)
                                val gbxColor = healthColor(tuned.gearboxHealthPct)
                                BadgeChip("GBX ${tuned.gearboxHealthPct.roundToInt()}%", gbxColor)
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
                            if (owned.rentalPass) {
                                val dmgFee = tuned.rentalDamageSettlementCore()
                                Text(
                                    text = "Rental payout: ${"%.2fx".format(tuned.effectiveEarningMultiplier)} (½) · Damage fee: §${formatCore(dmgFee)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (dmgFee > 0.5) AmberGlow else ElectricCyan,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (owned.bestZeroToHundredSec > 0.0 || owned.bestQuarterMileSec > 0.0) {
                                val zeroStr = if (owned.bestZeroToHundredSec > 0.0) "0–100 ${"%.2fs".format(owned.bestZeroToHundredSec)}" else null
                                val qtrStr = if (owned.bestQuarterMileSec > 0.0) "1/4 MI ${"%.2fs".format(owned.bestQuarterMileSec)}" else null
                                val pbLine = listOfNotNull(zeroStr, qtrStr).joinToString(" · ")
                                Text(
                                    text = "PB: $pbLine",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldCore,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            Text(if (owned.rentalPass) "Service" else "Tune Live")
                        }
                        if (owned.rentalPass) {
                            OutlinedButton(
                                onClick = { onSettleRental(owned.id) },
                                enabled = !isMutating,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("return_rental_${owned.id}")
                            ) {
                                Text("Return", color = AmberGlow, fontWeight = FontWeight.Bold)
                            }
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
            hasActiveRental = hasActiveRental,
            nextRentalAllowedAtMs = nextRentalAllowedAtMs,
            onDismiss = { inspectingCar = null },
            onSettleRental = {
                inspectingCar = null
                onSettleRental(owned.id)
            },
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
    ownedCars: List<OwnedCar>,
    coreBalance: Double,
    nowMs: Long,
    isMutating: Boolean,
    onBack: () -> Unit,
    onPurchaseUpgrade: (UpgradeCategory, Int, Double) -> Unit,
    onRepairCar: (repairEngine: Boolean, repairGearbox: Boolean, costCore: Double, targetHealthPct: Double) -> Unit,
    onSwapTransmission: (TransmissionMode) -> Unit,
    onSettleRental: () -> Unit,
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
                        Text(
                            text = if (tuned.isRental) "RENTAL SERVICE BAY" else "REAL-TIME TUNING BAY",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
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

        if (tuned.isRental) {
            item {
                val remMs = (tuned.rentalExpiresAtMs - nowMs).coerceAtLeast(0L)
                val dmgFee = tuned.rentalDamageSettlementCore()
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ElectricCyan.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RENTAL PASS · ${formatCountdown(remMs)} LEFT",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                fontWeight = FontWeight.Bold
                            )
                            BadgeChip("${"%.2fx".format(tuned.effectiveEarningMultiplier)} PAY (½)", AmberGlow)
                        }
                        Text(
                            text = "Permanent upgrades are locked on rented vehicles. Returning settles §${formatCore(minOf(coreBalance, dmgFee))} in damage fees and triggers a 15m rental cooldown.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SlateMuted
                        )
                        OutlinedButton(
                            onClick = onSettleRental,
                            enabled = !isMutating,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("tuning_settle_rental_button")
                        ) {
                            Text(
                                text = if (dmgFee > 0.5) {
                                    "Settle & Return Rental (-§${formatCore(minOf(coreBalance, dmgFee))})"
                                } else {
                                    "Return Rental Early (No Damage Fee)"
                                },
                                color = AmberGlow,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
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

        // Mechanical Integrity & Realistic Rebuild Service Card
        item {
            val engHealth = tuned.engineHealthPct
            val gbxHealth = tuned.gearboxHealthPct
            val engDamaged = engHealth < 99.5f
            val gbxDamaged = gbxHealth < 99.5f
            val engCost = tuned.engineRebuildCostCore(engHealth)
            val gbxCost = tuned.gearboxRebuildCostCore(gbxHealth)
            val totalCost = engCost + gbxCost
            val softlock = evaluateSoftlockStatus(tuned, ownedCars, coreBalance)

            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (engHealth <= 0.5f || gbxHealth <= 0.5f) RacingCrimson else MetalBorder,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mechanical Integrity & Rebuild", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${tuned.base.carClass.displayName} service tier (${"%.2fx".format(tuned.classRepairMultiplier)}) · Synchro ${"%.2fx".format(tuned.synchroDurability)} · Cooling ${"%.2fx".format(tuned.coolingCapacity)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateMuted
                            )
                        }
                        if (!engDamaged && !gbxDamaged) {
                            BadgeChip("100% HEALTHY", EmeraldCore)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RepairMetricBox(
                            title = "ENGINE",
                            healthPct = engHealth,
                            costCore = engCost,
                            canAfford = coreBalance >= engCost,
                            allowLimpPatch = softlock.isSoftlocked && engHealth <= 0.5f && coreBalance < engCost,
                            isMutating = isMutating,
                            tag = "rebuild_engine_button",
                            onRepair = { cost, targetPct ->
                                onRepairCar(true, false, cost, targetPct)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        RepairMetricBox(
                            title = "GEARBOX",
                            healthPct = gbxHealth,
                            costCore = gbxCost,
                            canAfford = coreBalance >= gbxCost,
                            allowLimpPatch = softlock.isSoftlocked && gbxHealth <= 0.5f && !tuned.isElectric && coreBalance < gbxCost,
                            isMutating = isMutating,
                            tag = "rebuild_gearbox_button",
                            onRepair = { cost, targetPct ->
                                onRepairCar(false, true, cost, targetPct)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (engDamaged && gbxDamaged) {
                        val canAffordBoth = coreBalance >= totalCost
                        val anyBlown = engHealth <= 0.5f || (gbxHealth <= 0.5f && !tuned.isElectric)
                        val allowFullLimpPatch = softlock.isSoftlocked && anyBlown
                        val limpEng = engHealth <= 0.5f
                        val limpGbx = gbxHealth <= 0.5f && !tuned.isElectric
                        Button(
                            onClick = {
                                if (canAffordBoth) {
                                    onRepairCar(true, true, totalCost, 100.0)
                                } else if (allowFullLimpPatch) {
                                    onRepairCar(limpEng, limpGbx, 0.0, 35.0)
                                }
                            },
                            enabled = (canAffordBoth || allowFullLimpPatch) && !isMutating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = when {
                                    canAffordBoth -> EmeraldCore
                                    allowFullLimpPatch -> AmberGlow
                                    else -> CarbonElevated
                                },
                                contentColor = DarkTextOnCyan
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("rebuild_all_button")
                        ) {
                            Text(
                                text = when {
                                    canAffordBoth -> "Full Drivetrain Rebuild — §${formatCore(totalCost)}"
                                    allowFullLimpPatch -> "Emergency Limp Patch 35% (Free)"
                                    else -> "Need §${formatCore(totalCost)} for Full Rebuild"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (tuned.isRental && tuned.isWrecked && !softlock.canAffordMinDrivableRepair) {
                        val settlement = minOf(coreBalance, tuned.rentalDamageSettlementCore())
                        Button(
                            onClick = onSettleRental,
                            enabled = !isMutating,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberGlow,
                                contentColor = DarkTextOnCyan
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("rebuild_settle_rental_button")
                        ) {
                            Text(
                                text = "Settle & Return Rental (§${formatCore(settlement)})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else if (softlock.isCurrentCarWrecked && !softlock.isSoftlocked && !softlock.canAffordMinDrivableRepair) {
                        val guidance = when {
                            softlock.hasOtherWorkingCar -> "Roadside Limp Patch unavailable: switch to a working car in your Garage to earn § core."
                            softlock.hasOtherAffordableCar -> "Roadside Limp Patch unavailable: you can afford to repair another car in your Garage."
                            else -> "Roadside Limp Patch unavailable."
                        }
                        Text(
                            text = guidance,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGlow
                        )
                    }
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
                        enabled = !tuned.isRental && !isMaxed && canAfford && !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = when {
                                tuned.isRental -> CarbonElevated
                                isMaxed -> CarbonElevated
                                canAfford -> EmeraldCore
                                else -> CarbonElevated
                            },
                            contentColor = DarkTextOnCyan
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("upgrade_${category.name.lowercase()}")
                    ) {
                        Text(
                            text = when {
                                tuned.isRental -> "RENTAL LOCKED"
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
private fun RepairMetricBox(
    title: String,
    healthPct: Float,
    costCore: Double,
    canAfford: Boolean,
    allowLimpPatch: Boolean,
    isMutating: Boolean,
    tag: String,
    onRepair: (costCore: Double, targetHealthPct: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val damaged = healthPct < 99.5f
    val col = healthColor(healthPct)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CarbonSurfaceVariant)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = SlateMuted)
            Text("${healthPct.roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = col, fontWeight = FontWeight.Bold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CarbonElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((healthPct / 100f).coerceIn(0f, 1f))
                    .height(6.dp)
                    .background(col)
            )
        }
        if (damaged) {
            Button(
                onClick = {
                    if (canAfford) {
                        onRepair(costCore, 100.0)
                    } else if (allowLimpPatch) {
                        onRepair(0.0, 35.0)
                    }
                },
                enabled = (canAfford || allowLimpPatch) && !isMutating,
                colors = ButtonDefaults.buttonColors(
                    containerColor = when {
                        canAfford -> EmeraldCore
                        allowLimpPatch -> AmberGlow
                        else -> CarbonElevated
                    },
                    contentColor = DarkTextOnCyan
                ),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .testTag(tag)
            ) {
                Text(
                    text = when {
                        canAfford -> "Rebuild §${formatCore(costCore)}"
                        allowLimpPatch -> "Limp Patch 35% (Free)"
                        else -> "Need §${formatCore(costCore)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (allowLimpPatch) {
                Text(
                    text = "Full 100%: §${formatCore(costCore)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }
        } else {
            Text("Optimal", style = MaterialTheme.typography.labelSmall, color = EmeraldCore)
        }
    }
}

private fun healthColor(pct: Float): Color = when {
    pct <= 35f -> RacingCrimson
    pct <= 70f -> AmberGlow
    else -> EmeraldCore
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
