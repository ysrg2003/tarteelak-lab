package com.example.quranoffline

import com.example.quranoffline.data.feedback.FeedbackInput
import com.example.quranoffline.data.feedback.HeadMatrix
import com.example.quranoffline.data.feedback.LengtheningEntry
import com.example.quranoffline.data.feedback.TajweedFeedbackEngine
import com.example.quranoffline.data.feedback.TakeHeads
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.abs

/**
 * Official engine-vectors conformance test (`https://sdk.quranlab.ai/engine-vectors/index.json`).
 *
 * Validates [TajweedFeedbackEngine] against every case with heads (direct or via `heads_from`)
 * in `v4.0_747b7b4c.json` using the exact tolerances specified by Quran Lab:
 * - LLR: 0.001 nats
 * - Probability: 0.0001
 * - Ratio: 0.001
 * - Spans: exact (0 frames)
 * - Flags: exact at every preset
 */
class TajweedFeedbackEngineTest {
    private fun loadVectors(): JSONObject {
        val stream = checkNotNull(javaClass.classLoader?.getResourceAsStream("engine_vectors/v4.0_747b7b4c.json")) {
            "Missing test fixture engine_vectors/v4.0_747b7b4c.json"
        }
        return JSONObject(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }

    private fun decodeHead(obj: JSONObject): HeadMatrix {
        val frames = obj.getInt("frames")
        val classes = obj.getInt("classes")
        val raw = Base64.getDecoder().decode(obj.getString("float32le_base64"))
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val values = FloatArray(frames * classes) { bb.float }
        return HeadMatrix(frames, classes, values)
    }

    private fun decodeTakeHeads(headsObj: JSONObject): TakeHeads = TakeHeads(
        logProbs = decodeHead(headsObj.getJSONObject("log_probs")),
        inter1LogProbs = decodeHead(headsObj.getJSONObject("inter1_log_probs")),
        timingLogProbs = decodeHead(headsObj.getJSONObject("timing_log_probs")),
        attrQalqalah = decodeHead(headsObj.getJSONObject("attr_qalqalah")),
        gem = decodeHead(headsObj.getJSONObject("gem")),
    )

    private fun applyCalibrationChanges(baseJson: String, changes: JSONObject?): String {
        if (changes == null || changes.length() == 0) return baseJson
        val root = JSONObject(baseJson)
        val keys = changes.keys()
        while (keys.hasNext()) {
            val dotPath = keys.next()
            val value = changes.get(dotPath)
            val parts = dotPath.split(".")
            var node = root
            for (p in 0 until parts.size - 1) {
                val k = parts[p]
                if (!node.has(k) || node.isNull(k)) node.put(k, JSONObject())
                node = node.getJSONObject(k)
            }
            node.put(parts.last(), value)
        }
        return root.toString()
    }

    private fun JSONArray.toIntArray(): IntArray = IntArray(length()) { getInt(it) }

    @Test
    fun allCasesWithHeadsMatchOfficialVectors() {
        val doc = loadVectors()
        val baseCal = doc.getString("calibration")
        val tol = doc.getJSONObject("tolerance")
        val tolLlr = tol.getDouble("llr")
        val tolProb = tol.getDouble("probability")
        val tolRatio = tol.getDouble("ratio")

        val cases = doc.getJSONArray("cases")
        val headsById = HashMap<String, TakeHeads>()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            if (c.has("heads") && !c.isNull("heads")) {
                headsById[c.getString("id")] = decodeTakeHeads(c.getJSONObject("heads"))
            }
        }

        var checked = 0
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val id = c.getString("id")
            val heads = when {
                c.has("heads") && !c.isNull("heads") -> headsById[id]
                c.has("heads_from") && !c.isNull("heads_from") -> headsById[c.getString("heads_from")]
                else -> null
            } ?: continue

            val inp = c.getJSONObject("input")
            val lengtheningArr = inp.optJSONArray("lengthening") ?: JSONArray()
            val lengthening = List(lengtheningArr.length()) { k ->
                val o = lengtheningArr.getJSONObject(k)
                LengtheningEntry(
                    unit = o.getInt("unit"),
                    maddClass = o.getString("class"),
                    scoring = o.getJSONArray("scoring").toIntArray(),
                )
            }
            val gemArr = inp.optJSONArray("geminate") ?: JSONArray()
            val geminate = HashSet<Int>(gemArr.length()).also { set ->
                for (k in 0 until gemArr.length()) set.add(gemArr.getInt(k))
            }
            val optInArr = c.optJSONArray("opt_in") ?: JSONArray()
            val optIn = HashSet<String>(optInArr.length()).also { set ->
                for (k in 0 until optInArr.length()) set.add(optInArr.getString(k))
            }
            val calJson = applyCalibrationChanges(baseCal, c.optJSONObject("calibration_changes"))

            val res = TajweedFeedbackEngine.evaluate(
                FeedbackInput(
                    heads = heads,
                    calibrationJson = calJson,
                    context = c.getString("context"),
                    units = inp.getJSONArray("units").toIntArray(),
                    words = inp.getJSONArray("words").toIntArray(),
                    lengthening = lengthening,
                    geminate = geminate,
                    optIn = optIn,
                ),
            )

            // Path
            assertTrue("$id path", c.getJSONArray("path").toIntArray().contentEquals(res.path))
            assertTrue("$id path_word", c.getJSONArray("path_word").toIntArray().contentEquals(res.pathWord))

            // Spans (exact)
            val expSpans = c.getJSONArray("spans")
            assertEquals("$id spans count", expSpans.length(), res.spans.size)
            for (k in 0 until expSpans.length()) {
                val e = expSpans.getJSONArray(k).toIntArray()
                assertTrue("$id span[$k]", e.contentEquals(res.spans[k]))
            }

            // Sites
            val expSites = c.getJSONArray("sites")
            assertEquals("$id sites count", expSites.length(), res.sites.size)
            for (k in 0 until expSites.length()) {
                val es = expSites.getJSONObject(k)
                val rs = res.sites[k]
                assertEquals("$id site[$k].i", es.getInt("i"), rs.i)
                val ec = es.getJSONObject("classes")
                val keys = ec.keys()
                while (keys.hasNext()) {
                    val cls = keys.next()
                    val eEv = ec.getJSONObject(cls)
                    val rEv = checkNotNull(rs.classes[cls]) { "$id site[$k] missing class $cls" }
                    assertTrue("$id site[$k].$cls.alt", eEv.getJSONArray("alternative").toIntArray().contentEquals(rEv.alternative))
                    assertEquals("$id site[$k].$cls.llrA", eEv.getDouble("llr_log_probs"), rEv.llrLogProbs, tolLlr)
                    assertEquals("$id site[$k].$cls.llrB", eEv.getDouble("llr_inter1"), rEv.llrInter1, tolLlr)
                    assertEquals("$id site[$k].$cls.fused", eEv.getDouble("fused"), rEv.fused, tolLlr)
                }
                val ef = es.getJSONObject("flagged")
                val fKeys = ef.keys()
                while (fKeys.hasNext()) {
                    val preset = fKeys.next()
                    val efp = ef.getJSONObject(preset)
                    val rfp = checkNotNull(rs.flagged[preset])
                    val eSiteCls = if (efp.isNull("site_class")) null else efp.getString("site_class")
                    assertEquals("$id site[$k].flagged.$preset.site_class", eSiteCls, rfp.siteClass)
                }
            }

            // Madd
            val expMadd = c.getJSONObject("madd")
            if (expMadd.isNull("short_vowel_median_frames")) {
                assertEquals("$id madd median", null, res.madd.shortVowelMedianFrames)
            } else {
                assertEquals("$id madd median", expMadd.getDouble("short_vowel_median_frames"), res.madd.shortVowelMedianFrames!!, tolRatio)
            }
            val expMaddItems = expMadd.getJSONArray("items")
            assertEquals("$id madd items", expMaddItems.length(), res.madd.items.size)
            for (k in 0 until expMaddItems.length()) {
                val em = expMaddItems.getJSONObject(k)
                val rm = res.madd.items[k]
                assertEquals("$id madd[$k].i", em.getInt("i"), rm.i)
                assertEquals("$id madd[$k].class", em.getString("class"), rm.maddClass)
                assertEquals("$id madd[$k].aared", em.getBoolean("aared_at_stop"), rm.aaredAtStop)
                if (em.isNull("ratio")) {
                    assertEquals("$id madd[$k].ratio", null, rm.ratio)
                } else {
                    assertTrue("$id madd[$k].ratio", abs(em.getDouble("ratio") - rm.ratio!!) <= tolRatio)
                }
                val emf = em.getJSONObject("flagged")
                val mfKeys = emf.keys()
                while (mfKeys.hasNext()) {
                    val preset = mfKeys.next()
                    assertEquals("$id madd[$k].flagged.$preset", emf.getBoolean(preset), rm.flagged[preset])
                }
            }

            // Qalqalah
            val expQ = c.getJSONArray("qalqalah")
            assertEquals("$id qalqalah count", expQ.length(), res.qalqalah.size)
            for (k in 0 until expQ.length()) {
                val eq = expQ.getJSONObject(k)
                val rq = res.qalqalah[k]
                assertEquals("$id q[$k].i", eq.getInt("i"), rq.i)
                if (eq.isNull("p_burst")) {
                    assertEquals("$id q[$k].p_burst", null, rq.pBurst)
                } else {
                    assertEquals("$id q[$k].p_burst", eq.getDouble("p_burst"), rq.pBurst!!, tolProb)
                }
            }

            // Gemination
            val expG = c.getJSONArray("gemination")
            assertEquals("$id gem count", expG.length(), res.gemination.size)
            for (k in 0 until expG.length()) {
                val eg = expG.getJSONObject(k)
                val rg = res.gemination[k]
                assertEquals("$id g[$k].i", eg.getInt("i"), rg.i)
                if (eg.isNull("p_held")) {
                    assertEquals("$id g[$k].p_held", null, rg.pHeld)
                } else {
                    assertEquals("$id g[$k].p_held", eg.getDouble("p_held"), rg.pHeld!!, tolProb)
                }
            }

            checked++
        }
        assertTrue("Expected at least 29 cases with heads checked, got $checked", checked >= 29)
    }
}
