package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CloudState
import com.example.data.model.TransferStatus
import com.example.data.model.VaultVideoUi
import com.example.data.transfer.DiscoveredPeer
import com.example.data.transfer.RemotePeerVideo
import com.example.data.transfer.WifiServerState
import com.example.ui.PeerBrowserState
import com.example.ui.VaultDashboardState
import com.example.ui.components.VideoLibraryCard
import com.example.util.formatBytes
import com.example.util.formatDurationMs

@Composable
fun OfflineVideosScreen(
    state: VaultDashboardState,
    onNavigateToUpload: () -> Unit,
    onImportBackupUri: (Uri) -> Unit,
    onPlayVideo: (VaultVideoUi) -> Unit,
    onRenameVideo: (VaultVideoUi) -> Unit,
    onDeleteVideo: (VaultVideoUi) -> Unit,
    onUploadToCloud: (VaultVideoUi) -> Unit,
    onPauseCloudUpload: (VaultVideoUi) -> Unit,
    onExportBackup: (VaultVideoUi) -> Unit
) {
    val offlineVideos = remember(state.videos) {
        state.videos.filter { it.offlineReady }
    }

    val backupImporterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(onImportBackupUri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = MaterialTheme.shapes.large
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.OfflinePin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Offline Playback Guarantee",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            "${offlineVideos.size} videos (${formatBytes(state.storage.offlineUsedBytes)}) are stored inside your device vault. They survive app close and phone restart with zero internet or subscription required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = MaterialTheme.shapes.large
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_wifi_transfer_1796232463217),
                        contentDescription = "Local Wi-Fi transfer illustration",
                        modifier = Modifier
                            .size(72.dp)
                            .clip(MaterialTheme.shapes.medium),
                        contentScale = ContentScale.Crop
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Need videos on a new phone without internet?",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Transfer directly over Local Wi-Fi / Hotspot or import a physical backup file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onNavigateToUpload,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("offline_wifi_transfer_button")
                            ) {
                                Icon(Icons.Default.Wifi, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Wi-Fi Sync")
                            }
                            OutlinedButton(
                                onClick = {
                                    backupImporterLauncher.launch(arrayOf("video/*"))
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("offline_import_backup_button")
                            ) {
                                Icon(Icons.Default.FolderOpen, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import")
                            }
                        }
                    }
                }
            }
        }

        if (offlineVideos.isEmpty()) {
            item {
                EmptyVaultCard(
                    title = "No Offline Videos Saved Here Yet",
                    body = "Import videos from this device, download synced videos from Cloud, or receive them directly from your other phone over Local Wi-Fi.",
                    actionLabel = "Add or Transfer Videos",
                    onAction = onNavigateToUpload
                )
            }
        } else {
            items(offlineVideos, key = { it.id }) { video ->
                VideoLibraryCard(
                    video = video,
                    onPlay = { onPlayVideo(video) },
                    onRename = { onRenameVideo(video) },
                    onDelete = { onDeleteVideo(video) },
                    onUploadToCloud = { onUploadToCloud(video) },
                    onPauseCloudUpload = { onPauseCloudUpload(video) },
                    onDownloadFromCloud = {},
                    onExportBackup = { onExportBackup(video) }
                )
            }
        }
    }
}

@Composable
fun UploadAndTransferScreen(
    state: VaultDashboardState,
    wifiServerState: WifiServerState,
    discoveredPeers: List<DiscoveredPeer>,
    isDiscoveringPeers: Boolean,
    peerBrowser: PeerBrowserState,
    onImportVideoUri: (Uri, Boolean) -> Unit,
    onStartWifiServer: () -> Unit,
    onStopWifiServer: () -> Unit,
    onStartPeerDiscovery: () -> Unit,
    onStopPeerDiscovery: () -> Unit,
    onUpdatePeerInput: (String, String, String) -> Unit,
    onConnectToPeer: (String, Int, String, String) -> Unit,
    onReceiveFromPeer: (RemotePeerVideo) -> Unit,
    onPausePeerTransfer: (String) -> Unit,
    onResumeCloudUpload: (String) -> Unit,
    onPauseCloudUpload: (String) -> Unit
) {
    var uploadToCloudAfterImport by remember { mutableStateOf(state.isCloudBucketConfigured) }
    var wifiModeTab by remember { mutableIntStateOf(0) } // 0 = Send, 1 = Receive

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onImportVideoUri(it, uploadToCloudAfterImport) }
    }

    val anyFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onImportVideoUri(it, uploadToCloudAfterImport) }
    }

    val activeTransfers = remember(state.videos) {
        state.videos.filter {
            it.transferStatus == TransferStatus.TRANSFERRING ||
                it.transferStatus == TransferStatus.PAUSED ||
                it.transferStatus == TransferStatus.FAILED ||
                it.cloudState == CloudState.UPLOADING
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Add / Upload Video Card
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Upload Any Video to Vault", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "Import any video format (MP4, MKV, MOV, WEBM, AVI) into your personal vault once. Large files stream safely in chunks with resume support.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Also upload to Cloud after import", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (state.isCloudBucketConfigured) {
                                    "Resumable upload to Firebase Storage (50 GB limit)"
                                } else {
                                    "Saves offline & attempts cloud sync (enable Firebase Storage in Console for internet sync)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uploadToCloudAfterImport,
                            onCheckedChange = { uploadToCloudAfterImport = it },
                            modifier = Modifier.testTag("toggle_cloud_upload_on_import")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("pick_gallery_video_button")
                        ) {
                            Icon(Icons.Default.CloudUpload, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Gallery Video")
                        }

                        OutlinedButton(
                            onClick = {
                                anyFilePickerLauncher.launch(arrayOf("video/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("pick_any_video_file_button")
                        ) {
                            Icon(Icons.Default.VideoFile, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Any Video File")
                        }
                    }
                }
            }
        }

        // 2. Active & Interrupted Transfers
        if (activeTransfers.isNotEmpty()) {
            item {
                Text("Active & Interrupted Transfers", style = MaterialTheme.typography.titleMedium)
            }
            items(activeTransfers, key = { "tr_${it.id}" }) { video ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(video.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(
                                text = when {
                                    video.cloudState == CloudState.UPLOADING -> "Cloud Uploading"
                                    video.transferStatus == TransferStatus.TRANSFERRING -> "Transferring"
                                    video.transferStatus == TransferStatus.PAUSED -> "Paused"
                                    else -> "Interrupted"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        val progress = if (video.cloudState == CloudState.UPLOADING) {
                            video.cloudUploadProgress
                        } else {
                            video.transferProgress
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val bytesText = if (video.cloudState == CloudState.UPLOADING) {
                                "${formatBytes(video.cloudBytesUploaded)} / ${formatBytes(video.sizeBytes)}"
                            } else {
                                "${formatBytes(video.bytesTransferred)} / ${formatBytes(video.sizeBytes)}"
                            }
                            Text(bytesText, style = MaterialTheme.typography.labelSmall)

                            if (video.cloudState == CloudState.UPLOADING) {
                                OutlinedButton(onClick = { onPauseCloudUpload(video.id) }) {
                                    Icon(Icons.Default.Pause, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pause")
                                }
                            } else if (video.transferStatus == TransferStatus.TRANSFERRING) {
                                OutlinedButton(onClick = { onPausePeerTransfer(video.id) }) {
                                    Icon(Icons.Default.Pause, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Pause")
                                }
                            } else if (video.transferStatus == TransferStatus.PAUSED || video.transferStatus == TransferStatus.FAILED) {
                                val matchingPeer = peerBrowser.remoteVideos.firstOrNull { it.videoId == video.id }
                                if (matchingPeer != null) {
                                    Button(onClick = { onReceiveFromPeer(matchingPeer) }) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Resume")
                                    }
                                } else {
                                    Button(onClick = { onResumeCloudUpload(video.id) }) {
                                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Retry Cloud")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Local Wi-Fi Device-to-Device Transfer (Zero Internet!)
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiTethering,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text("Local Wi-Fi Device Transfer", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Works with ZERO internet on the same Wi-Fi or phone hotspot",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = wifiModeTab == 0,
                            onClick = { wifiModeTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.testTag("wifi_mode_send")
                        ) {
                            Text("Send from This Device")
                        }
                        SegmentedButton(
                            selected = wifiModeTab == 1,
                            onClick = { wifiModeTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.testTag("wifi_mode_receive")
                        ) {
                            Text("Receive on This Device")
                        }
                    }

                    if (wifiModeTab == 0) {
                        // SEND MODE
                        if (wifiServerState.isRunning) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Local Vault Server Active",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        "IP Address: ${wifiServerState.hostIp}   •   Port: ${wifiServerState.port}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        "6-Digit Pairing PIN: ${wifiServerState.pin}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "On your other phone, open Upload -> Receive on This Device and tap this device or enter IP, Port & PIN. Active streams: ${wifiServerState.activeTransfers}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onStopWifiServer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("stop_wifi_server_button")
                            ) {
                                Text("Stop Local Wi-Fi Sharing")
                            }
                        } else {
                            Text(
                                "Start a secure local Wi-Fi server (${state.storage.offlineVideoCount} offline videos ready to share). PIN required: ${state.transferPin}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onStartWifiServer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("start_wifi_server_button")
                            ) {
                                Icon(Icons.Default.WifiTethering, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Start Local Wi-Fi Server")
                            }
                        }
                    } else {
                        // RECEIVE MODE
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (isDiscoveringPeers) onStopPeerDiscovery() else onStartPeerDiscovery()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("discover_peers_button")
                            ) {
                                Icon(Icons.Default.Radar, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isDiscoveringPeers) "Scanning..." else "Scan Nearby")
                            }
                        }

                        if (discoveredPeers.isNotEmpty()) {
                            Text("Discovered Nearby Devices", style = MaterialTheme.typography.titleSmall)
                            discoveredPeers.forEach { peer ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(peer.serviceName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${peer.hostIp}:${peer.port}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                onConnectToPeer(
                                                    peer.hostIp,
                                                    peer.port,
                                                    peerBrowser.pin,
                                                    peer.serviceName
                                                )
                                            }
                                        ) {
                                            Text("Connect")
                                        }
                                    }
                                }
                            }
                        }

                        Text("Or Connect Manually via IP & PIN", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = peerBrowser.selectedHost,
                                onValueChange = { onUpdatePeerInput(it, peerBrowser.selectedPort, peerBrowser.pin) },
                                label = { Text("Sender IP") },
                                placeholder = { Text("192.168.1.42") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1.4f)
                                    .testTag("peer_host_input")
                            )
                            OutlinedTextField(
                                value = peerBrowser.selectedPort,
                                onValueChange = { onUpdatePeerInput(peerBrowser.selectedHost, it.filter { c -> c.isDigit() }, peerBrowser.pin) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(0.8f)
                                    .testTag("peer_port_input")
                            )
                        }
                        OutlinedTextField(
                            value = peerBrowser.pin,
                            onValueChange = { onUpdatePeerInput(peerBrowser.selectedHost, peerBrowser.selectedPort, it) },
                            label = { Text("6-Digit Pairing PIN") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("peer_pin_input")
                        )

                        Button(
                            onClick = {
                                val p = peerBrowser.selectedPort.toIntOrNull() ?: 0
                                onConnectToPeer(
                                    peerBrowser.selectedHost,
                                    p,
                                    peerBrowser.pin,
                                    peerBrowser.selectedHost
                                )
                            },
                            enabled = !peerBrowser.isConnecting &&
                                peerBrowser.selectedHost.isNotBlank() &&
                                peerBrowser.selectedPort.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connect_peer_button")
                        ) {
                            if (peerBrowser.isConnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Connecting...")
                            } else {
                                Text("Browse Sender Videos")
                            }
                        }

                        peerBrowser.errorMessage?.let { err ->
                            Text(
                                err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (peerBrowser.remoteVideos.isNotEmpty()) {
                            Text(
                                "Available on ${peerBrowser.connectedPeerLabel ?: "Sender"}",
                                style = MaterialTheme.typography.titleSmall
                            )
                            peerBrowser.remoteVideos.forEach { remote ->
                                val localCopy = state.videos.firstOrNull { it.id == remote.videoId }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(remote.title, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${formatBytes(remote.sizeBytes)} • ${formatDurationMs(remote.durationMs)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        when {
                                            localCopy?.offlineReady == true -> {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(50)
                                                ) {
                                                    Text(
                                                        "Saved",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }

                                            localCopy?.transferStatus == TransferStatus.TRANSFERRING -> {
                                                OutlinedButton(onClick = { onPausePeerTransfer(remote.videoId) }) {
                                                    Text("Pause")
                                                }
                                            }

                                            else -> {
                                                Button(onClick = { onReceiveFromPeer(remote) }) {
                                                    Icon(Icons.Default.SaveAlt, null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text(
                                                        if (localCopy?.transferStatus == TransferStatus.PAUSED) "Resume" else "Transfer"
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
