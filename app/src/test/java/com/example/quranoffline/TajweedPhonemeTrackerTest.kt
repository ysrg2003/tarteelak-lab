package com.example.quranoffline

import com.example.quranoffline.data.CorrectionKind
import com.example.quranoffline.data.CorrectionSettings
import com.example.quranoffline.data.HeardPhonemeWord
import com.example.quranoffline.data.PhonemeRefProvider
import com.example.quranoffline.data.PhonemeWordRef
import com.example.quranoffline.data.QuranAyah
import com.example.quranoffline.data.QuranWord
import com.example.quranoffline.data.RecitationEngine
import com.example.quranoffline.data.RecitationEngineStore
import com.example.quranoffline.data.TajweedPhonemeMatcher
import com.example.quranoffline.data.TajweedPhonemeTracker
import com.example.quranoffline.data.WordStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TajweedPhonemeTrackerTest {
    private fun word(index: Int, text: String) = QuranWord(
        index = index,
        text = text,
        matchText = text,
        spokenForm = text,
    )

    private fun sampleAyahs(): List<QuranAyah> = listOf(
        QuranAyah(
            surah = 1,
            ayah = 1,
            text = "بسم الله الرحمن الرحيم",
            matchText = "بسم الله الرحمن الرحيم",
            words = listOf(
                word(0, "بِسۡمِ"),
                word(1, "ٱللَّهِ"),
                word(2, "ٱلرَّحۡمَٰنِ"),
                word(3, "ٱلرَّحِيمِ"),
            ),
        ),
        QuranAyah(
            surah = 1,
            ayah = 2,
            text = "الحمد لله",
            matchText = "الحمد لله",
            words = listOf(
                word(0, "ٱلۡحَمۡدُ"),
                word(1, "لِلَّهِ"),
            ),
        ),
    )

    private fun sampleRefs(): PhonemeRefProvider {
        val map = mapOf(
            (1 to 1) to listOf(
                PhonemeWordRef(0, listOf(intArrayOf(1, 2, 3, 4))),
                PhonemeWordRef(1, listOf(intArrayOf(5, 6, 7))),
                PhonemeWordRef(2, listOf(intArrayOf(8, 9, 10, 11, 12))),
                // Canonical (wasl) + waqf alternate form
                PhonemeWordRef(3, listOf(intArrayOf(13, 14, 15, 16, 17), intArrayOf(13, 14, 15, 18))),
            ),
            (1 to 2) to listOf(
                PhonemeWordRef(0, listOf(intArrayOf(20, 21, 22, 23))),
                PhonemeWordRef(1, listOf(intArrayOf(24, 25, 26))),
            ),
        )
        return PhonemeRefProvider { surah, ayah -> map[surah to ayah].orEmpty() }
    }

    private fun heard(vararg ids: Int, settled: Boolean = true): HeardPhonemeWord = HeardPhonemeWord(
        tokenIds = ids,
        tokenNames = ids.map { "p$it" },
        settled = settled,
    )

    @Test
    fun engineStoreDefaultsToQuranLab() {
        assertEquals(RecitationEngine.QURAN_LAB, RecitationEngineStore.fromStored(null))
        assertEquals(RecitationEngine.QURAN_LAB, RecitationEngineStore.fromStored("UNKNOWN"))
        assertEquals(RecitationEngine.QURAN_LAB, RecitationEngineStore.fromStored("QURAN_LAB"))
        assertEquals(RecitationEngine.ONLINE, RecitationEngineStore.fromStored("ONLINE"))
    }

    @Test
    fun matcherAcceptsExactAndAlternateWaqfForm() {
        val ref = PhonemeWordRef(3, listOf(intArrayOf(13, 14, 15, 16, 17), intArrayOf(13, 14, 15, 18)))
        assertTrue(TajweedPhonemeMatcher.matchWord(intArrayOf(13, 14, 15, 16, 17), ref).matched)
        assertTrue(TajweedPhonemeMatcher.matchWord(intArrayOf(13, 14, 15, 18), ref).matched)
        // Completely wrong word fails
        assertFalse(TajweedPhonemeMatcher.matchWord(intArrayOf(30, 31, 32, 33), ref).matched)
    }

    @Test
    fun matcherIsStrictOnShortWordsAndToleratesOneSlipOnLongWords() {
        val shortRef = PhonemeWordRef(0, listOf(intArrayOf(1, 2, 3)))
        assertTrue(TajweedPhonemeMatcher.matchWord(intArrayOf(1, 2, 3), shortRef).matched)
        assertFalse(TajweedPhonemeMatcher.matchWord(intArrayOf(1, 9, 3), shortRef).matched)

        val longRef = PhonemeWordRef(0, listOf(intArrayOf(1, 2, 3, 4, 5, 6)))
        assertTrue(TajweedPhonemeMatcher.matchWord(intArrayOf(1, 2, 3, 9, 5, 6), longRef).matched)
        assertFalse(TajweedPhonemeMatcher.matchWord(intArrayOf(1, 8, 9, 4, 5, 6), longRef).matched)
    }

    @Test
    fun mapPhoneticToVisualHandlesMismatchedCountsSafely() {
        assertEquals(0, TajweedPhonemeMatcher.mapPhoneticToVisual(0, 4, 4))
        assertEquals(3, TajweedPhonemeMatcher.mapPhoneticToVisual(3, 4, 4))
        assertEquals(0, TajweedPhonemeMatcher.mapPhoneticToVisual(0, 5, 4))
        assertEquals(3, TajweedPhonemeMatcher.mapPhoneticToVisual(4, 5, 4))
        assertEquals(0, TajweedPhonemeMatcher.mapPhoneticToVisual(0, 0, 4))
    }

    @Test
    fun tentativeWordsDoNotCommitOrEmitErrors() {
        val tracker = TajweedPhonemeTracker(sampleAyahs(), sampleRefs())
        val res = tracker.update(listOf(heard(99, 98, 97, settled = false)), isFinal = false)
        assertNull(res.correction)
        assertTrue(res.correctedErrors.isEmpty())
        assertEquals(0, res.evaluation.matched)
        assertEquals(0, res.currentAyahIndex)
        assertEquals(0, res.currentWordInAyah)
        assertEquals("p99 p98 p97", res.spokenWord)
    }

    @Test
    fun matchedWordsAdvanceAcrossAyahs() {
        val tracker = TajweedPhonemeTracker(sampleAyahs(), sampleRefs())
        val res = tracker.update(
            listOf(
                heard(1, 2, 3, 4),
                heard(5, 6, 7),
                heard(8, 9, 10, 11, 12),
                heard(13, 14, 15, 18), // waqf form of 4th word
                heard(20, 21, 22, 23),
            ),
            isFinal = true,
        )
        assertNull(res.correction)
        assertEquals(5, res.evaluation.matched)
        assertEquals(1, res.currentAyahIndex)
        assertEquals(1, res.currentWordInAyah)
        assertFalse(res.currentAyahLocked)
    }

    @Test
    fun skippedWordCreatesBarrierAndLocksAyah() {
        val tracker = TajweedPhonemeTracker(sampleAyahs(), sampleRefs())
        val res = tracker.update(
            listOf(
                heard(1, 2, 3, 4),
                heard(8, 9, 10, 11, 12), // skipped word 1 (5,6,7)
                heard(13, 14, 15, 16, 17),
            ),
            isFinal = true,
        )
        assertNotNull(res.correction)
        assertEquals(CorrectionKind.SKIPPED_WORD, res.correction?.kind)
        assertEquals(1, res.correction?.localWordIndex)
        assertTrue(res.currentAyahLocked)
        assertEquals(WordStatus.MATCHED, res.evaluation.words[0].status)
        assertEquals(WordStatus.MISSING, res.evaluation.words[1].status)
        assertEquals(WordStatus.UNCERTAIN, res.evaluation.words[2].status)
        assertEquals(WordStatus.UNCERTAIN, res.evaluation.words[3].status)
    }

    @Test
    fun spuriousWordBarSplitJoinsTwoHeardWords() {
        val tracker = TajweedPhonemeTracker(sampleAyahs(), sampleRefs())
        val res = tracker.update(
            listOf(
                heard(1, 2),
                heard(3, 4),
                heard(5, 6, 7),
            ),
            isFinal = true,
        )
        assertNull(res.correction)
        assertEquals(2, res.evaluation.matched)
        assertEquals(2, res.currentWordInAyah)
    }

    @Test
    fun consecutiveErrorsTriggerWholeAyahAndResumeClearsLock() {
        val settings = CorrectionSettings.DEFAULTS.copy(wholeAyahAfterConsecutiveErrors = 2)
        val tracker = TajweedPhonemeTracker(sampleAyahs(), sampleRefs(), settings = settings)

        val first = tracker.update(listOf(heard(30, 31, 32)), isFinal = true)
        assertEquals(CorrectionKind.WRONG_WORD, first.correction?.kind)
        assertFalse(first.correction?.readWholeAyah == true)

        tracker.resumeFrom(0, 0)
        val second = tracker.update(listOf(heard(33, 34, 35)), isFinal = true)
        assertEquals(CorrectionKind.WRONG_WORD, second.correction?.kind)
        assertTrue(second.correction?.readWholeAyah == true)

        // Fixing the word resolves the lock and moves forward.
        tracker.resumeFrom(0, 0)
        val fixed = tracker.update(listOf(heard(1, 2, 3, 4)), isFinal = true)
        assertNull(fixed.correction)
        assertFalse(fixed.currentAyahLocked)
        assertEquals(1, fixed.currentWordInAyah)
    }

    @Test
    fun muqattaatOpeningIsNonBlocking() {
        val ayahs = listOf(
            QuranAyah(
                surah = 2,
                ayah = 1,
                text = "الم ذلك",
                matchText = "الم ذلك",
                words = listOf(word(0, "الٓمٓ"), word(1, "ذَٰلِكَ")),
            ),
        )
        val refs = PhonemeRefProvider { _, _ ->
            listOf(
                PhonemeWordRef(0, listOf(intArrayOf(40, 41, 42))),
                PhonemeWordRef(1, listOf(intArrayOf(50, 51, 52))),
            )
        }
        val tracker = TajweedPhonemeTracker(ayahs, refs)
        // Reader starts directly at word 1 (ذلك)
        val res = tracker.update(listOf(heard(50, 51, 52)), isFinal = true)
        assertNull(res.correction)
        assertEquals(2, res.evaluation.matched)
    }

    @Test
    fun errorOverridesTagStandaloneBasmalaCorrectly() {
        val tracker = TajweedPhonemeTracker(
            ayahs = listOf(sampleAyahs().first()),
            refProvider = sampleRefs(),
            errorSurahOverride = 2,
            errorAyahOverride = 0,
        )
        val res = tracker.update(listOf(heard(99, 98, 97)), isFinal = true)
        assertEquals(1, res.correctedErrors.size)
        assertEquals(2, res.correctedErrors.first().surah)
        assertEquals(0, res.correctedErrors.first().ayah)
    }
}
