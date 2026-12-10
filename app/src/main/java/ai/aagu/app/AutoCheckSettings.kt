package ai.aagu.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.app.NotificationManager

/**
 * Auto-check settings and status. Stored in SharedPreferences: only on/off flags and package
 * names, never message text.
 */
object AutoCheckSettings {
    /** Messaging apps Aagu may check, in display order. Each is also listed in the manifest's <queries>. */
    val SUPPORTED = listOf(
        "com.google.android.apps.messaging", // Google Messages
        "com.samsung.android.messaging",     // Samsung Messages
        "com.android.mms",                   // stock / Xiaomi Messages
        "com.whatsapp",
        "com.whatsapp.w4b",                  // WhatsApp Business
        "org.telegram.messenger",
        "com.truecaller",
        "com.google.android.gm",             // Gmail
        "org.thoughtcrime.securesms",        // Signal
        "com.instagram.android",
        "com.facebook.orca",                 // Messenger
    )

    private const val PREFS = "auto_check"
    private const val KEY_PAUSED = "paused"
    private const val KEY_APPS_OFF = "apps_off"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isPaused(c: Context) = prefs(c).getBoolean(KEY_PAUSED, false)
    fun setPaused(c: Context, paused: Boolean) = prefs(c).edit().putBoolean(KEY_PAUSED, paused).apply()

    fun isAppOn(c: Context, pkg: String) = pkg in SUPPORTED && pkg !in prefs(c).getStringSet(KEY_APPS_OFF, emptySet())!!
    fun setAppOn(c: Context, pkg: String, on: Boolean) {
        val off = prefs(c).getStringSet(KEY_APPS_OFF, emptySet())!!.toMutableSet()
        if (on) off.remove(pkg) else off.add(pkg)
        prefs(c).edit().putStringSet(KEY_APPS_OFF, off).apply()
    }

    /** Supported apps installed on this phone, with their labels. */
    fun installedApps(c: Context): List<Pair<String, String>> = SUPPORTED.mapNotNull { pkg ->
        try {
            val info = c.packageManager.getApplicationInfo(pkg, 0)
            pkg to c.packageManager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    fun appLabel(c: Context, pkg: String): String = installedApps(c).firstOrNull { it.first == pkg }?.second ?: pkg

    fun listenerComponent(c: Context) = ComponentName(c, AaguNotificationListener::class.java)

    /** True once the user has granted Aagu notification access in system settings. */
    fun hasNotificationAccess(c: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return c.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listenerComponent(c))
        }
        val flat = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: return false
        return flat.split(':').any { ComponentName.unflattenFromString(it) == listenerComponent(c) }
    }

    /** True if Aagu may post alerts (runtime permission on Android 13+, and not blocked in settings). */
    fun canAlert(c: Context): Boolean = c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun isActive(c: Context) = hasNotificationAccess(c) && canAlert(c) && !isPaused(c)

    // Visibility of message text. Only timestamps are stored, never text.
    private const val KEY_LAST_HIDDEN = "last_hidden"
    private const val KEY_LAST_VISIBLE = "last_visible"

    fun recordHidden(c: Context, now: Long) = prefs(c).edit().putLong(KEY_LAST_HIDDEN, now).apply()
    fun recordVisible(c: Context, now: Long) = prefs(c).edit().putLong(KEY_LAST_VISIBLE, now).apply()

    /**
     * True when the most recent message notification Aagu saw had its text hidden by Android
     * (sensitive-notification protection), so auto-check cannot actually see messages.
     */
    fun isBlind(c: Context): Boolean {
        val hidden = prefs(c).getLong(KEY_LAST_HIDDEN, 0L)
        return hidden > 0L && hidden > prefs(c).getLong(KEY_LAST_VISIBLE, 0L)
    }
}
