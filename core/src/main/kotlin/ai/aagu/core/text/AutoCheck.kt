package ai.aagu.core.text

/**
 * Pure logic for automatic checking of message notifications. The Android listener in app/
 * only extracts fields and posts alerts; every decision lives here so it is unit-tested.
 */
object NotificationText {
    /** Shorter texts ("Hi", "Missed call") carry no signal and only cause noise. */
    const val MIN_CHARS = 12

    /**
     * Picks the text to check from one notification: the newest MessagingStyle message, else the
     * expanded big text, else the short text, else the newest inbox line. Null when nothing is
     * long enough. OTP-only messages are not skipped here: scams often ask for an OTP.
     */
    fun pick(text: String?, bigText: String?, lines: List<String>, messages: List<String>): String? =
        listOfNotNull(messages.lastOrNull(), bigText, text, lines.lastOrNull())
            .map { it.trim() }
            .firstOrNull { it.length >= MIN_CHARS }
}

/**
 * Decides what to do with message notifications. Thread-safe, bounded memory, nothing persisted.
 *  - [firstSighting]: apps re-post the same notification several times; score each text once.
 *  - [shouldAlert]: only HIGH, and at most one alert per conversation per [cooldownMillis].
 */
class AlertPolicy(
    private val cooldownMillis: Long = 30 * 60 * 1000L,
    private val maxEntries: Int = 256,
) {
    private val lastByConversation = LinkedHashMap<String, Long>()
    private val seenTexts = LinkedHashMap<Int, Long>()

    /** True the first time a text is seen within the cooldown; records it either way. */
    @Synchronized
    fun firstSighting(text: String, now: Long): Boolean {
        val hash = text.trim().hashCode()
        val seen = seenTexts[hash]
        seenTexts.remove(hash)
        seenTexts[hash] = now
        trim(seenTexts)
        return seen == null || now - seen >= cooldownMillis
    }

    @Synchronized
    fun shouldAlert(band: RiskBand, conversationKey: String, now: Long): Boolean {
        if (band != RiskBand.HIGH) return false
        val last = lastByConversation[conversationKey]
        if (last != null && now - last < cooldownMillis) return false
        lastByConversation.remove(conversationKey)
        lastByConversation[conversationKey] = now
        trim(lastByConversation)
        return true
    }

    @Synchronized
    fun clear() {
        lastByConversation.clear()
        seenTexts.clear()
    }

    private fun <K> trim(map: LinkedHashMap<K, Long>) {
        while (map.size > maxEntries) map.remove(map.keys.first())
    }
}
