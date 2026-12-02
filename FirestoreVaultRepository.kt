package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.CloudState
import com.example.data.model.UserVaultProfile
import com.example.data.model.VAULT_QUOTA_BYTES
import com.example.data.model.VaultDevice
import com.example.data.model.VideoItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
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

class FirestoreVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in before accessing the Vault.")
    }

    fun observeProfile(userId: String): Flow<UserVaultProfile?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val docRef = db.collection("users").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserVaultProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, docRef.path, uid)
                    throw error
                }
        )
    }

    fun observeVideos(userId: String): Flow<List<VideoItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val colRef = db.collection("users").document(uid).collection("videos")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VideoItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path, uid)
                    throw error
                }
        )
    }

    fun observeDevices(userId: String): Flow<List<VaultDevice>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val colRef = db.collection("users").document(uid).collection("devices")
        emitAll(
            colRef.snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VaultDevice::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path, uid)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        userId: String,
        email: String,
        displayName: String,
        usedStorageBytes: Long
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Authenticated user mismatch." }
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val safeEmail = email.trim().ifBlank { "$uid@vault.local" }.take(200)
            val safeName = displayName.trim().ifBlank { safeEmail.substringBefore("@") }.take(80)
            val clampedUsed = usedStorageBytes.coerceIn(0L, VAULT_QUOTA_BYTES)

            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to safeEmail,
                    "displayName" to safeName,
                    "quotaLimitBytes" to VAULT_QUOTA_BYTES,
                    "usedStorageBytes" to clampedUsed,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "email" to safeEmail,
                        "displayName" to safeName,
                        "usedStorageBytes" to clampedUsed,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUsedStorage(userId: String, usedStorageBytes: Long): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val clamped = usedStorageBytes.coerceIn(0L, VAULT_QUOTA_BYTES)
            db.collection("users").document(uid).update(
                mapOf(
                    "usedStorageBytes" to clamped,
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

    suspend fun upsertVideoMetadata(
        userId: String,
        videoId: String,
        title: String,
        originalFileName: String,
        mimeType: String,
        sizeBytes: Long,
        durationMs: Long,
        checksumSha256: String,
        cloudState: CloudState,
        cloudStoragePath: String?,
        thumbnailDataUri: String?,
        uploadedDeviceName: String
    ): Result<Unit> {
        val path = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(videoId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$"))) {
                "Invalid video ID format."
            }
            val safeTitle = title.trim().ifBlank { "Untitled Video" }.take(120)
            val safeFileName = originalFileName.trim().ifBlank { "video.mp4" }.take(180)
            val safeMime = mimeType.trim().ifBlank { "video/mp4" }.take(80)
            val safeDevice = uploadedDeviceName.trim().ifBlank { "Android Device" }.take(80)
            val safeSize = sizeBytes.coerceIn(0L, VAULT_QUOTA_BYTES)
            val safeDuration = durationMs.coerceAtLeast(0L)
            val safeChecksum = checksumSha256.take(128)
            val safeThumb = thumbnailDataUri?.take(100_000)
            val safeCloudPath = cloudStoragePath?.take(300)

            val docRef = db.collection("users").document(uid).collection("videos").document(videoId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "originalFileName" to safeFileName,
                    "mimeType" to safeMime,
                    "sizeBytes" to safeSize,
                    "durationMs" to safeDuration,
                    "checksumSha256" to safeChecksum,
                    "cloudState" to cloudState.name,
                    "cloudStoragePath" to safeCloudPath,
                    "thumbnailDataUri" to safeThumb,
                    "uploadedDeviceName" to safeDevice,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.set(payload).await()
            } else {
                val updatePayload = mapOf(
                    "cloudState" to cloudState.name,
                    "cloudStoragePath" to safeCloudPath,
                    "checksumSha256" to safeChecksum,
                    "sizeBytes" to safeSize,
                    "durationMs" to safeDuration,
                    "thumbnailDataUri" to safeThumb,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                docRef.update(updatePayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun renameVideo(userId: String, videoId: String, newTitle: String): Result<Unit> {
        val path = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val cleanTitle = newTitle.trim().take(120)
            require(cleanTitle.isNotEmpty()) { "Title cannot be empty" }
            db.collection("users").document(uid)
                .collection("videos").document(videoId)
                .update(
                    mapOf(
                        "title" to cleanTitle,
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

    suspend fun updateVideoCloudState(
        userId: String,
        videoId: String,
        cloudState: CloudState,
        cloudStoragePath: String?
    ): Result<Unit> {
        val path = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val updateMap = mapOf(
                "cloudState" to cloudState.name,
                "cloudStoragePath" to cloudStoragePath?.take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            db.collection("users").document(uid)
                .collection("videos").document(videoId)
                .update(updateMap)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVideo(userId: String, videoId: String): Result<Unit> {
        val path = "users/$userId/videos/$videoId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid)
                .collection("videos").document(videoId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncCurrentDevice(
        userId: String,
        deviceId: String,
        deviceName: String,
        offlineVideoCount: Int,
        offlineUsedBytes: Long
    ): Result<Unit> {
        val path = "users/$userId/devices/$deviceId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(deviceId.matches(Regex("^[a-zA-Z0-9_\\-]{1,128}$")))
            val safeName = deviceName.trim().ifBlank { "Android Device" }.take(80)
            val safeCount = offlineVideoCount.coerceAtLeast(0).toLong()
            val safeBytes = offlineUsedBytes.coerceIn(0L, VAULT_QUOTA_BYTES)
            val docRef = db.collection("users").document(uid).collection("devices").document(deviceId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceName" to safeName,
                        "platform" to "Android",
                        "offlineVideoCount" to safeCount,
                        "offlineUsedBytes" to safeBytes,
                        "lastSyncAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "deviceName" to safeName,
                        "offlineVideoCount" to safeCount,
                        "offlineUsedBytes" to safeBytes,
                        "lastSyncAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(error: Throwable, operationType: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
