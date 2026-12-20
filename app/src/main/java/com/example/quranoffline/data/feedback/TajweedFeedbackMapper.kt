package com.example.quranoffline.data.feedback

import com.example.quranoffline.data.QuranAyah
import com.example.quranoffline.data.RecitationEvaluation
import com.example.quranoffline.data.WordEvaluation
import com.example.quranoffline.data.WordStatus

/**
 * Pure mapper converting a completed [FeedbackResult] from the official calibrated CTC engine
 * (`ref/engine.md`) into the app's [RecitationEvaluation] so green/red word highlights appear
 * directly on the mushaf page.
 *
 * Does NOT judge anything itself: it only reflects the exact `strict` flags emitted by
 * [TajweedFeedbackEngine] using the loaded model's `calibration.json`.
 */
object TajweedFeedbackMapper {
    fun toRecitationEvaluation(
        allAyahs: List<QuranAyah>,
        surah: Int,
        ayah: Int,
        result: FeedbackResult,
        preset: String = TajweedFeedbackEngine.DEFAULT_PRESET,
    ): RecitationEvaluation {
        val targetIdx = allAyahs.indexOfFirst { it.surah == surah && it.ayah == ayah }
        val totalWords = allAyahs.sumOf { it.words.size }
        if (targetIdx < 0 || totalWords == 0) {
            return RecitationEvaluation(emptyList(), matched = 0, uncertain = 0, missing = 0, unexpected = 0)
}
        val targetAyah = allAyahs[targetIdx]
        val visualCount = targetAyah.words.size
        val distinctPhoneticWords = result.pathWord.distinct().sorted()
        val phoneticCount = distinctPhoneticWords.size
        val phoneticOrder = HashMap<Int, Int>(distinctPhoneticWords.size).apply {
            distinctPhoneticWords.forEachIndexed { pos, wId -> put(wId, pos) }
        }

        // Collect all phonetic word IDs flagged by either site checks or per-word readout at [preset].
        val flaggedPhoneticWords = HashSet<Int>()
        for ((siteIdx, _) in result.mustFlag[preset].orEmpty()) {
            if (siteIdx in result.pathWord.indices) {
                flaggedPhoneticWords.add(result.pathWord[siteIdx])
            }
        }
        val wordPreset = when (preset) {
            "strict", "general", "beginner" -> preset
            else -> TajweedFeedbackEngine.DEFAULT_WORD_PRESET
        }
        for (wr in result.words) {
            if (wr.flagged[wordPreset] == true) {
                flaggedPhoneticWords.add(wr.word)
            }
        }

        // Only map when the reference and canonical ayah have the same word count. A proportional
        // guess could attach a calibrated flag to the wrong Quran word, so ambiguous alignment is
        // left uncertain instead of being presented as a judgement.
        val alignmentKnown = phoneticCount == visualCount && phoneticCount > 0
        val flaggedVisualIndices = HashSet<Int>()
        if (alignmentKnown) {
            for (wId in flaggedPhoneticWords) {
                val pos = phoneticOrder[wId] ?: continue
                flaggedVisualIndices.add(pos)
            }
        }

        val words = ArrayList<WordEvaluation>(totalWords)
        var matched = 0
        var uncertain = 0
        var unexpected = 0
        for (i in allAyahs.indices) {
            val a = allAyahs[i]
            if (i == targetIdx) {
                for (wIdx in a.words.indices) {
                    val wText = a.words[wIdx].text
                    if (!alignmentKnown) {
                        words.add(WordEvaluation(wText, null, WordStatus.UNCERTAIN))
                        uncertain++
                    } else if (wIdx in flaggedVisualIndices) {
                        words.add(WordEvaluation(wText, null, WordStatus.EXTRA_OR_UNEXPECTED))
                        unexpected++
                    } else {
                        words.add(WordEvaluation(wText, wText, WordStatus.MATCHED))
                        matched++
                    }
                }
            } else {
                for (w in a.words) {
                    words.add(WordEvaluation(w.text, null, WordStatus.UNCERTAIN))
                    uncertain++
                }
            }
        }

        return RecitationEvaluation(
            words = words,
            matched = matched,
            uncertain = uncertain,
            missing = 0,
            unexpected = unexpected,
        )
    }

    /** Formats a short Arabic label for a calibrated site class (no religious ruling wording). */
    fun arabicClassLabel(siteClass: String): String = when (siteClass) {
        "vowel_sub" -> "حركة مختلفة"
        "vowel_del" -> "حركة ناقصة"
        "vowel_ins" -> "حركة زائدة"
        "short_to_long" -> "إطالة حركة"
        "long_to_short" -> "تقصير مدّ"
        "cons_sub" -> "حرف مختلف"
        "cons_del" -> "حرف ناقص"
        "madd" -> "مقدار المدّ"
        "qalqalah" -> "قلقلة"
        "gemination", "shadda" -> "شدّة"
        else -> siteClass
    }

}
