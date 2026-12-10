package ai.aagu.core

/** Ordered from calm to urgent; compare with `>=`. */
enum class RiskLevel { SAFE, CAUTION, HIGH, CRITICAL }

/** The engine's verdict after an event, with the chain that produced it. */
data class Assessment(
    val level: RiskLevel,
    val score: Float,
    val reasons: List<String>,
    val chain: List<ScamEvent>,
) {
    /** What the app should offer. The engine never acts on its own. */
    val actions: List<Action>
        get() = when (level) {
            RiskLevel.SAFE -> emptyList()
            RiskLevel.CAUTION -> listOf(Action.NOTIFY)
            RiskLevel.HIGH -> listOf(Action.WARN, Action.OFFER_DELETE_OR_IGNORE, Action.OFFER_UNINSTALL_SCREEN, Action.OFFER_REPORT)
            RiskLevel.CRITICAL -> listOf(Action.FULL_WARNING, Action.SHOW_HELPLINE_1930, Action.OFFER_REPORT)
        }

    companion object {
        val SAFE = Assessment(RiskLevel.SAFE, 0f, emptyList(), emptyList())
    }
}

/** User-facing options. Every one needs the user's tap; uninstall goes through Android's own screen. */
enum class Action {
    NOTIFY,
    WARN,
    OFFER_DELETE_OR_IGNORE,
    OFFER_UNINSTALL_SCREEN,
    OFFER_REPORT,            // cybercrime.gov.in
    FULL_WARNING,            // stop, do not pay
    SHOW_HELPLINE_1930,
}
