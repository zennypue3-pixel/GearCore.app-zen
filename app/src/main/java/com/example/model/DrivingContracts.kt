package com.example.model

import kotlin.math.round

enum class ContractType(
    val title: String
) {
    SPRINT_0_100("0–100 Sprint"),
    QUARTER_MILE("1/4 Mile Dash"),
    SPEED_CRUISE("Top-Speed Run"),
    CLEAN_SHIFT_CHAIN("Clean Shift Flow"),
    DISTANCE_RUN("Highway Cruise")
}

data class DrivingContract(
    val sequence: Int,
    val type: ContractType,
    val title: String,
    val description: String,
    val targetValue: Double,
    val progressValue: Double = 0.0,
    val rewardCore: Double
) {
    val progressFraction: Float
        get() = (progressValue / targetValue.coerceAtLeast(0.01)).toFloat().coerceIn(0f, 1f)
}

object DrivingContractGenerator {

    fun nextContract(car: TunedCarSpec, sequence: Int): DrivingContract {
        val eligible = buildList {
            add(ContractType.SPRINT_0_100)
            add(ContractType.QUARTER_MILE)
            add(ContractType.SPEED_CRUISE)
            add(ContractType.DISTANCE_RUN)
            if (car.transmissionMode == TransmissionMode.MANUAL && !car.isElectric) {
                add(ContractType.CLEAN_SHIFT_CHAIN)
            }
        }
        val type = eligible[sequence.coerceAtLeast(0) % eligible.size]
        val classMult = car.effectiveEarningMultiplier

        fun scaledReward(base: Double): Double {
            val raw = base * classMult
            return (round(raw / 25.0) * 25.0).coerceAtLeast(100.0)
        }

        return when (type) {
            ContractType.SPRINT_0_100 -> DrivingContract(
                sequence = sequence,
                type = type,
                title = "0–100 km/h Launch",
                description = "Clock a 0–100 km/h sprint",
                targetValue = 1.0,
                rewardCore = scaledReward(400.0)
            )
            ContractType.QUARTER_MILE -> DrivingContract(
                sequence = sequence,
                type = type,
                title = "1/4 Mile Pass",
                description = "Finish a 402m drag pass",
                targetValue = 1.0,
                rewardCore = scaledReward(650.0)
            )
            ContractType.SPEED_CRUISE -> {
                val targetKmh = (round((car.estimatedTopSpeedKmh * 0.72) / 10.0) * 10.0)
                    .coerceIn(110.0, 320.0)
                DrivingContract(
                    sequence = sequence,
                    type = type,
                    title = "Reach ${targetKmh.toInt()} km/h",
                    description = "Hit ${targetKmh.toInt()} km/h cleanly",
                    targetValue = targetKmh,
                    rewardCore = scaledReward(475.0)
                )
            }
            ContractType.CLEAN_SHIFT_CHAIN -> DrivingContract(
                sequence = sequence,
                type = type,
                title = "4x Clean Shifts",
                description = "Land 4 clean/rev-match shifts",
                targetValue = 4.0,
                rewardCore = scaledReward(550.0)
            )
            ContractType.DISTANCE_RUN -> {
                val targetKm = if (car.estimatedTopSpeedKmh >= 260) 1.5 else 1.0
                DrivingContract(
                    sequence = sequence,
                    type = type,
                    title = "${"%.1f".format(targetKm)} km Express",
                    description = "Cover ${"%.1f".format(targetKm)} km cleanly",
                    targetValue = targetKm,
                    rewardCore = scaledReward(500.0)
                )
            }
        }
    }
}
