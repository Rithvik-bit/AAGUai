package ai.aagu.core.call

import ai.aagu.core.EventType
import ai.aagu.core.ScamEvent
import ai.aagu.core.text.RiskBand

/** What kind of number is calling. Decided from the number alone, on the phone. */
enum class CallerKind {
    /** No number shown (private, withheld or unknown). */
    HIDDEN,
    /** Country code other than India's +91. */
    FOREIGN,
    /** 1600-series number: TRAI's series for service and transaction calls from banks and other financial firms. */
    BANK_SERIES,
    /** 140-series number: registered telemarketing. */
    TELEMARKETING,
    /** 1800 / 1860 toll-free or shared-cost number. */
    TOLL_FREE,
    /** Short code such as 1930, 100 or 112. */
    SHORT_CODE,
    /** Ordinary Indian mobile number (10 digits starting 6–9). */
    INDIAN_MOBILE,
    /** Indian landline with an area code. */
    INDIAN_LANDLINE,
    /** Anything else. */
    OTHER,
}

/** Reasons shown to the user. English for now; the app maps them to translated strings. */
enum class CallReason(val english: String) {
    HIDDEN_NUMBER("The caller's number is hidden"),
    FOREIGN_NUMBER("Call from another country"),
    NOT_IN_CONTACTS("Number not in your contacts"),
    BANK_SERIES("Registered bank or finance number (1600 series)"),
    TELEMARKETING("Registered marketing number (140 series)"),
    BANKS_USE_1600("Real bank service calls in India come from 1600 numbers"),
}

data class CallerVerdict(
    val number: String?,
    val kind: CallerKind,
    val countryCode: String?,
    val score: Float,
    val reasons: List<CallReason>,
) {
    val band: RiskBand
        get() = when {
            score >= CallerCheck.HIGH_SCORE -> RiskBand.HIGH
            score >= CallerCheck.MEDIUM_SCORE -> RiskBand.MEDIUM
            else -> RiskBand.LOW
        }

    /** True when the screening service may silence the call (only if the user turned that on). */
    val silenceable: Boolean get() = band == RiskBand.HIGH

    /** A CALL event for the risk engine's timeline, so "risky call, then risky install" is linked. */
    fun toEvent(timestamp: Long, source: String = "system") = ScamEvent(
        type = EventType.CALL,
        source = source,
        timestamp = timestamp,
        score = score,
        reasons = reasons.map { it.english },
        subject = number,
    )
}

/**
 * Judges an incoming caller from the number only. Android shows a screening app only calls from
 * numbers that are not in the user's contacts, so every number seen here is already "unknown".
 *
 * Scores are guesses, tuned for "warn, don't block": only foreign and hidden numbers reach HIGH.
 */
object CallerCheck {
    const val HIGH_SCORE = 0.6f
    const val MEDIUM_SCORE = 0.3f

    fun check(raw: String?): CallerVerdict {
        val number = raw?.let(::normalize)?.takeIf { it.isNotEmpty() && it != "+" }
            ?: return CallerVerdict(null, CallerKind.HIDDEN, null, 0.6f, listOf(CallReason.HIDDEN_NUMBER, CallReason.BANKS_USE_1600))

        if (number.startsWith("+") && !number.startsWith("+91")) {
            val cc = countryCode(number)
            return CallerVerdict(number, CallerKind.FOREIGN, cc, 0.7f, listOf(CallReason.FOREIGN_NUMBER, CallReason.BANKS_USE_1600))
        }

        val national = when {
            number.startsWith("+91") -> number.removePrefix("+91")
            number.length == 11 && number.startsWith("0") -> number.removePrefix("0")
            else -> number
        }

        return when {
            national.length in 3..5 -> CallerVerdict(number, CallerKind.SHORT_CODE, "91", 0.0f, emptyList())
            national.startsWith("1600") -> CallerVerdict(number, CallerKind.BANK_SERIES, "91", 0.05f, listOf(CallReason.BANK_SERIES))
            national.startsWith("140") -> CallerVerdict(number, CallerKind.TELEMARKETING, "91", 0.15f, listOf(CallReason.TELEMARKETING))
            national.startsWith("1800") || national.startsWith("1860") -> CallerVerdict(number, CallerKind.TOLL_FREE, "91", 0.05f, emptyList())
            national.length == 10 && national[0] in '6'..'9' ->
                CallerVerdict(number, CallerKind.INDIAN_MOBILE, "91", 0.3f, listOf(CallReason.NOT_IN_CONTACTS, CallReason.BANKS_USE_1600))
            national.length == 10 && national[0] in '2'..'5' ->
                CallerVerdict(number, CallerKind.INDIAN_LANDLINE, "91", 0.2f, listOf(CallReason.NOT_IN_CONTACTS))
            else -> CallerVerdict(number, CallerKind.OTHER, null, 0.3f, listOf(CallReason.NOT_IN_CONTACTS))
        }
    }

    /** Keeps digits and a leading '+'; "00" international prefix becomes '+'. */
    internal fun normalize(raw: String): String {
        val t = raw.trim()
        val digits = t.filter { it.isDigit() }
        return when {
            t.startsWith("+") -> "+$digits"
            digits.startsWith("00") && digits.length > 4 -> "+" + digits.drop(2)
            else -> digits
        }
    }

    /**
     * Country calling code from an international number. Codes are 1–3 digits and prefix-free,
     * so only the few 1- and 2-digit codes need listing; everything else takes 3 digits.
     */
    internal fun countryCode(intl: String): String {
        val d = intl.removePrefix("+")
        if (d.startsWith("1") || d.startsWith("7")) return d.take(1)
        val two = d.take(2)
        return if (two in TWO_DIGIT) two else d.take(3)
    }

    private val TWO_DIGIT = setOf(
        "20", "27", "30", "31", "32", "33", "34", "36", "39", "40", "41", "43", "44", "45", "46", "47", "48", "49",
        "51", "52", "53", "54", "55", "56", "57", "58", "60", "61", "62", "63", "64", "65", "66",
        "81", "82", "84", "86", "90", "91", "92", "93", "94", "95", "98",
    )
}
