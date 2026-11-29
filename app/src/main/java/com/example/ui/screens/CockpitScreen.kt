package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.EngineAudioSynthesizer
import com.example.model.OwnedCar
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.evaluateSoftlockStatus
import com.example.model.isEmptyGarageSoftlocked
import com.example.physics.CockpitTelemetry
import com.example.physics.DrivingPhysicsEngine
import com.example.physics.PedalInput
import com.example.physics.TelemetrySyncBatch
import com.example.ui.components.DualInstrumentCluster
import com.example.ui.components.HardwareSwitchBar
import com.example.ui.components.TwoThumbDrivingDeck
import com.example.ui.formatCore
import com.example.ui.formatCountdown
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldCore
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.RacingCrimson
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun CockpitScreen(
    activeCar: TunedCarSpec?,
    ownedCars: List<OwnedCar>,
    coreBalance: Double,
    isMutating: Boolean,
    onOpenDealership: () -> Unit,
    onOpenGarage: () -> Unit,
    onSwapTransmissionMode: (String, TransmissionMode) -> Unit,
    onSyncTelemetry: (ownedCarId: String, batch: TelemetrySyncBatch) -> Unit,
    onRepairCar: (
        ownedCarId: String,
        repairEngine: Boolean,
        repairGearbox: Boolean,
        costCore: Double,
        targetHealthPct: Double,
        localEngineHealthPct: Float,
        localGearboxHealthPct: Float,
        onRepaired: () -> Unit
    ) -> Unit,
    onSettleRental: (rentalCarId: String) -> Unit = {},
    onClaimRecoveryLoaner: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (activeCar == null) {
        EmptyCockpitState(
            isEmptySoftlocked = isEmptyGarageSoftlocked(ownedCars, coreBalance),
            isMutating = isMutating,
            onOpenDealership = onOpenDealership,
            onClaimRecoveryLoaner = onClaimRecoveryLoaner,
            modifier = modifier
        )
        return
    }

    val physics = remember { DrivingPhysicsEngine() }
    val audio = remember { EngineAudioSynthesizer() }
    val audioScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var pedalInput by remember { mutableStateOf(PedalInput()) }
    var telemetry by remember { mutableStateOf(CockpitTelemetry()) }
    var isMuted by remember { mutableStateOf(false) }
    var clutchWarning by remember { mutableStateOf(false) }
    var lastHapticGrindMs by remember { mutableLongStateOf(0L) }
    var lastHapticOverRevMs by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(activeCar.isRental, activeCar.rentalExpiresAtMs) {
        if (activeCar.isRental) {
            while (isActive) {
                nowMs = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val latestCar by rememberUpdatedState(activeCar)
    val latestPedals by rememberUpdatedState(pedalInput)
    val latestSyncTelemetry by rememberUpdatedState(onSyncTelemetry)

    // Reset physics when switching to a different car document
    LaunchedEffect(activeCar.owned.id) {
        physics.resetForCar(activeCar)
        pedalInput = PedalInput()
    }

    // Apply cloud-persisted repair or PB updates while staying in Cockpit
    LaunchedEffect(
        activeCar.owned.engineHealthPct,
        activeCar.owned.gearboxHealthPct,
        activeCar.owned.bestZeroToHundredSec,
        activeCar.owned.bestQuarterMileSec
    ) {
        physics.syncFromOwnedCar(activeCar.owned)
    }

    // Audio lifecycle management
    DisposableEffect(lifecycleOwner) {
        audio.start(audioScope)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> audio.setMuted(true)
                Lifecycle.Event.ON_RESUME -> audio.setMuted(isMuted)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            val batch = physics.drainSyncBatch()
            latestSyncTelemetry(latestCar.owned.id, batch)
            audio.stop()
        }
    }

    // 60Hz Fixed-Frame Physics Loop
    LaunchedEffect(activeCar.owned.id) {
        var lastFrameNanos = 0L
        while (isActive) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = (frameNanos - lastFrameNanos) / 1_000_000_000.0
                    val next = physics.step(dtSec, latestCar, latestPedals)
                    telemetry = next
                    audio.updateState(latestCar, next, latestPedals.throttle)
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    // Haptic shudder on synchro gear grind or severe over-rev
    LaunchedEffect(telemetry.gearGrindAtMs) {
        if (telemetry.gearGrindAtMs > lastHapticGrindMs) {
            lastHapticGrindMs = telemetry.gearGrindAtMs
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    LaunchedEffect(telemetry.overRevAtMs) {
        if (telemetry.isOverRevving && telemetry.overRevAtMs - lastHapticOverRevMs > 260L) {
            lastHapticOverRevMs = telemetry.overRevAtMs
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Immediate sync when critical breakdown occurs
    LaunchedEffect(telemetry.isEngineBlown, telemetry.isGearboxBlown) {
        if (telemetry.isEngineBlown || telemetry.isGearboxBlown) {
            val batch = physics.drainSyncBatch()
            latestSyncTelemetry(latestCar.owned.id, batch)
        }
    }

    // Periodic cloud sync of earned core (§), kilometers, health & drag PBs
    LaunchedEffect(activeCar.owned.id) {
        while (isActive) {
            delay(4500L)
            val batch = physics.drainSyncBatch()
            if (batch.earnedCore > 0.05 || batch.distanceKmDelta > 0.002 || batch.shouldUpdateCarState) {
                latestSyncTelemetry(latestCar.owned.id, batch)
            }
        }
    }

    // Clear clutch shift warning automatically
    LaunchedEffect(clutchWarning) {
        if (clutchWarning) {
            delay(1500L)
            clutchWarning = false
        }
    }

    val criticalBreakdown = telemetry.isEngineBlown || telemetry.isGearboxBlown

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        val isLandscape = maxWidth > maxHeight

        if (isLandscape) {
            // Landscape Cockpit Layout: Cluster (with center column) + Hardware Switches Top | 2-Thumb 4-Control Deck Bottom
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(0.49f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DualInstrumentCluster(
                        car = activeCar,
                        telemetry = telemetry,
                        totalOdometerKm = activeCar.owned.odometerKm,
                        compactMode = true,
                        onArmOrResetDrag = { physics.armOrResetDragTimer() },
                        modifier = Modifier
                            .weight(1.45f)
                            .fillMaxHeight()
                    )

                    HardwareSwitchBar(
                        telemetry = telemetry,
                        transmissionMode = activeCar.transmissionMode,
                        isMuted = isMuted,
                        onToggleIgnition = { physics.toggleIgnition(activeCar) },
                        onToggleLeft = { physics.toggleLeftIndicator() },
                        onToggleHazards = { physics.toggleHazards() },
                        onToggleRight = { physics.toggleRightIndicator() },
                        onToggleLights = { physics.toggleHeadlights() },
                        onToggleHandbrake = { physics.toggleHandbrake() },
                        onToggleSport = { physics.toggleSportMode() },
                        onToggleMute = {
                            isMuted = !isMuted
                            audio.setMuted(isMuted)
                        },
                        onRefuel = { physics.refuel() },
                        onSwapTransmissionMode = { newMode ->
                            onSwapTransmissionMode(activeCar.owned.id, newMode)
                        },
                        twoRowCompact = true,
                        modifier = Modifier.weight(0.85f)
                    )
                }

                if (criticalBreakdown) {
                    CriticalBreakdownStrip(
                        car = activeCar,
                        ownedCars = ownedCars,
                        telemetry = telemetry,
                        coreBalance = coreBalance,
                        isMutating = isMutating,
                        onQuickRepair = { repairEng, repairGbx, cost, targetPct ->
                            onRepairCar(
                                activeCar.owned.id,
                                repairEng,
                                repairGbx,
                                cost,
                                targetPct,
                                telemetry.engineHealthPct,
                                telemetry.gearboxHealthPct
                            ) {
                                physics.applyRepair(repairEng, repairGbx, targetPct)
                            }
                        },
                        onOpenGarage = onOpenGarage,
                        onSettleRental = {
                            val batch = physics.drainSyncBatch()
                            onSyncTelemetry(activeCar.owned.id, batch)
                            onSettleRental(activeCar.owned.id)
                        }
                    )
                } else if (activeCar.isRental) {
                    ActiveRentalBannerStrip(
                        car = activeCar,
                        telemetry = telemetry,
                        nowMs = nowMs,
                        isMutating = isMutating,
                        onReturnRental = {
                            val batch = physics.drainSyncBatch()
                            onSyncTelemetry(activeCar.owned.id, batch)
                            onSettleRental(activeCar.owned.id)
                        }
                    )
                }

                TwoThumbDrivingDeck(
                    car = activeCar,
                    telemetry = telemetry,
                    clutchWarning = clutchWarning,
                    pedalInput = pedalInput,
                    onPedalInputChange = { pedalInput = it },
                    onSelectManualGear = { gear ->
                        physics.setManualGearDirect(activeCar, gear, pedalInput.clutch)
                    },
                    onSelectAutoGate = { gate ->
                        physics.selectAutoGate(activeCar, gate, pedalInput.brake)
                    },
                    onClutchWarning = { clutchWarning = true },
                    modifier = Modifier
                        .weight(0.51f)
                        .fillMaxWidth()
                )
            }
        } else {
            // Portrait Cockpit Layout: Cluster Top -> Compact Switches -> 2-Thumb 4-Control Deck
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DualInstrumentCluster(
                    car = activeCar,
                    telemetry = telemetry,
                    totalOdometerKm = activeCar.owned.odometerKm,
                    compactMode = false,
                    onArmOrResetDrag = { physics.armOrResetDragTimer() }
                )

                HardwareSwitchBar(
                    telemetry = telemetry,
                    transmissionMode = activeCar.transmissionMode,
                    isMuted = isMuted,
                    onToggleIgnition = { physics.toggleIgnition(activeCar) },
                    onToggleLeft = { physics.toggleLeftIndicator() },
                    onToggleHazards = { physics.toggleHazards() },
                    onToggleRight = { physics.toggleRightIndicator() },
                    onToggleLights = { physics.toggleHeadlights() },
                    onToggleHandbrake = { physics.toggleHandbrake() },
                    onToggleSport = { physics.toggleSportMode() },
                    onToggleMute = {
                        isMuted = !isMuted
                        audio.setMuted(isMuted)
                    },
                    onRefuel = { physics.refuel() },
                    onSwapTransmissionMode = { newMode ->
                        onSwapTransmissionMode(activeCar.owned.id, newMode)
                    },
                    twoRowCompact = false
                )

                if (criticalBreakdown) {
                    CriticalBreakdownStrip(
                        car = activeCar,
                        ownedCars = ownedCars,
                        telemetry = telemetry,
                        coreBalance = coreBalance,
                        isMutating = isMutating,
                        onQuickRepair = { repairEng, repairGbx, cost, targetPct ->
                            onRepairCar(
                                activeCar.owned.id,
                                repairEng,
                                repairGbx,
                                cost,
                                targetPct,
                                telemetry.engineHealthPct,
                                telemetry.gearboxHealthPct
                            ) {
                                physics.applyRepair(repairEng, repairGbx, targetPct)
                            }
                        },
                        onOpenGarage = onOpenGarage,
                        onSettleRental = {
                            val batch = physics.drainSyncBatch()
                            onSyncTelemetry(activeCar.owned.id, batch)
                            onSettleRental(activeCar.owned.id)
                        }
                    )
                } else if (activeCar.isRental) {
                    ActiveRentalBannerStrip(
                        car = activeCar,
                        telemetry = telemetry,
                        nowMs = nowMs,
                        isMutating = isMutating,
                        onReturnRental = {
                            val batch = physics.drainSyncBatch()
                            onSyncTelemetry(activeCar.owned.id, batch)
                            onSettleRental(activeCar.owned.id)
                        }
                    )
                }

                TwoThumbDrivingDeck(
                    car = activeCar,
                    telemetry = telemetry,
                    clutchWarning = clutchWarning,
                    pedalInput = pedalInput,
                    onPedalInputChange = { pedalInput = it },
                    onSelectManualGear = { gear ->
                        physics.setManualGearDirect(activeCar, gear, pedalInput.clutch)
                    },
                    onSelectAutoGate = { gate ->
                        physics.selectAutoGate(activeCar, gate, pedalInput.brake)
                    },
                    onClutchWarning = { clutchWarning = true },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun ActiveRentalBannerStrip(
    car: TunedCarSpec,
    telemetry: CockpitTelemetry,
    nowMs: Long,
    isMutating: Boolean,
    onReturnRental: () -> Unit
) {
    val remMs = (car.rentalExpiresAtMs - nowMs).coerceAtLeast(0L)
    val dmgFee = car.rentalDamageSettlementCore(telemetry.engineHealthPct, telemetry.gearboxHealthPct)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElectricCyan.copy(alpha = 0.11f), RoundedCornerShape(10.dp))
            .border(1.dp, ElectricCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = ElectricCyan,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = "RENTAL ${formatCountdown(remMs)} · ½ mult · Dmg §${formatCore(dmgFee)}",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        OutlinedButton(
            onClick = onReturnRental,
            enabled = !isMutating,
            shape = RoundedCornerShape(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier
                .height(30.dp)
                .testTag("cockpit_return_rental_button")
        ) {
            Text(
                text = "Return",
                style = MaterialTheme.typography.labelSmall,
                color = AmberGlow,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CriticalBreakdownStrip(
    car: TunedCarSpec,
    ownedCars: List<OwnedCar>,
    telemetry: CockpitTelemetry,
    coreBalance: Double,
    isMutating: Boolean,
    onQuickRepair: (repairEngine: Boolean, repairGearbox: Boolean, costCore: Double, targetHealthPct: Double) -> Unit,
    onOpenGarage: () -> Unit,
    onSettleRental: () -> Unit
) {
    val repairEngFull = telemetry.isEngineBlown || telemetry.engineHealthPct < 60f
    val repairGbxFull = telemetry.isGearboxBlown || (telemetry.gearboxHealthPct < 60f && !car.isElectric)
    val engCost = if (repairEngFull) car.engineRebuildCostCore(telemetry.engineHealthPct) else 0.0
    val gbxCost = if (repairGbxFull) car.gearboxRebuildCostCore(telemetry.gearboxHealthPct) else 0.0
    val fullCost = engCost + gbxCost

    val softlock = evaluateSoftlockStatus(
        targetCar = car,
        ownedCars = ownedCars,
        coreBalance = coreBalance,
        engineHealthOverridePct = telemetry.engineHealthPct,
        gearboxHealthOverridePct = telemetry.gearboxHealthPct
    )

    val canAffordFull = coreBalance >= fullCost
    val canAffordBlownOnly = !canAffordFull && softlock.canAffordMinDrivableRepair

    val blownEng = telemetry.isEngineBlown
    val blownGbx = telemetry.isGearboxBlown && !car.isElectric
    val rentalSettlementFee = if (car.isRental) {
        minOf(coreBalance, car.rentalDamageSettlementCore(telemetry.engineHealthPct, telemetry.gearboxHealthPct))
    } else 0.0

    val issueLabel = when {
        blownEng && blownGbx -> "ENGINE & GEARBOX BLOWN"
        blownEng -> "ENGINE SEIZED / BLOWN"
        else -> "GEARBOX SYNCHROS DESTROYED"
    }

    val subtitleText = when {
        canAffordFull -> "Rebuild cost: §${formatCore(fullCost)} core"
        canAffordBlownOnly -> "Fix blown part(s): §${formatCore(softlock.minDrivableCostCore)} core"
        car.isRental -> "Rental damage fee: §${formatCore(rentalSettlementFee)} · Return to settle"
        softlock.hasOtherWorkingCar -> "Need §${formatCore(softlock.minDrivableCostCore)} · Working car available in Garage"
        softlock.hasOtherAffordableCar -> "Need §${formatCore(softlock.minDrivableCostCore)} · Repair another car in Garage"
        else -> "Need §${formatCore(softlock.minDrivableCostCore)} · Free roadside patch → 35%"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(RacingCrimson.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .border(1.dp, RacingCrimson, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = issueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = RacingCrimson,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.labelSmall,
                color = SlateMuted
            )
        }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = {
                when {
                    canAffordFull -> onQuickRepair(repairEngFull, repairGbxFull, fullCost, 100.0)
                    canAffordBlownOnly -> onQuickRepair(blownEng, blownGbx, softlock.minDrivableCostCore, 100.0)
                    car.isRental -> onSettleRental()
                    softlock.isSoftlocked -> onQuickRepair(blownEng, blownGbx, 0.0, 35.0)
                    else -> onOpenGarage()
                }
            },
            enabled = !isMutating,
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    canAffordFull || canAffordBlownOnly -> EmeraldCore
                    car.isRental || softlock.isSoftlocked -> AmberGlow
                    else -> CarbonElevated
                },
                contentColor = if (canAffordFull || canAffordBlownOnly || car.isRental || softlock.isSoftlocked) DarkTextOnCyan else ElectricCyan
            ),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .height(40.dp)
                .testTag(
                    when {
                        canAffordFull || canAffordBlownOnly -> "cockpit_quick_rebuild_button"
                        car.isRental -> "cockpit_settle_rental_button"
                        softlock.isSoftlocked -> "cockpit_limp_patch_button"
                        else -> "cockpit_open_garage_button"
                    }
                )
        ) {
            Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = when {
                    canAffordFull -> "Rebuild"
                    canAffordBlownOnly -> "Fix Blown"
                    car.isRental -> "Settle & Return"
                    softlock.isSoftlocked -> "Limp Patch (Free)"
                    else -> "Garage"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun EmptyCockpitState(
    isEmptySoftlocked: Boolean,
    isMutating: Boolean,
    onOpenDealership: () -> Unit,
    onClaimRecoveryLoaner: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = CarbonSurface,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MetalBorder, RoundedCornerShape(22.dp))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(56.dp)
                )
                Text(
                    text = "Your Cockpit Is Ready",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (isEmptySoftlocked) {
                        "Your garage is empty and your balance is below starter dealership pricing. Claim a free roadside loaner at 35% health to get moving."
                    } else {
                        "Visit the Global Dealership to buy your first car with your §25,000 starter balance, inspect common or mechanic-level specs, and hit the road."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                if (isEmptySoftlocked) {
                    Button(
                        onClick = onClaimRecoveryLoaner,
                        enabled = !isMutating,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberGlow,
                            contentColor = DarkTextOnCyan
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("empty_cockpit_loaner_button")
                    ) {
                        Icon(Icons.Rounded.Build, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Claim Recovery Loaner (Free)", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onOpenDealership,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = DarkTextOnCyan
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("empty_cockpit_dealership_button")
                    ) {
                        Icon(Icons.Rounded.Storefront, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Browse Global Dealership", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
