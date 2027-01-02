package com.tunecloud.app.player

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import com.tunecloud.app.R
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.model.StreamQuality
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.LibraryRepository
import com.tunecloud.app.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class PlaybackSourceType(val headerLabel: String) {
    ALBUM("Из альбома"),
    ARTIST("Из артиста"),
    PLAYLIST("Из плейлиста"),
    FAVORITES("Из избранного"),
    LIBRARY("Из библиотеки"),
    SEARCH("Из поиска"),
    MIX("Из микса"),
    QUEUE("Из очереди"),
}

data class PlaybackSource(
    val type: PlaybackSourceType,
    val title: String,
    val targetId: String? = null,
)

data class PlayerNotice(
    val messageResId: Int,
    val arg: String? = null,
)

data class PlaybackUiState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val queueUserQueuedFlags: List<Boolean> = emptyList(),
    val currentIndex: Int = -1,
    val playbackSource: PlaybackSource? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val activeStreamQuality: StreamQuality = StreamQuality.ORIGINAL,
    val errorMessage: String? = null,
) {
    val isCurrentFromQueue: Boolean
        get() = queueUserQueuedFlags.getOrNull(currentIndex) == true
}

@OptIn(UnstableApi::class)
@Singleton
class PlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val audioCacheManager: AudioCacheManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _notices = MutableSharedFlow<PlayerNotice>(extraBufferCapacity = 4)
    val notices: SharedFlow<PlayerNotice> = _notices.asSharedFlow()

    private val scrobbleTracker = ScrobbleTracker()
    private var controller: MediaController? = null
    private var connectDeferred: Deferred<MediaController?>? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var queueSyncJob: Job? = null
    private var nowPlayingScrobbleJob: Job? = null
    private var pendingSeekJob: Job? = null
    // Guards optimistic rapid Next/Prev/Pager skips from being flashed back by stale MediaController IPC events
    private var pendingTargetIndex: Int? = null
    private var pendingTargetExpiresAtMs: Long = 0L
    private var lastSkipAtMs: Long = 0L

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val timelineChanged = events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                _state.value.queue.size != player.mediaItemCount
            syncFromPlayer(player, rebuildQueue = timelineChanged)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val songId = mediaItem?.mediaId ?: return
            val isRepeat = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            // Mark track started on Main.immediate (thread-safe) and debounce network nowPlaying ping
            val shouldAnnounce = scrobbleTracker.onTrackStarted(songId, forceRestart = isRepeat)
            if (shouldAnnounce) {
                nowPlayingScrobbleJob?.cancel()
                nowPlayingScrobbleJob = scope.launch(Dispatchers.IO) {
                    delay(1_500L)
                    libraryRepository.scrobble(songId, submission = false)
                }
            }
            scheduleQueueSync()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && _state.value.errorMessage != null) {
                _state.update { it.copy(errorMessage = null) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startPositionTicker()
            } else {
                stopPositionTicker()
                scheduleQueueSync()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val isNetworkError = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            val msg = if (isNetworkError) {
                context.getString(R.string.error_network_unreachable)
            } else {
                context.getString(
                    R.string.error_playback,
                    error.localizedMessage ?: error.errorCodeName,
                )
            }
            _state.update { it.copy(errorMessage = msg) }
        }
    }

    init {
        scope.launch {
            settingsRepository.settings.collect { settings ->
                _state.update { it.copy(activeStreamQuality = settings.streamQuality) }
            }
        }
        // When user switches server URL (e.g. LAN <-> Tailscale), rebuild active queue URLs seamlessly
        scope.launch {
            authRepository.serverConfig
                .filterNotNull()
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    rebuildQueueUrlsForNewServer()
                }
        }
        ensureConnected()
    }

    fun ensureConnected() {
        if (controller?.isConnected == true || connectDeferred?.isActive == true) return
        scope.launch { requireController(emitError = false) }
    }

    private suspend fun requireController(emitError: Boolean = true): MediaController? {
        controller?.let { existingMc ->
            if (existingMc.isConnected) return existingMc
            runCatching { existingMc.release() }
            controller = null
        }
        val existing = connectDeferred
        if (existing != null && existing.isActive) {
            val result = existing.await()
            if (result == null && emitError) {
                _state.update { it.copy(errorMessage = context.getString(R.string.error_audio_service)) }
            }
            return result
        }
        val deferred = scope.async {
            try {
                val token = SessionToken(context, ComponentName(context, TuneCloudPlaybackService::class.java))
                val mc = MediaController.Builder(context, token)
                    .setListener(object : MediaController.Listener {
                        override fun onDisconnected(disconnected: MediaController) {
                            if (controller === disconnected) {
                                controller = null
                                stopPositionTicker()
                            }
                        }
                    })
                    .buildAsync()
                    .await()
                val prev = controller
                if (prev != null && prev.isConnected && prev !== mc) {
                    runCatching { mc.release() }
                    prev
                } else {
                    controller = mc
                    mc.addListener(playerListener)
                    syncFromPlayer(mc, rebuildQueue = true)
                    if (mc.isPlaying) {
                        startPositionTicker()
                    }
                    mc
                }
            } catch (_: Exception) {
                null
            } finally {
                connectDeferred = null
            }
        }
        connectDeferred = deferred
        val result = deferred.await()
        if (result == null && emitError) {
            _state.update { it.copy(errorMessage = context.getString(R.string.error_audio_service)) }
        }
        return result
    }

    private suspend fun rebuildQueueUrlsForNewServer() {
        val mc = controller ?: return
        val currentQueue = _state.value.queue
        if (currentQueue.isEmpty()) return
        val currentIdx = _state.value.currentIndex.coerceIn(0, currentQueue.lastIndex)
        val posMs = _state.value.positionMs.coerceAtLeast(0L)
        val wasPlaying = mc.isPlaying
        val quality = settingsRepository.getSettings().streamQuality
        val queuedFlags = _state.value.queueUserQueuedFlags
        val rebuilt = currentQueue.mapIndexedNotNull { idx, song ->
            buildMediaItem(song, quality, timeOffsetSec = 0, userQueued = queuedFlags.getOrElse(idx) { false })
        }
        if (rebuilt.isEmpty()) return
        val safeIdx = currentIdx.coerceIn(0, rebuilt.lastIndex)
        mc.setMediaItems(rebuilt, safeIdx, posMs)
        mc.prepare()
        if (wasPlaying) mc.play()
        syncFromPlayer(mc, rebuildQueue = true)
    }

    fun playSongs(
        songs: List<Song>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        source: PlaybackSource? = null,
    ) {
        if (songs.isEmpty()) return
        scope.launch {
            val mc = requireController() ?: return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val items = songs.mapNotNull { buildMediaItem(it, quality) }
            if (items.isEmpty()) return@launch

            val safeIndex = if (shuffle && startIndex == 0 && items.size > 1) {
                items.indices.random()
            } else {
                startIndex.coerceIn(0, items.lastIndex)
            }
            pendingSeekJob?.cancel()
            pendingTargetIndex = safeIndex
            pendingTargetExpiresAtMs = SystemClock.elapsedRealtime() + 2_200L
            // Optimistic UI update for instant 0ms responsiveness
            _state.update {
                it.copy(
                    queue = songs,
                    queueUserQueuedFlags = List(songs.size) { false },
                    currentIndex = safeIndex,
                    currentSong = songs.getOrNull(safeIndex),
                    playbackSource = source,
                    positionMs = 0L,
                    durationMs = songs.getOrNull(safeIndex)?.durationMs ?: 0L,
                    shuffleEnabled = shuffle,
                    repeatMode = if (it.repeatMode == RepeatMode.ONE) RepeatMode.OFF else it.repeatMode,
                )
            }
            clearRepeatOneIfActive(mc)
            mc.shuffleModeEnabled = shuffle
            mc.setMediaItems(items, safeIndex, 0L)
            mc.prepare()
            mc.play()
            scheduleQueueSync()
        }
    }

    /**
     * Spotify-style FIFO "Add to Queue" staging zone:
     * Inserts right after the current track AND any previously user-queued tracks,
     * so swiping Track 1 then Track 2 plays [Current -> Track 1 -> Track 2 -> rest of context].
     */
    fun enqueueNext(song: Song) {
        scope.launch {
            val mc = requireController() ?: return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val item = buildMediaItem(song, quality, userQueued = true) ?: return@launch
            if (mc.mediaItemCount == 0) {
                _state.update { it.copy(playbackSource = PlaybackSource(PlaybackSourceType.QUEUE, "")) }
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
            } else {
                var insertIndex = (mc.currentMediaItemIndex + 1).coerceIn(0, mc.mediaItemCount)
                while (insertIndex < mc.mediaItemCount && SongMediaMapper.isUserQueued(mc.getMediaItemAt(insertIndex))) {
                    insertIndex++
                }
                mc.addMediaItem(insertIndex, item)
            }
            syncFromPlayer(mc, rebuildQueue = true)
            scheduleQueueSync()
            _notices.tryEmit(PlayerNotice(R.string.feedback_added_to_queue, song.title))
        }
    }

    fun playNext(song: Song) {
        scope.launch {
            val mc = requireController() ?: return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val item = buildMediaItem(song, quality, userQueued = true) ?: return@launch
            if (mc.mediaItemCount == 0) {
                _state.update { it.copy(playbackSource = PlaybackSource(PlaybackSourceType.QUEUE, "")) }
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
            } else {
                val insertIndex = (mc.currentMediaItemIndex + 1).coerceAtMost(mc.mediaItemCount)
                mc.addMediaItem(insertIndex, item)
            }
            syncFromPlayer(mc, rebuildQueue = true)
            scheduleQueueSync()
            _notices.tryEmit(PlayerNotice(R.string.feedback_playing_next, song.title))
        }
    }

    fun addToQueue(song: Song) {
        scope.launch {
            val mc = requireController() ?: return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val item = buildMediaItem(song, quality, userQueued = true) ?: return@launch
            if (mc.mediaItemCount == 0) {
                _state.update { it.copy(playbackSource = PlaybackSource(PlaybackSourceType.QUEUE, "")) }
                mc.setMediaItem(item)
                mc.prepare()
                mc.play()
            } else {
                mc.addMediaItem(item)
            }
            syncFromPlayer(mc, rebuildQueue = true)
            scheduleQueueSync()
            _notices.tryEmit(PlayerNotice(R.string.feedback_added_to_queue, song.title))
        }
    }

    fun addSongsToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        scope.launch {
            val mc = requireController() ?: return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val items = songs.mapNotNull { buildMediaItem(it, quality, userQueued = true) }
            if (items.isEmpty()) return@launch
            if (mc.mediaItemCount == 0) {
                _state.update { it.copy(playbackSource = PlaybackSource(PlaybackSourceType.QUEUE, "")) }
                mc.setMediaItems(items, 0, 0L)
                mc.prepare()
                mc.play()
            } else {
                mc.addMediaItems(items)
            }
            syncFromPlayer(mc, rebuildQueue = true)
            scheduleQueueSync()
            _notices.tryEmit(PlayerNotice(R.string.feedback_added_tracks_to_queue, items.size.toString()))
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val mc = controller ?: return
        if (fromIndex == toIndex) return
        if (fromIndex !in 0 until mc.mediaItemCount || toIndex !in 0 until mc.mediaItemCount) return
        val curIdx = mc.currentMediaItemIndex
        // Never move the currently playing track or reorder upcoming tracks above the current track
        if (fromIndex == curIdx) return
        val safeTo = if (curIdx >= 0 && fromIndex > curIdx) {
            toIndex.coerceAtLeast((curIdx + 1).coerceAtMost(mc.mediaItemCount - 1))
        } else {
            toIndex
        }
        if (fromIndex == safeTo) return
        mc.moveMediaItem(fromIndex, safeTo)
        syncFromPlayer(mc, rebuildQueue = true)
        scheduleQueueSync()
    }

    fun removeQueueItem(index: Int) {
        val mc = controller ?: return
        if (index !in 0 until mc.mediaItemCount) return
        mc.removeMediaItem(index)
        syncFromPlayer(mc, rebuildQueue = true)
        scheduleQueueSync()
    }

    private fun clearRepeatOneIfActive(mc: MediaController) {
        if (mc.repeatMode == Player.REPEAT_MODE_ONE) {
            mc.repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    private fun dispatchOptimisticIndexSkip(mc: MediaController, targetIdx: Int, targetSong: Song, autoPlay: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val rapid = (now - lastSkipAtMs) <= 240L
        val leavingCurrentTrack = targetIdx != _state.value.currentIndex
        lastSkipAtMs = now
        pendingTargetIndex = targetIdx
        pendingTargetExpiresAtMs = now + 2_200L

        if (leavingCurrentTrack) {
            clearRepeatOneIfActive(mc)
        }

        _state.update {
            it.copy(
                currentIndex = targetIdx,
                currentSong = targetSong,
                positionMs = 0L,
                durationMs = targetSong.durationMs,
                repeatMode = if (leavingCurrentTrack && it.repeatMode == RepeatMode.ONE) RepeatMode.OFF else it.repeatMode,
            )
        }

        pendingSeekJob?.cancel()
        if (rapid) {
            // Coalesce burst skips so ExoPlayer doesn't churn through intermediate network tracks & emit stale indices
            pendingSeekJob = scope.launch {
                delay(115L)
                pendingTargetExpiresAtMs = SystemClock.elapsedRealtime() + 2_200L
                val activeMc = controller?.takeIf { it.isConnected } ?: return@launch
                if (targetIdx in 0 until activeMc.mediaItemCount) {
                    val needsPrepare = activeMc.playbackState == Player.STATE_IDLE || activeMc.playerError != null
                    if (needsPrepare) {
                        audioCacheManager.evictAllConnectionPools()
                        _state.update { it.copy(errorMessage = null) }
                    }
                    activeMc.seekTo(targetIdx, 0L)
                    if (needsPrepare) activeMc.prepare()
                    if (autoPlay && !activeMc.isPlaying) activeMc.play()
                }
            }
        } else {
            pendingSeekJob = null
            val needsPrepare = mc.playbackState == Player.STATE_IDLE || mc.playerError != null
            if (needsPrepare) {
                audioCacheManager.evictStreamConnectionPool()
                _state.update { it.copy(errorMessage = null) }
            }
            mc.seekTo(targetIdx, 0L)
            if (needsPrepare) mc.prepare()
            if (autoPlay && !mc.isPlaying) mc.play()
        }
    }

    fun skipToQueueIndex(index: Int) {
        val mc = controller?.takeIf { it.isConnected } ?: return
        val currentQueue = _state.value.queue
        if (index !in 0 until mc.mediaItemCount) return
        val targetSong = currentQueue.getOrNull(index)
        if (targetSong != null) {
            dispatchOptimisticIndexSkip(mc, index, targetSong, autoPlay = true)
        } else {
            if (index != mc.currentMediaItemIndex) {
                clearRepeatOneIfActive(mc)
            }
            val needsPrepare = mc.playbackState == Player.STATE_IDLE || mc.playerError != null
            mc.seekTo(index, 0L)
            if (needsPrepare) mc.prepare()
            if (!mc.isPlaying) mc.play()
        }
    }

    fun togglePlayPause() {
        scope.launch {
            val mc = requireController() ?: return@launch
            if (mc.isPlaying) {
                mc.pause()
            } else {
                if (mc.playbackState == Player.STATE_ENDED && mc.mediaItemCount > 0) {
                    mc.seekTo(0, 0L)
                }
                if (mc.playbackState == Player.STATE_IDLE || mc.playerError != null) {
                    audioCacheManager.evictAllConnectionPools()
                    _state.update { it.copy(errorMessage = null) }
                    mc.prepare()
                }
                mc.play()
            }
        }
    }

    fun seekToFraction(fraction: Float) {
        val dur = _state.value.durationMs.takeIf { it > 0L }
            ?: _state.value.currentSong?.durationMs
            ?: return
        seekTo((fraction.coerceIn(0f, 1f) * dur).toLong())
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        val currentSong = _state.value.currentSong
        val maxDuration = (_state.value.durationMs.takeIf { it > 0L } ?: currentSong?.durationMs ?: Long.MAX_VALUE)
        val clamped = positionMs.coerceIn(0L, maxDuration)
        // TuneCloudForwardingPlayer handles both native seeks and server-side `timeOffset` seeks under transcoding
        mc.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun skipNext() {
        val mc = controller ?: return
        val currentQueue = _state.value.queue
        if (currentQueue.isEmpty()) return

        if (!mc.shuffleModeEnabled) {
            val baseIdx = (pendingTargetIndex ?: _state.value.currentIndex).coerceIn(0, currentQueue.lastIndex)
            val nextIdx = when {
                baseIdx + 1 <= currentQueue.lastIndex -> baseIdx + 1
                mc.repeatMode == Player.REPEAT_MODE_ALL -> 0
                else -> return
            }
            dispatchOptimisticIndexSkip(mc, nextIdx, currentQueue[nextIdx])
            return
        }

        if (!mc.hasNextMediaItem()) return
        clearRepeatOneIfActive(mc)
        val nextIdx = mc.nextMediaItemIndex
        if (nextIdx in currentQueue.indices) {
            pendingSeekJob?.cancel()
            pendingSeekJob = null
            pendingTargetIndex = nextIdx
            pendingTargetExpiresAtMs = SystemClock.elapsedRealtime() + 2_200L
            val nextSong = currentQueue[nextIdx]
            _state.update {
                it.copy(
                    currentIndex = nextIdx,
                    currentSong = nextSong,
                    positionMs = 0L,
                    durationMs = nextSong.durationMs,
                    repeatMode = if (it.repeatMode == RepeatMode.ONE) RepeatMode.OFF else it.repeatMode,
                )
            }
        }
        val needsPrepare = mc.playbackState == Player.STATE_IDLE || mc.playerError != null
        mc.seekToNextMediaItem()
        if (needsPrepare) {
            audioCacheManager.evictStreamConnectionPool()
            _state.update { it.copy(errorMessage = null) }
            mc.prepare()
            mc.play()
        }
    }

    fun skipPrevious() {
        val mc = controller ?: return
        val currentQueue = _state.value.queue
        if (currentQueue.isEmpty()) return

        val inRapidSkip = pendingTargetIndex != null && SystemClock.elapsedRealtime() < pendingTargetExpiresAtMs
        val effectivePosMs = mc.currentPosition.coerceAtLeast(0L)
        if (!inRapidSkip && (effectivePosMs > 3_000L || !mc.hasPreviousMediaItem())) {
            seekTo(0L)
            return
        }

        if (!mc.shuffleModeEnabled) {
            val baseIdx = (pendingTargetIndex ?: _state.value.currentIndex).coerceIn(0, currentQueue.lastIndex)
            val prevIdx = when {
                baseIdx - 1 >= 0 -> baseIdx - 1
                mc.repeatMode == Player.REPEAT_MODE_ALL -> currentQueue.lastIndex
                else -> {
                    seekTo(0L)
                    return
                }
            }
            dispatchOptimisticIndexSkip(mc, prevIdx, currentQueue[prevIdx])
            return
        }

        clearRepeatOneIfActive(mc)
        val prevIdx = mc.previousMediaItemIndex
        if (prevIdx in currentQueue.indices) {
            pendingSeekJob?.cancel()
            pendingSeekJob = null
            pendingTargetIndex = prevIdx
            pendingTargetExpiresAtMs = SystemClock.elapsedRealtime() + 2_200L
            val prevSong = currentQueue[prevIdx]
            _state.update {
                it.copy(
                    currentIndex = prevIdx,
                    currentSong = prevSong,
                    positionMs = 0L,
                    durationMs = prevSong.durationMs,
                    repeatMode = if (it.repeatMode == RepeatMode.ONE) RepeatMode.OFF else it.repeatMode,
                )
            }
        }
        val needsPrepare = mc.playbackState == Player.STATE_IDLE || mc.playerError != null
        mc.seekToPreviousMediaItem()
        if (needsPrepare) {
            audioCacheManager.evictStreamConnectionPool()
            _state.update { it.copy(errorMessage = null) }
            mc.prepare()
            mc.play()
        }
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
        syncFromPlayer(mc, rebuildQueue = false)
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncFromPlayer(mc, rebuildQueue = false)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        val endTimeMs = System.currentTimeMillis() + minutes * 60_000L
        sleepTimerJob = scope.launch {
            while (isActive) {
                val remaining = endTimeMs - System.currentTimeMillis()
                if (remaining <= 0L) {
                    controller?.pause()
                    _state.update { it.copy(sleepTimerRemainingMs = null) }
                    break
                }
                _state.update { it.copy(sleepTimerRemainingMs = remaining) }
                delay(1_000L)
            }
        }
    }

    fun toggleCurrentSongStar() {
        val current = _state.value.currentSong ?: return
        val newStarred = !current.starred
        updateSongStarState(current.id, newStarred)
        scope.launch(Dispatchers.IO) {
            val result = libraryRepository.toggleStar(
                songId = current.id,
                currentlyStarred = current.starred,
            )
            if (result.isFailure) {
                updateSongStarState(current.id, current.starred)
            }
        }
    }

    fun updateSongStarState(songId: String, starred: Boolean) {
        _state.update { st ->
            st.copy(
                currentSong = st.currentSong?.let { if (it.id == songId) it.copy(starred = starred) else it },
                queue = st.queue.map { if (it.id == songId) it.copy(starred = starred) else it },
            )
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun emitNotice(notice: PlayerNotice) {
        _notices.tryEmit(notice)
    }

    fun stopAndClear() {
        sleepTimerJob?.cancel()
        nowPlayingScrobbleJob?.cancel()
        pendingSeekJob?.cancel()
        pendingSeekJob = null
        stopPositionTicker()
        pendingTargetIndex = null
        scrobbleTracker.reset()
        controller?.stop()
        controller?.clearMediaItems()
        _state.value = PlaybackUiState(activeStreamQuality = _state.value.activeStreamQuality)
    }

    fun restoreRemoteQueueIfEmpty() {
        scope.launch {
            val mc = requireController() ?: return@launch
            if (mc.mediaItemCount > 0) return@launch
            val remote = libraryRepository.getPlayQueue().getOrNull() ?: return@launch
            if (remote.songs.isEmpty()) return@launch
            val quality = settingsRepository.getSettings().streamQuality
            val items = remote.songs.mapNotNull { buildMediaItem(it, quality) }
            if (items.isEmpty()) return@launch
            val startIdx = remote.songs.indexOfFirst { it.id == remote.currentSongId }
                .takeIf { it >= 0 } ?: 0
            mc.setMediaItems(items, startIdx, remote.positionMs.coerceAtLeast(0L))
            mc.prepare()
            syncFromPlayer(mc, rebuildQueue = true)
        }
    }

    private fun buildMediaItem(
        song: Song,
        quality: StreamQuality,
        timeOffsetSec: Int = 0,
        userQueued: Boolean = false,
    ): MediaItem? {
        val streamUrl = authRepository.buildStreamUrl(song.id, quality, timeOffsetSec) ?: return null
        val coverUrl = authRepository.buildCoverArtUrl(song.coverArtId, size = 800)
        return SongMediaMapper.toMediaItem(
            song = song,
            streamUrl = streamUrl,
            coverArtUrl = coverUrl,
            quality = quality,
            timeOffsetSec = timeOffsetSec,
            userQueued = userQueued,
        )
    }

    private fun syncFromPlayer(player: Player, rebuildQueue: Boolean) {
        val count = player.mediaItemCount
        var queueUserQueuedFlags = _state.value.queueUserQueuedFlags
        val queue = if (rebuildQueue || queueUserQueuedFlags.size != count) {
            val existingStarred = _state.value.queue.associate { it.id to it.starred }
            val flags = ArrayList<Boolean>(count)
            buildList(count) {
                for (i in 0 until count) {
                    val mediaItem = player.getMediaItemAt(i)
                    flags.add(SongMediaMapper.isUserQueued(mediaItem))
                    val mapped = SongMediaMapper.fromMediaItem(mediaItem)
                    val overriddenStar = existingStarred[mapped.id]
                    add(if (overriddenStar != null) mapped.copy(starred = overriddenStar) else mapped)
                }
            }.also { queueUserQueuedFlags = flags }
        } else {
            _state.value.queue
        }

        val playerIdx = player.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val now = SystemClock.elapsedRealtime()
        val pending = pendingTargetIndex
        val seekInFlight = pendingSeekJob?.isActive == true
        val keepOptimistic = pending != null &&
            pending in queue.indices &&
            (seekInFlight || (playerIdx != pending && now < pendingTargetExpiresAtMs))

        if (pending != null && !seekInFlight && (playerIdx == pending || now >= pendingTargetExpiresAtMs)) {
            pendingTargetIndex = null
        }

        val effectiveIdx = if (keepOptimistic) pending else playerIdx
        val currentSong = queue.getOrNull(effectiveIdx)
        val rawDuration = when {
            keepOptimistic -> currentSong?.durationMs ?: 0L
            else -> player.duration.takeIf { it > 0L } ?: currentSong?.durationMs ?: 0L
        }
        val effectivePositionMs = when {
            keepOptimistic -> 0L
            else -> {
                val pos = player.currentPosition.coerceAtLeast(0L)
                if (rawDuration > 0L) pos.coerceAtMost(rawDuration) else pos
            }
        }

        _state.update { st ->
            st.copy(
                currentSong = currentSong,
                queue = queue,
                queueUserQueuedFlags = queueUserQueuedFlags,
                currentIndex = effectiveIdx,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = effectivePositionMs,
                durationMs = rawDuration,
                repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    else -> RepeatMode.OFF
                },
                shuffleEnabled = player.shuffleModeEnabled,
            )
        }
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            while (isActive) {
                val mc = controller ?: break
                val hasPendingSkip = pendingTargetIndex != null &&
                    (pendingSeekJob?.isActive == true || SystemClock.elapsedRealtime() < pendingTargetExpiresAtMs)
                if (!hasPendingSkip) {
                    val currentSong = _state.value.currentSong
                    val dur = mc.duration.takeIf { it > 0L } ?: currentSong?.durationMs ?: 0L
                    val rawPos = mc.currentPosition.coerceAtLeast(0L)
                    val pos = if (dur > 0L) rawPos.coerceAtMost(dur) else rawPos
                    _state.update { it.copy(positionMs = pos, durationMs = dur) }

                    if (currentSong != null && scrobbleTracker.shouldSubmitScrobble(currentSong.id, pos, dur)) {
                        launch(Dispatchers.IO) {
                            libraryRepository.scrobble(currentSong.id, submission = true)
                        }
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun scheduleQueueSync() {
        queueSyncJob?.cancel()
        queueSyncJob = scope.launch(Dispatchers.IO) {
            delay(3_000L)
            val snap = _state.value
            if (snap.queue.isNotEmpty()) {
                libraryRepository.savePlayQueue(
                    songIds = snap.queue.map { it.id },
                    currentId = snap.currentSong?.id,
                    positionMs = snap.positionMs,
                )
            }
        }
    }
}
