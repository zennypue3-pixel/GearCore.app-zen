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
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.audio.EngineAudioSynthesizer
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.physics.CockpitTelemetry
import com.example.physics.DrivingPhysicsEngine
import com.example.physics.PedalInput
import com.example.ui.components.DualInstrumentCluster
import com.example.ui.components.HardwareSwitchBar
import com.example.ui.components.MultiTouchPedalDeck
import com.example.ui.components.TransmissionShifterConsole
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DarkTextOnCyan
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MetalBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun CockpitScreen(
    activeCar: TunedCarSpec?,
    onOpenDealership: () -> Unit,
    onSwapTransmissionMode: (String, TransmissionMode) -> Unit,
    onSyncEarnings: (ownedCarId: String, earnedCore: Double, distanceKm: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    if (activeCar == null) {
        EmptyCockpitState(
            onOpenDealership = onOpenDealership,
            modifier = modifier
        )
        return
    }

    val physics = remember { DrivingPhysicsEngine() }
    val audio = remember { EngineAudioSynthesizer() }
    val audioScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var pedalInput by remember { mutableStateOf(PedalInput()) }
    var telemetry by remember { mutableStateOf(CockpitTelemetry()) }
    var isMuted by remember { mutableStateOf(false) }
    var clutchWarning by remember { mutableStateOf(false) }

    val latestCar by rememberUpdatedState(activeCar)
    val latestPedals by rememberUpdatedState(pedalInput)
    val latestSyncEarnings by rememberUpdatedState(onSyncEarnings)

    // Reset physics when switching to a different car document
    LaunchedEffect(activeCar.owned.id) {
        physics.resetForCar(activeCar)
        pedalInput = PedalInput()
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
            val (earned, dist) = physics.drainEarnedAndDistance()
            latestSyncEarnings(latestCar.owned.id, earned, dist)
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

    // Periodic cloud sync of earned core (§) and kilometers
    LaunchedEffect(activeCar.owned.id) {
        while (isActive) {
            delay(4500L)
            val (earned, dist) = physics.drainEarnedAndDistance()
            if (earned > 0.05 || dist > 0.002) {
                latestSyncEarnings(latestCar.owned.id, earned, dist)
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        val isLandscape = maxWidth > maxHeight

        if (isLandscape) {
            // Landscape Cockpit Layout: Gauges + Side Switches/Shifter + Bottom Pedal Deck
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DualInstrumentCluster(
                        car = activeCar,
                        telemetry = telemetry,
                        totalOdometerKm = activeCar.owned.odometerKm,
                        compactMode = true,
                        modifier = Modifier
                            .weight(1.35f)
                            .fillMaxHeight()
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        HardwareSwitchBar(
                            telemetry = telemetry,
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
                            onRefuel = { physics.refuel() }
                        )

                        TransmissionShifterConsole(
                            car = activeCar,
                            telemetry = telemetry,
                            clutchWarning = clutchWarning,
                            onShiftUp = {
                                if (!physics.shiftManualUp(activeCar, pedalInput.clutch)) {
                                    clutchWarning = true
                                }
                            },
                            onShiftDown = {
                                if (!physics.shiftManualDown(activeCar, pedalInput.clutch)) {
                                    clutchWarning = true
                                }
                            },
                            onSelectManualGear = { gear ->
                                if (!physics.setManualGearDirect(activeCar, gear, pedalInput.clutch)) {
                                    clutchWarning = true
                                }
                            },
                            onSelectAutoGate = { gate ->
                                physics.selectAutoGate(activeCar, gate, pedalInput.brake)
                            },
                            onSwapTransmissionMode = { newMode ->
                                onSwapTransmissionMode(activeCar.owned.id, newMode)
                            }
                        )
                    }
                }

                MultiTouchPedalDeck(
                    transmissionMode = activeCar.transmissionMode,
                    pedalInput = pedalInput,
                    onPedalInputChange = { pedalInput = it },
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxWidth()
                )
            }
        } else {
            // Portrait Cockpit Layout: Cluster Top -> Switches & Shifter Middle -> 3-Pedal Deck Bottom
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DualInstrumentCluster(
                    car = activeCar,
                    telemetry = telemetry,
                    totalOdometerKm = activeCar.owned.odometerKm,
                    compactMode = false
                )

                HardwareSwitchBar(
                    telemetry = telemetry,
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
                    onRefuel = { physics.refuel() }
                )

                TransmissionShifterConsole(
                    car = activeCar,
                    telemetry = telemetry,
                    clutchWarning = clutchWarning,
                    onShiftUp = {
                        if (!physics.shiftManualUp(activeCar, pedalInput.clutch)) {
                            clutchWarning = true
                        }
                    },
                    onShiftDown = {
                        if (!physics.shiftManualDown(activeCar, pedalInput.clutch)) {
                            clutchWarning = true
                        }
                    },
                    onSelectManualGear = { gear ->
                        if (!physics.setManualGearDirect(activeCar, gear, pedalInput.clutch)) {
                            clutchWarning = true
                        }
                    },
                    onSelectAutoGate = { gate ->
                        physics.selectAutoGate(activeCar, gate, pedalInput.brake)
                    },
                    onSwapTransmissionMode = { newMode ->
                        onSwapTransmissionMode(activeCar.owned.id, newMode)
                    }
                )

                MultiTouchPedalDeck(
                    transmissionMode = activeCar.transmissionMode,
                    pedalInput = pedalInput,
                    onPedalInputChange = { pedalInput = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun EmptyCockpitState(
    onOpenDealership: () -> Unit,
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
                    text = "Visit the Global Dealership to buy your first car with your §25,000 starter balance, inspect common or mechanic-level specs, and hit the road.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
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
