package ai.aagu.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.format.DateUtils
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * Auto-check setup: explains what happens, walks through the two system grants (alerts, notification
 * access), and lets the user pause auto-check or turn it off per app.
 */
class AutoCheckActivity : Activity() {

    private lateinit var master: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auto)
        val root = findViewById<View>(R.id.root)
        applyInsets(root)
        styleWordmarks(root)
        Alerts.ensureChannel(this)
        Checker.preload()
        master = findViewById(R.id.master)
        findViewById<Button>(R.id.step1_button).setOnClickListener { allowAlerts() }
        findViewById<Button>(R.id.step2_button).setOnClickListener { openNotificationAccess() }
        findViewById<Button>(R.id.test_alert).setOnClickListener { Alerts.postTest(this) }
        findViewById<View>(R.id.xiaomi).visibility = if (AutoCheckSettings.isXiaomi()) View.VISIBLE else View.GONE
        findViewById<Button>(R.id.xiaomi_autostart).setOnClickListener { openXiaomiAutostart() }
        findViewById<Button>(R.id.xiaomi_battery).setOnClickListener { openAppInfo() }
        findViewById<Button>(R.id.xiaomi_alerts).setOnClickListener {
            if (!launch(Alerts.channelSettingsIntent(this))) openAppInfo()
        }
        buildApps()
        findViewById<Button>(R.id.call_button).setOnClickListener { turnOnCallCheck() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        val alerts = AutoCheckSettings.canAlert(this)
        val access = AutoCheckSettings.hasNotificationAccess(this)
        status(R.id.step1_status, alerts)
        status(R.id.step2_status, access)
        findViewById<Button>(R.id.step1_button).visibility = if (alerts) View.GONE else View.VISIBLE
        findViewById<Button>(R.id.step2_button).setText(if (access) R.string.auto_step2_manage else R.string.auto_step2_button)
        findViewById<Button>(R.id.test_alert).isEnabled = alerts
        if (access) {
            // Ask Android to reconnect the listener in case the phone stopped it in the background.
            runCatching { NotificationListenerService.requestRebind(AutoCheckSettings.listenerComponent(this)) }
        }
        showDiagnostics()
        refreshCalls()
        findViewById<View>(R.id.blind).visibility =
            if (access && AutoCheckSettings.isBlind(this)) View.VISIBLE else View.GONE
        // Detach while syncing so only the user's own taps change the saved pause flag.
        master.setOnCheckedChangeListener(null)
        master.isEnabled = alerts && access
        master.isChecked = alerts && access && !AutoCheckSettings.isPaused(this)
        master.setOnCheckedChangeListener { _, on -> AutoCheckSettings.setPaused(this, !on) }
    }

    private fun ago(t: Long): String {
        val now = System.currentTimeMillis()
        return if (now - t < DateUtils.MINUTE_IN_MILLIS) getString(R.string.just_now)
        else DateUtils.getRelativeTimeSpanString(t, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }

    private fun bandLabel(b: String?) = when (b) {
        "HIGH" -> getString(R.string.band_high)
        "MEDIUM" -> getString(R.string.band_mid)
        else -> getString(R.string.band_low)
    }

    private fun refreshCalls() {
        val status = findViewById<TextView>(R.id.call_status)
        val button = findViewById<Button>(R.id.call_button)
        val silence = findViewById<Switch>(R.id.call_silence)
        val last = findViewById<TextView>(R.id.call_last)
        if (!CallCheckSettings.supported) {
            status.setText(R.string.call_status_unsupported)
            button.visibility = View.GONE
            silence.visibility = View.GONE
            last.visibility = View.GONE
            return
        }
        val on = CallCheckSettings.isOn(this)
        status.setText(if (on) R.string.call_status_on else R.string.call_status_off)
        status.setTextColor(getColor(if (on) R.color.risk_low else R.color.ink2))
        button.setText(if (on) R.string.call_button_manage else R.string.call_button_on)
        silence.setOnCheckedChangeListener(null)
        silence.isEnabled = on
        silence.isChecked = CallCheckSettings.silenceRisky(this)
        silence.setOnCheckedChangeListener { _, v -> CallCheckSettings.setSilenceRisky(this, v) }
        val (t, band) = CallCheckSettings.lastCall(this)
        last.text = if (t == 0L) getString(R.string.call_last_none) else getString(R.string.call_last, ago(t), bandLabel(band))
    }

    private fun turnOnCallCheck() {
        val rm = CallCheckSettings.roleManager(this) ?: return
        if (CallCheckSettings.isOn(this) || !rm.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING)) {
            // Already on (or the phone hides the role): the user changes it in Default apps.
            if (!launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) openAppInfo()
            return
        }
        try {
            startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING), 2)
        } catch (_: Exception) {
            if (!launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))) openAppInfo()
        }
    }

    private fun showDiagnostics() {
        val d = AutoCheckSettings.diagnostics(this)
        val band = bandLabel(d.lastBand)
        val lines = listOf(
            if (d.lastAny == 0L) getString(R.string.auto_status_any_none) else getString(R.string.auto_status_any, ago(d.lastAny)),
            if (d.lastMessage == 0L) getString(R.string.auto_status_msg_none)
            else getString(R.string.auto_status_msg, ago(d.lastMessage), AutoCheckSettings.appLabel(this, d.lastMessagePkg.orEmpty())),
            if (d.lastChecked == 0L) getString(R.string.auto_status_checked_none) else getString(R.string.auto_status_checked, ago(d.lastChecked), band),
        )
        findViewById<TextView>(R.id.status_lines).text = lines.joinToString("\n")
    }

    private fun openXiaomiAutostart() {
        val candidates = listOf(
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent().setClassName("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
        )
        if (candidates.none { launch(it) }) openAppInfo()
    }

    private fun openAppInfo() {
        launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun status(id: Int, done: Boolean) {
        findViewById<TextView>(id).apply {
            setText(if (done) R.string.auto_done else R.string.auto_not_yet)
            setTextColor(getColor(if (done) R.color.risk_low else R.color.ink2))
        }
    }

    private fun allowAlerts() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("auto_check", MODE_PRIVATE).getBoolean("asked_post", false)
        ) {
            getSharedPreferences("auto_check", MODE_PRIVATE).edit().putBoolean("asked_post", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else {
            // Already asked once (Android shows the dialog at most twice) or blocked in settings.
            launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    private fun openNotificationAccess() {
        val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, AutoCheckSettings.listenerComponent(this).flattenToString())
        } else null
        if (detail == null || !launch(detail)) launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun buildApps() {
        val box = findViewById<LinearLayout>(R.id.apps)
        val apps = AutoCheckSettings.installedApps(this)
        if (apps.isEmpty()) {
            box.addView(TextView(this).apply {
                setText(R.string.auto_no_apps)
                textSize = 15f
                setTextColor(getColor(R.color.ink2))
            })
            return
        }
        apps.forEach { (pkg, label) ->
            box.addView(
                Switch(this).apply {
                    text = label
                    textSize = 16f
                    setTextColor(getColor(R.color.navy))
                    minHeight = dp(48)
                    isChecked = AutoCheckSettings.isAppOn(this@AutoCheckActivity, pkg)
                    setOnCheckedChangeListener { _, on -> AutoCheckSettings.setAppOn(this@AutoCheckActivity, pkg, on) }
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
            )
        }
    }

    private fun launch(i: Intent): Boolean = try {
        startActivity(i)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false // some phones protect their settings screens
    }

    private fun styleWordmarks(v: View) {
        if (v is TextView && v.id == R.id.wordmark) {
            v.text = SpannableString("AAGU AI").apply {
                setSpan(ForegroundColorSpan(getColor(R.color.blue)), 5, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) styleWordmarks(v.getChildAt(i))
    }

    private fun applyInsets(root: View) {
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
