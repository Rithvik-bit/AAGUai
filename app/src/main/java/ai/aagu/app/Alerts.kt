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
