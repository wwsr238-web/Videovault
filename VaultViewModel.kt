package com.example.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.LocalVideoDao
import com.example.data.local.LocalVideoEntity
import com.example.data.local.VaultPreferences
import com.example.data.model.CloudState
import com.example.data.model.StorageSummary
import com.example.data.model.TransferStatus
import com.example.data.model.UiState
import com.example.data.model.VAULT_QUOTA_BYTES
import com.example.data.model.VaultDevice
import com.example.data.model.VaultVideoUi
import com.example.data.model.VideoItem
import com.example.data.remote.CloudStorageRepository
import com.example.data.remote.CloudTransferEvent
import com.example.data.remote.FirestoreVaultRepository
import com.example.data.transfer.DiscoveredPeer
import com.example.data.transfer.LocalWifiTransferClient
import com.example.data.transfer.LocalWifiTransferServer
import com.example.data.transfer.RemotePeerVideo
import com.example.data.transfer.VideoFileManager
import com.example.data.transfer.WifiServerState
import com.example.ui.theme.ThemePreference
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class VaultDashboardState(
    val userEmail: String,
    val userDisplayName: String,
    val videos: List<VaultVideoUi>,
    val devices: List<VaultDevice>,
    val storage: StorageSummary,
    val isOnline: Boolean,
    val isCloudBucketConfigured: Boolean,
    val configuredBucketName: String,
    val deviceName: String,
    val transferPin: String,
    val wifiOnlyCloud: Boolean,
    val themePreference: ThemePreference
)

data class PeerBrowserState(
    val selectedHost: String = "",
    val selectedPort: String = "",
    val pin: String = "482910",
    val isConnecting: Boolean = false,
    val connectedPeerLabel: String? = null,
    val remoteVideos: List<RemotePeerVideo> = emptyList(),
    val errorMessage: String? = null
)

class VaultViewModel(
    appContext: Context,
    private val firestoreRepo: FirestoreVaultRepository,
    private val localDao: LocalVideoDao,
    private val fileManager: VideoFileManager,
    private val cloudStorageRepo: CloudStorageRepository,
    private val wifiServer: LocalWifiTransferServer,
    private val wifiClient: LocalWifiTransferClient,
    private val preferences: VaultPreferences,
    private val currentUserId: String,
    private val currentUserEmail: String,
    private val currentUserDisplayName: String
) : ViewModel() {

    private val connectivityContext = appContext.applicationContext
    private val activeTransferJobs = mutableMapOf<String, Job>()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _peerBrowser = MutableStateFlow(PeerBrowserState())
    val peerBrowser: StateFlow<PeerBrowserState> = _peerBrowser.asStateFlow()

    val wifiServerState: StateFlow<WifiServerState> = wifiServer.state
    val discoveredPeers: StateFlow<List<DiscoveredPeer>> = wifiClient.peers
    val isDiscoveringPeers: StateFlow<Boolean> = wifiClient.isDiscovering

    private val isOnlineFlow: Flow<Boolean> = callbackFlow {
        val cm = connectivityContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun checkOnline(): Boolean {
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }
        trySend(checkOnline())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(checkOnline())
            }

            override fun onLost(network: Network) {
                trySend(checkOnline())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }
        }
        runCatching { cm.registerDefaultNetworkCallback(callback) }
        awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }

    private val cloudVideosFlow: Flow<List<VideoItem>> = firestoreRepo.observeVideos(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Cloud videos stream fallback to offline cache", firestoreError ?: error)
            emit(emptyList())
        }

    private val devicesFlow: Flow<List<VaultDevice>> = firestoreRepo.observeDevices(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Devices stream fallback", firestoreError ?: error)
            emit(emptyList())
        }

    private val prefsBundleFlow = combine(
        preferences.themePreference,
        preferences.wifiOnlyCloud,
        preferences.deviceName,
        preferences.transferPin
    ) { theme, wifiOnly, deviceName, pin ->
        PrefsBundle(theme, wifiOnly, deviceName, pin)
    }

    val dashboardState: StateFlow<UiState<VaultDashboardState>> = combine(
        localDao.observeForUser(currentUserId),
        cloudVideosFlow,
        devicesFlow,
        isOnlineFlow,
        prefsBundleFlow
    ) { localList, cloudList, deviceList, online, prefs ->
        val merged = mergeVideos(localList, cloudList)
        val totalUsed = merged.sumOf { it.sizeBytes }
        val offlineList = merged.filter { it.offlineReady }
        val offlineUsed = offlineList.sumOf { it.sizeBytes }

        UiState.Success(
            VaultDashboardState(
                userEmail = currentUserEmail.ifBlank { "Signed-in account" },
                userDisplayName = currentUserDisplayName.ifBlank {
                    currentUserEmail.substringBefore("@").ifBlank { "Vault Owner" }
                },
                videos = merged,
                devices = deviceList.sortedByDescending { it.lastSyncAt?.toDate()?.time ?: 0L },
                storage = StorageSummary(
                    quotaLimitBytes = VAULT_QUOTA_BYTES,
                    vaultUsedBytes = totalUsed,
                    offlineUsedBytes = offlineUsed,
                    offlineVideoCount = offlineList.size,
                    totalVideoCount = merged.size,
                    deviceFreeBytes = fileManager.getAvailableDeviceBytes()
                ),
                isOnline = online,
                isCloudBucketConfigured = cloudStorageRepo.isBucketConfigured(),
                configuredBucketName = cloudStorageRepo.getConfiguredBucketName(),
                deviceName = prefs.deviceName,
                transferPin = prefs.transferPin,
                wifiOnlyCloud = prefs.wifiOnlyCloud,
                themePreference = prefs.themePreference
            )
        ) as UiState<VaultDashboardState>
    }
        .catch { error ->
            if (error is CancellationException) throw error
            emit(UiState.Error(error.localizedMessage ?: "Failed to load vault state"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    init {
        viewModelScope.launch {
            syncAccountAndDeviceSummary()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun importVideoFromUri(uri: Uri, attemptCloudUpload: Boolean) {
        viewModelScope.launch {
            val currentState = (dashboardState.value as? UiState.Success)?.data
            val remainingQuota = currentState?.storage?.remainingQuotaBytes ?: VAULT_QUOTA_BYTES
            val videoId = "vid_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val devName = preferences.deviceName.first()

            val placeholder = LocalVideoEntity(
                videoId = videoId,
                ownerUserId = currentUserId,
                title = "Importing video...",
                originalFileName = "importing.mp4",
                mimeType = "video/mp4",
                sizeBytes = 0L,
                durationMs = 0L,
                checksumSha256 = "",
                localFilePath = "",
                localThumbnailPath = null,
                cloudState = CloudState.LOCAL_ONLY.name,
                transferStatus = TransferStatus.TRANSFERRING.name,
                bytesTransferred = 0L,
                uploadedDeviceName = devName
            )
            localDao.upsert(placeholder)

            try {
                val imported = fileManager.importFromUri(
                    sourceUri = uri,
                    userId = currentUserId,
                    videoId = videoId
                ) { copied, total ->
                    viewModelScope.launch {
                        localDao.updateTransferProgress(
                            videoId = videoId,
                            status = TransferStatus.TRANSFERRING.name,
                            bytesTransferred = copied
                        )
                    }
                }

                if (imported.sizeBytes > remainingQuota) {
                    fileManager.deleteLocalFiles(imported.localFile.absolutePath, imported.localThumbnailPath)
                    localDao.deleteById(videoId)
                    _statusBanner.value = "50 GB vault quota exceeded. Free space before adding more videos."
                    return@launch
                }

                val entity = LocalVideoEntity(
                    videoId = imported.videoId,
                    ownerUserId = currentUserId,
                    title = imported.title,
                    originalFileName = imported.originalFileName,
                    mimeType = imported.mimeType,
                    sizeBytes = imported.sizeBytes,
                    durationMs = imported.durationMs,
                    checksumSha256 = imported.checksumSha256,
                    localFilePath = imported.localFile.absolutePath,
                    localThumbnailPath = imported.localThumbnailPath,
                    cloudState = CloudState.LOCAL_ONLY.name,
                    transferStatus = TransferStatus.COMPLETED.name,
                    bytesTransferred = imported.sizeBytes,
                    uploadedDeviceName = devName
                )
                localDao.upsert(entity)

                firestoreRepo.upsertVideoMetadata(
                    userId = currentUserId,
                    videoId = imported.videoId,
                    title = imported.title,
                    originalFileName = imported.originalFileName,
                    mimeType = imported.mimeType,
                    sizeBytes = imported.sizeBytes,
                    durationMs = imported.durationMs,
                    checksumSha256 = imported.checksumSha256,
                    cloudState = CloudState.LOCAL_ONLY,
                    cloudStoragePath = null,
                    thumbnailDataUri = imported.thumbnailDataUri,
                    uploadedDeviceName = devName
                )

                syncAccountAndDeviceSummary()

                if (attemptCloudUpload) {
                    startOrResumeCloudUpload(videoId)
                } else {
                    _statusBanner.value = "\"${imported.title}\" saved to Offline Vault."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                localDao.deleteById(videoId)
                _statusBanner.value = e.localizedMessage ?: "Failed to import video."
            }
        }
    }

    fun startOrResumeCloudUpload(videoId: String) {
        if (activeTransferJobs[videoId]?.isActive == true) return
        val job = viewModelScope.launch {
            val entity = localDao.getById(videoId) ?: return@launch
            val file = File(entity.localFilePath)
            if (!file.exists()) {
                _statusBanner.value = "Local file is missing on this device."
                return@launch
            }

            localDao.updateCloudState(
                videoId = videoId,
                cloudState = CloudState.UPLOADING.name,
                cloudPath = entity.cloudStoragePath,
                sessionUri = entity.cloudUploadSessionUri,
                bytesUploaded = entity.cloudBytesUploaded
            )

            cloudStorageRepo.uploadVideoResumable(
                userId = currentUserId,
                videoId = videoId,
                localFile = file,
                mimeType = entity.mimeType,
                existingSessionUri = entity.cloudUploadSessionUri
            ).collect { event ->
                when (event) {
                    is CloudTransferEvent.Progress -> {
                        localDao.updateCloudState(
                            videoId = videoId,
                            cloudState = CloudState.UPLOADING.name,
                            cloudPath = entity.cloudStoragePath,
                            sessionUri = event.sessionUri ?: entity.cloudUploadSessionUri,
                            bytesUploaded = event.bytesTransferred
                        )
                    }

                    is CloudTransferEvent.Completed -> {
                        localDao.updateCloudState(
                            videoId = videoId,
                            cloudState = CloudState.CLOUD_SYNCED.name,
                            cloudPath = event.cloudPath,
                            sessionUri = null,
                            bytesUploaded = file.length()
                        )
                        firestoreRepo.updateVideoCloudState(
                            userId = currentUserId,
                            videoId = videoId,
                            cloudState = CloudState.CLOUD_SYNCED,
                            cloudStoragePath = event.cloudPath
                        )
                        _statusBanner.value = "\"${entity.title}\" synced to Cloud Vault."
                    }

                    is CloudTransferEvent.Failed -> {
                        val nextState = if (event.isCloudBucketUnconfigured) {
                            CloudState.CLOUD_UNCONFIGURED
                        } else {
                            CloudState.LOCAL_ONLY
                        }
                        val latest = localDao.getById(videoId)
                        localDao.updateCloudState(
                            videoId = videoId,
                            cloudState = nextState.name,
                            cloudPath = latest?.cloudStoragePath,
                            sessionUri = latest?.cloudUploadSessionUri,
                            bytesUploaded = latest?.cloudBytesUploaded ?: 0L
                        )
                        firestoreRepo.updateVideoCloudState(
                            userId = currentUserId,
                            videoId = videoId,
                            cloudState = nextState,
                            cloudStoragePath = null
                        )
                        _statusBanner.value = event.message
                    }
                }
            }
        }
        activeTransferJobs[videoId] = job
    }

    fun pauseCloudUpload(videoId: String) {
        activeTransferJobs[videoId]?.cancel()
        activeTransferJobs.remove(videoId)
        viewModelScope.launch {
            val entity = localDao.getById(videoId) ?: return@launch
            localDao.updateCloudState(
                videoId = videoId,
                cloudState = CloudState.LOCAL_ONLY.name,
                cloudPath = entity.cloudStoragePath,
                sessionUri = entity.cloudUploadSessionUri,
                bytesUploaded = entity.cloudBytesUploaded
            )
            _statusBanner.value = "Cloud upload paused. Session saved for resume."
        }
    }

    fun downloadFromCloud(video: VaultVideoUi) {
        val cloudPath = video.cloudStoragePath
        if (cloudPath.isNullOrBlank()) {
            _statusBanner.value = "This video is stored on another device only. Use Local Wi-Fi Transfer to copy it directly without internet."
            return
        }
        if (activeTransferJobs[video.id]?.isActive == true) return
        val job = viewModelScope.launch {
            val ext = video.originalFileName.substringAfterLast('.', "mp4").lowercase().ifBlank { "mp4" }
            val targetFile = fileManager.getSafeVideoFile(currentUserId, video.id, ext)
            val placeholder = LocalVideoEntity(
                videoId = video.id,
                ownerUserId = currentUserId,
                title = video.title,
                originalFileName = video.originalFileName,
                mimeType = video.mimeType,
                sizeBytes = video.sizeBytes,
                durationMs = video.durationMs,
                checksumSha256 = video.checksumSha256,
                localFilePath = targetFile.absolutePath,
                localThumbnailPath = null,
                cloudState = video.cloudState.name,
                cloudStoragePath = cloudPath,
                transferStatus = TransferStatus.TRANSFERRING.name,
                bytesTransferred = 0L,
                uploadedDeviceName = video.uploadedDeviceName,
                addedAtEpochMs = video.uploadedEpochMs
            )
            localDao.upsert(placeholder)

            cloudStorageRepo.downloadVideoResumable(cloudPath, targetFile).collect { event ->
                when (event) {
                    is CloudTransferEvent.Progress -> {
                        localDao.updateTransferProgress(
                            videoId = video.id,
                            status = TransferStatus.TRANSFERRING.name,
                            bytesTransferred = event.bytesTransferred
                        )
                    }

                    is CloudTransferEvent.Completed -> {
                        val (dur, thumbPath, _) = fileManager.finalizeTransferredFile(
                            targetFile,
                            currentUserId,
                            video.id
                        )
                        localDao.upsert(
                            placeholder.copy(
                                durationMs = if (dur > 0) dur else placeholder.durationMs,
                                localThumbnailPath = thumbPath,
                                transferStatus = TransferStatus.COMPLETED.name,
                                bytesTransferred = targetFile.length()
                            )
                        )
                        syncAccountAndDeviceSummary()
                        _statusBanner.value = "\"${video.title}\" is ready for offline playback."
                    }

                    is CloudTransferEvent.Failed -> {
                        localDao.updateTransferProgress(
                            videoId = video.id,
                            status = TransferStatus.FAILED.name,
                            bytesTransferred = 0L
                        )
                        _statusBanner.value = event.message
                    }
                }
            }
        }
        activeTransferJobs[video.id] = job
    }

    fun renameVideo(videoId: String, newTitle: String) {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) {
            _statusBanner.value = "Video title cannot be empty."
            return
        }
        viewModelScope.launch {
            localDao.updateTitle(videoId, clean)
            val res = firestoreRepo.renameVideo(currentUserId, videoId, clean)
            if (res.isFailure) {
                _statusBanner.value = "Renamed locally; cloud sync will retry when online."
            } else {
                _statusBanner.value = "Renamed to \"$clean\"."
            }
        }
    }

    fun deleteVideo(video: VaultVideoUi) {
        activeTransferJobs[video.id]?.cancel()
        activeTransferJobs.remove(video.id)
        viewModelScope.launch {
            fileManager.deleteLocalFiles(video.localFilePath, video.localThumbnailPath)
            localDao.deleteById(video.id)
            video.cloudStoragePath?.let { cloudStorageRepo.deleteCloudObject(it) }
            firestoreRepo.deleteVideo(currentUserId, video.id)
            syncAccountAndDeviceSummary()
            _statusBanner.value = "Deleted \"${video.title}\" from vault."
        }
    }

    fun exportOfflineBackup(video: VaultVideoUi, destUri: Uri) {
        val path = video.localFilePath ?: return
        val file = File(path)
        viewModelScope.launch {
            try {
                fileManager.exportVideoBackup(file, destUri) { _, _ -> }
                _statusBanner.value = "Exported offline backup for \"${video.title}\"."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusBanner.value = e.localizedMessage ?: "Backup export failed."
            }
        }
    }

    // --- Local Wi-Fi Transfer ---
    fun startWifiSendServer() {
        viewModelScope.launch {
            val devName = preferences.deviceName.first()
            val pin = preferences.transferPin.first()
            wifiServer.start(viewModelScope, currentUserId, devName, pin)
        }
    }

    fun stopWifiSendServer() {
        wifiServer.stop()
    }

    fun startPeerDiscovery() {
        wifiClient.startDiscovery()
    }

    fun stopPeerDiscovery() {
        wifiClient.stopDiscovery()
    }

    fun updatePeerInput(host: String, port: String, pin: String) {
        _peerBrowser.value = _peerBrowser.value.copy(
            selectedHost = host,
            selectedPort = port,
            pin = pin.filter { it.isDigit() }.take(6),
            errorMessage = null
        )
    }

    fun connectToPeer(hostIp: String, port: Int, pin: String, peerLabel: String) {
        viewModelScope.launch {
            _peerBrowser.value = _peerBrowser.value.copy(
                selectedHost = hostIp,
                selectedPort = port.toString(),
                pin = pin,
                isConnecting = true,
                errorMessage = null
            )
            val result = wifiClient.fetchManifest(hostIp, port, pin)
            result.fold(
                onSuccess = { list ->
                    _peerBrowser.value = _peerBrowser.value.copy(
                        isConnecting = false,
                        connectedPeerLabel = peerLabel,
                        remoteVideos = list,
                        errorMessage = null
                    )
                },
                onFailure = { err ->
                    _peerBrowser.value = _peerBrowser.value.copy(
                        isConnecting = false,
                        errorMessage = err.localizedMessage ?: "Failed to connect to peer"
                    )
                }
            )
        }
    }

    fun receiveVideoFromPeer(remoteVideo: RemotePeerVideo) {
        val state = _peerBrowser.value
        val host = state.selectedHost.trim()
        val port = state.selectedPort.toIntOrNull() ?: return
        val pin = state.pin.trim()
        if (activeTransferJobs[remoteVideo.videoId]?.isActive == true) return

        val job = viewModelScope.launch {
            val ext = remoteVideo.originalFileName.substringAfterLast('.', "mp4").lowercase().ifBlank { "mp4" }
            val targetFile = fileManager.getSafeVideoFile(currentUserId, remoteVideo.videoId, ext)
            val partFile = fileManager.getSafePartFile(targetFile)
            val devName = preferences.deviceName.first()

            val existing = localDao.getById(remoteVideo.videoId)
            val baseEntity = existing ?: LocalVideoEntity(
                videoId = remoteVideo.videoId,
                ownerUserId = currentUserId,
                title = remoteVideo.title,
                originalFileName = remoteVideo.originalFileName,
                mimeType = remoteVideo.mimeType,
                sizeBytes = remoteVideo.sizeBytes,
                durationMs = remoteVideo.durationMs,
                checksumSha256 = remoteVideo.checksumSha256,
                localFilePath = targetFile.absolutePath,
                localThumbnailPath = null,
                cloudState = CloudState.LOCAL_ONLY.name,
                transferStatus = TransferStatus.TRANSFERRING.name,
                bytesTransferred = if (partFile.exists()) partFile.length() else 0L,
                uploadedDeviceName = state.connectedPeerLabel ?: "Nearby Device"
            )
            localDao.upsert(
                baseEntity.copy(
                    transferStatus = TransferStatus.TRANSFERRING.name,
                    localFilePath = targetFile.absolutePath
                )
            )

            val res = wifiClient.downloadVideoResumable(
                hostIp = host,
                port = port,
                pin = pin,
                videoId = remoteVideo.videoId,
                targetFile = targetFile,
                partFile = partFile,
                expectedSize = remoteVideo.sizeBytes
            ) { downloaded, _ ->
                viewModelScope.launch {
                    localDao.updateTransferProgress(
                        videoId = remoteVideo.videoId,
                        status = TransferStatus.TRANSFERRING.name,
                        bytesTransferred = downloaded
                    )
                }
            }

            res.fold(
                onSuccess = { finishedFile ->
                    val actualHash = fileManager.computeSha256(finishedFile)
                    if (remoteVideo.checksumSha256.isNotBlank() && actualHash != remoteVideo.checksumSha256) {
                        localDao.updateTransferProgress(
                            videoId = remoteVideo.videoId,
                            status = TransferStatus.FAILED.name,
                            bytesTransferred = 0L
                        )
                        finishedFile.delete()
                        _statusBanner.value = "Checksum mismatch for \"${remoteVideo.title}\". Please retry transfer."
                        return@fold
                    }

                    val (dur, thumbPath, thumbDataUri) = fileManager.finalizeTransferredFile(
                        finishedFile,
                        currentUserId,
                        remoteVideo.videoId
                    )
                    localDao.upsert(
                        baseEntity.copy(
                            durationMs = if (dur > 0) dur else remoteVideo.durationMs,
                            localFilePath = finishedFile.absolutePath,
                            localThumbnailPath = thumbPath,
                            transferStatus = TransferStatus.COMPLETED.name,
                            bytesTransferred = finishedFile.length()
                        )
                    )
                    firestoreRepo.upsertVideoMetadata(
                        userId = currentUserId,
                        videoId = remoteVideo.videoId,
                        title = remoteVideo.title,
                        originalFileName = remoteVideo.originalFileName,
                        mimeType = remoteVideo.mimeType,
                        sizeBytes = finishedFile.length(),
                        durationMs = if (dur > 0) dur else remoteVideo.durationMs,
                        checksumSha256 = actualHash,
                        cloudState = CloudState.LOCAL_ONLY,
                        cloudStoragePath = null,
                        thumbnailDataUri = thumbDataUri,
                        uploadedDeviceName = devName
                    )
                    syncAccountAndDeviceSummary()
                    _statusBanner.value = "\"${remoteVideo.title}\" transferred over Wi-Fi and ready offline!"
                },
                onFailure = { err ->
                    val status = if (err is CancellationException) TransferStatus.PAUSED else TransferStatus.FAILED
                    val currentPartLen = if (partFile.exists()) partFile.length() else 0L
                    localDao.updateTransferProgress(
                        videoId = remoteVideo.videoId,
                        status = status.name,
                        bytesTransferred = currentPartLen
                    )
                    if (err !is CancellationException) {
                        _statusBanner.value = err.localizedMessage ?: "Wi-Fi transfer interrupted. Tap Resume to continue."
                    }
                }
            )
        }
        activeTransferJobs[remoteVideo.videoId] = job
    }

    fun pausePeerTransfer(videoId: String) {
        activeTransferJobs[videoId]?.cancel()
        activeTransferJobs.remove(videoId)
        viewModelScope.launch {
            val existing = localDao.getById(videoId) ?: return@launch
            val partLen = File("${existing.localFilePath}.part").let { if (it.exists()) it.length() else existing.bytesTransferred }
            localDao.updateTransferProgress(videoId, TransferStatus.PAUSED.name, partLen)
            _statusBanner.value = "Transfer paused at ${com.example.util.formatBytes(partLen)} — resume anytime."
        }
    }

    fun setThemePreference(pref: ThemePreference) {
        viewModelScope.launch { preferences.setThemePreference(pref) }
    }

    fun setWifiOnlyCloud(enabled: Boolean) {
        viewModelScope.launch { preferences.setWifiOnlyCloud(enabled) }
    }

    fun setDeviceName(name: String) {
        viewModelScope.launch {
            preferences.setDeviceName(name)
            syncAccountAndDeviceSummary()
        }
    }

    fun setTransferPin(pin: String) {
        viewModelScope.launch { preferences.setTransferPin(pin) }
    }

    private suspend fun syncAccountAndDeviceSummary() {
        val localList = localDao.getAllForUserOnce(currentUserId)
        val offlineReady = localList.filter {
            it.localFilePath.isNotBlank() && File(it.localFilePath).exists()
        }
        val offlineBytes = offlineReady.sumOf { File(it.localFilePath).length() }
        val deviceId = preferences.getOrCreateDeviceId()
        val devName = preferences.deviceName.first()

        firestoreRepo.ensureUserProfile(
            userId = currentUserId,
            email = currentUserEmail,
            displayName = currentUserDisplayName,
            usedStorageBytes = offlineBytes
        )
        firestoreRepo.syncCurrentDevice(
            userId = currentUserId,
            deviceId = deviceId,
            deviceName = devName,
            offlineVideoCount = offlineReady.size,
            offlineUsedBytes = offlineBytes
        )
    }

    private fun mergeVideos(
        localList: List<LocalVideoEntity>,
        cloudList: List<VideoItem>
    ): List<VaultVideoUi> {
        val localById = localList.associateBy { it.videoId }
        val cloudById = cloudList.associateBy { it.id }
        val allIds = (localById.keys + cloudById.keys).distinct()

        return allIds.mapNotNull { id ->
            val local = localById[id]
            val cloud = cloudById[id]
            if (local == null && cloud == null) return@mapNotNull null

            val localFile = local?.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
            val isOfflineReady = localFile?.exists() == true &&
                local.transferStatus == TransferStatus.COMPLETED.name

            val transferStatus = TransferStatus.entries.firstOrNull {
                it.name == local?.transferStatus
            } ?: TransferStatus.NONE

            val resolvedCloudState = when {
                local != null && local.cloudState == CloudState.UPLOADING.name -> CloudState.UPLOADING
                cloud != null -> cloud.parsedCloudState()
                else -> CloudState.fromRaw(local?.cloudState)
            }

            val resolvedSize = when {
                isOfflineReady -> localFile!!.length()
                (local?.sizeBytes ?: 0L) > 0L -> local!!.sizeBytes
                else -> cloud?.sizeBytes ?: 0L
            }

            VaultVideoUi(
                id = id,
                title = cloud?.title?.takeIf { it.isNotBlank() } ?: local?.title ?: "Untitled Video",
                originalFileName = cloud?.originalFileName?.takeIf { it.isNotBlank() }
                    ?: local?.originalFileName ?: "video.mp4",
                mimeType = cloud?.mimeType?.takeIf { it.isNotBlank() } ?: local?.mimeType ?: "video/mp4",
                sizeBytes = resolvedSize,
                durationMs = local?.durationMs?.takeIf { it > 0L } ?: cloud?.durationMs ?: 0L,
                checksumSha256 = local?.checksumSha256?.takeIf { it.isNotBlank() }
                    ?: cloud?.checksumSha256 ?: "",
                cloudState = resolvedCloudState,
                cloudStoragePath = cloud?.cloudStoragePath ?: local?.cloudStoragePath,
                thumbnailDataUri = cloud?.thumbnailDataUri,
                uploadedDeviceName = cloud?.uploadedDeviceName?.takeIf { it.isNotBlank() }
                    ?: local?.uploadedDeviceName ?: "Android",
                uploadedEpochMs = cloud?.createdAt?.toDate()?.time
                    ?: local?.addedAtEpochMs ?: System.currentTimeMillis(),
                offlineReady = isOfflineReady,
                localFilePath = if (isOfflineReady) localFile!!.absolutePath else local?.localFilePath,
                localThumbnailPath = local?.localThumbnailPath?.takeIf { File(it).exists() },
                transferStatus = transferStatus,
                bytesTransferred = local?.bytesTransferred ?: 0L,
                cloudBytesUploaded = local?.cloudBytesUploaded ?: 0L
            )
        }.sortedByDescending { it.uploadedEpochMs }
    }

    override fun onCleared() {
        super.onCleared()
        wifiServer.stop()
        wifiClient.stopDiscovery()
    }

    private data class PrefsBundle(
        val themePreference: ThemePreference,
        val wifiOnlyCloud: Boolean,
        val deviceName: String,
        val transferPin: String
    )

    private companion object {
        const val TAG = "VaultVM"
    }
}
