package com.tunecloud.app.data.api

import com.tunecloud.app.domain.model.Artist
import com.tunecloud.app.domain.model.LyricLine
import com.tunecloud.app.domain.model.LyricSyllable
import com.tunecloud.app.domain.model.Lyrics
import com.tunecloud.app.domain.model.LyricsAttribution
import com.tunecloud.app.domain.model.LyricsContributor
import com.tunecloud.app.domain.model.MotionCoverInfo
import com.tunecloud.app.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlin.math.roundToLong

@Serializable
data class TuneCloudLoginRequest(
    val username: String,
    val password: String,
)

@Serializable
data class TuneCloudLoginResponse(
    val token: String? = null,
)

@Serializable
data class TuneCloudContributorDto(
    val id: String? = null,
    val username: String? = null,
    val url: String? = null,
)

@Serializable
data class TuneCloudAttributionDto(
    val provider: String? = null,
    val songWriters: List<String> = emptyList(),
    val uploader: TuneCloudContributorDto? = null,
    val maker: TuneCloudContributorDto? = null,
)

@Serializable
data class TuneCloudSyllableDto(
    val text: String = "",
    val startMs: Double? = null,
    val endMs: Double? = null,
    val partOfWord: Boolean? = null,
)

@Serializable
data class TuneCloudRichLineDto(
    val startMs: Double? = null,
    val endMs: Double? = null,
    val text: String? = null,
    val syllables: List<TuneCloudSyllableDto>? = null,
    val background: List<TuneCloudRichLineDto>? = null,
)

@Serializable
data class TuneCloudLyricsResponse(
    val synced: Boolean = false,
    val type: String? = null,
    val lyrics: String? = null,
    val enhancedLyrics: String? = null,
    val source: String? = null,
    val offsetMs: Int = 0,
    val attribution: TuneCloudAttributionDto? = null,
    val richLines: List<TuneCloudRichLineDto>? = null,
)

@Serializable
data class TuneCloudArtistDto(
    val id: Int,
    val name: String = "",
    @SerialName("album_count") val albumCount: Int = 0,
    @SerialName("track_count") val trackCount: Int = 0,
)

@Serializable
data class TuneCloudArtistsResponse(
    val artists: List<TuneCloudArtistDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class TuneCloudArtistByNameResponse(
    val id: Int? = null,
    val artist: TuneCloudArtistDto? = null,
)

@Serializable
data class TuneCloudMotionCoverResponse(
    val available: Boolean = false,
    val squareUrl: String? = null,
    val tallUrl: String? = null,
)

object TuneCloudLyricsMapper {

    fun toDomain(dto: TuneCloudLyricsResponse, durationSeconds: Int = 0): Lyrics {
        val attribution = LyricsAttribution(
            provider = dto.attribution?.provider?.takeIf { it.isNotBlank() },
            source = dto.source?.takeIf { it.isNotBlank() },
            songWriters = dto.attribution?.songWriters.orEmpty().map { it.trim() }.filter { it.isNotEmpty() },
            uploader = dto.attribution?.uploader?.username?.takeIf { it.isNotBlank() }?.let {
                LyricsContributor(username = it, url = dto.attribution.uploader.url)
            },
            maker = dto.attribution?.maker?.username?.takeIf { it.isNotBlank() }?.let {
                LyricsContributor(username = it, url = dto.attribution.maker.url)
            },
        ).takeIf {
            it.provider != null || it.source != null || it.songWriters.isNotEmpty() ||
                it.uploader != null || it.maker != null
        }

        val sourceLabel = dto.attribution?.provider ?: dto.source
        val userOffsetMs = dto.offsetMs.toLong()

        // 1. Best quality: structured syllable-level richLines (Spicy Lyrics / Apple Music / AMLL / Unison)
        val rich = dto.richLines
        if (!rich.isNullOrEmpty()) {
            val mapped = rich.mapNotNull { lineDto ->
                mapRichLine(lineDto, userOffsetMs)
            }.sortedBy { it.startMs }
            if (mapped.isNotEmpty()) {
                val finalized = mapped.mapIndexed { idx, line ->
                    val fallbackEnd = mapped.getOrNull(idx + 1)?.startMs
                        ?: (durationSeconds * 1000L).takeIf { it > line.startMs }
                    line.copy(endMs = line.endMs ?: fallbackEnd)
                }
                return Lyrics.Synced(
                    lines = finalized,
                    source = sourceLabel,
                    attribution = attribution,
                )
            }
        }

        // 2. Enhanced LRC with inline `<mm:ss.xx>` word timings (e.g. lrc.red)
        if (!dto.enhancedLyrics.isNullOrBlank()) {
            val parsedEnhanced = LrcParser.parse(
                rawText = dto.enhancedLyrics,
                source = sourceLabel,
                attribution = attribution,
            )
            if (parsedEnhanced is Lyrics.Synced) {
                return applyOffset(parsedEnhanced, userOffsetMs)
            }
        }

        // 3. Standard LRC or plain lyrics from TuneCloud with full attribution preserved
        val parsed = LrcParser.parse(
            rawText = dto.lyrics,
            source = sourceLabel,
            attribution = attribution,
        )
        return if (parsed is Lyrics.Synced && userOffsetMs != 0L) {
            applyOffset(parsed, userOffsetMs)
        } else {
            parsed
        }
    }

    private fun applyOffset(lyrics: Lyrics.Synced, offsetMs: Long): Lyrics.Synced {
        if (offsetMs == 0L) return lyrics
        return lyrics.copy(
            lines = lyrics.lines.map { line ->
                line.copy(
                    startMs = (line.startMs + offsetMs).coerceAtLeast(0L),
                    endMs = line.endMs?.let { (it + offsetMs).coerceAtLeast(0L) },
                    syllables = line.syllables.map { syl ->
                        syl.copy(
                            startMs = (syl.startMs + offsetMs).coerceAtLeast(0L),
                            endMs = (syl.endMs + offsetMs).coerceAtLeast(0L),
                        )
                    },
                )
            }
        )
    }

    private fun mapRichLine(dto: TuneCloudRichLineDto, offsetMs: Long): LyricLine? {
        val rawStart = dto.startMs?.roundToLong() ?: return null
        val startMs = (rawStart + offsetMs).coerceAtLeast(0L)
        val endMs = dto.endMs?.roundToLong()?.let { (it + offsetMs).coerceAtLeast(startMs) }

        val rawSyllables = dto.syllables.orEmpty().filter { it.text.isNotEmpty() && it.startMs != null }
        val builtText: String
        val mappedSyllables: List<LyricSyllable>

        if (rawSyllables.isNotEmpty()) {
            val sb = StringBuilder()
            val list = mutableListOf<LyricSyllable>()
            for (i in rawSyllables.indices) {
                val syl = rawSyllables[i]
                val sStart = ((syl.startMs?.roundToLong() ?: rawStart) + offsetMs).coerceAtLeast(0L)
                val nextSylStart = rawSyllables.getOrNull(i + 1)?.startMs?.roundToLong()?.let { it + offsetMs }
                val sEndRaw = syl.endMs?.roundToLong()?.let { it + offsetMs }
                val sEnd = when {
                    sEndRaw != null && sEndRaw > sStart -> sEndRaw
                    nextSylStart != null && nextSylStart > sStart -> nextSylStart
                    else -> sStart + 140L
                }
                val textPiece = if (sb.isEmpty()) syl.text.trimStart() else syl.text
                if (textPiece.isEmpty()) continue
                val startIdx = sb.length
                sb.append(textPiece)
                val endIdx = sb.length
                list += LyricSyllable(
                    startIndex = startIdx,
                    endIndex = endIdx,
                    startMs = sStart,
                    endMs = sEnd,
                )
                val partOfWord = syl.partOfWord == true
                if (!partOfWord && i < rawSyllables.lastIndex) {
                    sb.append(' ')
                }
            }
            builtText = sb.toString().trimEnd()
            mappedSyllables = list.mapNotNull { syl ->
                val e = syl.endIndex.coerceAtMost(builtText.length)
                val s = syl.startIndex.coerceAtMost(e)
                if (e > s) syl.copy(startIndex = s, endIndex = e) else null
            }
        } else {
            builtText = dto.text?.trim().orEmpty()
            mappedSyllables = emptyList()
        }

        val bg = dto.background.orEmpty().mapNotNull { mapRichLine(it, offsetMs) }
        return LyricLine(
            startMs = startMs,
            endMs = endMs,
            text = builtText,
            syllables = mappedSyllables,
            backgroundVocals = bg,
        )
    }
}

@Singleton
class TuneCloudLyricsClient @Inject constructor(
    @Named("raw") private val rawHttpClient: OkHttpClient,
    private val serverHolder: ActiveServerHolder,
    private val json: Json,
) {
    private data class CachedJwt(
        val baseUrl: String,
        val username: String,
        val password: String,
        val token: String,
    )

    private data class CachedMotion(
        val baseUrl: String,
        val videoUrl: String?,
    )

    private val mutex = Mutex()
    private val motionCacheMutex = Mutex()
    private var cachedJwt: CachedJwt? = null

    @Volatile
    private var unsupportedBaseUrl: String? = null
    private val motionCache = LinkedHashMap<String, CachedMotion>(64, 0.75f, true)

    suspend fun clearSessionCaches() {
        mutex.withLock {
            cachedJwt = null
            unsupportedBaseUrl = null
        }
        motionCacheMutex.withLock {
            motionCache.clear()
        }
    }

    suspend fun fetchLyrics(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val (baseUrl, token) = ensureAuth() ?: return@withContext null

        val first = requestLyrics(baseUrl, token, song)
        if (first.statusCode == 401) {
            val refreshed = ensureAuth(forceRefresh = true)?.second ?: return@withContext null
            return@withContext requestLyrics(baseUrl, refreshed, song).value
        }
        first.value
    }

    /**
     * Fetches the clean TuneCloud performing artists list (`/api/artists?all=true`),
     * which excludes composer/writer-only credits and unsplit multi-artist rows.
     */
    suspend fun fetchCleanArtists(): List<Artist>? = withContext(Dispatchers.IO) {
        val (baseUrl, token) = ensureAuth() ?: return@withContext null

        val first = requestCleanArtists(baseUrl, token)
        if (first.statusCode == 401) {
            val refreshed = ensureAuth(forceRefresh = true)?.second ?: return@withContext null
            return@withContext requestCleanArtists(baseUrl, refreshed).value
        }
        first.value
    }

    /**
     * Resolves an individual artist ID by exact name via TuneCloud's `/api/artists/by-name`.
     */
    suspend fun findArtistIdByName(name: String): String? = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext null
        val (baseUrl, token) = ensureAuth() ?: return@withContext null

        val first = requestArtistByName(baseUrl, token, trimmed)
        if (first.statusCode == 401) {
            val refreshed = ensureAuth(forceRefresh = true)?.second ?: return@withContext null
            return@withContext requestArtistByName(baseUrl, refreshed, trimmed).value
        }
        first.value
    }

    /**
     * Fetches Apple Music animated motion cover metadata from TuneCloud (`/api/cover/album/:id/motion`),
     * caching both positive and negative results in memory like TuneCloud's `useMotionCover.js`.
     */
    suspend fun fetchAlbumMotionCover(albumId: String): MotionCoverInfo? = withContext(Dispatchers.IO) {
        val numericId = albumId.toIntOrNull()?.takeIf { it > 0 } ?: return@withContext null
        val (baseUrl, token) = ensureAuth() ?: return@withContext null

        motionCacheMutex.withLock {
            val cached = motionCache[albumId]
            if (cached != null && cached.baseUrl == baseUrl) {
                return@withContext cached.videoUrl?.let { url ->
                    // Always attach the live refreshed JWT rather than a potentially expired cached token
                    MotionCoverInfo(videoUrl = url, authToken = token)
                }
            }
        }

        val first = requestMotionCover(baseUrl, token, numericId)
        val finalAttempt = if (first.statusCode == 401) {
            val refreshed = ensureAuth(forceRefresh = true)?.second ?: return@withContext null
            requestMotionCover(baseUrl, refreshed, numericId)
        } else {
            first
        }

        // Only cache definitive responses (2xx or 404); never permanently cache transient network/5xx failures!
        if (finalAttempt.statusCode in 200..299 || finalAttempt.statusCode == 404) {
            motionCacheMutex.withLock {
                if (motionCache.size >= 200) {
                    motionCache.entries.firstOrNull()?.let { motionCache.remove(it.key) }
                }
                motionCache[albumId] = CachedMotion(baseUrl, finalAttempt.value?.videoUrl)
            }
        }
        finalAttempt.value
    }

    private data class Attempt<out T>(
        val statusCode: Int,
        val value: T?,
    )

    private fun requestLyrics(baseUrl: String, token: String, song: Song): Attempt<Lyrics> {
        val httpBase = baseUrl.toHttpUrlOrNull() ?: return Attempt(0, null)
        val urlBuilder = httpBase.newBuilder()
            .addPathSegment("api")
            .addPathSegment("lyrics")

        val numericId = song.id.toIntOrNull()?.takeIf { it > 0 }
        if (numericId != null) {
            urlBuilder.addQueryParameter("id", numericId.toString())
        }
        if (song.title.isNotBlank()) {
            urlBuilder.addQueryParameter("title", song.title)
        }
        if (song.artist.isNotBlank()) {
            urlBuilder.addQueryParameter("artist", song.artist)
        }
        if (song.durationSec > 0) {
            urlBuilder.addQueryParameter("duration", song.durationSec.toString())
        }

        val req = Request.Builder()
            .url(urlBuilder.build())
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        return runCatching {
            rawHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use Attempt(resp.code, null)
                val body = resp.body.string()
                if (body.isBlank()) return@use Attempt(resp.code, null)
                val dto = json.decodeFromString(TuneCloudLyricsResponse.serializer(), body)
                val domain = TuneCloudLyricsMapper.toDomain(dto, song.durationSec)
                Attempt(resp.code, domain.takeIf { it !is Lyrics.Empty })
            }
        }.getOrElse { Attempt(0, null) }
    }

    private fun requestCleanArtists(baseUrl: String, token: String): Attempt<List<Artist>> {
        val httpBase = baseUrl.toHttpUrlOrNull() ?: return Attempt(0, null)
        val url = httpBase.newBuilder()
            .addPathSegment("api")
            .addPathSegment("artists")
            .addQueryParameter("all", "true")
            .addQueryParameter("sort", "name")
            .addQueryParameter("order", "asc")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        return runCatching {
            rawHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use Attempt(resp.code, null)
                val body = resp.body.string()
                if (body.isBlank()) return@use Attempt(resp.code, null)
                val dto = json.decodeFromString(TuneCloudArtistsResponse.serializer(), body)
                val artists = dto.artists
                    .filter { it.name.isNotBlank() && !it.name.contains(';') }
                    .map { a ->
                        Artist(
                            id = a.id.toString(),
                            name = a.name.trim(),
                            albumCount = a.albumCount,
                            trackCount = a.trackCount,
                            coverArtId = "ar-${a.id}",
                        )
                    }
                Attempt(resp.code, artists)
            }
        }.getOrElse { Attempt(0, null) }
    }

    private fun requestArtistByName(baseUrl: String, token: String, name: String): Attempt<String> {
        val httpBase = baseUrl.toHttpUrlOrNull() ?: return Attempt(0, null)
        val url = httpBase.newBuilder()
            .addPathSegment("api")
            .addPathSegment("artists")
            .addPathSegment("by-name")
            .addQueryParameter("name", name)
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        return runCatching {
            rawHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use Attempt(resp.code, null)
                val body = resp.body.string()
                if (body.isBlank()) return@use Attempt(resp.code, null)
                val dto = json.decodeFromString(TuneCloudArtistByNameResponse.serializer(), body)
                val id = dto.id ?: dto.artist?.id
                Attempt(resp.code, id?.toString())
            }
        }.getOrElse { Attempt(0, null) }
    }

    private fun requestMotionCover(baseUrl: String, token: String, albumId: Int): Attempt<MotionCoverInfo> {
        val httpBase = baseUrl.toHttpUrlOrNull() ?: return Attempt(0, null)
        val url = httpBase.newBuilder()
            .addPathSegment("api")
            .addPathSegment("cover")
            .addPathSegment("album")
            .addPathSegment(albumId.toString())
            .addPathSegment("motion")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .get()
            .build()

        return runCatching {
            rawHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use Attempt(resp.code, null)
                val body = resp.body.string()
                if (body.isBlank()) return@use Attempt(resp.code, null)
                val dto = json.decodeFromString(TuneCloudMotionCoverResponse.serializer(), body)
                val rawUrl = if (dto.available) (dto.squareUrl ?: dto.tallUrl) else null
                if (rawUrl.isNullOrBlank()) return@use Attempt(resp.code, null)
                val resolvedUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                    rawUrl
                } else {
                    "${baseUrl.removeSuffix("/")}/${rawUrl.removePrefix("/")}"
                }
                Attempt(resp.code, MotionCoverInfo(videoUrl = resolvedUrl, authToken = token))
            }
        }.getOrElse { Attempt(0, null) }
    }

    private suspend fun ensureAuth(forceRefresh: Boolean = false): Pair<String, String>? {
        val config = serverHolder.get() ?: return null
        val baseUrl = config.normalizedBaseUrl()
        if (unsupportedBaseUrl == baseUrl) return null
        val token = getOrLoginJwt(baseUrl, config.username, config.password, forceRefresh) ?: return null
        return baseUrl to token
    }

    private suspend fun getOrLoginJwt(
        baseUrl: String,
        username: String,
        password: String,
        forceRefresh: Boolean,
    ): String? = mutex.withLock {
        if (!forceRefresh) {
            cachedJwt?.let { cached ->
                if (cached.baseUrl == baseUrl && cached.username == username && cached.password == password) {
                    return@withLock cached.token
                }
            }
        }
        val httpBase = baseUrl.toHttpUrlOrNull() ?: return@withLock null
        val loginUrl = httpBase.newBuilder()
            .addPathSegment("api")
            .addPathSegment("auth")
            .addPathSegment("login")
            .build()

        val payload = json.encodeToString(
            TuneCloudLoginRequest.serializer(),
            TuneCloudLoginRequest(username = username, password = password),
        )
        val req = Request.Builder()
            .url(loginUrl)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val token = runCatching {
            rawHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 404 || resp.code == 405) {
                    unsupportedBaseUrl = baseUrl
                    return@use null
                }
                if (!resp.isSuccessful) return@use null
                val body = resp.body.string()
                json.decodeFromString(TuneCloudLoginResponse.serializer(), body).token
            }
        }.getOrNull()

        if (!token.isNullOrBlank()) {
            cachedJwt = CachedJwt(baseUrl, username, password, token)
        }
        token
    }
}
