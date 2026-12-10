package ai.aagu.core

/** What kind of signal a sensor saw. */
enum class EventType { TEXT, URL, CALL, APP_INSTALL, APP_OPEN }

/**
 * The one common record every sensor produces (plan v1.0, "The event format").
 *
 * Two optional fields are added to the plan's record so the risk engine can link
 * steps of one scam instead of guessing from timing alone:
 *  - [subject]: what the event is about: the URL, the caller's number, or the app package.
 *  - [links]: URLs found inside a TEXT event, so a later URL event can be tied to it.
 */
data class ScamEvent(
    val type: EventType,
    val source: String,          // "shared", "notification", "system"
    val timestamp: Long,         // epoch millis
    val score: Float,            // 0.0 to 1.0, from its analyzer
    val reasons: List<String>,   // shown to the user
    val subject: String? = null,
    val links: List<String> = emptyList(),
) {
    init {
        require(score in 0f..1f) { "score must be in 0..1, was $score" }
    }
}
