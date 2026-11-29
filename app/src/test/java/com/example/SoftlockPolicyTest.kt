package com.example

import com.example.data.GlobalCarCatalog
import com.example.model.OwnedCar
import com.example.model.TunedCarSpec
import com.example.model.evaluateSoftlockStatus
import com.example.model.isEmptyGarageSoftlocked
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftlockPolicyTest {

    private fun owned(
        id: String,
        modelId: String = "suzuki_alto_works",
        eng: Double = 100.0,
        gbx: Double = 100.0
    ) = OwnedCar(
        id = id,
        userId = "u1",
        carModelId = modelId,
        engineHealthPct = eng,
        gearboxHealthPct = gbx
    )

    private fun tuned(car: OwnedCar) =
        TunedCarSpec(GlobalCarCatalog.findById(car.carModelId), car)

    @Test
    fun singleCarWreckedInsufficientMoney_isSoftlocked() {
        val car = owned("c1", eng = 0.0, gbx = 100.0)
        val status = evaluateSoftlockStatus(tuned(car), listOf(car), coreBalance = 100.0)
        assertTrue(status.isSoftlocked)
    }

    @Test
    fun singleCarWreckedWithEnoughMoney_isNotSoftlocked() {
        val car = owned("c1", eng = 0.0, gbx = 100.0)
        val status = evaluateSoftlockStatus(tuned(car), listOf(car), coreBalance = 5000.0)
        assertFalse(status.isSoftlocked)
        assertTrue(status.canAffordMinDrivableRepair)
    }

    @Test
    fun singleCarBlownEngineAndWornGearbox_affordEngineOnly_isNotSoftlocked() {
        val car = owned("c1", eng = 0.0, gbx = 50.0)
        val t = tuned(car)
        val engCost = t.engineRebuildCostCore(0f)
        val status = evaluateSoftlockStatus(t, listOf(car), coreBalance = engCost)
        assertFalse(status.isSoftlocked)
        assertTrue(status.canAffordMinDrivableRepair)
    }

    @Test
    fun singleCarBothBlown_canOnlyAffordOnePart_isSoftlocked() {
        val car = owned("c1", eng = 0.0, gbx = 0.0)
        val t = tuned(car)
        val engCost = t.engineRebuildCostCore(0f)
        val status = evaluateSoftlockStatus(t, listOf(car), coreBalance = engCost)
        assertTrue(status.isSoftlocked)
        assertFalse(status.canAffordMinDrivableRepair)
    }

    @Test
    fun twoCars_oneWorking_zeroBalance_isNotSoftlocked() {
        val wrecked = owned("c1", eng = 0.0, gbx = 100.0)
        val working = owned("c2", eng = 85.0, gbx = 90.0)
        val status = evaluateSoftlockStatus(tuned(wrecked), listOf(wrecked, working), coreBalance = 0.0)
        assertFalse(status.isSoftlocked)
        assertTrue(status.hasOtherWorkingCar)
    }

    @Test
    fun twoCars_bothWrecked_canAffordCheaperCar_isNotSoftlocked() {
        val hyper = owned("c1", modelId = "bugatti_chiron_pur_sport", eng = 0.0, gbx = 100.0)
        val kei = owned("c2", modelId = "suzuki_alto_works", eng = 0.0, gbx = 100.0)
        val status = evaluateSoftlockStatus(tuned(hyper), listOf(hyper, kei), coreBalance = 1200.0)
        assertFalse(status.isSoftlocked)
        assertTrue(status.hasOtherAffordableCar)
    }

    @Test
    fun twoCars_bothWrecked_cannotAffordEither_isSoftlocked() {
        val c1 = owned("c1", eng = 0.0, gbx = 100.0)
        val c2 = owned("c2", eng = 100.0, gbx = 0.0)
        val status = evaluateSoftlockStatus(tuned(c1), listOf(c1, c2), coreBalance = 50.0)
        assertTrue(status.isSoftlocked)
    }

    @Test
    fun singleCarWornNotWrecked_zeroBalance_isNotSoftlocked() {
        val car = owned("c1", eng = 40.0, gbx = 35.0)
        val status = evaluateSoftlockStatus(tuned(car), listOf(car), coreBalance = 0.0)
        assertFalse(status.isSoftlocked)
    }

    @Test
    fun emptyGarage_checksStarterPrice() {
        assertTrue(isEmptyGarageSoftlocked(emptyList(), coreBalance = 1000.0))
        assertFalse(isEmptyGarageSoftlocked(emptyList(), coreBalance = 25000.0))
        assertFalse(isEmptyGarageSoftlocked(listOf(owned("c1")), coreBalance = 0.0))
    }
}
