package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.CloudState
import com.example.data.model.TransferStatus

@Entity(tableName = "local_videos")
data class LocalVideoEntity(
    @PrimaryKey val videoId: String,
    val ownerUserId: String,
    val title: String,
    val originalFileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val checksumSha256: String,
    val localFilePath: String,
    val localThumbnailPath: String?,
    val cloudState: String = CloudState.LOCAL_ONLY.name,
    val cloudStoragePath: String? = null,
    val cloudUploadSessionUri: String? = null,
    val cloudBytesUploaded: Long = 0L,
    val transferStatus: String = TransferStatus.COMPLETED.name,
    val bytesTransferred: Long = 0L,
    val uploadedDeviceName: String = "",
    val addedAtEpochMs: Long = System.currentTimeMillis()
)
