package com.example.quranoffline.data

import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedEvent
import ai.quranlab.tajweedformer.TajweedHeads
import ai.quranlab.tajweedformer.TajweedModel
import ai.quranlab.tajweedformer.TajweedSession
import ai.quranlab.tajweedformer.TajweedSessionOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Events emitted by [TajweedFormerSession] into [QuranViewModel]. */
sealed interface TajweedTakeUpdate {
    data object Started : TajweedTakeUpdate
    /** Live stream of what the model heard so far (display only; never judges mistakes live). */
    data class LiveText(
        val text: String,
        val settledCount: Int,
        val totalTokens: Int,
        val isFinal: Boolean,
        val speech: Boolean,
    ) : TajweedTakeUpdate
    /** Whole-take heads returned once `session.finish()` completes (input to `TajweedFeedbackEngine`). */
    data class Finished(
        val text: String,
        val heads: TajweedHeads,
    ) : TajweedTakeUpdate
    data class Failed(
        val code: String,
        val message: String,
        val needsConnection: Boolean,
        val needs: String?,
    ) : TajweedTakeUpdate
    data object Stopped : TajweedTakeUpdate
}

/**
 * Streaming microphone session over Quran Lab's [TajweedModel] (TajweedFormer V4).
 *
 * Streams `chunk.decoded.text` while the learner recites and returns whole-take [TajweedHeads]
 * when the take finishes (`endOnSilenceMs` or [finish]), so the calibrated feedback engine
 * ([com.example.quranoffline.data.feedback.TajweedFeedbackEngine]) evaluates the full take.
 */
class TajweedFormerSession(
    private val model: TajweedModel,
    private val onUpdate: (TajweedTakeUpdate) -> Unit,
    private val endOnSilenceMs: Int = 4_500,
    private val noSpeechTimeoutMs: Long = 12_000,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var takeJob: Job? = null
    private var noSpeechJob: Job? = null
    @Volatile private var activeSession: TajweedSession? = null
    @Volatile private var active = false
    @Volatile private var speechDetected = false
    @Volatile private var lastText = ""

    fun start() {
        if (active) return
        active = true
        launchTake()
    }

    /** Ends the current take gracefully and delivers whole-take heads for calibrated evaluation. */
    fun finish(surah: Int = 0, ayahFrom: Int = 0, ayahTo: Int = 0) {
        if (!active) return
        active = false
        noSpeechJob?.cancel()
        noSpeechJob = null
        val session = activeSession
        activeSession = null
        if (session == null) {
            takeJob?.cancel()
            takeJob = null
            onUpdate(TajweedTakeUpdate.Stopped)
            return
        }
        scope.launch {
            try {
                if (surah in 1..114 && ayahFrom > 0 && ayahTo >= ayahFrom) {
                    runCatching { session.reportRecited(surah = surah, ayahFrom = ayahFrom, ayahTo = ayahTo) }
                }
                val heads = session.finish()
                onUpdate(TajweedTakeUpdate.Finished(text = lastText, heads = heads))
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                onUpdate(TajweedTakeUpdate.Stopped)
            } finally {
                takeJob?.cancel()
                takeJob = null
            }
        }
    }

    /** Cancels the take without evaluating or keeping heads. */
    fun stop() {
        active = false
        val session = activeSession
        activeSession = null
        takeJob?.cancel()
        takeJob = null
        noSpeechJob?.cancel()
        noSpeechJob = null
        if (session != null) {
            runCatching { session.cancel() }
        }
        onUpdate(TajweedTakeUpdate.Stopped)
    }

    /** Reports anonymous ayah range recited to Quran Lab stats when known (no text or audio sent). */
    fun reportRecited(surah: Int, ayahFrom: Int, ayahTo: Int) {
        val session = activeSession ?: return
        if (surah in 1..114 && ayahFrom > 0 && ayahTo >= ayahFrom) {
            runCatching { session.reportRecited(surah = surah, ayahFrom = ayahFrom, ayahTo = ayahTo) }
        }
    }

    private fun launchTake() {
        takeJob?.cancel()
        takeJob = scope.launch {
            try {
                val options = TajweedSessionOptions(
                    context = model.defaultContext,
                    heads = TajweedFormerManager.ENGINE_HEADS,
                    endOnSilenceMs = endOnSilenceMs,
                )
                val session = model.listen(options)
                activeSession = session
                speechDetected = false
                onUpdate(TajweedTakeUpdate.Started)
                noSpeechJob?.cancel()
                noSpeechJob = launch {
                    delay(noSpeechTimeoutMs)
                    if (active && !speechDetected) {
                        active = false
                        activeSession = null
                        runCatching { session.cancel() }
                        onUpdate(
                            TajweedTakeUpdate.Failed(
                                code = "no_speech",
                                message = "لم يُلتقط صوت واضح. تحقق من إذن الميكروفون ومستوى الصوت، ثم أعد المحاولة.",
                                needsConnection = false,
                                needs = null,
                            ),
                        )
                    }
                }

                val eventsJob = launch {
                    session.events.collect { event ->
                        if (event is TajweedEvent.Ended) {
                            when (event.reason) {
                                TajweedEvent.Ended.Reason.ERROR -> {
                                    val err = event.error
                                    if (err != null && active) {
                                        active = false
                                        noSpeechJob?.cancel()
                                        onUpdate(
                                            TajweedTakeUpdate.Failed(
                                                code = err.code,
                                                message = TajweedFormerManager.describeErrorArabic(
                                                    err.code,
                                                    err.errorCause?.needs,
                                                    err.message,
                                                    err.fix,
                                                ),
                                                needsConnection = err.code == "needs_connection",
                                                needs = err.errorCause?.needs,
                                            ),
                                        )
                                    }
                                }
                                TajweedEvent.Ended.Reason.BACKGROUND -> {
                                    active = false
                                    noSpeechJob?.cancel()
                                    onUpdate(TajweedTakeUpdate.Stopped)
                                }
                                else -> Unit
                            }
                        }
                    }
                }

                session.chunks.collect { chunk ->
                    if (!active) return@collect
                    val decoded = chunk.decoded
                    val raw = decoded.text
                    lastText = raw
                    if (chunk.speech && !speechDetected) {
                        speechDetected = true
                        noSpeechJob?.cancel()
                        noSpeechJob = null
                    }
                    onUpdate(
                        TajweedTakeUpdate.LiveText(
                            text = raw,
                            settledCount = decoded.settled,
                            totalTokens = decoded.tokens.size,
                            isFinal = decoded.isFinal,
                            speech = chunk.speech,
                        ),
                    )
                }

                eventsJob.cancel()
                noSpeechJob?.cancel()
                noSpeechJob = null
                if (active) {
                    active = false
                    val heads = session.finish()
                    activeSession = null
                    onUpdate(TajweedTakeUpdate.Finished(text = lastText, heads = heads))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TajweedError) {
                noSpeechJob?.cancel()
                noSpeechJob = null
                activeSession = null
                if (e.code == "cancelled") return@launch
                active = false
                onUpdate(
                    TajweedTakeUpdate.Failed(
                        code = e.code,
                        message = TajweedFormerManager.describeErrorArabic(
                            e.code,
                            e.errorCause?.needs,
                            e.message,
                            e.fix,
                        ),
                        needsConnection = e.code == "needs_connection",
                        needs = e.errorCause?.needs,
                    ),
                )
            } catch (t: Throwable) {
                noSpeechJob?.cancel()
                noSpeechJob = null
                activeSession = null
                active = false
                onUpdate(
                    TajweedTakeUpdate.Failed(
                        code = "unexpected",
                        message = "توقفت جلسة التسميع الأوفلاين: ${t.message ?: "خطأ غير معروف"}",
                        needsConnection = false,
                        needs = null,
                    ),
                )
            }
        }
    }
}
