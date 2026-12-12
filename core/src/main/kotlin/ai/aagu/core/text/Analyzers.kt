package ai.aagu.core.text

import ai.aagu.core.EventType
import ai.aagu.core.ScamEvent
import ai.aagu.core.sender.SenderCheck
import ai.aagu.core.sender.SenderKind
import ai.aagu.core.sender.SenderVerdict

/** Stable reason codes; the app maps them to localized strings (English, Telugu, Hindi). */
enum class Reason(val english: String) {
    SCAM_WORDING("Wording matches known scam messages"),
    LINK_LOOKALIKE("Link imitates a bank or brand"),
    LINK_SHORTENED("Shortened link hides where it really goes"),
    LINK_IP("Link points to a bare IP address"),
    LINK_APK("Link downloads an app file (APK)"),
    LINK_CHEAP_DOMAIN("Link uses a cheap, throwaway domain"),
    LINK_UNKNOWN("Link goes to an unknown website"),
    MOBILE_NUMBER("Asks you to contact a personal mobile number"),
    LINK_OFFICIAL("Link goes to an official bank or government site"),
    SENDER_REGISTERED("Sent from a registered bank or business sender"),
    SENDER_LINK_MISMATCH("Sender looks official, but the link is not that sender's own site"),
    MOBILE_SENDER_OFFICIAL_CLAIM("Talks like a bank, but comes from a personal mobile number"),
    WORDING_BORDERLINE("Some wording is like scam messages, but not enough to call it one"),
}

/** Result of checking one message, before it becomes a [ScamEvent]. */
data class TextVerdict(
    val probability: Double,
    val score: Float,
    val isSuspicious: Boolean,
    val reasons: List<Reason>,
    val links: List<TextFeatures.Link>,
    val modelName: String,
    /** What the sender name or number says; null when the caller did not know the sender. */
    val sender: SenderVerdict? = null,
)

/** The three-step scale users see (Low / Medium / High), as on the landing page. */
enum class RiskBand { LOW, MEDIUM, HIGH }

/** Reasons that alone make a not-suspicious message Medium, so Medium always has something to say. */
private val MEDIUM_REASONS = setOf(
    Reason.LINK_LOOKALIKE, Reason.LINK_SHORTENED, Reason.LINK_IP, Reason.LINK_APK, Reason.LINK_CHEAP_DOMAIN,
    Reason.SENDER_LINK_MISMATCH, Reason.MOBILE_SENDER_OFFICIAL_CLAIM, Reason.WORDING_BORDERLINE,
)

/** Score at or above which not-suspicious wording counts as borderline. */
const val MEDIUM_SCORE = 0.35f

/**
 * A borderline score on fewer words than this, with no link, number or amount, is too little to warn on:
 * the model scores chats like "call me urgently" near its threshold. Measured 2026-12-12: at 8 words,
 * scams warned on the held-out sets moved by at most 0.1 point.
 */
const val MIN_BORDERLINE_WORDS = 8

/**
 * Maps a verdict (and, when known, the engine's chain level) to the user-facing band:
 * suspicious wording or a HIGH/CRITICAL chain -> HIGH; a risky link, sender or borderline wording -> MEDIUM.
 */
fun TextVerdict.band(engineLevel: ai.aagu.core.RiskLevel = ai.aagu.core.RiskLevel.SAFE): RiskBand = when {
    isSuspicious || engineLevel >= ai.aagu.core.RiskLevel.HIGH -> RiskBand.HIGH
    reasons.any { it in MEDIUM_REASONS } -> RiskBand.MEDIUM
    else -> RiskBand.LOW
}

/**
 * Where the meter thumb sits (0..1). The meter has three equal zones; the thumb always lands in its
 * band's zone (a short link can make a low-scoring message MEDIUM), moving within it by score.
 */
fun meterPosition(band: RiskBand, score: Float): Float {
    val s = score.coerceIn(0f, 1f)
    return when (band) {
        RiskBand.LOW -> 0.03f + 0.27f * (s / MEDIUM_SCORE).coerceAtMost(1f)
        RiskBand.MEDIUM -> 0.40f + 0.20f * ((s - MEDIUM_SCORE) / (0.5f - MEDIUM_SCORE)).coerceIn(0f, 1f)
        RiskBand.HIGH -> 0.70f + 0.27f * ((s - 0.5f) / 0.5f).coerceIn(0f, 1f)
    }
}

/**
 * Text sensor analyzer: message -> verdict -> [ScamEvent] for the RiskEngine.
 * Pure and thread-safe; share one instance.
 */
class TextAnalyzer(
    private val model: TextModel,
    private val senders: SenderCheck = SenderCheck.bundled(),
) {

    /**
     * [sender] is the SMS sender name or number when known (notification title, SMS address); null for
     * pasted or shared text. A trusted sender lowers a wording-only verdict, and only when every link in
     * the message is that sender's own site and no personal number is asked for.
     */
    fun check(text: String, sender: String? = null): TextVerdict {
        val ex = TextFeatures.extract(text)
        val p = model.probability(TextFeatures.features(ex))
        var score = model.engineScore(p)
        var suspicious = p >= model.threshold
        val sv = sender?.let { senders.check(it) }
        val reasons = mutableListOf<Reason>()

        val trust = if (sv != null) senderTrust(sv, ex) else SenderTrust.NONE
        val excused = trust == SenderTrust.EXCUSED
        val mismatch = trust == SenderTrust.MISMATCH
        if (excused) {
            suspicious = false
            score = minOf(score, 0.1f)
            reasons += Reason.SENDER_REGISTERED
        } else {
            if (suspicious) reasons += Reason.SCAM_WORDING
            if (mismatch) reasons += Reason.SENDER_LINK_MISMATCH
            val enough = ex.tags.isNotEmpty() || ex.body.split(' ').count { it.isNotEmpty() } >= MIN_BORDERLINE_WORDS
            if (!suspicious && score >= MEDIUM_SCORE && enough) reasons += Reason.WORDING_BORDERLINE
        }
        for (l in ex.links) linkReason(l.kind)?.let { if (suspicious || it != Reason.LINK_UNKNOWN) reasons += it }
        if ("#tld_cheap" in ex.tags) reasons += Reason.LINK_CHEAP_DOMAIN
        if (suspicious && "#phone" in ex.tags) reasons += Reason.MOBILE_NUMBER
        if (sv?.kind == SenderKind.MOBILE_NUMBER && CLAIMS_OFFICIAL.containsMatchIn(text.lowercase())) {
            reasons += Reason.MOBILE_SENDER_OFFICIAL_CLAIM
        }
        return TextVerdict(p, score, suspicious, reasons.distinct(), ex.links, model.name, sv)
    }

    fun toEvent(text: String, source: String, timestamp: Long, sender: String? = null): ScamEvent {
        val v = check(text, sender)
        return ScamEvent(
            type = EventType.TEXT,
            source = source,
            timestamp = timestamp,
            score = v.score,
            reasons = v.reasons.filter { it != Reason.LINK_OFFICIAL }.map { it.english },
            links = v.links.map { it.url },
        )
    }

    /** What a trusted sender does to the verdict (see [senderTrust]). */
    enum class SenderTrust { EXCUSED, MISMATCH, NONE }

    companion object {
        /**
         * A trusted registered sender may excuse wording only when every link in the message is the
         * sender's own site (or a .bank.in / government site) and no personal number or throwaway
         * domain is involved. A link that is not the sender's own is a MISMATCH: the verdict stays and
         * the user is told the sender looks official but the link is not. Mirrored in ml/trust.py.
         */
        fun senderTrust(sv: SenderVerdict, ex: TextFeatures.Extracted): SenderTrust {
            if (!sv.trusted) return SenderTrust.NONE
            val domains = sv.entity!!.domains
            val linksOwn = ex.links.all { l ->
                l.kind == "bank_in" || l.kind == "gov" || domains.any { d -> l.host == d || l.host.endsWith(".$d") }
            }
            return when {
                linksOwn && "#phone" !in ex.tags && "#tld_cheap" !in ex.tags -> SenderTrust.EXCUSED
                ex.links.isNotEmpty() && !linksOwn -> SenderTrust.MISMATCH
                else -> SenderTrust.NONE
            }
        }

        /** Wording that claims to be a bank or government body; from a personal mobile number it is a red flag. */
        private val CLAIMS_OFFICIAL = Regex("\\b(sbi|hdfc|icici|axis|kotak|pnb|bank|kyc|rbi|upi|paytm|phonepe|aadhaar|aadhar|uidai|income ?tax|epfo)\\b")

        fun linkReason(kind: String): Reason? = when (kind) {
            "lookalike" -> Reason.LINK_LOOKALIKE
            "short" -> Reason.LINK_SHORTENED
            "ip" -> Reason.LINK_IP
            "apk" -> Reason.LINK_APK
            "other" -> Reason.LINK_UNKNOWN
            "official", "bank_in", "gov" -> Reason.LINK_OFFICIAL
            else -> null
        }
    }
}

/**
 * URL sensor analyzer (a link the user is about to open). Rule-based until the URL model
 * from ml/README.md exists. Shortened links are "unknown", never safe.
 */
object UrlAnalyzer {
    private val BASE = mapOf(
        "apk" to 0.75f, "ip" to 0.7f, "lookalike" to 0.65f, "short" to 0.45f,
        "other" to 0.3f, "official" to 0.02f, "bank_in" to 0.02f, "gov" to 0.02f,
    )

    fun toEvent(url: String, source: String, timestamp: Long): ScamEvent {
        val kind = TextFeatures.classifyHost(url.lowercase())
        val host = TextFeatures.hostOf(url.lowercase())
        val cheap = '.' in host && host.substringAfterLast('.') in setOf("xyz", "top", "tk", "ml", "ga", "cf", "gq", "click", "icu", "buzz")
        val score = ((BASE[kind] ?: 0.3f) + if (cheap) 0.15f else 0f).coerceAtMost(1f)
        val reasons = listOfNotNull(TextAnalyzer.linkReason(kind), if (cheap) Reason.LINK_CHEAP_DOMAIN else null)
            .filter { it != Reason.LINK_OFFICIAL }.map { it.english }
        return ScamEvent(EventType.URL, source, timestamp, score, reasons, subject = url)
    }
}
