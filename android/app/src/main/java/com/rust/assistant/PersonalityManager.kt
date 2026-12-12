package com.rust.assistant

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

/**
 * The three assistant personalities. Only ONE is active at a time.
 * The selected one is saved in SharedPreferences (same file/key the Flutter app already uses,
 * so Dart and Kotlin always agree on who is active).
 */
enum class Personality(
    val displayName: String,
    val letter: String,
    val color: Int,
    val wakePhrase: String,
    val keywordsAsset: String,
    val greeting: String,
    val confirmation: String,
    val sleepLine: String,
    val pitch: Float,
    val speechRate: Float,
    val preferFemaleVoice: Boolean
) {
    RUST(
        displayName = "Rust",
        letter = "R",
        color = Color.parseColor("#2196F3"),
        wakePhrase = "Hey Rust",
        keywordsAsset = "keywords_rust.txt",
        greeting = "Yes sir.",
        confirmation = "Done.",
        sleepLine = "Going to sleep, sir.",
        pitch = 0.80f,
        speechRate = 0.95f,
        preferFemaleVoice = false
    ),
    KITE(
        displayName = "Kite",
        letter = "K",
        color = Color.parseColor("#FF4081"),
        wakePhrase = "Hey Kite",
        keywordsAsset = "keywords_kite.txt",
        greeting = "Yes! I'm here!",
        confirmation = "All done!",
        sleepLine = "Okay, bye for now!",
        pitch = 1.25f,
        speechRate = 1.05f,
        preferFemaleVoice = true
    ),
    RIO(
        displayName = "Rio",
        letter = "R",
        color = Color.parseColor("#FF9800"),
        wakePhrase = "Hey Rio",
        keywordsAsset = "keywords_rio.txt",
        greeting = "Yo! Let's go!",
        confirmation = "Boom! Done!",
        sleepLine = "Catch you later!",
        pitch = 1.05f,
        speechRate = 1.15f,
        preferFemaleVoice = false
    );

    val statusSleeping: String get() = "Sleeping... Say $wakePhrase"
    val notificationText: String get() = "$displayName is listening..."

    companion object {
        fun fromName(name: String?): Personality =
            values().firstOrNull { it.displayName.equals(name?.trim(), ignoreCase = true) } ?: RUST
    }
}

object PersonalityManager {
    // Same prefs file + key as the old wake service, so the Flutter side stays in sync.
    const val PREFS = "rust_wake_prefs_v1"
    const val KEY_PERSONA = "wake_persona"
    const val KEY_BUBBLE = "bubble_enabled"
    const val KEY_BACKGROUND = "background_listening"
    const val KEY_SLEEP_DOT = "show_sleep_dot"
    const val KEY_SENSITIVITY = "wake_sensitivity"
    const val KEY_LANG = "wake_lang"

    fun resetAll(ctx: Context) { prefs(ctx).edit().clear().apply() }

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getActive(ctx: Context): Personality =
        Personality.fromName(prefs(ctx).getString(KEY_PERSONA, "Rust"))

    /** Saves the personality. Returns true if it actually changed. */
    fun setActive(ctx: Context, p: Personality): Boolean {
        val changed = getActive(ctx) != p
        prefs(ctx).edit().putString(KEY_PERSONA, p.displayName).apply()
        return changed
    }

    /** Bubble shown while awake (default ON). */
    fun isBubbleEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_BUBBLE, true)
    fun setBubbleEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_BUBBLE, v).apply()

    /** Background (foreground-service) listening. Uses the same key as the old wake toggle. */
    fun isBackgroundEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("wake_enabled", false)
    fun setBackgroundEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("wake_enabled", v).apply()

    /** Small faded 30dp dot while sleeping (default OFF: bubble only appears when awake). */
    fun isSleepDotEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SLEEP_DOT, false)
    fun setSleepDotEnabled(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean(KEY_SLEEP_DOT, v).apply()

    fun getSensitivity(ctx: Context): Float = prefs(ctx).getFloat(KEY_SENSITIVITY, 0.8f)
    fun setSensitivity(ctx: Context, v: Float) =
        prefs(ctx).edit().putFloat(KEY_SENSITIVITY, v.coerceIn(0.1f, 0.95f)).apply()

    fun getLang(ctx: Context): String = prefs(ctx).getString(KEY_LANG, "en-IN") ?: "en-IN"
    fun setLang(ctx: Context, lang: String) = prefs(ctx).edit().putString(KEY_LANG, lang).apply()
}
