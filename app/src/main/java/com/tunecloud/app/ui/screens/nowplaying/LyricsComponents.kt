package com.tunecloud.app.ui.screens.nowplaying

import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tunecloud.app.R
import com.tunecloud.app.data.api.SubsonicUrlBuilder
import com.tunecloud.app.ui.theme.tr
import com.tunecloud.app.domain.model.LyricLine
import com.tunecloud.app.domain.model.Lyrics
import com.tunecloud.app.domain.model.LyricsAttribution
import com.tunecloud.app.domain.model.Song
import com.tunecloud.app.player.PlaybackUiState
import com.tunecloud.app.ui.components.CoverArtwork
import com.tunecloud.app.ui.components.ExpressiveLoader
import com.tunecloud.app.ui.components.SlimSpotifySeekBar
import com.tunecloud.app.ui.components.expressiveClickable
import com.tunecloud.app.ui.components.formatDurationMs
import com.tunecloud.app.ui.theme.DynamicPlayerColors
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.sin

private class PositionSyncAnchor(
    var lastReportedPosMs: Long,
    var anchorPosMs: Long,
    var anchorNanos: Long,
)

/**
 * Rock-solid display-refresh-rate (60/120Hz) playback clock.
 * Never restarts its coroutine on 250ms ExoPlayer ticks (eliminating stutter/flicker),
 * and only runs a 120Hz frame loop when syllable-level karaoke sweep is actually active.
 */
@Composable
internal fun rememberSmoothPositionMs(
    positionMs: Long,
    isPlaying: Boolean,
    songId: String,
    highFrequency: Boolean,
): State<Long> {
    val smoothState = remember(songId) { mutableLongStateOf(positionMs) }
    val anchor = remember(songId) {
        PositionSyncAnchor(
            lastReportedPosMs = positionMs,
            anchorPosMs = positionMs,
            anchorNanos = System.nanoTime(),
        )
    }

    SideEffect {
        val now = System.nanoTime()
        if (!isPlaying || !highFrequency) {
            anchor.lastReportedPosMs = positionMs
            anchor.anchorPosMs = positionMs
            anchor.anchorNanos = now
            smoothState.longValue = positionMs
        } else if (positionMs != anchor.lastReportedPosMs) {
            anchor.lastReportedPosMs = positionMs
            val currentEstimated = smoothState.longValue
            val drift = positionMs - currentEstimated
            if (drift.absoluteValue > 220L || currentEstimated == 0L) {
                // Seek or track start: snap immediately
                anchor.anchorPosMs = positionMs
                anchor.anchorNanos = now
                smoothState.longValue = positionMs
            } else {
                // Smooth catch-up without backward jump
                anchor.anchorPosMs = maxOf(currentEstimated, positionMs - 20L)
                anchor.anchorNanos = now
            }
        }
    }

    LaunchedEffect(isPlaying, songId, highFrequency) {
        if (!isPlaying || !highFrequency) return@LaunchedEffect
        // Reset wall-clock anchor on Resume so paused time is NEVER added to elapsedMs!
        anchor.anchorPosMs = anchor.lastReportedPosMs
        anchor.anchorNanos = System.nanoTime()
        smoothState.longValue = anchor.anchorPosMs
        while (true) {
            withFrameNanos { frameTime ->
                val elapsedMs = ((frameTime - anchor.anchorNanos) / 1_000_000L).coerceAtLeast(0L)
                smoothState.longValue = anchor.anchorPosMs + elapsedMs
            }
        }
    }

    return smoothState
}

private data class LyricsPaletteSpec(
    val isColorful: Boolean,
    val backdropTop: Color,
    val backdropMid: Color,
    val backdropBottom: Color,
    val previewCardStart: Color,
    val previewCardEnd: Color,
    val previewCardBorder: Color,
    val accentGlow: Color,
)

private fun deriveLyricsPalette(dynamicColors: DynamicPlayerColors): LyricsPaletteSpec {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(dynamicColors.orbPrimary.toArgb(), hsv)
    val hue = hsv[0]
    val sat = hsv[1]
    val isColorful = dynamicColors.hasArtworkTint && sat >= 0.16f

    return if (isColorful) {
        val richSat = sat.coerceIn(0.45f, 0.80f)
        val top = Color(AndroidColor.HSVToColor(floatArrayOf(hue, richSat, 0.34f)))
        val mid = Color(AndroidColor.HSVToColor(floatArrayOf((hue + 14f) % 360f, richSat * 0.85f, 0.19f)))
        val bottom = Color(AndroidColor.HSVToColor(floatArrayOf((hue + 24f) % 360f, richSat * 0.72f, 0.10f)))
        val cardStart = Color(AndroidColor.HSVToColor(floatArrayOf(hue, richSat.coerceIn(0.50f, 0.76f), 0.42f)))
        val cardEnd = Color(AndroidColor.HSVToColor(floatArrayOf((hue + 16f) % 360f, richSat * 0.82f, 0.24f)))
        val glow = Color(AndroidColor.HSVToColor(floatArrayOf(hue, (richSat * 0.50f).coerceAtMost(0.42f), 1.0f)))
        LyricsPaletteSpec(
            isColorful = true,
            backdropTop = top,
            backdropMid = mid,
            backdropBottom = bottom,
            previewCardStart = cardStart,
            previewCardEnd = cardEnd,
            previewCardBorder = Color.White.copy(alpha = 0.18f),
            accentGlow = glow,
        )
    } else {
        LyricsPaletteSpec(
            isColorful = false,
            backdropTop = Color(0xFF1F222E),
            backdropMid = Color(0xFF13151E),
            backdropBottom = Color(0xFF0A0B10),
            previewCardStart = Color(0xFF282B38),
            previewCardEnd = Color(0xFF1A1C26),
            previewCardBorder = Color.White.copy(alpha = 0.13f),
            accentGlow = Color(0xFFE6ECFF),
        )
    }
}

/**
 * Clean, luminous full-screen lyrics backdrop that looks intentional on BOTH vibrant covers
 * and dark/monochrome covers — zero muddy brown stains or dead pitch-black halves.
 */
@Composable
internal fun RichLyricsBackdrop(
    coverArtId: String?,
    coverArtUrl: String?,
    dynamicColors: DynamicPlayerColors,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val palette = remember(dynamicColors.orbPrimary, dynamicColors.hasArtworkTint) {
        deriveLyricsPalette(dynamicColors)
    }

    val infinite = rememberInfiniteTransition(label = "richLyricsBackdrop")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart,
        ),
        label = "backdropDrift",
    )
    val motionEnergy by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.2f,
        animationSpec = spring(stiffness = Spring.StiffnessVeryLow),
        label = "backdropEnergy",
    )

    val saturationFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(1.6f)
            }
        )
    }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                0.0f to palette.backdropTop,
                0.48f to palette.backdropMid,
                1.0f to palette.backdropBottom,
            )
        ),
    ) {
        if (supportsBlur && !coverArtUrl.isNullOrBlank()) {
            val cacheKey = remember(coverArtId) {
                coverArtId?.let { SubsonicUrlBuilder.coverCacheKey(it, 300) }
            }
            val request = remember(cacheKey ?: coverArtUrl) {
                ImageRequest.Builder(context)
                    .data(coverArtUrl)
                    .memoryCacheKey(cacheKey)
                    .diskCacheKey(cacheKey)
                    .size(300)
                    .crossfade(false)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = if (palette.isColorful) saturationFilter else null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = 1.75f + 0.10f * sin(drift) * motionEnergy
                        scaleX = s
                        scaleY = s
                        rotationZ = 8f * sin(drift * 0.55f) * motionEnergy
                        translationX = 32f * sin(drift) * motionEnergy
                        translationY = 26f * sin(drift * 0.75f + 1.1f) * motionEnergy
                        alpha = if (palette.isColorful) 0.42f else 0.20f
                    }
                    .blur(72.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.30f to Color.Black.copy(alpha = 0.14f),
                        0.72f to Color.Black.copy(alpha = 0.24f),
                        1.0f to Color.Black.copy(alpha = 0.52f),
                    )
                ),
        )
    }
}

/**
 * TuneCloud-faithful lyric line renderer:
 * - When real syllable/word timings exist (`line.syllables.isNotEmpty()`): silky 120fps liquid
 *   pixel-by-pixel gradient sweep using [CompositingStrategy.Offscreen] + [BlendMode.SrcIn]
 *   (strictly WITHOUT [Shadow] in the offscreen layer so there is ZERO rectangular box artifact!).
 * - When line-synced only (`line.syllables.isEmpty()`): NO fake word-sweep parody! Lights up the
 *   entire active line cleanly in luminous pure white with soft glow + smooth spring emphasis.
 */
@Composable
internal fun KaraokeLyricLine(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    smoothPositionProvider: () -> Long,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    accentGlow: Color,
    modifier: Modifier = Modifier,
    fontStyle: FontStyle = FontStyle.Normal,
    fontWeight: FontWeight = FontWeight.ExtraBold,
    isBackgroundVocal: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    onClick: (() -> Unit)? = null,
) {
    val hasRealSyllables = line.syllables.isNotEmpty()
    val useSyllableSweep = isActive && hasRealSyllables
    var textLayoutResult by remember(line.text, fontSize) { mutableStateOf<TextLayoutResult?>(null) }

    val lineTextColor by animateColorAsState(
        targetValue = if (isBackgroundVocal) {
            when {
                isActive -> Color.White.copy(alpha = 0.62f)
                isPast -> Color.White.copy(alpha = 0.20f)
                else -> Color.White.copy(alpha = 0.32f)
            }
        } else {
            when {
                isActive -> Color.White
                isPast -> Color.White.copy(alpha = 0.26f)
                else -> Color.White.copy(alpha = 0.44f)
            }
        },
        animationSpec = tween(durationMillis = 220),
        label = "lyricLineColor",
    )

    val sweepModifier = if (useSyllableSweep) {
        Modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                val layout = textLayoutResult
                drawContent()
                if (layout == null || line.text.isEmpty()) return@drawWithContent

                val posMs = smoothPositionProvider()
                val featherPx = 24.dp.toPx()
                val litColor = if (isBackgroundVocal) Color.White.copy(alpha = 0.68f) else Color.White
                val midColor = if (isBackgroundVocal) Color.White.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.72f)
                val dimColor = if (isBackgroundVocal) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.34f)

                val syllables = line.syllables
                val charCursor: Float = when {
                    posMs <= syllables.first().startMs -> 0f
                    posMs >= syllables.last().endMs -> line.text.length.toFloat()
                    else -> {
                        var cursor = 0f
                        for (syl in syllables) {
                            if (posMs >= syl.endMs) {
                                cursor = syl.endIndex.toFloat()
                            } else if (posMs >= syl.startMs) {
                                val dur = (syl.endMs - syl.startMs).coerceAtLeast(1L).toFloat()
                                val frac = ((posMs - syl.startMs).toFloat() / dur).coerceIn(0f, 1f)
                                cursor = syl.startIndex + frac * (syl.endIndex - syl.startIndex)
                                break
                            } else {
                                break
                            }
                        }
                        cursor
                    }
                }

                for (i in 0 until layout.lineCount) {
                    val lineStartChar = layout.getLineStart(i)
                    val lineEndChar = layout.getLineEnd(i, visibleEnd = true)
                    val top = layout.getLineTop(i)
                    val bottom = layout.getLineBottom(i)
                    val left = layout.getLineLeft(i)
                    val right = layout.getLineRight(i)

                    val sweepX = when {
                        charCursor <= lineStartChar -> left - featherPx * 1.4f
                        charCursor >= lineEndChar -> right + featherPx * 1.4f
                        else -> {
                            val safeIdx = charCursor.toInt()
                                .coerceIn(lineStartChar, (lineEndChar - 1).coerceAtLeast(lineStartChar))
                            val fracInChar = (charCursor - safeIdx).coerceIn(0f, 1f)
                            val box = layout.getBoundingBox(safeIdx)
                            box.left + fracInChar * (box.right - box.left)
                        }
                    }

                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(litColor, midColor, dimColor),
                            startX = sweepX - featherPx,
                            endX = sweepX + featherPx,
                            tileMode = TileMode.Clamp,
                        ),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, (bottom - top).coerceAtLeast(1f)),
                        blendMode = BlendMode.SrcIn,
                    )
                }
            }
    } else {
        Modifier
    }

    Text(
        text = line.text,
        onTextLayout = { textLayoutResult = it },
        style = MaterialTheme.typography.headlineMedium.copy(
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            fontStyle = fontStyle,
            letterSpacing = if (isBackgroundVocal) 0.sp else (-0.35).sp,
            // Soft luminous glow ONLY for non-offscreen active main lines (never combined with SrcIn!)
            shadow = if (isActive && !useSyllableSweep && !isBackgroundVocal) {
                Shadow(
                    color = accentGlow.copy(alpha = 0.28f),
                    offset = Offset.Zero,
                    blurRadius = 16f,
                )
            } else {
                null
            },
        ),
        color = if (useSyllableSweep) Color.White else lineTextColor,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
            .then(sweepModifier)
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            ),
    )
}

/**
 * Vibrant Spotify / TuneCloud Live Lyrics Preview Card below Now Playing.
 */
@Composable
internal fun SpotifyLyricsPreviewCard(
    song: Song,
    lyricsState: LyricsUiState,
    positionMs: Long,
    isPlaying: Boolean,
    dynamicColors: DynamicPlayerColors,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = remember(dynamicColors.orbPrimary, dynamicColors.hasArtworkTint) {
        deriveLyricsPalette(dynamicColors)
    }
    val hasAnySyllables = remember(lyricsState.lyrics) {
        (lyricsState.lyrics as? Lyrics.Synced)?.lines?.any { it.syllables.isNotEmpty() } == true
    }
    val smoothPosState = rememberSmoothPositionMs(
        positionMs = positionMs,
        isPlaying = isPlaying,
        songId = song.id,
        highFrequency = hasAnySyllables,
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(254.dp)
            .expressiveClickable(pressedScale = 0.985f, onClick = onExpand),
        shape = RoundedCornerShape(24.dp),
        color = palette.previewCardEnd,
        border = BorderStroke(0.8.dp, palette.previewCardBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(palette.previewCardStart, palette.previewCardEnd),
                        start = Offset(0f, 0f),
                        end = Offset(900f, 700f),
                    )
                )
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(R.string.lyrics_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.24f),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = tr(R.string.lyrics_expand),
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Black,
                                    0.82f to Color.Black,
                                    1.0f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    when {
                        lyricsState.isLoading -> {
                            Text(
                                text = tr(R.string.lyrics_loading),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                        }

                        lyricsState.lyrics is Lyrics.Synced -> {
                            val lines = lyricsState.lyrics.lines
                            val activeIdx by remember(lines) {
                                derivedStateOf {
                                    lines.indexOfLast { it.startMs <= smoothPosState.value + 140L }
                                }
                            }
                            val windowStart = remember(activeIdx, lines.size) {
                                val maxStart = (lines.size - 3).coerceAtLeast(0)
                                (if (activeIdx < 0) 0 else activeIdx).coerceIn(0, maxStart)
                            }
                            AnimatedContent(
                                targetState = windowStart,
                                transitionSpec = {
                                    (slideInVertically(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow,
                                        ),
                                        initialOffsetY = { it / 3 },
                                    ) + fadeIn(tween(200))) togetherWith
                                        (slideOutVertically(
                                            animationSpec = tween(160),
                                            targetOffsetY = { -it / 3 },
                                        ) + fadeOut(tween(150)))
                                },
                                label = "previewLyricsRoll",
                            ) { startIdx ->
                                val previewLines = lines.subList(startIdx, (startIdx + 3).coerceAtMost(lines.size))
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    previewLines.forEachIndexed { offset, line ->
                                        val absoluteIdx = startIdx + offset
                                        val isCurrent = activeIdx >= 0 && absoluteIdx == activeIdx
                                        val isPast = activeIdx >= 0 && absoluteIdx < activeIdx
                                        if (line.text.isBlank()) {
                                            if (isCurrent) {
                                                InterludeWaitingDots(color = Color.White)
                                            }
                                        } else {
                                            KaraokeLyricLine(
                                                line = line,
                                                isActive = isCurrent,
                                                isPast = isPast,
                                                smoothPositionProvider = { smoothPosState.value },
                                                fontSize = 20.sp,
                                                lineHeight = 25.sp,
                                                accentGlow = palette.accentGlow,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        lyricsState.lyrics is Lyrics.Plain -> {
                            Text(
                                text = lyricsState.lyrics.text.lines().take(5).joinToString("\n"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 25.sp,
                                ),
                                color = Color.White.copy(alpha = 0.90f),
                                maxLines = 5,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        else -> Unit
                    }
                }
            }
        }
    }
}

/**
 * Full-screen TuneCloud + Spicy Lyrics + Apple Music karaoke lyrics view.
 */
@Composable
internal fun SpicyKaraokeLyricsScreen(
    song: Song,
    coverUrl: String?,
    lyricsState: LyricsUiState,
    playback: PlaybackUiState,
    progress: Float,
    dynamicColors: DynamicPlayerColors,
    onCloseLyrics: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val palette = remember(dynamicColors.orbPrimary, dynamicColors.hasArtworkTint) {
        deriveLyricsPalette(dynamicColors)
    }
    val hasAnySyllables = remember(lyricsState.lyrics) {
        (lyricsState.lyrics as? Lyrics.Synced)?.lines?.any { it.syllables.isNotEmpty() } == true
    }
    val smoothPosState = rememberSmoothPositionMs(
        positionMs = playback.positionMs,
        isPlaying = playback.isPlaying,
        songId = song.id,
        highFrequency = hasAnySyllables,
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverArtwork(
                coverArtId = song.coverArtId,
                coverArtUrl = coverUrl,
                contentDescription = song.title,
                shape = RoundedCornerShape(10.dp),
                sizePx = 180,
                modifier = Modifier.size(44.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                onClick = onCloseLyrics,
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr(R.string.lyrics_close),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Seamless DstIn alpha-faded lyrics viewport (ZERO hard color seam)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.07f to Color.Black,
                            0.88f to Color.Black,
                            1.0f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        ) {
            when {
                lyricsState.isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ExpressiveLoader(color = Color.White)
                    }
                }

                lyricsState.lyrics is Lyrics.Synced -> {
                    val synced = lyricsState.lyrics
                    val lines = synced.lines
                    val activeIndex by remember(lines) {
                        derivedStateOf {
                            lines.indexOfLast { it.startMs <= smoothPosState.value + 140L }
                        }
                    }
                    val listState = rememberLazyListState()

                    LaunchedEffect(activeIndex) {
                        if (activeIndex >= 0) {
                            listState.animateScrollToItem(
                                index = (activeIndex - 1).coerceAtLeast(0),
                                scrollOffset = -24,
                            )
                        }
                    }

                    val nextLine = lines.getOrNull(activeIndex + 1)
                    val prevLine = lines.getOrNull(activeIndex)
                    val inIntroGap = activeIndex < 0 && (lines.firstOrNull()?.startMs ?: 0L) > 3_500L
                    val inMidGap = prevLine != null && nextLine != null &&
                        prevLine.text.isBlank() &&
                        (nextLine.startMs - prevLine.startMs) > 3_500L

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 28.dp,
                            top = 48.dp,
                            bottom = 72.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (inIntroGap) {
                            item(key = "intro_dots") {
                                InterludeWaitingDots(color = Color.White)
                            }
                        }

                        itemsIndexed(lines, key = { idx, l -> "${l.startMs}_$idx" }) { index, line ->
                            val isActive = index == activeIndex
                            val isPast = activeIndex >= 0 && index < activeIndex

                            val scale by animateFloatAsState(
                                targetValue = if (isActive) 1.035f else 0.94f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "kLineScale",
                            )
                            val liftY by animateDpAsState(
                                targetValue = if (isActive) (-3).dp else 0.dp,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow,
                                ),
                                label = "kLineLift",
                            )

                            if (line.text.isBlank()) {
                                if (isActive && inMidGap) {
                                    InterludeWaitingDots(color = Color.White)
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                            scaleX = scale
                                            scaleY = scale
                                            translationY = liftY.toPx()
                                        },
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    KaraokeLyricLine(
                                        line = line,
                                        isActive = isActive,
                                        isPast = isPast,
                                        smoothPositionProvider = { smoothPosState.value },
                                        fontSize = 27.sp,
                                        lineHeight = 35.sp,
                                        accentGlow = palette.accentGlow,
                                        onClick = { onSeekToMs(line.startMs) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                    )

                                    if (line.backgroundVocals.isNotEmpty()) {
                                        line.backgroundVocals.forEach { bg ->
                                            if (bg.text.isNotBlank()) {
                                                KaraokeLyricLine(
                                                    line = bg,
                                                    isActive = isActive,
                                                    isPast = isPast,
                                                    smoothPositionProvider = { smoothPosState.value },
                                                    fontSize = 15.5.sp,
                                                    lineHeight = 20.sp,
                                                    fontStyle = FontStyle.Normal,
                                                    fontWeight = FontWeight.Normal,
                                                    isBackgroundVocal = true,
                                                    accentGlow = palette.accentGlow,
                                                    onClick = { onSeekToMs(bg.startMs) },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "lyrics_credits_footer") {
                            LyricsCreditsFooter(
                                attribution = synced.attribution,
                                source = synced.source,
                                isSynced = true,
                            )
                        }
                    }
                }

                lyricsState.lyrics is Lyrics.Plain -> {
                    val plain = lyricsState.lyrics
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        Text(
                            text = plain.text,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontSize = 23.sp,
                                lineHeight = 34.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = Color.White.copy(alpha = 0.90f),
                        )

                        LyricsCreditsFooter(
                            attribution = plain.attribution,
                            source = plain.source,
                            isSynced = false,
                        )
                    }
                }

                else -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = tr(R.string.lyrics_not_found),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.72f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconButton(onClick = onOpenQueue, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                    contentDescription = tr(R.string.now_playing_queue),
                    tint = Color.White.copy(alpha = 0.82f),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                SlimSpotifySeekBar(
                    progress = progress,
                    onSeek = onSeekFraction,
                    activeColor = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = formatDurationMs(playback.positionMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.70f),
                    )
                    Text(
                        text = formatDurationMs(playback.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.70f),
                    )
                }
            }

            Surface(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                color = Color.White,
                contentColor = Color(0xFF0B0B0E),
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = tr(if (playback.isPlaying) R.string.common_pause else R.string.common_play),
                        modifier = Modifier.size(25.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricsCreditsFooter(
    attribution: LyricsAttribution?,
    source: String?,
    isSynced: Boolean,
) {
    val writers = attribution?.songWriters.orEmpty()
    val creditLine = remember(attribution, source, isSynced) {
        buildLyricsSourceCreditText(attribution, source, isSynced)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(
            thickness = 0.8.dp,
            color = Color.White.copy(alpha = 0.14f),
        )
        Spacer(Modifier.height(4.dp))
        if (writers.isNotEmpty()) {
            Text(
                text = "Written by ${writers.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    lineHeight = 19.sp,
                ),
                color = Color.White.copy(alpha = 0.62f),
            )
        }
        if (creditLine.isNotBlank()) {
            Text(
                text = creditLine,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Normal,
                    lineHeight = 18.sp,
                ),
                color = Color.White.copy(alpha = 0.48f),
            )
        }
    }
}

internal fun buildLyricsSourceCreditText(
    attribution: LyricsAttribution?,
    source: String?,
    isSynced: Boolean,
): String {
    val provider = attribution?.provider?.lowercase()
    val uploader = attribution?.uploader?.username?.takeIf { it.isNotBlank() }
    val maker = attribution?.maker?.username?.takeIf { it.isNotBlank() }

    if (provider != null) {
        return when (provider) {
            "apple_music" -> "Lyrics via Apple Music"
            "spotify" -> "Lyrics via Spotify"
            "unison" -> buildString {
                append("Lyrics via Unison")
                if (uploader != null) append(" · Curated by $uploader")
            }
            "spicy_lyrics" -> buildString {
                append("Lyrics via Spicy Lyrics")
                val same = uploader != null && maker != null && uploader == maker
                when {
                    same -> append(" · Synced & uploaded by $uploader")
                    else -> {
                        if (maker != null) append(" · Synced by $maker")
                        if (uploader != null) append(" · Uploaded by $uploader")
                    }
                }
            }
            else -> "Lyrics via ${provider.replace('_', ' ').replaceFirstChar { it.uppercase() }}"
        }
    }

    val src = (attribution?.source ?: source)?.trim()?.lowercase()
    val knownLabel = when (src) {
        "lrc.red" -> "lrc.red"
        "amll" -> "AMLL TTML DB"
        "unison" -> "Unison"
        "lrclib" -> "LRCLIB"
        "netease" -> "NetEase"
        "kugou" -> "KuGou"
        "qqmusic" -> "QQ Music"
        "imported" -> "imported file"
        "spicy", "spicy_lyrics" -> "Spicy Lyrics"
        "opensubsonic" -> "OpenSubsonic"
        "subsonic" -> "Subsonic"
        null, "" -> "TuneCloud"
        else -> (attribution?.source ?: source).orEmpty()
    }
    return if (isSynced) "Lyrics via $knownLabel" else "Lyrics via $knownLabel"
}

private fun formatCompactSourceBadge(
    attribution: LyricsAttribution?,
    source: String?,
): String? {
    val key = (attribution?.provider ?: attribution?.source ?: source)?.lowercase() ?: return null
    return when (key) {
        "spicy_lyrics", "spicy" -> "Spicy Lyrics"
        "apple_music" -> "Apple Music"
        "spotify" -> "Spotify"
        "unison" -> "Unison"
        "amll" -> "AMLL"
        "lrclib" -> "LRCLIB"
        "lrc.red" -> "lrc.red"
        "netease" -> "NetEase"
        "kugou" -> "KuGou"
        "qqmusic" -> "QQ Music"
        "opensubsonic", "subsonic" -> null
        else -> null
    }
}

@Composable
internal fun InterludeWaitingDots(color: Color) {
    val infinite = rememberInfiniteTransition(label = "interludeDots")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = AnimRepeatMode.Restart,
        ),
        label = "dotPhase",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        repeat(3) { idx ->
            val pulse = ((sin(phase - idx * 0.9f) + 1f) / 2f)
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .graphicsLayer {
                        val s = 0.72f + 0.42f * pulse
                        scaleX = s
                        scaleY = s
                        alpha = 0.35f + 0.65f * pulse
                    }
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}
