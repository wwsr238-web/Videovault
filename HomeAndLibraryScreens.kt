package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CloudState
import com.example.data.model.VaultVideoUi
import com.example.ui.VaultDashboardState
import com.example.ui.components.StorageQuotaCard
import com.example.ui.components.VideoLibraryCard

enum class VideoFilter(val label: String) {
    ALL("All"),
    OFFLINE_READY("Offline Ready"),
    CLOUD_SYNCED("Cloud Synced"),
    LOCAL_ONLY("Local Only")
}

@Composable
fun HomeScreen(
    state: VaultDashboardState,
    onNavigateToUpload: () -> Unit,
    onNavigateToOffline: () -> Unit,
    onNavigateToMyVideos: () -> Unit,
    onNavigateToStorage: () -> Unit,
    onPlayVideo: (VaultVideoUi) -> Unit,
    onRenameVideo: (VaultVideoUi) -> Unit,
    onDeleteVideo: (VaultVideoUi) -> Unit,
    onUploadToCloud: (VaultVideoUi) -> Unit,
    onPauseCloudUpload: (VaultVideoUi) -> Unit,
    onDownloadFromCloud: (VaultVideoUi) -> Unit,
    onExportBackup: (VaultVideoUi) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_vault_hero_1796232462060),
                    contentDescription = "Vault banner",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.45f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = if (state.isOnline) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (state.isOnline) Icons.Default.Wifi else Icons.Default.CloudOff,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (state.isOnline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                }
                            )
                            Text(
                                text = if (state.isOnline) "ONLINE SYNC ACTIVE" else "OFFLINE MODE READY",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.isOnline) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }
                    }

                    Text(
                        text = "Welcome back, ${state.userDisplayName}",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "${state.storage.offlineVideoCount} offline videos ready • ${state.userEmail}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item {
            StorageQuotaCard(storage = state.storage)
        }

        item {
            Text(
                "Quick Actions",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    title = "Upload Video",
                    subtitle = "Any format",
                    icon = Icons.Default.CloudUpload,
                    onClick = onNavigateToUpload,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_quick_upload")
                )
                QuickActionTile(
                    title = "Offline Vault",
                    subtitle = "${state.storage.offlineVideoCount} ready",
                    icon = Icons.Default.OfflinePin,
                    onClick = onNavigateToOffline,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_quick_offline")
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickActionTile(
                    title = "Wi-Fi Transfer",
                    subtitle = "Device to device",
                    icon = Icons.Default.Wifi,
                    onClick = onNavigateToUpload,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_quick_wifi")
                )
                QuickActionTile(
                    title = "50 GB Quota",
                    subtitle = "${state.devices.size} devices",
                    icon = Icons.Default.Storage,
                    onClick = onNavigateToStorage,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_quick_storage")
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Vault Videos", style = MaterialTheme.typography.titleMedium)
                if (state.videos.isNotEmpty()) {
                    OutlinedButton(onClick = onNavigateToMyVideos) {
                        Text("See All (${state.videos.size})")
                    }
                }
            }
        }

        if (state.videos.isEmpty()) {
            item {
                EmptyVaultCard(
                    title = "Your Video Vault is Empty",
                    body = "Import any video from your phone or receive videos from another device over Local Wi-Fi to watch offline anywhere.",
                    actionLabel = "Add First Video",
                    onAction = onNavigateToUpload
                )
            }
        } else {
            items(state.videos.take(5), key = { it.id }) { video ->
                VideoLibraryCard(
                    video = video,
                    onPlay = { onPlayVideo(video) },
                    onRename = { onRenameVideo(video) },
                    onDelete = { onDeleteVideo(video) },
                    onUploadToCloud = { onUploadToCloud(video) },
                    onPauseCloudUpload = { onPauseCloudUpload(video) },
                    onDownloadFromCloud = { onDownloadFromCloud(video) },
                    onExportBackup = { onExportBackup(video) }
                )
            }
        }
    }
}

@Composable
fun MyVideosScreen(
    videos: List<VaultVideoUi>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onNavigateToUpload: () -> Unit,
    onPlayVideo: (VaultVideoUi) -> Unit,
    onRenameVideo: (VaultVideoUi) -> Unit,
    onDeleteVideo: (VaultVideoUi) -> Unit,
    onUploadToCloud: (VaultVideoUi) -> Unit,
    onPauseCloudUpload: (VaultVideoUi) -> Unit,
    onDownloadFromCloud: (VaultVideoUi) -> Unit,
    onExportBackup: (VaultVideoUi) -> Unit
) {
    var activeFilter by remember { mutableStateOf(VideoFilter.ALL) }

    val filteredVideos = remember(videos, searchQuery, activeFilter) {
        videos.filter { video ->
            val matchesQuery = searchQuery.isBlank() ||
                video.title.contains(searchQuery, ignoreCase = true) ||
                video.originalFileName.contains(searchQuery, ignoreCase = true)
            val matchesFilter = when (activeFilter) {
                VideoFilter.ALL -> true
                VideoFilter.OFFLINE_READY -> video.offlineReady
                VideoFilter.CLOUD_SYNCED -> video.cloudState == CloudState.CLOUD_SYNCED
                VideoFilter.LOCAL_ONLY -> video.cloudState != CloudState.CLOUD_SYNCED
            }
            matchesQuery && matchesFilter
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search videos by name...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VideoFilter.entries) { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (filteredVideos.isEmpty()) {
            item {
                EmptyVaultCard(
                    title = if (searchQuery.isNotBlank()) "No Matching Videos" else "No Videos Yet",
                    body = if (searchQuery.isNotBlank()) {
                        "Try a different search keyword or switch filters."
                    } else {
                        "Upload or import your first video to build your cross-device library."
                    },
                    actionLabel = "Upload Videos",
                    onAction = onNavigateToUpload
                )
            }
        } else {
            items(filteredVideos, key = { it.id }) { video ->
                VideoLibraryCard(
                    video = video,
                    onPlay = { onPlayVideo(video) },
                    onRename = { onRenameVideo(video) },
                    onDelete = { onDeleteVideo(video) },
                    onUploadToCloud = { onUploadToCloud(video) },
                    onPauseCloudUpload = { onPauseCloudUpload(video) },
                    onDownloadFromCloud = { onDownloadFromCloud(video) },
                    onExportBackup = { onExportBackup(video) }
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun EmptyVaultCard(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onAction,
                modifier = Modifier.height(48.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
