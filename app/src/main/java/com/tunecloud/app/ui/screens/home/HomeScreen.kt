package com.tunecloud.app.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.Album
import com.tunecloud.app.domain.model.AlbumListType
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.LibraryRepository
import com.tunecloud.app.player.PlaybackSource
import com.tunecloud.app.player.PlaybackSourceType
import com.tunecloud.app.player.PlayerController
import com.tunecloud.app.ui.components.AlbumCard
import com.tunecloud.app.ui.components.ConnectionErrorState
import com.tunecloud.app.ui.components.CoverArtwork
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.components.SectionHeaderRow
import com.tunecloud.app.ui.components.TuneCloudLogoMark
import com.tunecloud.app.ui.components.expressiveClickable
import com.tunecloud.app.ui.components.formatDurationSec
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import com.tunecloud.app.ui.theme.rememberDynamicPlayerColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val spotlightAlbum: Album? = null,
    val onRepeatAlbums: List<Album> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val newestAlbums: List<Album> = emptyList(),
    val frequentAlbums: List<Album> = emptyList(),
    val randomAlbums: List<Album> = emptyList(),
    val starredAlbums: List<Album> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val authRepository: AuthRepository,
    private val playerController: PlayerController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadHome(isRefresh = false)
        playerController.restoreRemoteQueueIfEmpty()
        viewModelScope.launch {
            authRepository.serverConfig
                .filterNotNull()
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    loadHome(isRefresh = false)
                }
        }
    }

    fun coverUrl(coverArtId: String?, size: Int = 500): String? =
        authRepository.buildCoverArtUrl(coverArtId, size)

    fun loadHome(isRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.newestAlbums.isEmpty(),
                    isRefreshing = isRefresh,
                    error = null,
                )
            }
            try {
                coroutineScope {
                    val recentDeferred = async { libraryRepository.getAlbumList(AlbumListType.RECENT, 16) }
                    val newestDeferred = async { libraryRepository.getAlbumList(AlbumListType.NEWEST, 16) }
                    val frequentDeferred = async { libraryRepository.getAlbumList(AlbumListType.FREQUENT, 16) }
                    val randomDeferred = async { libraryRepository.getAlbumList(AlbumListType.RANDOM, 16) }
                    val starredDeferred = async { libraryRepository.getAlbumList(AlbumListType.STARRED, 16) }

                    val recent = recentDeferred.await().getOrDefault(emptyList())
                    val newest = newestDeferred.await().getOrDefault(emptyList())
                    val frequent = frequentDeferred.await().getOrDefault(emptyList())
                    val random = randomDeferred.await().getOrDefault(emptyList())
                    val starred = starredDeferred.await().getOrDefault(emptyList())

                    // Build compact 2x4 "On repeat" tile set (7 albums + 1 Liked Songs tile)
                    val onRepeat = (frequent + recent + newest)
                        .distinctBy { it.id }
                        .take(7)

                    val spotlight = random.firstOrNull()
                        ?: newest.firstOrNull()
                        ?: recent.firstOrNull()

                    val allEmpty = recent.isEmpty() && newest.isEmpty() && random.isEmpty()
                    val firstError = if (allEmpty) newestDeferred.await().exceptionOrNull()?.message else null

                    _uiState.update { prev ->
                        val hadContent = prev.onRepeatAlbums.isNotEmpty() ||
                            prev.recentAlbums.isNotEmpty() ||
                            prev.newestAlbums.isNotEmpty() ||
                            prev.randomAlbums.isNotEmpty()
                        if (allEmpty && firstError != null && hadContent) {
                            // Preserve previously loaded albums on a failed pull-to-refresh; show inline retry banner!
                            prev.copy(
                                isLoading = false,
                                isRefreshing = false,
                                error = firstError,
                            )
                        } else {
                            prev.copy(
                                isLoading = false,
                                isRefreshing = false,
                                spotlightAlbum = spotlight,
                                onRepeatAlbums = onRepeat,
                                recentAlbums = recent,
                                newestAlbums = newest,
                                frequentAlbums = frequent,
                                randomAlbums = random,
                                starredAlbums = starred,
                                error = firstError,
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, isRefreshing = false, error = e.message)
                }
            }
        }
    }

    fun rerollSpotlight() {
        val current = _uiState.value
        val pool = (current.randomAlbums + current.newestAlbums + current.frequentAlbums)
            .distinctBy { it.id }
            .filter { it.id != current.spotlightAlbum?.id }
        if (pool.isNotEmpty()) {
            _uiState.update { it.copy(spotlightAlbum = pool.random()) }
        } else {
            viewModelScope.launch {
                libraryRepository.getAlbumList(AlbumListType.RANDOM, 12).onSuccess { fresh ->
                    fresh.firstOrNull()?.let { pick ->
                        _uiState.update { it.copy(spotlightAlbum = pick, randomAlbums = fresh) }
                    }
                }
            }
        }
    }

    fun playAlbum(albumId: String, shuffle: Boolean = false) {
        viewModelScope.launch {
            libraryRepository.getAlbum(albumId).onSuccess { album ->
                if (album.songs.isNotEmpty()) {
                    playerController.playSongs(
                        album.songs,
                        startIndex = 0,
                        shuffle = shuffle,
                        source = PlaybackSource(PlaybackSourceType.ALBUM, album.title, album.id),
                    )
                }
            }
        }
    }

    fun playLikedSongs() {
        viewModelScope.launch {
            libraryRepository.getStarred().onSuccess { starred ->
                if (starred.songs.isNotEmpty()) {
                    playerController.playSongs(
                        starred.songs,
                        startIndex = 0,
                        shuffle = false,
                        source = PlaybackSource(PlaybackSourceType.FAVORITES, ""),
                    )
                } else {
                    playRandomMix()
                }
            }
        }
    }

    fun playRandomMix() {
        viewModelScope.launch {
            libraryRepository.getRandomSongs(50).onSuccess { songs ->
                if (songs.isNotEmpty()) {
                    playerController.playSongs(
                        songs,
                        startIndex = 0,
                        source = PlaybackSource(PlaybackSourceType.MIX, ""),
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditConnection: () -> Unit = onOpenSettings,
    bottomContentPadding: PaddingValues,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { viewModel.loadHome(isRefresh = true) },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.isLoading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveLoader()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                // Header with authentic TuneCloud 3-bar emblem
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TuneCloudLogoMark(
                                barColor = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(30.dp),
                            )
                            Text(
                                text = "TuneCloud",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = viewModel::playRandomMix,
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.8.dp, LocalHairlineBorder.current),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = tr(R.string.home_mix),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            Surface(
                                onClick = onOpenSettings,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.8.dp, LocalHairlineBorder.current),
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = tr(R.string.home_settings),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                val hasHomeContent = state.onRepeatAlbums.isNotEmpty() ||
                    state.recentAlbums.isNotEmpty() ||
                    state.newestAlbums.isNotEmpty() ||
                    state.randomAlbums.isNotEmpty()

                state.error?.let { err ->
                    item(key = "error") {
                        if (!hasHomeContent) {
                            ConnectionErrorState(
                                errorDetail = err,
                                onRetry = { viewModel.loadHome(isRefresh = true) },
                                onEditConnection = onEditConnection,
                            )
                        } else {
                            Surface(
                                onClick = { viewModel.loadHome(isRefresh = true) },
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "${tr(R.string.offline_title)} · ${tr(R.string.offline_retry)}",
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // Authentic TuneCloud Mobile "On repeat" compact 2x4 quick grid
                if (state.onRepeatAlbums.isNotEmpty()) {
                    item(key = "on_repeat") {
                        OnRepeatCompactGrid(
                            albums = state.onRepeatAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 200) },
                            onLikedClick = onOpenFavorites,
                            onAlbumClick = onOpenAlbum,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }

                // Authentic TuneCloud Mobile "Album of the moment" card with dice reroll
                state.spotlightAlbum?.let { spotlight ->
                    item(key = "spotlight") {
                        AlbumOfTheMomentCard(
                            album = spotlight,
                            coverUrl = viewModel.coverUrl(spotlight.coverArtId, 600),
                            onPlay = { viewModel.playAlbum(spotlight.id, shuffle = false) },
                            onShuffle = { viewModel.playAlbum(spotlight.id, shuffle = true) },
                            onOpen = { onOpenAlbum(spotlight.id) },
                            onReroll = viewModel::rerollSpotlight,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        )
                    }
                }

                // "Jump back in" + View library link
                if (state.recentAlbums.isNotEmpty()) {
                    item(key = "recent") {
                        AlbumCarouselSection(
                            title = tr(R.string.home_recently_played),
                            icon = Icons.Rounded.History,
                            actionLabel = tr(R.string.nav_library),
                            onActionClick = onOpenLibrary,
                            albums = state.recentAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 480) },
                            onAlbumClick = onOpenAlbum,
                        )
                    }
                }

                if (state.newestAlbums.isNotEmpty()) {
                    item(key = "newest") {
                        AlbumCarouselSection(
                            title = tr(R.string.home_recently_added),
                            icon = Icons.Rounded.NewReleases,
                            albums = state.newestAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 480) },
                            onAlbumClick = onOpenAlbum,
                        )
                    }
                }

                if (state.frequentAlbums.isNotEmpty()) {
                    item(key = "frequent") {
                        AlbumCarouselSection(
                            title = tr(R.string.home_most_played),
                            icon = Icons.AutoMirrored.Rounded.TrendingUp,
                            albums = state.frequentAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 480) },
                            onAlbumClick = onOpenAlbum,
                        )
                    }
                }

                if (state.randomAlbums.isNotEmpty()) {
                    item(key = "random") {
                        AlbumCarouselSection(
                            title = tr(R.string.home_rediscover),
                            icon = Icons.Rounded.AutoAwesome,
                            albums = state.randomAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 480) },
                            onAlbumClick = onOpenAlbum,
                        )
                    }
                }

                if (state.starredAlbums.isNotEmpty()) {
                    item(key = "starred") {
                        AlbumCarouselSection(
                            title = tr(R.string.home_starred_albums),
                            icon = Icons.Rounded.Favorite,
                            albums = state.starredAlbums,
                            coverUrlProvider = { viewModel.coverUrl(it, 480) },
                            onAlbumClick = onOpenAlbum,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnRepeatCompactGrid(
    albums: List<Album>,
    coverUrlProvider: (String?) -> String?,
    onLikedClick: () -> Unit,
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hairline = LocalHairlineBorder.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = tr(R.string.home_on_repeat),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // Pair up Liked Songs + up to 7 albums into 2-column rows
        val itemsList: List<Album?> = buildList {
            add(null) // Liked Songs tile
            addAll(albums.take(7))
        }
        val rows = itemsList.chunked(2)

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { album ->
                        if (album == null) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .expressiveClickable(pressedScale = 0.96f, hapticEnabled = true, onClick = onLikedClick),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.8.dp, hairline),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(
                                                        MaterialTheme.colorScheme.primaryContainer,
                                                        MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    )
                                                )
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Favorite,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = tr(R.string.home_favorites),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(end = 10.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .expressiveClickable(pressedScale = 0.96f, onClick = { onAlbumClick(album.id) }),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(0.8.dp, hairline),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CoverArtwork(
                                        coverArtId = album.coverArtId,
                                        coverArtUrl = coverUrlProvider(album.coverArtId),
                                        contentDescription = album.title,
                                        shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
                                        sizePx = 180,
                                        modifier = Modifier.size(54.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = album.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(end = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumOfTheMomentCard(
    album: Album,
    coverUrl: String?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onOpen: () -> Unit,
    onReroll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artColors = rememberDynamicPlayerColors(
        coverArtId = album.coverArtId,
        coverArtUrl = coverUrl,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .expressiveClickable(pressedScale = 0.985f, onClick = onOpen),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, artColors.hairlineBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            artColors.surfaceContainer,
                            artColors.orbPrimary.copy(alpha = 0.24f),
                        )
                    )
                )
                .padding(18.dp),
        ) {
            AnimatedContent(
                targetState = album,
                transitionSpec = {
                    (fadeIn() + scaleIn(
                        initialScale = 0.95f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )) togetherWith (fadeOut() + scaleOut(targetScale = 0.95f))
                },
                label = "spotlightContent",
            ) { currentAlbum ->
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(12.dp)
                                        .height(2.dp)
                                        .clip(CircleShape)
                                        .background(artColors.accent),
                                )
                                Text(
                                    text = tr(R.string.home_album_of_moment),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = artColors.onSurfaceVariant,
                                )
                                IconButton(
                                    onClick = onReroll,
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Casino,
                                        contentDescription = tr(R.string.home_reroll_album),
                                        tint = artColors.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }

                            Text(
                                text = currentAlbum.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = artColors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Text(
                                text = listOfNotNull(
                                    currentAlbum.artist.takeIf { it.isNotBlank() },
                                    currentAlbum.year?.toString(),
                                    currentAlbum.durationSec.takeIf { it > 0 }?.let(::formatDurationSec),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = artColors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.12f)),
                            shadowElevation = 10.dp,
                        ) {
                            CoverArtwork(
                                coverArtId = currentAlbum.coverArtId,
                                coverArtUrl = coverUrl,
                                contentDescription = currentAlbum.title,
                                shape = RoundedCornerShape(18.dp),
                                sizePx = 540,
                                modifier = Modifier.size(108.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onPlay,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFECEEF6),
                                contentColor = Color(0xFF0B0B0E),
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(tr(R.string.common_listen), style = MaterialTheme.typography.labelLarge)
                        }

                        Surface(
                            onClick = onShuffle,
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                            modifier = Modifier.height(42.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = tr(R.string.home_mix),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = tr(R.string.home_open_album),
                            tint = artColors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumCarouselSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    albums: List<Album>,
    coverUrlProvider: (String?) -> String?,
    onAlbumClick: (String) -> Unit,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeaderRow(
            title = title,
            icon = icon,
            actionLabel = actionLabel,
            onActionClick = onActionClick,
            modifier = Modifier.padding(horizontal = 18.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(
                    album = album,
                    coverUrl = coverUrlProvider(album.coverArtId),
                    onClick = { onAlbumClick(album.id) },
                    modifier = Modifier.width(150.dp),
                )
            }
        }
    }
}
