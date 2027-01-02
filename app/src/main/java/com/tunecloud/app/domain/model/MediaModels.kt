package com.tunecloud.app.domain.model

data class AudioQuality(
    val suffix: String,
    val bitRateKbps: Int? = null,
    val samplingRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channelCount: Int? = null,
    val sizeBytes: Long = 0L,
) {
    val isLossless: Boolean
        get() = suffix.lowercase() in setOf("flac", "alac", "wav", "aiff", "wv", "ape", "dsf", "dff")

    val isHiRes: Boolean
        get() = isLossless && ((bitDepth ?: 0) > 16 || (samplingRateHz ?: 0) > 48_000)

    fun formatBadge(transcodeOverride: StreamQuality = StreamQuality.ORIGINAL): String {
        if (transcodeOverride != StreamQuality.ORIGINAL) {
            return "${transcodeOverride.shortLabel} · ${transcodeOverride.maxBitRateKbps} kbps"
        }
        val parts = buildList {
            if (suffix.isNotBlank()) add(suffix.uppercase())
            val depth = bitDepth
            val rate = samplingRateHz
            if (depth != null && depth > 0 && rate != null && rate > 0) {
                add("${depth}-bit/${formatSampleRate(rate)}")
            } else if (rate != null && rate > 0) {
                add(formatSampleRate(rate))
            }
            if (bitRateKbps != null && bitRateKbps > 0) {
                add("$bitRateKbps kbps")
            }
        }
        return parts.joinToString(" · ")
    }

    private fun formatSampleRate(hz: Int): String {
        val khz = hz / 1000.0
        return if (hz % 1000 == 0) {
            "${hz / 1000} kHz"
        } else {
            String.format(java.util.Locale.US, "%.1f kHz", khz)
        }
    }
}

data class ArtistRef(
    val id: String? = null,
    val name: String,
)

data class MotionCoverInfo(
    val videoUrl: String,
    val authToken: String? = null,
)

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val album: String = "",
    val albumId: String? = null,
    val trackNumber: Int? = null,
    val discNumber: Int = 1,
    val durationSec: Int = 0,
    val year: Int? = null,
    val genre: String? = null,
    val coverArtId: String? = null,
    val starred: Boolean = false,
    val userRating: Int? = null,
    val playCount: Long = 0L,
    val audioQuality: AudioQuality = AudioQuality(suffix = "mp3"),
) {
    val durationMs: Long get() = durationSec * 1000L
}

data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val artists: List<ArtistRef> = emptyList(),
    val year: Int? = null,
    val genre: String? = null,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val coverArtId: String? = null,
    val starred: Boolean = false,
    val discCount: Int = 1,
    val songs: List<Song> = emptyList(),
)

data class Artist(
    val id: String,
    val name: String,
    val albumCount: Int = 0,
    val trackCount: Int = 0,
    val coverArtId: String? = null,
    val starred: Boolean = false,
    val albums: List<Album> = emptyList(),
)

data class ArtistInfo(
    val biography: String? = null,
    val similarArtists: List<Artist> = emptyList(),
)

data class Playlist(
    val id: String,
    val name: String,
    val comment: String? = null,
    val songCount: Int = 0,
    val durationSec: Int = 0,
    val coverArtId: String? = null,
    val songs: List<Song> = emptyList(),
)

data class SearchResults(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val songs: List<Song> = emptyList(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty()
}

data class StarredContent(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val songs: List<Song> = emptyList(),
)

enum class RecentSearchType {
    SONG,
    ALBUM,
    ARTIST,
}

data class RecentSearchItem(
    val key: String,
    val itemId: String,
    val type: RecentSearchType,
    val title: String,
    val subtitle: String = "",
    val coverArtId: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
)
