package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

const val VAULT_QUOTA_BYTES: Long = 50L * 1024L * 1024L * 1024L // 50 GB (53,687,091,200 bytes)

enum class CloudState(val label: String) {
    LOCAL_ONLY("Local Only"),
    UPLOADING("Uploading"),
    CLOUD_SYNCED("Cloud Synced"),
    CLOUD_UNCONFIGURED("Cloud Setup Needed");

    companion object {
        fun fromRaw(raw: String?): CloudState {
            return entries.firstOrNull { it.name == raw } ?: LOCAL_ONLY
        }
    }
}

enum class TransferStatus {
    NONE,
    TRANSFERRING,
    PAUSED,
    COMPLETED,
    FAILED
}

@Keep
@IgnoreExtraProperties
data class UserVaultProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val quotaLimitBytes: Long = VAULT_QUOTA_BYTES,
    val usedStorageBytes: Long = 0L,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val originalFileName: String = "",
    val mimeType: String = "video/mp4",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val checksumSha256: String = "",
    val cloudState: String = CloudState.LOCAL_ONLY.name,
    val cloudStoragePath: String? = null,
    val thumbnailDataUri: String? = null,
    val uploadedDeviceName: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun parsedCloudState(): CloudState = CloudState.fromRaw(cloudState)
}

@Keep
@IgnoreExtraProperties
data class VaultDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val platform: String = "Android",
    val offlineVideoCount: Long = 0L,
    val offlineUsedBytes: Long = 0L,
    val lastSyncAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class VaultVideoUi(
    val id: String,
    val title: String,
    val originalFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val checksumSha256: String,
    val cloudState: CloudState,
    val cloudStoragePath: String?,
    val thumbnailDataUri: String?,
    val uploadedDeviceName: String,
    val uploadedEpochMs: Long,
    val offlineReady: Boolean,
    val localFilePath: String?,
    val localThumbnailPath: String?,
    val transferStatus: TransferStatus,
    val bytesTransferred: Long,
    val cloudBytesUploaded: Long
) {
    val transferProgress: Float
        get() = if (sizeBytes > 0L) (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val cloudUploadProgress: Float
        get() = if (sizeBytes > 0L) (cloudBytesUploaded.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class StorageSummary(
    val quotaLimitBytes: Long = VAULT_QUOTA_BYTES,
    val vaultUsedBytes: Long = 0L,
    val offlineUsedBytes: Long = 0L,
    val offlineVideoCount: Int = 0,
    val totalVideoCount: Int = 0,
    val deviceFreeBytes: Long = 0L
) {
    val remainingQuotaBytes: Long
        get() = (quotaLimitBytes - vaultUsedBytes).coerceAtLeast(0L)

    val usedFraction: Float
        get() = if (quotaLimitBytes > 0L) (vaultUsedBytes.toFloat() / quotaLimitBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
