package com.example.quranoffline.data

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin representation of a single expected phonetic word from TajweedFormer's reference data.
 *
 * [forms] holds the canonical reading's token IDs first, followed by every legal alternate form
 * (ibtida/wasl/waqf/sukun/rawm/ishmam/cross-ayah) supplied by `TajweedReferenceWord`.
 */
data class PhonemeWordRef(
    val index: Int,
    val forms: List<IntArray>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhonemeWordRef) return false
        if (index != other.index || forms.size != other.forms.size) return false
        return forms.indices.all { forms[it].contentEquals(other.forms[it]) }
    }

    override fun hashCode(): Int {
        var result = index
        forms.forEach { result = 31 * result + it.contentHashCode() }
        return result
    }
}

/**
 * Pure-Kotlin representation of one decoded phonetic word streamed by TajweedFormer V4.
 */
data class HeardPhonemeWord(
    val tokenIds: IntArray,
    val tokenNames: List<String>,
    val settled: Boolean,
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val confidence: Float = 1f,
) {
    val displayText: String get() = tokenNames.joinToString(" ")

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HeardPhonemeWord) return false
        return settled == other.settled &&
            startMs == other.startMs &&
            endMs == other.endMs &&
            confidence == other.confidence &&
            tokenIds.contentEquals(other.tokenIds) &&
            tokenNames == other.tokenNames
    }

    override fun hashCode(): Int {
        var result = tokenIds.contentHashCode()
        result = 31 * result + tokenNames.hashCode()
        result = 31 * result + settled.hashCode()
        result = 31 * result + startMs.hashCode()
        result = 31 * result + endMs.hashCode()
        result = 31 * result + confidence.hashCode()
        return result
    }
}

/** Provides expected phonetic word sequences for an ayah (backed by `model.reference` in production). */
fun interface PhonemeRefProvider {
    fun wordsForAyah(surah: Int, ayah: Int): List<PhonemeWordRef>
}

/** Result of matching a heard phoneme sequence against a word's expected forms. */
data class PhonemeMatchResult(
    val matched: Boolean,
    val distance: Int,
    val expectedLength: Int,
) {
    val ratio: Float get() = if (expectedLength == 0) 0f else distance.toFloat() / expectedLength.toFloat()
}

/**
 * Phoneme-level matching helpers for TajweedFormer V4 output.
 *
 * Compares token ID sequences using Levenshtein edit distance against every legal reading form
 * (canonical + waqf/wasl/ibtida variants) without altering canonical Quran display text.
 */
object TajweedPhonemeMatcher {
    /**
     * Maximum allowed phoneme edit ratio (distance / max(expected, heard)).
     * Tuned conservatively so short words require exact matches while long words tolerate
     * isolated frame slips without accepting wrong words.
     */
    const val MAX_PER = 0.22f

    fun levenshtein(a: IntArray, b: IntArray): Int {
        if (a.isEmpty()) return b.size
        if (b.isEmpty()) return a.size
        if (a.contentEquals(b)) return 0
        var prev = IntArray(b.size + 1) { it }
        var curr = IntArray(b.size + 1)
        for (i in 1..a.size) {
            curr[0] = i
            val ai = a[i - 1]
            for (j in 1..b.size) {
                val cost = if (ai == b[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.size]
    }

    /**
     * Maximum integer edits allowed for an expected form of length [expectedLen]:
     * - 0..4 tokens: exact match (0 edits)
     * - 5..9 tokens: up to 1 edit
     * - 10..13 tokens: up to 2 edits
     * - 14+ tokens: floor(len * MAX_PER)
     */
    fun maxAllowedDistance(expectedLen: Int, maxPer: Float = MAX_PER): Int {
        if (expectedLen <= 4) return 0
        return (expectedLen * maxPer).toInt().coerceAtLeast(1)
    }

    /** Matches [heard] token IDs against all legal forms in [ref], returning the closest result. */
    fun matchWord(
        heard: IntArray,
        ref: PhonemeWordRef,
        maxPer: Float = MAX_PER,
    ): PhonemeMatchResult {
        if (heard.isEmpty() || ref.forms.isEmpty()) {
            return PhonemeMatchResult(matched = false, distance = Int.MAX_VALUE, expectedLength = 0)
        }
        var bestDist = Int.MAX_VALUE
        var bestLen = 0
        for (form in ref.forms) {
            if (form.isEmpty()) continue
            val d = levenshtein(heard, form)
            val normLen = max(form.size, heard.size)
            val allowed = maxAllowedDistance(form.size, maxPer)
            if (d <= allowed && d.toFloat() / normLen.toFloat() <= maxPer) {
                if (d < bestDist || (d == bestDist && form.size < bestLen)) {
                    return PhonemeMatchResult(matched = true, distance = d, expectedLength = normLen)
                        .also { bestDist = d; bestLen = normLen }
                }
            }
            if (d < bestDist) {
                bestDist = d
                bestLen = normLen
            }
        }
        return PhonemeMatchResult(matched = false, distance = bestDist, expectedLength = bestLen)
    }

    /** Concatenates two adjacent heard words (for when a spurious word bar splits a single Quran word). */
    fun concat(first: IntArray, second: IntArray): IntArray {
        val out = IntArray(first.size + second.size)
        first.copyInto(out, 0)
        second.copyInto(out, first.size)
        return out
    }

    /**
     * Maps a 0-based phonetic word index to a 0-based visual [QuranWord] index safely when
     * TajweedFormer's phonetic word count differs from the canonical Uthmani word count.
     */
    fun mapPhoneticToVisual(phoneticIndex: Int, phoneticCount: Int, visualCount: Int): Int {
        if (visualCount <= 0) return 0
        if (phoneticCount <= 0) return 0
        if (phoneticCount == visualCount) return phoneticIndex.coerceIn(0, visualCount - 1)
        val scaled = ((phoneticIndex.toLong() * visualCount.toLong()) / phoneticCount.toLong()).toInt()
        return scaled.coerceIn(0, visualCount - 1)
    }
}

/**
 * Stateful ordered recitation tracker driven by TajweedFormer V4's phoneme-level decoded words.
 *
 * Emits the exact same [RecitationProgressResult], [RecitationEvaluation], [CorrectionRequest],
 * and [CorrectedRecitationError] types used by [RecitationProgressTracker], so QuranViewModel
 * and WordReferenceLineView work unchanged across both engines.
 */
class TajweedPhonemeTracker(
    private val ayahs: List<QuranAyah>,
    private val refProvider: PhonemeRefProvider,
    private var settings: CorrectionSettings = CorrectionSettings.DEFAULTS,
    private val lookaheadWindow: Int = 3,
    private val jumpConfirmationWords: Int = 2,
    private val maxPer: Float = TajweedPhonemeMatcher.MAX_PER,
    private val errorSurahOverride: Int? = null,
    private val errorAyahOverride: Int? = null,
) {
    private val flatWords: List<QuranWord>
    private val ayahWordOffsets: IntArray
    private val pristineEvaluations: List<WordEvaluation>
    private var wordEvaluations: ArrayList<WordEvaluation>
    private val ayahPhonemeRefs: HashMap<Int, List<PhonemeWordRef>> = HashMap()

    private var currentAyahIndex = 0
    private var nextPhoneticIndex = 0
    private var consumedInTake = 0
    private var lastObservedWord: String? = null
    private var lastSpokenGlobalIndex = -1
    private var activeCorrectionKey: String? = null
    private var activeCorrectionGlobalIndex: Int? = null
    private var awaitingResume = false
    private var resumeAnchorLocalIndex = 0
    private val openErrorKinds = HashMap<Int, CorrectionKind>()
    private var consecutiveIssueAyah = -1
    private var consecutiveIssues = 0

    init {
        settings = settings.normalized()
        val offsets = IntArray(ayahs.size)
        var total = 0
        for (i in ayahs.indices) {
            offsets[i] = total
            total += ayahs[i].words.size
        }
        ayahWordOffsets = offsets
        flatWords = ArrayList<QuranWord>(total).also { out -> ayahs.forEach { out.addAll(it.words) } }
        pristineEvaluations = flatWords.map { WordEvaluation(it.text, null, WordStatus.UNCERTAIN) }
        wordEvaluations = ArrayList(pristineEvaluations)
    }

    fun updateSettings(updated: CorrectionSettings) {
        settings = updated.normalized()
    }

    fun reset() {
        wordEvaluations = ArrayList(pristineEvaluations)
        currentAyahIndex = 0
        nextPhoneticIndex = 0
        consumedInTake = 0
        lastObservedWord = null
        lastSpokenGlobalIndex = -1
        activeCorrectionKey = null
        activeCorrectionGlobalIndex = null
        awaitingResume = false
        resumeAnchorLocalIndex = 0
        openErrorKinds.clear()
        consecutiveIssueAyah = -1
        consecutiveIssues = 0
    }

    fun startFromAyah(ayahIndex: Int) = startFromPosition(ayahIndex, 0)

    fun startFromPosition(ayahIndex: Int, localWordIndex: Int) {
        reset()
        if (ayahs.isEmpty()) return
        currentAyahIndex = ayahIndex.coerceIn(0, ayahs.lastIndex)
        val visualCount = ayahs[currentAyahIndex].words.size
        val refs = refsForAyah(currentAyahIndex)
        val safeVisual = localWordIndex.coerceIn(0, max(0, visualCount - 1))
        nextPhoneticIndex = if (refs.isEmpty() || visualCount <= 0) 0 else {
            ((safeVisual.toLong() * refs.size.toLong()) / visualCount.toLong()).toInt()
                .coerceIn(0, max(0, refs.size - 1))
        }
    }

    fun resumeFrom(ayahIndex: Int, localWordIndex: Int) {
        if (ayahs.isEmpty()) return
        currentAyahIndex = ayahIndex.coerceIn(0, ayahs.lastIndex)
        val refs = refsForAyah(currentAyahIndex)
        val visualCount = ayahs[currentAyahIndex].words.size
        val safeVisual = localWordIndex.coerceIn(0, max(0, visualCount - 1))
        nextPhoneticIndex = if (refs.isEmpty() || visualCount <= 0) 0 else {
            ((safeVisual.toLong() * refs.size.toLong()) / visualCount.toLong()).toInt()
                .coerceIn(0, max(0, refs.size - 1))
        }
        consumedInTake = 0
        activeCorrectionKey = null
        activeCorrectionGlobalIndex = null
        awaitingResume = true
        resumeAnchorLocalIndex = safeVisual
    }

    /** Signals that a new audio take (session) has started, resetting the per-take word cursor. */
    fun beginNewTake() {
        consumedInTake = 0
    }

    fun globalWordIndex(ayahIndex: Int, localWordIndex: Int): Int? {
        if (ayahIndex !in ayahs.indices) return null
        val ayah = ayahs[ayahIndex]
        if (localWordIndex !in ayah.words.indices) return null
        return ayahWordOffsets[ayahIndex] + localWordIndex
    }

    /**
     * Processes the cumulative decoded word list of the current take.
     *
     * Only words marked `settled == true` (or all words when [isFinal] is true) are judged and
     * committed; tentative words update only [RecitationProgressResult.spokenWord] for live display.
     */
    fun update(words: List<HeardPhonemeWord>, isFinal: Boolean): RecitationProgressResult {
        if (ayahs.isEmpty()) {
            return buildResult(null, emptyList(), transcriptChanged = false)
        }
        val stableCount = if (isFinal) words.size else words.indexOfFirst { !it.settled }.let { if (it < 0) words.size else it }
        if (stableCount < consumedInTake) {
            // Take was reset or re-segmented upstream.
            consumedInTake = 0
        }
        val tentativeWord = words.getOrNull(stableCount)?.displayText?.takeIf { it.isNotBlank() }
        val newStable = if (consumedInTake < stableCount) words.subList(consumedInTake, stableCount) else emptyList()

        if (newStable.isEmpty()) {
            val preview = tentativeWord ?: lastObservedWord
            return buildResult(
                correction = null,
                correctedErrors = emptyList(),
                transcriptChanged = false,
                spokenOverride = preview,
                spokenGlobalOverride = if (tentativeWord != null) -1 else lastSpokenGlobalIndex,
            )
        }

        val emittedErrors = mutableListOf<CorrectedRecitationError>()
        var emittedCorrection: CorrectionRequest? = null
        var idx = 0
        while (idx < newStable.size) {
            if (currentAyahIndex !in ayahs.indices) break
            val ayah = ayahs[currentAyahIndex]
            val refs = refsForAyah(currentAyahIndex)
            if (refs.isEmpty()) {
                // Reference data unavailable for this ayah: cannot judge phonemes safely.
                consumedInTake = stableCount
                break
            }
            if (nextPhoneticIndex >= refs.size) {
                if (!advanceAyahIfResolved()) break
                continue
            }

            val heard = newStable[idx]
            lastObservedWord = heard.displayText

            // 1. Direct match on the expected phonetic word.
            val currentRef = refs[nextPhoneticIndex]
            val direct = TajweedPhonemeMatcher.matchWord(heard.tokenIds, currentRef, maxPer)
            if (direct.matched) {
                markPhoneticMatched(currentAyahIndex, nextPhoneticIndex, refs.size, heard.displayText)
                onMatchProgress()
                nextPhoneticIndex++
                idx++
                consumedInTake++
                if (nextPhoneticIndex >= refs.size) advanceAyahIfResolved()
                continue
            }

            // 2. Try joining two adjacent heard words (handles spurious word bar inside one word).
            if (idx + 1 < newStable.size) {
                val joinedIds = TajweedPhonemeMatcher.concat(heard.tokenIds, newStable[idx + 1].tokenIds)
                if (TajweedPhonemeMatcher.matchWord(joinedIds, currentRef, maxPer).matched) {
                    val joinedText = "${heard.displayText} | ${newStable[idx + 1].displayText}"
                    markPhoneticMatched(currentAyahIndex, nextPhoneticIndex, refs.size, joinedText)
                    onMatchProgress()
                    nextPhoneticIndex++
                    idx += 2
                    consumedInTake += 2
                    if (nextPhoneticIndex >= refs.size) advanceAyahIfResolved()
                    continue
                }
            }

            // 3. Muqattaat opening letters are non-blocking (same rule as RecitationProgressTracker).
            val visualIdx = TajweedPhonemeMatcher.mapPhoneticToVisual(nextPhoneticIndex, refs.size, ayah.words.size)
            val visualWord = ayah.words.getOrNull(visualIdx)
            if (visualWord != null && Muqattaat.pronunciationFor(visualWord) != null) {
                val nextRef = refs.getOrNull(nextPhoneticIndex + 1)
                val matchesNextInAyah = nextRef != null && TajweedPhonemeMatcher.matchWord(heard.tokenIds, nextRef, maxPer).matched
                val matchesNextAyah = nextRef == null &&
                    currentAyahIndex + 1 < ayahs.size &&
                    ayahs[currentAyahIndex + 1].surah == ayah.surah &&
                    refsForAyah(currentAyahIndex + 1).firstOrNull()?.let {
                        TajweedPhonemeMatcher.matchWord(heard.tokenIds, it, maxPer).matched
                    } == true
                if (matchesNextInAyah || matchesNextAyah) {
                    markPhoneticMatched(currentAyahIndex, nextPhoneticIndex, refs.size, "")
                    nextPhoneticIndex++
                    if (nextPhoneticIndex >= refs.size) advanceAyahIfResolved()
                    continue
                }
            }

            // 4. Automatic return to previous ayah when reciting from start of ayah.
            if (settings.automaticPreviousAyah && nextPhoneticIndex == 0 && currentAyahIndex > 0) {
                val prevRefs = refsForAyah(currentAyahIndex - 1)
                if (prevRefs.isNotEmpty() && confirmsSequence(newStable, idx, prevRefs, 0)) {
                    clearAyahEvaluationsFrom(currentAyahIndex - 1, 0)
                    currentAyahIndex--
                    nextPhoneticIndex = 0
                    awaitingResume = false
                    openErrorKinds.clear()
                    resetConsecutiveIssues()
                    continue
                }
            }

            // 5. Same-ayah rollback: reader repeated an earlier word in this ayah.
            val maxAllowedMatch = if (awaitingResume && hasOpenErrorAt(currentAyahIndex, resumeAnchorLocalIndex)) {
                ((resumeAnchorLocalIndex.toLong() * refs.size.toLong()) / max(1, ayah.words.size).toLong()).toInt()
                    .coerceIn(0, max(0, refs.size - 1))
            } else {
                nextPhoneticIndex - 1
            }
            val rollbackTarget = (min(nextPhoneticIndex - 1, maxAllowedMatch) downTo 0).firstOrNull { cand ->
                TajweedPhonemeMatcher.matchWord(heard.tokenIds, refs[cand], maxPer).matched
            }
            if (rollbackTarget != null) {
                val rollbackVisual = TajweedPhonemeMatcher.mapPhoneticToVisual(rollbackTarget, refs.size, ayah.words.size)
                clearAyahEvaluationsFrom(currentAyahIndex, rollbackVisual)
                nextPhoneticIndex = rollbackTarget
                markPhoneticMatched(currentAyahIndex, rollbackTarget, refs.size, heard.displayText)
                onMatchProgress()
                nextPhoneticIndex++
                idx++
                consumedInTake++
                continue
            }

            // 6. Lookahead inside current ayah: skipped word barrier.
            val lookaheadEnd = min(refs.lastIndex, nextPhoneticIndex + lookaheadWindow)
            val skippedTo = if (!awaitingResume) {
                ((nextPhoneticIndex + 1)..lookaheadEnd).firstOrNull { cand ->
                    TajweedPhonemeMatcher.matchWord(heard.tokenIds, refs[cand], maxPer).matched
                }
            } else {
                null
            }
            if (skippedTo != null) {
                val req = recordIssue(
                    ayahIndex = currentAyahIndex,
                    localVisualIndex = visualIdx,
                    status = WordStatus.MISSING,
                    kind = CorrectionKind.SKIPPED_WORD,
                    observed = heard.displayText,
                    emittedErrors = emittedErrors,
                )
                emittedCorrection = req
                consumedInTake = stableCount
                break
            }

            // 7. Genuine mismatch on the current expected word: lock ayah & trigger correction.
            val req = recordIssue(
                ayahIndex = currentAyahIndex,
                localVisualIndex = visualIdx,
                status = WordStatus.EXTRA_OR_UNEXPECTED,
                kind = CorrectionKind.WRONG_WORD,
                observed = heard.displayText,
                emittedErrors = emittedErrors,
            )
            emittedCorrection = req
            consumedInTake = stableCount
            break
        }

        val preview = tentativeWord ?: lastObservedWord
        val previewGlobal = if (tentativeWord != null) -1 else lastSpokenGlobalIndex
        return buildResult(
            correction = emittedCorrection,
            correctedErrors = emittedErrors,
            transcriptChanged = true,
            spokenOverride = preview,
            spokenGlobalOverride = previewGlobal,
        )
    }

    private fun confirmsSequence(
        heardWords: List<HeardPhonemeWord>,
        startIdx: Int,
        expectedRefs: List<PhonemeWordRef>,
        expectedStart: Int,
    ): Boolean {
        val required = min(jumpConfirmationWords, min(expectedRefs.size - expectedStart, heardWords.size - startIdx))
        if (required <= 0) return false
        return (0 until required).all { offset ->
            TajweedPhonemeMatcher.matchWord(
                heardWords[startIdx + offset].tokenIds,
                expectedRefs[expectedStart + offset],
                maxPer,
            ).matched
        }
    }

    private fun refsForAyah(ayahIndex: Int): List<PhonemeWordRef> {
        ayahPhonemeRefs[ayahIndex]?.let { return it }
        val ayah = ayahs[ayahIndex]
        val refs = refProvider.wordsForAyah(ayah.surah, ayah.ayah)
        ayahPhonemeRefs[ayahIndex] = refs
        return refs
    }

    private fun markPhoneticMatched(ayahIndex: Int, phoneticIdx: Int, phoneticCount: Int, observed: String) {
        val ayah = ayahs[ayahIndex]
        val visualIdx = TajweedPhonemeMatcher.mapPhoneticToVisual(phoneticIdx, phoneticCount, ayah.words.size)
        val gIdx = ayahWordOffsets[ayahIndex] + visualIdx
        if (gIdx in wordEvaluations.indices) {
            val prev = wordEvaluations[gIdx]
            wordEvaluations[gIdx] = WordEvaluation(prev.expected, observed.ifBlank { prev.observed }, WordStatus.MATCHED)
            openErrorKinds.remove(gIdx)
            if (activeCorrectionGlobalIndex == gIdx) {
                activeCorrectionKey = null
                activeCorrectionGlobalIndex = null
            }
            lastSpokenGlobalIndex = gIdx
        }
    }

    private fun recordIssue(
        ayahIndex: Int,
        localVisualIndex: Int,
        status: WordStatus,
        kind: CorrectionKind,
        observed: String,
        emittedErrors: MutableList<CorrectedRecitationError>,
    ): CorrectionRequest? {
        val ayah = ayahs[ayahIndex]
        val safeVisual = localVisualIndex.coerceIn(0, max(0, ayah.words.lastIndex))
        val gIdx = ayahWordOffsets[ayahIndex] + safeVisual
        if (gIdx in wordEvaluations.indices) {
            val expectedText = ayah.words[safeVisual].text
            wordEvaluations[gIdx] = WordEvaluation(expectedText, observed, status)
            openErrorKinds[gIdx] = kind
            // Reset words after the barrier to UNCERTAIN so later skipped words stay locked.
            for (after in (safeVisual + 1) until ayah.words.size) {
                val afterG = ayahWordOffsets[ayahIndex] + after
                if (afterG in wordEvaluations.indices) {
                    wordEvaluations[afterG] = WordEvaluation(ayah.words[after].text, null, WordStatus.UNCERTAIN)
                }
            }
            emittedErrors.add(
                CorrectedRecitationError(
                    id = LocalRecitationErrorStore.newId(),
                    surah = errorSurahOverride ?: ayah.surah,
                    ayah = errorAyahOverride ?: ayah.ayah,
                    localWordIndex = safeVisual,
                    expected = expectedText,
                    observed = observed,
                    correctedWith = null,
                    kind = kind,
                    correctedAt = System.currentTimeMillis(),
                ),
            )
        }

        if (consecutiveIssueAyah == ayahIndex) {
            consecutiveIssues++
        } else {
            consecutiveIssueAyah = ayahIndex
            consecutiveIssues = 1
        }
        lastSpokenGlobalIndex = gIdx

        val correctionEnabled = settings.automaticCorrectionEnabled && when (kind) {
            CorrectionKind.WRONG_WORD -> settings.correctWrongWords
            CorrectionKind.SKIPPED_WORD -> settings.correctSkippedWords
            CorrectionKind.FIRST_WORD_EXPECTED_AYAH -> settings.correctAyahJumps
        }
        if (!correctionEnabled) return null

        val key = "$ayahIndex:$safeVisual:${kind.name}"
        if (activeCorrectionKey != null) return null

        val readWhole = settings.wholeAyahAfterConsecutiveErrors > 0 &&
            consecutiveIssues >= settings.wholeAyahAfterConsecutiveErrors
        activeCorrectionKey = key
        activeCorrectionGlobalIndex = gIdx
        return CorrectionRequest(
            kind = kind,
            ayahIndex = ayahIndex,
            localWordIndex = safeVisual,
            observed = observed,
            dedupeKey = key,
            readWholeAyah = readWhole,
            stopProcessingSegment = true,
        )
    }

    private fun clearAyahEvaluationsFrom(ayahIndex: Int, fromVisual: Int) {
        val ayah = ayahs.getOrNull(ayahIndex) ?: return
        for (w in fromVisual.coerceAtLeast(0) until ayah.words.size) {
            val g = ayahWordOffsets[ayahIndex] + w
            if (g in wordEvaluations.indices) {
                wordEvaluations[g] = WordEvaluation(ayah.words[w].text, null, WordStatus.UNCERTAIN)
                openErrorKinds.remove(g)
            }
        }
    }

    private fun hasOpenErrorAt(ayahIndex: Int, visualIndex: Int): Boolean {
        val g = globalWordIndex(ayahIndex, visualIndex) ?: return false
        return openErrorKinds.containsKey(g)
    }

    private fun onMatchProgress() {
        awaitingResume = false
        resetConsecutiveIssues()
    }

    private fun resetConsecutiveIssues() {
        consecutiveIssueAyah = -1
        consecutiveIssues = 0
    }

    private fun advanceAyahIfResolved(): Boolean {
        val ayah = ayahs.getOrNull(currentAyahIndex) ?: return false
        val startG = ayahWordOffsets[currentAyahIndex]
        val unresolved = (0 until ayah.words.size).firstOrNull { w ->
            wordEvaluations.getOrNull(startG + w)?.status != WordStatus.MATCHED
        }
        if (unresolved != null) {
            val refs = refsForAyah(currentAyahIndex)
            nextPhoneticIndex = if (refs.isEmpty() || ayah.words.isEmpty()) 0 else {
                ((unresolved.toLong() * refs.size.toLong()) / ayah.words.size.toLong()).toInt()
                    .coerceIn(0, max(0, refs.size - 1))
            }
            return false
        }
        if (currentAyahIndex + 1 < ayahs.size) {
            currentAyahIndex++
            nextPhoneticIndex = 0
            resetConsecutiveIssues()
            return true
        }
        return false
    }

    private fun isCurrentAyahLocked(): Boolean {
        val ayah = ayahs.getOrNull(currentAyahIndex) ?: return false
        val startG = ayahWordOffsets[currentAyahIndex]
        return (0 until ayah.words.size).any { w ->
            val st = wordEvaluations.getOrNull(startG + w)?.status
            st == WordStatus.MISSING || st == WordStatus.EXTRA_OR_UNEXPECTED
        }
    }

    private fun buildResult(
        correction: CorrectionRequest?,
        correctedErrors: List<CorrectedRecitationError>,
        transcriptChanged: Boolean,
        spokenOverride: String? = lastObservedWord,
        spokenGlobalOverride: Int = lastSpokenGlobalIndex,
    ): RecitationProgressResult {
        var matched = 0
        var uncertain = 0
        var missing = 0
        var unexpected = 0
        for (e in wordEvaluations) {
            when (e.status) {
                WordStatus.MATCHED -> matched++
                WordStatus.UNCERTAIN -> uncertain++
                WordStatus.MISSING -> missing++
                WordStatus.EXTRA_OR_UNEXPECTED -> unexpected++
            }
        }
        val ayah = ayahs.getOrNull(currentAyahIndex)
        val visualCount = ayah?.words?.size ?: 0
        val phoneticCount = if (currentAyahIndex in ayahs.indices) refsForAyah(currentAyahIndex).size else 0
        val currentVisual = if (visualCount <= 0) 0 else {
            TajweedPhonemeMatcher.mapPhoneticToVisual(nextPhoneticIndex, max(1, phoneticCount), visualCount)
        }
        val globalCursor = (ayahWordOffsets.getOrNull(currentAyahIndex) ?: 0) + currentVisual
        val evaluation = RecitationEvaluation(
            words = wordEvaluations.toList(),
            matched = matched,
            uncertain = uncertain,
            missing = missing,
            unexpected = unexpected,
        )
        return RecitationProgressResult(
            evaluation = evaluation,
            currentAyahIndex = currentAyahIndex,
            currentWordInAyah = currentVisual,
            currentGlobalWordIndex = globalCursor,
            spokenWord = spokenOverride,
            spokenGlobalWordIndex = spokenGlobalOverride,
            correction = correction,
            correctedErrors = correctedErrors,
            currentAyahLocked = isCurrentAyahLocked(),
            transcriptChanged = transcriptChanged,
        )
    }
}
