package ai.aagu.core.text

import java.text.Normalizer

/**
 * Kotlin port of ml/features.py (FEATURES_VERSION 2). Must stay byte-for-byte equivalent:
 * TextModelTest replays Python's output on the same inputs.
 *
 * Python 3's \w and \s are spelled out as explicit classes ([W], [S]) rather than using the
 * UNICODE_CHARACTER_CLASS flag: the JVM's Unicode \w also matches combining marks (Telugu vowel
 * signs, Devanagari matras) where Python's does not, and Android's ICU regex engine need not
 * handle that flag like the JVM. Digits are plain [0-9]: prepare() already made them ASCII.
 */
object TextFeatures {
    const val VERSION = 2
    const val N_MIN = 2
    const val N_MAX = 5
    const val MAX_TOKEN = 40

    /** One extracted link with its class, for reasons shown to the user and for RiskEngine linking. */
    data class Link(val url: String, val host: String, val kind: String)

    data class Extracted(val body: String, val tags: List<String>, val links: List<Link>)

    private val SHORTENERS = setOf(
        "bit.ly", "rb.gy", "tinyurl.com", "t.co", "goo.gl", "is.gd", "cutt.ly", "shorturl.at",
        "tiny.cc", "ow.ly", "t.ly", "rebrand.ly", "s.id", "v.gd", "bitly.com", "short.gy",
    )
    private val OFFICIAL = setOf(
        "sbi.co.in", "onlinesbi.sbi", "onlinesbi.com", "hdfcbank.com", "icicibank.com", "axisbank.com",
        "kotak.com", "pnbindia.in", "bankofbaroda.in", "paytm.com", "phonepe.com", "npci.org.in",
        "amazon.in", "flipkart.com", "myntra.com", "swiggy.com", "zomato.com", "irctc.co.in",
        "jio.com", "airtel.in", "myvi.in", "bsnl.co.in", "indiapost.gov.in", "uidai.gov.in",
    )
    private val BRAND_WORDS = listOf(
        "sbi", "hdfc", "icici", "axis", "kotak", "pnb", "baroda", "paytm", "phonepe", "gpay",
        "amazon", "flipkart", "uidai", "aadhaar", "aadhar", "npci", "upi", "indiapost", "irctc",
        "incometax", "epfo", "jio", "airtel", "kyc", "bank", "rbi", "trai",
    )
    private val CHEAP_TLDS = setOf(
        "xyz", "top", "tk", "ml", "ga", "cf", "gq", "click", "link", "site", "online",
        "club", "buzz", "icu", "rest", "shop", "live", "info", "cc", "ru", "cn",
    )
    private const val TLD = "com|in|net|org|xyz|top|info|co|ly|gy|me|io|link|site|online|club|app|biz|cc|tk|ml|ga|cf|gq" +
        "|ru|cn|click|buzz|icu|rest|shop|live|at|id|sbi|bank"

    /** Python str.isspace(): whitespace bidi classes plus Zs. */
    private const val S = "\\t\\n\\x0B\\f\\r\\x1C-\\x1F \\x85\\xA0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000"
    /** Python \w on str: letters, numbers, underscore; no combining marks. */
    private const val W = "\\p{L}\\p{N}_"

    private val URL_RE = Regex(
        "(?:https?://|www\\.)[^$S<>\"']+" +
            "|(?<![$W@.])[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:$TLD)(?![$W-])(?:/[^$S<>\"']*)?",
    )
    private val ZW = Regex("[\\u200B\\u200C\\u200D\\u2060\\uFEFF]")
    private val WS = Regex("[$S]+")
    private val IP = Regex("^[0-9]{1,3}(?:\\.[0-9]{1,3}){3}$")
    private val SCHEME = Regex("^https?://")
    private val HOST_END = Regex("[/?#]")
    private val DIGITS = Regex("[0-9](?:[0-9,.]*[0-9])?")

    private val NUMBER_TAGS = listOf(
        "#phone" to Regex("(?<![0-9])(?:\\+?91[$S-]?)?[6-9][0-9]{9}(?![0-9])"),
        "#tollfree" to Regex("(?<![0-9])18[06]0[$S-]?[0-9]{3}[$S-]?[0-9]{3,4}(?![0-9])"),
        "#longnum" to Regex("(?<![0-9])[0-9]{11,}(?![0-9])"),
        "#masked_acct" to Regex("(?:x{2,}|\\*{2,}|a/c[$S]*x*)[0-9]{3,6}(?![0-9])"),
        "#amount" to Regex("(?:rs\\.?|inr|₹)[$S]?[0-9][0-9,]*(?:\\.[0-9]+)?"),
    )

    private fun prepare(text: String): String {
        var t = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        t = ZW.replace(t, "")
        t = t.replace("hxxp", "http").replace("[.]", ".").replace("(.)", ".")
        val sb = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            if (cp > 127 && Character.isDigit(cp)) sb.append(Character.digit(cp, 10)) else sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    fun hostOf(url: String): String {
        val u = SCHEME.replace(url, "")
        var host = HOST_END.split(u, limit = 2)[0].split("@").last().split(":")[0]
        host = host.trim('.', ',', ';', '!', ')', '(')
        return host.removePrefix("www.")
    }

    fun classifyHost(url: String): String {
        val host = hostOf(url)
        return when {
            IP.matches(host) -> "ip"
            url.trimEnd('/', '.', ',').endsWith(".apk") || host.endsWith(".apk") -> "apk"
            (host.endsWith(".gov.in") || host.endsWith(".nic.in")) && !host.endsWith("uidai.gov.in") -> "gov"
            host.endsWith(".bank.in") || host.endsWith(".fin.in") -> "bank_in"
            host in SHORTENERS -> "short"
            (OFFICIAL + "uidai.gov.in").any { host == it || host.endsWith(".$it") } -> "official"
            BRAND_WORDS.any { it in host } -> "lookalike"
            else -> "other"
        }
    }

    fun extract(text: String): Extracted {
        var t = prepare(text)
        val tags = mutableListOf<String>()
        val links = mutableListOf<Link>()
        for (m in URL_RE.findAll(t)) {
            val url = m.value
            val kind = classifyHost(url)
            val host = hostOf(url)
            tags += "#url_$kind"
            links += Link(url, host, kind)
            if ('.' in host && host.substringAfterLast('.') in CHEAP_TLDS) tags += "#tld_cheap"
        }
        t = URL_RE.replace(t, " ")
        for ((name, rx) in NUMBER_TAGS) if (rx.containsMatchIn(t)) tags += name
        t = DIGITS.replace(t, "0")
        return Extracted(WS.replace(t, " ").trim(), tags, links)
    }

    /** Character n-grams (by code point) of every padded token, followed by the whole-feature tags. */
    fun features(text: String): List<String> = features(extract(text))

    fun features(ex: Extracted): List<String> {
        val grams = ArrayList<String>(ex.body.length * 4 + ex.tags.size)
        for (tok in ex.body.split(' ')) {
            if (tok.isEmpty()) continue
            val cps = tok.codePoints().toArray()
            val cut = if (cps.size > MAX_TOKEN) cps.copyOf(MAX_TOKEN) else cps
            val p = IntArray(cut.size + 2)
            p[0] = ' '.code
            cut.copyInto(p, 1)
            p[p.size - 1] = ' '.code
            for (n in N_MIN..N_MAX) {
                for (i in 0..p.size - n) grams += String(p, i, n)
            }
        }
        grams += ex.tags
        return grams
    }
}
