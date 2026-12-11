package ai.aagu.core.call

import ai.aagu.core.EventType
import ai.aagu.core.RiskEngine
import ai.aagu.core.RiskLevel
import ai.aagu.core.ScamEvent
import ai.aagu.core.text.RiskBand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CallerCheckTest {

    @Test
    fun `foreign numbers are HIGH and keep their country code`() {
        val v = CallerCheck.check("+92 300 1234567")
        assertEquals(CallerKind.FOREIGN, v.kind)
        assertEquals("92", v.countryCode)
        assertEquals(RiskBand.HIGH, v.band)
        assertTrue(CallReason.FOREIGN_NUMBER in v.reasons)
        assertEquals("84", CallerCheck.check("0084 912 345 678").countryCode)
        assertEquals("1", CallerCheck.check("+1 202 555 0100").countryCode)
        assertEquals("880", CallerCheck.check("+8801712345678").countryCode)
    }

    @Test
    fun `hidden number is HIGH`() {
        assertEquals(CallerKind.HIDDEN, CallerCheck.check(null).kind)
        assertEquals(CallerKind.HIDDEN, CallerCheck.check("  ").kind)
        assertEquals(RiskBand.HIGH, CallerCheck.check("").band)
    }

    @Test
    fun `unknown Indian mobile is MEDIUM, in every written form`() {
        for (n in listOf("+91 98765 43210", "9876543210", "09876543210", "+91-98765-43210")) {
            val v = CallerCheck.check(n)
            assertEquals(CallerKind.INDIAN_MOBILE, v.kind, n)
            assertEquals(RiskBand.MEDIUM, v.band, n)
            assertFalse(v.silenceable, n)
        }
    }

    @Test
    fun `bank, marketing, toll-free and short codes are LOW`() {
        assertEquals(CallerKind.BANK_SERIES, CallerCheck.check("+91 1600 123 456").kind)
        assertEquals(CallerKind.BANK_SERIES, CallerCheck.check("1600123456").kind)
        assertEquals(CallerKind.TELEMARKETING, CallerCheck.check("1401234567").kind)
        assertEquals(CallerKind.TOLL_FREE, CallerCheck.check("1800 425 3800").kind)
        assertEquals(CallerKind.SHORT_CODE, CallerCheck.check("1930").kind)
        for (n in listOf("1600123456", "1401234567", "18004253800", "1930", "112")) {
            assertEquals(RiskBand.LOW, CallerCheck.check(n).band, n)
        }
    }

    @Test
    fun `landline is LOW but marked unknown`() {
        val v = CallerCheck.check("040 2345 6789")
        assertEquals(CallerKind.INDIAN_LANDLINE, v.kind)
        assertEquals(RiskBand.LOW, v.band)
    }

    @Test
    fun `risky call then risky install is a HIGH chain`() {
        val engine = RiskEngine()
        val call = CallerCheck.check("+923001234567").toEvent(timestamp = 1_000)
        assertEquals(EventType.CALL, call.type)
        assertEquals(RiskLevel.CAUTION, engine.onEvent(call).level)
        val install = ScamEvent(EventType.APP_INSTALL, "system", 60_000, 0.8f, listOf("Screen-sharing app installed"), "com.anydesk.anydeskandroid")
        assertEquals(RiskLevel.HIGH, engine.onEvent(install).level)
    }

    @Test
    fun `ordinary unknown mobile alone does not raise the engine`() {
        val engine = RiskEngine()
        assertEquals(RiskLevel.SAFE, engine.onEvent(CallerCheck.check("9876543210").toEvent(0)).level)
    }
}
