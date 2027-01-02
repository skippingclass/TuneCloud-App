package com.tunecloud.app.domain.model

data class ServerConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
) {
    val isValid: Boolean
        get() = baseUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    fun normalizedBaseUrl(): String {
        val trimmed = baseUrl.trim().removeSuffix("/")
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }
}

enum class AppLanguage {
    SYSTEM,
    ENGLISH,
    RUSSIAN,
}

enum class ThemeMode(val label: String) {
    MIDNIGHT("Obsidian (TuneCloud)"),
    AMOLED("AMOLED Black"),
    LIGHT("Светлая"),
    SYSTEM("Системная"),
}

enum class StreamQuality(
    val label: String,
    val shortLabel: String,
    val formatParam: String?,
    val maxBitRateKbps: Int?,
) {
    ORIGINAL("Оригинал (Bit-perfect)", "ORIG", null, null),
    OPUS_192("Opus 192 kbps", "OPUS", "opus", 192),
    OPUS_128("Opus 128 kbps", "OPUS", "opus", 128),
    AAC_256("AAC 256 kbps", "AAC", "aac", 256),
    MP3_320("MP3 320 kbps", "MP3", "mp3", 320),
    MP3_192("MP3 192 kbps", "MP3", "mp3", 192),
}

enum class AlbumListType(val apiValue: String, val label: String) {
    MOST_TRACKS("alphabeticalByName", "По трекам"),
    RECENT("recent", "Недавние"),
    NEWEST("newest", "Новые"),
    FREQUENT("frequent", "Частые"),
    RANDOM("random", "Случайные"),
    ALPHABETICAL_BY_NAME("alphabeticalByName", "По названию"),
    ALPHABETICAL_BY_ARTIST("alphabeticalByArtist", "По артисту"),
    STARRED("starred", "Избранные"),
}

enum class ArtistSortType {
    MOST_TRACKS,
    MOST_ALBUMS,
    ALPHABETICAL,
}

enum class GridDensity(val columns: Int, val label: String) {
    STANDARD(2, "2 колонки"),
    COMPACT(3, "3 колонки"),
}

// --- Design Lab Options ---

enum class NowPlayingStyle(val label: String, val subtitle: String) {
    EDITORIAL("Editorial", "Крупная обложка, воздух, без рамок"),
    FULL_BLEED("Full-Bleed", "Обложка edge-to-edge с градиентом"),
    NAMIDA_DECK("Namida Deck", "Обложка + тональная карточка контролов"),
}

enum class SeekBarStyle(val label: String) {
    WAVY_M3E("Волна (Material 3 Expressive)"),
    WAVEFORM_NAMIDA("Вейвформ (Namida)"),
    SLIM_SPOTIFY("Минимализм (Spotify / TuneCloud)"),
}

enum class TrackRowStyle(val label: String) {
    CLEAN_SPOTIFY("Чистый список (TuneCloud / Spotify)"),
    CARDS_NAMIDA("Карточки-пилюли (Namida)"),
}

enum class AppFontStyle(val label: String) {
    GOOGLE_SANS("Google Sans (Кириллица)"),
    ONEST("Onest"),
    INTER("Inter"),
}

enum class NavBarStyle(val label: String) {
    FLOATING_PILL("Плавающая пилюля (M3E)"),
    DOCKED_TUNECLOUD("Стеклянный док (TuneCloud / Spotify)"),
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.MIDNIGHT,
    val useDynamicWallpaperColors: Boolean = false,
    val streamQuality: StreamQuality = StreamQuality.ORIGINAL,
    val audioCacheMaxMb: Int = 512,
    val gridDensity: GridDensity = GridDensity.STANDARD,
    // Design Lab
    val nowPlayingStyle: NowPlayingStyle = NowPlayingStyle.EDITORIAL,
    val seekBarStyle: SeekBarStyle = SeekBarStyle.WAVY_M3E,
    val trackRowStyle: TrackRowStyle = TrackRowStyle.CLEAN_SPOTIFY,
    val fontStyle: AppFontStyle = AppFontStyle.GOOGLE_SANS,
    val navBarStyle: NavBarStyle = NavBarStyle.FLOATING_PILL,
    val liquidAmbienceEnabled: Boolean = true,
    val showLyricsPreviewCard: Boolean = true,
    val animatedCoversEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
)
