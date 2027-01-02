package com.tunecloud.app.data.repository

import com.tunecloud.app.data.api.LrcParser
import com.tunecloud.app.data.api.OpenSubsonicApi
import com.tunecloud.app.data.api.TuneCloudLyricsClient
import com.tunecloud.app.data.local.RecentSearchEntity
import com.tunecloud.app.data.local.SearchHistoryDao
import com.tunecloud.app.domain.model.Album
import com.tunecloud.app.domain.model.AlbumListType
import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.ArtistInfo
import com.tunecloud.app.domain.model.LyricLine
import com.tunecloud.app.domain.model.Lyrics
import com.tunecloud.app.domain.model.LyricsAttribution
import com.tunecloud.app.domain.model.MotionCoverInfo
import com.tunecloud.app.domain.model.Playlist
import com.tunecloud.app.domain.model.RecentSearchItem
import com.tunecloud.app.domain.model.RecentSearchType
import com.tunecloud.app.domain.model.RemotePlayQueue
import com.tunecloud.app.domain.model.ScanStatus
import com.tunecloud.app.domain.model.SearchResults
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.model.StarredContent
import com.tunecloud.app.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val api: OpenSubsonicApi,
    private val tuneCloudLyricsClient: TuneCloudLyricsClient,
    private val searchHistoryDao: SearchHistoryDao,
) : LibraryRepository {

    override suspend fun getAlbumList(type: AlbumListType, size: Int, offset: Int): Result<List<Album>> =
        runCatching {
            if (type == AlbumListType.MOST_TRACKS) {
                val fetchSize = maxOf(size, 500)
                api.getAlbumList2(AlbumListType.ALPHABETICAL_BY_NAME.apiValue, fetchSize, 0)
                    .requireOk()
                    .albumList2?.album.orEmpty()
                    .map { it.toDomain() }
                    .sortedWith(
                        compareByDescending<Album> { it.songCount }
                            .thenByDescending { it.durationSec }
                            .thenBy { it.title.lowercase() }
                    )
            } else {
                api.getAlbumList2(type.apiValue, size, offset)
                    .requireOk()
                    .albumList2?.album.orEmpty()
                    .map { it.toDomain() }
            }
        }

    override suspend fun getArtists(): Result<List<Artist>> = runCatching {
        // Prefer TuneCloud's clean /api/artists endpoint (filters out composer/writer credits & unsplit multi-artist strings)
        val cleanTuneCloud = runCatching { tuneCloudLyricsClient.fetchCleanArtists() }.getOrNull()
        if (!cleanTuneCloud.isNullOrEmpty()) {
            return@runCatching cleanTuneCloud
        }

        api.getArtists()
            .requireOk()
            .artists?.index.orEmpty()
            .flatMap { it.artist }
            .map { it.toDomain() }
            .filter { it.name.isNotBlank() && !it.name.contains(';') }
    }

    override suspend fun getArtist(id: String): Result<Artist> = runCatching {
        api.getArtist(id)
            .requireOk()
            .artist?.toDomain()
            ?: error("Artist not found")
    }

    override suspend fun getArtistInfo(id: String): Result<ArtistInfo> = runCatching {
        api.getArtistInfo2(id)
            .requireOk()
            .artistInfo2?.toDomain()
            ?: ArtistInfo()
    }

    override suspend fun getTopSongs(
        artistName: String,
        artistId: String?,
        count: Int,
    ): Result<List<Song>> = runCatching {
        api.getTopSongs(artist = artistName, id = artistId, count = count)
            .requireOk()
            .topSongs?.song.orEmpty()
            .map { it.toDomain() }
    }

    override suspend fun getAlbum(id: String): Result<Album> = runCatching {
        api.getAlbum(id)
            .requireOk()
            .album?.toDomain()
            ?: error("Album not found")
    }

    override suspend fun getSong(id: String): Result<Song> = runCatching {
        api.getSong(id)
            .requireOk()
            .song?.toDomain()
            ?: error("Track not found")
    }

    override suspend fun getRandomSongs(size: Int): Result<List<Song>> = runCatching {
        api.getRandomSongs(size)
            .requireOk()
            .randomSongs?.song.orEmpty()
            .map { it.toDomain() }
    }

    override suspend fun getStarred(): Result<StarredContent> = runCatching {
        api.getStarred2()
            .requireOk()
            .starred2?.toDomain()
            ?: StarredContent()
    }

    override suspend fun search(query: String): Result<SearchResults> = runCatching {
        if (query.isBlank()) return@runCatching SearchResults()
        val raw = api.search3(query = query.trim())
            .requireOk()
            .searchResult3?.toDomain()
            ?: SearchResults()
        raw.copy(
            artists = raw.artists.filter { it.name.isNotBlank() && !it.name.contains(';') },
        )
    }

    override suspend fun toggleStar(
        songId: String?,
        albumId: String?,
        artistId: String?,
        currentlyStarred: Boolean,
    ): Result<Unit> = runCatching {
        if (currentlyStarred) {
            api.unstar(songId = songId, albumId = albumId, artistId = artistId).requireOk()
        } else {
            api.star(songId = songId, albumId = albumId, artistId = artistId).requireOk()
        }
    }

    override suspend fun getPlaylists(): Result<List<Playlist>> = runCatching {
        api.getPlaylists()
            .requireOk()
            .playlists?.playlist.orEmpty()
            .map { it.toDomain() }
    }

    override suspend fun getPlaylist(id: String): Result<Playlist> = runCatching {
        api.getPlaylist(id)
            .requireOk()
            .playlist?.toDomain()
            ?: error("Playlist not found")
    }

    override suspend fun createPlaylist(name: String, songIds: List<String>): Result<Playlist> =
        runCatching {
            val resp = api.createPlaylist(name = name.trim(), songIds = songIds).requireOk()
            resp.playlist?.toDomain() ?: Playlist(id = "", name = name.trim(), songCount = songIds.size)
        }

    override suspend fun addSongsToPlaylist(playlistId: String, songIds: List<String>): Result<Unit> =
        runCatching {
            api.updatePlaylist(playlistId = playlistId, songIdsToAdd = songIds).requireOk()
        }

    override suspend fun removeSongFromPlaylist(playlistId: String, indexToRemove: Int): Result<Unit> =
        runCatching {
            api.updatePlaylist(
                playlistId = playlistId,
                songIndicesToRemove = listOf(indexToRemove),
            ).requireOk()
        }

    override suspend fun renamePlaylist(playlistId: String, newName: String): Result<Unit> =
        runCatching {
            api.updatePlaylist(playlistId = playlistId, name = newName.trim()).requireOk()
        }

    override suspend fun deletePlaylist(playlistId: String): Result<Unit> = runCatching {
        api.deletePlaylist(playlistId).requireOk()
    }

    override suspend fun getLyrics(song: Song): Result<Lyrics> = runCatching {
        // 0. Prefer native TuneCloud /api/lyrics (gives syllable-level richLines + Spicy Lyrics / Apple Music / LRCLIB credits!)
        val tuneCloudLyrics = runCatching {
            tuneCloudLyricsClient.fetchLyrics(song)
        }.getOrNull()
        if (tuneCloudLyrics != null && tuneCloudLyrics !is Lyrics.Empty) {
            return@runCatching tuneCloudLyrics
        }

        // 1. Fallback to OpenSubsonic getLyricsBySongId (structured synced/plain lyrics)
        val structured = runCatching {
            api.getLyricsBySongId(song.id).requireOk().lyricsList?.structuredLyrics.orEmpty()
        }.getOrDefault(emptyList())

        val syncedCandidate = structured.firstOrNull { it.synced && it.line.isNotEmpty() }
        if (syncedCandidate != null) {
            val offset = syncedCandidate.offset ?: 0L
            val lines = syncedCandidate.line.mapNotNull { line ->
                val start = line.start ?: return@mapNotNull null
                LyricLine(startMs = (start + offset).coerceAtLeast(0L), text = line.value)
            }.sortedBy { it.startMs }
            if (lines.isNotEmpty()) {
                return@runCatching Lyrics.Synced(
                    lines = lines,
                    source = "OpenSubsonic",
                    attribution = LyricsAttribution(source = "OpenSubsonic"),
                )
            }
        }

        val plainStructured = structured.firstOrNull { it.line.isNotEmpty() }
        if (plainStructured != null) {
            val joined = plainStructured.line.joinToString("\n") { it.value }.trim()
            if (joined.isNotBlank()) {
                val parsed = LrcParser.parse(
                    rawText = joined,
                    source = "OpenSubsonic",
                    attribution = LyricsAttribution(source = "OpenSubsonic"),
                )
                if (parsed !is Lyrics.Empty) return@runCatching parsed
            }
        }

        // 2. Fallback to classic Subsonic getLyrics
        val legacy = runCatching {
            api.getLyrics(artist = song.artist, title = song.title).requireOk().lyrics?.value
        }.getOrNull()

        LrcParser.parse(
            rawText = legacy,
            source = "Subsonic",
            attribution = LyricsAttribution(source = "Subsonic"),
        )
    }

    override suspend fun resolveArtistIdByName(name: String): String? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val fromTuneCloud = runCatching { tuneCloudLyricsClient.findArtistIdByName(clean) }.getOrNull()
        if (!fromTuneCloud.isNullOrBlank()) return fromTuneCloud

        // Fallback for non-TuneCloud servers: OpenSubsonic search3 exact/first match
        val searched = runCatching {
            api.search3(query = clean, artistCount = 8, albumCount = 0, songCount = 0)
                .requireOk()
                .searchResult3?.artist.orEmpty()
        }.getOrDefault(emptyList())
        return searched.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.id
            ?: searched.firstOrNull()?.id
    }

    override suspend fun getAlbumMotionCover(albumId: String): MotionCoverInfo? =
        runCatching { tuneCloudLyricsClient.fetchAlbumMotionCover(albumId) }.getOrNull()

    override suspend fun scrobble(songId: String, submission: Boolean): Result<Unit> = runCatching {
        api.scrobble(id = songId, submission = submission).requireOk()
    }

    override suspend fun savePlayQueue(
        songIds: List<String>,
        currentId: String?,
        positionMs: Long,
    ): Result<Unit> = runCatching {
        if (songIds.isEmpty()) return@runCatching
        api.savePlayQueue(
            songIds = songIds,
            currentId = currentId,
            positionMs = positionMs.coerceAtLeast(0L),
        ).requireOk()
    }

    override suspend fun getPlayQueue(): Result<RemotePlayQueue?> = runCatching {
        api.getPlayQueue().requireOk().playQueue?.toDomain()
    }

    override suspend fun startScan(): Result<ScanStatus> = runCatching {
        api.startScan().requireOk().scanStatus?.toDomain() ?: ScanStatus(scanning = true)
    }

    override suspend fun getScanStatus(): Result<ScanStatus> = runCatching {
        api.getScanStatus().requireOk().scanStatus?.toDomain() ?: ScanStatus(scanning = false)
    }

    override fun observeSearchHistory(): Flow<List<RecentSearchItem>> =
        searchHistoryDao.observeRecent().map { entities ->
            entities.mapNotNull { entity ->
                val parsedType = runCatching { RecentSearchType.valueOf(entity.type) }.getOrNull()
                    ?: return@mapNotNull null
                RecentSearchItem(
                    key = entity.key,
                    itemId = entity.itemId,
                    type = parsedType,
                    title = entity.title,
                    subtitle = entity.subtitle,
                    coverArtId = entity.coverArtId,
                    timestampMs = entity.timestampMs,
                )
            }
        }

    override suspend fun recordRecentSearch(item: RecentSearchItem) {
        if (item.itemId.isBlank() || item.title.isBlank()) return
        searchHistoryDao.upsert(
            RecentSearchEntity(
                key = item.key,
                itemId = item.itemId,
                type = item.type.name,
                title = item.title,
                subtitle = item.subtitle,
                coverArtId = item.coverArtId,
                timestampMs = System.currentTimeMillis(),
            )
        )
    }

    override suspend fun removeRecentSearch(key: String) {
        searchHistoryDao.deleteByKey(key)
    }

    override suspend fun clearSearchHistory() {
        searchHistoryDao.clearAll()
    }
}
