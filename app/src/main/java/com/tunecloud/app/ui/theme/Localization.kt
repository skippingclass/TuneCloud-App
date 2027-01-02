package com.tunecloud.app.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tunecloud.app.R
import com.tunecloud.app.domain.model.AlbumListType
import com.tunecloud.app.domain.model.AppFontStyle
import com.tunecloud.app.domain.model.AppLanguage
import com.tunecloud.app.domain.model.ArtistSortType
import com.tunecloud.app.domain.model.SeekBarStyle
import com.tunecloud.app.domain.model.StreamQuality
import com.tunecloud.app.domain.model.ThemeMode
import com.tunecloud.app.player.PlaybackSourceType
import java.util.Locale

val LocalAppResources = staticCompositionLocalOf<Resources> {
    error("LocalAppResources not provided")
}

fun resolveLocaleForLanguage(language: AppLanguage): Locale = when (language) {
    AppLanguage.ENGLISH -> Locale.ENGLISH
    AppLanguage.RUSSIAN -> Locale.forLanguageTag("ru")
    AppLanguage.SYSTEM -> {
        val sysLocales = Resources.getSystem().configuration.locales
        if (!sysLocales.isEmpty) sysLocales[0] else Locale.ENGLISH
    }
}

fun localizedResourcesFor(context: Context, language: AppLanguage): Resources {
    val locale = resolveLocaleForLanguage(language)
    val config = Configuration(context.resources.configuration).apply {
        setLocale(locale)
    }
    return context.createConfigurationContext(config).resources
}

@Composable
fun tr(@StringRes id: Int): String = LocalAppResources.current.getString(id)

@Composable
fun tr(@StringRes id: Int, vararg args: Any): String = LocalAppResources.current.getString(id, *args)

@Composable
fun AppLanguage.localizedLabel(): String = when (this) {
    AppLanguage.SYSTEM -> tr(R.string.lang_system)
    AppLanguage.ENGLISH -> tr(R.string.lang_english)
    AppLanguage.RUSSIAN -> tr(R.string.lang_russian)
}

@Composable
fun ThemeMode.localizedLabel(): String = when (this) {
    ThemeMode.MIDNIGHT -> tr(R.string.theme_midnight)
    ThemeMode.AMOLED -> tr(R.string.theme_amoled)
    ThemeMode.LIGHT -> tr(R.string.theme_light)
    ThemeMode.SYSTEM -> tr(R.string.theme_system)
}

@Composable
fun StreamQuality.localizedLabel(): String = when (this) {
    StreamQuality.ORIGINAL -> tr(R.string.quality_original)
    else -> label
}

@Composable
fun SeekBarStyle.localizedLabel(): String = when (this) {
    SeekBarStyle.WAVY_M3E -> tr(R.string.seekbar_wavy)
    SeekBarStyle.WAVEFORM_NAMIDA -> tr(R.string.seekbar_waveform)
    SeekBarStyle.SLIM_SPOTIFY -> tr(R.string.seekbar_slim)
}

@Composable
fun AppFontStyle.localizedLabel(): String = when (this) {
    AppFontStyle.GOOGLE_SANS -> tr(R.string.font_google_sans)
    AppFontStyle.ONEST -> "Onest"
    AppFontStyle.INTER -> "Inter"
}

@Composable
fun AlbumListType.localizedLabel(): String = when (this) {
    AlbumListType.MOST_TRACKS -> tr(R.string.sort_by_tracks)
    AlbumListType.RECENT -> tr(R.string.sort_recent)
    AlbumListType.NEWEST -> tr(R.string.sort_newest)
    AlbumListType.FREQUENT -> tr(R.string.sort_frequent)
    AlbumListType.RANDOM -> tr(R.string.sort_random)
    AlbumListType.ALPHABETICAL_BY_NAME -> tr(R.string.sort_by_name)
    AlbumListType.ALPHABETICAL_BY_ARTIST -> tr(R.string.sort_by_artist)
    AlbumListType.STARRED -> tr(R.string.sort_starred)
}

@Composable
fun ArtistSortType.localizedLabel(): String = when (this) {
    ArtistSortType.MOST_TRACKS -> tr(R.string.sort_by_tracks)
    ArtistSortType.MOST_ALBUMS -> tr(R.string.sort_by_albums)
    ArtistSortType.ALPHABETICAL -> tr(R.string.sort_by_name)
}

@Composable
fun PlaybackSourceType.localizedHeaderLabel(): String = when (this) {
    PlaybackSourceType.ALBUM -> tr(R.string.source_album)
    PlaybackSourceType.ARTIST -> tr(R.string.source_artist)
    PlaybackSourceType.PLAYLIST -> tr(R.string.source_playlist)
    PlaybackSourceType.FAVORITES -> tr(R.string.source_favorites)
    PlaybackSourceType.LIBRARY -> tr(R.string.source_library)
    PlaybackSourceType.SEARCH -> tr(R.string.source_search)
    PlaybackSourceType.MIX -> tr(R.string.source_mix)
    PlaybackSourceType.QUEUE -> tr(R.string.source_queue)
}
