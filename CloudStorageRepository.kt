package com.example.data.remote

import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.storage.StorageException
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.UploadTask
import com.google.firebase.storage.storage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.io.File

sealed interface CloudTransferEvent {
    data class Progress(
        val bytesTransferred: Long,
        val totalBytes: Long,
        val sessionUri: String?
    ) : CloudTransferEvent

    data class Completed(val cloudPath: String) : CloudTransferEvent

    data class Failed(
        val message: String,
        val isCloudBucketUnconfigured: Boolean
    ) : CloudTransferEvent
}

class CloudStorageRepository {
    private val storage by lazy { Firebase.storage }

    fun isBucketConfigured(): Boolean {
        val bucket = try {
            FirebaseApp.getInstance().options.storageBucket
        } catch (_: Exception) {
            null
        }
        return !bucket.isNullOrBlank()
    }

    fun getConfiguredBucketName(): String {
        return try {
            FirebaseApp.getInstance().options.storageBucket ?: "Not configured"
        } catch (_: Exception) {
            "Not configured"
        }
    }

    /**
     * Performs a real Firebase Storage resumable upload (`putFile` with optional `existingUploadUri`).
     * If Firebase Storage is not activated on the project (or Blaze plan / bucket is missing),
     * cleanly emits [CloudTransferEvent.Failed] with `isCloudBucketUnconfigured = true`.
     */
    fun uploadVideoResumable(
        userId: String,
        videoId: String,
        localFile: File,
        mimeType: String,
        existingSessionUri: String?
    ): Flow<CloudTransferEvent> = callbackFlow {
        if (!localFile.exists()) {
            trySend(CloudTransferEvent.Failed("Local video file is missing.", false))
            close()
            return@callbackFlow
        }
        if (!isBucketConfigured()) {
            trySend(
                CloudTransferEvent.Failed(
                    "Cloud Storage bucket is not configured in Firebase Console.",
                    isCloudBucketUnconfigured = true
                )
            )
            close()
            return@callbackFlow
        }

        val cloudPath = "users/$userId/videos/$videoId/${localFile.name}"
        val ref = storage.reference.child(cloudPath)
        val metadata = StorageMetadata.Builder()
            .setContentType(mimeType.ifBlank { "video/mp4" })
            .build()
        val fileUri = Uri.fromFile(localFile)
        val resumeUri = existingSessionUri?.let { runCatching { Uri.parse(it) }.getOrNull() }

        val task: UploadTask = if (resumeUri != null) {
            ref.putFile(fileUri, metadata, resumeUri)
        } else {
            ref.putFile(fileUri, metadata)
        }

        task.addOnProgressListener { snapshot ->
            val session = snapshot.uploadSessionUri?.toString()
            trySend(
                CloudTransferEvent.Progress(
                    bytesTransferred = snapshot.bytesTransferred,
                    totalBytes = snapshot.totalByteCount.coerceAtLeast(localFile.length()),
                    sessionUri = session
                )
            )
        }.addOnSuccessListener {
            trySend(CloudTransferEvent.Completed(cloudPath))
            close()
        }.addOnFailureListener { error ->
            if (error is CancellationException) {
                close(error)
                return@addOnFailureListener
            }
            val storageEx = error as? StorageException
            val unconfigured = storageEx != null && (
                storageEx.errorCode == StorageException.ERROR_BUCKET_NOT_FOUND ||
                    storageEx.errorCode == StorageException.ERROR_PROJECT_NOT_FOUND ||
                    storageEx.errorCode == StorageException.ERROR_NOT_AUTHORIZED ||
                    storageEx.httpResultCode == 404 ||
                    storageEx.httpResultCode == 403 ||
                    storageEx.httpResultCode == 412
                ) || (error.message?.contains("404", ignoreCase = true) == true) ||
                (error.message?.contains("bucket", ignoreCase = true) == true)

            Log.w(TAG, "Cloud upload failed (unconfigured=$unconfigured): ${error.message}")
            val userMsg = if (unconfigured) {
                "Firebase Storage is not activated on this Firebase project yet. Enable Storage (Blaze plan for 50 GB capacity) in Firebase Console to enable internet cloud sync."
            } else {
                error.localizedMessage ?: "Cloud upload interrupted. Tap Resume to continue."
            }
            trySend(CloudTransferEvent.Failed(userMsg, unconfigured))
            close()
        }

        awaitClose {
            if (task.isInProgress) {
                task.pause()
            }
        }
    }

    fun downloadVideoResumable(
        cloudPath: String,
        targetFile: File
    ): Flow<CloudTransferEvent> = callbackFlow {
        val ref = storage.reference.child(cloudPath)
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.part")
        val task = ref.getFile(tempFile)
        task.addOnProgressListener { snapshot ->
            trySend(
                CloudTransferEvent.Progress(
                    bytesTransferred = snapshot.bytesTransferred,
                    totalBytes = snapshot.totalByteCount,
                    sessionUri = null
                )
            )
        }.addOnSuccessListener {
            if (tempFile.exists()) {
                tempFile.renameTo(targetFile)
            }
            trySend(CloudTransferEvent.Completed(cloudPath))
            close()
        }.addOnFailureListener { error ->
            val storageEx = error as? StorageException
            val unconfigured = storageEx != null && (
                storageEx.errorCode == StorageException.ERROR_BUCKET_NOT_FOUND ||
                    storageEx.errorCode == StorageException.ERROR_NOT_AUTHORIZED ||
                    storageEx.httpResultCode == 404 ||
                    storageEx.httpResultCode == 403
                )
            trySend(
                CloudTransferEvent.Failed(
                    message = if (unconfigured) {
                        "Cloud Storage bucket is not activated or file is unavailable in cloud. Use Local Wi-Fi Transfer to copy directly from your other device."
                    } else {
                        error.localizedMessage ?: "Download interrupted."
                    },
                    isCloudBucketUnconfigured = unconfigured
                )
            )
            close()
        }

        awaitClose {
            if (task.isInProgress) {
                task.cancel()
            }
        }
    }

    suspend fun deleteCloudObject(cloudPath: String): Result<Unit> {
        return try {
            storage.reference.child(cloudPath).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Cloud delete skipped or failed for $cloudPath: ${e.message}")
            Result.failure(e)
        }
    }

    private companion object {
        const val TAG = "CloudStorageRepo"
    }
}
