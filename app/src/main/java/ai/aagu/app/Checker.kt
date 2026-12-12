package ai.aagu.app

import ai.aagu.core.Assessment
import ai.aagu.core.RiskEngine
import ai.aagu.core.text.TextAnalyzer
import ai.aagu.core.text.TextModel
import ai.aagu.core.text.TextVerdict
import java.util.concurrent.Executors

/**
 * Process-wide checker: loads the bundled model once on a background thread and runs every
 * check off the main thread. Everything stays on the phone; the app has no INTERNET permission.
 */
object Checker {
    data class Result(val verdict: TextVerdict, val assessment: Assessment)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "aagu-checker").apply { isDaemon = true } }
    private val analyzer by lazy { TextAnalyzer(TextModel.bundled()) }

    /**
     * One engine for every source (shared, selected, notification), so a message and what follows it
     * build one timeline. Fed only from [worker], as RiskEngine requires.
     */
    private val engine = RiskEngine()

    /** RiskEngine needs non-decreasing timestamps; a clock correction must not break a check. */
    private var lastTimestamp = 0L

    /** Warm the model so the first check is fast. Safe to call many times. */
    fun preload() {
        worker.execute { analyzer }
    }

    /** Adds a non-text event (a screened call) to the shared timeline. */
    fun recordEvent(event: ai.aagu.core.ScamEvent) {
        worker.execute {
            try {
                val now = maxOf(event.timestamp, lastTimestamp).also { lastTimestamp = it }
                engine.onEvent(event.copy(timestamp = now))
            } catch (_: Throwable) {
            }
        }
    }

    /** [source] is "shared" for share/select/paste and "notification" for auto-check. */
    fun check(text: String, onResult: (Result) -> Unit, onError: (Throwable) -> Unit, source: String = "shared", sender: String? = null) {
        worker.execute {
            try {
                val now = maxOf(System.currentTimeMillis(), lastTimestamp).also { lastTimestamp = it }
                val verdict = analyzer.check(text, sender)
                val assessment = engine.onEvent(analyzer.toEvent(text, source = source, timestamp = now, sender = sender))
                onResult(Result(verdict, assessment))
            } catch (t: Throwable) {
                onError(t)
            }
        }
    }
}
