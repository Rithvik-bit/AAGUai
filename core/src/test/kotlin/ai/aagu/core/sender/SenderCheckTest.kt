package ai.aagu.core.sender

import ai.aagu.core.text.Reason
import ai.aagu.core.text.RiskBand
import ai.aagu.core.text.TextAnalyzer
import ai.aagu.core.text.TextModel
import ai.aagu.core.text.band
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** All messages below are hand-written test inputs, not real messages. */
class SenderCheckTest {
    private val senders = SenderCheck.bundled()
    private val analyzer = TextAnalyzer(TextModel.bundled(), senders)

    @Test
    fun `reads TRAI header suffixes`() {
        assertEquals(SenderKind.REGISTERED_TRANSACTIONAL, senders.check("VM-HDFCBK-T").kind)
        assertEquals(SenderKind.REGISTERED_SERVICE, senders.check("AX-AXISBK-S").kind)
        assertEquals(SenderKind.REGISTERED_GOVERNMENT, senders.check("JD-UIDAIG-G").kind)
        assertEquals(SenderKind.REGISTERED_PROMOTIONAL, senders.check("VM-HDFCBK-P").kind)
        assertEquals(SenderKind.REGISTERED_UNSUFFIXED, senders.check("VM-HDFCBK").kind)
        assertEquals("HDFCBK", senders.check("vm-hdfcbk-s").header)
    }

    @Test
    fun `numbers, short codes and names are not headers`() {
        assertEquals(SenderKind.MOBILE_NUMBER, senders.check("+91 98765 43210").kind)
        assertEquals(SenderKind.MOBILE_NUMBER, senders.check("9876543210").kind)
        assertEquals(SenderKind.MOBILE_NUMBER, senders.check("(981) 234-5678").kind)
        assertEquals(SenderKind.MOBILE_NUMBER, senders.check("+91 98123-45678").kind)
        assertEquals(SenderKind.SHORT_CODE, senders.check("56767").kind)
        assertEquals(SenderKind.UNKNOWN, senders.check("Mom").kind)
        assertEquals(SenderKind.UNKNOWN, senders.check("HDFC Bank").kind, "a saved contact name proves nothing")
        assertEquals(SenderKind.UNKNOWN, senders.check(null).kind)
        assertEquals(SenderKind.UNKNOWN, senders.check("  ").kind)
    }

    @Test
    fun `header without prefix counts only when the entity is known`() {
        assertEquals(SenderKind.REGISTERED_UNSUFFIXED, senders.check("HDFCBK").kind)
        assertEquals(SenderKind.UNKNOWN, senders.check("ZZQQXX").kind)
        assertEquals(SenderKind.REGISTERED_SERVICE, senders.check("AB-ZZQQXX-S").kind, "prefixed header is registered, just not known")
    }

    @Test
    fun `trust needs a known listed entity and a non-promotional category`() {
        assertTrue(senders.check("VM-HDFCBK-T").trusted)
        assertTrue(senders.check("AX-AXISBK-S").trusted)
        assertFalse(senders.check("VM-HDFCBK-P").trusted, "promotional is never trusted")
        assertFalse(senders.check("VM-ICICIB-T").trusted, "unconfirmed rows are loaded but inert")
        assertNotNull(senders.check("VM-ICICIB-T").entity)
        assertFalse(senders.check("AB-ZZQQXX-S").trusted, "registered but unknown entity")
        assertFalse(senders.check("9876543210").trusted)
    }

    @Test
    fun `table rows parse and unconfirmed rows grant nothing`() {
        val s = SenderCheck.load("# c\nTESTBK\tTest Bank\tconfirmed\ttestbank.com\t\nOLDBK\tOld\tunconfirmed\told.com\t\n".byteInputStream())
        assertEquals(2, s.size)
        assertTrue(s.check("AB-TESTBK-T").trusted)
        assertFalse(s.check("AB-OLDBK-T").trusted)
    }

    @Test
    fun `shared trust cases`() {
        val lines = SenderCheckTest::class.java.getResourceAsStream("/ai/aagu/core/sender/trust_cases.tsv")!!
            .bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(lines.size >= 10)
        for (line in lines) {
            val (sender, expected, text) = line.split('\t', limit = 3)
            val sv = senders.check(sender)
            val got = TextAnalyzer.senderTrust(sv, ai.aagu.core.text.TextFeatures.extract(text))
            assertEquals(expected, got.name, line)
        }
    }

    // --- analyzer behaviour ---

    // An urgent-sounding but ordinary payment reminder: scam-trained models flag these (prob ~0.99 today).
    private val reminder = "Dear Customer, your credit card payment of Rs 4,520 is overdue. Pay immediately to avoid late fee and card block."

    @Test
    fun `trusted sender lowers a wording-only verdict`() {
        val plain = analyzer.check(reminder)
        assertTrue(plain.isSuspicious, "precondition: without a sender the model flags this (prob ${plain.probability})")
        val trusted = analyzer.check(reminder, sender = "VM-HDFCBK-S")
        assertFalse(trusted.isSuspicious)
        assertEquals(RiskBand.LOW, trusted.band())
        assertTrue(Reason.SENDER_REGISTERED in trusted.reasons)
        assertTrue(trusted.score <= 0.1f)
    }

    @Test
    fun `same wording from a promotional header, unknown header or mobile number is not excused`() {
        for (sender in listOf("VM-HDFCBK-P", "AB-ZZQQXX-S", "9876543210", "VM-ICICIB-S", null)) {
            assertTrue(analyzer.check(reminder, sender).isSuspicious, "sender=$sender")
        }
    }

    @Test
    fun `trusted sender does not excuse a link that is not its own`() {
        val phish = "Dear customer your HDFC account will be blocked today. Update KYC now: http://hdfc-kyc-update.xyz/login"
        val v = analyzer.check(phish, sender = "VM-HDFCBK-T")
        assertTrue(v.isSuspicious, "spoofed header plus phishing link must stay flagged")
        assertEquals(RiskBand.HIGH, v.band())
        assertTrue(Reason.SENDER_LINK_MISMATCH in v.reasons)
        assertFalse(Reason.SENDER_REGISTERED in v.reasons)
    }

    @Test
    fun `trusted sender with its own link is excused`() {
        val v = analyzer.check("Dear customer your KYC is pending. Update KYC now at https://www.hdfcbank.com/kyc else account will be restricted.", sender = "VM-HDFCBK-S")
        assertFalse(v.isSuspicious)
        assertEquals(RiskBand.LOW, v.band())
    }

    @Test
    fun `trusted sender asking you to call a mobile number is not excused`() {
        val v = analyzer.check("Dear customer your KYC is pending, account will be blocked. Call 9876543210 now to update KYC.", sender = "VM-HDFCBK-S")
        assertTrue(v.isSuspicious)
    }

    @Test
    fun `bank talk from a personal mobile number gets a warning`() {
        val v = analyzer.check("Hi your SBI account needs attention, please reply soon", sender = "9876543210")
        assertTrue(Reason.MOBILE_SENDER_OFFICIAL_CLAIM in v.reasons)
        assertTrue(v.band() >= RiskBand.MEDIUM)
        assertNull(analyzer.check("Hi your SBI account needs attention, please reply soon").sender)
    }

    @Test
    fun `no sender keeps the old behaviour`() {
        assertEquals(RiskBand.LOW, analyzer.check("See you at 6 near the bus stand").band())
        assertEquals(RiskBand.HIGH, analyzer.check("Dear customer your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login").band())
    }
}
