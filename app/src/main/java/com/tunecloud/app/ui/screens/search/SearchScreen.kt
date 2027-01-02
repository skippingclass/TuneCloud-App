package com.tunecloud.app.ui.screens.search

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.Album
import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.Playlist
import com.tunecloud.app.domain.model.RecentSearchItem
import com.tunecloud.app.domain.model.RecentSearchType
import com.tunecloud.app.domain.model.SearchResults
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.LibraryRepository
import com.tunecloud.app.player.PlaybackSource
import com.tunecloud.app.player.PlaybackSourceType
import com.tunecloud.app.player.PlayerController
import com.tunecloud.app.ui.components.AddToPlaylistDialog
import com.tunecloud.app.ui.components.AlbumCard
import com.tunecloud.app.ui.components.ArtworkFallback
import com.tunecloud.app.ui.components.ConnectionErrorState
import com.tunecloud.app.ui.components.CoverArtwork
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.components.SongActionsBottomSheet
import com.tunecloud.app.ui.components.SongListRow
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import com.tunecloud.app.ui.theme.tr
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SearchFilter {
    ALL,
    SONGS,
    ALBUMS,
    ARTISTS,
}

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val isSearching: Boolean = false,
    val results: SearchResults = SearchResults(),
    val recents: List<RecentSearchItem> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val error: String? = null,
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val authRepository: AuthRepository,
    val playerController: PlayerController,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepository.observeSearchHistory().collect { items ->
                _uiState.update { it.copy(recents = items) }
            }
        }
        refreshPlaylists()
        viewModelScope.launch {
            authRepository.serverConfig
                .filterNotNull()
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    refreshPlaylists()
                    if (_uiState.value.query.isNotBlank()) retrySearch()
                }
        }
        viewModelScope.launch {
            combine(
                queryFlow.debounce(260L).distinctUntilChanged(),
                retryTrigger.onStart { emit(Unit) },
            ) { q, _ -> q }
                .collectLatest { q ->
                    if (q.isBlank()) {
                        _uiState.update {
                            it.copy(
                                results = SearchResults(),
                                isSearching = false,
                                error = null,
                                filter = SearchFilter.ALL,
                            )
                        }
                    } else {
                        performSearch(q)
                    }
                }
        }
    }

    fun refreshPlaylists() {
        viewModelScope.launch {
            libraryRepository.getPlaylists().onSuccess { pls ->
                _uiState.update { it.copy(playlists = pls) }
            }
        }
    }

    fun coverUrl(id: String?, size: Int = 400): String? = authRepository.buildCoverArtUrl(id, size)

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        queryFlow.value = newQuery
    }

    fun onSelectFilter(filter: SearchFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun retrySearch() {
        if (_uiState.value.query.isNotBlank()) {
            retryTrigger.tryEmit(Unit)
        }
    }

    fun recordRecentSong(song: Song) {
        viewModelScope.launch {
            libraryRepository.recordRecentSearch(
                RecentSearchItem(
                    key = "${RecentSearchType.SONG.name}:${song.id}",
                    itemId = song.id,
                    type = RecentSearchType.SONG,
                    title = song.title,
                    subtitle = song.artist,
                    coverArtId = song.coverArtId,
                )
            )
        }
    }

    fun recordRecentAlbum(album: Album) {
        viewModelScope.launch {
            libraryRepository.recordRecentSearch(
                RecentSearchItem(
                    key = "${RecentSearchType.ALBUM.name}:${album.id}",
                    itemId = album.id,
                    type = RecentSearchType.ALBUM,
                    title = album.title,
                    subtitle = album.artist,
                    coverArtId = album.coverArtId,
                )
            )
        }
    }

    fun recordRecentArtist(artist: Artist) {
        viewModelScope.launch {
            libraryRepository.recordRecentSearch(
                RecentSearchItem(
                    key = "${RecentSearchType.ARTIST.name}:${artist.id}",
                    itemId = artist.id,
                    type = RecentSearchType.ARTIST,
                    title = artist.name,
                    subtitle = "",
                    coverArtId = artist.coverArtId,
                )
            )
        }
    }

    fun touchRecent(item: RecentSearchItem) {
        viewModelScope.launch {
            libraryRepository.recordRecentSearch(item.copy(timestampMs = System.currentTimeMillis()))
        }
    }

    fun playRecentSong(item: RecentSearchItem) {
        viewModelScope.launch {
            libraryRepository.recordRecentSearch(item.copy(timestampMs = System.currentTimeMillis()))
            libraryRepository.getSong(item.itemId).onSuccess { song ->
                playerController.playSongs(
                    songs = listOf(song),
                    startIndex = 0,
                    source = PlaybackSource(PlaybackSourceType.SEARCH, item.title),
                )
            }
        }
    }

    fun removeRecent(key: String) {
        viewModelScope.launch {
            libraryRepository.removeRecentSearch(key)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { libraryRepository.clearSearchHistory() }
    }

    fun toggleSongStar(song: Song) {
        val next = !song.starred
        _uiState.update { st ->
            st.copy(
                results = st.results.copy(
                    songs = st.results.songs.map { if (it.id == song.id) it.copy(starred = next) else it }
                )
            )
        }
        playerController.updateSongStarState(song.id, next)
        viewModelScope.launch {
            val res = libraryRepository.toggleStar(songId = song.id, currentlyStarred = song.starred)
            if (res.isFailure) {
                _uiState.update { st ->
                    st.copy(
                        results = st.results.copy(
                            songs = st.results.songs.map { if (it.id == song.id) it.copy(starred = song.starred) else it }
                        )
                    )
                }
                playerController.updateSongStarState(song.id, song.starred)
            }
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch {
            libraryRepository.addSongsToPlaylist(playlistId, listOf(songId)).onSuccess {
                refreshPlaylists()
            }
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

    private suspend fun performSearch(query: String) {
        _uiState.update { it.copy(isSearching = true, error = null) }
        libraryRepository.search(query).fold(
            onSuccess = { res ->
                _uiState.update { it.copy(results = res, isSearching = false) }
            },
            onFailure = { e ->
                _uiState.update { it.copy(isSearching = false, error = e.message) }
            },
        )
    }
}

@Composable
fun SearchScreen(
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onEditConnection: (() -> Unit)? = null,
    bottomContentPadding: PaddingValues,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playerController.state.collectAsStateWithLifecycle()
    val hairline = LocalHairlineBorder.current
    val focusManager = LocalFocusManager.current
    var activeSongMenuId by remember { mutableStateOf<String?>(null) }
    var songForPlaylist by remember { mutableStateOf<Song?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Spotify-style sleek compact search bar at top
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        viewModel.onQueryChange("")
                        focusManager.clearFocus()
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = tr(R.string.common_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(0.8.dp, hairline),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.query.isEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                    }
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.query.isEmpty()) {
                            Text(
                                text = tr(R.string.search_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { focusManager.clearFocus() },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.onQueryChange("") },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr(R.string.common_clear),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // Spotify-style horizontal filter pills when results exist
        if (state.query.isNotBlank() && !state.results.isEmpty) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                items(SearchFilter.entries) { filter ->
                    val available = when (filter) {
                        SearchFilter.ALL -> true
                        SearchFilter.SONGS -> state.results.songs.isNotEmpty()
                        SearchFilter.ALBUMS -> state.results.albums.isNotEmpty()
                        SearchFilter.ARTISTS -> state.results.artists.isNotEmpty()
                    }
                    if (!available) return@items

                    val filterLabel = when (filter) {
                        SearchFilter.ALL -> tr(R.string.search_filter_all)
                        SearchFilter.SONGS -> tr(R.string.library_tab_songs)
                        SearchFilter.ALBUMS -> tr(R.string.library_tab_albums)
                        SearchFilter.ARTISTS -> tr(R.string.library_tab_artists)
                    }
                    val selected = state.filter == filter
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "searchChipBg",
                    )
                    val pillFg by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        label = "searchChipFg",
                    )
                    Surface(
                        onClick = { viewModel.onSelectFilter(filter) },
                        shape = RoundedCornerShape(50),
                        color = pillBg,
                        border = if (selected) null else BorderStroke(0.8.dp, hairline),
                    ) {
                        Text(
                            text = filterLabel,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = pillFg,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        when {
            state.isSearching -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoader()
                }
            }

            state.query.isBlank() -> {
                if (state.recents.isNotEmpty()) {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            top = 6.dp,
                            bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
                        ),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        item(key = "recents_header") {
                            Text(
                                text = tr(R.string.search_recent),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }

                        items(state.recents, key = { it.key }) { item ->
                            val isActive = when (item.type) {
                                RecentSearchType.SONG -> playbackState.currentSong?.id == item.itemId
                                RecentSearchType.ALBUM -> playbackState.currentSong?.albumId == item.itemId
                                RecentSearchType.ARTIST -> false
                            }
                            SpotifyRecentRow(
                                item = item,
                                coverUrl = viewModel.coverUrl(item.coverArtId, 240),
                                isActive = isActive,
                                onClick = {
                                    focusManager.clearFocus()
                                    when (item.type) {
                                        RecentSearchType.SONG -> viewModel.playRecentSong(item)
                                        RecentSearchType.ALBUM -> {
                                            viewModel.touchRecent(item)
                                            onOpenAlbum(item.itemId)
                                        }
                                        RecentSearchType.ARTIST -> {
                                            viewModel.touchRecent(item)
                                            onOpenArtist(item.itemId)
                                        }
                                    }
                                },
                                onRemove = { viewModel.removeRecent(item.key) },
                                modifier = Modifier.animateItem(),
                            )
                        }

                        item(key = "clear_recents_btn") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 20.dp, bottom = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    onClick = viewModel::clearHistory,
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(0.8.dp, hairline),
                                ) {
                                    Text(
                                        text = tr(R.string.search_clear_recent),
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 32.dp)
                            .padding(bottom = bottomContentPadding.calculateBottomPadding()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = tr(R.string.search_placeholder),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr(R.string.search_prompt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            state.error != null && state.results.isEmpty -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomContentPadding.calculateBottomPadding()),
                    contentAlignment = Alignment.Center,
                ) {
                    ConnectionErrorState(
                        errorDetail = state.error,
                        onRetry = viewModel::retrySearch,
                        onEditConnection = onEditConnection,
                    )
                }
            }

            state.results.isEmpty -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = bottomContentPadding.calculateBottomPadding()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.error ?: tr(R.string.search_empty, state.query),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            else -> {
                when (state.filter) {
                    SearchFilter.ALBUMS -> {
                        val albumRows = state.results.albums.chunked(2)
                        LazyColumn(
                            contentPadding = PaddingValues(
                                top = 6.dp,
                                bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(albumRows, key = { idx, row -> "al_row_${idx}_${row.first().id}" }) { _, rowAlbums ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowAlbums.forEach { album ->
                                        AlbumCard(
                                            album = album,
                                            coverUrl = viewModel.coverUrl(album.coverArtId, 440),
                                            onClick = {
                                                focusManager.clearFocus()
                                                viewModel.recordRecentAlbum(album)
                                                onOpenAlbum(album.id)
                                            },
                                            showMetaFooter = true,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (rowAlbums.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    SearchFilter.ARTISTS -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(state.results.artists, key = { "ar_${it.id}" }) { artist ->
                                SpotifySearchEntityRow(
                                    title = artist.name,
                                    subtitle = if (artist.albumCount > 0) {
                                        "${tr(R.string.search_type_artist)} · ${tr(R.string.common_albums_short, artist.albumCount)}"
                                    } else {
                                        tr(R.string.search_type_artist)
                                    },
                                    coverArtId = artist.coverArtId,
                                    coverUrl = viewModel.coverUrl(artist.coverArtId, 240),
                                    isCircle = true,
                                    fallback = ArtworkFallback.ARTIST,
                                    isActive = false,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.recordRecentArtist(artist)
                                        onOpenArtist(artist.id)
                                    },
                                )
                            }
                        }
                    }

                    SearchFilter.SONGS -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(state.results.songs, key = { idx, s -> "so_${s.id}_$idx" }) { index, song ->
                                SongListRow(
                                    song = song,
                                    coverUrl = viewModel.coverUrl(song.coverArtId, 200),
                                    isCurrent = playbackState.currentSong?.id == song.id,
                                    isPlaying = playbackState.isPlaying,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.recordRecentSong(song)
                                        viewModel.playerController.playSongs(
                                            state.results.songs,
                                            index,
                                            source = PlaybackSource(
                                                PlaybackSourceType.SEARCH,
                                                state.query.trim(),
                                            ),
                                        )
                                    },
                                    onMoreClick = { activeSongMenuId = song.id },
                                    onToggleStar = { viewModel.toggleSongStar(song) },
                                    onSwipeToQueue = { viewModel.playerController.enqueueNext(song) },
                                    showDivider = index < state.results.songs.lastIndex,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                            }
                        }
                    }

                    SearchFilter.ALL -> {
                        // Spotify-style unified vertical list: top Artists, top Albums, then Songs
                        val topArtists = state.results.artists.take(3)
                        val topAlbums = state.results.albums.take(4)

                        LazyColumn(
                            contentPadding = PaddingValues(
                                top = 4.dp,
                                bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(topArtists, key = { "all_ar_${it.id}" }) { artist ->
                                SpotifySearchEntityRow(
                                    title = artist.name,
                                    subtitle = tr(R.string.search_type_artist),
                                    coverArtId = artist.coverArtId,
                                    coverUrl = viewModel.coverUrl(artist.coverArtId, 240),
                                    isCircle = true,
                                    fallback = ArtworkFallback.ARTIST,
                                    isActive = false,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.recordRecentArtist(artist)
                                        onOpenArtist(artist.id)
                                    },
                                )
                            }

                            items(topAlbums, key = { "all_al_${it.id}" }) { album ->
                                val albumMeta = buildString {
                                    append(tr(R.string.search_type_album))
                                    if (album.artist.isNotBlank()) append(" · ${album.artist}")
                                    album.year?.let { append(" · $it") }
                                }
                                SpotifySearchEntityRow(
                                    title = album.title,
                                    subtitle = albumMeta,
                                    coverArtId = album.coverArtId,
                                    coverUrl = viewModel.coverUrl(album.coverArtId, 240),
                                    isCircle = false,
                                    fallback = ArtworkFallback.ALBUM,
                                    isActive = playbackState.currentSong?.albumId == album.id,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.recordRecentAlbum(album)
                                        onOpenAlbum(album.id)
                                    },
                                )
                            }

                            itemsIndexed(state.results.songs, key = { idx, s -> "all_so_${s.id}_$idx" }) { index, song ->
                                SongListRow(
                                    song = song,
                                    coverUrl = viewModel.coverUrl(song.coverArtId, 200),
                                    isCurrent = playbackState.currentSong?.id == song.id,
                                    isPlaying = playbackState.isPlaying,
                                    onClick = {
                                        focusManager.clearFocus()
                                        viewModel.recordRecentSong(song)
                                        viewModel.playerController.playSongs(
                                            state.results.songs,
                                            index,
                                            source = PlaybackSource(
                                                PlaybackSourceType.SEARCH,
                                                state.query.trim(),
                                            ),
                                        )
                                    },
                                    onMoreClick = { activeSongMenuId = song.id },
                                    onToggleStar = { viewModel.toggleSongStar(song) },
                                    onSwipeToQueue = { viewModel.playerController.enqueueNext(song) },
                                    showDivider = index < state.results.songs.lastIndex,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    activeSongMenuId?.let { id -> state.results.songs.firstOrNull { it.id == id } }?.let { song ->
        SongActionsBottomSheet(
            song = song,
            coverUrl = viewModel.coverUrl(song.coverArtId, 240),
            onDismiss = { activeSongMenuId = null },
            onPlayNext = { viewModel.playerController.playNext(song) },
            onAddToQueue = { viewModel.playerController.addToQueue(song) },
            onToggleStar = { viewModel.toggleSongStar(song) },
            onAddToPlaylist = {
                viewModel.refreshPlaylists()
                songForPlaylist = song
            },
            onOpenAlbum = song.albumId?.let { id -> { onOpenAlbum(id) } },
            onOpenArtist = song.artistId?.let { id -> { onOpenArtist(id) } },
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
}

@Composable
private fun SpotifyRecentRow(
    item: RecentSearchItem,
    coverUrl: String?,
    isActive: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isArtist = item.type == RecentSearchType.ARTIST
    val typeLabel = when (item.type) {
        RecentSearchType.SONG -> tr(R.string.search_type_song)
        RecentSearchType.ALBUM -> tr(R.string.search_type_album)
        RecentSearchType.ARTIST -> tr(R.string.search_type_artist)
    }
    val subtitleText = if (item.subtitle.isNotBlank() && !isArtist) {
        "$typeLabel · ${item.subtitle}"
    } else {
        typeLabel
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArtwork(
            coverArtId = item.coverArtId,
            coverArtUrl = coverUrl,
            contentDescription = item.title,
            shape = if (isArtist) CircleShape else RoundedCornerShape(8.dp),
            sizePx = 240,
            fallback = when (item.type) {
                RecentSearchType.SONG -> ArtworkFallback.SONG
                RecentSearchType.ALBUM -> ArtworkFallback.ALBUM
                RecentSearchType.ARTIST -> ArtworkFallback.ARTIST
            },
            modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = tr(R.string.search_remove_recent),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun SpotifySearchEntityRow(
    title: String,
    subtitle: String,
    coverArtId: String?,
    coverUrl: String?,
    isCircle: Boolean,
    fallback: ArtworkFallback,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArtwork(
            coverArtId = coverArtId,
            coverArtUrl = coverUrl,
            contentDescription = title,
            shape = if (isCircle) CircleShape else RoundedCornerShape(8.dp),
            sizePx = 240,
            fallback = fallback,
            modifier = Modifier.size(52.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
    }
}
