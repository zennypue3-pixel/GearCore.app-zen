package com.example.physics

import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

enum class AutoGate(val label: String) {
    PARK("P"),
    REVERSE("R"),
    NEUTRAL("N"),
    DRIVE("D"),
    SPORT("S")
}

data class PedalInput(
    val clutch: Float = 0f,
    val brake: Float = 0f,
    val throttle: Float = 0f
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
    val exhaustPopIntensity: Float = 0f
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
    private var stallMessageResetSec: Double = 0.0
    private var isStalled: Boolean = false

    private var boostPsi: Double = 0.0
    private var prevThrottle: Float = 0f
    private var fuelPercent: Double = 1.0

    private var sessionDistanceKm: Double = 0.0
    private var sessionEarnedCore: Double = 0.0
    private var pendingShiftBonusCore: Double = 0.0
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

    private var milestone100Awarded: Boolean = false
    private var milestone200Awarded: Boolean = false

    fun toggleIgnition(car: TunedCarSpec) {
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
    }

    fun shiftManualUp(car: TunedCarSpec, clutchPedal: Float): Boolean {
        if (car.transmissionMode != TransmissionMode.MANUAL) return false
        val maxGear = car.base.gearRatios.size
        if (manualGear >= maxGear) return false
        // Require clutch pedal pressed > 55% when engine is running and moving or shifting out of neutral
        if (engineRunning && clutchPedal < 0.55f && abs(velocityMs) > 0.5) {
            return false
        }
        val oldGear = manualGear
        manualGear += 1
        lastShiftAtMs = System.currentTimeMillis()
        shiftCooldownSec = car.shiftDurationSec
        evaluateShiftQuality(car, oldGear, manualGear)
        return true
    }

    fun shiftManualDown(car: TunedCarSpec, clutchPedal: Float): Boolean {
        if (car.transmissionMode != TransmissionMode.MANUAL) return false
        if (manualGear <= -1) return false
        if (manualGear == 0 && abs(velocityMs) > 2.5) return false // Cannot shift to Reverse at speed
        if (engineRunning && clutchPedal < 0.55f && abs(velocityMs) > 0.5) {
            return false
        }
        val oldGear = manualGear
        manualGear -= 1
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
        if (clamped == -1 && abs(velocityMs) > 2.5) return false
        if (engineRunning && clamped != 0 && clutchPedal < 0.50f && abs(velocityMs) > 0.5) {
            return false
        }
        val oldGear = manualGear
        manualGear = clamped
        lastShiftAtMs = System.currentTimeMillis()
        shiftCooldownSec = car.shiftDurationSec
        evaluateShiftQuality(car, oldGear, manualGear)
        return true
    }

    fun selectAutoGate(car: TunedCarSpec, gate: AutoGate, brakePedal: Float) {
        if (car.transmissionMode != TransmissionMode.AUTOMATIC) return
        if ((gate == AutoGate.PARK || gate == AutoGate.REVERSE) && velocityMs > 2.5) return
        if (gate == AutoGate.DRIVE && velocityMs < -2.5) return
        if (autoGate == AutoGate.PARK && gate != AutoGate.PARK && brakePedal < 0.1f && abs(velocityMs) < 0.5) {
            // Allow shifting out of P smoothly even on touch UI, or require slight brake? Keep responsive!
        }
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
        if (newGear > oldGear && rpm > redline * 0.68 && rpm < redline * 0.98) {
            val bonus = 15.0
            sessionEarnedCore += bonus
            shiftBonusPopup = "Clean Shift +§${bonus.toInt()}"
            shiftPopupTimerSec = 1.8
        } else if (newGear < oldGear && rpm > car.base.idleRpm + 1200) {
            val bonus = 20.0
            sessionEarnedCore += bonus
            shiftBonusPopup = "Rev Match +§${bonus.toInt()}"
            shiftPopupTimerSec = 1.8
        }
    }

    fun drainEarnedAndDistance(): Pair<Double, Double> {
        val earned = sessionEarnedCore
        val dist = sessionDistanceKm
        sessionEarnedCore = 0.0
        sessionDistanceKm = 0.0
        return earned to dist
    }

    fun step(dtSec: Double, car: TunedCarSpec, pedals: PedalInput): CockpitTelemetry {
        val dt = dtSec.coerceIn(0.001, 0.05)
        val mode = car.transmissionMode
        val wheelRadiusM = 0.33

        if (shiftPopupTimerSec > 0.0) {
            shiftPopupTimerSec -= dt
            if (shiftPopupTimerSec <= 0.0) shiftBonusPopup = null
        }

        if (shiftCooldownSec > 0.0) {
            shiftCooldownSec = (shiftCooldownSec - dt).coerceAtLeast(0.0)
        }

        // Starter crank sequence
        if (crankTimerSec > 0.0) {
            crankTimerSec -= dt
            rpm = if (car.isElectric) 0.0 else 320.0
            if (crankTimerSec <= 0.0) {
                engineRunning = true
                rpm = car.base.idleRpm.toDouble().coerceAtLeast(if (car.isElectric) 0.0 else 750.0)
            }
        }

        if (fuelPercent <= 0.0 && engineRunning) {
            engineRunning = false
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
                    // Automatic shift scheduling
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
                // Torque converter engagement
                if (autoGate == AutoGate.DRIVE || autoGate == AutoGate.SPORT || autoGate == AutoGate.REVERSE) {
                    (0.35 + throttle * 0.65 + (abs(velocityMs) / 8.0).coerceIn(0.0, 0.65)).coerceIn(0.0, 1.0)
                } else 0.0
            }
        }

        // Engine RPM dynamics
        if (!engineRunning && crankTimerSec <= 0.0) {
            rpm = max(0.0, rpm - 2500.0 * dt)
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
            } else {
                // Coupled + slip blend
                val slipBlend = if (mode == TransmissionMode.AUTOMATIC && abs(velocityMs) < 7.0) {
                    max(coupledEngineRpm, idleRpm + throttle * 1800.0)
                } else {
                    coupledEngineRpm * clutchEngagement + freeRevTarget * (1.0 - clutchEngagement)
                }
                val diff = slipBlend - rpm
                rpm += diff.coerceIn(-9000.0 * dt, 9000.0 * dt)

                // Manual stall check: non-EV manual in gear with clutch mostly released and low speed & no throttle
                if (mode == TransmissionMode.MANUAL && !car.isElectric && clutchEngagement > 0.72 && rpm < idleRpm * 0.62 && throttle < 0.10f) {
                    engineRunning = false
                    isStalled = true
                    rpm = 0.0
                }
            }

            // Rev limiter bounce
            if (rpm >= redline) {
                rpm = redline - 140.0
            }
            if (!car.isElectric && engineRunning) {
                rpm = rpm.coerceAtLeast(idleRpm * 0.92)
            }
        }

        // Boost & Blow-Off Valve dynamics
        val maxBoost = car.maxBoostPsi
        if (engineRunning && maxBoost > 0.1) {
            val rpmFrac = ((rpm - idleRpm) / (redline - idleRpm).coerceAtLeast(1000.0)).coerceIn(0.0, 1.0)
            val targetBoost = if (throttle > 0.25f) {
                maxBoost * (throttle - 0.15) * (0.35 + 0.65 * rpmFrac)
            } else {
                -4.5 // vacuum on lift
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
            val engineBraking = if (throttle < 0.03f && !isNeutralOrPark && clutchEngagement > 0.4 && abs(velocityMs) > 1.0) {
                -baseT * 0.16 * (rpm / redline).coerceIn(0.2, 1.0)
            } else 0.0
            (baseT * throttleCurve * boostBonus * sportBoostMult + creepTorque + engineBraking)
        } else 0.0

        val drivetrainEff = 0.88
        val rawWheelForce = if (!isNeutralOrPark && clutchEngagement > 0.02) {
            (engineTorque * totalRatio * drivetrainEff * clutchEngagement) / wheelRadiusM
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

        // Net force & integration
        val resistiveForce = aeroDrag + rollingRes
        val netDriveForce = tractionForce - resistiveForce

        if (abs(velocityMs) < 0.15 && totalBrakeMagnitude > abs(netDriveForce)) {
            velocityMs = 0.0
        } else {
            val brakeSigned = if (abs(velocityMs) > 0.01) -sign(velocityMs) * totalBrakeMagnitude else 0.0
            val accel = (netDriveForce + brakeSigned) / massKg
            val nextVelocity = velocityMs + accel * dt
            // Prevent braking from reversing direction past zero
            velocityMs = if (totalBrakeMagnitude > abs(tractionForce) && sign(nextVelocity) != sign(velocityMs) && abs(velocityMs) < 2.0) {
                0.0
            } else {
                nextVelocity
            }
        }

        // Clamp top speed physically near aero + tuned ceiling
        val maxVelMs = (car.estimatedTopSpeedKmh * 1.06) / 3.6
        velocityMs = velocityMs.coerceIn(-18.0, maxVelMs)

        // Distance, fuel & core (§) earnings
        val speedKmh = (abs(velocityMs) * 3.6).toFloat()
        val deltaKm = (abs(velocityMs) * dt) / 1000.0
        if (deltaKm > 0.0) {
            sessionDistanceKm += deltaKm
            // Base earn rate: §25 per km driven + speed thrill bonus
            val speedBonus = if (speedKmh > 140f) 1.5 else if (speedKmh > 80f) 1.2 else 1.0
            sessionEarnedCore += deltaKm * 28.0 * speedBonus
            val burnRate = (0.04 + throttle * 0.12) / car.base.fuelTankLiters.coerceAtLeast(30)
            fuelPercent = (fuelPercent - deltaKm * burnRate * 3.5).coerceAtLeast(0.0)
        }

        if (!milestone100Awarded && speedKmh >= 100f) {
            milestone100Awarded = true
            sessionEarnedCore += 50.0
            shiftBonusPopup = "0-100 Run +§50"
            shiftPopupTimerSec = 2.0
        }
        if (!milestone200Awarded && speedKmh >= 200f) {
            milestone200Awarded = true
            sessionEarnedCore += 150.0
            shiftBonusPopup = "200 KM/H Club +§150"
            shiftPopupTimerSec = 2.0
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
            exhaustPopIntensity = exhaustPopIntensity
        )
    }
}
