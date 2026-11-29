package com.example

import com.example.data.GlobalCarCatalog
import com.example.model.ContractType
import com.example.model.DrivingContractGenerator
import com.example.model.OwnedCar
import com.example.model.RentalPassOption
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.evaluateSoftlockStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EconomyAndRentalTest {

    @Test
    fun rentalMultipliersAreHalvedComparedToOwned() {
        val hyperSpec = GlobalCarCatalog.findById("bugatti_chiron_pur_sport")
        val ownedHyper = TunedCarSpec(
            base = hyperSpec,
            owned = OwnedCar(id = "o1", userId = "u1", carModelId = hyperSpec.id, rentalPass = false)
        )
        val rentedHyper = TunedCarSpec(
            base = hyperSpec,
            owned = OwnedCar(
                id = "r1",
                userId = "u1",
                carModelId = hyperSpec.id,
                rentalPass = true,
                rentalExpiresAtMs = System.currentTimeMillis() + 3_600_000L
            )
        )

        assertEquals(5.5, ownedHyper.effectiveEarningMultiplier, 0.001)
        assertEquals(2.75, rentedHyper.effectiveEarningMultiplier, 0.001)
        assertEquals(0.25, ownedHyper.streakStepBonus, 0.001)
        assertEquals(3.0, ownedHyper.maxStreakMultiplier, 0.001)
        assertEquals(0.125, rentedHyper.streakStepBonus, 0.001)
        assertEquals(2.0, rentedHyper.maxStreakMultiplier, 0.001)
    }

    @Test
    fun rentalHalfMultiplierFloorsAtOneForEntryCars() {
        val keiSpec = GlobalCarCatalog.findById("suzuki_alto_works")
        val rentedKei = TunedCarSpec(
            base = keiSpec,
            owned = OwnedCar(id = "r2", userId = "u1", carModelId = keiSpec.id, rentalPass = true)
        )
        assertEquals(1.0, rentedKei.effectiveEarningMultiplier, 0.001)
    }

    @Test
    fun rentalPricingScalesByCarValueAndPassDuration() {
        val kei = GlobalCarCatalog.findById("suzuki_alto_works")
        val supercar = GlobalCarCatalog.findById("lamborghini_huracan_sto")

        val kei1h = kei.rentalPriceCore(RentalPassOption.ONE_HOUR)
        val super1h = supercar.rentalPriceCore(RentalPassOption.ONE_HOUR)
        val super3h = supercar.rentalPriceCore(RentalPassOption.THREE_HOURS)
        val super24h = supercar.rentalPriceCore(RentalPassOption.TWENTY_FOUR_HOURS)

        assertTrue(super1h > kei1h * 5.0)
        assertEquals(super1h * 2.5, super3h, 50.0)
        assertEquals(super1h * 8.0, super24h, 50.0)
    }

    @Test
    fun rentalDamageSettlementScalesWithCarValueAndDamage() {
        val superSpec = GlobalCarCatalog.findById("lamborghini_huracan_sto")
        val healthyRental = TunedCarSpec(
            base = superSpec,
            owned = OwnedCar(id = "r3", userId = "u1", carModelId = superSpec.id, rentalPass = true)
        )
        val damagedRental = TunedCarSpec(
            base = superSpec,
            owned = OwnedCar(
                id = "r4",
                userId = "u1",
                carModelId = superSpec.id,
                rentalPass = true,
                engineHealthPct = 40.0,
                gearboxHealthPct = 50.0
            )
        )

        assertEquals(0.0, healthyRental.rentalDamageSettlementCore(), 0.001)
        assertTrue(damagedRental.rentalDamageSettlementCore() > 10_000.0)
    }

    @Test
    fun contractsExcludeCleanShiftOnAutomaticAndScaleRewardsByEffectiveMultiplier() {
        val superSpec = GlobalCarCatalog.findById("lamborghini_huracan_sto")
        val autoOwned = TunedCarSpec(
            base = superSpec,
            owned = OwnedCar(
                id = "o2",
                userId = "u1",
                carModelId = superSpec.id,
                transmissionMode = TransmissionMode.AUTOMATIC.name,
                rentalPass = false
            )
        )
        val autoRented = TunedCarSpec(
            base = superSpec,
            owned = OwnedCar(
                id = "r5",
                userId = "u1",
                carModelId = superSpec.id,
                transmissionMode = TransmissionMode.AUTOMATIC.name,
                rentalPass = true
            )
        )

        val types = (0..10).map { DrivingContractGenerator.nextContract(autoOwned, it).type }
        assertFalse(types.contains(ContractType.CLEAN_SHIFT_CHAIN))

        val ownedReward = DrivingContractGenerator.nextContract(autoOwned, 0).rewardCore
        val rentedReward = DrivingContractGenerator.nextContract(autoRented, 0).rewardCore
        assertTrue(ownedReward > rentedReward * 1.5)
    }

    @Test
    fun wreckedRentalNeverReceivesFreeLimpPatch() {
        val superSpec = GlobalCarCatalog.findById("lamborghini_huracan_sto")
        val wreckedRental = OwnedCar(
            id = "r6",
            userId = "u1",
            carModelId = superSpec.id,
            rentalPass = true,
            rentalExpiresAtMs = System.currentTimeMillis() + 60_000L,
            engineHealthPct = 0.0,
            gearboxHealthPct = 100.0
        )
        val status = evaluateSoftlockStatus(
            targetCar = TunedCarSpec(superSpec, wreckedRental),
            ownedCars = listOf(wreckedRental),
            coreBalance = 0.0
        )
        assertFalse(status.isSoftlocked)
    }
}
