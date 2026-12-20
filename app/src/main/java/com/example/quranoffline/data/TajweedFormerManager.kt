package com.example.quranoffline.data

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedHeads
import ai.quranlab.tajweedformer.TajweedModel
import android.content.Context
import android.util.Log
import com.example.quranoffline.BuildConfig
import com.example.quranoffline.data.feedback.FeedbackInput
import com.example.quranoffline.data.feedback.FeedbackResult
import com.example.quranoffline.data.feedback.HeadMatrix
import com.example.quranoffline.data.feedback.TajweedFeedbackEngine
import com.example.quranoffline.data.feedback.TakeHeads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Process-wide owner of the single [TajweedClient] and [TajweedModel] for Quran Lab's TajweedFormer V4.
 *
 * Key rules enforced by the SDK (`ai.quranlab:tajweedformer:4.1.2`):
 * - Only ONE [TajweedClient] may exist per process.
 * - The model (~55.5 MB encrypted, 68.4 MB on disk) is downloaded and verified by the SDK on first use,
 *   then runs offline on the device under a signed lease bound to the install's Keystore key.
 * - `BuildConfig.QURANLAB_KEY` is read from `QURANLAB_KEY` env var or git-ignored `local.properties`.
 * - Judgement uses ONLY [TajweedFeedbackEngine] with `model.calibration` after the take ends.
 */
object TajweedFormerManager {
    /** The five heads required by the documented feedback engine (`ref/engine.md`). */
    val ENGINE_HEADS: List<String> = listOf(
        "log_probs",
        "inter1_log_probs",
        "timing_log_probs",
        "attr_qalqalah",
        "gem",
    )

    sealed interface ModelState {
        data object Idle : ModelState
        data object NoKey : ModelState
        data class Downloading(val doneBytes: Long, val totalBytes: Long) : ModelState
        data object Opening : ModelState
        data class Ready(val version: String, val build: String, val backendName: String) : ModelState
        data class NeedsConnection(val needs: String?) : ModelState
        data class Error(val code: String, val message: String, val fix: String) : ModelState
    }

    private val mutex = Mutex()
    @Volatile private var clientInstance: TajweedClient? = null
    @Volatile private var modelInstance: TajweedModel? = null

    private val _state = MutableStateFlow<ModelState>(
        if (hasKey) ModelState.Idle else ModelState.NoKey,
    )
    val state: StateFlow<ModelState> = _state.asStateFlow()

    val hasKey: Boolean
        get() = BuildConfig.QURANLAB_KEY.isNotBlank()

    /** Returns the process-wide [TajweedClient], or null when `QURANLAB_KEY` is not configured. */
    fun clientOrNull(context: Context): TajweedClient? {
        if (!hasKey) return null
        clientInstance?.let { return it }
        return synchronized(this) {
            clientInstance ?: runCatching {
                TajweedClient.current ?: TajweedClient(context.applicationContext, BuildConfig.QURANLAB_KEY)
            }.getOrNull()?.also { clientInstance = it }
        }
    }

    fun currentModel(): TajweedModel? = modelInstance

    /** Pre-downloads and verifies the model (~55.5 MB) without starting a recitation take. */
    suspend fun prefetch(context: Context): Result<TajweedModel> = ensureModel(context)

    /** Downloads (on first run), verifies, and opens the active [TajweedModel]. */
    suspend fun ensureModel(context: Context): Result<TajweedModel> = mutex.withLock {
        val key = BuildConfig.QURANLAB_KEY
        if (key.isBlank()) {
            _state.value = ModelState.NoKey
            return@withLock Result.failure(IllegalStateException("QURANLAB_KEY is not configured"))
        }
        modelInstance?.let { existing ->
            _state.value = ModelState.Ready(existing.version, existing.build, existing.backend.name)
            return@withLock Result.success(existing)
        }
        return@withLock withContext(Dispatchers.IO) {
            try {
                val client = clientOrNull(context)
                    ?: throw IllegalStateException("تعذر تهيئة عميل Quran Lab.")
                _state.value = ModelState.Downloading(0L, 0L)
                client.prefetch { done, total ->
                    _state.value = ModelState.Downloading(done, total)
                }
                _state.value = ModelState.Opening
                val model = client.model()
                modelInstance = model
                _state.value = ModelState.Ready(model.version, model.build, model.backend.name)
                Result.success(model)
            } catch (e: CancellationException) {
                throw e
            } catch (e: TajweedError) {
                val needs = e.errorCause?.needs
                if (e.code == "needs_connection") {
                    _state.value = ModelState.NeedsConnection(needs)
                } else {
                    _state.value = ModelState.Error(
                        code = e.code,
                        message = describeErrorArabic(e.code, needs, e.message, e.fix),
                        fix = e.fix,
                    )
                }
                Result.failure(e)
            } catch (t: Throwable) {
                _state.value = ModelState.Error(
                    code = "unexpected",
                    message = "تعذر تجهيز نموذج التسميع الأوفلاين: ${t.message ?: "خطأ غير معروف"}",
                    fix = "",
                )
                Result.failure(t)
            }
        }
    }

    /**
     * Evaluates a finished whole take using the official calibrated CTC feedback engine (`ref/engine.md`).
     *
     * Returns `null` when `model.calibration` or `model.reference` is unavailable (shows what was heard
     * and flags nothing, per SKILL.md). Never runs on live chunks.
     */
    suspend fun evaluateTake(
        model: TajweedModel,
        heads: TajweedHeads,
        surah: Int,
        ayah: Int,
        contextName: String? = null,
        preset: String = TajweedFeedbackEngine.DEFAULT_PRESET,
    ): FeedbackResult? = withContext(Dispatchers.Default) {
        val calibration = model.calibration ?: return@withContext null
        val reference = model.reference ?: return@withContext null
        if (surah !in 1..114 || ayah <= 0) return@withContext null

        val logProbs = heads["log_probs"] ?: return@withContext null
        val inter1 = heads["inter1_log_probs"] ?: return@withContext null
        val timing = heads["timing_log_probs"] ?: return@withContext null
        val qalqalah = heads["attr_qalqalah"] ?: return@withContext null
        val gem = heads["gem"] ?: return@withContext null

        if (!reference.isDownloaded) {
            runCatching { reference.fetch() }
        }
        val refWords = runCatching { reference.words(surah, ayah) }.getOrNull().orEmpty()
        if (refWords.isEmpty()) return@withContext null

        val unitList = ArrayList<Int>()
        val wordList = ArrayList<Int>()
        refWords.forEachIndexed { idx, w ->
            if (idx > 0) {
                unitList.add(model.tokens.wordBar)
                wordList.add(w.index)
            }
            for (u in w.units) {
                unitList.add(u)
                wordList.add(w.index)
            }
        }

        val ctx = contextName?.takeIf { it in calibration.contexts }
            ?: model.defaultContext
        val takeHeads = TakeHeads(
            logProbs = HeadMatrix(logProbs.frames, logProbs.classes, logProbs.values),
            inter1LogProbs = HeadMatrix(inter1.frames, inter1.classes, inter1.values),
            timingLogProbs = HeadMatrix(timing.frames, timing.classes, timing.values),
            attrQalqalah = HeadMatrix(qalqalah.frames, qalqalah.classes, qalqalah.values),
            gem = HeadMatrix(gem.frames, gem.classes, gem.values),
        )
        runCatching {
            TajweedFeedbackEngine.evaluate(
                input = FeedbackInput(
                    heads = takeHeads,
                    calibrationJson = calibration.json,
                    context = ctx,
                    units = unitList.toIntArray(),
                    words = wordList.toIntArray(),
                    preset = preset,
                ),
                tokenNames = Array(model.tokens.count) { id -> model.tokens.name(id) },
            )
        }.onFailure { err ->
            Log.w("QuranLab", "Feedback engine evaluation failed: ${err.message}")
        }.getOrNull()
    }

    /** Removes all downloaded model builds from device storage and resets in-memory state. */
    suspend fun removeModels(context: Context): Result<Unit> = mutex.withLock {
        val client = clientOrNull(context) ?: run {
            _state.value = ModelState.NoKey
            return@withLock Result.success(Unit)
        }
        return@withLock withContext(Dispatchers.IO) {
            try {
                modelInstance = null
                client.removeModels()
                _state.value = ModelState.Idle
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }
    }

    /** Returns safe, privacy-preserving JSON diagnostics from the SDK. */
    suspend fun diagnoseJson(context: Context): String {
        val client = clientOrNull(context)
            ?: return """{"status":"no_key","note":"Build does not contain QURANLAB_KEY."}"""
        return withContext(Dispatchers.IO) {
            runCatching { client.diagnose().toJson() }
                .getOrElse { """{"status":"error","message":"${it.message?.replace("\"", "'") ?: "unknown"}"}""" }
        }
    }

    /** Human-readable Arabic explanation for every common [TajweedError] code. */
    fun describeErrorArabic(code: String, needs: String?, rawMessage: String?, fix: String?): String = when (code) {
        "needs_connection" -> when (needs) {
            "lease" -> "النموذج موجود على الجهاز، لكنه يحتاج اتصالًا بالإنترنت لتجديد صلاحية التشغيل (Lease) من Quran Lab ثم يعمل أوفلاين مجددًا."
            else -> "لم يُنزَّل نموذج TajweedFormer V4 بعد (نحو 55.5 ميجابايت). اتصل بالإنترنت لتنزيله مرة واحدة ثم يعمل بدون إنترنت."
        }
        "invalid_key" -> "مفتاح Quran Lab غير صالح. تحقق من QURANLAB_KEY في البناء أو بدّل المحرك مؤقتًا إلى Android SpeechRecognizer."
        "server_rejected" -> "رفض خادم Quran Lab تشغيل هذا البناء (تأكد من تطابق اسم الحزمة وبصمة شهادة التوقيع SHA-256 في sdk.quranlab.ai)."
        "storage_full" -> "المساحة التخزينية غير كافية لتنزيل النموذج (يحتاج نحو 70 ميجابايت متاحة)."
        "microphone_denied" -> "لم يُمنح إذن الميكروفون. اسمح بالوصول إلى الميكروفون من إعدادات الهاتف."
        "runtime_unsupported" -> "معالج هذا الجهاز غير مدعوم حاليًا بواسطة محرك TajweedFormer. يمكنك التبديل إلى Android SpeechRecognizer."
        "sdk_too_old" -> "إصدار مكتبة TajweedFormer قديم ويتطلب تحديث التطبيق."
        "download_failed" -> "تعذر تنزيل النموذج الأوفلاين. تحقق من الاتصال وحاول مرة أخرى."
        "model_unavailable" -> "النموذج غير متاح حاليًا من خادم Quran Lab."
        else -> listOfNotNull(rawMessage?.takeIf { it.isNotBlank() }, fix?.takeIf { it.isNotBlank() })
            .joinToString(" — ")
            .ifBlank { "تعذر تشغيل نموذج التسميع الأوفلاين ($code)." }
    }
}
