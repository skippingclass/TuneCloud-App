package com.tunecloud.app.ui.screens.nowplaying

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.ArtistRef
import com.tunecloud.app.ui.theme.localizedHeaderLabel
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.model.Lyrics
import com.tunecloud.app.domain.model.MotionCoverInfo
import com.tunecloud.app.domain.model.SeekBarStyle
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.player.PlaybackSourceType
import com.tunecloud.app.player.PlaybackUiState
import com.tunecloud.app.player.RepeatMode
import com.tunecloud.app.ui.components.AddToPlaylistDialog
import com.tunecloud.app.ui.components.AnimatedCoverArtwork
import com.tunecloud.app.ui.components.AnimatedEqBars
import com.tunecloud.app.ui.components.ArtistPickerBottomSheet
import com.tunecloud.app.ui.components.ArtworkFallback
import com.tunecloud.app.ui.components.AudioQualityPill
import com.tunecloud.app.ui.components.CoverArtwork
import com.tunecloud.app.ui.components.HeartBurstButton
import com.tunecloud.app.ui.components.LiquidAmbientBackground
import com.tunecloud.app.ui.components.MorphingPlayPauseButton
import com.tunecloud.app.ui.components.PlayerSeekBar
import com.tunecloud.app.ui.components.SongActionsBottomSheet
import com.tunecloud.app.ui.components.TuneCloudSheetDragHandle
import com.tunecloud.app.ui.components.TuneCloudSheetShape
import com.tunecloud.app.ui.components.TuneCloudTextInputSheet
import com.tunecloud.app.ui.components.formatDurationMs
import com.tunecloud.app.ui.components.formatDurationSec
import com.tunecloud.app.ui.components.resolveArtistChoices
import com.tunecloud.app.ui.theme.DynamicPlayerColors
import com.tunecloud.app.ui.theme.LocalDesignSettings
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private enum class NowPlayingMode {
    ARTWORK,
    LYRICS,
}

private enum class ActiveNowPlayingSheet {
    NONE,
    QUEUE,
    SLEEP_TIMER,
}

@Composable
fun NowPlayingScreen(
    dynamicColors: DynamicPlayerColors,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenFavorites: () -> Unit = {},
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val playback by viewModel.playerController.state.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val motionCoverState by viewModel.motionCoverState.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val design = LocalDesignSettings.current
    val song = playback.currentSong ?: return

    var mode by remember { mutableStateOf(NowPlayingMode.ARTWORK) }
    BackHandler(enabled = mode == NowPlayingMode.LYRICS) {
        mode = NowPlayingMode.ARTWORK
    }
    var activeSheet by remember { mutableStateOf(ActiveNowPlayingSheet.NONE) }
    var artistPickerChoices by remember { mutableStateOf<List<ArtistRef>?>(null) }
    var showTrackMenu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }

    val handleTapArtists: () -> Unit = {
        val choices = resolveArtistChoices(
            artistText = song.artist,
            primaryArtistId = song.artistId,
            knownRefs = song.artists,
        )
        when {
            choices.size > 1 -> artistPickerChoices = choices
            choices.size == 1 -> {
                viewModel.resolveArtistAndOpen(choices.first()) { artistId ->
                    onCollapse()
                    onOpenArtist(artistId)
                }
            }
            !song.artistId.isNullOrBlank() -> {
                onCollapse()
                onOpenArtist(song.artistId)
            }
        }
    }

    val smoothDragY by animateFloatAsState(
        targetValue = dismissDragY,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "npDragY",
    )
    val dragProgress = (smoothDragY / 420f).coerceIn(0f, 1f)
    val containerCorner by animateDpAsState(
        targetValue = (dragProgress * 34f).dp,
        label = "npCorner",
    )

    val queue = playback.queue.ifEmpty { listOf(song) }
    val safeIndex = playback.currentIndex.coerceIn(0, queue.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeIndex, pageCount = { queue.size })
    val latestSafeIndex by rememberUpdatedState(safeIndex)
    val latestQueueSize by rememberUpdatedState(queue.size)
    var userInitiatedDrag by remember { mutableStateOf(false) }

    // Track genuine user finger drags on the cover pager so programmatic scrolls NEVER echo back or rewind
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                userInitiatedDrag = true
            }
        }
    }

    // Commit user swipes the instant a page crosses 50% (feels instant on rapid swipes, coalesced by PlayerController)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                if (!userInitiatedDrag) return@collect
                if (page != latestSafeIndex && page in 0 until latestQueueSize) {
                    viewModel.playerController.skipToQueueIndex(page)
                }
            }
    }

    // Clear user-drag flag once scroll fully settles
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (!scrolling) {
                    userInitiatedDrag = false
                }
            }
    }

    // Keep pager smoothly in sync with Next/Prev button presses without fighting active user drags
    LaunchedEffect(safeIndex, queue.size) {
        if (userInitiatedDrag && pagerState.isScrollInProgress) return@LaunchedEffect
        if (pagerState.currentPage != safeIndex && safeIndex in 0 until pagerState.pageCount) {
            userInitiatedDrag = false
            val distance = (pagerState.currentPage - safeIndex).absoluteValue
            if (distance > 1 || pagerState.isScrollInProgress) {
                pagerState.scrollToPage(safeIndex)
            } else {
                pagerState.animateScrollToPage(
                    page = safeIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
    }

    val progress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    with(sharedTransitionScope) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = smoothDragY
                    val s = 1f - 0.06f * dragProgress
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(containerCorner))
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "player_container"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ ->
                        spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        )
                    },
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                )
                .pointerInput(mode) {
                    if (mode == NowPlayingMode.ARTWORK) {
                        detectVerticalDragGestures(
                            onVerticalDrag = { _, dragAmount ->
                                dismissDragY = (dismissDragY + dragAmount).coerceIn(0f, 520f)
                            },
                            onDragEnd = {
                                if (dismissDragY > 150f) onCollapse()
                                dismissDragY = 0f
                            },
                            onDragCancel = { dismissDragY = 0f },
                        )
                    }
                },
        ) {
            // Background: rich luminous lyrics canvas in Lyrics mode, or multi-orb / calm gradient in Artwork mode
            if (mode == NowPlayingMode.LYRICS) {
                RichLyricsBackdrop(
                    coverArtId = song.coverArtId,
                    coverArtUrl = viewModel.coverUrl(song.coverArtId, 500),
                    dynamicColors = dynamicColors,
                    isPlaying = playback.isPlaying,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (design.liquidAmbienceEnabled) {
                LiquidAmbientBackground(
                    colors = dynamicColors,
                    isPlaying = playback.isPlaying,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    dynamicColors.backgroundTop,
                                    dynamicColors.backgroundBottom,
                                    Color(0xFF07070A),
                                )
                            )
                        ),
                )
            }

            // Full-screen smooth morph between Editorial Artwork Player and Spicy/TuneCloud Karaoke Lyrics
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    (fadeIn(tween(260)) + scaleIn(initialScale = 0.97f)) togetherWith
                        (fadeOut(tween(180)) + scaleOut(targetScale = 0.97f))
                },
                label = "nowPlayingModeSwitch",
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) { currentMode ->
                when (currentMode) {
                    NowPlayingMode.ARTWORK -> {
                        val activeMotion = motionCoverState.info?.takeIf {
                            motionCoverState.albumId == song.albumId
                        }
                        EditorialArtworkPlayer(
                            showLyricsPreviewCard = design.showLyricsPreviewCard,
                            animatedCoversEnabled = design.animatedCoversEnabled,
                            seekBarStyle = design.seekBarStyle,
                            song = song,
                            queue = queue,
                            safeIndex = safeIndex,
                            pagerState = pagerState,
                            playback = playback,
                            progress = progress,
                            lyricsState = lyricsState,
                            motionCover = activeMotion,
                            dynamicColors = dynamicColors,
                            coverUrlProvider = { id, sz -> viewModel.coverUrl(id, sz) },
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            onCollapse = onCollapse,
                            onOpenTrackMenu = { showTrackMenu = true },
                            onSeekFraction = { frac ->
                                viewModel.playerController.seekToFraction(frac)
                            },
                            onToggleStar = { viewModel.playerController.toggleCurrentSongStar() },
                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                            onSkipPrevious = { viewModel.playerController.skipPrevious() },
                            onSkipNext = { viewModel.playerController.skipNext() },
                            onToggleShuffle = { viewModel.playerController.toggleShuffle() },
                            onCycleRepeat = { viewModel.playerController.cycleRepeatMode() },
                            onOpenLyrics = { mode = NowPlayingMode.LYRICS },
                            onOpenQueue = { activeSheet = ActiveNowPlayingSheet.QUEUE },
                            onOpenSleepTimer = { activeSheet = ActiveNowPlayingSheet.SLEEP_TIMER },
                            onOpenAlbum = { id ->
                                onCollapse()
                                onOpenAlbum(id)
                            },
                            onOpenArtistById = { id ->
                                onCollapse()
                                onOpenArtist(id)
                            },
                            onOpenFavorites = {
                                onCollapse()
                                onOpenFavorites()
                            },
                            onTapArtists = handleTapArtists,
                        )
                    }

                    NowPlayingMode.LYRICS -> {
                        SpicyKaraokeLyricsScreen(
                            song = song,
                            coverUrl = viewModel.coverUrl(song.coverArtId, 200),
                            lyricsState = lyricsState,
                            playback = playback,
                            progress = progress,
                            dynamicColors = dynamicColors,
                            onCloseLyrics = { mode = NowPlayingMode.ARTWORK },
                            onSeekToMs = { viewModel.playerController.seekTo(it) },
                            onSeekFraction = { frac ->
                                viewModel.playerController.seekToFraction(frac)
                            },
                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                            onOpenQueue = { activeSheet = ActiveNowPlayingSheet.QUEUE },
                        )
                    }
                }
            }
        }
    }

    if (activeSheet == ActiveNowPlayingSheet.QUEUE) {
        val src = playback.playbackSource
        val queueSubtitle = when {
            playback.isCurrentFromQueue || src?.type == PlaybackSourceType.QUEUE -> tr(R.string.source_queue_title)
            src?.type == PlaybackSourceType.SEARCH && src.title.isNotBlank() -> "\"${src.title}\""
            !src?.title.isNullOrBlank() -> src!!.title
            song.album.isNotBlank() -> song.album
            else -> song.artist
        }
        QueueBottomSheet(
            queue = playback.queue,
            currentIndex = playback.currentIndex,
            isPlaying = playback.isPlaying,
            playingContextTitle = queueSubtitle,
            shuffleEnabled = playback.shuffleEnabled,
            repeatMode = playback.repeatMode,
            sleepTimerRemainingMs = playback.sleepTimerRemainingMs,
            coverUrlProvider = { viewModel.coverUrl(it, 180) },
            dynamicColors = dynamicColors,
            onDismiss = { activeSheet = ActiveNowPlayingSheet.NONE },
            onSelectIndex = { viewModel.playerController.skipToQueueIndex(it) },
            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
            onToggleShuffle = { viewModel.playerController.toggleShuffle() },
            onCycleRepeat = { viewModel.playerController.cycleRepeatMode() },
            onOpenSleepTimer = { activeSheet = ActiveNowPlayingSheet.SLEEP_TIMER },
            onMoveItem = { from, to -> viewModel.playerController.moveQueueItem(from, to) },
            onRemoveItem = { viewModel.playerController.removeQueueItem(it) },
            onSaveAsPlaylist = { showSaveQueueDialog = true },
        )
    }

    if (activeSheet == ActiveNowPlayingSheet.SLEEP_TIMER) {
        SleepTimerSheet(
            remainingMs = playback.sleepTimerRemainingMs,
            onSelectMinutes = { mins ->
                viewModel.playerController.setSleepTimer(mins)
                activeSheet = ActiveNowPlayingSheet.NONE
            },
            onDismiss = { activeSheet = ActiveNowPlayingSheet.NONE },
        )
    }

    artistPickerChoices?.let { choices ->
        ArtistPickerBottomSheet(
            artists = choices,
            coverUrlProvider = { viewModel.coverUrl(it, 240) },
            onSelect = { ref ->
                viewModel.resolveArtistAndOpen(ref) { artistId ->
                    onCollapse()
                    onOpenArtist(artistId)
                }
            },
            onDismiss = { artistPickerChoices = null },
        )
    }

    if (showTrackMenu) {
        SongActionsBottomSheet(
            song = song,
            coverUrl = viewModel.coverUrl(song.coverArtId, 240),
            onDismiss = { showTrackMenu = false },
            onPlayNext = { viewModel.playerController.playNext(song) },
            onAddToQueue = { viewModel.playerController.addToQueue(song) },
            onToggleStar = { viewModel.playerController.toggleCurrentSongStar() },
            onAddToPlaylist = {
                viewModel.refreshPlaylists()
                showAddToPlaylist = true
            },
            onOpenQueue = { activeSheet = ActiveNowPlayingSheet.QUEUE },
            onOpenAlbum = song.albumId?.let { id ->
                {
                    onCollapse()
                    onOpenAlbum(id)
                }
            },
            onOpenArtist = if (song.artist.isNotBlank() || !song.artistId.isNullOrBlank()) {
                handleTapArtists
            } else {
                null
            },
            onOpenSleepTimer = { activeSheet = ActiveNowPlayingSheet.SLEEP_TIMER },
            onShare = {
                val shareText = buildString {
                    if (song.artist.isNotBlank()) append("${song.artist} — ")
                    append(song.title)
                }
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                }
                context.startActivity(Intent.createChooser(intent, null))
            },
        )
    }

    if (showAddToPlaylist) {
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { showAddToPlaylist = false },
            onSelectPlaylist = { pl -> viewModel.addCurrentSongToPlaylist(pl.id) },
            onCreatePlaylist = { name -> viewModel.createPlaylistWithSongs(name, listOf(song)) },
            coverUrlProvider = { viewModel.coverUrl(it, 200) },
        )
    }

    if (showSaveQueueDialog) {
        TuneCloudTextInputSheet(
            title = tr(R.string.queue_save_dialog_title),
            label = tr(R.string.queue_save_dialog_label),
            initialValue = tr(R.string.queue_default_name),
            confirmLabel = tr(R.string.common_save),
            icon = Icons.Rounded.Save,
            onConfirm = { name -> viewModel.createPlaylistWithSongs(name, playback.queue) },
            onDismiss = { showSaveQueueDialog = false },
        )
    }
}

@Composable
private fun EditorialArtworkPlayer(
    showLyricsPreviewCard: Boolean,
    animatedCoversEnabled: Boolean,
    seekBarStyle: SeekBarStyle,
    song: Song,
    queue: List<Song>,
    safeIndex: Int,
    pagerState: PagerState,
    playback: PlaybackUiState,
    progress: Float,
    lyricsState: LyricsUiState,
    motionCover: MotionCoverInfo?,
    dynamicColors: DynamicPlayerColors,
    coverUrlProvider: (String?, Int) -> String?,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onOpenTrackMenu: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleStar: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtistById: (String) -> Unit,
    onOpenFavorites: () -> Unit,
    onTapArtists: () -> Unit,
) {
    val scrollState = rememberScrollState()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
        ) {
            // Full-viewport primary player block — balanced vertical distribution, ZERO dead void at bottom!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight)
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 1. Clean Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onCollapse) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = tr(R.string.common_collapse),
                            tint = dynamicColors.onSurface,
                            modifier = Modifier.size(30.dp),
                        )
                    }

                    // Spotify-style playback context header
                    val source = playback.playbackSource
                    val playingFromQueue = playback.isCurrentFromQueue || source?.type == PlaybackSourceType.QUEUE
                    val headerSubtitle = when {
                        playingFromQueue -> ""
                        source != null -> source.type.localizedHeaderLabel()
                        song.album.isNotBlank() -> PlaybackSourceType.ALBUM.localizedHeaderLabel()
                        else -> ""
                    }
                    val headerTitle = when {
                        playingFromQueue -> tr(R.string.source_playing_from_queue)
                        source?.type == PlaybackSourceType.SEARCH -> {
                            source.title.takeIf { it.isNotBlank() }?.let { "\"$it\"" } ?: tr(R.string.search_title)
                        }
                        !source?.title.isNullOrBlank() -> source!!.title
                        else -> when (source?.type) {
                            PlaybackSourceType.FAVORITES -> tr(R.string.home_liked_tracks)
                            PlaybackSourceType.MIX -> tr(R.string.home_random_mix)
                            PlaybackSourceType.LIBRARY -> tr(R.string.library_tab_songs)
                            else -> song.album
                        }
                    }
                    val canOpenHeader = when {
                        playingFromQueue -> true
                        source?.type == PlaybackSourceType.FAVORITES -> true
                        source?.type == PlaybackSourceType.ALBUM -> !source.targetId.isNullOrBlank() || !song.albumId.isNullOrBlank()
                        source?.type == PlaybackSourceType.ARTIST -> !source.targetId.isNullOrBlank()
                        source == null -> !song.albumId.isNullOrBlank()
                        else -> !song.albumId.isNullOrBlank()
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = canOpenHeader) {
                                when {
                                    playingFromQueue -> onOpenQueue()
                                    source?.type == PlaybackSourceType.FAVORITES -> onOpenFavorites()
                                    source?.type == PlaybackSourceType.ARTIST -> {
                                        source.targetId?.let(onOpenArtistById)
                                    }
                                    source?.type == PlaybackSourceType.ALBUM -> {
                                        (source.targetId ?: song.albumId)?.let(onOpenAlbum)
                                    }
                                    else -> {
                                        song.albumId?.let(onOpenAlbum)
                                    }
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        if (playingFromQueue) {
                            Text(
                                text = headerTitle,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = dynamicColors.onSurface.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            if (headerSubtitle.isNotBlank()) {
                                Text(
                                    text = headerSubtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        letterSpacing = 0.2.sp,
                                    ),
                                    color = dynamicColors.onSurfaceVariant.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (headerTitle.isNotBlank()) {
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = dynamicColors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    IconButton(onClick = onOpenTrackMenu) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = tr(R.string.common_more),
                            tint = dynamicColors.onSurface,
                        )
                    }
                }

                // 2. Oversized 1:1 Square Swipeable Artwork
                with(sharedTransitionScope) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        pageSpacing = 14.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { page ->
                        val pageSong = queue.getOrNull(page) ?: return@HorizontalPager
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                        val pagerScale by animateFloatAsState(
                            targetValue = 1f - 0.07f * pageOffset.coerceIn(0f, 1f),
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "pagerScale",
                        )
                        val playingScale by animateFloatAsState(
                            targetValue = if (playback.isPlaying) 1f else 0.94f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessLow,
                            ),
                            label = "playingArtScale",
                        )

                        val artModifier = if (page == safeIndex) {
                            Modifier
                                .fillMaxSize()
                                .sharedElement(
                                    sharedContentState = rememberSharedContentState(key = "player_artwork"),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ ->
                                        spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        )
                                    },
                                )
                        } else {
                            Modifier.fillMaxSize()
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    val total = pagerScale * playingScale
                                    scaleX = total
                                    scaleY = total
                                    alpha = 1f - 0.30f * pageOffset.coerceIn(0f, 1f)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (page == safeIndex) {
                                // Keep sharedElement strictly on static CoverArtwork and mount TextureView ONLY
                                // after SharedTransitionLayout settles so its SurfaceTexture is never abandoned!
                                AnimatedCoverArtwork(
                                    coverArtId = pageSong.coverArtId,
                                    coverArtUrl = coverUrlProvider(pageSong.coverArtId, 1000),
                                    contentDescription = pageSong.title,
                                    motionCover = motionCover,
                                    enabled = animatedCoversEnabled && !sharedTransitionScope.isTransitionActive,
                                    paused = !playback.isPlaying || pagerState.isScrollInProgress,
                                    keepPlayerWarm = true,
                                    shape = RoundedCornerShape(22.dp),
                                    sizePx = 1000,
                                    fallback = ArtworkFallback.SONG,
                                    staticCoverModifier = artModifier,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .shadow(28.dp, RoundedCornerShape(22.dp)),
                                )
                            } else {
                                CoverArtwork(
                                    coverArtId = pageSong.coverArtId,
                                    coverArtUrl = coverUrlProvider(pageSong.coverArtId, 1000),
                                    contentDescription = pageSong.title,
                                    shape = RoundedCornerShape(22.dp),
                                    sizePx = 1000,
                                    fallback = ArtworkFallback.SONG,
                                    modifier = artModifier.shadow(28.dp, RoundedCornerShape(22.dp)),
                                )
                            }
                        }
                    }
                }

                // 3. Editorial Title, Seekbar & Transport Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp),
                                color = dynamicColors.onSurface,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !song.albumId.isNullOrBlank()) {
                                        song.albumId?.let(onOpenAlbum)
                                    }
                                    .basicMarquee(),
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.titleMedium,
                                color = dynamicColors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(
                                        enabled = song.artist.isNotBlank() || !song.artistId.isNullOrBlank(),
                                        onClick = onTapArtists,
                                    ),
                            )
                        }

                        HeartBurstButton(
                            starred = song.starred,
                            onToggle = onToggleStar,
                            activeColor = dynamicColors.accent,
                            inactiveColor = dynamicColors.onSurfaceVariant,
                            iconSize = 27.dp,
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    PlayerSeekBar(
                        style = seekBarStyle,
                        songSeed = song.id,
                        progress = progress,
                        isPlaying = playback.isPlaying,
                        activeColor = dynamicColors.accent,
                        trackColor = Color.White.copy(alpha = 0.18f),
                        onSeek = onSeekFraction,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(playback.positionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = dynamicColors.onSurfaceVariant,
                        )
                        Text(
                            text = formatDurationMs(playback.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = dynamicColors.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(onClick = onToggleShuffle) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = tr(R.string.common_shuffle),
                                tint = if (playback.shuffleEnabled) dynamicColors.accent else dynamicColors.onSurfaceVariant,
                            )
                        }

                        IconButton(
                            onClick = onSkipPrevious,
                            modifier = Modifier.size(50.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = tr(R.string.common_previous),
                                tint = dynamicColors.onSurface,
                                modifier = Modifier.size(36.dp),
                            )
                        }

                        MorphingPlayPauseButton(
                            isPlaying = playback.isPlaying,
                            isBuffering = playback.isBuffering,
                            onClick = onTogglePlayPause,
                            size = 72.dp,
                            containerColor = dynamicColors.accent,
                            contentColor = dynamicColors.onAccent,
                            showGlowAura = true,
                        )

                        IconButton(
                            onClick = onSkipNext,
                            modifier = Modifier.size(50.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = tr(R.string.common_next),
                                tint = dynamicColors.onSurface,
                                modifier = Modifier.size(36.dp),
                            )
                        }

                        IconButton(onClick = onCycleRepeat) {
                            val icon = if (playback.repeatMode == RepeatMode.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            }
                            Icon(
                                imageVector = icon,
                                contentDescription = tr(R.string.common_repeat),
                                tint = if (playback.repeatMode != RepeatMode.OFF) {
                                    dynamicColors.accent
                                } else {
                                    dynamicColors.onSurfaceVariant
                                },
                            )
                        }
                    }
                }

                // 4. Bottom Utility Row anchored cleanly near bottom edge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        AudioQualityPill(
                            quality = song.audioQuality,
                            streamQuality = playback.activeStreamQuality,
                            accentColor = dynamicColors.accent,
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onOpenLyrics,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = tr(R.string.now_playing_lyrics),
                                tint = if (lyricsState.lyrics !is Lyrics.Empty) {
                                    dynamicColors.accent
                                } else {
                                    dynamicColors.onSurfaceVariant
                                },
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        IconButton(
                            onClick = onOpenSleepTimer,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = tr(R.string.now_playing_sleep_timer),
                                tint = if (playback.sleepTimerRemainingMs != null) {
                                    dynamicColors.accent
                                } else {
                                    dynamicColors.onSurfaceVariant
                                },
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Surface(
                            onClick = onOpenQueue,
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.08f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = tr(R.string.now_playing_queue),
                                    tint = dynamicColors.onSurface,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = "${safeIndex + 1}/${queue.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = dynamicColors.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            // Scrollable below the fold: Vibrant Spotify / TuneCloud Live Lyrics Preview Card
            if (showLyricsPreviewCard && (lyricsState.lyrics !is Lyrics.Empty || lyricsState.isLoading)) {
                SpotifyLyricsPreviewCard(
                    song = song,
                    lyricsState = lyricsState,
                    positionMs = playback.positionMs,
                    isPlaying = playback.isPlaying,
                    dynamicColors = dynamicColors,
                    onExpand = onOpenLyrics,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
                )
            }
        }
    }
}

private data class QueueRowEntry(
    val uid: Long,
    val song: Song,
)

@Composable
private fun QueueBottomSheet(
    queue: List<Song>,
    currentIndex: Int,
    isPlaying: Boolean,
    playingContextTitle: String,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    sleepTimerRemainingMs: Long?,
    coverUrlProvider: (String?) -> String?,
    dynamicColors: DynamicPlayerColors,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onSaveAsPlaylist: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 64.dp.toPx() }
    val handleZonePx = with(density) { 64.dp.toPx() }
    val autoScrollEdgePx = with(density) { 58.dp.toPx() }

    // Stable per-item UIDs so drag-to-reorder runs 100% locally at 120fps on the stationary LazyColumn
    var nextUid by remember { mutableIntStateOf(queue.size + 1) }
    var localEntries by remember {
        mutableStateOf(
            queue.mapIndexed { idx, song -> QueueRowEntry(uid = (idx + 1).toLong(), song = song) }
        )
    }
    var draggingUid by remember { mutableStateOf<Long?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragPointerY by remember { mutableFloatStateOf(-1f) }
    var editMode by remember { mutableStateOf(false) }

    val latestCurrentIndex by rememberUpdatedState(currentIndex)
    val latestOnMoveItem by rememberUpdatedState(onMoveItem)

    // Sync external queue changes into localEntries as soon as dragging finishes or queue changes
    LaunchedEffect(queue, draggingUid) {
        if (draggingUid != null) return@LaunchedEffect
        val existingMatches = localEntries.size == queue.size &&
            localEntries.indices.all { i -> localEntries[i].song.id == queue[i].id }
        if (!existingMatches) {
            var uidCounter = nextUid
            localEntries = queue.map { song ->
                QueueRowEntry(uid = (uidCounter++).toLong(), song = song)
            }
            nextUid = uidCounter
        }
    }

    val entries = localEntries
    val currentSongId = queue.getOrNull(currentIndex)?.id
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0),
    )

    // Smooth edge auto-scroll while dragging near top or bottom of the list
    LaunchedEffect(draggingUid) {
        val activeUid = draggingUid ?: return@LaunchedEffect
        while (isActive && draggingUid == activeUid) {
            val viewportHeight = listState.layoutInfo.viewportSize.height.toFloat()
            val y = dragPointerY
            if (viewportHeight > 0f && y >= 0f) {
                val scrollDelta = when {
                    y < autoScrollEdgePx -> -((autoScrollEdgePx - y) / autoScrollEdgePx) * 18f
                    y > viewportHeight - autoScrollEdgePx -> ((y - (viewportHeight - autoScrollEdgePx)) / autoScrollEdgePx) * 18f
                    else -> 0f
                }
                if (scrollDelta != 0f) {
                    val consumed = listState.scrollBy(scrollDelta)
                    if (consumed != 0f) {
                        dragOffsetY += consumed
                        // Check if scrolling crossed a row boundary (never above currentIndex + 1!)
                        val minDragIndex = (latestCurrentIndex + 1).coerceAtLeast(0)
                        val curIdx = localEntries.indexOfFirst { it.uid == activeUid }
                        if (curIdx >= minDragIndex) {
                            while (dragOffsetY > rowHeightPx * 0.52f && curIdx + 1 <= localEntries.lastIndex) {
                                val nextList = localEntries.toMutableList()
                                val item = nextList.removeAt(curIdx)
                                nextList.add(curIdx + 1, item)
                                localEntries = nextList
                                dragOffsetY -= rowHeightPx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                break
                            }
                            while (dragOffsetY < -rowHeightPx * 0.52f && curIdx - 1 >= minDragIndex) {
                                val nextList = localEntries.toMutableList()
                                val item = nextList.removeAt(curIdx)
                                nextList.add(curIdx - 1, item)
                                localEntries = nextList
                                dragOffsetY += rowHeightPx
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                break
                            }
                            if (curIdx == minDragIndex && dragOffsetY < 0f) {
                                dragOffsetY = 0f
                            }
                        }
                    }
                }
            }
            delay(16L)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = TuneCloudSheetShape,
        containerColor = Color(0xFF141518),
        sheetGesturesEnabled = draggingUid == null,
        dragHandle = { TuneCloudSheetDragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(600.dp)
                .navigationBarsPadding(),
        ) {
            // Clean Spotify-style Header: "Queue" + "Playing <Album>" + "Edit" pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = tr(R.string.now_playing_queue),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 23.sp,
                        ),
                        color = Color.White,
                    )
                    if (playingContextTitle.isNotBlank()) {
                        Text(
                            text = tr(R.string.queue_playing_from, playingContextTitle),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (editMode && entries.isNotEmpty()) {
                        Surface(
                            onClick = onSaveAsPlaylist,
                            shape = RoundedCornerShape(50),
                            color = dynamicColors.accent.copy(alpha = 0.16f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    tint = dynamicColors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tr(R.string.queue_save_as_playlist),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = dynamicColors.accent,
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = { editMode = !editMode },
                        shape = RoundedCornerShape(50),
                        color = if (editMode) dynamicColors.accent else Color.White.copy(alpha = 0.11f),
                    ) {
                        Text(
                            text = tr(if (editMode) R.string.queue_done else R.string.queue_edit),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (editMode) dynamicColors.onAccent else Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            // Flat, clean Spotify-like Queue List — parent-intercepted 120fps drag (NEVER stolen by sheet/scroll!)
            LazyColumn(
                state = listState,
                userScrollEnabled = draggingUid == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            // Capture down on Initial pass BEFORE LazyColumn or ModalBottomSheet can steal the touch!
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial,
                            )
                            val inHandleZone = down.position.x >= (size.width - handleZonePx)
                            if (!inHandleZone) return@awaitEachGesture

                            val hitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                down.position.y >= info.offset.toFloat() &&
                                    down.position.y <= (info.offset + info.size).toFloat()
                            } ?: return@awaitEachGesture

                            val minDragIndex = (latestCurrentIndex + 1).coerceAtLeast(0)
                            val hitIndex = hitItem.index
                            // Only upcoming tracks below the currently playing track can be reordered
                            if (hitIndex !in localEntries.indices || hitIndex < minDragIndex) {
                                return@awaitEachGesture
                            }

                            val activeUid = localEntries[hitIndex].uid
                            down.consume()
                            draggingUid = activeUid
                            dragStartIndex = hitIndex
                            dragOffsetY = 0f
                            dragPointerY = down.position.y
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val dy = change.positionChange().y
                                    change.consume()
                                    dragPointerY = change.position.y
                                    dragOffsetY += dy

                                    var curIdx = localEntries.indexOfFirst { it.uid == activeUid }
                                    if (curIdx >= minDragIndex) {
                                        while (dragOffsetY > rowHeightPx * 0.52f && curIdx + 1 <= localEntries.lastIndex) {
                                            val nextList = localEntries.toMutableList()
                                            val item = nextList.removeAt(curIdx)
                                            nextList.add(curIdx + 1, item)
                                            localEntries = nextList
                                            curIdx += 1
                                            dragOffsetY -= rowHeightPx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        while (dragOffsetY < -rowHeightPx * 0.52f && curIdx - 1 >= minDragIndex) {
                                            val nextList = localEntries.toMutableList()
                                            val item = nextList.removeAt(curIdx)
                                            nextList.add(curIdx - 1, item)
                                            localEntries = nextList
                                            curIdx -= 1
                                            dragOffsetY += rowHeightPx
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        if (curIdx == minDragIndex && dragOffsetY < 0f) {
                                            dragOffsetY = 0f
                                        }
                                    }
                                }
                            } finally {
                                val endIdx = localEntries.indexOfFirst { it.uid == activeUid }
                                val startIdx = dragStartIndex
                                draggingUid = null
                                dragStartIndex = -1
                                dragOffsetY = 0f
                                dragPointerY = -1f
                                if (startIdx >= minDragIndex && endIdx >= minDragIndex && startIdx != endIdx) {
                                    latestOnMoveItem(startIdx, endIdx)
                                }
                            }
                        }
                    },
                contentPadding = PaddingValues(top = 4.dp, bottom = 10.dp),
            ) {
                itemsIndexed(entries, key = { _, e -> e.uid }) { index, entry ->
                    val song = entry.song
                    val isDragging = draggingUid == entry.uid
                    val isCurrent = !isDragging && index == currentIndex && song.id == currentSongId
                    val isPast = currentIndex >= 0 && index < currentIndex
                    val canDrag = currentIndex < 0 || index > currentIndex

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isDragging) {
                                    Modifier
                                } else {
                                    Modifier.animateItem(
                                        placementSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMedium,
                                        ),
                                    )
                                }
                            )
                            .zIndex(if (isDragging) 30f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                                alpha = if (isPast) 0.48f else 1f
                                shadowElevation = if (isDragging) 22f else 0f
                            }
                            .background(
                                if (isDragging) Color(0xFF23252C) else Color.Transparent
                            )
                            .clickable(enabled = draggingUid == null) { onSelectIndex(index) }
                            .height(64.dp)
                            .padding(start = 18.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (editMode && !isCurrent) {
                            IconButton(
                                onClick = {
                                    localEntries = entries.toMutableList().apply {
                                        if (index in indices) removeAt(index)
                                    }
                                    onRemoveItem(index)
                                },
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RemoveCircleOutline,
                                    contentDescription = tr(R.string.queue_remove),
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                        }

                        CoverArtwork(
                            coverArtId = song.coverArtId,
                            coverArtUrl = coverUrlProvider(song.coverArtId),
                            contentDescription = song.title,
                            shape = RoundedCornerShape(7.dp),
                            sizePx = 180,
                            modifier = Modifier.size(48.dp),
                        )

                        Spacer(Modifier.width(14.dp))

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (isCurrent) {
                                    AnimatedEqBars(
                                        isPlaying = isPlaying,
                                        color = dynamicColors.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 15.5.sp,
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (isCurrent) dynamicColors.accent else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        if (isCurrent) {
                            Surface(
                                onClick = onTogglePlayPause,
                                shape = CircleShape,
                                color = Color.White,
                                contentColor = Color(0xFF0E0F12),
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = tr(if (isPlaying) R.string.common_pause else R.string.common_play),
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        } else if (canDrag) {
                            Box(
                                modifier = Modifier.size(44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = tr(R.string.queue_drag),
                                    tint = if (isDragging) Color.White else Color.White.copy(alpha = 0.56f),
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        } else {
                            Spacer(Modifier.width(12.dp))
                        }
                    }
                }
            }

            // Bottom 3-Button Action Bar (Shuffle / Repeat / Timer) anchored cleanly at bottom
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141518))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QueueBottomActionTile(
                    icon = Icons.Rounded.Shuffle,
                    label = tr(R.string.common_shuffle),
                    active = shuffleEnabled,
                    accentColor = dynamicColors.accent,
                    onClick = onToggleShuffle,
                    modifier = Modifier.weight(1f),
                )
                QueueBottomActionTile(
                    icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    label = tr(R.string.common_repeat),
                    active = repeatMode != RepeatMode.OFF,
                    accentColor = dynamicColors.accent,
                    onClick = onCycleRepeat,
                    modifier = Modifier.weight(1f),
                )
                QueueBottomActionTile(
                    icon = Icons.Rounded.Timer,
                    label = if (sleepTimerRemainingMs != null) {
                        formatDurationMs(sleepTimerRemainingMs)
                    } else {
                        tr(R.string.queue_timer_short)
                    },
                    active = sleepTimerRemainingMs != null,
                    accentColor = dynamicColors.accent,
                    onClick = onOpenSleepTimer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun QueueBottomActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) accentColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
        label = "queueTileBg",
    )
    val fg by animateColorAsState(
        targetValue = if (active) accentColor else Color.White.copy(alpha = 0.88f),
        label = "queueTileFg",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = modifier.height(64.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                ),
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SleepTimerSheet(
    remainingMs: Long?,
    onSelectMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val hairline = LocalHairlineBorder.current
    val haptic = LocalHapticFeedback.current
    val presets = listOf(15, 30, 45, 60)
    var selectedMinutes by remember {
        mutableIntStateOf(
            remainingMs?.let { ((it / 60_000L).toInt().coerceIn(5, 120) / 5) * 5 }?.coerceAtLeast(5) ?: 30
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = TuneCloudSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { TuneCloudSheetDragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = tr(R.string.sleep_timer_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                        text = if (remainingMs != null) {
                            tr(R.string.sleep_timer_remaining, formatDurationMs(remainingMs))
                        } else {
                            tr(R.string.sleep_timer_subtitle)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (remainingMs != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            // Expressive Slider Card with Live Tabular Time Readout
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.8.dp, hairline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = tr(R.string.sleep_timer_minutes, selectedMinutes),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 30.sp,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Slider(
                        value = selectedMinutes.toFloat(),
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(5, 120)
                            if (snapped != selectedMinutes) {
                                selectedMinutes = snapped
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        valueRange = 5f..120f,
                        steps = 22,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "5m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                        Text(
                            text = "60m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                        Text(
                            text = "120m",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // Quick-snap presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presets.forEach { mins ->
                            val active = selectedMinutes == mins
                            val bg by animateColorAsState(
                                targetValue = if (active) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                label = "sleepPresetBg",
                            )
                            Surface(
                                onClick = {
                                    selectedMinutes = mins
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = bg,
                                border = BorderStroke(
                                    0.8.dp,
                                    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else hairline,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${mins}m",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (remainingMs != null) {
                    Button(
                        onClick = { onSelectMinutes(null) },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                    ) {
                        Text(tr(R.string.sleep_timer_disable), style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = { onSelectMinutes(selectedMinutes) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Text(
                        text = tr(R.string.sleep_timer_start, selectedMinutes),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
