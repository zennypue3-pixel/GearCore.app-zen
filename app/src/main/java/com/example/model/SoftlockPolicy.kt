package com.example.model

import com.example.data.GlobalCarCatalog

data class SoftlockStatus(
    val isCurrentCarWrecked: Boolean,
    val minDrivableCostCore: Double,
    val canAffordMinDrivableRepair: Boolean,
    val hasOtherWorkingCar: Boolean,
    val hasOtherAffordableCar: Boolean,
    val onlyOneCarOrAllWrecked: Boolean,
    val isSoftlocked: Boolean
)

/**
 * Evaluates whether the player is genuinely softlocked and eligible for a Free Roadside Limp Patch (35%).
 *
 * Eligibility requires ALL of:
 * 1. The target car is actually wrecked (engine <= 0.5% or non-EV gearbox <= 0.5%).
 * 2. Only 1 car is owned OR every owned car in the garage is wrecked (no working backup car).
 * 3. Insufficient money to repair the target car's wrecked part(s) AND insufficient money to repair
 *    any other wrecked car in the garage.
 */
fun evaluateSoftlockStatus(
    targetCar: TunedCarSpec,
    ownedCars: List<OwnedCar>,
    coreBalance: Double,
    engineHealthOverridePct: Float? = null,
    gearboxHealthOverridePct: Float? = null
): SoftlockStatus {
    val engPct = engineHealthOverridePct ?: targetCar.engineHealthPct
    val gbxPct = gearboxHealthOverridePct ?: targetCar.gearboxHealthPct
    val isCurrentWrecked = engPct <= 0.5f || (gbxPct <= 0.5f && !targetCar.isElectric)
    val minDrivableCost = targetCar.minRepairToDriveCostCore(engPct, gbxPct)
    val canAffordThis = coreBalance >= minDrivableCost

    val otherCars = ownedCars
        .filter { it.id != targetCar.owned.id }
        .map { TunedCarSpec(GlobalCarCatalog.findById(it.carModelId), it) }
        .filter { !it.isRentalExpired }

    val hasOtherWorkingCar = otherCars.any { !it.isWrecked }
    val hasOtherAffordableCar = otherCars.any { it.isWrecked && coreBalance >= it.minRepairToDriveCostCore() }
    val onlyOneOrAllWrecked = ownedCars.count { !it.rentalPass || System.currentTimeMillis() < it.rentalExpiresAtMs } <= 1 || !hasOtherWorkingCar

    val isSoftlocked = !targetCar.isRental &&
        isCurrentWrecked &&
        onlyOneOrAllWrecked &&
        !canAffordThis &&
        !hasOtherAffordableCar

    return SoftlockStatus(
        isCurrentCarWrecked = isCurrentWrecked,
        minDrivableCostCore = minDrivableCost,
        canAffordMinDrivableRepair = canAffordThis,
        hasOtherWorkingCar = hasOtherWorkingCar,
        hasOtherAffordableCar = hasOtherAffordableCar,
        onlyOneCarOrAllWrecked = onlyOneOrAllWrecked,
        isSoftlocked = isSoftlocked
    )
}

fun isEmptyGarageSoftlocked(ownedCars: List<OwnedCar>, coreBalance: Double): Boolean {
    if (ownedCars.isNotEmpty()) return false
    val minPrice = GlobalCarCatalog.allCars.minOfOrNull { it.priceCore } ?: 14800.0
    return coreBalance < minPrice
}
