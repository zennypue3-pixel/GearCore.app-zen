package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CarSpec
import com.example.model.OwnedCar
import com.example.model.RENTAL_COOLDOWN_MS
import com.example.model.RentalPassOption
import com.example.model.TransmissionMode
import com.example.model.TunedCarSpec
import com.example.model.UpgradeCategory
import com.example.model.UserProfile
import com.example.physics.TelemetrySyncBatch
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class GarageRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeGarage(userId: String): Flow<List<OwnedCar>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        val path = "users/$uid/garage"
        emitAll(
            db.collection("users").document(uid).collection("garage")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        OwnedCar::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, rawDisplayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            if (!snap.exists()) {
                val safeName = rawDisplayName.trim().ifBlank { "Driver" }.take(60)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "coreBalance" to 25000.0,
                    "totalDistanceKm" to 0.0,
                    "activeCarId" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun buyCar(userId: String, carSpec: CarSpec): Result<String> {
        val garagePath = "users/$userId/garage"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val userRef = db.collection("users").document(uid)
            val newCarRef = userRef.collection("garage").document()

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                if (currentBalance < carSpec.priceCore) {
                    throw IllegalStateException(
                        "Insufficient core balance (§${currentBalance.toInt()} available, §${carSpec.priceCore.toInt()} required)."
                    )
                }

                tx.update(
                    userRef,
                    mapOf(
                        "coreBalance" to (currentBalance - carSpec.priceCore),
                        "activeCarId" to newCarRef.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val carPayload = mapOf(
                    "userId" to uid,
                    "carModelId" to carSpec.id,
                    "purchasedPrice" to carSpec.priceCore,
                    "odometerKm" to 0.0,
                    "transmissionMode" to carSpec.defaultTransmission.name,
                    "ecuLevel" to 0L,
                    "forcedInductionLevel" to 0L,
                    "exhaustLevel" to 0L,
                    "transmissionLevel" to 0L,
                    "weightLevel" to 0L,
                    "tiresBrakesLevel" to 0L,
                    "engineHealthPct" to 100.0,
                    "gearboxHealthPct" to 100.0,
                    "bestZeroToHundredSec" to 0.0,
                    "bestQuarterMileSec" to 0.0,
                    "rentalPass" to false,
                    "rentalExpiresAtMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.set(newCarRef, carPayload)
                newCarRef.id
            }.await()

            Result.success(newCarRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, garagePath)
            Result.failure(e)
        }
    }

    suspend fun rentCar(
        userId: String,
        carSpec: CarSpec,
        pass: RentalPassOption
    ): Result<String> {
        val garagePath = "users/$userId/garage"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            val nowMs = System.currentTimeMillis()
            val rentalFee = carSpec.rentalPriceCore(pass)
            val expiresAtMs = nowMs + pass.durationMs

            val userRef = db.collection("users").document(uid)
            val activeRentals = userRef.collection("garage")
                .whereEqualTo("rentalPass", true)
                .limit(1)
                .get()
                .await()
            if (!activeRentals.isEmpty) {
                throw IllegalStateException("Rental limit reached: only 1 active rental is allowed at a time.")
            }

            val newCarRef = userRef.collection("garage").document()

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val nextAllowedAt = userSnap.getLong("nextRentalAllowedAtMs") ?: 0L
                if (nowMs < nextAllowedAt) {
                    val waitMins = ((nextAllowedAt - nowMs) / 60_000L) + 1L
                    throw IllegalStateException("Rental cooldown active. Wait ${waitMins}m before renting again.")
                }
                val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                if (currentBalance < rentalFee) {
                    throw IllegalStateException(
                        "Insufficient core (§${currentBalance.toInt()} available, §${rentalFee.toInt()} required for ${pass.label} rental)."
                    )
                }

                tx.update(
                    userRef,
                    mapOf(
                        "coreBalance" to (currentBalance - rentalFee),
                        "activeCarId" to newCarRef.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val carPayload = mapOf(
                    "userId" to uid,
                    "carModelId" to carSpec.id,
                    "purchasedPrice" to rentalFee,
                    "odometerKm" to 0.0,
                    "transmissionMode" to carSpec.defaultTransmission.name,
                    "ecuLevel" to 0L,
                    "forcedInductionLevel" to 0L,
                    "exhaustLevel" to 0L,
                    "transmissionLevel" to 0L,
                    "weightLevel" to 0L,
                    "tiresBrakesLevel" to 0L,
                    "engineHealthPct" to 100.0,
                    "gearboxHealthPct" to 100.0,
                    "bestZeroToHundredSec" to 0.0,
                    "bestQuarterMileSec" to 0.0,
                    "rentalPass" to true,
                    "rentalExpiresAtMs" to expiresAtMs,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.set(newCarRef, carPayload)
            }.await()

            Result.success(newCarRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, garagePath)
            Result.failure(e)
        }
    }

    suspend fun setActiveCar(userId: String, ownedCarId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank() && ownedCarId.length <= 128)
            db.collection("users").document(uid).update(
                mapOf(
                    "activeCarId" to ownedCarId,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun purchaseUpgrade(
        userId: String,
        ownedCarId: String,
        category: UpgradeCategory,
        nextStage: Int,
        costCore: Double
    ): Result<Unit> {
        val carPath = "users/$userId/garage/$ownedCarId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank())
            require(nextStage in 1..3) { "Upgrade stage must be 1..3" }
            require(costCore >= 0.0)

            val userRef = db.collection("users").document(uid)
            val carRef = userRef.collection("garage").document(ownedCarId)
            val fieldName = when (category) {
                UpgradeCategory.ECU -> "ecuLevel"
                UpgradeCategory.FORCED_INDUCTION -> "forcedInductionLevel"
                UpgradeCategory.EXHAUST -> "exhaustLevel"
                UpgradeCategory.TRANSMISSION -> "transmissionLevel"
                UpgradeCategory.WEIGHT -> "weightLevel"
                UpgradeCategory.TIRES_BRAKES -> "tiresBrakesLevel"
            }

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val carSnap = tx.get(carRef)
                if (!carSnap.exists()) throw IllegalStateException("Vehicle not found in garage.")
                if (carSnap.getBoolean("rentalPass") == true) {
                    throw IllegalStateException("Permanent upgrades cannot be installed on rented vehicles.")
                }

                val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                if (currentBalance < costCore) {
                    throw IllegalStateException("Insufficient core (§) balance for upgrade.")
                }

                val currentStage = (carSnap.getLong(fieldName) ?: 0L).toInt()
                if (nextStage != currentStage + 1) {
                    throw IllegalStateException("Upgrades must be installed sequentially.")
                }

                tx.update(
                    userRef,
                    mapOf(
                        "coreBalance" to (currentBalance - costCore),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    carRef,
                    mapOf(
                        fieldName to nextStage.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, carPath)
            Result.failure(e)
        }
    }

    suspend fun switchTransmissionMode(
        userId: String,
        ownedCarId: String,
        mode: TransmissionMode
    ): Result<Unit> {
        val carPath = "users/$userId/garage/$ownedCarId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank())
            db.collection("users").document(uid)
                .collection("garage").document(ownedCarId)
                .update(
                    mapOf(
                        "transmissionMode" to mode.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, carPath)
            Result.failure(e)
        }
    }

    suspend fun syncTelemetryAndEarnings(
        userId: String,
        ownedCarId: String,
        batch: TelemetrySyncBatch
    ): Result<Unit> {
        if (batch.earnedCore <= 0.0 && batch.distanceKmDelta <= 0.0 && !batch.shouldUpdateCarState) {
            return Result.success(Unit)
        }
        val userPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank())
            val safeEarned = batch.earnedCore.coerceIn(0.0, 250000.0)
            val safeDist = batch.distanceKmDelta.coerceIn(0.0, 5000.0)

            val userRef = db.collection("users").document(uid)
            val carRef = userRef.collection("garage").document(ownedCarId)

            if (!batch.shouldUpdateCarState) {
                db.runBatch { wb ->
                    wb.update(
                        userRef,
                        mapOf(
                            "coreBalance" to FieldValue.increment(safeEarned),
                            "totalDistanceKm" to FieldValue.increment(safeDist),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    wb.update(
                        carRef,
                        mapOf(
                            "odometerKm" to FieldValue.increment(safeDist),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }.await()
            } else {
                val safeEngHealth = batch.engineHealthPct.coerceIn(0.0, 100.0)
                val safeGbxHealth = batch.gearboxHealthPct.coerceIn(0.0, 100.0)
                val safe0100 = batch.bestZeroToHundredSec.coerceIn(0.0, 999.0)
                val safeQtr = batch.bestQuarterMileSec.coerceIn(0.0, 999.0)

                db.runTransaction { tx ->
                    val carSnap = tx.get(carRef)
                    if (!carSnap.exists()) return@runTransaction

                    val prev0100 = carSnap.getDouble("bestZeroToHundredSec") ?: 0.0
                    val prevQtr = carSnap.getDouble("bestQuarterMileSec") ?: 0.0

                    val best0100 = when {
                        safe0100 <= 0.0 -> prev0100
                        prev0100 <= 0.0 -> safe0100
                        else -> minOf(prev0100, safe0100)
                    }
                    val bestQtr = when {
                        safeQtr <= 0.0 -> prevQtr
                        prevQtr <= 0.0 -> safeQtr
                        else -> minOf(prevQtr, safeQtr)
                    }

                    if (safeEarned > 0.0 || safeDist > 0.0) {
                        tx.update(
                            userRef,
                            mapOf(
                                "coreBalance" to FieldValue.increment(safeEarned),
                                "totalDistanceKm" to FieldValue.increment(safeDist),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    val carUpdates = mutableMapOf<String, Any>(
                        "engineHealthPct" to safeEngHealth,
                        "gearboxHealthPct" to safeGbxHealth,
                        "bestZeroToHundredSec" to best0100,
                        "bestQuarterMileSec" to bestQtr,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (safeDist > 0.0) {
                        carUpdates["odometerKm"] = FieldValue.increment(safeDist)
                    }
                    tx.update(carRef, carUpdates)
                }.await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userPath)
            Result.failure(e)
        }
    }

    suspend fun repairCar(
        userId: String,
        ownedCarId: String,
        repairEngine: Boolean,
        repairGearbox: Boolean,
        costCore: Double,
        targetHealthPct: Double = 100.0
    ): Result<Unit> {
        if (!repairEngine && !repairGearbox) return Result.success(Unit)
        val carPath = "users/$userId/garage/$ownedCarId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank())
            require(costCore >= 0.0)
            val safeTargetHealth = targetHealthPct.coerceIn(35.0, 100.0)

            val userRef = db.collection("users").document(uid)
            val carRef = userRef.collection("garage").document(ownedCarId)

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val carSnap = tx.get(carRef)
                if (!carSnap.exists()) throw IllegalStateException("Vehicle not found in garage.")

                if (costCore > 0.0) {
                    val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                    if (currentBalance < costCore) {
                        throw IllegalStateException(
                            "Insufficient core (§${currentBalance.toInt()} available, §${costCore.toInt()} required)."
                        )
                    }

                    tx.update(
                        userRef,
                        mapOf(
                            "coreBalance" to (currentBalance - costCore),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val carUpdates = mutableMapOf<String, Any>(
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (repairEngine) {
                    val curEng = carSnap.getDouble("engineHealthPct") ?: 100.0
                    carUpdates["engineHealthPct"] = maxOf(curEng, safeTargetHealth)
                }
                if (repairGearbox) {
                    val curGbx = carSnap.getDouble("gearboxHealthPct") ?: 100.0
                    carUpdates["gearboxHealthPct"] = maxOf(curGbx, safeTargetHealth)
                }
                tx.update(carRef, carUpdates)
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, carPath)
            Result.failure(e)
        }
    }

    suspend fun claimRecoveryLoanerCar(userId: String): Result<String> {
        val garagePath = "users/$userId/garage"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }

            val userRef = db.collection("users").document(uid)
            val garageSnap = userRef.collection("garage").limit(1).get().await()
            if (!garageSnap.isEmpty) {
                throw IllegalStateException("You already own a vehicle in your garage.")
            }

            val starterSpec = GlobalCarCatalog.allCars.minByOrNull { it.priceCore }
                ?: throw IllegalStateException("Catalog is empty.")
            val newCarRef = userRef.collection("garage").document()

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                if (currentBalance >= starterSpec.priceCore) {
                    throw IllegalStateException("You have enough core (§) to buy a car in the Dealership.")
                }

                tx.update(
                    userRef,
                    mapOf(
                        "activeCarId" to newCarRef.id,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val carPayload = mapOf(
                    "userId" to uid,
                    "carModelId" to starterSpec.id,
                    "purchasedPrice" to 0.0,
                    "odometerKm" to 0.0,
                    "transmissionMode" to starterSpec.defaultTransmission.name,
                    "ecuLevel" to 0L,
                    "forcedInductionLevel" to 0L,
                    "exhaustLevel" to 0L,
                    "transmissionLevel" to 0L,
                    "weightLevel" to 0L,
                    "tiresBrakesLevel" to 0L,
                    "engineHealthPct" to 35.0,
                    "gearboxHealthPct" to 100.0,
                    "bestZeroToHundredSec" to 0.0,
                    "bestQuarterMileSec" to 0.0,
                    "rentalPass" to false,
                    "rentalExpiresAtMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.set(newCarRef, carPayload)
            }.await()

            Result.success(newCarRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, garagePath)
            Result.failure(e)
        }
    }

    suspend fun settleAndReturnRental(
        userId: String,
        rentalCarId: String
    ): Result<Double> {
        val carPath = "users/$userId/garage/$rentalCarId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(rentalCarId.isNotBlank())

            val userRef = db.collection("users").document(uid)
            val carRef = userRef.collection("garage").document(rentalCarId)

            val chargedFee = db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val carSnap = tx.get(carRef)
                if (!carSnap.exists()) return@runTransaction 0.0
                if (carSnap.getBoolean("rentalPass") != true) {
                    throw IllegalStateException("Owned vehicles cannot be returned as rentals.")
                }

                val modelId = carSnap.getString("carModelId") ?: ""
                val engHealth = (carSnap.getDouble("engineHealthPct") ?: 100.0).toFloat()
                val gbxHealth = (carSnap.getDouble("gearboxHealthPct") ?: 100.0).toFloat()
                val spec = GlobalCarCatalog.findById(modelId)
                val tuned = TunedCarSpec(
                    base = spec,
                    owned = OwnedCar(
                        id = rentalCarId,
                        userId = uid,
                        carModelId = modelId,
                        engineHealthPct = engHealth.toDouble(),
                        gearboxHealthPct = gbxHealth.toDouble(),
                        rentalPass = true
                    )
                )
                val rawFee = tuned.rentalDamageSettlementCore(engHealth, gbxHealth)
                val currentBalance = userSnap.getDouble("coreBalance") ?: 0.0
                val feeCharged = minOf(currentBalance, rawFee).coerceAtLeast(0.0)

                val userUpdates = mutableMapOf<String, Any>(
                    "nextRentalAllowedAtMs" to (System.currentTimeMillis() + RENTAL_COOLDOWN_MS),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (feeCharged > 0.0) {
                    userUpdates["coreBalance"] = (currentBalance - feeCharged).coerceAtLeast(0.0)
                }
                if (userSnap.getString("activeCarId") == rentalCarId) {
                    userUpdates["activeCarId"] = ""
                }
                tx.update(userRef, userUpdates)
                tx.delete(carRef)
                feeCharged
            }.await()

            Result.success(chargedFee)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, carPath)
            Result.failure(e)
        }
    }
}
