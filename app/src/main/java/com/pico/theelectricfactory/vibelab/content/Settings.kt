package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import kotlinx.coroutines.delay

/** The languages the panels come in. English is the default, and the fallback for any other device language. */
internal enum class AppLanguage(val locale: Locale) {
    ENGLISH(Locale.ENGLISH),
    CHINESE(Locale.SIMPLIFIED_CHINESE),
}

/**
 * The player's settings — language, music, sounds. Language and sounds are kept on the device across
 * sessions; the music is not: it starts on every time the app opens, whatever it was left at. Each is
 * Compose state, so every panel redraws in the new language the moment it changes, with no restart.
 * Call [load] before the first panel is drawn.
 *
 * Until the player picks a language, it follows the device: Chinese when the device is in Chinese,
 * English otherwise. Once they pick one, that choice is saved and wins from then on.
 */
internal object Settings {
    private var prefs: SharedPreferences? = null

    var language by mutableStateOf(AppLanguage.ENGLISH)
        private set
    var soundsOn by mutableStateOf(true)
        private set
    /** On at every launch; turning it off lasts until the app closes. */
    var musicOn by mutableStateOf(true)
        private set

    fun load(context: Context) {
        val store = context.getSharedPreferences(SETTINGS_FILE, Context.MODE_PRIVATE)
        prefs = store
        val saved = store.getString(KEY_LANGUAGE, null)?.let { name -> AppLanguage.entries.firstOrNull { it.name == name } }
        language = saved ?: deviceLanguage(context)
        soundsOn = store.getBoolean(KEY_SOUNDS, true)
        musicOn = true
        // The music's state is not kept: any stored by an older version of the app is dropped.
        if (store.contains(KEY_OLD_MUSIC)) store.edit().remove(KEY_OLD_MUSIC).apply()
    }

    fun chooseLanguage(choice: AppLanguage) {
        language = choice
        prefs?.edit()?.putString(KEY_LANGUAGE, choice.name)?.apply()
    }

    /** Music on or off, for this session only: the next launch starts with it on again. */
    fun setMusic(on: Boolean) {
        musicOn = on
        GameAudio.music?.setMuted(!on)
    }

    fun setSounds(on: Boolean) {
        soundsOn = on
        prefs?.edit()?.putBoolean(KEY_SOUNDS, on)?.apply()
        // Off means all of them, the ones already sounding too.
        if (!on) GameAudio.silenceEffects()
    }

    /**
     * The device's language — or the app's own, when the player set one for it in the system's
     * settings — as one the app speaks: any Chinese reads Chinese, anything else English.
     */
    private fun deviceLanguage(context: Context): AppLanguage {
        val locale = context.resources.configuration.locales[0]
        return if (locale.language == Locale.CHINESE.language) AppLanguage.CHINESE else AppLanguage.ENGLISH
    }
}

/**
 * The string [id] in the player's language. Reads [Settings.language], so whatever shows it redraws
 * when the language changes.
 */
@Composable
internal fun tr(@StringRes id: Int): String {
    val context = LocalContext.current
    val language = Settings.language
    val resources = remember(context, language) { resourcesIn(context, language) }
    return resources.getString(id)
}

/** The app's resources as they read in [language], whatever the device is set to. */
private fun resourcesIn(context: Context, language: AppLanguage): Resources {
    val config = Configuration(context.resources.configuration).apply { setLocale(language.locale) }
    return context.createConfigurationContext(config).resources
}

/**
 * Game time: wall-clock time with the pauses taken out. While the settings are open over a round
 * ([Game.paused]) it stands still, so timers and timeouts kept in it resume where they left off.
 */
internal object GameTime {
    private var pausedAt = 0L
    private var pausedTotal = 0L

    /** Milliseconds, comparable only with other readings of it. */
    fun now(): Long = (if (pausedAt != 0L) pausedAt else SystemClock.elapsedRealtime()) - pausedTotal

    fun pause() {
        if (pausedAt == 0L) pausedAt = SystemClock.elapsedRealtime()
    }

    fun resume() {
        if (pausedAt == 0L) return
        pausedTotal += SystemClock.elapsedRealtime() - pausedAt
        pausedAt = 0L
    }
}

/** Like `delay`, but counts only time the game is not paused: a spawner's wait holds while the settings are open. */
internal suspend fun gameDelay(millis: Long) {
    val until = GameTime.now() + millis
    while (true) {
        val left = until - GameTime.now()
        if (left <= 0L) return
        delay(if (Game.paused) PAUSE_POLL_MS else left.coerceAtMost(PAUSE_POLL_MS))
    }
}

private const val PAUSE_POLL_MS = 100L

private const val SETTINGS_FILE = "buzzoff_settings"
private const val KEY_LANGUAGE = "language"
private const val KEY_SOUNDS = "sounds"
private const val KEY_OLD_MUSIC = "music"
