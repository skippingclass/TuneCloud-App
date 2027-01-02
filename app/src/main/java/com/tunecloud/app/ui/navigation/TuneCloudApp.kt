package com.tunecloud.app.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.tunecloud.app.R
import com.tunecloud.app.data.update.AppUpdateManager
import com.tunecloud.app.domain.model.ServerConfig
import com.tunecloud.app.domain.model.UserSettings
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.SettingsRepository
import com.tunecloud.app.player.PlaybackUiState
import com.tunecloud.app.player.PlayerController
import com.tunecloud.app.ui.components.AppUpdateBottomSheet
import com.tunecloud.app.ui.components.EditConnectionBottomSheet
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.screens.detail.AlbumDetailScreen
import com.tunecloud.app.ui.screens.detail.ArtistDetailScreen
import com.tunecloud.app.ui.screens.detail.FavoritesScreen
import com.tunecloud.app.ui.screens.detail.PlaylistDetailScreen
import com.tunecloud.app.ui.screens.home.HomeScreen
import com.tunecloud.app.ui.screens.library.LibraryScreen
import com.tunecloud.app.ui.screens.login.LoginScreen
import com.tunecloud.app.ui.screens.nowplaying.FloatingMiniPlayer
import com.tunecloud.app.ui.screens.nowplaying.NowPlayingScreen
import com.tunecloud.app.ui.screens.search.SearchScreen
import com.tunecloud.app.ui.screens.settings.SettingsScreen
import com.tunecloud.app.ui.theme.DynamicPlayerColors
import com.tunecloud.app.ui.theme.LocalAppResources
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import com.tunecloud.app.ui.theme.LocalNowPlayingExpanded
import com.tunecloud.app.ui.theme.TuneCloudTheme
import com.tunecloud.app.ui.theme.rememberDynamicPlayerColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

// Type-safe routes
@Serializable data object LoginRoute
@Serializable data object HomeRoute
@Serializable data object LibraryRoute
@Serializable data object SearchRoute
@Serializable data object SettingsRoute
@Serializable data object FavoritesRoute
@Serializable data class AlbumDetailRoute(val albumId: String)
@Serializable data class ArtistDetailRoute(val artistId: String)
@Serializable data class PlaylistDetailRoute(val playlistId: String)

private data class TopDestination(
    val route: Any,
    val label: String,
    val icon: ImageVector,
)

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data class Authenticated(val config: ServerConfig) : AuthState
}

@HiltViewModel
class AppRootViewModel @Inject constructor(
    private val authRepository: AuthRepository,
    settingsRepository: SettingsRepository,
    val playerController: PlayerController,
    val updateManager: AppUpdateManager,
) : ViewModel() {

    val authState: StateFlow<AuthState> = authRepository.serverConfig
        .map { cfg -> if (cfg != null) AuthState.Authenticated(cfg) else AuthState.Unauthenticated }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AuthState.Loading)

    val currentServerConfig: StateFlow<ServerConfig?> = authRepository.serverConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val settings: StateFlow<UserSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _isUpdatingConnection = MutableStateFlow(false)
    val isUpdatingConnection: StateFlow<Boolean> = _isUpdatingConnection.asStateFlow()

    private val _connectionEditError = MutableStateFlow<String?>(null)
    val connectionEditError: StateFlow<String?> = _connectionEditError.asStateFlow()

    fun clearConnectionEditError() {
        _connectionEditError.value = null
    }

    fun updateConnection(config: ServerConfig, verify: Boolean, fallbackError: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            _isUpdatingConnection.value = true
            _connectionEditError.value = null
            if (verify) {
                authRepository.login(config).fold(
                    onSuccess = {
                        _isUpdatingConnection.value = false
                        onSaved()
                    },
                    onFailure = { e ->
                        _isUpdatingConnection.value = false
                        _connectionEditError.value = e.message ?: fallbackError
                    },
                )
            } else {
                authRepository.saveServerConfigDirect(config)
                _isUpdatingConnection.value = false
                onSaved()
            }
        }
    }

    fun coverUrl(coverArtId: String?, size: Int = 300): String? =
        authRepository.buildCoverArtUrl(coverArtId, size)
}

@Composable
fun TuneCloudApp(
    openNowPlayingSignal: Int = 0,
    rootViewModel: AppRootViewModel = hiltViewModel(),
) {
    val authState by rootViewModel.authState.collectAsStateWithLifecycle()
    val settings by rootViewModel.settings.collectAsStateWithLifecycle()
    val playbackState by rootViewModel.playerController.state.collectAsStateWithLifecycle()
    val updateState by rootViewModel.updateManager.state.collectAsStateWithLifecycle()
    val showUpdateSheet by rootViewModel.updateManager.sheetVisible.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        rootViewModel.updateManager.checkForUpdatesIfNeeded()
    }

    val currentSong = playbackState.currentSong
    val dynamicColors = rememberDynamicPlayerColors(
        coverArtId = currentSong?.coverArtId,
        coverArtUrl = rootViewModel.coverUrl(currentSong?.coverArtId, 300),
    )

    TuneCloudTheme(
        settings = settings,
        ambientTint = if (dynamicColors.hasArtworkTint) dynamicColors.accent else null,
    ) {
        AnimatedContent(
            targetState = authState,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f)) togetherWith
                    (fadeOut(tween(200)) + scaleOut(targetScale = 0.98f))
            },
            label = "authStateTransition",
        ) { currentAuth ->
            when (currentAuth) {
                AuthState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ExpressiveLoader()
                    }
                }

                AuthState.Unauthenticated -> {
                    LoginScreen(onLoginSuccess = { /* authState flips automatically */ })
                }

                is AuthState.Authenticated -> {
                    AuthenticatedAppShell(
                        openNowPlayingSignal = openNowPlayingSignal,
                        rootViewModel = rootViewModel,
                        settings = settings,
                        playbackState = playbackState,
                        dynamicColors = dynamicColors,
                    )
                }
            }
        }

        if (showUpdateSheet) {
            AppUpdateBottomSheet(
                currentVersion = rootViewModel.updateManager.currentVersionDisplay,
                updateState = updateState,
                onDownload = { rootViewModel.updateManager.downloadRelease(it) },
                onCancelDownload = { rootViewModel.updateManager.cancelDownload() },
                onInstall = { rootViewModel.updateManager.launchApkInstaller(it) },
                onSkipVersion = { rootViewModel.updateManager.skipRelease(it) },
                onOpenGitHub = { rootViewModel.updateManager.openReleasePageInBrowser(it) },
                onDismiss = { rootViewModel.updateManager.dismissSheet() },
            )
        }
    }
}

@Composable
private fun AuthenticatedAppShell(
    openNowPlayingSignal: Int,
    rootViewModel: AppRootViewModel,
    settings: UserSettings,
    playbackState: PlaybackUiState,
    dynamicColors: DynamicPlayerColors,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val appResources = LocalAppResources.current
    val latestResources by rememberUpdatedState(appResources)
    val currentServerConfig by rootViewModel.currentServerConfig.collectAsStateWithLifecycle()
    val isUpdatingConnection by rootViewModel.isUpdatingConnection.collectAsStateWithLifecycle()
    val connectionEditError by rootViewModel.connectionEditError.collectAsStateWithLifecycle()
    var showEditConnectionSheet by remember { mutableStateOf(false) }
    var pendingOpenNowPlaying by remember { mutableStateOf(openNowPlayingSignal > 0) }
    var nowPlayingExpanded by remember { mutableStateOf(false) }
    var hadActiveSong by remember { mutableStateOf(false) }
    var activeToastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableStateOf(0) }

    val openEditConnection: () -> Unit = {
        rootViewModel.clearConnectionEditError()
        showEditConnectionSheet = true
    }

    val currentSong = playbackState.currentSong

    // Handle notification tap on both cold start (waits for MediaController) and warm start (onNewIntent)
    LaunchedEffect(openNowPlayingSignal) {
        if (openNowPlayingSignal > 0) {
            if (currentSong != null) {
                nowPlayingExpanded = true
                pendingOpenNowPlaying = false
            } else {
                pendingOpenNowPlaying = true
            }
        }
    }

    LaunchedEffect(currentSong != null, pendingOpenNowPlaying) {
        if (currentSong != null) {
            hadActiveSong = true
            if (pendingOpenNowPlaying) {
                nowPlayingExpanded = true
                pendingOpenNowPlaying = false
            }
        } else if (hadActiveSong && nowPlayingExpanded) {
            nowPlayingExpanded = false
            hadActiveSong = false
        }
    }

    LaunchedEffect(Unit) {
        rootViewModel.playerController.notices.collect { notice ->
            activeToastText = if (notice.arg != null) {
                latestResources.getString(notice.messageResId, notice.arg)
            } else {
                latestResources.getString(notice.messageResId)
            }
            toastSeq++
        }
    }

    LaunchedEffect(toastSeq) {
        if (activeToastText != null) {
            delay(2_200L)
            activeToastText = null
        }
    }

    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            rootViewModel.playerController.clearError()
        }
    }

    val homeLabel = tr(R.string.nav_home)
    val searchLabel = tr(R.string.nav_search)
    val libraryLabel = tr(R.string.nav_library)
    val topDestinations = remember(homeLabel, searchLabel, libraryLabel) {
        listOf(
            TopDestination(HomeRoute, homeLabel, Icons.Rounded.Home),
            TopDestination(SearchRoute, searchLabel, Icons.Rounded.Search),
            TopDestination(LibraryRoute, libraryLabel, Icons.Rounded.LibraryMusic),
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    // Keep the floating nav pill visible everywhere (including Settings & detail screens)
    val showBottomBar = currentDest != null
    val isOnSettings = currentDest?.hasRoute<SettingsRoute>() == true
    val isTopLevelDest = currentDest != null && (
        currentDest.hasRoute<HomeRoute>() ||
            currentDest.hasRoute<SearchRoute>() ||
            currentDest.hasRoute<LibraryRoute>()
        )
    var lastTopTabIndex by remember { mutableStateOf(0) }
    val activeTabIndex = when {
        currentDest == null -> lastTopTabIndex
        currentDest.hasRoute<HomeRoute>() -> 0.also { lastTopTabIndex = 0 }
        currentDest.hasRoute<SearchRoute>() -> 1.also { lastTopTabIndex = 1 }
        currentDest.hasRoute<LibraryRoute>() -> 2.also { lastTopTabIndex = 2 }
        else -> lastTopTabIndex
    }

    val bottomPadding = PaddingValues(
        bottom = when {
            showBottomBar && currentSong != null -> 158.dp
            showBottomBar -> 84.dp
            currentSong != null -> 86.dp
            else -> 12.dp
        }
    )

    CompositionLocalProvider(LocalNowPlayingExpanded provides nowPlayingExpanded) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val sharedScope = this

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
            ) { _ ->
                NavHost(
                    navController = navController,
                    startDestination = HomeRoute,
                    enterTransition = {
                        val toTop = targetState.destination.hasRoute<HomeRoute>() ||
                            targetState.destination.hasRoute<SearchRoute>() ||
                            targetState.destination.hasRoute<LibraryRoute>()
                        val fromTop = initialState.destination.hasRoute<HomeRoute>() ||
                            initialState.destination.hasRoute<SearchRoute>() ||
                            initialState.destination.hasRoute<LibraryRoute>()
                        if (toTop && fromTop) {
                            fadeIn(tween(190))
                        } else {
                            fadeIn(tween(220)) + scaleIn(
                                initialScale = 0.97f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                            )
                        }
                    },
                    exitTransition = {
                        val toTop = targetState.destination.hasRoute<HomeRoute>() ||
                            targetState.destination.hasRoute<SearchRoute>() ||
                            targetState.destination.hasRoute<LibraryRoute>()
                        val fromTop = initialState.destination.hasRoute<HomeRoute>() ||
                            initialState.destination.hasRoute<SearchRoute>() ||
                            initialState.destination.hasRoute<LibraryRoute>()
                        if (toTop && fromTop) {
                            fadeOut(tween(150))
                        } else {
                            fadeOut(tween(160))
                        }
                    },
                    popEnterTransition = {
                        fadeIn(tween(200))
                    },
                    popExitTransition = {
                        fadeOut(tween(170)) + scaleOut(targetScale = 0.965f)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding(),
                ) {
                    composable<HomeRoute> {
                        HomeScreen(
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenFavorites = { navController.navigate(FavoritesRoute) },
                            onOpenLibrary = {
                                navController.navigate(LibraryRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<LibraryRoute> {
                        LibraryScreen(
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onOpenPlaylist = { navController.navigate(PlaylistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<SearchRoute> {
                        SearchScreen(
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<AlbumDetailRoute> { entry ->
                        val route = entry.toRoute<AlbumDetailRoute>()
                        AlbumDetailScreen(
                            albumId = route.albumId,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<ArtistDetailRoute> { entry ->
                        val route = entry.toRoute<ArtistDetailRoute>()
                        ArtistDetailScreen(
                            artistId = route.artistId,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<PlaylistDetailRoute> { entry ->
                        val route = entry.toRoute<PlaylistDetailRoute>()
                        PlaylistDetailScreen(
                            playlistId = route.playlistId,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<FavoritesRoute> {
                        FavoritesScreen(
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onEditConnection = openEditConnection,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onLoggedOut = { /* AuthState transitions to Unauthenticated */ },
                            bottomContentPadding = bottomPadding,
                        )
                    }
                }
            }

            // Floating Toast Pill + Floating Mini Player + Floating Pill Nav Bar with TuneCloud-style sliding capsule!
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = activeToastText != null && !nowPlayingExpanded,
                    enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { it / 2 }) + scaleIn(initialScale = 0.94f),
                    exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { it / 2 }),
                ) {
                    activeToastText?.let { toast ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            shadowElevation = 10.dp,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = toast,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = currentSong != null && !nowPlayingExpanded,
                    enter = slideInVertically(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        initialOffsetY = { it },
                    ) + fadeIn(),
                    exit = fadeOut(tween(150)),
                ) {
                    FloatingMiniPlayer(
                        playbackState = playbackState,
                        coverUrl = rootViewModel.coverUrl(currentSong?.coverArtId, 240),
                        dynamicColors = dynamicColors,
                        sharedTransitionScope = sharedScope,
                        animatedVisibilityScope = this@AnimatedVisibility,
                        onExpand = { nowPlayingExpanded = true },
                        onTogglePlayPause = { rootViewModel.playerController.togglePlayPause() },
                        onSkipNext = { rootViewModel.playerController.skipNext() },
                        onSkipPrevious = { rootViewModel.playerController.skipPrevious() },
                        onToggleStar = { rootViewModel.playerController.toggleCurrentSongStar() },
                    )
                }

                AnimatedVisibility(
                    visible = showBottomBar && !nowPlayingExpanded,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                        border = BorderStroke(0.8.dp, LocalHairlineBorder.current),
                        shadowElevation = 10.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(6.dp)
                                .height(54.dp),
                        ) {
                            val tabCount = topDestinations.size
                            val slotWidth = maxWidth / tabCount
                            val indicatorOffset by animateDpAsState(
                                targetValue = slotWidth * activeTabIndex,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "navSlidingPill",
                            )

                            val indicatorAlpha by animateFloatAsState(
                                targetValue = if (isOnSettings) 0f else 1f,
                                animationSpec = tween(180),
                                label = "navIndicatorAlpha",
                            )

                            // Sliding TuneCloud-style glass/tonal capsule indicator
                            Box(
                                modifier = Modifier
                                    .offset(x = indicatorOffset)
                                    .width(slotWidth)
                                    .fillMaxHeight()
                                    .graphicsLayer { alpha = indicatorAlpha }
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            )

                            Row(
                                modifier = Modifier.fillMaxSize(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                topDestinations.forEachIndexed { index, dest ->
                                    ExpressiveNavPillItem(
                                        icon = dest.icon,
                                        label = dest.label,
                                        selected = !isOnSettings && index == activeTabIndex,
                                        onClick = {
                                            lastTopTabIndex = index
                                            if (dest.route == HomeRoute) {
                                                // Always smoothly pop straight back to the live root Home screen
                                                if (currentDest?.hasRoute<HomeRoute>() != true) {
                                                    val popped = navController.popBackStack(HomeRoute, inclusive = false)
                                                    if (!popped) {
                                                        navController.navigate(HomeRoute) {
                                                            popUpTo(navController.graph.findStartDestination().id) {
                                                                inclusive = false
                                                            }
                                                            launchSingleTop = true
                                                        }
                                                    }
                                                }
                                            } else {
                                                // If this tab is already in the current back stack (under a detail screen), smoothly pop to its root!
                                                val alreadyOnRoute = when (dest.route) {
                                                    SearchRoute -> currentDest?.hasRoute<SearchRoute>() == true
                                                    LibraryRoute -> currentDest?.hasRoute<LibraryRoute>() == true
                                                    else -> false
                                                }
                                                if (!alreadyOnRoute) {
                                                    val poppedToExistingRoot = navController.popBackStack(dest.route, inclusive = false)
                                                    if (!poppedToExistingRoot) {
                                                        navController.navigate(dest.route) {
                                                            popUpTo(navController.graph.findStartDestination().id) {
                                                                // Don't freeze transient detail/settings screens into saved state
                                                                saveState = isTopLevelDest
                                                            }
                                                            launchSingleTop = true
                                                            restoreState = true
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Full-Screen Immersive Now Playing with Shared Element Morph
            // BackHandler lives AFTER NavHost so it sits on TOP of OnBackPressedDispatcher's LIFO stack!
            AnimatedVisibility(
                visible = nowPlayingExpanded && currentSong != null,
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(180)),
            ) {
                BackHandler(enabled = nowPlayingExpanded) {
                    nowPlayingExpanded = false
                }
                NowPlayingScreen(
                    dynamicColors = dynamicColors,
                    sharedTransitionScope = sharedScope,
                    animatedVisibilityScope = this@AnimatedVisibility,
                    onCollapse = { nowPlayingExpanded = false },
                    onOpenAlbum = { albumId -> navController.navigate(AlbumDetailRoute(albumId)) },
                    onOpenArtist = { artistId -> navController.navigate(ArtistDetailRoute(artistId)) },
                    onOpenFavorites = { navController.navigate(FavoritesRoute) },
                )
            }

            if (showEditConnectionSheet) {
                val connectFailedFallback = tr(R.string.login_connect_failed)
                EditConnectionBottomSheet(
                    initialConfig = currentServerConfig,
                    isSaving = isUpdatingConnection,
                    error = connectionEditError,
                    onVerifyAndSave = { cfg ->
                        rootViewModel.updateConnection(cfg, verify = true, fallbackError = connectFailedFallback) {
                            showEditConnectionSheet = false
                            activeToastText = appResources.getString(R.string.settings_status_connection_updated)
                            toastSeq++
                        }
                    },
                    onSaveWithoutCheck = { cfg ->
                        rootViewModel.updateConnection(cfg, verify = false, fallbackError = connectFailedFallback) {
                            showEditConnectionSheet = false
                            activeToastText = appResources.getString(R.string.settings_status_connection_updated)
                            toastSeq++
                        }
                    },
                    onDismiss = { showEditConnectionSheet = false },
                )
            }
        }
    }
    }
}

@Composable
private fun ExpressiveNavPillItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "navContent",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "navIconScale",
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier
                .size(22.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}
