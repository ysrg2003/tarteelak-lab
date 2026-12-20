package com.example.quranoffline.data

import ai.quranlab.tajweedformer.TajweedError
import ai.quranlab.tajweedformer.TajweedEvent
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
    data class Words(
        val words: List<HeardPhonemeWord>,
        val rawText: String,
        val isFinal: Boolean,
        val speech: Boolean,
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
 * Automatically chains a new take after a silence timeout (`Ended.Reason.SILENCE`) so continuous
 * recitation works smoothly without requiring the user to keep tapping the microphone button.
 */
class TajweedFormerSession(
    private val model: TajweedModel,
    private val onUpdate: (TajweedTakeUpdate) -> Unit,
    private val endOnSilenceMs: Int = 2_000,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var takeJob: Job? = null
    @Volatile private var activeSession: TajweedSession? = null
    @Volatile private var active = false

    fun start() {
        if (active) return
        active = true
        launchTake()
    }

    fun stop() {
        active = false
        val session = activeSession
        activeSession = null
        takeJob?.cancel()
        takeJob = null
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
            while (active) {
                var restart = false
                try {
                    val options = TajweedSessionOptions(endOnSilenceMs = endOnSilenceMs)
                    val session = model.listen(options)
                    activeSession = session
                    onUpdate(TajweedTakeUpdate.Started)

                    val eventsJob = launch {
                        session.events.collect { event ->
                            if (event is TajweedEvent.Ended) {
                                when (event.reason) {
                                    TajweedEvent.Ended.Reason.SILENCE -> restart = active
                                    TajweedEvent.Ended.Reason.ERROR -> {
                                        val err = event.error
                                        if (err != null && active) {
                                            active = false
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
                                        onUpdate(TajweedTakeUpdate.Stopped)
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }

                    var lastRawText = ""
                    session.chunks.collect { chunk ->
                        if (!active) return@collect
                        val decoded = chunk.decoded
                        val settledCount = decoded.settled
                        val lastSettledMs = if (settledCount > 0 && settledCount <= decoded.tokens.size) {
                            decoded.tokens[settledCount - 1].lastMs
                        } else {
                            -1L
                        }
                        val heardWords = ArrayList<HeardPhonemeWord>(decoded.words.size)
                        for (w in decoded.words) {
                            val tokenCount = w.tokens.size
                            val wordSettled = decoded.isFinal ||
                                (tokenCount > 0 && lastSettledMs >= 0L && w.lastMs <= lastSettledMs)
                            heardWords.add(
                                HeardPhonemeWord(
                                    tokenIds = IntArray(tokenCount) { w.tokens[it].id },
                                    tokenNames = w.tokens.map { it.name },
                                    settled = wordSettled,
                                    startMs = w.firstMs,
                                    endMs = w.lastMs,
                                    confidence = w.confidence,
                                ),
                            )
                        }
                        val raw = decoded.text
                        if (raw != lastRawText || decoded.isFinal) {
                            lastRawText = raw
                            onUpdate(
                                TajweedTakeUpdate.Words(
                                    words = heardWords,
                                    rawText = raw,
                                    isFinal = decoded.isFinal,
                                    speech = chunk.speech,
                                ),
                            )
                        }
                    }

                    eventsJob.cancel()
                    runCatching { session.finish() }
                    activeSession = null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: TajweedError) {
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
                    return@launch
                } catch (t: Throwable) {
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
                    return@launch
                }

                if (restart && active) {
                    delay(180L)
                } else {
                    if (active) {
                        active = false
                        onUpdate(TajweedTakeUpdate.Stopped)
                    }
                    return@launch
                }
            }
        }
    }
}
