package com.tunecloud.app.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.tunecloud.app.MainActivity
import com.tunecloud.app.R
import com.tunecloud.app.domain.repository.AuthRepository
import com.tunecloud.app.domain.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class TuneCloudPlaybackService : MediaSessionService() {

    @Inject
    lateinit var audioCacheManager: AudioCacheManager

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var forwardingPlayer: TuneCloudForwardingPlayer? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var networkRecoveryJob: Job? = null
    private var errorRetryJob: Job? = null
    private var bufferingWatchdogJob: Job? = null
    private var autoRetryCount: Int = 0
    @Volatile
    private var lastNetworkSignature: String? = null

    override fun onCreate() {
        super.onCreate()

        // Authentic monochrome TuneCloud 3-bar icon for Pixel AOD, lockscreen & system media player
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_tunecloud_notification)
            }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val dataSourceFactory = audioCacheManager.createCacheDataSourceFactory()
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(/* minimumLoadableRetryCount = */ 6))
        val rawPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        exoPlayer = rawPlayer

        val player = TuneCloudForwardingPlayer(rawPlayer)
        forwardingPlayer = player

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_NOW_PLAYING, true)
        }
        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(CMD_CYCLE_REPEAT, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.accept(
                    sessionCommands,
                    MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
                )
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                val p = session.player
                when (customCommand.customAction) {
                    CMD_TOGGLE_SHUFFLE -> {
                        p.shuffleModeEnabled = !p.shuffleModeEnabled
                        updateNotificationButtons(session)
                    }
                    CMD_CYCLE_REPEAT -> {
                        p.repeatMode = when (p.repeatMode) {
                            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                            else -> Player.REPEAT_MODE_OFF
                        }
                        updateNotificationButtons(session)
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        val session = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent)
            .setCallback(callback)
            .build()

        mediaSession = session
        updateNotificationButtons(session)

        rawPlayer.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                mediaSession?.let(::updateNotificationButtons)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                mediaSession?.let(::updateNotificationButtons)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                autoRetryCount = 0
                errorRetryJob?.cancel()
                bufferingWatchdogJob?.cancel()
                player.onMediaItemTransitioned(mediaItem, reason)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        autoRetryCount = 0
                        errorRetryJob?.cancel()
                        bufferingWatchdogJob?.cancel()
                    }
                    Player.STATE_BUFFERING -> {
                        if (rawPlayer.playWhenReady) {
                            armBufferingWatchdog(rawPlayer, player)
                        }
                    }
                    else -> {
                        bufferingWatchdogJob?.cancel()
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady && rawPlayer.playbackState == Player.STATE_BUFFERING) {
                    armBufferingWatchdog(rawPlayer, player)
                } else if (!playWhenReady) {
                    bufferingWatchdogJob?.cancel()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                bufferingWatchdogJob?.cancel()
                if (rawPlayer.mediaItemCount == 0 || !isRecoverableNetworkError(error)) return
                if (autoRetryCount >= MAX_AUTO_RETRIES) return
                autoRetryCount += 1
                val attempt = autoRetryCount
                val backoffMs = when (attempt) {
                    1 -> 1_000L
                    2 -> 2_200L
                    else -> 3_500L
                }
                errorRetryJob?.cancel()
                errorRetryJob = serviceScope.launch {
                    delay(backoffMs)
                    audioCacheManager.evictAllConnectionPools()
                    player.recoverFromNetworkIssue()
                }
            }
        })

        registerNetworkHandoverCallback(rawPlayer, player)
    }

    private fun isRecoverableNetworkError(error: PlaybackException): Boolean =
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_TIMEOUT -> true
            else -> false
        }

    private fun armBufferingWatchdog(rawPlayer: ExoPlayer, player: TuneCloudForwardingPlayer) {
        bufferingWatchdogJob?.cancel()
        val initialBuffered = rawPlayer.bufferedPosition
        val initialPos = rawPlayer.currentPosition
        val initialMediaId = rawPlayer.currentMediaItem?.mediaId
        bufferingWatchdogJob = serviceScope.launch {
            delay(STUCK_BUFFERING_TIMEOUT_MS)
            if (rawPlayer.playbackState == Player.STATE_BUFFERING &&
                rawPlayer.playWhenReady &&
                rawPlayer.mediaItemCount > 0 &&
                rawPlayer.currentMediaItem?.mediaId == initialMediaId &&
                rawPlayer.currentPosition == initialPos &&
                rawPlayer.bufferedPosition <= initialBuffered + 500L &&
                autoRetryCount < MAX_WATCHDOG_RETRIES
            ) {
                autoRetryCount += 1
                audioCacheManager.evictAllConnectionPools()
                player.recoverFromNetworkIssue()
            }
        }
    }

    private fun registerNetworkHandoverCallback(
        rawPlayer: ExoPlayer,
        player: TuneCloudForwardingPlayer,
    ) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
                onNetworkTopologyChanged(network, caps, rawPlayer, player)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                onNetworkTopologyChanged(network, networkCapabilities, rawPlayer, player)
            }

            override fun onLost(network: Network) {
                serviceScope.launch {
                    audioCacheManager.evictAllConnectionPools()
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    private fun onNetworkTopologyChanged(
        network: Network,
        caps: NetworkCapabilities?,
        rawPlayer: ExoPlayer,
        player: TuneCloudForwardingPlayer,
    ) {
        val transports = buildString {
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) append("W")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true) append("C")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) append("V")
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true) append("E")
        }
        val signature = "${network}:$transports"
        val previous = lastNetworkSignature
        lastNetworkSignature = signature
        // Ignore the very first callback emitted right on registration
        if (previous == null || previous == signature) return

        networkRecoveryJob?.cancel()
        networkRecoveryJob = serviceScope.launch {
            // Let Wi-Fi <-> LTE / Tailscale TUN settle briefly before opening fresh sockets
            delay(450L)
            audioCacheManager.evictAllConnectionPools()
            autoRetryCount = 0
            val needsRecovery = rawPlayer.mediaItemCount > 0 && (
                rawPlayer.playerError != null ||
                    (rawPlayer.playWhenReady &&
                        (rawPlayer.playbackState == Player.STATE_BUFFERING || rawPlayer.playbackState == Player.STATE_IDLE))
                )
            if (needsRecovery) {
                player.recoverFromNetworkIssue()
            }
        }
    }

    /**
     * Ensures MediaSession and Android SystemUI ALWAYS receive accurate duration, seekable state,
     * and full transport controls (including the wavy seekbar and skip arrows) even when streaming
     * live-transcoded ffmpeg pipes (Opus/AAC/MP3 with Accept-Ranges: none and C.TIME_UNSET duration),
     * and handles server-side `timeOffset` seeking transparently for both in-app and lockscreen scrubbing.
     */
    private inner class TuneCloudForwardingPlayer(
        private val delegate: ExoPlayer,
    ) : ForwardingPlayer(delegate) {

        private var pendingSeekJob: Job? = null
        private var offsetItemIndex: Int = -1
        private var offsetSongId: String? = null
        private var pendingOffsetMs: Long? = null
        private var lastTransitionMediaId: String? = null

        private fun clearRepeatOneIfActive() {
            if (delegate.repeatMode == Player.REPEAT_MODE_ONE) {
                delegate.repeatMode = Player.REPEAT_MODE_OFF
            }
        }

        private fun currentKnownDurationMs(): Long {
            val raw = super.getDuration()
            if (raw != C.TIME_UNSET && raw > 0L) return raw
            val metaDur = currentMediaItem?.mediaMetadata?.durationMs
            return if (metaDur != null && metaDur > 0L) metaDur else C.TIME_UNSET
        }

        private fun activeOffsetMs(): Long {
            pendingOffsetMs?.let { return it }
            return SongMediaMapper.timeOffsetMs(currentMediaItem)
        }

        override fun getDuration(): Long = currentKnownDurationMs()

        override fun getCurrentPosition(): Long {
            val offset = activeOffsetMs()
            val raw = if (pendingOffsetMs != null) 0L else super.getCurrentPosition().coerceAtLeast(0L)
            val combined = offset + raw
            val dur = currentKnownDurationMs()
            return if (dur != C.TIME_UNSET && dur > 0L) combined.coerceAtMost(dur) else combined
        }

        override fun getContentPosition(): Long = getCurrentPosition()

        override fun isCurrentMediaItemDynamic(): Boolean = false

        override fun isCurrentMediaItemLive(): Boolean = false

        override fun isCurrentMediaItemSeekable(): Boolean {
            if (super.isCurrentMediaItemSeekable()) return true
            val dur = currentKnownDurationMs()
            return currentMediaItem != null && dur != C.TIME_UNSET && dur > 0L
        }

        override fun getCurrentTimeline(): Timeline {
            val base = super.getCurrentTimeline()
            if (base.isEmpty) return base
            return object : ForwardingTimeline(base) {
                override fun getWindow(
                    windowIndex: Int,
                    window: Window,
                    defaultPositionProjectionUs: Long,
                ): Window {
                    super.getWindow(windowIndex, window, defaultPositionProjectionUs)
                    val metaDurMs = window.mediaItem.mediaMetadata.durationMs
                    if ((window.durationUs == C.TIME_UNSET || window.durationUs <= 0L) &&
                        metaDurMs != null && metaDurMs > 0L
                    ) {
                        window.durationUs = metaDurMs * 1000L
                    }
                    // Live-transcoded chunked HTTP streams must never be treated as infinite live radio
                    window.isDynamic = false
                    window.liveConfiguration = null
                    if (window.durationUs != C.TIME_UNSET && window.durationUs > 0L) {
                        window.isSeekable = true
                    }
                    return window
                }
            }
        }

        private val listenerWrappers = mutableMapOf<Player.Listener, Player.Listener>()

        override fun addListener(listener: Player.Listener) {
            val wrapped = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    listener.onEvents(this@TuneCloudForwardingPlayer, events)
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    listener.onTimelineChanged(getCurrentTimeline(), reason)
                }

                override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                    listener.onAvailableCommandsChanged(getAvailableCommands())
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    listener.onMediaItemTransition(mediaItem, reason)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    listener.onPlaybackStateChanged(playbackState)
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    listener.onPlayWhenReadyChanged(playWhenReady, reason)
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    listener.onIsPlayingChanged(isPlaying)
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    listener.onRepeatModeChanged(repeatMode)
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    listener.onShuffleModeEnabledChanged(shuffleModeEnabled)
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    listener.onPositionDiscontinuity(oldPosition, newPosition, reason)
                }

                override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
                    listener.onPlaybackParametersChanged(playbackParameters)
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    listener.onPlayerError(error)
                }

                override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
                    listener.onPlayerErrorChanged(error)
                }

                override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                    listener.onMediaMetadataChanged(mediaMetadata)
                }

                override fun onIsLoadingChanged(isLoading: Boolean) {
                    listener.onIsLoadingChanged(isLoading)
                }
            }
            listenerWrappers[listener] = wrapped
            delegate.addListener(wrapped)
        }

        override fun removeListener(listener: Player.Listener) {
            val wrapped = listenerWrappers.remove(listener)
            if (wrapped != null) {
                delegate.removeListener(wrapped)
            } else {
                super.removeListener(listener)
            }
        }

        override fun getAvailableCommands(): Player.Commands {
            val base = super.getAvailableCommands()
            if (mediaItemCount <= 0) return base
            val builder = base.buildUpon()
            val dur = currentKnownDurationMs()
            if (dur != C.TIME_UNSET && dur > 0L) {
                builder.add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
            }
            // Keep symmetrical skip controls visible on Pixel lockscreen/notification
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
            builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            builder.add(Player.COMMAND_SEEK_TO_NEXT)
            builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            availableCommands.contains(command)

        override fun seekTo(positionMs: Long) {
            val dur = currentKnownDurationMs()
            val clamped = if (dur != C.TIME_UNSET && dur > 0L) {
                positionMs.coerceIn(0L, dur)
            } else {
                positionMs.coerceAtLeast(0L)
            }
            if (super.isCurrentMediaItemSeekable() && activeOffsetMs() == 0L) {
                super.seekTo(clamped)
                return
            }
            performServerTimeOffsetSeek(clamped)
        }

        override fun setMediaItem(mediaItem: MediaItem) {
            clearRepeatOneIfActive()
            super.setMediaItem(mediaItem)
        }

        override fun setMediaItem(mediaItem: MediaItem, startPositionMs: Long) {
            clearRepeatOneIfActive()
            super.setMediaItem(mediaItem, startPositionMs)
        }

        override fun setMediaItem(mediaItem: MediaItem, resetPosition: Boolean) {
            clearRepeatOneIfActive()
            super.setMediaItem(mediaItem, resetPosition)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>) {
            clearRepeatOneIfActive()
            super.setMediaItems(mediaItems)
        }

        override fun setMediaItems(mediaItems: MutableList<MediaItem>, resetPosition: Boolean) {
            clearRepeatOneIfActive()
            super.setMediaItems(mediaItems, resetPosition)
        }

        override fun setMediaItems(
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ) {
            clearRepeatOneIfActive()
            super.setMediaItems(mediaItems, startIndex, startPositionMs)
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            val isSameItem = mediaItemIndex == currentMediaItemIndex
            if (!isSameItem) {
                clearRepeatOneIfActive()
                clearPendingServerSeek()
                super.seekTo(mediaItemIndex, positionMs)
                return
            }
            if (super.isCurrentMediaItemSeekable() && activeOffsetMs() == 0L) {
                super.seekTo(mediaItemIndex, positionMs)
                return
            }
            performServerTimeOffsetSeek(positionMs.coerceAtLeast(0L))
        }

        override fun seekToPrevious() {
            if (getCurrentPosition() > 3_000L || !super.hasPreviousMediaItem()) {
                seekTo(0L)
            } else {
                clearRepeatOneIfActive()
                clearPendingServerSeek()
                super.seekToPreviousMediaItem()
            }
        }

        override fun seekToPreviousMediaItem() {
            if (super.hasPreviousMediaItem()) {
                clearRepeatOneIfActive()
                clearPendingServerSeek()
                super.seekToPreviousMediaItem()
            } else {
                seekTo(0L)
            }
        }

        override fun seekToNext() {
            if (super.hasNextMediaItem()) {
                clearRepeatOneIfActive()
                clearPendingServerSeek()
                super.seekToNextMediaItem()
            } else {
                seekTo(0L)
            }
        }

        override fun seekToNextMediaItem() {
            if (super.hasNextMediaItem()) {
                clearRepeatOneIfActive()
                clearPendingServerSeek()
                super.seekToNextMediaItem()
            }
        }

        fun onMediaItemTransitioned(mediaItem: MediaItem?, reason: Int) {
            val songId = mediaItem?.mediaId ?: return
            val isRepeat = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (!isRepeat && lastTransitionMediaId != null && lastTransitionMediaId != songId) {
                clearRepeatOneIfActive()
            }
            lastTransitionMediaId = songId
            val itemOffset = SongMediaMapper.timeOffsetMs(mediaItem)
            if (isRepeat && itemOffset > 0L) {
                performServerTimeOffsetSeek(0L)
                return
            }
            val staleIndex = offsetItemIndex
            val staleSongId = offsetSongId
            if (staleSongId != null && staleSongId != songId && staleIndex >= 0) {
                offsetItemIndex = -1
                offsetSongId = null
                restoreZeroOffsetItem(staleIndex, staleSongId)
            }
        }

        private fun clearPendingServerSeek() {
            pendingSeekJob?.cancel()
            pendingSeekJob = null
            pendingOffsetMs = null
        }

        fun recoverFromNetworkIssue() {
            if (delegate.mediaItemCount <= 0) return
            val resumePosMs = getCurrentPosition().coerceAtLeast(0L)
            val shouldPlay = delegate.playWhenReady
            val isLiveTranscode = !super.isCurrentMediaItemSeekable() || activeOffsetMs() > 0L
            if (isLiveTranscode) {
                performServerTimeOffsetSeek(resumePosMs, forcePlay = shouldPlay)
            } else {
                delegate.prepare()
                if (resumePosMs > 0L) {
                    delegate.seekTo(resumePosMs)
                }
                if (shouldPlay) {
                    delegate.play()
                }
            }
        }

        private fun performServerTimeOffsetSeek(targetMs: Long, forcePlay: Boolean? = null) {
            val idx = delegate.currentMediaItemIndex
            if (idx !in 0 until delegate.mediaItemCount) return
            val currentItem = delegate.getMediaItemAt(idx)
            val song = SongMediaMapper.fromMediaItem(currentItem)
            val wasQueued = SongMediaMapper.isUserQueued(currentItem)
            val wasPlaying = forcePlay ?: (delegate.isPlaying || delegate.playWhenReady)
            val offsetSec = (targetMs / 1000L).toInt().coerceAtLeast(0)
            val offsetMs = offsetSec * 1000L

            pendingSeekJob?.cancel()
            pendingOffsetMs = offsetMs
            offsetItemIndex = if (offsetSec > 0) idx else -1
            offsetSongId = if (offsetSec > 0) song.id else null

            pendingSeekJob = serviceScope.launch {
                try {
                    val quality = settingsRepository.getSettings().streamQuality
                    val streamUrl = authRepository.buildStreamUrl(song.id, quality, offsetSec) ?: return@launch
                    val coverUrl = authRepository.buildCoverArtUrl(song.coverArtId, size = 800)
                    val replacement = SongMediaMapper.toMediaItem(
                        song = song,
                        streamUrl = streamUrl,
                        coverArtUrl = coverUrl,
                        quality = quality,
                        timeOffsetSec = offsetSec,
                        userQueued = wasQueued,
                    )
                    if (idx !in 0 until delegate.mediaItemCount) return@launch
                    if (delegate.getMediaItemAt(idx).mediaId != song.id) return@launch
                    delegate.replaceMediaItem(idx, replacement)
                    delegate.seekTo(idx, 0L)
                    delegate.prepare()
                    if (wasPlaying) delegate.play()
                } finally {
                    pendingOffsetMs = null
                }
            }
        }

        private fun restoreZeroOffsetItem(index: Int, expectedSongId: String) {
            serviceScope.launch {
                if (index !in 0 until delegate.mediaItemCount) return@launch
                val staleItem = delegate.getMediaItemAt(index)
                if (staleItem.mediaId != expectedSongId) return@launch
                if (SongMediaMapper.timeOffsetMs(staleItem) == 0L) return@launch
                val song = SongMediaMapper.fromMediaItem(staleItem)
                val wasQueued = SongMediaMapper.isUserQueued(staleItem)
                val quality = settingsRepository.getSettings().streamQuality
                val streamUrl = authRepository.buildStreamUrl(song.id, quality, 0) ?: return@launch
                val coverUrl = authRepository.buildCoverArtUrl(song.coverArtId, size = 800)
                val zeroItem = SongMediaMapper.toMediaItem(
                    song = song,
                    streamUrl = streamUrl,
                    coverArtUrl = coverUrl,
                    quality = quality,
                    timeOffsetSec = 0,
                    userQueued = wasQueued,
                )
                if (index in 0 until delegate.mediaItemCount && delegate.getMediaItemAt(index).mediaId == expectedSongId) {
                    delegate.replaceMediaItem(index, zeroItem)
                }
            }
        }
    }

    private fun updateNotificationButtons(session: MediaSession) {
        val player = session.player
        val shuffleIcon = if (player.shuffleModeEnabled) {
            CommandButton.ICON_SHUFFLE_ON
        } else {
            CommandButton.ICON_SHUFFLE_OFF
        }
        val shuffleDrawable = if (player.shuffleModeEnabled) {
            R.drawable.ic_media_shuffle_on
        } else {
            R.drawable.ic_media_shuffle_off
        }
        val shuffleButton = CommandButton.Builder(shuffleIcon)
            .setCustomIconResId(shuffleDrawable)
            .setDisplayName(getString(R.string.common_shuffle))
            .setSessionCommand(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()

        val (repeatIcon, repeatDrawable) = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.drawable.ic_media_repeat_one
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.drawable.ic_media_repeat_all
            else -> CommandButton.ICON_REPEAT_OFF to R.drawable.ic_media_repeat_off
        }
        val repeatButton = CommandButton.Builder(repeatIcon)
            .setCustomIconResId(repeatDrawable)
            .setDisplayName(getString(R.string.common_repeat))
            .setSessionCommand(SessionCommand(CMD_CYCLE_REPEAT, Bundle.EMPTY))
            .build()

        session.setMediaButtonPreferences(listOf(shuffleButton, repeatButton))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Stop playback, tear down the session cleanly, and remove the notification when swiped away from Recents.
        // Minimizing the app or turning off the screen does NOT invoke onTaskRemoved, so background playback stays intact.
        serviceScope.cancel()
        exoPlayer?.run {
            playWhenReady = false
            pause()
            stop()
            clearMediaItems()
            release()
        }
        exoPlayer = null
        mediaSession?.release()
        mediaSession = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        networkCallback?.let { cb ->
            runCatching {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            }
        }
        networkCallback = null
        networkRecoveryJob?.cancel()
        errorRetryJob?.cancel()
        bufferingWatchdogJob?.cancel()
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        forwardingPlayer = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "open_now_playing"
        private const val CMD_TOGGLE_SHUFFLE = "com.tunecloud.app.CMD_TOGGLE_SHUFFLE"
        private const val CMD_CYCLE_REPEAT = "com.tunecloud.app.CMD_CYCLE_REPEAT"
        private const val MAX_AUTO_RETRIES = 3
        private const val MAX_WATCHDOG_RETRIES = 2
        private const val STUCK_BUFFERING_TIMEOUT_MS = 14_000L
    }
}
