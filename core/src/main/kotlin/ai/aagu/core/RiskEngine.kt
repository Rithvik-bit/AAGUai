package ai.aagu.core

/**
 * Tunable numbers. The plan says these are guesses: tune them on recorded scenarios in bench/.
 */
data class RiskConfig(
    val windowMillis: Long = 30 * 60 * 1000L,
    /** An event at or above this score counts as suspicious. */
    val suspiciousScore: Float = 0.5f,
    val stepBonus: Float = 0.2f,
    /** Banking and UPI apps whose opening during a High chain escalates to Critical. */
    val paymentApps: Set<String> = DEFAULT_PAYMENT_APPS,
) {
    companion object {
        val DEFAULT_PAYMENT_APPS = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",                     // BHIM
            "in.amazon.mShop.android.shopping",
            "com.sbi.lotusintouch",                   // YONO SBI
            "com.csam.icici.bank.imobile",
            "com.snapwork.hdfc",
            "com.axis.mobile",
        )
    }
}

/**
 * Keeps a rolling timeline of [ScamEvent]s and scores the chain, not only the single event.
 *
 * Rules (plan v1.0, "The risk engine"):
 *  - One suspicious message                                     -> CAUTION
 *  - Suspicious message, then its link is opened                -> HIGH
 *  - Unknown caller, then a remote-access or sideloaded install -> HIGH
 *  - Any HIGH chain, then a banking or UPI app opens            -> CRITICAL
 *
 * Score = highest single event score + [RiskConfig.stepBonus] per linked step, capped at 1.0.
 *
 * Not thread-safe: feed it from one event-bus thread.
 */
class RiskEngine(private val config: RiskConfig = RiskConfig()) {

    private val timeline = ArrayDeque<ScamEvent>()

    /** Events currently inside the window, oldest first. */
    val events: List<ScamEvent> get() = timeline.toList()

    fun onEvent(event: ScamEvent): Assessment {
        require(timeline.isEmpty() || event.timestamp >= timeline.last().timestamp) {
            "events must arrive in time order"
        }
        timeline.addLast(event)
        evictOlderThan(event.timestamp - config.windowMillis)
        return assess()
    }

    fun clear() = timeline.clear()

    private fun evictOlderThan(cutoff: Long) {
        while (timeline.isNotEmpty() && timeline.first().timestamp < cutoff) timeline.removeFirst()
    }

    private fun ScamEvent.suspicious() = score >= config.suspiciousScore

    private fun assess(): Assessment {
        val events = timeline.toList()
        val high = highChain(events)
        if (high != null) {
            val last = high.last()
            val payment = events.firstOrNull {
                it.type == EventType.APP_OPEN && it.subject in config.paymentApps && it.timestamp >= last.timestamp && it !in high
            }
            if (payment != null) {
                return build(RiskLevel.CRITICAL, high + payment, "A payment app was opened during a suspected scam")
            }
            return build(RiskLevel.HIGH, high, null)
        }
        val single = events.filter { it.suspicious() }.maxByOrNull { it.score }
            ?: return Assessment.SAFE
        return build(RiskLevel.CAUTION, listOf(single), null)
    }

    /** Returns the strongest High chain in the window, or null. */
    private fun highChain(events: List<ScamEvent>): List<ScamEvent>? {
        val candidates = mutableListOf<List<ScamEvent>>()

        // Suspicious message, then its link is opened.
        for ((i, msg) in events.withIndex()) {
            if (msg.type != EventType.TEXT || !msg.suspicious() || msg.links.isEmpty()) continue
            val opened = events.drop(i + 1).firstOrNull { e ->
                e.type == EventType.URL && e.subject != null && msg.links.any { sameLink(it, e.subject) }
            }
            if (opened != null) candidates += listOf(msg, opened)
        }

        // Unknown caller, then a risky app install.
        for ((i, call) in events.withIndex()) {
            if (call.type != EventType.CALL || !call.suspicious()) continue
            val install = events.drop(i + 1).firstOrNull { it.type == EventType.APP_INSTALL && it.suspicious() }
            if (install != null) candidates += listOf(call, install)
        }

        return candidates.maxByOrNull { chainScore(it) }
    }

    private fun chainScore(chain: List<ScamEvent>): Float =
        (chain.maxOf { it.score } + config.stepBonus * (chain.size - 1)).coerceAtMost(1f)

    private fun build(level: RiskLevel, chain: List<ScamEvent>, extraReason: String?): Assessment {
        val reasons = (chain.flatMap { it.reasons } + listOfNotNull(extraReason)).distinct()
        return Assessment(level, chainScore(chain), reasons, chain)
    }

    companion object {
        /** Links match ignoring scheme, "www." and a trailing slash. */
        internal fun sameLink(a: String, b: String): Boolean = normalize(a) == normalize(b)

        private fun normalize(url: String) = url.trim().lowercase()
            .removePrefix("https://").removePrefix("http://").removePrefix("www.")
            .trimEnd('/')
    }
}
