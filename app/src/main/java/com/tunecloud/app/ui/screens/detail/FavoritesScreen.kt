package com.tunecloud.app.ui.screens.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.ArtistRef
import com.tunecloud.app.domain.model.Playlist
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.LibraryRepository
import com.tunecloud.app.player.PlaybackSource
import com.tunecloud.app.player.PlaybackSourceType
import com.tunecloud.app.player.PlayerController
import com.tunecloud.app.ui.components.AddToPlaylistDialog
import com.tunecloud.app.ui.components.ArtistPickerBottomSheet
import com.tunecloud.app.ui.components.ConnectionErrorState
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.components.SongActionsBottomSheet
import com.tunecloud.app.ui.components.SongListRow
import com.tunecloud.app.ui.components.formatDurationSec
import com.tunecloud.app.ui.components.resolveArtistChoices
import com.tunecloud.app.ui.theme.tr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavoritesUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val songs: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val filterText: String = "",
    val error: String? = null,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val authRepository: AuthRepository,
    val playerController: PlayerController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    fun coverUrl(id: String?, size: Int = 240): String? = authRepository.buildCoverArtUrl(id, size)

    fun load(isRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = !isRefresh && it.songs.isEmpty(),
                    isRefreshing = isRefresh,
                    error = null,
                )
            }
            libraryRepository.getStarred().fold(
                onSuccess = { starred ->
                    _uiState.update {
                        it.copy(
                            songs = starred.songs,
                            isLoading = false,
                            isRefreshing = false,
                            error = null,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isRefreshing = false,
                            error = e.message,
                        )
                    }
                },
            )
            libraryRepository.getPlaylists().onSuccess { pls ->
                _uiState.update { it.copy(playlists = pls) }
            }
        }
    }

    fun onFilterChange(text: String) {
        _uiState.update { it.copy(filterText = text) }
    }

    fun toggleSongStar(song: Song) {
        val next = !song.starred
        val previousSongs = _uiState.value.songs
        _uiState.update { st ->
            st.copy(
                songs = if (!next) {
                    st.songs.filterNot { it.id == song.id }
                } else {
                    st.songs.map { if (it.id == song.id) it.copy(starred = true) else it }
                }
            )
        }
        playerController.updateSongStarState(song.id, next)
        viewModelScope.launch {
            val res = libraryRepository.toggleStar(songId = song.id, currentlyStarred = song.starred)
            if (res.isFailure) {
                _uiState.update { it.copy(songs = previousSongs) }
                playerController.updateSongStarState(song.id, song.starred)
            }
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch {
            libraryRepository.addSongsToPlaylist(playlistId, listOf(songId))
        }
    }

    fun createPlaylistWithSong(name: String, songId: String) {
        viewModelScope.launch {
            libraryRepository.createPlaylist(name, listOf(songId)).onSuccess {
                libraryRepository.getPlaylists().onSuccess { pls ->
                    _uiState.update { it.copy(playlists = pls) }
                }
            }
        }
    }

    fun resolveArtistAndOpen(ref: ArtistRef, onOpenArtist: (String) -> Unit) {
        if (!ref.id.isNullOrBlank()) {
            onOpenArtist(ref.id)
            return
        }
        viewModelScope.launch {
            libraryRepository.resolveArtistIdByName(ref.name)?.let(onOpenArtist)
        }
    }
}

@Composable
fun FavoritesScreen(
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onEditConnection: (() -> Unit)? = null,
    bottomContentPadding: PaddingValues,
    viewModel: FavoritesViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { viewModel.load(isRefresh = false) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback by viewModel.playerController.state.collectAsStateWithLifecycle()
    var activeSongMenuId by remember { mutableStateOf<String?>(null) }
    var songForPlaylist by remember { mutableStateOf<Song?>(null) }
    var artistPickerChoices by remember { mutableStateOf<List<ArtistRef>?>(null) }

    val q = state.filterText.trim()
    val filteredSongs = remember(state.songs, q) {
        if (q.isEmpty()) state.songs
        else state.songs.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.album.contains(q, ignoreCase = true)
        }
    }
    val totalDurationSec = remember(state.songs) { state.songs.sumOf { it.durationSec } }
    val favoritesSource = remember { PlaybackSource(PlaybackSourceType.FAVORITES, "") }

    val heroAccent = Color(0xFFB5A3FF)
    val heroTop = Color(0xFF422C94)
    val heroMid = Color(0xFF211648)

    if (state.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ExpressiveLoader()
        }
        return
    }

    if (state.error != null && state.songs.isEmpty()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Surface(
                    onClick = onBack,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr(R.string.common_back))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomContentPadding.calculateBottomPadding()),
                contentAlignment = Alignment.Center,
            ) {
                ConnectionErrorState(
                    errorDetail = state.error,
                    onRetry = { viewModel.load(isRefresh = true) },
                    onEditConnection = onEditConnection,
                )
            }
        }
        return
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = { viewModel.load(isRefresh = true) },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "fav_header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    heroTop.copy(alpha = 0.72f),
                                    heroMid.copy(alpha = 0.56f),
                                    MaterialTheme.colorScheme.background,
                                )
                            )
                        )
                        .padding(bottom = 18.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = onBack,
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.28f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = tr(R.string.common_back),
                                        tint = Color.White,
                                    )
                                }
                            }
                        }

                        // Spotify-style translucent inline search bar
                        if (state.songs.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.10f),
                                border = BorderStroke(0.7.dp, Color.White.copy(alpha = 0.12f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(42.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.78f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        if (state.filterText.isEmpty()) {
                                            Text(
                                                text = tr(R.string.favorites_search_placeholder),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Color.White.copy(alpha = 0.65f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        BasicTextField(
                                            value = state.filterText,
                                            onValueChange = viewModel::onFilterChange,
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                color = Color.White,
                                            ),
                                            cursorBrush = SolidColor(heroAccent),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (state.filterText.isNotEmpty()) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = tr(R.string.common_clear),
                                            tint = Color.White.copy(alpha = 0.78f),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable { viewModel.onFilterChange("") },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                        } else {
                            Spacer(Modifier.height(10.dp))
                        }

                        // Spotify Liked Songs title block with heart emblem
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                Color(0xFF5D3FD3),
                                                Color(0xFF9C7CF8),
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Favorite,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(R.string.favorites_title),
                                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = buildString {
                                        append(tr(R.string.common_tracks_count, state.songs.size))
                                        if (totalDurationSec > 0) {
                                            append(" · ${formatDurationSec(totalDurationSec)}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.72f),
                                )
                            }
                        }

                        Spacer(Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    viewModel.playerController.playSongs(
                                        filteredSongs,
                                        startIndex = 0,
                                        shuffle = false,
                                        source = favoritesSource,
                                    )
                                },
                                enabled = filteredSongs.isNotEmpty(),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = heroAccent,
                                    contentColor = Color(0xFF140D2E),
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(tr(R.string.common_play), style = MaterialTheme.typography.labelLarge)
                            }
                            Surface(
                                onClick = {
                                    viewModel.playerController.playSongs(
                                        filteredSongs,
                                        startIndex = 0,
                                        shuffle = true,
                                        source = favoritesSource,
                                    )
                                },
                                enabled = filteredSongs.isNotEmpty(),
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shuffle,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = tr(R.string.common_shuffle),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filteredSongs.isEmpty()) {
                item(key = "fav_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(44.dp),
                        )
                        Text(
                            text = if (q.isNotEmpty()) {
                                tr(R.string.search_empty, q)
                            } else {
                                tr(R.string.favorites_empty_title)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        if (q.isEmpty()) {
                            Text(
                                text = tr(R.string.favorites_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(filteredSongs, key = { idx, s -> "${s.id}_$idx" }) { index, song ->
                    SongListRow(
                        song = song,
                        coverUrl = viewModel.coverUrl(song.coverArtId, 200),
                        isCurrent = playback.currentSong?.id == song.id,
                        isPlaying = playback.isPlaying,
                        showDivider = index < filteredSongs.lastIndex,
                        onClick = {
                            viewModel.playerController.playSongs(
                                filteredSongs,
                                startIndex = index,
                                shuffle = false,
                                source = favoritesSource,
                            )
                        },
                        onMoreClick = { activeSongMenuId = song.id },
                        onToggleStar = { viewModel.toggleSongStar(song) },
                        onSwipeToQueue = { viewModel.playerController.enqueueNext(song) },
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .animateItem(),
                    )
                }
            }
        }
    }

    activeSongMenuId?.let { id -> state.songs.firstOrNull { it.id == id } }?.let { song ->
        SongActionsBottomSheet(
            song = song,
            coverUrl = viewModel.coverUrl(song.coverArtId, 240),
            onDismiss = { activeSongMenuId = null },
            onPlayNext = { viewModel.playerController.playNext(song) },
            onAddToQueue = { viewModel.playerController.addToQueue(song) },
            onToggleStar = { viewModel.toggleSongStar(song) },
            onAddToPlaylist = { songForPlaylist = song },
            onOpenAlbum = song.albumId?.let { id -> { onOpenAlbum(id) } },
            onOpenArtist = if (song.artist.isNotBlank() || !song.artistId.isNullOrBlank()) {
                {
                    val choices = resolveArtistChoices(
                        artistText = song.artist,
                        primaryArtistId = song.artistId,
                        knownRefs = song.artists,
                    )
                    when {
                        choices.size > 1 -> artistPickerChoices = choices
                        choices.size == 1 -> viewModel.resolveArtistAndOpen(choices.first(), onOpenArtist)
                        !song.artistId.isNullOrBlank() -> onOpenArtist(song.artistId)
                    }
                }
            } else {
                null
            },
        )
    }

    songForPlaylist?.let { song ->
        AddToPlaylistDialog(
            playlists = state.playlists,
            onDismiss = { songForPlaylist = null },
            onSelectPlaylist = { pl -> viewModel.addSongToPlaylist(pl.id, song.id) },
            onCreatePlaylist = { name -> viewModel.createPlaylistWithSong(name, song.id) },
            coverUrlProvider = { viewModel.coverUrl(it, 200) },
        )
    }

    artistPickerChoices?.let { choices ->
        ArtistPickerBottomSheet(
            artists = choices,
            coverUrlProvider = { viewModel.coverUrl(it, 240) },
            onSelect = { ref -> viewModel.resolveArtistAndOpen(ref, onOpenArtist) },
            onDismiss = { artistPickerChoices = null },
        )
    }
}
