package ai.aagu.core.text

import ai.aagu.core.EventType
import ai.aagu.core.ScamEvent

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
}

/** Result of checking one message, before it becomes a [ScamEvent]. */
data class TextVerdict(
    val probability: Double,
    val score: Float,
    val isSuspicious: Boolean,
    val reasons: List<Reason>,
    val links: List<TextFeatures.Link>,
    val modelName: String,
)

/** The three-step scale users see (Low / Medium / High), as on the landing page. */
enum class RiskBand { LOW, MEDIUM, HIGH }

private val RISKY_LINK_REASONS = setOf(
    Reason.LINK_LOOKALIKE, Reason.LINK_SHORTENED, Reason.LINK_IP, Reason.LINK_APK, Reason.LINK_CHEAP_DOMAIN,
)

/** Score at or above which a not-suspicious message still shows Medium. */
const val MEDIUM_SCORE = 0.35f

/**
 * Maps a verdict (and, when known, the engine's chain level) to the user-facing band:
 * suspicious wording or a HIGH/CRITICAL chain -> HIGH; a risky link or a borderline score -> MEDIUM.
 */
fun TextVerdict.band(engineLevel: ai.aagu.core.RiskLevel = ai.aagu.core.RiskLevel.SAFE): RiskBand = when {
    isSuspicious || engineLevel >= ai.aagu.core.RiskLevel.HIGH -> RiskBand.HIGH
    reasons.any { it in RISKY_LINK_REASONS } || score >= MEDIUM_SCORE -> RiskBand.MEDIUM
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
class TextAnalyzer(private val model: TextModel) {

    fun check(text: String): TextVerdict {
        val ex = TextFeatures.extract(text)
        val p = model.probability(TextFeatures.features(ex))
        val score = model.engineScore(p)
        val suspicious = p >= model.threshold
        val reasons = buildList {
            if (suspicious) add(Reason.SCAM_WORDING)
            for (l in ex.links) linkReason(l.kind)?.let { if (suspicious || it != Reason.LINK_UNKNOWN) add(it) }
            if ("#tld_cheap" in ex.tags) add(Reason.LINK_CHEAP_DOMAIN)
            if (suspicious && "#phone" in ex.tags) add(Reason.MOBILE_NUMBER)
        }.distinct()
        return TextVerdict(p, score, suspicious, reasons, ex.links, model.name)
    }

    fun toEvent(text: String, source: String, timestamp: Long): ScamEvent {
        val v = check(text)
        return ScamEvent(
            type = EventType.TEXT,
            source = source,
            timestamp = timestamp,
            score = v.score,
            reasons = v.reasons.filter { it != Reason.LINK_OFFICIAL }.map { it.english },
            links = v.links.map { it.url },
        )
    }

    companion object {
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
