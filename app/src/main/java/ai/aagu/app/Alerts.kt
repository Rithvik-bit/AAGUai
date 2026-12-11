package ai.aagu.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Heads-up alerts for High-risk messages. The alert never shows the message text on the lock screen. */
object Alerts {
    private const val CHANNEL_HIGH = "alerts_high"
    private const val CHANNEL_CALLS = "alerts_calls"
    private const val CALL_ID = 998
    const val ACTION_SHOW = "ai.aagu.app.action.SHOW_ALERT"
    const val EXTRA_TEXT = "ai.aagu.app.extra.TEXT"
    private var nextId = 1000

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_HIGH) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_HIGH, c.getString(R.string.channel_high), NotificationManager.IMPORTANCE_HIGH).apply {
                description = c.getString(R.string.channel_high_desc)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            },
        )
    }

    /** Warns about a risky incoming caller while the phone rings. Never shows the number on the lock screen. */
    fun postCall(c: Context, v: ai.aagu.core.call.CallerVerdict, silenced: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_CALLS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_CALLS, c.getString(R.string.channel_calls), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = c.getString(R.string.channel_calls_desc)
                    lockscreenVisibility = Notification.VISIBILITY_PRIVATE
                },
            )
        }
        val title = when (v.kind) {
            ai.aagu.core.call.CallerKind.FOREIGN -> c.getString(R.string.call_alert_foreign, v.countryCode ?: "?")
            ai.aagu.core.call.CallerKind.HIDDEN -> c.getString(R.string.call_alert_hidden)
            else -> c.getString(R.string.call_alert_unknown)
        }
        val body = c.getString(R.string.call_alert_body) + if (silenced) "\n" + c.getString(R.string.call_alert_silenced) else ""
        val open = Intent(c, AutoCheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(c, CALL_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val public = Notification.Builder(c, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_aagu)
            .setContentTitle(c.getString(R.string.call_alert_public))
            .build()
        val n = Notification.Builder(c, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_stat_aagu)
            .setColor(c.getColor(R.color.risk_high))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .build()
        nm.notify(CALL_ID, n)
    }

    /** A sample alert so the user can check that Aagu's alerts pop up on this phone. */
    fun postTest(c: Context) {
        ensureChannel(c)
        val open = Intent(c, AutoCheckActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(c, 999, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(c, CHANNEL_HIGH)
            .setSmallIcon(R.drawable.ic_stat_aagu)
            .setColor(c.getColor(R.color.risk_high))
            .setContentTitle(c.getString(R.string.alert_test_title))
            .setContentText(c.getString(R.string.alert_test_body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(999, n)
    }

    /** Opens this phone's settings for Aagu's alert channel (pop-up / floating, sound, lock screen). */
    fun channelSettingsIntent(c: Context): Intent =
        Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL_HIGH)

    /** [from] is the conversation title (sender) as the messaging app showed it; [app] its label. */
    @Synchronized
    fun postHigh(c: Context, text: String, from: String?, app: String) {
        ensureChannel(c)
        val id = nextId++
        val open = Intent(c, CheckActivity::class.java)
            .setAction(ACTION_SHOW)
            .putExtra(EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val body = if (from.isNullOrBlank()) c.getString(R.string.alert_body_app, app) else c.getString(R.string.alert_body, from, app)
        val public = Notification.Builder(c, CHANNEL_HIGH)
            .setSmallIcon(R.drawable.ic_stat_aagu)
            .setContentTitle(c.getString(R.string.alert_title))
            .setContentText(c.getString(R.string.alert_public))
            .build()
        val n = Notification.Builder(c, CHANNEL_HIGH)
            .setSmallIcon(R.drawable.ic_stat_aagu)
            .setColor(c.getColor(R.color.risk_high))
            .setContentTitle(c.getString(R.string.alert_title))
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
