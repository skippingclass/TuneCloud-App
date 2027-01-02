package com.tunecloud.app.domain.repository

import com.tunecloud.app.domain.model.Album
import com.tunecloud.app.domain.model.AlbumListType
import com.tunecloud.app.domain.model.AppFontStyle
import com.tunecloud.app.domain.model.AppLanguage
import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.ArtistInfo
import com.tunecloud.app.domain.model.GridDensity
import com.tunecloud.app.domain.model.Lyrics
import com.tunecloud.app.domain.model.MotionCoverInfo
import com.tunecloud.app.domain.model.NavBarStyle
import com.tunecloud.app.domain.model.NowPlayingStyle
import com.tunecloud.app.domain.model.Playlist
import com.tunecloud.app.domain.model.RecentSearchItem
import com.tunecloud.app.domain.model.RemotePlayQueue
import com.tunecloud.app.domain.model.ScanStatus
import com.tunecloud.app.domain.model.SearchResults
import com.tunecloud.app.domain.model.SeekBarStyle
import com.tunecloud.app.domain.model.ServerConfig
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.model.StarredContent
import com.tunecloud.app.domain.model.StreamQuality
import com.tunecloud.app.domain.model.ThemeMode
import com.tunecloud.app.domain.model.TrackRowStyle
import com.tunecloud.app.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val serverConfig: Flow<ServerConfig?>
    suspend fun getServerConfig(): ServerConfig?
    suspend fun getLastConnectionHint(): Pair<String, String>
    suspend fun login(config: ServerConfig): Result<String>
    suspend fun saveServerConfigDirect(config: ServerConfig)
    suspend fun logout()
    fun buildCoverArtUrl(coverArtId: String?, size: Int = 600): String?
    fun buildStreamUrl(songId: String, quality: StreamQuality, timeOffsetSec: Int = 0): String?
}

interface LibraryRepository {
    suspend fun getAlbumList(type: AlbumListType, size: Int = 30, offset: Int = 0): Result<List<Album>>
    suspend fun getArtists(): Result<List<Artist>>
    suspend fun getArtist(id: String): Result<Artist>
    suspend fun getArtistInfo(id: String): Result<ArtistInfo>
    suspend fun getTopSongs(artistName: String, artistId: String? = null, count: Int = 15): Result<List<Song>>
    suspend fun getAlbum(id: String): Result<Album>
    suspend fun getSong(id: String): Result<Song>
    suspend fun getRandomSongs(size: Int = 50): Result<List<Song>>
    suspend fun getStarred(): Result<StarredContent>
    suspend fun search(query: String): Result<SearchResults>

    suspend fun toggleStar(
        songId: String? = null,
        albumId: String? = null,
        artistId: String? = null,
        currentlyStarred: Boolean,
    ): Result<Unit>

    suspend fun getPlaylists(): Result<List<Playlist>>
    suspend fun getPlaylist(id: String): Result<Playlist>
    suspend fun createPlaylist(name: String, songIds: List<String> = emptyList()): Result<Playlist>
    suspend fun addSongsToPlaylist(playlistId: String, songIds: List<String>): Result<Unit>
    suspend fun removeSongFromPlaylist(playlistId: String, indexToRemove: Int): Result<Unit>
    suspend fun renamePlaylist(playlistId: String, newName: String): Result<Unit>
    suspend fun deletePlaylist(playlistId: String): Result<Unit>

    suspend fun getLyrics(song: Song): Result<Lyrics>
    suspend fun resolveArtistIdByName(name: String): String?
    suspend fun getAlbumMotionCover(albumId: String): MotionCoverInfo?
    suspend fun scrobble(songId: String, submission: Boolean): Result<Unit>

    suspend fun savePlayQueue(songIds: List<String>, currentId: String?, positionMs: Long): Result<Unit>
    suspend fun getPlayQueue(): Result<RemotePlayQueue?>

    suspend fun startScan(): Result<ScanStatus>
    suspend fun getScanStatus(): Result<ScanStatus>

    fun observeSearchHistory(): Flow<List<RecentSearchItem>>
    suspend fun recordRecentSearch(item: RecentSearchItem)
    suspend fun removeRecentSearch(key: String)
    suspend fun clearSearchHistory()
}

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun getSettings(): UserSettings
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setUseDynamicWallpaperColors(enabled: Boolean)
    suspend fun setStreamQuality(quality: StreamQuality)
    suspend fun setAudioCacheMaxMb(maxMb: Int)
    suspend fun setGridDensity(density: GridDensity)
    // Design Lab
    suspend fun setNowPlayingStyle(style: NowPlayingStyle)
    suspend fun setSeekBarStyle(style: SeekBarStyle)
    suspend fun setTrackRowStyle(style: TrackRowStyle)
    suspend fun setFontStyle(style: AppFontStyle)
    suspend fun setNavBarStyle(style: NavBarStyle)
    suspend fun setLiquidAmbienceEnabled(enabled: Boolean)
    suspend fun setShowLyricsPreviewCard(enabled: Boolean)
    suspend fun setAnimatedCoversEnabled(enabled: Boolean)
    suspend fun setAppLanguage(language: AppLanguage)
}
