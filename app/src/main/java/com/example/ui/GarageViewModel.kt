package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GarageRepository
import com.example.data.GlobalCarCatalog
import com.example.model.CarSpec
import com.example.model.OwnedCar
import com.example.model.RentalPassOption
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.UpgradeCategory
import com.example.model.UserProfile
import com.example.model.evaluateSoftlockStatus
import com.example.model.isEmptyGarageSoftlocked
import com.example.physics.TelemetrySyncBatch
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class GarageDashboardData(
    val profile: UserProfile,
    val ownedCars: List<OwnedCar>,
    val activeCar: TunedCarSpec?
)

class GarageViewModel(
    private val repository: GarageRepository,
    private val currentUserId: String,
    private val initialDisplayName: String
) : ViewModel() {

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isMutating = MutableStateFlow(false)
    val isMutating: StateFlow<Boolean> = _isMutating.asStateFlow()

    val dashboardState: StateFlow<UiState<GarageDashboardData>> =
        combine(
            repository.observeUserProfile(currentUserId),
            repository.observeGarage(currentUserId)
        ) { profile, garage ->
            val resolvedProfile = profile ?: UserProfile(
                userId = currentUserId,
                displayName = initialDisplayName.ifBlank { "Driver" },
                coreBalance = 25000.0
            )
            val activeOwned = garage.firstOrNull { it.id == resolvedProfile.activeCarId }
                ?: garage.firstOrNull()
            val activeTuned = activeOwned?.let { owned ->
                TunedCarSpec(GlobalCarCatalog.findById(owned.carModelId), owned)
            }
            GarageDashboardData(
                profile = resolvedProfile,
                ownedCars = garage.sortedByDescending { it.id == activeOwned?.id },
                activeCar = activeTuned
            )
        }
            .map<GarageDashboardData, UiState<GarageDashboardData>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing garage state", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to sync cloud garage"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, initialDisplayName)
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Could not initialize driver profile."
                }
        }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun buyCar(carSpec: CarSpec, onPurchased: () -> Unit = {}) {
        if (_isMutating.value) return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.buyCar(currentUserId, carSpec)
            _isMutating.value = false
            result.onSuccess {
                _statusBanner.value = "Purchased ${carSpec.fullName} for §${formatCore(carSpec.priceCore)}!"
                onPurchased()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Purchase failed."
            }
        }
    }

    fun rentCar(carSpec: CarSpec, pass: RentalPassOption, onRented: () -> Unit = {}) {
        if (_isMutating.value) return
        val data = (dashboardState.value as? UiState.Success)?.data
        if (data != null) {
            if (data.ownedCars.any { it.rentalPass }) {
                _statusBanner.value = "Rental limit: return your current rental before renting another car."
                return
            }
            val nowMs = System.currentTimeMillis()
            if (nowMs < data.profile.nextRentalAllowedAtMs) {
                val mins = ((data.profile.nextRentalAllowedAtMs - nowMs) / 60_000L) + 1L
                _statusBanner.value = "Rental cooldown active (${mins}m remaining)."
                return
            }
        }
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.rentCar(currentUserId, carSpec, pass)
            _isMutating.value = false
            result.onSuccess {
                val fee = carSpec.rentalPriceCore(pass)
                _statusBanner.value = "Rented ${carSpec.fullName} (${pass.label}) for §${formatCore(fee)}!"
                onRented()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Rental failed."
            }
        }
    }

    fun settleAndReturnRental(rentalCarId: String, expiredAutomatically: Boolean = false, onSettled: () -> Unit = {}) {
        if (_isMutating.value) return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.settleAndReturnRental(currentUserId, rentalCarId)
            _isMutating.value = false
            result.onSuccess { feeCharged ->
                val prefix = if (expiredAutomatically) "Rental pass expired" else "Rental returned"
                _statusBanner.value = if (feeCharged > 0.5) {
                    "$prefix — Damage fee: -§${formatCore(feeCharged)} (15m rental cooldown)"
                } else {
                    "$prefix cleanly — No damage fee (15m rental cooldown)"
                }
                onSettled()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not settle rental."
            }
        }
    }

    fun selectActiveCar(ownedCarId: String, onSelected: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.setActiveCar(currentUserId, ownedCarId)
            result.onSuccess {
                onSelected()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Failed to switch vehicle."
            }
        }
    }

    fun purchaseUpgrade(
        ownedCar: OwnedCar,
        category: UpgradeCategory,
        nextStage: Int,
        costCore: Double
    ) {
        if (_isMutating.value) return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.purchaseUpgrade(
                userId = currentUserId,
                ownedCarId = ownedCar.id,
                category = category,
                nextStage = nextStage,
                costCore = costCore
            )
            _isMutating.value = false
            result.onSuccess {
                _statusBanner.value = "Installed ${category.title} Stage $nextStage (-§${formatCore(costCore)})"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Upgrade failed."
            }
        }
    }

    fun switchTransmission(ownedCarId: String, mode: TransmissionMode) {
        if (_isMutating.value) return
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.switchTransmissionMode(currentUserId, ownedCarId, mode)
            _isMutating.value = false
            result.onSuccess {
                _statusBanner.value = "Transmission set to ${mode.displayName}"
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Transmission swap failed."
            }
        }
    }

    fun commitDriveTelemetry(ownedCarId: String, batch: TelemetrySyncBatch) {
        if (batch.earnedCore <= 0.01 && batch.distanceKmDelta <= 0.001 && !batch.shouldUpdateCarState) return
        viewModelScope.launch {
            repository.syncTelemetryAndEarnings(currentUserId, ownedCarId, batch)
                .onFailure { err ->
                    Log.w(TAG, "Failed to sync drive telemetry: ${err.message}")
                }
        }
    }

    fun repairCar(
        ownedCarId: String,
        repairEngine: Boolean,
        repairGearbox: Boolean,
        costCore: Double,
        targetHealthPct: Double = 100.0,
        localEngineHealthPct: Float? = null,
        localGearboxHealthPct: Float? = null,
        onRepaired: () -> Unit = {}
    ) {
        if (_isMutating.value || (!repairEngine && !repairGearbox)) return

        if (costCore <= 0.0 || targetHealthPct < 99.0) {
            val data = (dashboardState.value as? UiState.Success)?.data
            val owned = data?.ownedCars?.firstOrNull { it.id == ownedCarId }
            if (data == null || owned == null) {
                _statusBanner.value = "Vehicle not ready for roadside patch."
                return
            }
            val tuned = TunedCarSpec(GlobalCarCatalog.findById(owned.carModelId), owned)
            val softlock = evaluateSoftlockStatus(
                targetCar = tuned,
                ownedCars = data.ownedCars,
                coreBalance = data.profile.coreBalance,
                engineHealthOverridePct = localEngineHealthPct,
                gearboxHealthOverridePct = localGearboxHealthPct
            )
            if (!softlock.isSoftlocked) {
                _statusBanner.value = when {
                    !softlock.isCurrentCarWrecked -> "Limp Patch only applies when a car is wrecked."
                    softlock.canAffordMinDrivableRepair -> "You have enough § core to repair this car."
                    softlock.hasOtherWorkingCar -> "You still have a working car in your Garage."
                    softlock.hasOtherAffordableCar -> "You can afford to repair another car in your Garage."
                    else -> "Free Limp Patch only applies when softlocked."
                }
                return
            }
        }

        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.repairCar(
                userId = currentUserId,
                ownedCarId = ownedCarId,
                repairEngine = repairEngine,
                repairGearbox = repairGearbox,
                costCore = costCore,
                targetHealthPct = targetHealthPct
            )
            _isMutating.value = false
            result.onSuccess {
                onRepaired()
                val partLabel = when {
                    repairEngine && repairGearbox -> "Engine & Gearbox"
                    repairEngine -> "Engine"
                    else -> "Gearbox"
                }
                _statusBanner.value = if (targetHealthPct < 99.0) {
                    "Roadside Limp Patch applied: $partLabel at ${targetHealthPct.toInt()}% (Free)"
                } else {
                    "$partLabel rebuilt to 100% (-§${formatCore(costCore)})"
                }
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Repair failed."
            }
        }
    }

    fun claimRecoveryLoanerCar(onClaimed: () -> Unit = {}) {
        if (_isMutating.value) return
        val data = (dashboardState.value as? UiState.Success)?.data
        if (data == null || !isEmptyGarageSoftlocked(data.ownedCars, data.profile.coreBalance)) {
            _statusBanner.value = "Recovery loaner only applies when you have 0 cars and insufficient core (§)."
            return
        }
        viewModelScope.launch {
            _isMutating.value = true
            val result = repository.claimRecoveryLoanerCar(currentUserId)
            _isMutating.value = false
            result.onSuccess {
                _statusBanner.value = "Roadside Recovery Loaner delivered (35% limp health)!"
                onClaimed()
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not claim recovery loaner."
            }
        }
    }

    private companion object {
        const val TAG = "GarageVM"
    }
}

fun formatCore(amount: Double): String {
    val rounded = kotlin.math.round(amount).toLong()
    return "%,d".format(rounded)
}

fun formatCountdown(remainingMs: Long): String {
    val totalSec = (remainingMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%dh %02dm".format(hours, mins)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}
