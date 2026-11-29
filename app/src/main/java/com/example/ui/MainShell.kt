package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.GarageRepository
import com.example.model.TunedCarSpec
import com.example.ui.components.CarSpecsDialog
import com.example.ui.screens.CockpitScreen
import com.example.ui.screens.DealershipScreen
import com.example.ui.screens.GarageAndTuningScreen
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
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

enum class AppTab(val label: String, val icon: ImageVector, val tag: String) {
    COCKPIT("Cockpit", Icons.Rounded.Speed, "nav_cockpit"),
    DEALERSHIP("Dealership", Icons.Rounded.Storefront, "nav_dealership"),
    GARAGE("Garage", Icons.Rounded.DirectionsCar, "nav_garage")
}

@Composable
fun MainShell(
    currentUserId: String,
    displayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: GarageViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                GarageViewModel(
                    repository = GarageRepository(db),
                    currentUserId = currentUserId,
                    initialDisplayName = displayName
                )
            }
        }
    )

    val uiState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(AppTab.COCKPIT) }
    var inspectActiveCar by remember { mutableStateOf<TunedCarSpec?>(null) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(3200L)
            viewModel.clearStatusBanner()
        }
    }

    if (activeTab != AppTab.COCKPIT) {
        BackHandler { activeTab = AppTab.COCKPIT }
    }

    val currentData = (uiState as? UiState.Success)?.data
    val coreBalance = currentData?.profile?.coreBalance ?: 25000.0
    val activeCar = currentData?.activeCar

    // Automatically settle and return any active rental when its pass expires in real time
    LaunchedEffect(currentData?.ownedCars) {
        val activeRental = currentData?.ownedCars?.firstOrNull { it.rentalPass } ?: return@LaunchedEffect
        while (true) {
            val remainingMs = activeRental.rentalExpiresAtMs - System.currentTimeMillis()
            if (remainingMs <= 0L) {
                viewModel.settleAndReturnRental(activeRental.id, expiredAutomatically = true)
                break
            }
            delay(minOf(remainingMs + 150L, 15_000L))
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useRail = maxWidth > maxHeight && maxWidth >= 600.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                CoreTopBar(
                    coreBalance = coreBalance,
                    activeCar = activeCar,
                    onInspectActiveCar = { activeCar?.let { inspectActiveCar = it } },
                    onSignOut = { signOut(credentialManager, scope) }
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = CarbonSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        AppTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = DarkTextOnCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = ElectricCyan,
                                    unselectedIconColor = SlateMuted,
                                    unselectedTextColor = SlateMuted
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = CarbonSurface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        Spacer(Modifier.weight(1f))
                        AppTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = DarkTextOnCyan,
                                    selectedTextColor = ElectricCyan,
                                    indicatorColor = ElectricCyan,
                                    unselectedIconColor = SlateMuted,
                                    unselectedTextColor = SlateMuted
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (val state = uiState) {
                        is UiState.Loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = ElectricCyan)
                                    Spacer(Modifier.size(12.dp))
                                    Text("Syncing Cloud Garage...", color = SlateMuted)
                                }
                            }
                        }

                        is UiState.Error -> {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    color = CarbonSurface,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.border(1.dp, RacingCrimson, RoundedCornerShape(16.dp))
                                ) {
                                    Text(
                                        text = state.message,
                                        color = RacingCrimson,
                                        modifier = Modifier.padding(20.dp)
                                    )
                                }
                            }
                        }

                        is UiState.Success -> {
                            val data = state.data
                            when (activeTab) {
                                AppTab.COCKPIT -> CockpitScreen(
                                    activeCar = data.activeCar,
                                    ownedCars = data.ownedCars,
                                    coreBalance = data.profile.coreBalance,
                                    isMutating = isMutating,
                                    onOpenDealership = { activeTab = AppTab.DEALERSHIP },
                                    onOpenGarage = { activeTab = AppTab.GARAGE },
                                    onSwapTransmissionMode = { carId, mode ->
                                        viewModel.switchTransmission(carId, mode)
                                    },
                                    onSyncTelemetry = { carId, batch ->
                                        viewModel.commitDriveTelemetry(carId, batch)
                                    },
                                    onRepairCar = { carId, repairEng, repairGbx, cost, targetPct, engPct, gbxPct, onRepaired ->
                                        viewModel.repairCar(
                                            ownedCarId = carId,
                                            repairEngine = repairEng,
                                            repairGearbox = repairGbx,
                                            costCore = cost,
                                            targetHealthPct = targetPct,
                                            localEngineHealthPct = engPct,
                                            localGearboxHealthPct = gbxPct,
                                            onRepaired = onRepaired
                                        )
                                    },
                                    onSettleRental = { rentalId ->
                                        viewModel.settleAndReturnRental(rentalId)
                                    },
                                    onClaimRecoveryLoaner = {
                                        viewModel.claimRecoveryLoanerCar()
                                    }
                                )

                                AppTab.DEALERSHIP -> DealershipScreen(
                                    coreBalance = data.profile.coreBalance,
                                    ownedCars = data.ownedCars,
                                    nextRentalAllowedAtMs = data.profile.nextRentalAllowedAtMs,
                                    isMutating = isMutating,
                                    onBuyCar = { carSpec ->
                                        viewModel.buyCar(carSpec) {
                                            activeTab = AppTab.COCKPIT
                                        }
                                    },
                                    onRentCar = { carSpec, pass ->
                                        viewModel.rentCar(carSpec, pass) {
                                            activeTab = AppTab.COCKPIT
                                        }
                                    }
                                )

                                AppTab.GARAGE -> GarageAndTuningScreen(
                                    ownedCars = data.ownedCars,
                                    activeCarId = data.activeCar?.owned?.id ?: "",
                                    coreBalance = data.profile.coreBalance,
                                    nextRentalAllowedAtMs = data.profile.nextRentalAllowedAtMs,
                                    isMutating = isMutating,
                                    onSelectActiveCar = { carId ->
                                        viewModel.selectActiveCar(carId)
                                    },
                                    onDriveCar = { carId ->
                                        viewModel.selectActiveCar(carId) {
                                            activeTab = AppTab.COCKPIT
                                        }
                                    },
                                    onPurchaseUpgrade = { owned, cat, stage, cost ->
                                        viewModel.purchaseUpgrade(owned, cat, stage, cost)
                                    },
                                    onRepairCar = { carId, repairEng, repairGbx, cost, targetPct ->
                                        viewModel.repairCar(carId, repairEng, repairGbx, cost, targetPct)
                                    },
                                    onSwapTransmission = { carId, mode ->
                                        viewModel.switchTransmission(carId, mode)
                                    },
                                    onSettleRental = { rentalId ->
                                        viewModel.settleAndReturnRental(rentalId)
                                    },
                                    onOpenDealership = { activeTab = AppTab.DEALERSHIP },
                                    onClaimRecoveryLoaner = {
                                        viewModel.claimRecoveryLoanerCar {
                                            activeTab = AppTab.COCKPIT
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // Floating Toast / Status Banner
                    androidx.compose.animation.AnimatedVisibility(
                        visible = statusBanner != null,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                    ) {
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                        ) {
                            Text(
                                text = statusBanner ?: "",
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    inspectActiveCar?.let { tuned ->
        val successData = (uiState as? UiState.Success)?.data
        CarSpecsDialog(
            carSpec = tuned.base,
            ownedCar = tuned.owned,
            coreBalance = successData?.profile?.coreBalance ?: 0.0,
            isMutating = isMutating,
            hasActiveRental = successData?.ownedCars?.any { it.rentalPass } ?: false,
            nextRentalAllowedAtMs = successData?.profile?.nextRentalAllowedAtMs ?: 0L,
            onDismiss = { inspectActiveCar = null },
            onSettleRental = {
                inspectActiveCar = null
                viewModel.settleAndReturnRental(tuned.owned.id)
            },
            onTuneCar = {
                inspectActiveCar = null
                activeTab = AppTab.GARAGE
            }
        )
    }
}

@Composable
private fun CoreTopBar(
    coreBalance: Double,
    activeCar: TunedCarSpec?,
    onInspectActiveCar: () -> Unit,
    onSignOut: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(CarbonSurface)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "COREDRIVE",
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan,
                fontWeight = FontWeight.Bold
            )
            if (activeCar != null) {
                val prefix = if (activeCar.isRental) "[RENTAL] " else ""
                Text(
                    text = "$prefix${activeCar.base.brand} ${activeCar.base.model} · ${activeCar.effectivePeakHp} HP",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable(onClick = onInspectActiveCar)
                )
            } else {
                Text(
                    text = "NO ACTIVE VEHICLE",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // § core wallet badge (1:1 USD)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(CarbonSurfaceVariant)
                    .border(1.dp, EmeraldCore.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("core_balance_pill"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "§${formatCore(coreBalance)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = EmeraldCore,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "core",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
            }

            IconButton(
                onClick = onSignOut,
                modifier = Modifier.testTag("sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = "Sign out",
                    tint = SlateMuted
                )
            }
        }
    }
}
