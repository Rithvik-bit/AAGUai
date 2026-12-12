package ai.aagu.core.sender

import java.io.InputStream

/** What kind of sender a message came from, judged from the sender name or number alone. */
enum class SenderKind {
    /** Registered business header with TRAI suffix -T (transactional, e.g. OTPs and debit alerts). */
    REGISTERED_TRANSACTIONAL,
    /** Suffix -S (service messages from a business the user deals with). */
    REGISTERED_SERVICE,
    /** Suffix -G (government messages). */
    REGISTERED_GOVERNMENT,
    /** Suffix -P (promotional): never trusted. */
    REGISTERED_PROMOTIONAL,
    /** Looks like a header ("VM-HDFCBK") but has no suffix (older format, or the app hides it). */
    REGISTERED_UNSUFFIXED,
    /** A personal mobile number. */
    MOBILE_NUMBER,
    /** A 3-6 digit short code. */
    SHORT_CODE,
    /** No sender, or a name Aagu cannot read as a header (e.g. a saved contact name). */
    UNKNOWN,
}

/** One row of trusted_senders.tsv. */
data class TrustedEntity(val header: String, val entity: String, val status: String, val domains: List<String>) {
    /** Only confirmed or community-listed rows grant trust; "unconfirmed" rows are loaded but inert. */
    val grantsTrust: Boolean get() = status == "confirmed" || status == "listed"
}

data class SenderVerdict(
    val kind: SenderKind,
    /** Header name without operator prefix or suffix, upper case (e.g. HDFCBK); null if not a header. */
    val header: String?,
    val entity: TrustedEntity?,
) {
    /**
     * True when the sender is a known entity's registered header, in a non-promotional category.
     * A trusted sender can lower a wording-only verdict; it never excuses a link that is not the
     * entity's own, a request to call a mobile number, or anything the user could not verify.
     */
    val trusted: Boolean
        get() = entity?.grantsTrust == true && kind in TRUSTABLE
}

private val TRUSTABLE = setOf(
    SenderKind.REGISTERED_TRANSACTIONAL, SenderKind.REGISTERED_SERVICE,
    SenderKind.REGISTERED_GOVERNMENT, SenderKind.REGISTERED_UNSUFFIXED,
)

/**
 * Reads the sender of an SMS / notification title and matches it to known business headers.
 *
 * TRAI header format: two-letter operator and circle prefix, 3-11 character header, and since
 * 6 May 2025 a suffix: -P promotional, -S service, -T transactional, -G government. There is no
 * official public list of genuine headers, so the entity table is an updatable data file whose rows
 * carry a verification status (see trusted_senders.tsv).
 */
class SenderCheck(entities: List<TrustedEntity>) {
    private val byHeader: Map<String, TrustedEntity> = entities.associateBy { it.header.uppercase() }

    val size: Int get() = byHeader.size

    fun check(sender: String?): SenderVerdict {
        val raw = sender?.trim().orEmpty()
        if (raw.isEmpty()) return SenderVerdict(SenderKind.UNKNOWN, null, null)
        // Messaging apps write numbers as "+91 98765-43210" or "(987) 654-3210"; headers keep their hyphens.
        if (PHONE_LIKE.matches(raw)) {
            val digits = raw.filter { it.isDigit() }
            if (digits.length in 10..13) return SenderVerdict(SenderKind.MOBILE_NUMBER, null, null)
            if (SHORT.matches(digits) && digits.length == raw.length) return SenderVerdict(SenderKind.SHORT_CODE, null, null)
        }
        val s = raw.replace(" ", "")
        val m = HEADER.matchEntire(s) ?: return SenderVerdict(SenderKind.UNKNOWN, null, null)
        val prefixed = m.groupValues[1].isNotEmpty()
        val name = m.groupValues[2].uppercase()
        val entity = byHeader[name]
        // Without an operator prefix only a known header counts, so short contact names ("Mom") stay UNKNOWN.
        if (!prefixed && entity == null) return SenderVerdict(SenderKind.UNKNOWN, null, null)
        val kind = when (m.groupValues[3].uppercase()) {
            "T" -> SenderKind.REGISTERED_TRANSACTIONAL
            "S" -> SenderKind.REGISTERED_SERVICE
            "G" -> SenderKind.REGISTERED_GOVERNMENT
            "P" -> SenderKind.REGISTERED_PROMOTIONAL
            else -> SenderKind.REGISTERED_UNSUFFIXED
        }
        return SenderVerdict(kind, name, entity)
    }

    companion object {
        private val HEADER = Regex("^(?:([A-Za-z]{2})-)?([A-Za-z0-9]{3,11})(?:-([PSTGpstg]))?$")
        private val PHONE_LIKE = Regex("^[+0-9\\s().-]{3,24}$")
        private val SHORT = Regex("^[0-9]{3,6}$")
        private const val BUNDLED = "/ai/aagu/core/sender/trusted_senders.tsv"

        /** The table shipped inside aagu-core. */
        fun bundled(): SenderCheck =
            (SenderCheck::class.java.getResourceAsStream(BUNDLED) ?: error("trusted_senders.tsv missing")).use { load(it) }

        fun load(input: InputStream): SenderCheck = SenderCheck(
            input.bufferedReader(Charsets.UTF_8).readLines()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .map { line ->
                    val c = line.split('\t')
                    require(c.size >= 4) { "bad trusted_senders row: $line" }
                    TrustedEntity(c[0].trim().uppercase(), c[1].trim(), c[2].trim(), c[3].split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() })
                },
        )
    }
}
