package com.example.physics

import com.example.model.ContractType
import com.example.model.DrivingContract
import com.example.model.DrivingContractGenerator
import com.example.model.OwnedCar
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sign

enum class AutoGate(val label: String) {
    PARK("P"),
    REVERSE("R"),
    NEUTRAL("N"),
    DRIVE("D"),
    SPORT("S")
}

enum class DragTimerPhase {
    IDLE,
    ARMED,
    RUNNING,
    FINISHED
}

data class PedalInput(
    val clutch: Float = 0f,
    val brake: Float = 0f,
    val throttle: Float = 0f
)

data class TelemetrySyncBatch(
    val earnedCore: Double,
    val distanceKmDelta: Double,
    val engineHealthPct: Double,
    val gearboxHealthPct: Double,
    val bestZeroToHundredSec: Double,
    val bestQuarterMileSec: Double,
    val shouldUpdateCarState: Boolean
)

data class CockpitTelemetry(
    val speedKmh: Float = 0f,
    val rpm: Float = 0f,
    val gearLabel: String = "N",
    val numericGear: Int = 0, // -1 = R, 0 = N/P, 1..N = forward gears
    val autoGate: AutoGate = AutoGate.PARK,
    val engineRunning: Boolean = false,
    val isCranking: Boolean = false,
    val isStalled: Boolean = false,
    val boostPsi: Float = 0f,
    val fuelPercent: Float = 1.0f,
    val sessionDistanceKm: Double = 0.0,
    val sessionEarnedCore: Double = 0.0,
    val wheelSpinIntensity: Float = 0f,
    val absActive: Boolean = false,
    val handbrakeEngaged: Boolean = false,
    val headlightsOn: Boolean = true,
    val leftIndicatorOn: Boolean = false,
    val rightIndicatorOn: Boolean = false,
    val hazardsOn: Boolean = false,
    val sportModeOn: Boolean = false,
    val shiftBonusPopup: String? = null,
    val bovTriggeredAtMs: Long = 0L,
    val lastShiftAtMs: Long = 0L,
    val exhaustPopIntensity: Float = 0f,
    // Mechanical durability & thermal telemetry
    val engineHealthPct: Float = 100f,
    val gearboxHealthPct: Float = 100f,
    val engineTempC: Float = 40f,
    val isOverheating: Boolean = false,
    val isOverRevving: Boolean = false,
    val isEngineBlown: Boolean = false,
    val isGearboxBlown: Boolean = false,
    val gearGrindAtMs: Long = 0L,
    val overRevAtMs: Long = 0L,
    val shiftWarning: String? = null,
    // 0-100 km/h & 1/4-mile drag timer
    val dragPhase: DragTimerPhase = DragTimerPhase.IDLE,
    val dragElapsedSec: Double = 0.0,
    val dragZeroToHundredSec: Double = 0.0,
    val dragQuarterMileSec: Double = 0.0,
    val dragTrapSpeedKmh: Float = 0f,
    // Clean driving streak & repeatable contracts
    val cleanStreakCount: Int = 0,
    val streakMultiplier: Float = 1.0f,
    val activeContract: DrivingContract? = null
)

class DrivingPhysicsEngine {
    private var velocityMs: Double = 0.0 // m/s signed (+ forward, - reverse)
    private var rpm: Double = 0.0
    private var manualGear: Int = 0 // -1 = R, 0 = N, 1..N
    private var autoGate: AutoGate = AutoGate.PARK
    private var autoForwardGear: Int = 1

    private var engineRunning: Boolean = false
    private var crankTimerSec: Double = 0.0
    private var shiftCooldownSec: Double = 0.0
    private var isStalled: Boolean = false
    private var lastEngagedForwardGear: Int = 0
    private var lastEngagedGearAtMs: Long = 0L

    private var boostPsi: Double = 0.0
    private var prevThrottle: Float = 0f
    private var fuelPercent: Double = 1.0

    private var sessionDistanceKm: Double = 0.0
    private var sessionEarnedCore: Double = 0.0
    private var shiftBonusPopup: String? = null
    private var shiftPopupTimerSec: Double = 0.0

    private var handbrakeEngaged: Boolean = false
    private var headlightsOn: Boolean = true
    private var leftIndicatorOn: Boolean = false
    private var rightIndicatorOn: Boolean = false
    private var hazardsOn: Boolean = false
    private var sportModeOn: Boolean = false

    private var bovTriggeredAtMs: Long = 0L
    private var lastShiftAtMs: Long = 0L
    private var exhaustPopIntensity: Float = 0f

    // Mechanical wear & thermal state
    private var engineHealthPct: Double = 100.0
    private var gearboxHealthPct: Double = 100.0
    private var lastSyncedEngineHealth: Double = 100.0
    private var lastSyncedGearboxHealth: Double = 100.0
    private var engineTempC: Double = 38.0
    private var gearGrindAtMs: Long = 0L
    private var overRevAtMs: Long = 0L
    private var shiftWarning: String? = null
    private var shiftWarningTimerSec: Double = 0.0
    private var isOverRevving: Boolean = false

    // Drag timing state (0-100 km/h and 402.336m quarter-mile)
    private var dragPhase: DragTimerPhase = DragTimerPhase.IDLE
    private var dragElapsedSec: Double = 0.0
    private var dragDistanceM: Double = 0.0
    private var dragZeroToHundredSec: Double = 0.0
    private var dragQuarterMileSec: Double = 0.0
    private var dragTrapSpeedKmh: Float = 0f
    private var bestZeroToHundredSec: Double = 0.0
    private var bestQuarterMileSec: Double = 0.0
    private var dragPbDirty: Boolean = false

    private var milestone100Awarded: Boolean = false
    private var milestone200Awarded: Boolean = false

    // Clean driving streak & repeatable contract loop
    private var cleanStreakCount: Int = 0
    private var cleanDistanceBucketKm: Double = 0.0
    private var contractSequence: Int = 0
    private var activeContract: DrivingContract? = null
    private var contractDistanceKm: Double = 0.0

    private fun currentStreakMultiplier(car: TunedCarSpec): Double =
        (1.0 + cleanStreakCount * car.streakStepBonus).coerceIn(1.0, car.maxStreakMultiplier)

    private fun breakStreak() {
        cleanStreakCount = 0
        cleanDistanceBucketKm = 0.0
        val current = activeContract
        if (current != null && current.type == ContractType.CLEAN_SHIFT_CHAIN && current.progressValue > 0.0) {
            activeContract = current.copy(progressValue = 0.0)
        }
    }

    private fun ensureActiveContract(car: TunedCarSpec): DrivingContract {
        val existing = activeContract
        val invalidManualContract = existing?.type == ContractType.CLEAN_SHIFT_CHAIN &&
            (car.transmissionMode != TransmissionMode.MANUAL || car.isElectric)
        if (existing != null && !invalidManualContract) {
            return existing
        }
        val generated = DrivingContractGenerator.nextContract(car, contractSequence)
        activeContract = generated
        contractDistanceKm = 0.0
        return generated
    }

    private fun completeActiveContract(car: TunedCarSpec, completed: DrivingContract) {
        val streakMult = currentStreakMultiplier(car)
        val reward = round((completed.rewardCore * streakMult) / 25.0) * 25.0
        sessionEarnedCore += reward
        shiftBonusPopup = "Contract: ${completed.title} +§${reward.toInt()}"
        shiftPopupTimerSec = 2.8
        contractSequence += 1
        contractDistanceKm = 0.0
        activeContract = DrivingContractGenerator.nextContract(car, contractSequence)
    }

    private fun recordCleanAction(car: TunedCarSpec, isShift: Boolean) {
        cleanStreakCount = (cleanStreakCount + 1).coerceAtMost(8)
        if (isShift) {
            val current = ensureActiveContract(car)
            if (current.type == ContractType.CLEAN_SHIFT_CHAIN) {
                val nextProgress = current.progressValue + 1.0
                if (nextProgress >= current.targetValue) {
                    completeActiveContract(car, current)
                } else {
                    activeContract = current.copy(progressValue = nextProgress)
                }
            }
        }
    }

    fun toggleIgnition(car: TunedCarSpec) {
        if (engineHealthPct <= 0.5) {
            engineRunning = false
            crankTimerSec = 0.0
            shiftWarning = "ENGINE BLOWN — REPAIR OR PATCH"
            shiftWarningTimerSec = 2.4
            return
        }
        if (fuelPercent <= 0.0) {
            engineRunning = false
            crankTimerSec = 0.0
            shiftWarning = if (car.isElectric) "BATTERY EMPTY — TAP REFUEL" else "OUT OF FUEL — TAP REFUEL"
            shiftWarningTimerSec = 2.6
            return
        }
        if (engineRunning) {
            engineRunning = false
            isStalled = false
            crankTimerSec = 0.0
        } else if (crankTimerSec <= 0.0) {
            isStalled = false
            crankTimerSec = if (car.isElectric) 0.15 else 0.55
        }
    }

    fun toggleHandbrake() {
        handbrakeEngaged = !handbrakeEngaged
    }

    fun toggleHeadlights() {
        headlightsOn = !headlightsOn
    }

    fun toggleLeftIndicator() {
        leftIndicatorOn = !leftIndicatorOn
        if (leftIndicatorOn) rightIndicatorOn = false
    }

    fun toggleRightIndicator() {
        rightIndicatorOn = !rightIndicatorOn
        if (rightIndicatorOn) leftIndicatorOn = false
    }

    fun toggleHazards() {
        hazardsOn = !hazardsOn
    }

    fun toggleSportMode() {
        sportModeOn = !sportModeOn
    }

    fun refuel() {
        fuelPercent = 1.0
        if (shiftWarning?.contains("FUEL") == true || shiftWarning?.contains("BATTERY") == true) {
            shiftWarning = null
            shiftWarningTimerSec = 0.0
        }
    }

    fun armOrResetDragTimer() {
        if (dragPhase == DragTimerPhase.RUNNING || dragPhase == DragTimerPhase.FINISHED) {
            dragElapsedSec = 0.0
            dragDistanceM = 0.0
            dragZeroToHundredSec = 0.0
            dragQuarterMileSec = 0.0
            dragTrapSpeedKmh = 0f
            dragPhase = if (abs(velocityMs) < 0.45) DragTimerPhase.ARMED else DragTimerPhase.IDLE
        } else if (abs(velocityMs) < 0.45) {
            dragElapsedSec = 0.0
            dragDistanceM = 0.0
            dragZeroToHundredSec = 0.0
            dragQuarterMileSec = 0.0
            dragTrapSpeedKmh = 0f
            dragPhase = DragTimerPhase.ARMED
        } else {
            shiftWarning = "STOP CAR TO ARM DRAG"
            shiftWarningTimerSec = 1.5
        }
    }

    fun syncFromOwnedCar(owned: OwnedCar) {
        // Apply cloud-repaired health if Firestore restored health upward
        if (owned.engineHealthPct > engineHealthPct + 5.0) {
            engineHealthPct = owned.engineHealthPct.coerceIn(0.0, 100.0)
            lastSyncedEngineHealth = engineHealthPct
            engineTempC = minOf(engineTempC, 78.0)
            shiftWarning = null
            shiftWarningTimerSec = 0.0
            isStalled = false
        }
        if (owned.gearboxHealthPct > gearboxHealthPct + 5.0) {
            gearboxHealthPct = owned.gearboxHealthPct.coerceIn(0.0, 100.0)
            lastSyncedGearboxHealth = gearboxHealthPct
            shiftWarning = null
            shiftWarningTimerSec = 0.0
        }
        if (owned.bestZeroToHundredSec > 0.0 && (bestZeroToHundredSec <= 0.0 || owned.bestZeroToHundredSec < bestZeroToHundredSec)) {
            bestZeroToHundredSec = owned.bestZeroToHundredSec
        }
        if (owned.bestQuarterMileSec > 0.0 && (bestQuarterMileSec <= 0.0 || owned.bestQuarterMileSec < bestQuarterMileSec)) {
            bestQuarterMileSec = owned.bestQuarterMileSec
        }
    }

    fun applyRepair(repairEngine: Boolean, repairGearbox: Boolean, targetHealthPct: Double) {
        val safeTarget = targetHealthPct.coerceIn(35.0, 100.0)
        if (repairEngine) {
            engineHealthPct = maxOf(engineHealthPct, safeTarget)
            lastSyncedEngineHealth = engineHealthPct
            engineTempC = minOf(engineTempC, 78.0)
            isStalled = false
        }
        if (repairGearbox) {
            gearboxHealthPct = maxOf(gearboxHealthPct, safeTarget)
            lastSyncedGearboxHealth = gearboxHealthPct
        }
        shiftWarning = null
        shiftWarningTimerSec = 0.0
    }

    fun resetForCar(car: TunedCarSpec) {
        velocityMs = 0.0
        rpm = 0.0
        manualGear = 0
        autoGate = AutoGate.PARK
        autoForwardGear = 1
        engineRunning = false
        crankTimerSec = 0.0
        isStalled = false
        boostPsi = 0.0
        fuelPercent = 1.0
        sessionDistanceKm = 0.0
        sessionEarnedCore = 0.0
        milestone100Awarded = false
        milestone200Awarded = false
        handbrakeEngaged = false

        engineHealthPct = car.owned.engineHealthPct.coerceIn(0.0, 100.0)
        gearboxHealthPct = car.owned.gearboxHealthPct.coerceIn(0.0, 100.0)
        lastSyncedEngineHealth = engineHealthPct
        lastSyncedGearboxHealth = gearboxHealthPct
        engineTempC = 38.0
        gearGrindAtMs = 0L
        overRevAtMs = 0L
        shiftWarning = null
        shiftWarningTimerSec = 0.0
        isOverRevving = false

        bestZeroToHundredSec = car.owned.bestZeroToHundredSec.coerceAtLeast(0.0)
        bestQuarterMileSec = car.owned.bestQuarterMileSec.coerceAtLeast(0.0)
        dragPbDirty = false
        dragPhase = DragTimerPhase.ARMED
        dragElapsedSec = 0.0
        dragDistanceM = 0.0
        dragZeroToHundredSec = 0.0
        dragQuarterMileSec = 0.0
        dragTrapSpeedKmh = 0f

        cleanStreakCount = 0
        cleanDistanceBucketKm = 0.0
        contractDistanceKm = 0.0
        activeContract = DrivingContractGenerator.nextContract(car, contractSequence)
    }

    private fun triggerGearGrind(car: TunedCarSpec, targetGear: Int, currentGear: Int) {
        val now = System.currentTimeMillis()
        gearGrindAtMs = now
        breakStreak()
        val gearDelta = abs(targetGear - currentGear).coerceAtLeast(1)
        val speedKmh = abs(velocityMs) * 3.6
        val speedFactor = (speedKmh / 42.0).coerceIn(0.45, 2.8)
        val damage = (3.6 * speedFactor * (0.75 + gearDelta * 0.25) / car.synchroDurability).coerceIn(1.2, 18.0)
        gearboxHealthPct = (gearboxHealthPct - damage).coerceAtLeast(0.0)
        if (gearboxHealthPct <= 0.5) {
            manualGear = 0
            shiftWarning = "GEARBOX BLOWN!"
        } else {
            shiftWarning = "GRIND! -${"%.1f".format(damage)}% GBX"
        }
        shiftWarningTimerSec = 1.8
    }

    fun shiftManualUp(car: TunedCarSpec, clutchPedal: Float): Boolean {
        if (car.transmissionMode != TransmissionMode.MANUAL) return false
        if (gearboxHealthPct <= 0.5 && !car.isElectric) {
            shiftWarning = "GEARBOX BLOWN — REBUILD"
            shiftWarningTimerSec = 1.8
            return false
        }
        val maxGear = car.base.gearRatios.size
        if (manualGear >= maxGear) return false
        val target = manualGear + 1
        if (!car.isElectric && engineRunning && clutchPedal < 0.55f && abs(velocityMs) > 0.5) {
            triggerGearGrind(car, target, manualGear)
            return false
        }
        val oldGear = manualGear
        manualGear = target
        lastShiftAtMs = System.currentTimeMillis()
        shiftCooldownSec = car.shiftDurationSec
        evaluateShiftQuality(car, oldGear, manualGear)
        return true
    }

    fun shiftManualDown(car: TunedCarSpec, clutchPedal: Float): Boolean {
        if (car.transmissionMode != TransmissionMode.MANUAL) return false
        if (gearboxHealthPct <= 0.5 && !car.isElectric) {
            shiftWarning = "GEARBOX BLOWN — REBUILD"
            shiftWarningTimerSec = 1.8
            return false
        }
        if (manualGear <= -1) return false
        val target = manualGear - 1
        if (target == -1 && abs(velocityMs) > 2.5) {
            triggerGearGrind(car, target, manualGear)
            return false
        }
        if (!car.isElectric && engineRunning && target != 0 && clutchPedal < 0.55f && abs(velocityMs) > 0.5) {
            triggerGearGrind(car, target, manualGear)
            return false
        }
        val oldGear = manualGear
        manualGear = target
        lastShiftAtMs = System.currentTimeMillis()
        shiftCooldownSec = car.shiftDurationSec
        evaluateShiftQuality(car, oldGear, manualGear)
        return true
    }

    fun setManualGearDirect(car: TunedCarSpec, targetGear: Int, clutchPedal: Float): Boolean {
        if (car.transmissionMode != TransmissionMode.MANUAL) return false
        val maxGear = car.base.gearRatios.size
        val clamped = targetGear.coerceIn(-1, maxGear)
        if (clamped == manualGear) return false

        if (gearboxHealthPct <= 0.5 && !car.isElectric && clamped != 0) {
            shiftWarning = "GEARBOX BLOWN — REBUILD"
            shiftWarningTimerSec = 1.8
            return false
        }

        val now = System.currentTimeMillis()
        val refOldGear = if (manualGear == 0 && now - lastEngagedGearAtMs <= 1600L) lastEngagedForwardGear else manualGear

        // Shifting into Reverse at forward speed grinds harshly
        if (clamped == -1 && velocityMs > 2.5) {
            triggerGearGrind(car, clamped, refOldGear)
            return false
        }
        // Clutchless engagement while moving grinds synchros & damages gearbox
        if (!car.isElectric && engineRunning && clamped != 0 && clutchPedal < 0.50f && abs(velocityMs) > 0.5) {
            triggerGearGrind(car, clamped, refOldGear)
            return false
        }

        val oldGear = manualGear
        if (oldGear > 0) {
            lastEngagedForwardGear = oldGear
            lastEngagedGearAtMs = now
        }
        manualGear = clamped
        lastShiftAtMs = now
        shiftCooldownSec = car.shiftDurationSec
        val evalOld = if (oldGear == 0 && now - lastEngagedGearAtMs <= 1600L) lastEngagedForwardGear else oldGear
        evaluateShiftQuality(car, evalOld, manualGear)
        return true
    }

    fun selectAutoGate(car: TunedCarSpec, gate: AutoGate, brakePedal: Float) {
        if (car.transmissionMode != TransmissionMode.AUTOMATIC) return
        if (gearboxHealthPct <= 0.5 && !car.isElectric && gate != AutoGate.PARK && gate != AutoGate.NEUTRAL) {
            shiftWarning = "GEARBOX BLOWN — REBUILD"
            shiftWarningTimerSec = 1.8
            return
        }
        if ((gate == AutoGate.PARK || gate == AutoGate.REVERSE) && velocityMs > 2.5) return
        if (gate == AutoGate.DRIVE && velocityMs < -2.5) return
        if (autoGate == AutoGate.PARK && gate != AutoGate.PARK && brakePedal < 0.0f) return
        autoGate = gate
        if (gate == AutoGate.DRIVE || gate == AutoGate.SPORT) {
            autoForwardGear = autoForwardGear.coerceIn(1, car.base.gearRatios.size)
        }
        lastShiftAtMs = System.currentTimeMillis()
    }

    private fun evaluateShiftQuality(car: TunedCarSpec, oldGear: Int, newGear: Int) {
        if (!engineRunning || oldGear <= 0 || newGear <= 0) return
        val speedKmh = abs(velocityMs) * 3.6
        if (speedKmh < 15.0) return
        val redline = car.effectiveRedlineRpm.toDouble()
        val classMult = car.effectiveEarningMultiplier
        if (newGear > oldGear && rpm > redline * 0.68 && rpm < redline * 0.99) {
            recordCleanAction(car, isShift = true)
            val streakMult = currentStreakMultiplier(car)
            val bonus = round(45.0 * classMult * streakMult)
            sessionEarnedCore += bonus
            shiftBonusPopup = "Clean Shift (${"%.2fx".format(streakMult)}) +§${bonus.toInt()}"
            shiftPopupTimerSec = 1.9
        } else if (newGear < oldGear && rpm > car.base.idleRpm + 1200 && rpm < redline * 0.95) {
            recordCleanAction(car, isShift = true)
            val streakMult = currentStreakMultiplier(car)
            val bonus = round(65.0 * classMult * streakMult)
            sessionEarnedCore += bonus
            shiftBonusPopup = "Rev Match (${"%.2fx".format(streakMult)}) +§${bonus.toInt()}"
            shiftPopupTimerSec = 1.9
        }
    }

    fun drainSyncBatch(): TelemetrySyncBatch {
        val earned = sessionEarnedCore
        val dist = sessionDistanceKm
        sessionEarnedCore = 0.0
        sessionDistanceKm = 0.0

        val engDelta = abs(lastSyncedEngineHealth - engineHealthPct)
        val gbxDelta = abs(lastSyncedGearboxHealth - gearboxHealthPct)
        val healthDirty = engDelta >= 0.4 || gbxDelta >= 0.4 ||
            (engineHealthPct <= 0.5 && lastSyncedEngineHealth > 0.5) ||
            (gearboxHealthPct <= 0.5 && lastSyncedGearboxHealth > 0.5)

        val shouldUpdate = healthDirty || dragPbDirty
        if (healthDirty) {
            lastSyncedEngineHealth = engineHealthPct
            lastSyncedGearboxHealth = gearboxHealthPct
        }
        dragPbDirty = false

        return TelemetrySyncBatch(
            earnedCore = earned,
            distanceKmDelta = dist,
            engineHealthPct = engineHealthPct,
            gearboxHealthPct = gearboxHealthPct,
            bestZeroToHundredSec = bestZeroToHundredSec,
            bestQuarterMileSec = bestQuarterMileSec,
            shouldUpdateCarState = shouldUpdate
        )
    }

    fun step(dtSec: Double, car: TunedCarSpec, pedals: PedalInput): CockpitTelemetry {
        val dt = dtSec.coerceIn(0.001, 0.05)
        val mode = car.transmissionMode
        val wheelRadiusM = 0.33

        if (shiftPopupTimerSec > 0.0) {
            shiftPopupTimerSec -= dt
            if (shiftPopupTimerSec <= 0.0) shiftBonusPopup = null
        }

        if (shiftWarningTimerSec > 0.0) {
            shiftWarningTimerSec -= dt
            if (shiftWarningTimerSec <= 0.0) shiftWarning = null
        }

        if (shiftCooldownSec > 0.0) {
            shiftCooldownSec = (shiftCooldownSec - dt).coerceAtLeast(0.0)
        }

        // Starter crank sequence (cannot start blown engine)
        if (engineHealthPct <= 0.5) {
            engineRunning = false
            crankTimerSec = 0.0
        } else if (crankTimerSec > 0.0) {
            crankTimerSec -= dt
            rpm = if (car.isElectric) 0.0 else 320.0
            if (crankTimerSec <= 0.0) {
                engineRunning = true
                rpm = car.base.idleRpm.toDouble().coerceAtLeast(if (car.isElectric) 0.0 else 750.0)
            }
        }

        if (fuelPercent <= 0.0 && engineRunning) {
            engineRunning = false
            shiftWarning = if (car.isElectric) "BATTERY EMPTY — TAP REFUEL" else "OUT OF FUEL — TAP REFUEL"
            shiftWarningTimerSec = 3.0
        }

        if (gearboxHealthPct <= 0.5 && !car.isElectric) {
            manualGear = 0
            if (autoGate == AutoGate.DRIVE || autoGate == AutoGate.SPORT || autoGate == AutoGate.REVERSE) {
                autoGate = AutoGate.NEUTRAL
            }
        }

        val idleRpm = if (car.isElectric) 0.0 else car.base.idleRpm.toDouble()
        val redline = car.effectiveRedlineRpm.toDouble()
        val throttle = if (engineRunning) pedals.throttle.coerceIn(0f, 1f) else 0f
        val brake = pedals.brake.coerceIn(0f, 1f)
        val clutch = if (mode == TransmissionMode.MANUAL) pedals.clutch.coerceIn(0f, 1f) else 0f

        // Determine active gear & ratio
        val currentGearNumber: Int
        val gearRatio: Double
        val isNeutralOrPark: Boolean

        if (mode == TransmissionMode.MANUAL) {
            currentGearNumber = manualGear
            isNeutralOrPark = manualGear == 0
            gearRatio = when {
                manualGear == -1 -> -car.base.reverseRatio
                manualGear in 1..car.base.gearRatios.size -> car.base.gearRatios[manualGear - 1]
                else -> 0.0
            }
        } else {
            when (autoGate) {
                AutoGate.PARK, AutoGate.NEUTRAL -> {
                    currentGearNumber = 0
                    isNeutralOrPark = true
                    gearRatio = 0.0
                }
                AutoGate.REVERSE -> {
                    currentGearNumber = -1
                    isNeutralOrPark = false
                    gearRatio = -car.base.reverseRatio
                }
                AutoGate.DRIVE, AutoGate.SPORT -> {
                    isNeutralOrPark = false
                    val isSport = autoGate == AutoGate.SPORT || sportModeOn
                    val upshiftFrac = if (isSport) 0.88 else (0.52 + throttle * 0.36)
                    val downshiftFrac = if (isSport) 0.42 else 0.28
                    if (shiftCooldownSec <= 0.0) {
                        if (rpm > redline * upshiftFrac && autoForwardGear < car.base.gearRatios.size && velocityMs > 3.0) {
                            autoForwardGear += 1
                            shiftCooldownSec = car.shiftDurationSec * 0.9
                            lastShiftAtMs = System.currentTimeMillis()
                        } else if ((rpm < redline * downshiftFrac || (throttle > 0.85f && rpm < redline * 0.65)) && autoForwardGear > 1) {
                            autoForwardGear -= 1
                            shiftCooldownSec = car.shiftDurationSec * 0.9
                            lastShiftAtMs = System.currentTimeMillis()
                        }
                    }
                    currentGearNumber = autoForwardGear
                    gearRatio = car.base.gearRatios[(autoForwardGear - 1).coerceIn(0, car.base.gearRatios.lastIndex)]
                }
            }
        }

        val totalRatio = gearRatio * car.effectiveFinalDrive
        val wheelRpm = (velocityMs / (2.0 * Math.PI * wheelRadiusM)) * 60.0
        val coupledEngineRpm = abs(wheelRpm * totalRatio)

        // Clutch engagement factor
        val clutchEngagement = when {
            !engineRunning || isNeutralOrPark || shiftCooldownSec > 0.0 -> 0.0
            mode == TransmissionMode.MANUAL -> (1.0 - clutch).coerceIn(0.0, 1.0).let { bite ->
                if (bite < 0.08) 0.0 else ((bite - 0.08) / 0.92)
            }
            else -> {
                if (autoGate == AutoGate.DRIVE || autoGate == AutoGate.SPORT || autoGate == AutoGate.REVERSE) {
                    (0.35 + throttle * 0.65 + (abs(velocityMs) / 8.0).coerceIn(0.0, 0.65)).coerceIn(0.0, 1.0)
                } else 0.0
            }
        }

        // Engine RPM dynamics (allows mechanical money-shift over-rev past redline!)
        if (!engineRunning && crankTimerSec <= 0.0) {
            rpm = max(0.0, rpm - 2500.0 * dt)
            isOverRevving = false
        } else if (engineRunning) {
            val freeRevTarget = if (car.isElectric) {
                throttle * redline
            } else {
                idleRpm + throttle * (redline - idleRpm)
            }

            if (clutchEngagement < 0.15) {
                val revRate = if (throttle > 0.05f) (5200.0 + car.exhaustStage * 900.0) else (3200.0 + car.weightStage * 400.0)
                val diff = freeRevTarget - rpm
                rpm += diff.coerceIn(-revRate * dt, revRate * dt)
                if (rpm >= redline) rpm = redline - 140.0
            } else {
                val slipBlend = if (mode == TransmissionMode.AUTOMATIC && abs(velocityMs) < 7.0) {
                    max(coupledEngineRpm, idleRpm + throttle * 1800.0)
                } else {
                    coupledEngineRpm * clutchEngagement + freeRevTarget * (1.0 - clutchEngagement)
                }
                val diff = slipBlend - rpm
                rpm += diff.coerceIn(-12000.0 * dt, 12000.0 * dt)

                // Manual stall check
                if (mode == TransmissionMode.MANUAL && !car.isElectric && clutchEngagement > 0.72 && rpm < idleRpm * 0.62 && throttle < 0.10f) {
                    engineRunning = false
                    isStalled = true
                    rpm = 0.0
                }

                // Soft fuel-cut rev limiter only when wheels aren't mechanically forcing an over-rev
                if (rpm >= redline && coupledEngineRpm < redline * 1.02) {
                    rpm = redline - 140.0
                }
            }

            // Cap extreme mechanical over-rev display at 1.48x redline
            rpm = rpm.coerceAtMost(redline * 1.48)
            if (!car.isElectric && engineRunning) {
                rpm = rpm.coerceAtLeast(idleRpm * 0.92)
            }

            // Evaluate money-shift over-rev engine damage
            if (rpm > redline * 1.015) {
                isOverRevving = true
                overRevAtMs = System.currentTimeMillis()
                breakStreak()
                val overFrac = ((rpm - redline) / redline.coerceAtLeast(1000.0)).coerceIn(0.01, 0.55)
                val dmgPerSec = (14.0 + overFrac * 145.0) / car.overRevTolerance
                engineHealthPct = (engineHealthPct - dmgPerSec * dt).coerceAtLeast(0.0)
                shiftWarning = if (engineHealthPct <= 0.5) "ENGINE BLOWN!" else "OVER-REV! MONEY SHIFT!"
                shiftWarningTimerSec = 1.4
                if (engineHealthPct <= 0.5) {
                    engineRunning = false
                }
            } else {
                isOverRevving = false
            }
        }

        // Thermal & Overheating simulation (°C)
        val speedKmhDouble = abs(velocityMs) * 3.6
        val airflowCool = (1.0 + speedKmhDouble / 90.0) * car.coolingCapacity
        if (engineRunning) {
            val rpmLoad = (rpm / redline.coerceAtLeast(1000.0)).coerceIn(0.0, 1.5).pow(1.45)
            val boostHeat = if (boostPsi > 0.0 && car.maxBoostPsi > 0.1) (boostPsi / car.maxBoostPsi) * 14.0 else 0.0
            val overRevHeat = if (isOverRevving) 26.0 else 0.0
            val heatInput = 4.2 + rpmLoad * (8.5 + throttle * 16.5) + boostHeat + overRevHeat
            val heatRejection = ((engineTempC - 34.0) / 52.0) * 10.5 * airflowCool
            engineTempC = (engineTempC + (heatInput - heatRejection) * dt).coerceIn(32.0, 134.0)

            if (engineTempC >= 118.0) {
                breakStreak()
                val thermalWearPerSec = 1.35 / car.coolingCapacity
                engineHealthPct = (engineHealthPct - thermalWearPerSec * dt).coerceAtLeast(0.0)
                if (shiftWarning == null) {
                    shiftWarning = "OVERHEAT! COOL DOWN!"
                    shiftWarningTimerSec = 1.2
                }
                if (engineHealthPct <= 0.5) {
                    engineRunning = false
                    shiftWarning = "ENGINE SEIZED (OVERHEAT)!"
                    shiftWarningTimerSec = 2.4
                }
            }
        } else {
            isOverRevving = false
            val coolRate = (1.8 + speedKmhDouble / 35.0) * car.coolingCapacity
            engineTempC = (engineTempC - ((engineTempC - 32.0) / 30.0) * coolRate * dt).coerceIn(32.0, 134.0)
        }
        val isOverheating = engineTempC >= 112.0

        // Boost & Blow-Off Valve dynamics
        val maxBoost = car.maxBoostPsi
        if (engineRunning && maxBoost > 0.1) {
            val rpmFrac = ((rpm - idleRpm) / (redline - idleRpm).coerceAtLeast(1000.0)).coerceIn(0.0, 1.0)
            val targetBoost = if (throttle > 0.25f) {
                maxBoost * (throttle - 0.15) * (0.35 + 0.65 * rpmFrac)
            } else {
                -4.5
            }
            val spoolRate = if (targetBoost > boostPsi) 24.0 else 38.0
            boostPsi += (targetBoost - boostPsi).coerceIn(-spoolRate * dt, spoolRate * dt)

            if (prevThrottle > 0.5f && throttle < 0.15f && boostPsi > 4.0) {
                bovTriggeredAtMs = System.currentTimeMillis()
            }
        } else {
            boostPsi = 0.0
        }

        // Exhaust pop on overrun
        exhaustPopIntensity = if (!car.isElectric && engineRunning && prevThrottle > 0.35f && throttle < 0.08f && rpm > redline * 0.45) {
            (0.35f + car.exhaustStage * 0.22f).coerceAtMost(1f)
        } else {
            (exhaustPopIntensity - (dt * 3.0).toFloat()).coerceAtLeast(0f)
        }
        prevThrottle = throttle

        // Power & drivetrain degradation from mechanical damage & heat soak
        val healthPowerMult = if (engineHealthPct < 60.0) {
            (0.42 + 0.58 * (engineHealthPct / 60.0)).coerceIn(0.35, 1.0)
        } else 1.0
        val heatSoakMult = if (engineTempC > 114.0) {
            (1.0 - ((engineTempC - 114.0) / 28.0).coerceIn(0.0, 0.24))
        } else 1.0
        val gearboxEff = if (gearboxHealthPct < 45.0) {
            (0.64 + 0.24 * (gearboxHealthPct / 45.0)).coerceIn(0.60, 0.88)
        } else 0.88

        // Longitudinal force balance
        val massKg = car.effectiveWeightKg.toDouble()
        val sportBoostMult = if (sportModeOn) 1.06 else 1.0
        val engineTorque = if (engineRunning) {
            val baseT = car.torqueAtRpm(rpm.toFloat())
            val boostBonus = if (maxBoost > 0.1 && boostPsi > 0.0) 1.0 + (boostPsi / maxBoost) * 0.12 else 1.0
            val throttleCurve = if (throttle > 0.02f) throttle.toDouble() else 0.0
            val creepTorque = if (mode == TransmissionMode.AUTOMATIC && (autoGate == AutoGate.DRIVE || autoGate == AutoGate.SPORT || autoGate == AutoGate.REVERSE) && throttle < 0.05f && brake < 0.1f) {
                baseT * 0.14
            } else 0.0
            val engineBraking = if ((throttle < 0.03f || isOverRevving) && !isNeutralOrPark && clutchEngagement > 0.4 && abs(velocityMs) > 1.0) {
                val overRevDragBoost = if (isOverRevving) 2.4 else 1.0
                -car.effectivePeakTorqueNm * 0.18 * overRevDragBoost * (rpm / redline).coerceIn(0.2, 1.5)
            } else 0.0
            (baseT * throttleCurve * boostBonus * sportBoostMult * healthPowerMult * heatSoakMult + creepTorque + engineBraking)
        } else 0.0

        val rawWheelForce = if (!isNeutralOrPark && clutchEngagement > 0.02) {
            (engineTorque * totalRatio * gearboxEff * clutchEngagement) / wheelRadiusM
        } else 0.0

        // Traction limit (tire grip mu)
        val g = 9.81
        val drivenWeightFactor = when (car.base.drivetrain) {
            com.example.model.Drivetrain.AWD -> 0.96
            com.example.model.Drivetrain.RWD -> (100 - car.base.weightDistFrontPct) / 100.0 + 0.10
            com.example.model.Drivetrain.FWD -> car.base.weightDistFrontPct / 100.0
        }.coerceIn(0.42, 0.98)
        val maxTractionForce = massKg * g * car.effectiveTireGripMu * drivenWeightFactor

        val tractionForce = rawWheelForce.coerceIn(-maxTractionForce, maxTractionForce)
        val wheelSpinIntensity = if (abs(rawWheelForce) > maxTractionForce && abs(rawWheelForce) > 100.0) {
            ((abs(rawWheelForce) - maxTractionForce) / maxTractionForce).toFloat().coerceIn(0f, 1f)
        } else 0f

        // Aerodynamic drag & rolling resistance
        val rho = 1.225
        val aeroDrag = 0.5 * rho * car.base.dragCoefficient * car.base.frontalAreaM2 * velocityMs * abs(velocityMs)
        val rollingRes = if (abs(velocityMs) > 0.05) 0.013 * massKg * g * sign(velocityMs) else 0.0

        // Braking force + ABS
        val maxBrakeForce = massKg * g * (1.15 * car.effectiveBrakeMultiplier)
        val handbrakeForce = if (handbrakeEngaged) maxBrakeForce * 0.55 else 0.0
        val parkingPawlForce = if (mode == TransmissionMode.AUTOMATIC && autoGate == AutoGate.PARK) maxBrakeForce else 0.0
        val totalBrakeMagnitude = brake * maxBrakeForce + handbrakeForce + parkingPawlForce
        val absActive = brake > 0.72f && abs(velocityMs) > 4.0

        val resistiveForce = aeroDrag + rollingRes
        val netDriveForce = tractionForce - resistiveForce

        if (abs(velocityMs) < 0.15 && totalBrakeMagnitude > abs(netDriveForce)) {
            velocityMs = 0.0
        } else {
            val brakeSigned = if (abs(velocityMs) > 0.01) -sign(velocityMs) * totalBrakeMagnitude else 0.0
            val accel = (netDriveForce + brakeSigned) / massKg
            val nextVelocity = velocityMs + accel * dt
            velocityMs = if (totalBrakeMagnitude > abs(tractionForce) && sign(nextVelocity) != sign(velocityMs) && abs(velocityMs) < 2.0) {
                0.0
            } else {
                nextVelocity
            }
        }

        val maxVelMs = (car.estimatedTopSpeedKmh * 1.06) / 3.6
        velocityMs = velocityMs.coerceIn(-18.0, maxVelMs)

        // Distance, fuel, class-scaled core (§) earnings & contract tracking
        val currentContract = ensureActiveContract(car)
        val classMult = car.effectiveEarningMultiplier
        val streakMult = currentStreakMultiplier(car)
        val speedKmh = (abs(velocityMs) * 3.6).toFloat()
        val deltaKm = (abs(velocityMs) * dt) / 1000.0
        if (deltaKm > 0.0) {
            sessionDistanceKm += deltaKm
            val speedBonus = when {
                speedKmh > 220f -> 2.25
                speedKmh > 140f -> 1.75
                speedKmh > 80f -> 1.35
                else -> 1.0
            }
            sessionEarnedCore += deltaKm * 90.0 * speedBonus * classMult * streakMult

            if (!isOverRevving && engineTempC < 116.0) {
                cleanDistanceBucketKm += deltaKm
                if (cleanDistanceBucketKm >= 0.45) {
                    cleanDistanceBucketKm -= 0.45
                    recordCleanAction(car, isShift = false)
                }
            }

            if (currentContract.type == ContractType.DISTANCE_RUN) {
                contractDistanceKm += deltaKm
                if (contractDistanceKm >= currentContract.targetValue) {
                    completeActiveContract(car, currentContract)
                } else {
                    activeContract = currentContract.copy(progressValue = contractDistanceKm)
                }
            }

            val burnRate = (0.04 + throttle * 0.12) / car.base.fuelTankLiters.coerceAtLeast(30)
            fuelPercent = (fuelPercent - deltaKm * burnRate * 3.5).coerceAtLeast(0.0)
        }

        val postDistContract = ensureActiveContract(car)
        if (postDistContract.type == ContractType.SPEED_CRUISE && speedKmh > 1f) {
            val bestSpeed = max(postDistContract.progressValue, speedKmh.toDouble())
            if (bestSpeed >= postDistContract.targetValue) {
                completeActiveContract(car, postDistContract)
            } else if (bestSpeed > postDistContract.progressValue) {
                activeContract = postDistContract.copy(progressValue = bestSpeed)
            }
        }

        if (!milestone100Awarded && speedKmh >= 100f) {
            milestone100Awarded = true
            val bonus = round(140.0 * classMult)
            sessionEarnedCore += bonus
            shiftBonusPopup = "0-100 Run +§${bonus.toInt()}"
            shiftPopupTimerSec = 2.0
        }
        if (!milestone200Awarded && speedKmh >= 200f) {
            milestone200Awarded = true
            val bonus = round(380.0 * classMult)
            sessionEarnedCore += bonus
            shiftBonusPopup = "200 KM/H Club +§${bonus.toInt()}"
            shiftPopupTimerSec = 2.0
        }

        // 0-100 km/h & 1/4-mile (402.336m) drag timer state machine (repeatable run payouts + PB bonuses)
        when (dragPhase) {
            DragTimerPhase.IDLE -> {
                if (abs(velocityMs) < 0.3) {
                    dragPhase = DragTimerPhase.ARMED
                    dragElapsedSec = 0.0
                    dragDistanceM = 0.0
                    dragZeroToHundredSec = 0.0
                    dragQuarterMileSec = 0.0
                    dragTrapSpeedKmh = 0f
                }
            }
            DragTimerPhase.ARMED -> {
                if (velocityMs > 0.55) {
                    dragPhase = DragTimerPhase.RUNNING
                    dragElapsedSec = dt
                    dragDistanceM = velocityMs * dt
                }
            }
            DragTimerPhase.RUNNING -> {
                if (velocityMs < -0.5) {
                    dragPhase = DragTimerPhase.IDLE
                    dragElapsedSec = 0.0
                    dragDistanceM = 0.0
                } else {
                    dragElapsedSec += dt
                    dragDistanceM += max(0.0, velocityMs) * dt
                    if (dragZeroToHundredSec <= 0.0 && velocityMs * 3.6 >= 100.0) {
                        dragZeroToHundredSec = dragElapsedSec
                        val runPayout = round(120.0 * classMult * currentStreakMultiplier(car))
                        sessionEarnedCore += runPayout
                        if (bestZeroToHundredSec <= 0.0 || dragZeroToHundredSec < bestZeroToHundredSec) {
                            bestZeroToHundredSec = dragZeroToHundredSec
                            dragPbDirty = true
                            val pbBonus = round(350.0 * classMult)
                            sessionEarnedCore += pbBonus
                            shiftBonusPopup = "0-100 PB %.2fs +§%d".format(dragZeroToHundredSec, (runPayout + pbBonus).toInt())
                            shiftPopupTimerSec = 2.5
                        } else {
                            shiftBonusPopup = "0-100 %.2fs +§%d".format(dragZeroToHundredSec, runPayout.toInt())
                            shiftPopupTimerSec = 2.1
                        }
                        val sprintContract = ensureActiveContract(car)
                        if (sprintContract.type == ContractType.SPRINT_0_100) {
                            completeActiveContract(car, sprintContract)
                        }
                    }
                    if (dragDistanceM >= 402.336) {
                        dragQuarterMileSec = dragElapsedSec
                        dragTrapSpeedKmh = speedKmh
                        dragPhase = DragTimerPhase.FINISHED
                        val qtrPayout = round(260.0 * classMult * currentStreakMultiplier(car))
                        sessionEarnedCore += qtrPayout
                        if (bestQuarterMileSec <= 0.0 || dragQuarterMileSec < bestQuarterMileSec) {
                            bestQuarterMileSec = dragQuarterMileSec
                            dragPbDirty = true
                            val pbBonus = round(750.0 * classMult)
                            sessionEarnedCore += pbBonus
                            shiftBonusPopup = "1/4 MI PB %.2fs +§%d".format(dragQuarterMileSec, (qtrPayout + pbBonus).toInt())
                            shiftPopupTimerSec = 2.7
                        } else {
                            shiftBonusPopup = "1/4 MI %.2fs +§%d".format(dragQuarterMileSec, qtrPayout.toInt())
                            shiftPopupTimerSec = 2.2
                        }
                        val qtrContract = ensureActiveContract(car)
                        if (qtrContract.type == ContractType.QUARTER_MILE) {
                            completeActiveContract(car, qtrContract)
                        }
                    }
                }
            }
            DragTimerPhase.FINISHED -> {
                // Hold finished split until driver taps RESET/ARM
            }
        }

        val gearLabel = when {
            mode == TransmissionMode.AUTOMATIC -> when (autoGate) {
                AutoGate.PARK -> "P"
                AutoGate.REVERSE -> "R"
                AutoGate.NEUTRAL -> "N"
                AutoGate.DRIVE -> "D$autoForwardGear"
                AutoGate.SPORT -> "S$autoForwardGear"
            }
            manualGear == -1 -> "R"
            manualGear == 0 -> "N"
            else -> "$manualGear"
        }

        return CockpitTelemetry(
            speedKmh = speedKmh,
            rpm = rpm.toFloat(),
            gearLabel = gearLabel,
            numericGear = currentGearNumber,
            autoGate = autoGate,
            engineRunning = engineRunning,
            isCranking = crankTimerSec > 0.0,
            isStalled = isStalled,
            boostPsi = boostPsi.toFloat(),
            fuelPercent = fuelPercent.toFloat(),
            sessionDistanceKm = sessionDistanceKm,
            sessionEarnedCore = sessionEarnedCore,
            wheelSpinIntensity = wheelSpinIntensity,
            absActive = absActive,
            handbrakeEngaged = handbrakeEngaged,
            headlightsOn = headlightsOn,
            leftIndicatorOn = leftIndicatorOn,
            rightIndicatorOn = rightIndicatorOn,
            hazardsOn = hazardsOn,
            sportModeOn = sportModeOn,
            shiftBonusPopup = shiftBonusPopup,
            bovTriggeredAtMs = bovTriggeredAtMs,
            lastShiftAtMs = lastShiftAtMs,
            exhaustPopIntensity = exhaustPopIntensity,
            engineHealthPct = engineHealthPct.toFloat(),
            gearboxHealthPct = gearboxHealthPct.toFloat(),
            engineTempC = engineTempC.toFloat(),
            isOverheating = isOverheating,
            isOverRevving = isOverRevving,
            isEngineBlown = engineHealthPct <= 0.5,
            isGearboxBlown = gearboxHealthPct <= 0.5 && !car.isElectric,
            gearGrindAtMs = gearGrindAtMs,
            overRevAtMs = overRevAtMs,
            shiftWarning = shiftWarning,
            dragPhase = dragPhase,
            dragElapsedSec = dragElapsedSec,
            dragZeroToHundredSec = dragZeroToHundredSec,
            dragQuarterMileSec = dragQuarterMileSec,
            dragTrapSpeedKmh = dragTrapSpeedKmh,
            cleanStreakCount = cleanStreakCount,
            streakMultiplier = currentStreakMultiplier(car).toFloat(),
            activeContract = activeContract
        )
    }
}

