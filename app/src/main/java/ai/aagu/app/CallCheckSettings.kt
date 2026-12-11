package ai.aagu.app

import ai.aagu.core.call.CallerVerdict
import ai.aagu.core.text.RiskBand
import android.app.role.RoleManager
import android.content.Context
import android.os.Build

/** Caller-check settings and status. Stores flags and times only, never phone numbers. */
object CallCheckSettings {
    private const val PREFS = "call_check"
    private const val KEY_SILENCE = "silence_risky"
    private const val KEY_LAST_CALL = "last_call"
    private const val KEY_LAST_BAND = "last_call_band"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The caller-screening role exists from Android 10. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun roleManager(c: Context): RoleManager? =
        if (supported) c.getSystemService(RoleManager::class.java) else null

    fun isOn(c: Context): Boolean {
        val rm = roleManager(c) ?: return false
        return rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    fun silenceRisky(c: Context) = prefs(c).getBoolean(KEY_SILENCE, false)
    fun setSilenceRisky(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_SILENCE, on).apply()

    /** Alert only for HIGH callers (foreign or hidden numbers); ordinary unknown numbers stay quiet. */
    fun shouldAlert(v: CallerVerdict) = v.band == RiskBand.HIGH

    fun recordCall(c: Context, now: Long, band: String) =
        prefs(c).edit().putLong(KEY_LAST_CALL, now).putString(KEY_LAST_BAND, band).apply()

    fun lastCall(c: Context): Pair<Long, String?> =
        prefs(c).getLong(KEY_LAST_CALL, 0L) to prefs(c).getString(KEY_LAST_BAND, null)
}
