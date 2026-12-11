package ai.aagu.core.text

import java.io.BufferedReader
import java.io.InputStream
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * A char-n-gram TF-IDF + logistic-regression text model exported by ml/export_mobile.py.
 *
 * Immutable and thread-safe after loading; load once (off the main thread, ~40k entries)
 * and share. Scoring allocates only small temporaries.
 */
class TextModel private constructor(
    val name: String,
    val bias: Double,
    /** Raw-probability cut-off chosen in training for <=1% false alarms on validation. */
    val threshold: Double,
    private val idf: HashMap<String, Double>,
    private val weight: HashMap<String, Double>,
) {
    val size: Int get() = idf.size

    /** Probability the text is a scam, 0..1 (uncalibrated beyond the training threshold). */
    fun probability(text: String): Double = probability(TextFeatures.features(text))

    fun probability(features: List<String>): Double {
        val tf = HashMap<String, Int>()
        for (g in features) if (g in idf) tf[g] = (tf[g] ?: 0) + 1
        if (tf.isEmpty()) return sigmoid(bias)
        var norm = 0.0
        val vals = HashMap<String, Double>(tf.size * 2)
        for ((g, c) in tf) {
            val v = (1 + ln(c.toDouble())) * idf.getValue(g)
            vals[g] = v
            norm += v * v
        }
        norm = sqrt(norm).takeIf { it > 0 } ?: 1.0
        var z = bias
        for ((g, v) in vals) z += v / norm * weight.getValue(g)
        return sigmoid(z)
    }

    /**
     * Maps the probability so the training threshold lands on 0.5, the RiskEngine's
     * "suspicious" line: below threshold -> [0, 0.5), at or above -> [0.5, 1].
     */
    fun engineScore(p: Double): Float {
        val s = if (p >= threshold) 0.5 + 0.5 * (p - threshold) / (1 - threshold) else 0.5 * p / threshold
        return s.coerceIn(0.0, 1.0).toFloat()
    }

    private fun sigmoid(z: Double) = 1 / (1 + exp(-z))

    class FormatException(msg: String) : IllegalArgumentException(msg)

    companion object {
        const val FORMAT = "1"
        private const val BUNDLED = "/ai/aagu/core/text/aagu1o.model.tsv"

        /** The model shipped inside aagu-core. */
        fun bundled(): TextModel =
            (TextModel::class.java.getResourceAsStream(BUNDLED) ?: throw FormatException("bundled model missing"))
                .use { load(it) }

        fun load(input: InputStream): TextModel = input.bufferedReader(Charsets.UTF_8).use { parse(it) }

        private fun parse(r: BufferedReader): TextModel {
            val magic = r.readLine()?.split('\t')
            if (magic != listOf("#aagu-model", FORMAT)) throw FormatException("not an aagu model (format $FORMAT)")
            val meta = HashMap<String, String>()
            while (true) {
                val line = r.readLine() ?: throw FormatException("truncated header")
                val (k, v) = line.split('\t', limit = 2).also { if (it.size != 2) throw FormatException("bad header: $line") }
                meta[k] = v
                if (k == "count") break
            }
            fun need(k: String) = meta[k] ?: throw FormatException("missing $k")
            val features = need("features").toInt()
            if (features != TextFeatures.VERSION) {
                throw FormatException("model built for features v$features, this core has v${TextFeatures.VERSION}")
            }
            check(need("n_min").toInt() == TextFeatures.N_MIN && need("n_max").toInt() == TextFeatures.N_MAX &&
                need("max_token").toInt() == TextFeatures.MAX_TOKEN) { "n-gram settings differ from TextFeatures" }
            val count = need("count").toInt()
            val idf = HashMap<String, Double>(count * 2)
            val weight = HashMap<String, Double>(count * 2)
            repeat(count) {
                val line = r.readLine() ?: throw FormatException("expected $count n-grams, got $it")
                val a = line.lastIndexOf('\t')
                val b = line.lastIndexOf('\t', a - 1)
                if (a < 0 || b < 0) throw FormatException("bad n-gram line ${it + 1}")
                val g = line.substring(0, b)
                idf[g] = line.substring(b + 1, a).toDouble()
                weight[g] = line.substring(a + 1).toDouble()
            }
            return TextModel(need("name"), need("bias").toDouble(), need("threshold").toDouble(), idf, weight)
        }
    }
}
