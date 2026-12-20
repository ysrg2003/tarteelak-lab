package com.example.quranoffline.data

import ai.quranlab.tajweedformer.TajweedClient
import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedModel
import android.content.Context
import com.example.quranoffline.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-wide owner of the single [TajweedClient] and [TajweedModel] for Quran Lab's TajweedFormer V4.
 *
 * Key rules enforced by the SDK (`ai.quranlab:tajweedformer:4.1.2`):
 * - Only ONE [TajweedClient] may exist per process.
 * - The model (~55.5 MB encrypted, 68.4 MB on disk) is downloaded and verified by the SDK on first use,
 *   then runs offline on the device under a signed lease bound to the install's Keystore key.
 * - `BuildConfig.QURANLAB_KEY` is supplied via env var `QURANLAB_KEY` at build time and never committed.
 */
object TajweedFormerManager {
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
    @Volatile private var refCacheBuild: String? = null
    private val refCache = ConcurrentHashMap<Long, List<PhonemeWordRef>>()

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
                if (refCacheBuild != model.build) {
                    refCache.clear()
                    refCacheBuild = model.build
                }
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

    /** Removes all downloaded model builds from device storage and resets in-memory state. */
    suspend fun removeModels(context: Context): Result<Unit> = mutex.withLock {
        val client = clientOrNull(context) ?: run {
            _state.value = ModelState.NoKey
            return@withLock Result.success(Unit)
        }
        return@withLock withContext(Dispatchers.IO) {
            try {
                modelInstance = null
                refCache.clear()
                refCacheBuild = null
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

    /**
     * Reads expected phonetic words (canonical + all legal alternate forms) for [surah]:[ayah]
     * from the active model's reference pack. Cached per build to avoid repeated JNI calls.
     */
    fun referenceWords(surah: Int, ayah: Int): List<PhonemeWordRef> {
        val model = modelInstance ?: return emptyList()
        val ref = model.reference ?: return emptyList()
        val cacheKey = surah.toLong() * 1000L + ayah.toLong()
        refCache[cacheKey]?.let { return it }
        val loaded = runCatching {
            ref.words(surah, ayah).map { w ->
                val allForms = ArrayList<IntArray>(1 + w.forms.size)
                allForms.add(w.units)
                w.forms.forEach { f ->
                    if (f.units.isNotEmpty()) allForms.add(f.units)
                }
                PhonemeWordRef(index = w.index, forms = allForms)
            }
        }.getOrDefault(emptyList())
        if (loaded.isNotEmpty()) refCache[cacheKey] = loaded
        return loaded
    }

    /** Returns a [PhonemeRefProvider] backed by the currently loaded [TajweedModel]. */
    fun refProvider(): PhonemeRefProvider = PhonemeRefProvider { surah, ayah -> referenceWords(surah, ayah) }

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
