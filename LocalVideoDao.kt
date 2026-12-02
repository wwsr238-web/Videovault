package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalVideoDao {
    @Query("SELECT * FROM local_videos WHERE ownerUserId = :userId ORDER BY addedAtEpochMs DESC")
    fun observeForUser(userId: String): Flow<List<LocalVideoEntity>>

    @Query("SELECT * FROM local_videos WHERE ownerUserId = :userId ORDER BY addedAtEpochMs DESC")
    suspend fun getAllForUserOnce(userId: String): List<LocalVideoEntity>

    @Query("SELECT * FROM local_videos WHERE videoId = :videoId LIMIT 1")
    suspend fun getById(videoId: String): LocalVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalVideoEntity)

    @Query("UPDATE local_videos SET title = :title WHERE videoId = :videoId")
    suspend fun updateTitle(videoId: String, title: String)

    @Query(
        "UPDATE local_videos SET cloudState = :cloudState, cloudStoragePath = :cloudPath, " +
            "cloudUploadSessionUri = :sessionUri, cloudBytesUploaded = :bytesUploaded WHERE videoId = :videoId"
    )
    suspend fun updateCloudState(
        videoId: String,
        cloudState: String,
        cloudPath: String?,
        sessionUri: String?,
        bytesUploaded: Long
    )

    @Query(
        "UPDATE local_videos SET transferStatus = :status, bytesTransferred = :bytesTransferred " +
            "WHERE videoId = :videoId"
    )
    suspend fun updateTransferProgress(videoId: String, status: String, bytesTransferred: Long)

    @Query("DELETE FROM local_videos WHERE videoId = :videoId")
    suspend fun deleteById(videoId: String)
}
