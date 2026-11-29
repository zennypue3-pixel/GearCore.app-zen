package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CarSpec
import com.example.model.OwnedCar
import com.example.model.TransmissionMode
import com.example.model.UpgradeCategory
import com.example.model.UserProfile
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

    suspend fun recordDriveEarnings(
        userId: String,
        ownedCarId: String,
        earnedCore: Double,
        distanceKmDelta: Double
    ): Result<Unit> {
        if (earnedCore <= 0.0 && distanceKmDelta <= 0.0) return Result.success(Unit)
        val userPath = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user mismatch." }
            require(ownedCarId.isNotBlank())
            val safeEarned = earnedCore.coerceIn(0.0, 50000.0)
            val safeDist = distanceKmDelta.coerceIn(0.0, 5000.0)

            val userRef = db.collection("users").document(uid)
            val carRef = userRef.collection("garage").document(ownedCarId)

            db.runBatch { batch ->
                batch.update(
                    userRef,
                    mapOf(
                        "coreBalance" to FieldValue.increment(safeEarned),
                        "totalDistanceKm" to FieldValue.increment(safeDist),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    carRef,
                    mapOf(
                        "odometerKm" to FieldValue.increment(safeDist),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, userPath)
            Result.failure(e)
        }
    }
}
