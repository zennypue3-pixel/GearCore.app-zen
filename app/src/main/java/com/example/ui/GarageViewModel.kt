package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GarageRepository
import com.example.data.GlobalCarCatalog
import com.example.model.CarSpec
import com.example.model.OwnedCar
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.UpgradeCategory
import com.example.model.UserProfile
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

    fun commitDriveEarnings(ownedCarId: String, earnedCore: Double, distanceKmDelta: Double) {
        if (earnedCore <= 0.01 && distanceKmDelta <= 0.001) return
        viewModelScope.launch {
            repository.recordDriveEarnings(currentUserId, ownedCarId, earnedCore, distanceKmDelta)
                .onFailure { err ->
                    Log.w(TAG, "Failed to sync drive earnings: ${err.message}")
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
