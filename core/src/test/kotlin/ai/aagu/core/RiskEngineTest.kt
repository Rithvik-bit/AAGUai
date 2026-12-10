package ai.aagu.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RiskEngineTest {
    private val min = 60_000L

    private fun text(t: Long, score: Float, vararg links: String) =
        ScamEvent(EventType.TEXT, "shared", t, score, listOf("Asks you to update KYC urgently"), links = links.toList())

    private fun url(t: Long, link: String, score: Float = 0.3f) =
        ScamEvent(EventType.URL, "system", t, score, listOf("Lookalike bank domain"), subject = link)

    private fun call(t: Long, score: Float = 0.6f) =
        ScamEvent(EventType.CALL, "system", t, score, listOf("Unknown caller"), subject = "+91XXXXXXXXXX")

    private fun install(t: Long, score: Float = 0.8f) =
        ScamEvent(EventType.APP_INSTALL, "system", t, score, listOf("Remote-access app installed"), subject = "com.anydesk.anydeskandroid")

    private fun open(t: Long, pkg: String = "com.phonepe.app") =
        ScamEvent(EventType.APP_OPEN, "system", t, 0f, emptyList(), subject = pkg)

    @Test fun `nothing suspicious is safe`() {
        val engine = RiskEngine()
        assertEquals(RiskLevel.SAFE, engine.onEvent(text(0, 0.1f)).level)
        assertEquals(RiskLevel.SAFE, engine.onEvent(open(min)).level)
    }

    @Test fun `one suspicious message is caution`() {
        val a = RiskEngine().onEvent(text(0, 0.7f))
        assertEquals(RiskLevel.CAUTION, a.level)
        assertEquals(0.7f, a.score, 1e-6f)
        assertEquals(listOf(Action.NOTIFY), a.actions)
    }

    @Test fun `opening the message's own link is high`() {
        val engine = RiskEngine()
        engine.onEvent(text(0, 0.7f, "http://sbi-kyc.co/x"))
        val a = engine.onEvent(url(2 * min, "https://www.sbi-kyc.co/x/"))
        assertEquals(RiskLevel.HIGH, a.level)
        assertEquals(0.9f, a.score, 1e-6f)
        assertEquals(2, a.chain.size)
    }

    @Test fun `opening an unrelated link stays caution`() {
        val engine = RiskEngine()
        engine.onEvent(text(0, 0.7f, "http://sbi-kyc.co/x"))
        assertEquals(RiskLevel.CAUTION, engine.onEvent(url(min, "https://irctc.co.in")).level)
    }

    @Test fun `unknown call then remote access install is high`() {
        val engine = RiskEngine()
        engine.onEvent(call(0))
        val a = engine.onEvent(install(5 * min))
        assertEquals(RiskLevel.HIGH, a.level)
        assertEquals(1.0f, a.score, 1e-6f) // 0.8 + 0.2
    }

    @Test fun `install before the call does not chain`() {
        val engine = RiskEngine()
        engine.onEvent(install(0, score = 0.4f))
        assertEquals(RiskLevel.CAUTION, engine.onEvent(call(min)).level)
    }

    @Test fun `high chain then payment app is critical with helpline`() {
        val engine = RiskEngine()
        engine.onEvent(call(0))
        engine.onEvent(install(5 * min))
        val a = engine.onEvent(open(10 * min))
        assertEquals(RiskLevel.CRITICAL, a.level)
        assertTrue(Action.SHOW_HELPLINE_1930 in a.actions)
        assertTrue(a.reasons.any { "payment app" in it })
    }

    @Test fun `non payment app open does not escalate`() {
        val engine = RiskEngine()
        engine.onEvent(call(0))
        engine.onEvent(install(5 * min))
        assertEquals(RiskLevel.HIGH, engine.onEvent(open(10 * min, "com.whatsapp")).level)
    }

    @Test fun `events older than 30 minutes drop out`() {
        val engine = RiskEngine()
        engine.onEvent(call(0))
        val a = engine.onEvent(install(31 * min, score = 0.6f))
        assertEquals(RiskLevel.CAUTION, a.level)
        assertEquals(1, engine.events.size)
    }

    @Test fun `score is capped at one`() {
        val engine = RiskEngine()
        engine.onEvent(text(0, 0.95f, "bit.ly/abc"))
        assertEquals(1.0f, engine.onEvent(url(min, "http://bit.ly/abc")).score, 1e-6f)
    }

    @Test fun `out of order events are rejected`() {
        val engine = RiskEngine()
        engine.onEvent(text(10, 0.1f))
        kotlin.runCatching { engine.onEvent(text(5, 0.1f)) }
            .let { assertTrue(it.isFailure) }
    }
}
