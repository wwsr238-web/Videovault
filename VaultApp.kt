package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.local.VaultDatabase
import com.example.data.local.VaultPreferences
import com.example.data.model.UiState
import com.example.data.model.VaultVideoUi
import com.example.data.remote.CloudStorageRepository
import com.example.data.remote.FirestoreVaultRepository
import com.example.data.transfer.LocalWifiTransferClient
import com.example.data.transfer.LocalWifiTransferServer
import com.example.data.transfer.VideoFileManager
import com.example.ui.components.DeleteConfirmDialog
import com.example.ui.components.RenameVideoDialog
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MyVideosScreen
import com.example.ui.screens.OfflineVideosScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.StorageInfoScreen
import com.example.ui.screens.UploadAndTransferScreen
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.VideoVaultTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

const val ROUTE_HOME = "home"
const val ROUTE_MY_VIDEOS = "my_videos"
const val ROUTE_OFFLINE_VIDEOS = "offline_videos"
const val ROUTE_UPLOAD_VIDEOS = "upload_videos"
const val ROUTE_STORAGE_INFO = "storage_info"
const val ROUTE_PROFILE_SETTINGS = "profile_settings"
const val ROUTE_PLAYER = "player/{videoId}"

private data class NavDestinationItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val primaryDestinations = listOf(
    NavDestinationItem(ROUTE_HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    NavDestinationItem(ROUTE_MY_VIDEOS, "Videos", Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary, "nav_videos"),
    NavDestinationItem(ROUTE_OFFLINE_VIDEOS, "Offline", Icons.Filled.OfflinePin, Icons.Outlined.OfflinePin, "nav_offline"),
    NavDestinationItem(ROUTE_UPLOAD_VIDEOS, "Upload", Icons.Filled.CloudUpload, Icons.Outlined.CloudUpload, "nav_upload"),
    NavDestinationItem(ROUTE_STORAGE_INFO, "Storage", Icons.Filled.Storage, Icons.Outlined.Storage, "nav_storage")
)

private val railDestinations = primaryDestinations + NavDestinationItem(
    ROUTE_PROFILE_SETTINGS,
    "Profile",
    Icons.Filled.AccountCircle,
    Icons.Outlined.AccountCircle,
    "nav_profile"
)

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun VaultAppRoot() {
    val context = LocalContext.current
    val preferences = remember(context) { VaultPreferences(context) }
    val themePref by preferences.themePreference.collectAsStateWithLifecycle(initialValue = ThemePreference.DARK)
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    VideoVaultTheme(themePreference = themePref) {
        val user = currentUser
        if (user == null) {
            AuthScreen(
                onAuthSuccess = {
                    // authStateFlow updates automatically
                }
            )
        } else {
            key(user.uid) {
                AuthenticatedVaultShell(
                    currentUserId = user.uid,
                    currentUserEmail = user.email.orEmpty(),
                    currentUserDisplayName = user.displayName.orEmpty(),
                    preferences = preferences
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedVaultShell(
    currentUserId: String,
    currentUserEmail: String,
    currentUserDisplayName: String,
    preferences: VaultPreferences
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: VaultViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dao = VaultDatabase.getInstance(app).localVideoDao()
                VaultViewModel(
                    appContext = app,
                    firestoreRepo = FirestoreVaultRepository(db),
                    localDao = dao,
                    fileManager = VideoFileManager(app),
                    cloudStorageRepo = CloudStorageRepository(),
                    wifiServer = LocalWifiTransferServer(app, dao),
                    wifiClient = LocalWifiTransferClient(app),
                    preferences = preferences,
                    currentUserId = currentUserId,
                    currentUserEmail = currentUserEmail,
                    currentUserDisplayName = currentUserDisplayName
                )
            }
        }
    )

    val uiState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val wifiServerState by viewModel.wifiServerState.collectAsStateWithLifecycle()
    val discoveredPeers by viewModel.discoveredPeers.collectAsStateWithLifecycle()
    val isDiscoveringPeers by viewModel.isDiscoveringPeers.collectAsStateWithLifecycle()
    val peerBrowser by viewModel.peerBrowser.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME
    val snackbarHostState = remember { SnackbarHostState() }

    var videoToRename by remember { mutableStateOf<VaultVideoUi?>(null) }
    var videoToDelete by remember { mutableStateOf<VaultVideoUi?>(null) }
    var videoPendingExport by remember { mutableStateOf<VaultVideoUi?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/*")
    ) { destUri ->
        val targetVideo = videoPendingExport
        videoPendingExport = null
        if (destUri != null && targetVideo != null) {
            viewModel.exportOfflineBackup(targetVideo, destUri)
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val isPlayerRoute = currentRoute.startsWith("player/")

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (!isPlayerRoute) {
                    TopAppBar(
                        title = {
                            val titleText = when (currentRoute) {
                                ROUTE_HOME -> "Video Vault"
                                ROUTE_MY_VIDEOS -> "My Videos"
                                ROUTE_OFFLINE_VIDEOS -> "Offline Videos"
                                ROUTE_UPLOAD_VIDEOS -> "Upload & Transfer"
                                ROUTE_STORAGE_INFO -> "Storage Info"
                                ROUTE_PROFILE_SETTINGS -> "Profile & Settings"
                                else -> "Video Vault"
                            }
                            Text(
                                text = titleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        actions = {
                            if (!useRail) {
                                IconButton(
                                    onClick = { navigateTopLevel(ROUTE_PROFILE_SETTINGS) },
                                    modifier = Modifier.testTag("nav_profile_button")
                                ) {
                                    Icon(
                                        imageVector = if (currentRoute == ROUTE_PROFILE_SETTINGS) {
                                            Icons.Filled.AccountCircle
                                        } else {
                                            Icons.Outlined.AccountCircle
                                        },
                                        contentDescription = "Profile and Settings",
                                        modifier = Modifier.size(28.dp),
                                        tint = if (currentRoute == ROUTE_PROFILE_SETTINGS) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }
            },
            bottomBar = {
                if (!useRail && !isPlayerRoute) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        primaryDestinations.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isPlayerRoute) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.weight(0.2f))
                        railDestinations.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, maxLines = 1) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = if (isPlayerRoute) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    }

                    Box(modifier = contentModifier) {
                        when (val s = uiState) {
                            is UiState.Loading -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator()
                                }
                            }

                            is UiState.Error -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(s.message, style = MaterialTheme.typography.bodyLarge)
                                    Button(onClick = { navigateTopLevel(ROUTE_OFFLINE_VIDEOS) }) {
                                        Text("Open Offline Vault")
                                    }
                                }
                            }

                            is UiState.Success -> {
                                val data = s.data
                                NavHost(
                                    navController = navController,
                                    startDestination = ROUTE_HOME
                                ) {
                                    composable(ROUTE_HOME) {
                                        HomeScreen(
                                            state = data,
                                            onNavigateToUpload = { navigateTopLevel(ROUTE_UPLOAD_VIDEOS) },
                                            onNavigateToOffline = { navigateTopLevel(ROUTE_OFFLINE_VIDEOS) },
                                            onNavigateToMyVideos = { navigateTopLevel(ROUTE_MY_VIDEOS) },
                                            onNavigateToStorage = { navigateTopLevel(ROUTE_STORAGE_INFO) },
                                            onPlayVideo = { navController.navigate("player/${it.id}") },
                                            onRenameVideo = { videoToRename = it },
                                            onDeleteVideo = { videoToDelete = it },
                                            onUploadToCloud = { viewModel.startOrResumeCloudUpload(it.id) },
                                            onPauseCloudUpload = { viewModel.pauseCloudUpload(it.id) },
                                            onDownloadFromCloud = { viewModel.downloadFromCloud(it) },
                                            onExportBackup = {
                                                videoPendingExport = it
                                                exportBackupLauncher.launch(it.originalFileName)
                                            }
                                        )
                                    }

                                    composable(ROUTE_MY_VIDEOS) {
                                        MyVideosScreen(
                                            videos = data.videos,
                                            searchQuery = searchQuery,
                                            onSearchChange = viewModel::updateSearchQuery,
                                            onNavigateToUpload = { navigateTopLevel(ROUTE_UPLOAD_VIDEOS) },
                                            onPlayVideo = { navController.navigate("player/${it.id}") },
                                            onRenameVideo = { videoToRename = it },
                                            onDeleteVideo = { videoToDelete = it },
                                            onUploadToCloud = { viewModel.startOrResumeCloudUpload(it.id) },
                                            onPauseCloudUpload = { viewModel.pauseCloudUpload(it.id) },
                                            onDownloadFromCloud = { viewModel.downloadFromCloud(it) },
                                            onExportBackup = {
                                                videoPendingExport = it
                                                exportBackupLauncher.launch(it.originalFileName)
                                            }
                                        )
                                    }

                                    composable(ROUTE_OFFLINE_VIDEOS) {
                                        OfflineVideosScreen(
                                            state = data,
                                            onNavigateToUpload = { navigateTopLevel(ROUTE_UPLOAD_VIDEOS) },
                                            onImportBackupUri = { uri ->
                                                viewModel.importVideoFromUri(uri, attemptCloudUpload = false)
                                            },
                                            onPlayVideo = { navController.navigate("player/${it.id}") },
                                            onRenameVideo = { videoToRename = it },
                                            onDeleteVideo = { videoToDelete = it },
                                            onUploadToCloud = { viewModel.startOrResumeCloudUpload(it.id) },
                                            onPauseCloudUpload = { viewModel.pauseCloudUpload(it.id) },
                                            onExportBackup = {
                                                videoPendingExport = it
                                                exportBackupLauncher.launch(it.originalFileName)
                                            }
                                        )
                                    }

                                    composable(ROUTE_UPLOAD_VIDEOS) {
                                        UploadAndTransferScreen(
                                            state = data,
                                            wifiServerState = wifiServerState,
                                            discoveredPeers = discoveredPeers,
                                            isDiscoveringPeers = isDiscoveringPeers,
                                            peerBrowser = peerBrowser,
                                            onImportVideoUri = viewModel::importVideoFromUri,
                                            onStartWifiServer = viewModel::startWifiSendServer,
                                            onStopWifiServer = viewModel::stopWifiSendServer,
                                            onStartPeerDiscovery = viewModel::startPeerDiscovery,
                                            onStopPeerDiscovery = viewModel::stopPeerDiscovery,
                                            onUpdatePeerInput = viewModel::updatePeerInput,
                                            onConnectToPeer = viewModel::connectToPeer,
                                            onReceiveFromPeer = viewModel::receiveVideoFromPeer,
                                            onPausePeerTransfer = viewModel::pausePeerTransfer,
                                            onResumeCloudUpload = viewModel::startOrResumeCloudUpload,
                                            onPauseCloudUpload = viewModel::pauseCloudUpload
                                        )
                                    }

                                    composable(ROUTE_STORAGE_INFO) {
                                        StorageInfoScreen(state = data)
                                    }

                                    composable(ROUTE_PROFILE_SETTINGS) {
                                        ProfileSettingsScreen(
                                            state = data,
                                            onSetTheme = viewModel::setThemePreference,
                                            onSetWifiOnlyCloud = viewModel::setWifiOnlyCloud,
                                            onSaveDeviceName = viewModel::setDeviceName,
                                            onSaveTransferPin = viewModel::setTransferPin,
                                            onSignOut = {
                                                viewModel.stopWifiSendServer()
                                                viewModel.stopPeerDiscovery()
                                                signOutVault(credentialManager, scope)
                                            }
                                        )
                                    }

                                    composable(
                                        route = ROUTE_PLAYER,
                                        arguments = listOf(navArgument("videoId") { type = NavType.StringType })
                                    ) { entry ->
                                        val vidId = entry.arguments?.getString("videoId")
                                        val video = data.videos.firstOrNull { it.id == vidId }
                                        if (video != null) {
                                            VideoPlayerScreen(
                                                video = video,
                                                onBack = { navController.popBackStack() }
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text("Video not found")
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

    videoToRename?.let { target ->
        RenameVideoDialog(
            initialTitle = target.title,
            onDismiss = { videoToRename = null },
            onConfirm = { newTitle ->
                viewModel.renameVideo(target.id, newTitle)
                videoToRename = null
            }
        )
    }

    videoToDelete?.let { target ->
        DeleteConfirmDialog(
            videoTitle = target.title,
            onDismiss = { videoToDelete = null },
            onConfirm = {
                viewModel.deleteVideo(target)
                videoToDelete = null
            }
        )
    }
}
