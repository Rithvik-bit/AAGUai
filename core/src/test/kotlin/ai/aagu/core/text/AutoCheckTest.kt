package ai.aagu.core.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoCheckTest {

    @Test
    fun `pick prefers newest message, then big text, then text`() {
        assertEquals(
            "newest message here",
            NotificationText.pick("short text here!", "big text is longer", emptyList(), listOf("older message", "newest message here")),
        )
        assertEquals("big text is longer", NotificationText.pick("short text here!", "big text is longer", emptyList(), emptyList()))
        assertEquals("short text here!", NotificationText.pick("short text here!", null, emptyList(), emptyList()))
        assertEquals("last inbox line text", NotificationText.pick(null, null, listOf("first line", "last inbox line text"), emptyList()))
    }

    @Test
    fun `pick skips texts too short to judge`() {
        assertNull(NotificationText.pick("Hi", "  ok  ", emptyList(), listOf("👍")))
        assertEquals("message long enough", NotificationText.pick("message long enough", null, emptyList(), listOf("ok")))
    }

    @Test
    fun `only HIGH alerts, once per conversation per cooldown`() {
        val p = AlertPolicy(cooldownMillis = 1_000)
        assertFalse(p.shouldAlert(RiskBand.MEDIUM, "sms|VM-ALERT", 0))
        assertTrue(p.shouldAlert(RiskBand.HIGH, "sms|VM-ALERT", 10))
        assertFalse(p.shouldAlert(RiskBand.HIGH, "sms|VM-ALERT", 20), "same conversation inside cooldown")
        assertTrue(p.shouldAlert(RiskBand.HIGH, "sms|OTHER", 30), "other conversation")
        assertTrue(p.shouldAlert(RiskBand.HIGH, "sms|VM-ALERT", 2_000), "after cooldown")
    }

    @Test
    fun `each text is scored once per cooldown even when re-posted`() {
        val p = AlertPolicy(cooldownMillis = 1_000)
        assertTrue(p.firstSighting("same scam text", 0))
        assertFalse(p.firstSighting("same scam text", 5))
        assertFalse(p.firstSighting("  same scam text ", 10), "whitespace ignored")
        assertTrue(p.firstSighting("same scam text", 5_000), "after cooldown")
    }

    @Test
    fun `memory stays bounded`() {
        val p = AlertPolicy(cooldownMillis = 1_000, maxEntries = 3)
        repeat(10) { assertTrue(p.shouldAlert(RiskBand.HIGH, "c$it", 0)) }
        assertTrue(p.shouldAlert(RiskBand.HIGH, "c0", 1), "evicted conversation can alert again")
        repeat(10) { assertTrue(p.firstSighting("text $it", 0)) }
        assertTrue(p.firstSighting("text 0", 1), "evicted text counts as new")
    }
}
