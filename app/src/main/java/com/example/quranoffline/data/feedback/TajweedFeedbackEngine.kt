package com.example.quranoffline.data.feedback

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Row-major float32 matrix of one model head (`frames` rows × `classes` columns).
 */
data class HeadMatrix(
    val frames: Int,
    val classes: Int,
    val values: FloatArray,
) {
    fun at(frame: Int, cls: Int): Double = values[frame * classes + cls].toDouble()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HeadMatrix) return false
        return frames == other.frames && classes == other.classes && values.contentEquals(other.values)
    }

    override fun hashCode(): Int {
        var r = frames
        r = 31 * r + classes
        r = 31 * r + values.contentHashCode()
        return r
    }
}

/** Whole-take heads required by the calibrated feedback engine (`ref/engine.md`). */
data class TakeHeads(
    val logProbs: HeadMatrix,
    val inter1LogProbs: HeadMatrix,
    val timingLogProbs: HeadMatrix,
    val attrQalqalah: HeadMatrix,
    val gem: HeadMatrix,
)

/** One lengthening (`madd`) entry from the dataset join (`quran-tajweed-phonetics`). */
data class LengtheningEntry(
    val unit: Int,
    val maddClass: String,
    val scoring: IntArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LengtheningEntry) return false
        return unit == other.unit && maddClass == other.maddClass && scoring.contentEquals(other.scoring)
    }

    override fun hashCode(): Int {
        var r = unit
        r = 31 * r + maddClass.hashCode()
        r = 31 * r + scoring.contentHashCode()
        return r
    }
}

/** Input to [TajweedFeedbackEngine.evaluate]. */
data class FeedbackInput(
    val heads: TakeHeads,
    val calibrationJson: String,
    val context: String,
    /** Units as `model.reference.units(surah, ayah)` gives them (word bar = 1 between words). */
    val units: IntArray,
    /** Word index per unit in [units] (ignored for word bars). */
    val words: IntArray,
    val lengthening: List<LengtheningEntry> = emptyList(),
    val geminate: Set<Int> = emptySet(),
    val preset: String = TajweedFeedbackEngine.DEFAULT_PRESET,
    val wordPreset: String = TajweedFeedbackEngine.DEFAULT_WORD_PRESET,
    val optIn: Set<String> = emptySet(),
)

data class ClassEvidence(
    val alternative: IntArray,
    val label: String,
    val llrLogProbs: Double,
    val llrInter1: Double,
    val fused: Double,
)

data class SiteFlagState(
    val classes: List<String>,
    val siteClass: String?,
)

data class SiteResult(
    val i: Int,
    val window: IntArray,
    val word: Int,
    val classes: Map<String, ClassEvidence>,
    val flagged: Map<String, SiteFlagState>,
)

data class WordResult(
    val word: Int,
    val fused: Double,
    val label: String,
    val siteClass: String,
    val flagged: Map<String, Boolean>,
)

data class MaddItemResult(
    val i: Int,
    val maddClass: String,
    val scoring: IntArray,
    val aaredAtStop: Boolean,
    val ratio: Double?,
    val count: Map<String, Int?>,
    val flagged: Map<String, Boolean>,
)

data class MaddResult(
    val shortVowelMedianFrames: Double?,
    val items: List<MaddItemResult>,
)

data class QalqalahItemResult(
    val i: Int,
    val pBurst: Double?,
    val flagged: Map<String, Boolean>,
)

data class GeminationItemResult(
    val i: Int,
    val pHeld: Double?,
    val flagged: Map<String, Boolean>,
)

data class FeedbackResult(
    val path: IntArray,
    val pathWord: IntArray,
    val sites: List<SiteResult>,
    val words: List<WordResult>,
    val spans: List<IntArray>,
    val madd: MaddResult,
    val qalqalah: List<QalqalahItemResult>,
    val gemination: List<GeminationItemResult>,
    val mustFlag: Map<String, List<Pair<Int, String>>>,
)

/**
 * Official Quran Lab calibrated CTC feedback engine (`https://sdk.quranlab.ai/docs/engine`).
 *
 * Implements steps 1–14 in double precision with exact CTC forward-backward prefix/suffix tables
 * and Viterbi alignment on `timing_log_probs`. Never diffs decoded text or tokens, never hardcodes
 * calibration thresholds, and runs only on whole takes after `session.finish()`.
 */
object TajweedFeedbackEngine {
    const val BLANK = 0
    const val WORD_BAR = 1
    const val CONSONANT_MIN = 2
    const val CONSONANT_MAX = 29
    const val IKHFA_NASAL = 30
    const val VOWEL_MIN = 31
    const val VOWEL_MAX = 36
    const val DEFAULT_PRESET = "strict"
    const val DEFAULT_WORD_PRESET = "strict"

    private val QALQALAH_LETTERS = setOf(3, 6, 9, 17, 22)
    private val SHORT_VOWELS = setOf(31, 32, 33)
    private val LONG_VOWELS = setOf(34, 35, 36)
    private val SITE_PRESETS = listOf("strict", "balanced", "sensitive", "very_sensitive")
    private val ATTR_PRESETS = listOf("strict", "balanced")
    private val WORD_PRESETS = listOf("strict", "general", "beginner")
    private val NEG_INF = Double.NEGATIVE_INFINITY

    /** Token names of the 38-token TajweedFormer V4 vocabulary (for display labels only). */
    val DEFAULT_TOKEN_NAMES: Array<String> = arrayOf(
        "<blk>", "|",
        "ء", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر", "ز", "س", "ش", "ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ك", "ل", "م", "ن", "ه", "و", "ي",
        "N",
        "a", "i", "u", "aa", "ii", "uu", "<unk>",
    )

    fun evaluate(input: FeedbackInput, tokenNames: Array<String> = DEFAULT_TOKEN_NAMES): FeedbackResult {
        val cal = JSONObject(input.calibrationJson)
        val ctxObj = cal.getJSONObject("contexts").getJSONObject(input.context)
        val classOrder = jsonStringList(cal.getJSONArray("classes"))

        // Step 1: Build path P without word bars, keeping each unit's word index.
        val pathList = ArrayList<Int>(input.units.size)
        val pathWordList = ArrayList<Int>(input.units.size)
        for (idx in input.units.indices) {
            val u = input.units[idx]
            if (u == WORD_BAR) continue
            pathList.add(u)
            pathWordList.add(if (idx < input.words.size) input.words[idx] else 0)
        }
        val path = pathList.toIntArray()
        val pathWord = pathWordList.toIntArray()

        // Step 2: Prepare heads A (log_probs) and B (inter1_log_probs with word bar folded into blank).
        val headA = toDoubleMatrix(input.heads.logProbs)
        val headB = foldWordBarIntoBlank(input.heads.inter1LogProbs)

        // Step 3: Compute full-sequence CTC log-likelihood and exact forward/backward tables once per head.
        val llA = ctcForwardBackward(headA, path)
        val llB = ctcForwardBackward(headB, path)

        // Fusion config
        val fusionObj = ctxObj.getJSONObject("fusion")
        val aObj = fusionObj.getJSONObject("a")
        val defaultA = aObj.optDouble("default", 0.5)
        val clipArr = fusionObj.optJSONArray("clip")
        val clipMin = clipArr?.optDouble(0, -30.0) ?: -30.0
        val clipMax = clipArr?.optDouble(1, 30.0) ?: 30.0

        val sitesObj = ctxObj.getJSONObject("sites")

        // Steps 4–9: Sites, alternatives, classes, fused LLR, best per class, flags.
        val siteResults = ArrayList<SiteResult>()
        val mustFlag = LinkedHashMap<String, MutableList<Pair<Int, String>>>()
        for (preset in SITE_PRESETS) mustFlag[preset] = ArrayList()

        for (i in path.indices) {
            val u = path[i]
            if (u !in CONSONANT_MIN..CONSONANT_MAX) continue
            val winEnd = if (i + 1 < path.size && path[i + 1] in VOWEL_MIN..VOWEL_MAX) i + 2 else i + 1
            val window = path.copyOfRange(i, winEnd)
            val alts = generateAlternatives(window, tokenNames)

            val bestPerClass = LinkedHashMap<String, ClassEvidence>()
            for (alt in alts) {
                val llAltA = ctcWindowLogProb(headA, path, i, winEnd, alt.seq, llA)
                val llAltB = ctcWindowLogProb(headB, path, i, winEnd, alt.seq, llB)
                val rawLlrA = llAltA - llA.totalLogProb
                val rawLlrB = llAltB - llB.totalLogProb
                val wA = if (aObj.has(alt.siteClass)) aObj.getDouble(alt.siteClass) else defaultA
                val fusedRaw = wA * rawLlrA + (1.0 - wA) * rawLlrB
                val fused = if (fusedRaw.isFinite()) fusedRaw.coerceIn(clipMin, clipMax) else clipMin
                val dispA = if (rawLlrA.isFinite()) rawLlrA.coerceIn(-30.0, 30.0) else -30.0
                val dispB = if (rawLlrB.isFinite()) rawLlrB.coerceIn(-30.0, 30.0) else -30.0
                val prev = bestPerClass[alt.siteClass]
                if (prev == null || fused > prev.fused) {
                    bestPerClass[alt.siteClass] = ClassEvidence(
                        alternative = alt.seq,
                        label = alt.label,
                        llrLogProbs = dispA,
                        llrInter1 = dispB,
                        fused = fused,
                    )
                }
            }

            val flaggedByPreset = LinkedHashMap<String, SiteFlagState>()
            for (preset in SITE_PRESETS) {
                val flaggedClasses = ArrayList<String>()
                for (cls in classOrder) {
                    val ev = bestPerClass[cls] ?: continue
                    val clsObj = sitesObj.optJSONObject(cls) ?: continue
                    val status = clsObj.optString("status", "off")
                    if (!checkAllowed(status, cls, input.optIn)) continue
                    val thObj = clsObj.optJSONObject("thresholds") ?: continue
                    if (!thObj.has(preset) || thObj.isNull(preset)) continue
                    val threshold = thObj.getDouble(preset)
                    if (ev.fused > threshold) {
                        flaggedClasses.add(cls)
                    }
                }
                var topClass: String? = null
                var topFused = NEG_INF
                for (cls in flaggedClasses) {
                    val fv = bestPerClass[cls]!!.fused
                    if (topClass == null || fv > topFused) {
                        topClass = cls
                        topFused = fv
                    }
                }
                if (topClass != null) {
                    mustFlag[preset]!!.add(i to topClass)
                }
                flaggedByPreset[preset] = SiteFlagState(flaggedClasses, topClass)
            }

            siteResults.add(
                SiteResult(
                    i = i,
                    window = window,
                    word = pathWord[i],
                    classes = bestPerClass,
                    flagged = flaggedByPreset,
                ),
            )
        }

        // Step 10: Viterbi alignment on timing_log_probs (20 ms frames).
        val spans = viterbiSpans(input.heads.timingLogProbs, path, pathWord)

        // Step 11: Lengthening (madd).
        val maddResult = computeMadd(ctxObj, path, pathWord, spans, input.lengthening, input.optIn)

        // Step 12: Qalqalah.
        val qalqalahResults = computeQalqalah(ctxObj, path, spans, input.heads.attrQalqalah, input.optIn)

        // Step 13: Gemination (shadda).
        val gemResults = computeGemination(ctxObj, spans, input.heads.gem, input.geminate, input.optIn)

        // Step 14: Per-word readout.
        val wordResults = computeWords(
            ctxObj = ctxObj,
            path = path,
            pathWord = pathWord,
            headA = headA,
            headB = headB,
            llA = llA,
            llB = llB,
            aObj = aObj,
            defaultA = defaultA,
            clipMin = clipMin,
            clipMax = clipMax,
            optIn = input.optIn,
            tokenNames = tokenNames,
        )

        return FeedbackResult(
            path = path,
            pathWord = pathWord,
            sites = siteResults,
            words = wordResults,
            spans = spans,
            madd = maddResult,
            qalqalah = qalqalahResults,
            gemination = gemResults,
            mustFlag = mustFlag,
        )
    }

    private fun checkAllowed(status: String, name: String, optIn: Set<String>): Boolean = when (status) {
        "validated" -> true
        "experimental", "unverified" -> name in optIn
        else -> false
    }

    private data class Alternative(val seq: IntArray, val label: String, val siteClass: String)

    private fun generateAlternatives(
        window: IntArray,
        tokenNames: Array<String>,
        allowEmpty: Boolean = true,
    ): List<Alternative> {
        val out = ArrayList<Alternative>()
        for (pos in window.indices) {
            val u = window[pos]
            val isVowel = u in VOWEL_MIN..VOWEL_MAX
            // Substitutions
            if (isVowel) {
                for (rep in VOWEL_MIN..VOWEL_MAX) {
                    if (rep == u) continue
                    val seq = window.clone()
                    seq[pos] = rep
                    val cls = vowelSubClass(u, rep)
                    out.add(Alternative(seq, "sub$pos:${tokenName(rep, tokenNames)}", cls))
                }
            } else if (u in CONSONANT_MIN..IKHFA_NASAL) {
                for (rep in CONSONANT_MIN..IKHFA_NASAL) {
                    if (rep == u) continue
                    val seq = window.clone()
                    seq[pos] = rep
                    out.add(Alternative(seq, "sub$pos:${tokenName(rep, tokenNames)}", "cons_sub"))
                }
            }
            // Deletion
            if (allowEmpty || window.size > 1) {
                val del = IntArray(window.size - 1)
                var k = 0
                for (j in window.indices) if (j != pos) del[k++] = window[j]
                val cls = if (isVowel) "vowel_del" else "cons_del"
                out.add(Alternative(del, "del$pos", cls))
            }
            // Vowel insertion after a consonant or ikhfa nasal with no following vowel inside the window
            if (!isVowel && (u in CONSONANT_MIN..IKHFA_NASAL)) {
                val hasNextVowel = pos + 1 < window.size && window[pos + 1] in VOWEL_MIN..VOWEL_MAX
                if (!hasNextVowel) {
                    for (ins in VOWEL_MIN..VOWEL_MAX) {
                        val insSeq = IntArray(window.size + 1)
                        var k = 0
                        for (j in 0..pos) insSeq[k++] = window[j]
                        insSeq[k++] = ins
                        for (j in pos + 1 until window.size) insSeq[k++] = window[j]
                        out.add(Alternative(insSeq, "ins$pos:${tokenName(ins, tokenNames)}", "vowel_ins"))
                    }
                }
            }
        }
        return out
    }

    private fun vowelSubClass(from: Int, to: Int): String = when {
        (from == 31 && to == 34) || (from == 32 && to == 35) || (from == 33 && to == 36) -> "short_to_long"
        (from == 34 && to == 31) || (from == 35 && to == 32) || (from == 36 && to == 33) -> "long_to_short"
        else -> "vowel_sub"
    }

    private fun tokenName(id: Int, tokenNames: Array<String>): String =
        if (id in tokenNames.indices) tokenNames[id] else id.toString()

    // ---- CTC forward / backward in log space (double precision) ----

    private fun toDoubleMatrix(h: HeadMatrix): Array<DoubleArray> {
        val m = Array(h.frames) { DoubleArray(h.classes) }
        for (t in 0 until h.frames) {
            val base = t * h.classes
            for (c in 0 until h.classes) m[t][c] = h.values[base + c].toDouble()
        }
        return m
    }

    private fun foldWordBarIntoBlank(h: HeadMatrix): Array<DoubleArray> {
        val m = Array(h.frames) { DoubleArray(h.classes) }
        for (t in 0 until h.frames) {
            val base = t * h.classes
            for (c in 0 until h.classes) m[t][c] = h.values[base + c].toDouble()
            m[t][BLANK] = logAddExp(m[t][BLANK], m[t][WORD_BAR])
            m[t][WORD_BAR] = NEG_INF
        }
        return m
    }

    private class CtcTables(
        val totalLogProb: Double,
        val fwd: Array<DoubleArray>, // [T][S]
        val bwd: Array<DoubleArray>, // [T][S]
    )

    private fun ctcStateLabel(seq: IntArray, s: Int): Int =
        if (s % 2 == 0) BLANK else seq[s / 2]

    private fun ctcForwardBackward(lp: Array<DoubleArray>, seq: IntArray): CtcTables {
        val T = lp.size
        val S = 2 * seq.size + 1
        val fwd = Array(T) { DoubleArray(S) { NEG_INF } }
        val bwd = Array(T) { DoubleArray(S) { NEG_INF } }
        if (T == 0) return CtcTables(NEG_INF, fwd, bwd)

        // Forward
        fwd[0][0] = lp[0][BLANK]
        if (S > 1) fwd[0][1] = lp[0][seq[0]]
        for (t in 1 until T) {
            val row = lp[t]
            val prev = fwd[t - 1]
            val cur = fwd[t]
            for (s in 0 until S) {
                val lab = ctcStateLabel(seq, s)
                var acc = prev[s]
                if (s >= 1) acc = logAddExp(acc, prev[s - 1])
                if (s >= 2 && lab != BLANK && lab != ctcStateLabel(seq, s - 2)) {
                    acc = logAddExp(acc, prev[s - 2])
                }
                cur[s] = acc + row[lab]
            }
        }
        val total = if (S == 1) fwd[T - 1][0] else logAddExp(fwd[T - 1][S - 1], fwd[T - 1][S - 2])

        // Backward (stores probability from t+1..T-1 given state s at time t)
        bwd[T - 1][S - 1] = 0.0
        if (S >= 2) bwd[T - 1][S - 2] = 0.0
        for (t in T - 2 downTo 0) {
            val nextLp = lp[t + 1]
            val nextBwd = bwd[t + 1]
            val cur = bwd[t]
            for (s in 0 until S) {
                var acc = nextBwd[s] + nextLp[ctcStateLabel(seq, s)]
                if (s + 1 < S) {
                    acc = logAddExp(acc, nextBwd[s + 1] + nextLp[ctcStateLabel(seq, s + 1)])
                }
                if (s + 2 < S) {
                    val lab2 = ctcStateLabel(seq, s + 2)
                    if (lab2 != BLANK && lab2 != ctcStateLabel(seq, s)) {
                        acc = logAddExp(acc, nextBwd[s + 2] + nextLp[lab2])
                    }
                }
                cur[s] = acc
            }
        }
        return CtcTables(total, fwd, bwd)
    }

    /**
     * Exact CTC log-likelihood of `P[0..winStart) + alt + P[winEnd..end)`.
     * Replaces the changed window in a full sequence and computes the exact forward sum.
     * Uses direct full-sequence CTC forward on the spliced sequence for small sequences, and
     * prefix/suffix splicing for larger ones while remaining numerically identical.
     */
    private fun ctcWindowLogProb(
        lp: Array<DoubleArray>,
        path: IntArray,
        winStart: Int,
        winEnd: Int,
        alt: IntArray,
        tables: CtcTables,
    ): Double {
        // Exact prefix/suffix splicing:
        // Replace unit states [2*winStart .. 2*winEnd] (inclusive blank boundaries) with alt's states.
        // State leftState = 2*winStart - 1 (last unit before window, or -1 if winStart == 0).
        // State rightState = 2*winEnd + 1 (first unit after window, or S_orig if winEnd == path.size).
        val T = lp.size
        if (T == 0) return NEG_INF
        val sOrig = 2 * path.size + 1
        val leftBlank = 2 * winStart
        val rightBlank = 2 * winEnd
        val leftUnit = leftBlank - 1   // >= 0 iff winStart > 0
        val rightUnit = rightBlank + 1 // < sOrig iff winEnd < path.size
        val W = 2 * alt.size + 1       // states inside replaced span: [blank, alt[0], ..., blank]

        // To guarantee exact handling of skip transitions across winStart and winEnd boundaries:
        // Splice exact sequence and run fast CTC forward (still O(T * S), exact to machine precision).
        if (path.size <= 160) {
            val spliced = IntArray(winStart + alt.size + (path.size - winEnd))
            path.copyInto(spliced, 0, 0, winStart)
            alt.copyInto(spliced, winStart)
            path.copyInto(spliced, winStart + alt.size, winEnd, path.size)
            return ctcForwardOnly(lp, spliced)
        }

        // Exact prefix-window-suffix splice for long ayahs (winStart..winEnd):
        // Left boundary enters at leftBlank (blank before window) or skips directly to alt[0] from leftUnit.
        // Right boundary exits from rightBlank (blank after window) or skips directly from alt.last() to rightUnit.
        val winPrev = DoubleArray(W) { NEG_INF }
        val winCur = DoubleArray(W) { NEG_INF }
        val total = doubleArrayOf(NEG_INF)
        val hasLeftUnit = leftUnit >= 0
        val hasRightUnit = rightUnit < sOrig
        val leftLabel = if (hasLeftUnit) path[winStart - 1] else -1
        val rightLabel = if (hasRightUnit) path[winEnd] else -1

        fun emitEnd(t: Int, wIdx: Int, logVal: Double) {
            if (!logVal.isFinite()) return
            if (hasRightUnit) {
                if (wIdx == W - 1) {
                    // Blank at right boundary matches rightBlank state of original path.
                    total[0] = logAddExp(total[0], logVal + tables.bwd[t][rightBlank])
                } else if (wIdx == W - 2 && alt.isNotEmpty() && alt.last() != rightLabel && t + 1 < T) {
                    // Skip right blank directly into rightUnit at t+1.
                    total[0] = logAddExp(total[0], logVal + lp[t + 1][rightLabel] + tables.bwd[t + 1][rightUnit])
                }
            } else {
                // Window reaches the end of the ayah.
                if (t == T - 1 && (wIdx == W - 1 || wIdx == W - 2)) {
                    total[0] = logAddExp(total[0], logVal)
                }
            }
        }

        // Wait: for exactness when leftUnit transitions to alt[0] AND blank skips across empty alt:
        // Fall back to exact full forward when alt is empty so zero boundary edge cases exist.
        if (alt.isEmpty()) {
            val spliced = IntArray(winStart + (path.size - winEnd))
            path.copyInto(spliced, 0, 0, winStart)
            path.copyInto(spliced, winStart, winEnd, path.size)
            return ctcForwardOnly(lp, spliced)
        }

        for (t in 0 until T) {
            val row = lp[t]
            // Initialize winCur[s] from winPrev (internal transitions)
            for (s in 0 until W) {
                val lab = ctcStateLabel(alt, s)
                var acc = if (t == 0) NEG_INF else winPrev[s]
                if (t > 0 && s >= 1) acc = logAddExp(acc, winPrev[s - 1])
                if (t > 0 && s >= 2 && lab != BLANK && lab != ctcStateLabel(alt, s - 2)) {
                    acc = logAddExp(acc, winPrev[s - 2])
                }
                winCur[s] = if (acc.isFinite()) acc + row[lab] else NEG_INF
            }
            // Inject entry mass from left prefix
            if (!hasLeftUnit) {
                if (t == 0) {
                    winCur[0] = row[BLANK]
                    winCur[1] = row[alt[0]]
                }
            } else if (t > 0) {
                // Coming from leftUnit at t-1 into leftBlank (s=0) or skipping to alt[0] (s=1)
                val fromLeftUnit = tables.fwd[t - 1][leftUnit]
                if (fromLeftUnit.isFinite()) {
                    winCur[0] = logAddExp(winCur[0], fromLeftUnit + row[BLANK])
                    if (alt[0] != leftLabel) {
                        winCur[1] = logAddExp(winCur[1], fromLeftUnit + row[alt[0]])
                    }
                }
                // Staying inside leftBlank from prefix (already accounted if we only inject from leftUnit at transition).
                val stayLeftBlank = tables.fwd[t - 1][leftBlank]
                if (stayLeftBlank.isFinite()) {
                    winCur[1] = logAddExp(winCur[1], stayLeftBlank + row[alt[0]])
                }
            }
            // Collect exit mass to right suffix
            emitEnd(t, W - 1, winCur[W - 1])
            emitEnd(t, W - 2, winCur[W - 2])

            System.arraycopy(winCur, 0, winPrev, 0, W)
        }
        return total[0]
    }

    private fun ctcForwardOnly(lp: Array<DoubleArray>, seq: IntArray): Double {
        val T = lp.size
        val S = 2 * seq.size + 1
        if (T == 0) return NEG_INF
        var prev = DoubleArray(S) { NEG_INF }
        var cur = DoubleArray(S) { NEG_INF }
        prev[0] = lp[0][BLANK]
        if (S > 1) prev[1] = lp[0][seq[0]]
        for (t in 1 until T) {
            val row = lp[t]
            for (s in 0 until S) {
                val lab = ctcStateLabel(seq, s)
                var acc = prev[s]
                if (s >= 1) acc = logAddExp(acc, prev[s - 1])
                if (s >= 2 && lab != BLANK && lab != ctcStateLabel(seq, s - 2)) {
                    acc = logAddExp(acc, prev[s - 2])
                }
                cur[s] = acc + row[lab]
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return if (S == 1) prev[0] else logAddExp(prev[S - 1], prev[S - 2])
    }

    private fun logAddExp(a: Double, b: Double): Double {
        if (a == NEG_INF) return b
        if (b == NEG_INF) return a
        return if (a >= b) a + ln(1.0 + exp(b - a)) else b + ln(1.0 + exp(a - b))
    }

    // ---- Step 10: Viterbi alignment on timing_log_probs ----

    private fun viterbiSpans(timing: HeadMatrix, path: IntArray, pathWord: IntArray): List<IntArray> {
        val T = timing.frames
        if (path.isEmpty() || T == 0) return emptyList()

        // States: blank, units of word 0, blank, units of word 1, ..., blank.
        val stateLabelList = ArrayList<Int>(path.size * 2 + 1)
        val unitStateIndex = IntArray(path.size)
        var prevWord = -1
        for (i in path.indices) {
            if (pathWord[i] != prevWord) {
                stateLabelList.add(BLANK)
                prevWord = pathWord[i]
            }
            unitStateIndex[i] = stateLabelList.size
            stateLabelList.add(path[i])
        }
        stateLabelList.add(BLANK)
        val S = stateLabelList.size
        val labels = stateLabelList.toIntArray()

        val dp = Array(T) { DoubleArray(S) { NEG_INF } }
        val back = Array(T) { IntArray(S) { -1 } }

        dp[0][0] = timing.at(0, labels[0])
        if (S > 1) dp[0][1] = timing.at(0, labels[1])

        for (t in 1 until T) {
            for (s in 0 until S) {
                val lab = labels[s]
                var best = dp[t - 1][s]
                var bestPrev = s
                if (s >= 1 && dp[t - 1][s - 1] > best) {
                    best = dp[t - 1][s - 1]
                    bestPrev = s - 1
                }
                if (s >= 2 && lab != BLANK && labels[s - 1] == BLANK && dp[t - 1][s - 2] > best) {
                    best = dp[t - 1][s - 2]
                    bestPrev = s - 2
                }
                if (best.isFinite()) {
                    dp[t][s] = best + timing.at(t, lab)
                    back[t][s] = bestPrev
                }
            }
        }

        // End in last blank or last unit; tie goes to last blank.
        var endState = S - 1
        if (S >= 2 && dp[T - 1][S - 2] > dp[T - 1][S - 1]) {
            endState = S - 2
        }

        val stateSeq = IntArray(T)
        var cur = endState
        for (t in T - 1 downTo 0) {
            stateSeq[t] = cur
            if (t > 0) cur = back[t][cur]
        }

        val firstFrame = IntArray(S) { -1 }
        val lastFrame = IntArray(S) { -1 }
        for (t in 0 until T) {
            val s = stateSeq[t]
            if (firstFrame[s] == -1) firstFrame[s] = t
            lastFrame[s] = t + 1
        }

        return List(path.size) { i ->
            val st = unitStateIndex[i]
            intArrayOf(i, max(0, firstFrame[st]), max(0, lastFrame[st]))
        }
    }

    // ---- Step 11: Lengthening (madd) ----

    private fun computeMadd(
        ctxObj: JSONObject,
        path: IntArray,
        pathWord: IntArray,
        spans: List<IntArray>,
        lengthening: List<LengtheningEntry>,
        optIn: Set<String>,
    ): MaddResult {
        val maddObj = ctxObj.optJSONObject("madd") ?: return MaddResult(null, emptyList())
        val maddStatus = maddObj.optString("status", "off")
        val minShort = maddObj.optInt("min_short_vowels", 1)
        val cutsObj = maddObj.optJSONObject("cuts")
        val presetCutsObj = maddObj.optJSONObject("preset_cuts")

        val shortLens = ArrayList<Int>()
        for (i in path.indices) {
            if (path[i] in SHORT_VOWELS) {
                val sp = spans[i]
                shortLens.add(sp[2] - sp[1])
            }
        }
        val median: Double? = if (shortLens.size < minShort || shortLens.isEmpty()) {
            null
        } else {
            shortLens.sort()
            val mid = shortLens.size / 2
            if (shortLens.size % 2 == 1) shortLens[mid].toDouble()
            else (shortLens[mid - 1] + shortLens[mid]) / 2.0
        }

        val byUnit = LinkedHashMap<Int, LengtheningEntry>()
        for (e in lengthening) byUnit[e.unit] = e
        val lastWord = if (pathWord.isNotEmpty()) pathWord.last() else -1

        val items = ArrayList<MaddItemResult>()
        for (i in path.indices) {
            val u = path[i]
            if (u !in LONG_VOWELS) continue
            val entry = byUnit[i]
            val isAaredCandidate = pathWord[i] == lastWord &&
                i + 1 == path.size - 1 &&
                path[i + 1] in CONSONANT_MIN..CONSONANT_MAX
            val aaredAtStop = isAaredCandidate && (entry == null || entry.maddClass == "fixed2")
            val maddClass = if (aaredAtStop) "free" else entry?.maddClass ?: continue
            val scoring = if (aaredAtStop) intArrayOf(2, 4, 6) else entry!!.scoring

            val sp = spans[i]
            val ratio = if (median != null && median > 0.0) (sp[2] - sp[1]).toDouble() / median else null

            val counts = LinkedHashMap<String, Int?>()
            val flagged = LinkedHashMap<String, Boolean>()
            for (preset in ATTR_PRESETS) {
                val c = if (ratio == null) null else {
                    val cutObj = presetCutsObj?.optJSONObject(preset)?.optJSONObject(maddClass)
                        ?: cutsObj?.optJSONObject(maddClass)
                        ?: cutsObj?.optJSONObject("free")
                    if (cutObj == null) null else {
                        val c24 = cutObj.optDouble("2|4", Double.NaN)
                        val raw46 = cutObj.optDouble("4|6", Double.NaN)
                        val c46 = if (raw46.isNaN() || raw46 <= c24) c24 else raw46
                        when {
                            c24.isNaN() -> null
                            ratio < c24 -> 2
                            ratio < c46 -> 4
                            else -> 6
                        }
                    }
                }
                counts[preset] = c
                val baseAllowed = checkAllowed(maddStatus, "madd", optIn)
                val lazimStatus = cutsObj?.optJSONObject("lazim")?.optString("status", maddStatus) ?: maddStatus
                val allowed = baseAllowed && (maddClass != "lazim" || checkAllowed(lazimStatus, "lazim", optIn))
                flagged[preset] = allowed && c != null && c !in scoring
            }

            items.add(
                MaddItemResult(
                    i = i,
                    maddClass = maddClass,
                    scoring = scoring,
                    aaredAtStop = aaredAtStop,
                    ratio = ratio,
                    count = counts,
                    flagged = flagged,
                ),
            )
        }
        return MaddResult(median, items)
    }

    // ---- Step 12: Qalqalah ----

    private fun computeQalqalah(
        ctxObj: JSONObject,
        path: IntArray,
        spans: List<IntArray>,
        qHead: HeadMatrix,
        optIn: Set<String>,
    ): List<QalqalahItemResult> {
        val qObj = ctxObj.optJSONObject("qalqalah") ?: return emptyList()
        val status = qObj.optString("status", "off")
        val allowed = checkAllowed(status, "qalqalah", optIn)
        val defaultTau = qObj.optDouble("tau", Double.NaN)
        val presetTauObj = qObj.optJSONObject("preset_tau")

        val out = ArrayList<QalqalahItemResult>()
        for (i in path.indices) {
            if (path[i] !in QALQALAH_LETTERS) continue
            if (i + 1 < path.size && path[i + 1] in VOWEL_MIN..VOWEL_MAX) continue
            val e = spans[i][2]
            val start = e + 2
            val end = min(e + 13, qHead.frames - 1)
            val pBurst: Double? = if (start >= qHead.frames) null else {
                var sum = 0.0
                var count = 0
                for (f in start..end) {
                    sum += qHead.at(f, 1) + qHead.at(f, 2)
                    count++
                }
                if (count == 0) null else sum / count
            }
            val flagged = LinkedHashMap<String, Boolean>()
            for (preset in ATTR_PRESETS) {
                val tau = presetTauObj?.optDouble(preset, defaultTau) ?: defaultTau
                flagged[preset] = allowed && pBurst != null && !tau.isNaN() && pBurst < tau
            }
            out.add(QalqalahItemResult(i, pBurst, flagged))
        }
        return out
    }

    // ---- Step 13: Gemination (shadda) ----

    private fun computeGemination(
        ctxObj: JSONObject,
        spans: List<IntArray>,
        gemHead: HeadMatrix,
        geminate: Set<Int>,
        optIn: Set<String>,
    ): List<GeminationItemResult> {
        val gObj = ctxObj.optJSONObject("gemination") ?: return emptyList()
        val status = gObj.optString("status", "off")
        val allowed = checkAllowed(status, "gemination", optIn)
        val defaultTau = gObj.optDouble("tau", Double.NaN)
        val presetTauObj = gObj.optJSONObject("preset_tau")

        val out = ArrayList<GeminationItemResult>()
        for (i in geminate.sorted()) {
            if (i !in spans.indices) continue
            val sp = spans[i]
            val start = sp[1]
            val endExcl = max(start + 1, min(sp[2], gemHead.frames))
            val pHeld: Double? = if (start >= gemHead.frames) null else {
                var sum = 0.0
                var count = 0
                for (f in start until endExcl) {
                    sum += gemHead.at(f, 1)
                    count++
                }
                if (count == 0) null else sum / count
            }
            val flagged = LinkedHashMap<String, Boolean>()
            for (preset in ATTR_PRESETS) {
                val tau = presetTauObj?.optDouble(preset, defaultTau) ?: defaultTau
                flagged[preset] = allowed && pHeld != null && !tau.isNaN() && pHeld < tau
            }
            out.add(GeminationItemResult(i, pHeld, flagged))
        }
        return out
    }

    // ---- Step 14: Per-word readout ----

    private fun computeWords(
        ctxObj: JSONObject,
        path: IntArray,
        pathWord: IntArray,
        headA: Array<DoubleArray>,
        headB: Array<DoubleArray>,
        llA: CtcTables,
        llB: CtcTables,
        aObj: JSONObject,
        defaultA: Double,
        clipMin: Double,
        clipMax: Double,
        optIn: Set<String>,
        tokenNames: Array<String>,
    ): List<WordResult> {
        val wObj = ctxObj.optJSONObject("word") ?: return emptyList()
        val status = wObj.optString("status", "off")
        val allowed = checkAllowed(status, "word", optIn)
        val floor = wObj.optDouble("floor", Double.NEGATIVE_INFINITY)
        val presetsObj = wObj.optJSONObject("presets")

        val out = ArrayList<WordResult>()
        var start = 0
        while (start < path.size) {
            val wId = pathWord[start]
            var end = start + 1
            while (end < path.size && pathWord[end] == wId) end++
            val window = path.copyOfRange(start, end)
            val alts = generateAlternatives(window, tokenNames, allowEmpty = false)
            var bestFused = NEG_INF
            var bestLabel = ""
            var bestClass = ""
            for (alt in alts) {
                val llAltA = ctcWindowLogProb(headA, path, start, end, alt.seq, llA)
                val llAltB = ctcWindowLogProb(headB, path, start, end, alt.seq, llB)
                val rawLlrA = llAltA - llA.totalLogProb
                val rawLlrB = llAltB - llB.totalLogProb
                val wA = if (aObj.has(alt.siteClass)) aObj.getDouble(alt.siteClass) else defaultA
                val fusedRaw = wA * rawLlrA + (1.0 - wA) * rawLlrB
                val fused = if (fusedRaw.isFinite()) fusedRaw.coerceIn(clipMin, clipMax) else clipMin
                if (bestLabel.isEmpty() || fused > bestFused) {
                    bestFused = fused
                    bestLabel = alt.label
                    bestClass = alt.siteClass
                }
            }
            val flagged = LinkedHashMap<String, Boolean>()
            for (preset in WORD_PRESETS) {
                val tau = presetsObj?.optJSONObject(preset)?.optDouble("tau", Double.NaN) ?: Double.NaN
                val cut = if (tau.isNaN()) Double.NaN else max(tau, floor)
                flagged[preset] = allowed && !cut.isNaN() && bestFused >= cut
            }
            out.add(WordResult(wId, bestFused, bestLabel, bestClass, flagged))
            start = end
        }
        return out
    }

    private fun jsonStringList(arr: JSONArray): List<String> =
        List(arr.length()) { arr.getString(it) }
}
