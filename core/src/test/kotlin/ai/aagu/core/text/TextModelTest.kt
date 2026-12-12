package ai.aagu.core.text

import ai.aagu.core.EventType
import ai.aagu.core.RiskEngine
import ai.aagu.core.RiskLevel
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TextModelTest {

    companion object {
        val model: TextModel by lazy { TextModel.bundled() }

        private fun unesc(s: String): String {
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '\\' && i + 1 < s.length) {
                    when (s[i + 1]) {
                        't' -> sb.append('\t'); 'n' -> sb.append('\n'); 'r' -> sb.append('\r')
                        else -> sb.append(s[i + 1])
                    }
                    i += 2
                } else { sb.append(c); i++ }
            }
            return sb.toString()
        }

        data class Row(val text: String, val body: String, val tags: List<String>, val score: Double)

        fun readFixture(lines: Sequence<String>) = lines.filter { it.isNotEmpty() }.map { line ->
            val f = line.split('\t')
            require(f.size == 4) { "bad fixture line: $line" }
            Row(unesc(f[0]), unesc(f[1]), if (f[2].isEmpty()) emptyList() else f[2].split(','), f[3].toDouble())
        }.toList()

        /** Python and Kotlin must agree on body, tags and score (to 1e-9) for every row. */
        fun assertParity(rows: List<Row>, label: String) {
            val bad = rows.mapNotNull { r ->
                val ex = TextFeatures.extract(r.text)
                val p = model.probability(r.text)
                when {
                    ex.body != r.body -> "body: '${r.text.take(60)}'\n  py='${r.body.take(80)}'\n  kt='${ex.body.take(80)}'"
                    ex.tags != r.tags -> "tags: '${r.text.take(60)}' py=${r.tags} kt=${ex.tags}"
                    abs(p - r.score) > 1e-9 -> "score: '${r.text.take(60)}' py=${r.score} kt=$p"
                    else -> null
                }
            }
            assertTrue(bad.isEmpty(), "$label: ${bad.size}/${rows.size} rows differ from Python\n" + bad.take(10).joinToString("\n"))
        }
    }

    @Test
    fun `bundled model loads with expected header`() {
        assertEquals("aagu1.o", model.name)
        assertTrue(model.size > 10_000)
        assertTrue(model.threshold in 0.0..1.0)
    }

    @Test
    fun `parity with Python on probe and edge-case fixture`() {
        val rows = readFixture(javaClass.getResourceAsStream("/parity/probes.tsv")!!.bufferedReader().lineSequence())
        assertTrue(rows.size >= 40)
        assertParity(rows, "probes")
    }

    @Test
    fun `parity with Python on local corpus sample when present`() {
        val f = File("../data/raw/parity_corpus.tsv")
        if (!f.exists()) return // git-ignored; run ml/export_mobile.py locally to enable
        assertParity(readFixture(f.readLines().asSequence()), "corpus")
    }

    @Test
    fun `engine score puts the training threshold at 0_5`() {
        assertEquals(0.5f, model.engineScore(model.threshold), 1e-6f)
        assertTrue(model.engineScore(0.0) == 0f && model.engineScore(1.0) == 1f)
        assertTrue(model.engineScore(model.threshold - 0.01) < 0.5f)
    }

    @Test
    fun `rejects wrong format and wrong feature version`() {
        assertFailsWith<TextModel.FormatException> { TextModel.load("hello\n".byteInputStream()) }
        val v1 = "#aagu-model\t1\nname\tx\nfeatures\t1\nn_min\t2\nn_max\t5\nmax_token\t40\nbias\t0\nthreshold\t0.5\ncount\t0\n"
        assertFailsWith<TextModel.FormatException> { TextModel.load(v1.byteInputStream()) }
    }

    @Test
    fun `classify hosts like Python`() {
        val cases = mapOf(
            "https://sbi.bank.in/x" to "bank_in", "www.hdfcbank.com" to "official", "hdfc-secure-login.com" to "lookalike",
            "bit.ly/3abc" to "short", "http://192.168.1.20/pay" to "ip", "https://incometax.gov.in" to "gov",
            "uidai.gov.in" to "official", "app-update.site/sbi.apk" to "apk", "quick-bill742.in" to "other",
        )
        for ((url, kind) in cases) assertEquals(kind, TextFeatures.classifyHost(url), url)
    }

    @Test
    fun `analyzer turns a lookalike KYC message into a suspicious TEXT event with its link`() {
        // Hand-written probe (ml/probes/handwritten_probes.csv), not a real message.
        val e = TextAnalyzer(model).toEvent(
            "Dear customer your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login",
            source = "shared", timestamp = 0L,
        )
        assertEquals(EventType.TEXT, e.type)
        assertTrue(e.score >= 0.5f, "score ${e.score}")
        assertTrue(Reason.LINK_LOOKALIKE.english in e.reasons)
        assertEquals(listOf("http://sbi-kyc-update.xyz/login"), e.links)
    }

    @Test
    fun `scam text then opening its link escalates to HIGH in the engine`() {
        val engine = RiskEngine()
        val text = TextAnalyzer(model).toEvent(
            "Dear customer your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login",
            "shared", 0L,
        )
        assertEquals(RiskLevel.CAUTION, engine.onEvent(text).level)
        val open = UrlAnalyzer.toEvent("https://sbi-kyc-update.xyz/login", "system", 60_000L)
        assertEquals(RiskLevel.HIGH, engine.onEvent(open).level)
    }

    @Test
    fun `short chats near the threshold are Low, longer borderline wording is Medium and says why`() {
        // Hand-written inputs, not real messages. The short ones scored 0.47-0.67 (threshold 0.67).
        val a = TextAnalyzer(model)
        for (chat in listOf("call me urgently", "please call me when free", "reply when you see this", "private sample text see you at six")) {
            val v = a.check(chat)
            assertTrue(v.score >= MEDIUM_SCORE, "precondition: '$chat' is in the borderline zone, score ${v.score}")
            assertEquals(RiskBand.LOW, v.band(), chat)
        }
        val long = a.check("Please share the details today so that your account can be verified by our team")
        assertEquals(RiskBand.MEDIUM, long.band(), "score ${long.score}")
        assertEquals(listOf(Reason.WORDING_BORDERLINE), long.reasons)
    }

    @Test
    fun `bands map verdicts to Low, Medium and High`() {
        // Hand-written probes, not real messages.
        val a = TextAnalyzer(model)
        assertEquals(
            RiskBand.HIGH,
            a.check("Dear customer your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login").band(),
        )
        assertEquals(RiskBand.LOW, a.check("Your OTP for login is 482913. Do not share it with anyone.").band())
        assertEquals(RiskBand.LOW, a.check("See you at 6 near the bus stand").band())
        val shortLink = a.check("photos from the trip bit.ly/3xYz")
        assertTrue(shortLink.band() >= RiskBand.MEDIUM, "short link band ${shortLink.band()}")
        assertEquals(RiskBand.HIGH, a.check("See you at 6").band(RiskLevel.CRITICAL))
    }

    @Test
    fun `meter thumb stays inside its band zone`() {
        for (s in listOf(0f, 0.2f, 0.35f, 0.49f, 0.5f, 0.8f, 1f)) {
            assertTrue(meterPosition(RiskBand.LOW, s) in 0f..0.33f)
            assertTrue(meterPosition(RiskBand.MEDIUM, s) in 0.34f..0.66f)
            assertTrue(meterPosition(RiskBand.HIGH, s) in 0.67f..1f)
        }
    }

    @Test
    fun `official link alone is not suspicious`() {
        val e = UrlAnalyzer.toEvent("https://sbi.bank.in/login", "system", 0L)
        assertTrue(e.score < 0.5f && e.reasons.isEmpty())
    }

    @Test
    fun `scoring is fast enough for a phone budget`() {
        val texts = readFixture(javaClass.getResourceAsStream("/parity/probes.tsv")!!.bufferedReader().lineSequence()).map { it.text }
        repeat(200) { texts.forEach { model.probability(it) } } // JIT warm-up
        val times = (1..2000).map { i ->
            val t = texts[i % texts.size]
            val s = System.nanoTime(); model.probability(t); (System.nanoTime() - s) / 1e6
        }.sorted()
        val p95 = times[(times.size * 0.95).toInt()]
        // Plan budget is p95 <= 50 ms on a budget phone; a desktop JVM must be far under it.
        assertTrue(p95 < 5.0, "p95 $p95 ms")
    }
}
