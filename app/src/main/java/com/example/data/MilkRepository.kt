package com.example.data

import android.content.Context
import com.example.R
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MilkRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeMilkRecords(userId: String): Flow<List<MilkRecord>> = flow {
        val path = "users/$userId/milk_records"
        emitAll(
            userDoc(userId)
                .collection("milk_records")
                .orderBy("dateKey", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            MilkRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observePayments(userId: String): Flow<List<PaymentRecord>> = flow {
        val path = "users/$userId/payments"
        emitAll(
            userDoc(userId)
                .collection("payments")
                .orderBy("dateKey", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        doc.toObject(
                            PaymentRecord::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeSettings(userId: String): Flow<UserSettings> = flow {
        val path = "users/$userId/config/preferences"
        emitAll(
            userDoc(userId)
                .collection("config")
                .document("preferences")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserSettings::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: UserSettings()
                    } else {
                        UserSettings()
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeLatestRelease(userId: String): Flow<AppReleaseInfo?> = flow {
        val path = "app_config/release"
        emitAll(
            db.collection("app_config")
                .document("release")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(AppReleaseInfo::class.java)
                    } else {
                        null
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo?> {
        val docPath = "app_config/release"
        return try {
            requireUserId()
            val snapshot = db.collection("app_config").document("release").get().await()
            val info = if (snapshot.exists()) {
                snapshot.toObject(AppReleaseInfo::class.java)
            } else {
                null
            }
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveMilkRecord(
        userId: String,
        date: CalendarDate,
        rateMultiplier: Double,
        morningEntries: List<FatEntry>,
        eveningEntries: List<FatEntry>,
        existsRemotely: Boolean,
    ): Result<Unit> {
        val dateKey = date.toIsoKey()
        var docPath = "users/$userId/milk_records/$dateKey"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(rateMultiplier > 0.0 && rateMultiplier <= 100.0) {
                "Rate multiplier must be between 0 and 100."
            }

            val cleanMorning = morningEntries
                .filter { it.litre > 0.0 || it.fat > 0.0 }
                .take(20)
            val cleanEvening = eveningEntries
                .filter { it.litre > 0.0 || it.fat > 0.0 }
                .take(20)

            val docRef = userDoc(uid).collection("milk_records").document(dateKey)
            docPath = docRef.path

            if (cleanMorning.isEmpty() && cleanEvening.isEmpty()) {
                if (existsRemotely) {
                    docRef.delete().await()
                }
                return Result.success(Unit)
            }

            val morningLitres = round2(cleanMorning.sumOf { it.litre })
            val eveningLitres = round2(cleanEvening.sumOf { it.litre })
            val totalLitres = round2(morningLitres + eveningLitres)
            val morningAmount = round2(cleanMorning.sumOf { it.litre * it.fat * rateMultiplier })
            val eveningAmount = round2(cleanEvening.sumOf { it.litre * it.fat * rateMultiplier })
            val totalAmount = round2(morningAmount + eveningAmount)

            require(morningLitres in 0.0..10000.0 && eveningLitres in 0.0..10000.0) {
                "Litres value exceeds allowed limit."
            }

            if (existsRemotely) {
                val updatePayload = mapOf(
                    "rateMultiplier" to rateMultiplier,
                    "morningEntries" to cleanMorning.map { it.toFirestoreMap() },
                    "eveningEntries" to cleanEvening.map { it.toFirestoreMap() },
                    "morningLitres" to morningLitres,
                    "eveningLitres" to eveningLitres,
                    "totalLitres" to totalLitres,
                    "morningAmount" to morningAmount,
                    "eveningAmount" to eveningAmount,
                    "totalAmount" to totalAmount,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.update(updatePayload).await()
            } else {
                val createPayload = mapOf(
                    "dateKey" to dateKey,
                    "yearMonth" to date.toYearMonthKey(),
                    "rateMultiplier" to rateMultiplier,
                    "morningEntries" to cleanMorning.map { it.toFirestoreMap() },
                    "eveningEntries" to cleanEvening.map { it.toFirestoreMap() },
                    "morningLitres" to morningLitres,
                    "eveningLitres" to eveningLitres,
                    "totalLitres" to totalLitres,
                    "morningAmount" to morningAmount,
                    "eveningAmount" to eveningAmount,
                    "totalAmount" to totalAmount,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (existsRemotely) OperationType.UPDATE else OperationType.CREATE,
                docPath
            )
            Result.failure(e)
        }
    }

    suspend fun deleteMilkRecord(userId: String, dateKey: String): Result<Unit> {
        val docPath = "users/$userId/milk_records/$dateKey"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            require(dateKey.isNotBlank()) { "Date key must not be blank." }
            userDoc(uid).collection("milk_records").document(dateKey).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addPayment(
        userId: String,
        date: CalendarDate,
        amount: Double,
        mode: PaymentMode,
        note: String?,
    ): Result<Unit> {
        var docPath = "users/$userId/payments"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            val roundedAmount = round2(amount)
            require(roundedAmount > 0.0 && roundedAmount <= 10_000_000.0) {
                "Enter a valid amount greater than zero."
            }
            val trimmedNote = note?.trim()?.takeIf { it.isNotEmpty() }?.take(160)

            val docRef = userDoc(uid).collection("payments").document()
            docPath = docRef.path

            val payload = mutableMapOf<String, Any>(
                "dateKey" to date.toIsoKey(),
                "amount" to roundedAmount,
                "mode" to mode.label,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (trimmedNote != null) {
                payload["note"] = trimmedNote
            }
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePayment(userId: String, paymentId: String): Result<Unit> {
        val docPath = "users/$userId/payments/$paymentId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
            require(paymentId.isNotBlank()) { "Payment ID must not be blank." }
            userDoc(uid).collection("payments").document(paymentId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSettings(
        userId: String,
        rateMultiplier: Double,
        dairyName: String?,
        themeMode: ThemeMode,
        rateOverrides: List<DateRateOverride>,
    ): Result<Unit> {
        val docPath = "users/$userId/config/preferences"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
            require(rateMultiplier > 0.0 && rateMultiplier <= 100.0) {
                "Rate multiplier must be between 0.01 and 100."
            }
            val cleanedDairyName = dairyName?.trim()?.take(80)
            val cleanedOverrides = rateOverrides
                .filter { it.startDate.length == 10 && it.endDate.length == 10 && it.rate > 0.0 && it.rate <= 100.0 }
                .take(50)
                .map { it.toFirestoreMap() }

            val docRef = userDoc(uid).collection("config").document("preferences")
            val existingSnap = docRef.get().await()

            if (existingSnap.exists()) {
                val updateMap = mutableMapOf<String, Any>(
                    "rateMultiplier" to rateMultiplier,
                    "themeMode" to themeMode.name,
                    "rateOverrides" to cleanedOverrides,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (cleanedDairyName != null) {
                    updateMap["dairyName"] = cleanedDairyName
                }
                docRef.update(updateMap).await()
            } else {
                val createMap = mutableMapOf<String, Any>(
                    "rateMultiplier" to rateMultiplier,
                    "themeMode" to themeMode.name,
                    "rateOverrides" to cleanedOverrides,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (!cleanedDairyName.isNullOrEmpty()) {
                    createMap["dairyName"] = cleanedDairyName
                }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun logListenerErrorIfActive(
        error: Throwable,
        operationType: OperationType,
        path: String,
        userId: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
