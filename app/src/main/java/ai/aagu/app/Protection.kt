package ai.aagu.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * The grants auto-check needs, in the order the guided setup asks for them. Android lets an app
 * show a one-tap dialog for alerts, the battery exemption and caller check; notification access
 * can only be switched on by the user in Settings, so that step opens Aagu's own switch there.
 */
object Protection {
    enum class Step { ALERTS, ACCESS, BATTERY, CALLS }

    /** Needed for auto-check to run reliably. Caller check is offered too but is optional. */
    val REQUIRED = listOf(Step.ALERTS, Step.ACCESS, Step.BATTERY)

    fun isDone(c: Context, s: Step): Boolean = when (s) {
        Step.ALERTS -> AutoCheckSettings.canAlert(c)
        Step.ACCESS -> AutoCheckSettings.hasNotificationAccess(c)
        Step.BATTERY -> batteryUnrestricted(c)
        Step.CALLS -> !CallCheckSettings.supported || CallCheckSettings.isOn(c)
    }

    fun missing(c: Context): List<Step> = REQUIRED.filterNot { isDone(c, it) }

    /** Steps the guided setup walks through: required ones, then caller check if it can be offered. */
    fun guided(c: Context): List<Step> =
        REQUIRED + if (CallCheckSettings.supported && CallCheckSettings.roleManager(c)?.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING) == true) listOf(Step.CALLS) else emptyList()

    /** True when Android will not put Aagu to sleep in the background (battery optimisation off). */
    fun batteryUnrestricted(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)

    /** One-tap system dialog: "Let Aagu always run in the background?" */
    fun batteryDialog(c: Context): Intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}"))

    /** Fallback list of apps and their battery optimisation, if the dialog is not available. */
    fun batteryList(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun isSamsung() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    /**
     * Samsung's own background limits ("Sleeping apps"). Not a public API: these are the Device care
     * screens on recent One UI versions; untested on a real phone. Callers fall back to App info.
     */
    fun samsungSleepingApps(): List<Intent> = listOf(
        Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
        Intent().setComponent(ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")),
    )
}
