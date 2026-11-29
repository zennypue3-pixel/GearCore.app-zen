package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.pow

enum class Country(val displayName: String, val code: String) {
    JAPAN("Japan", "JP"),
    GERMANY("Germany", "DE"),
    ITALY("Italy", "IT"),
    USA("United States", "US"),
    UK("United Kingdom", "GB"),
    SOUTH_KOREA("South Korea", "KR"),
    FRANCE("France", "FR"),
    SWEDEN("Sweden", "SE")
}

enum class CarClass(val displayName: String) {
    CITY_KEI("City & Kei"),
    HOT_HATCH("Hot Hatch"),
    SPORTS("Sports Coupe"),
    MUSCLE("Muscle"),
    SEDAN("Performance Sedan"),
    OFF_ROAD("SUV & Off-Road"),
    SUPERCAR("Supercar"),
    HYPERCAR("Hypercar")
}

enum class TransmissionMode(val displayName: String) {
    MANUAL("Manual"),
    AUTOMATIC("Automatic")
}

enum class RentalPassOption(
    val hours: Int,
    val label: String,
    val priceMultiplier: Double
) {
    ONE_HOUR(1, "1 Hour", 1.0),
    THREE_HOURS(3, "3 Hours", 2.5),
    TWENTY_FOUR_HOURS(24, "24 Hours", 8.0);

    val durationMs: Long get() = hours * 3_600_000L
}

enum class Drivetrain(val label: String) {
    FWD("FWD"),
    RWD("RWD"),
    AWD("AWD")
}

enum class EngineType(val label: String, val firingOrderMultiplier: Double) {
    I4("Inline-4", 2.0),
    I6("Inline-6", 3.0),
    V6("V6", 3.0),
    FLAT6("Flat-6", 3.0),
    V8("V8", 4.0),
    V10("V10", 5.0),
    V12("V12", 6.0),
    ROTARY("Twin-Rotor", 2.5),
    ELECTRIC("Dual-Motor EV", 8.0)
}

enum class UpgradeCategory(
    val title: String,
    val subtitle: String,
    val baseCostPercent: Double
) {
    ECU("Engine & ECU Remap", "Boosts torque curve & raises rev limiter", 0.06),
    FORCED_INDUCTION("Turbo / Supercharger", "Adds forced induction boost PSI & BOV", 0.11),
    EXHAUST("Intake & Exhaust", "Improves airflow, response & exhaust pops", 0.045),
    TRANSMISSION("Transmission & Diff", "Tightens gear ratios & shift speed", 0.055),
    WEIGHT("Weight Reduction", "Carbon panels & stripped chassis mass", 0.05),
    TIRES_BRAKES("Tires & Brakes", "Increases tire grip μ & rotor stopping power", 0.04)
}

data class CarSpec(
    val id: String,
    val brand: String,
    val model: String,
    val year: Int,
    val country: Country,
    val carClass: CarClass,
    val priceCore: Double,
    val baseHp: Int,
    val baseTorqueNm: Int,
    val zeroToHundredSec: Double,
    val topSpeedKmh: Int,
    val curbWeightKg: Int,
    val drivetrain: Drivetrain,
    val defaultTransmission: TransmissionMode,
    val engineSummary: String,
    val engineType: EngineType,
    val displacementCc: Int,
    val boreMm: Double,
    val strokeMm: Double,
    val compressionRatio: String,
    val aspiration: String,
    val stockBoostPsi: Double,
    val idleRpm: Int,
    val peakPowerRpm: Int,
    val peakTorqueRpm: Int,
    val redlineRpm: Int,
    val gearRatios: List<Double>,
    val reverseRatio: Double,
    val finalDriveRatio: Double,
    val dragCoefficient: Double,
    val frontalAreaM2: Double,
    val weightDistFrontPct: Int,
    val frontBrakeRotorMm: Int,
    val rearBrakeRotorMm: Int,
    val tireCompound: String,
    val tireGripMu: Double,
    val fuelTankLiters: Int,
    val accentHex: Long
) {
    val fullName: String get() = "$year $brand $model"

    val classEarningMultiplier: Double
        get() = when (carClass) {
            CarClass.CITY_KEI -> 1.0
            CarClass.HOT_HATCH -> 1.3
            CarClass.OFF_ROAD -> 1.35
            CarClass.SEDAN -> 1.6
            CarClass.MUSCLE -> 1.75
            CarClass.SPORTS -> 2.1
            CarClass.SUPERCAR -> 3.5
            CarClass.HYPERCAR -> 5.5
        }

    fun rentalPriceCore(pass: RentalPassOption): Double {
        val hourlyBase = (kotlin.math.round((priceCore * 0.018) / 50.0) * 50.0).coerceAtLeast(450.0)
        val raw = hourlyBase * pass.priceMultiplier
        return (kotlin.math.round(raw / 50.0) * 50.0).coerceAtLeast(450.0)
    }
}

data class TunedCarSpec(
    val base: CarSpec,
    val owned: OwnedCar
) {
    val ecuStage: Int get() = owned.ecuLevel.toInt().coerceIn(0, 3)
    val fiStage: Int get() = owned.forcedInductionLevel.toInt().coerceIn(0, 3)
    val exhaustStage: Int get() = owned.exhaustLevel.toInt().coerceIn(0, 3)
    val transStage: Int get() = owned.transmissionLevel.toInt().coerceIn(0, 3)
    val weightStage: Int get() = owned.weightLevel.toInt().coerceIn(0, 3)
    val tiresStage: Int get() = owned.tiresBrakesLevel.toInt().coerceIn(0, 3)

    val transmissionMode: TransmissionMode
        get() = TransmissionMode.entries.firstOrNull { it.name == owned.transmissionMode }
            ?: base.defaultTransmission

    val isElectric: Boolean get() = base.engineType == EngineType.ELECTRIC

    val effectiveRedlineRpm: Int
        get() = base.redlineRpm + ecuStage * if (isElectric) 500 else 300

    val effectivePeakHp: Int
        get() {
            val mult = 1.0 + ecuStage * 0.08 + fiStage * 0.16 + exhaustStage * 0.045
            return (base.baseHp * mult).toInt()
        }

    val effectivePeakTorqueNm: Int
        get() {
            val mult = 1.0 + ecuStage * 0.075 + fiStage * 0.18 + exhaustStage * 0.04
            return (base.baseTorqueNm * mult).toInt()
        }

    val maxBoostPsi: Double
        get() = if (isElectric) 0.0 else base.stockBoostPsi + fiStage * 6.5

    val effectiveWeightKg: Int
        get() = (base.curbWeightKg * (1.0 - weightStage * 0.045)).toInt().coerceAtLeast(620)

    val effectiveFinalDrive: Double
        get() = base.finalDriveRatio * (1.0 + transStage * 0.035)

    val effectiveTireGripMu: Double
        get() = base.tireGripMu + tiresStage * 0.11

    val effectiveBrakeMultiplier: Double
        get() = 1.0 + tiresStage * 0.16

    val shiftDurationSec: Double
        get() = (0.28 - transStage * 0.055).coerceAtLeast(0.08)

    val estimatedTopSpeedKmh: Int
        get() {
            val powerRatio = effectivePeakHp.toDouble() / base.baseHp.coerceAtLeast(1)
            val gain = powerRatio.pow(0.32)
            return (base.topSpeedKmh * gain).toInt()
        }

    val estimatedZeroToHundredSec: Double
        get() {
            val baseRatio = (base.baseHp.toDouble() / base.curbWeightKg)
            val tunedRatio = (effectivePeakHp.toDouble() / effectiveWeightKg)
            val gripFactor = (base.tireGripMu / effectiveTireGripMu).pow(0.35)
            val factor = (baseRatio / tunedRatio).pow(0.72) * gripFactor
            return (base.zeroToHundredSec * factor).coerceAtLeast(1.7)
        }

    val engineHealthPct: Float get() = owned.engineHealthPct.toFloat().coerceIn(0f, 100f)
    val gearboxHealthPct: Float get() = owned.gearboxHealthPct.toFloat().coerceIn(0f, 100f)
    val bestZeroToHundredSec: Double get() = owned.bestZeroToHundredSec.coerceAtLeast(0.0)
    val bestQuarterMileSec: Double get() = owned.bestQuarterMileSec.coerceAtLeast(0.0)

    /** Higher means synchros resist clutchless gear grinds better. */
    val synchroDurability: Double
        get() {
            if (isElectric) return 99.0
            val classBase = when (base.carClass) {
                CarClass.OFF_ROAD -> 1.25
                CarClass.CITY_KEI -> 1.20
                CarClass.SEDAN -> 1.05
                CarClass.HOT_HATCH -> 1.00
                CarClass.MUSCLE -> 0.95
                CarClass.SPORTS -> 0.85
                CarClass.SUPERCAR -> 0.62
                CarClass.HYPERCAR -> 0.50
            }
            return (classBase + transStage * 0.24).coerceAtLeast(0.45)
        }

    /** Higher means bottom-end & valvetrain tolerate accidental money-shift over-revs better. */
    val overRevTolerance: Double
        get() {
            if (isElectric) return 1.65 + ecuStage * 0.15
            val classBase = when (base.carClass) {
                CarClass.CITY_KEI -> 1.25
                CarClass.OFF_ROAD -> 1.20
                CarClass.HOT_HATCH -> 1.05
                CarClass.SEDAN -> 1.00
                CarClass.MUSCLE -> 0.92
                CarClass.SPORTS -> 0.86
                CarClass.SUPERCAR -> 0.64
                CarClass.HYPERCAR -> 0.50
            }
            return (classBase + ecuStage * 0.14 + exhaustStage * 0.08).coerceAtLeast(0.45)
        }

    /** Higher means better radiator & intercooler heat rejection under high RPM/boost. */
    val coolingCapacity: Double
        get() {
            val classBase = when (base.carClass) {
                CarClass.OFF_ROAD -> 1.22
                CarClass.CITY_KEI -> 1.15
                CarClass.SEDAN -> 1.05
                CarClass.HOT_HATCH -> 1.00
                CarClass.SPORTS -> 0.95
                CarClass.MUSCLE -> 0.90
                CarClass.SUPERCAR -> 0.85
                CarClass.HYPERCAR -> 0.82
            }
            val heatLoadPenalty = if (isElectric) 0.0 else fiStage * 0.06
            return (classBase + exhaustStage * 0.12 + weightStage * 0.05 - heatLoadPenalty).coerceAtLeast(0.65)
        }

    val classRepairMultiplier: Double
        get() = when (base.carClass) {
            CarClass.CITY_KEI -> 0.70
            CarClass.HOT_HATCH -> 0.85
            CarClass.OFF_ROAD -> 0.90
            CarClass.SEDAN -> 1.00
            CarClass.MUSCLE -> 1.05
            CarClass.SPORTS -> 1.25
            CarClass.SUPERCAR -> 2.10
            CarClass.HYPERCAR -> 3.00
        }

    fun engineRebuildCostCore(currentHealthPct: Float = engineHealthPct): Double {
        val damageFrac = ((100f - currentHealthPct.coerceIn(0f, 100f)) / 100f).toDouble()
        if (damageFrac <= 0.005) return 0.0
        val fullRebuild = (base.priceCore.coerceAtLeast(12000.0) * 0.075 * classRepairMultiplier).coerceAtLeast(650.0)
        val raw = fullRebuild * damageFrac
        return (kotlin.math.round(raw / 50.0) * 50.0).coerceAtLeast(100.0)
    }

    fun gearboxRebuildCostCore(currentHealthPct: Float = gearboxHealthPct): Double {
        val damageFrac = ((100f - currentHealthPct.coerceIn(0f, 100f)) / 100f).toDouble()
        if (damageFrac <= 0.005) return 0.0
        val fullRebuild = (base.priceCore.coerceAtLeast(12000.0) * 0.05 * classRepairMultiplier).coerceAtLeast(450.0)
        val raw = fullRebuild * damageFrac
        return (kotlin.math.round(raw / 50.0) * 50.0).coerceAtLeast(100.0)
    }

    val isRental: Boolean get() = owned.rentalPass
    val rentalExpiresAtMs: Long get() = owned.rentalExpiresAtMs
    val isRentalExpired: Boolean
        get() = isRental && rentalExpiresAtMs > 0L && System.currentTimeMillis() >= rentalExpiresAtMs

    val classEarningMultiplier: Double get() = base.classEarningMultiplier

    /** Rented cars earn half the class multiplier bonus compared to owned vehicles. */
    val effectiveEarningMultiplier: Double
        get() = if (isRental) {
            (base.classEarningMultiplier * 0.5).coerceAtLeast(1.0)
        } else {
            base.classEarningMultiplier
        }

    /** Rented cars build streak at half rate (1.0x..2.0x) vs owned cars (1.0x..3.0x). */
    val streakStepBonus: Double get() = if (isRental) 0.125 else 0.25
    val maxStreakMultiplier: Double get() = if (isRental) 2.0 else 3.0

    fun rentalDamageSettlementCore(
        engPct: Float = engineHealthPct,
        gbxPct: Float = gearboxHealthPct
    ): Double {
        if (!isRental) return 0.0
        return engineRebuildCostCore(engPct) +
            if (base.engineType == EngineType.ELECTRIC) 0.0 else gearboxRebuildCostCore(gbxPct)
    }

    val isEngineWrecked: Boolean get() = engineHealthPct <= 0.5f
    val isGearboxWrecked: Boolean get() = gearboxHealthPct <= 0.5f && !isElectric
    val isWrecked: Boolean get() = isEngineWrecked || isGearboxWrecked

    fun minRepairToDriveCostCore(
        engPct: Float = engineHealthPct,
        gbxPct: Float = gearboxHealthPct
    ): Double {
        val engNeed = if (engPct <= 0.5f) engineRebuildCostCore(engPct) else 0.0
        val gbxNeed = if (gbxPct <= 0.5f && !isElectric) gearboxRebuildCostCore(gbxPct) else 0.0
        return engNeed + gbxNeed
    }

    fun torqueAtRpm(rpm: Float): Double {
        val redline = effectiveRedlineRpm.toFloat()
        val idle = base.idleRpm.toFloat()
        if (rpm >= redline) return 0.0
        if (isElectric) {
            val norm = (rpm / redline).coerceIn(0f, 1f)
            val taper = if (norm < 0.55f) 1.0 else (1.0 - (norm - 0.55f) * 0.65)
            return effectivePeakTorqueNm * taper
        }
        val peakRpm = base.peakTorqueRpm.toFloat()
        val normalized = if (rpm <= peakRpm) {
            val span = (peakRpm - idle).coerceAtLeast(600f)
            0.52 + 0.48 * ((rpm - idle) / span).coerceIn(0f, 1f)
        } else {
            val span = (redline - peakRpm).coerceAtLeast(800f)
            1.0 - 0.24 * ((rpm - peakRpm) / span).coerceIn(0f, 1f).pow(1.4f)
        }
        return effectivePeakTorqueNm * normalized.coerceIn(0.35, 1.02)
    }

    fun stageFor(category: UpgradeCategory): Int = when (category) {
        UpgradeCategory.ECU -> ecuStage
        UpgradeCategory.FORCED_INDUCTION -> fiStage
        UpgradeCategory.EXHAUST -> exhaustStage
        UpgradeCategory.TRANSMISSION -> transStage
        UpgradeCategory.WEIGHT -> weightStage
        UpgradeCategory.TIRES_BRAKES -> tiresStage
    }

    fun upgradeCostCore(category: UpgradeCategory, nextStage: Int): Double {
        val stageMultiplier = when (nextStage) {
            1 -> 1.0
            2 -> 1.75
            3 -> 2.8
            else -> 0.0
        }
        val raw = base.priceCore.coerceAtLeast(12000.0) * category.baseCostPercent * stageMultiplier
        return (kotlin.math.round(raw / 50.0) * 50.0).coerceAtLeast(450.0)
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Driver",
    val coreBalance: Double = 25000.0,
    val totalDistanceKm: Double = 0.0,
    val activeCarId: String = "",
    val nextRentalAllowedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

const val RENTAL_COOLDOWN_MS: Long = 15 * 60_000L
const val MAX_ACTIVE_RENTALS: Int = 1

@Keep
@IgnoreExtraProperties
data class OwnedCar(
    @DocumentId val id: String = "",
    val userId: String = "",
    val carModelId: String = "",
    val purchasedPrice: Double = 0.0,
    val odometerKm: Double = 0.0,
    val transmissionMode: String = TransmissionMode.MANUAL.name,
    val ecuLevel: Long = 0L,
    val forcedInductionLevel: Long = 0L,
    val exhaustLevel: Long = 0L,
    val transmissionLevel: Long = 0L,
    val weightLevel: Long = 0L,
    val tiresBrakesLevel: Long = 0L,
    val engineHealthPct: Double = 100.0,
    val gearboxHealthPct: Double = 100.0,
    val bestZeroToHundredSec: Double = 0.0,
    val bestQuarterMileSec: Double = 0.0,
    val rentalPass: Boolean = false,
    val rentalExpiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
