package ai.aagu.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
        buildApps()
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
        findViewById<View>(R.id.blind).visibility =
            if (access && AutoCheckSettings.isBlind(this)) View.VISIBLE else View.GONE
        // Detach while syncing so only the user's own taps change the saved pause flag.
        master.setOnCheckedChangeListener(null)
        master.isEnabled = alerts && access
        master.isChecked = alerts && access && !AutoCheckSettings.isPaused(this)
        master.setOnCheckedChangeListener { _, on -> AutoCheckSettings.setPaused(this, !on) }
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
