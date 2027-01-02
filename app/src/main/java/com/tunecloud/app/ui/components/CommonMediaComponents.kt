package com.tunecloud.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.Album
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.AudioQuality
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.domain.model.StreamQuality
import com.tunecloud.app.domain.model.TrackRowStyle
import com.tunecloud.app.ui.theme.LocalDesignSettings
import com.tunecloud.app.ui.theme.LocalHairlineBorder
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return formatDurationSec(totalSec)
}

fun formatDurationSec(totalSec: Int): String {
    val safe = totalSec.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

@Composable
fun SectionHeaderRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (actionLabel != null && onActionClick != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
fun AudioQualityPill(
    quality: AudioQuality,
    streamQuality: StreamQuality = StreamQuality.ORIGINAL,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val badgeText = quality.formatBadge(streamQuality)
    if (badgeText.isBlank()) return

    val highlight = streamQuality == StreamQuality.ORIGINAL && quality.isLossless
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (highlight) accentColor.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.07f),
        border = BorderStroke(
            width = 0.8.dp,
            color = if (highlight) accentColor.copy(alpha = 0.36f) else Color.White.copy(alpha = 0.12f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (highlight) {
                Icon(
                    imageVector = Icons.Rounded.HighQuality,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) accentColor else Color.White.copy(alpha = 0.80f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun AlbumCard(
    album: Album,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showMetaFooter: Boolean = false,
) {
    val hairline = LocalHairlineBorder.current
    Column(
        modifier = modifier
            .expressiveClickable(pressedScale = 0.955f, onClick = onClick)
            .padding(2.dp),
    ) {
        Surface(
            shape = if (compact) RoundedCornerShape(12.dp) else RoundedCornerShape(16.dp),
            border = BorderStroke(0.7.dp, hairline),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            CoverArtwork(
                coverArtId = album.coverArtId,
                coverArtUrl = coverUrl,
                contentDescription = album.title,
                shape = if (compact) RoundedCornerShape(12.dp) else RoundedCornerShape(16.dp),
                sizePx = if (compact) 360 else 500,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
        }
        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
        Text(
            text = album.title,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (showMetaFooter) {
                album.artist
            } else {
                buildString {
                    append(album.artist)
                    album.year?.let { append(" · $it") }
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showMetaFooter && !compact && (album.year != null || album.durationSec > 0)) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = album.year?.toString().orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                if (album.durationSec > 0) {
                    Text(
                        text = formatDurationSec(album.durationSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistCard(
    artist: Artist,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val hairline = LocalHairlineBorder.current
    Column(
        modifier = modifier
            .expressiveClickable(pressedScale = 0.955f, onClick = onClick)
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            border = BorderStroke(0.8.dp, hairline),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            CoverArtwork(
                coverArtId = artist.coverArtId,
                coverArtUrl = coverUrl,
                contentDescription = artist.name,
                shape = CircleShape,
                sizePx = if (compact) 320 else 440,
                fallback = ArtworkFallback.ARTIST,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
        }
        Spacer(Modifier.height(if (compact) 7.dp else 9.dp))
        Text(
            text = artist.name,
            style = if (compact) {
                MaterialTheme.typography.labelLarge
            } else {
                MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        val meta = when {
            artist.trackCount > 0 && artist.albumCount > 0 ->
                "${tr(R.string.common_tracks_count, artist.trackCount)} · ${tr(R.string.common_albums_short, artist.albumCount)}"
            artist.trackCount > 0 -> tr(R.string.common_tracks_count, artist.trackCount)
            artist.albumCount > 0 -> tr(R.string.common_albums_short, artist.albumCount)
            else -> ""
        }
        if (meta.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = meta,
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun ArtistRow(
    artist: Artist,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val style = LocalDesignSettings.current.trackRowStyle
    val hairline = LocalHairlineBorder.current

    if (style == TrackRowStyle.CARDS_NAMIDA) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .expressiveClickable(pressedScale = 0.98f, onClick = onClick),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, hairline),
        ) {
            ArtistRowInner(artist, coverUrl)
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 6.dp),
            ) {
                ArtistRowInner(artist, coverUrl)
            }
            HorizontalDivider(
                modifier = Modifier.padding(start = 76.dp, end = 16.dp),
                thickness = 0.5.dp,
                color = hairline.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
private fun ArtistRowInner(artist: Artist, coverUrl: String?) {
    Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArtwork(
            coverArtId = artist.coverArtId,
            coverArtUrl = coverUrl,
            contentDescription = artist.name,
            shape = CircleShape,
            sizePx = 240,
            fallback = ArtworkFallback.ARTIST,
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.albumCount > 0) {
                Text(
                    text = tr(R.string.common_albums_short, artist.albumCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Dual-style track row driven by Design Lab with Spotify-style swipe-right-to-queue gesture:
 * - CLEAN_SPOTIFY (Default): clean borderless TuneCloud / Spotify list row with razor-thin hairline divider.
 * - CARDS_NAMIDA: individual rounded tonal card with hairline border.
 */
@Composable
fun SongListRow(
    song: Song,
    coverUrl: String?,
    isCurrent: Boolean,
    isPlaying: Boolean = true,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCover: Boolean = true,
    showDivider: Boolean = true,
    trackNumberOverride: Int? = null,
    onToggleStar: (() -> Unit)? = null,
    onSwipeToQueue: (() -> Unit)? = null,
) {
    val style = LocalDesignSettings.current.trackRowStyle
    val hairline = LocalHairlineBorder.current

    SwipeRightToQueueWrapper(
        songId = song.id,
        enabled = onSwipeToQueue != null,
        cornerRadius = if (style == TrackRowStyle.CARDS_NAMIDA) 16.dp else 12.dp,
        onQueueTriggered = { onSwipeToQueue?.invoke() },
        modifier = modifier,
    ) {
        if (style == TrackRowStyle.CARDS_NAMIDA) {
            val containerColor = if (isCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            }
            val borderColor = if (isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                hairline
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .expressiveClickable(pressedScale = 0.985f, onClick = onClick),
                color = containerColor,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(0.8.dp, borderColor),
            ) {
                SongRowContent(
                    song = song,
                    coverUrl = coverUrl,
                    isCurrent = isCurrent,
                    isPlaying = isPlaying,
                    showCover = showCover,
                    trackNumberOverride = trackNumberOverride,
                    onToggleStar = onToggleStar,
                    onMoreClick = onMoreClick,
                    horizontalPadding = 10.dp,
                )
            }
        } else {
            // Clean Spotify / TuneCloud borderless track row
            val activeBg = if (isCurrent) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
            } else {
                MaterialTheme.colorScheme.background
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(activeBg)
                        .clickable(onClick = onClick),
                ) {
                    SongRowContent(
                        song = song,
                        coverUrl = coverUrl,
                        isCurrent = isCurrent,
                        isPlaying = isPlaying,
                        showCover = showCover,
                        trackNumberOverride = trackNumberOverride,
                        onToggleStar = onToggleStar,
                        onMoreClick = onMoreClick,
                        horizontalPadding = 8.dp,
                    )
                }
                if (showDivider) {
                    HorizontalDivider(
                        modifier = Modifier.padding(
                            start = if (showCover) 66.dp else 44.dp,
                            end = 12.dp,
                        ),
                        thickness = 0.5.dp,
                        color = hairline.copy(alpha = 0.50f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeRightToQueueWrapper(
    songId: String,
    enabled: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onQueueTriggered: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        Box(modifier = modifier) { content() }
        return
    }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnQueue by rememberUpdatedState(onQueueTriggered)

    val thresholdPx = with(density) { 78.dp.toPx() }
    val maxDragPx = with(density) { 116.dp.toPx() }
    val leftBackEdgeExclusionPx = with(density) { 28.dp.toPx() }
    val offsetX = remember(songId) { Animatable(0f) }
    var rawDrag by remember(songId) { mutableStateOf(0f) }
    var crossedThreshold by remember(songId) { mutableStateOf(false) }
    var ignoreGesture by remember(songId) { mutableStateOf(false) }

    val progress = (offsetX.value / thresholdPx).coerceIn(0f, 1f)
    val isArmed = offsetX.value >= thresholdPx

    val backdropColor by animateColorAsState(
        targetValue = if (isArmed) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "swipeQueueBg",
    )
    val contentTint by animateColorAsState(
        targetValue = if (isArmed) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "swipeQueueTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isArmed) 1.2f else 0.85f + 0.15f * progress,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "swipeQueueIconScale",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius)),
    ) {
        // Revealed Spotify-style Queue Action Backdrop on the left
        if (offsetX.value > 1f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(backdropColor)
                    .padding(start = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer { alpha = (progress * 1.4f).coerceIn(0f, 1f) },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = tr(R.string.swipe_to_queue_label),
                        tint = contentTint,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                    if (offsetX.value > thresholdPx * 0.55f) {
                        Text(
                            text = tr(R.string.swipe_to_queue_label),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = contentTint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Foreground sliding row
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(songId) {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            rawDrag = 0f
                            crossedThreshold = false
                            // Never compete with Android's left-edge system Back gesture
                            ignoreGesture = startOffset.x < leftBackEdgeExclusionPx
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (ignoreGesture) return@detectHorizontalDragGestures
                            // Only intercept rightward swipes (ignore left swipes)
                            val nextRaw = (rawDrag + dragAmount).coerceAtLeast(0f)
                            if (nextRaw > 0f || rawDrag > 0f) {
                                change.consume()
                                rawDrag = nextRaw
                                val damped = if (nextRaw <= thresholdPx) {
                                    nextRaw
                                } else {
                                    (thresholdPx + (nextRaw - thresholdPx) * 0.35f).coerceAtMost(maxDragPx)
                                }
                                if (damped >= thresholdPx && !crossedThreshold) {
                                    crossedThreshold = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                } else if (damped < thresholdPx && crossedThreshold) {
                                    crossedThreshold = false
                                }
                                scope.launch { offsetX.snapTo(damped) }
                            }
                        },
                        onDragEnd = {
                            val trigger = !ignoreGesture && offsetX.value >= thresholdPx
                            rawDrag = 0f
                            crossedThreshold = false
                            ignoreGesture = false
                            if (trigger) {
                                latestOnQueue()
                            }
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMedium,
                                    ),
                                )
                            }
                        },
                        onDragCancel = {
                            rawDrag = 0f
                            crossedThreshold = false
                            ignoreGesture = false
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMedium,
                                    ),
                                )
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

@Composable
private fun SongRowContent(
    song: Song,
    coverUrl: String?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    showCover: Boolean,
    trackNumberOverride: Int?,
    onToggleStar: (() -> Unit)?,
    onMoreClick: () -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = 2.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            Box(contentAlignment = Alignment.Center) {
                CoverArtwork(
                    coverArtId = song.coverArtId,
                    coverArtUrl = coverUrl,
                    contentDescription = song.title,
                    shape = RoundedCornerShape(10.dp),
                    sizePx = 200,
                    fallback = ArtworkFallback.SONG,
                    modifier = Modifier.size(46.dp),
                )
                if (isCurrent) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedEqBars(
                            isPlaying = isPlaying,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Box(
                modifier = Modifier.width(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isCurrent) {
                    AnimatedEqBars(
                        isPlaying = isPlaying,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(
                        text = (trackNumberOverride ?: song.trackNumber)?.toString() ?: "•",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(song.artist)
                    if (showCover && song.album.isNotBlank()) {
                        append(" · ${song.album}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))
        if (onToggleStar != null && song.starred) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = tr(R.string.common_favorite),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(15.dp)
                    .clickable(onClick = onToggleStar),
            )
        }
        val formatLabel = song.audioQuality.suffix.uppercase().takeIf { it.isNotBlank() }
        if (formatLabel != null) {
            val lossless = song.audioQuality.isLossless
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (lossless) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
                },
                border = BorderStroke(
                    width = 0.6.dp,
                    color = if (lossless) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
                    } else {
                        LocalHairlineBorder.current
                    },
                ),
                modifier = Modifier.padding(end = 7.dp),
            ) {
                Text(
                    text = formatLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (lossless) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (lossless) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
                    },
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = formatDurationSec(song.durationSec),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
        IconButton(
            onClick = onMoreClick,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = tr(R.string.common_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
