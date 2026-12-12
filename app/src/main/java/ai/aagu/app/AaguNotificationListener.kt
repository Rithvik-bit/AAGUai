package ai.aagu.app

import ai.aagu.core.text.AlertPolicy
import ai.aagu.core.text.NotificationText
import ai.aagu.core.text.band
import android.app.Notification
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * Auto-check: reads new notifications from the messaging apps the user turned on, checks the text on
 * this phone, and alerts only on High risk. Message text is never stored, logged or sent anywhere;
 * the policy keeps only text hashes and timestamps in memory.
 *
 * Android 15+ can hide notification text from apps like Aagu (Google's notification assistant marks
 * messages "sensitive"; the listener then receives a system placeholder). Hidden texts are never
 * scored; they are counted so the app can tell the user auto-check cannot see their messages.
 */
class AaguNotificationListener : NotificationListenerService() {

    override fun onListenerConnected() = debug("listener connected")

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val seenAt = System.currentTimeMillis()
        AutoCheckSettings.recordAny(this, seenAt)
        if (!AutoCheckSettings.isAppOn(this, pkg) || AutoCheckSettings.isPaused(this)) return
        AutoCheckSettings.recordMessage(this, seenAt, pkg)
        val n = sbn.notification
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return
        val extras = n.extras ?: return
        val text = NotificationText.pick(
            text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() } ?: emptyList(),
            messages = messagingTexts(extras),
        ) ?: return
        val now = System.currentTimeMillis()
        // Before the duplicate check: every hidden notification carries the same placeholder text.
        if (isSystemPlaceholder(text)) {
            AutoCheckSettings.recordHidden(this, now)
            debug("hidden by system pkg=$pkg")
            return
        }
        if (!policy.firstSighting(text, now)) return
        AutoCheckSettings.recordVisible(this, now)

        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val conversation = "$pkg|${title.orEmpty()}"
        val ctx = applicationContext
        Checker.check(
            text,
            source = "notification",
            sender = title,
            onResult = { r ->
                val band = r.verdict.band(r.assessment.level)
                // Debug builds only: kind of sender and whether it was excused, never the name or number.
                debug("checked pkg=$pkg band=$band sender=${r.verdict.sender?.kind} excused=${ai.aagu.core.text.Reason.SENDER_REGISTERED in r.verdict.reasons}")
                AutoCheckSettings.recordChecked(ctx, System.currentTimeMillis(), band.name)
                if (policy.shouldAlert(band, conversation, System.currentTimeMillis()) && AutoCheckSettings.canAlert(ctx)) {
                    Alerts.postHigh(ctx, text, title, AutoCheckSettings.appLabel(ctx, pkg))
                }
            },
            onError = { e -> debug("check failed: ${e.javaClass.simpleName}") },
        )
    }

    /** Texts of MessagingStyle messages (WhatsApp, Google Messages, Telegram), oldest first. */
    private fun messagingTexts(extras: Bundle): List<String> {
        @Suppress("DEPRECATION")
        val arr: Array<Parcelable> = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        return arr.mapNotNull { (it as? Bundle)?.getCharSequence("text")?.toString() }
    }

    /** Debug builds only, and never message text: package names, bands and errors. */
    private fun debug(msg: String) {
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) Log.d("AaguAuto", msg)
    }

    companion object {
        /** Shared across listener restarts within the process. */
        private val policy = AlertPolicy()

        /** Framework strings the system substitutes for hidden text (looked up, so they match the phone's language). */
        private val PLACEHOLDER_RES = listOf("redacted_notification_message", "notification_hidden_text")

        fun isSystemPlaceholder(text: String): Boolean {
            val sys = Resources.getSystem()
            return PLACEHOLDER_RES.any { name ->
                val id = sys.getIdentifier(name, "string", "android")
                id != 0 && runCatching { sys.getString(id) }.getOrNull()?.trim() == text
            }
        }
    }
}
