package com.example.quranoffline.data

import android.content.Context

/**
 * Persists the user's chosen recitation speech engine.
 *
 * Defaults to [RecitationEngine.QURAN_LAB] (on-device TajweedFormer V4, offline after initial download).
 * Users can switch to [RecitationEngine.ONLINE] (Android SpeechRecognizer) at any time in Settings.
 */
object RecitationEngineStore {
    private const val PREFS = "quran_recitation_engine"
    private const val KEY_ENGINE = "engine"

    fun load(context: Context): RecitationEngine {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENGINE, null)
        return fromStored(raw)
    }

    fun save(context: Context, engine: RecitationEngine) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENGINE, engine.name)
            .apply()
    }

    internal fun fromStored(raw: String?): RecitationEngine = when (raw) {
        RecitationEngine.ONLINE.name -> RecitationEngine.ONLINE
        RecitationEngine.QURAN_LAB.name -> RecitationEngine.QURAN_LAB
        else -> RecitationEngine.QURAN_LAB
    }
}
