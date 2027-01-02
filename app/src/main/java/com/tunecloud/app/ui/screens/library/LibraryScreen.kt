package com.tunecloud.app.ui.screens.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.tunecloud.app.ui.theme.localizedLabel
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.ArtistSortType
import com.tunecloud.app.domain.model.GridDensity
import com.tunecloud.app.domain.model.Playlist
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.model.TrackRowStyle
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.LibraryRepository
import com.tunecloud.app.domain.repository.SettingsRepository
import com.tunecloud.app.player.PlaybackSource
import com.tunecloud.app.player.PlaybackSourceType
import com.tunecloud.app.player.PlayerController
import com.tunecloud.app.ui.components.AddToPlaylistDialog
import com.tunecloud.app.ui.components.AlbumCard
import com.tunecloud.app.ui.components.ArtistCard
import com.tunecloud.app.ui.components.ConnectionErrorState
import com.tunecloud.app.ui.components.CoverArtwork
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.components.PlaylistActionsBottomSheet
import com.tunecloud.app.ui.components.SongActionsBottomSheet
import com.tunecloud.app.ui.components.SongListRow
import com.tunecloud.app.ui.components.TuneCloudChoiceSheet
import com.tunecloud.app.ui.components.TuneCloudConfirmSheet
import com.tunecloud.app.ui.components.TuneCloudTextInputSheet
import com.tunecloud.app.ui.components.expressiveClickable
import com.tunecloud.app.ui.components.formatDurationSec
import com.tunecloud.app.ui.theme.LocalDesignSettings
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class LibraryTab(val label: String) {
    ALBUMS("Альбомы"),
    ARTISTS("Артисты"),
    SONGS("Треки"),
    PLAYLISTS("Плейлисты"),
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.ALBUMS,
    val filterText: String = "",
    val albumSort: AlbumListType = AlbumListType.MOST_TRACKS,
    val artistSort: ArtistSortType = ArtistSortType.MOST_TRACKS,
    val gridDensity: GridDensity = GridDensity.STANDARD,
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val songs: List<Song> = emptyList(),
    val showStarredSongsOnly: Boolean = false,
    val playlists: List<Playlist> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val authRepository: AuthRepository,
    private val settingsRepository: SettingsRepository,
    val playerController: PlayerController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var albumsJob: Job? = null
    private var artistsJob: Job? = null
    private var songsJob: Job? = null
    private var playlistsJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(gridDensity = settings.gridDensity) }
            }
        }
        loadAlbums()
        loadPlaylists()
        viewModelScope.launch {
            authRepository.serverConfig
                .filterNotNull()
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    retryActiveTab()
                    loadPlaylists()
                }
        }
    }

    fun retryActiveTab() {
        when (_uiState.value.selectedTab) {
            LibraryTab.ALBUMS -> loadAlbums()
            LibraryTab.ARTISTS -> loadArtists()
            LibraryTab.SONGS -> loadSongs()
            LibraryTab.PLAYLISTS -> loadPlaylists()
        }
    }

    fun coverUrl(id: String?, size: Int = 480): String? = authRepository.buildCoverArtUrl(id, size)

    fun onFilterChange(text: String) {
        _uiState.update { it.copy(filterText = text) }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab, filterText = "") }
        when (tab) {
            LibraryTab.ALBUMS -> if (_uiState.value.albums.isEmpty()) loadAlbums()
            LibraryTab.ARTISTS -> if (_uiState.value.artists.isEmpty()) loadArtists()
            LibraryTab.SONGS -> if (_uiState.value.songs.isEmpty()) loadSongs()
            LibraryTab.PLAYLISTS -> loadPlaylists()
        }
    }

    fun selectAlbumSort(sort: AlbumListType) {
        _uiState.update { it.copy(albumSort = sort) }
        loadAlbums(sort)
    }

    fun selectArtistSort(sort: ArtistSortType) {
        _uiState.update { it.copy(artistSort = sort) }
    }

    fun toggleGridDensity() {
        val next = if (_uiState.value.gridDensity == GridDensity.STANDARD) {
            GridDensity.COMPACT
        } else {
            GridDensity.STANDARD
        }
        viewModelScope.launch { settingsRepository.setGridDensity(next) }
    }

    fun toggleStarredSongsFilter(starredOnly: Boolean) {
        _uiState.update { it.copy(showStarredSongsOnly = starredOnly) }
        loadSongs(starredOnly)
    }

    fun loadAlbums(sort: AlbumListType = _uiState.value.albumSort) {
        albumsJob?.cancel()
        albumsJob = viewModelScope.launch {
            _uiState.update {
                if (it.selectedTab == LibraryTab.ALBUMS) it.copy(isLoading = true, error = null) else it
            }
            libraryRepository.getAlbumList(sort, size = 160).fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            albums = list,
                            isLoading = if (it.selectedTab == LibraryTab.ALBUMS) false else it.isLoading,
                            error = if (it.selectedTab == LibraryTab.ALBUMS) null else it.error,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        if (it.selectedTab == LibraryTab.ALBUMS) it.copy(isLoading = false, error = e.message) else it
                    }
                },
            )
        }
    }

    fun loadArtists() {
        artistsJob?.cancel()
        artistsJob = viewModelScope.launch {
            _uiState.update {
                if (it.selectedTab == LibraryTab.ARTISTS) it.copy(isLoading = true, error = null) else it
            }
            libraryRepository.getArtists().fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            artists = list,
                            isLoading = if (it.selectedTab == LibraryTab.ARTISTS) false else it.isLoading,
                            error = if (it.selectedTab == LibraryTab.ARTISTS) null else it.error,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        if (it.selectedTab == LibraryTab.ARTISTS) it.copy(isLoading = false, error = e.message) else it
                    }
                },
            )
        }
    }

    fun loadSongs(starredOnly: Boolean = _uiState.value.showStarredSongsOnly) {
        songsJob?.cancel()
        songsJob = viewModelScope.launch {
            _uiState.update {
                if (it.selectedTab == LibraryTab.SONGS) it.copy(isLoading = true, error = null) else it
            }
            val result = if (starredOnly) {
                libraryRepository.getStarred().map { it.songs }
            } else {
                libraryRepository.getRandomSongs(size = 80)
            }
            result.fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            songs = list,
                            isLoading = if (it.selectedTab == LibraryTab.SONGS) false else it.isLoading,
                            error = if (it.selectedTab == LibraryTab.SONGS) null else it.error,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        if (it.selectedTab == LibraryTab.SONGS) it.copy(isLoading = false, error = e.message) else it
                    }
                },
            )
        }
    }

    fun loadPlaylists() {
        playlistsJob?.cancel()
        playlistsJob = viewModelScope.launch {
            if (_uiState.value.selectedTab == LibraryTab.PLAYLISTS) {
                _uiState.update { it.copy(isLoading = true, error = null) }
            }
            libraryRepository.getPlaylists().fold(
                onSuccess = { list ->
                    _uiState.update {
                        it.copy(
                            playlists = list,
                            isLoading = if (it.selectedTab == LibraryTab.PLAYLISTS) false else it.isLoading,
                            error = if (it.selectedTab == LibraryTab.PLAYLISTS) null else it.error,
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        if (it.selectedTab == LibraryTab.PLAYLISTS) it.copy(isLoading = false, error = e.message) else it
                    }
                },
            )
        }
    }

    fun createPlaylist(name: String, songIds: List<String> = emptyList()) {
        if (name.isBlank()) return
        viewModelScope.launch {
            libraryRepository.createPlaylist(name, songIds).onSuccess {
                loadPlaylists()
            }
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch {
            libraryRepository.addSongsToPlaylist(playlistId, listOf(songId)).onSuccess {
                loadPlaylists()
            }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            libraryRepository.deletePlaylist(playlistId).onSuccess {
                loadPlaylists()
            }
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            libraryRepository.renamePlaylist(playlistId, newName.trim()).onSuccess {
                loadPlaylists()
            }
        }
    }

    fun playPlaylist(playlist: Playlist, shuffle: Boolean) {
        viewModelScope.launch {
            libraryRepository.getPlaylist(playlist.id).onSuccess { full ->
                if (full.songs.isNotEmpty()) {
                    playerController.playSongs(
                        full.songs,
                        startIndex = 0,
                        shuffle = shuffle,
                        source = PlaybackSource(PlaybackSourceType.PLAYLIST, full.name, full.id),
                    )
                }
            }
        }
    }

    fun addPlaylistToQueue(playlist: Playlist) {
        viewModelScope.launch {
            libraryRepository.getPlaylist(playlist.id).onSuccess { full ->
                if (full.songs.isNotEmpty()) {
                    playerController.addSongsToQueue(full.songs)
                }
            }
        }
    }

    fun toggleSongStar(song: Song) {
        val next = !song.starred
        _uiState.update { st ->
            st.copy(songs = st.songs.map { if (it.id == song.id) it.copy(starred = next) else it })
        }
        playerController.updateSongStarState(song.id, next)
        viewModelScope.launch {
            val result = libraryRepository.toggleStar(songId = song.id, currentlyStarred = song.starred)
            if (result.isFailure) {
                _uiState.update { st ->
                    st.copy(songs = st.songs.map { if (it.id == song.id) it.copy(starred = song.starred) else it })
                }
                playerController.updateSongStarState(song.id, song.starred)
            }
        }
    }
}

@Composable
fun LibraryScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onEditConnection: (() -> Unit)? = null,
    bottomContentPadding: PaddingValues,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playerController.state.collectAsStateWithLifecycle()
    val hairline = LocalHairlineBorder.current
    val designSettings = LocalDesignSettings.current

    var activeSongMenuId by remember { mutableStateOf<String?>(null) }
    var songForPlaylistDialog by remember { mutableStateOf<Song?>(null) }
    var activePlaylistMenu by remember { mutableStateOf<Playlist?>(null) }
    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
    var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var artistSortMenuExpanded by remember { mutableStateOf(false) }

    val q = state.filterText.trim()
    val filteredAlbums = remember(state.albums, q) {
        if (q.isEmpty()) state.albums
        else state.albums.filter {
            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }
    val filteredArtists = remember(state.artists, q, state.artistSort) {
        val base = if (q.isEmpty()) {
            state.artists
        } else {
            state.artists.filter { it.name.contains(q, ignoreCase = true) }
        }
        when (state.artistSort) {
            ArtistSortType.MOST_TRACKS -> base.sortedWith(
                compareByDescending<Artist> { it.trackCount }
                    .thenByDescending { it.albumCount }
                    .thenBy { it.name.lowercase() }
            )
            ArtistSortType.MOST_ALBUMS -> base.sortedWith(
                compareByDescending<Artist> { it.albumCount }
                    .thenByDescending { it.trackCount }
                    .thenBy { it.name.lowercase() }
            )
            ArtistSortType.ALPHABETICAL -> base.sortedBy { it.name.lowercase() }
        }
    }
    val filteredSongs = remember(state.songs, q) {
        if (q.isEmpty()) state.songs
        else state.songs.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.album.contains(q, ignoreCase = true)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Editorial clean header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tr(R.string.library_title),
                    style = MaterialTheme.typography.headlineLarge,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.selectedTab == LibraryTab.ALBUMS || state.selectedTab == LibraryTab.ARTISTS) {
                        val isArtists = state.selectedTab == LibraryTab.ARTISTS
                        Surface(
                            onClick = {
                                if (isArtists) artistSortMenuExpanded = true else sortMenuExpanded = true
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.8.dp, hairline),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = tr(R.string.library_sort),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (isArtists) state.artistSort.localizedLabel() else state.albumSort.localizedLabel(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        Surface(
                            onClick = viewModel::toggleGridDensity,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.8.dp, hairline),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (state.gridDensity == GridDensity.STANDARD) {
                                        Icons.Rounded.ViewModule
                                    } else {
                                        Icons.Rounded.GridView
                                    },
                                    contentDescription = tr(R.string.library_grid_density),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else if (state.selectedTab == LibraryTab.SONGS && filteredSongs.isNotEmpty()) {
                        Surface(
                            onClick = {
                                viewModel.playerController.playSongs(
                                    filteredSongs,
                                    startIndex = 0,
                                    shuffle = true,
                                    source = PlaybackSource(PlaybackSourceType.LIBRARY, ""),
                                )
                            },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.8.dp, hairline),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Shuffle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(tr(R.string.common_shuffle), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // Sleek Spotify / TuneCloud horizontal pill tabs (no cramped segmented box!)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(LibraryTab.entries) { tab ->
                    val selected = state.selectedTab == tab
                    val bg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tabBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "tabFg",
                    )
                    Surface(
                        onClick = { viewModel.selectTab(tab) },
                        shape = RoundedCornerShape(50),
                        color = bg,
                        border = if (selected) null else BorderStroke(0.8.dp, hairline),
                    ) {
                        val tabLabel = when (tab) {
                            LibraryTab.ALBUMS -> tr(R.string.library_tab_albums)
                            LibraryTab.ARTISTS -> tr(R.string.library_tab_artists)
                            LibraryTab.SONGS -> tr(R.string.library_tab_songs)
                            LibraryTab.PLAYLISTS -> tr(R.string.library_tab_playlists)
                        }
                        Text(
                            text = tabLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }

            // Compact inline filter bar (TuneCloud toolbar style)
            if (state.selectedTab != LibraryTab.PLAYLISTS) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(0.8.dp, hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .height(40.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (state.filterText.isEmpty()) {
                                Text(
                                    text = when (state.selectedTab) {
                                        LibraryTab.ALBUMS -> tr(R.string.library_filter_albums)
                                        LibraryTab.ARTISTS -> tr(R.string.library_filter_artists)
                                        LibraryTab.SONGS -> tr(R.string.library_filter_songs)
                                        LibraryTab.PLAYLISTS -> ""
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                            }
                            BasicTextField(
                                value = state.filterText,
                                onValueChange = viewModel::onFilterChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (state.filterText.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = tr(R.string.common_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { viewModel.onFilterChange("") },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            val activeTabEmpty = when (state.selectedTab) {
                LibraryTab.ALBUMS -> state.albums.isEmpty()
                LibraryTab.ARTISTS -> state.artists.isEmpty()
                LibraryTab.SONGS -> state.songs.isEmpty()
                LibraryTab.PLAYLISTS -> state.playlists.isEmpty()
            }

            if (state.isLoading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoader()
                }
            } else if (state.error != null && activeTabEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomContentPadding.calculateBottomPadding()),
                    contentAlignment = Alignment.Center,
                ) {
                    ConnectionErrorState(
                        errorDetail = state.error,
                        onRetry = viewModel::retryActiveTab,
                        onEditConnection = onEditConnection,
                    )
                }
            } else {
                AnimatedContent(
                    targetState = state.selectedTab,
                    transitionSpec = {
                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (slideInHorizontally(
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            initialOffsetX = { dir * (it / 7) },
                        ) + fadeIn()) togetherWith
                            (slideOutHorizontally(
                                animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                targetOffsetX = { -dir * (it / 7) },
                            ) + fadeOut())
                    },
                    label = "libraryTabContent",
                    modifier = Modifier.fillMaxSize(),
                ) { activeTab ->
                    when (activeTab) {
                        LibraryTab.ALBUMS -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(state.gridDensity.columns),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 2.dp,
                                    bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filteredAlbums, key = { it.id }) { album ->
                                    AlbumCard(
                                        album = album,
                                        coverUrl = viewModel.coverUrl(album.coverArtId),
                                        onClick = { onOpenAlbum(album.id) },
                                        compact = state.gridDensity == GridDensity.COMPACT,
                                        showMetaFooter = true,
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }

                        LibraryTab.ARTISTS -> {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(state.gridDensity.columns),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filteredArtists, key = { it.id }) { artist ->
                                    ArtistCard(
                                        artist = artist,
                                        coverUrl = viewModel.coverUrl(artist.coverArtId, 420),
                                        onClick = { onOpenArtist(artist.id) },
                                        compact = state.gridDensity == GridDensity.COMPACT,
                                        modifier = Modifier.animateItem(),
                                    )
                                }
                            }
                        }

                        LibraryTab.SONGS -> {
                            Column(Modifier.fillMaxSize()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SmallModePill(
                                        label = tr(R.string.library_songs_random),
                                        selected = !state.showStarredSongsOnly,
                                        onClick = { viewModel.toggleStarredSongsFilter(false) },
                                    )
                                    SmallModePill(
                                        label = tr(R.string.library_songs_starred),
                                        selected = state.showStarredSongsOnly,
                                        onClick = { viewModel.toggleStarredSongsFilter(true) },
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        start = if (designSettings.trackRowStyle == TrackRowStyle.CARDS_NAMIDA) 14.dp else 10.dp,
                                        end = if (designSettings.trackRowStyle == TrackRowStyle.CARDS_NAMIDA) 14.dp else 10.dp,
                                        top = 2.dp,
                                        bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                                    ),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    itemsIndexed(filteredSongs, key = { idx, s -> "${s.id}_$idx" }) { index, song ->
                                        SongListRow(
                                            song = song,
                                            coverUrl = viewModel.coverUrl(song.coverArtId, 200),
                                            isCurrent = playbackState.currentSong?.id == song.id,
                                            isPlaying = playbackState.isPlaying,
                                            onClick = {
                                                viewModel.playerController.playSongs(
                                                    filteredSongs,
                                                    index,
                                                    source = PlaybackSource(PlaybackSourceType.LIBRARY, ""),
                                                )
                                            },
                                            onMoreClick = { activeSongMenuId = song.id },
                                            onToggleStar = { viewModel.toggleSongStar(song) },
                                            onSwipeToQueue = { viewModel.playerController.enqueueNext(song) },
                                            showDivider = index < filteredSongs.lastIndex,
                                            modifier = Modifier.animateItem(),
                                        )
                                    }
                                }
                            }
                        }

                        LibraryTab.PLAYLISTS -> {
                            LazyColumn(
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 4.dp,
                                    bottom = bottomContentPadding.calculateBottomPadding() + 88.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                itemsIndexed(state.playlists, key = { _, p -> p.id }) { idx, playlist ->
                                    Column(modifier = Modifier.animateItem()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .expressiveClickable(pressedScale = 0.985f) {
                                                    onOpenPlaylist(playlist.id)
                                                }
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            CoverArtwork(
                                                coverArtId = playlist.coverArtId,
                                                coverArtUrl = viewModel.coverUrl(playlist.coverArtId, 300),
                                                contentDescription = playlist.name,
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.size(56.dp),
                                            )
                                            Spacer(Modifier.width(14.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = playlist.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${tr(R.string.common_tracks_count, playlist.songCount)} · ${formatDurationSec(playlist.durationSec)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            IconButton(onClick = { activePlaylistMenu = playlist }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.MoreVert,
                                                    contentDescription = tr(R.string.playlist_menu_title),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        if (idx < state.playlists.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(start = 74.dp),
                                                thickness = 0.5.dp,
                                                color = hairline.copy(alpha = 0.5f),
                                            )
                                        }
                                    }
                                }
                                if (state.playlists.isEmpty()) {
                                    item {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(44.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.QueueMusic,
                                                contentDescription = null,
                                                modifier = Modifier.size(44.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                tr(R.string.library_no_playlists),
                                                style = MaterialTheme.typography.titleMedium,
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

        if (state.selectedTab == LibraryTab.PLAYLISTS) {
            FloatingActionButton(
                onClick = { showCreatePlaylistDialog = true },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 20.dp,
                        bottom = bottomContentPadding.calculateBottomPadding() + 18.dp,
                    ),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = tr(R.string.library_create_playlist))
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
            onAddToPlaylist = {
                viewModel.loadPlaylists()
                songForPlaylistDialog = song
            },
            onOpenAlbum = song.albumId?.let { id -> { onOpenAlbum(id) } },
            onOpenArtist = song.artistId?.let { id -> { onOpenArtist(id) } },
        )
    }

    songForPlaylistDialog?.let { song ->
        AddToPlaylistDialog(
            playlists = state.playlists,
            onDismiss = { songForPlaylistDialog = null },
            onSelectPlaylist = { pl -> viewModel.addSongToPlaylist(pl.id, song.id) },
            onCreatePlaylist = { name -> viewModel.createPlaylist(name, listOf(song.id)) },
            coverUrlProvider = { viewModel.coverUrl(it, 200) },
        )
    }

    if (sortMenuExpanded) {
        val sortOptions = listOf(
            AlbumListType.MOST_TRACKS,
            AlbumListType.NEWEST,
            AlbumListType.RECENT,
            AlbumListType.ALPHABETICAL_BY_NAME,
            AlbumListType.ALPHABETICAL_BY_ARTIST,
            AlbumListType.FREQUENT,
            AlbumListType.RANDOM,
            AlbumListType.STARRED,
        ).map { it to it.localizedLabel() }
        TuneCloudChoiceSheet(
            title = tr(R.string.sort_sheet_title),
            options = sortOptions,
            selected = state.albumSort,
            onSelect = { viewModel.selectAlbumSort(it) },
            onDismiss = { sortMenuExpanded = false },
        )
    }

    if (artistSortMenuExpanded) {
        val artistSortOptions = listOf(
            ArtistSortType.MOST_TRACKS,
            ArtistSortType.MOST_ALBUMS,
            ArtistSortType.ALPHABETICAL,
        ).map { it to it.localizedLabel() }
        TuneCloudChoiceSheet(
            title = tr(R.string.sort_artists_sheet_title),
            options = artistSortOptions,
            selected = state.artistSort,
            onSelect = { viewModel.selectArtistSort(it) },
            onDismiss = { artistSortMenuExpanded = false },
        )
    }

    activePlaylistMenu?.let { pl ->
        PlaylistActionsBottomSheet(
            playlist = pl,
            coverUrl = viewModel.coverUrl(pl.coverArtId, 300),
            onDismiss = { activePlaylistMenu = null },
            onPlay = { viewModel.playPlaylist(pl, shuffle = false) },
            onShuffle = { viewModel.playPlaylist(pl, shuffle = true) },
            onAddAllToQueue = { viewModel.addPlaylistToQueue(pl) },
            onRename = { playlistToRename = pl },
            onDelete = { playlistToDelete = pl },
        )
    }

    playlistToRename?.let { pl ->
        TuneCloudTextInputSheet(
            title = tr(R.string.playlist_rename_title),
            label = tr(R.string.library_playlist_name),
            initialValue = pl.name,
            confirmLabel = tr(R.string.common_save),
            icon = Icons.Rounded.Edit,
            onConfirm = { viewModel.renamePlaylist(pl.id, it) },
            onDismiss = { playlistToRename = null },
        )
    }

    playlistToDelete?.let { pl ->
        TuneCloudConfirmSheet(
            title = tr(R.string.playlist_delete_confirm_title),
            body = tr(R.string.playlist_delete_confirm_body, pl.name),
            confirmLabel = tr(R.string.common_delete),
            onConfirm = { viewModel.deletePlaylist(pl.id) },
            onDismiss = { playlistToDelete = null },
        )
    }

    if (showCreatePlaylistDialog) {
        TuneCloudTextInputSheet(
            title = tr(R.string.library_new_playlist),
            label = tr(R.string.library_playlist_name),
            confirmLabel = tr(R.string.common_create),
            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
            onConfirm = { viewModel.createPlaylist(it) },
            onDismiss = { showCreatePlaylistDialog = false },
        )
    }
}

@Composable
private fun SmallModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val hairline = LocalHairlineBorder.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = BorderStroke(
            0.8.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else hairline,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
