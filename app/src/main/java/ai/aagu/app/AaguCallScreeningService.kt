package ai.aagu.app

import ai.aagu.core.call.CallerCheck
import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log
import android.annotation.TargetApi

/**
 * Checks incoming callers when the user makes Aagu the phone's caller-screening app.
 *
 * Android calls this only for numbers that are not in the user's contacts. Aagu sees the number,
 * never the call audio. It never blocks or rejects a call: at most it silences the ringer when the
 * user turned that on, and the call still shows in the call log.
 */
@TargetApi(Build.VERSION_CODES.Q)
class AaguCallScreeningService : CallScreeningService() {

    override fun onScreenCall(details: Call.Details) {
        // Android waits for this answer (about 5 s), so respond first and do the rest after.
        val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
        val number = details.handle?.schemeSpecificPart
        val verdict = if (incoming) CallerCheck.check(number) else null
        val silence = verdict != null && verdict.silenceable && CallCheckSettings.silenceRisky(this)

        respondToCall(
            details,
            CallResponse.Builder()
                .setDisallowCall(false)
                .setRejectCall(false)
                .setSkipCallLog(false)
                .setSkipNotification(false)
                .setSilenceCall(silence)
                .build(),
        )
        if (verdict == null) return

        val now = System.currentTimeMillis()
        CallCheckSettings.recordCall(this, now, verdict.band.name)
        Checker.recordEvent(verdict.toEvent(now))
        if (CallCheckSettings.shouldAlert(verdict) && AutoCheckSettings.canAlert(this)) {
            Alerts.postCall(this, verdict, silenced = silence)
        }
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            // Kind and band only: never the number.
            Log.d("AaguCall", "screened ${verdict.kind} -> ${verdict.band}, silenced=$silence")
        }
    }
}
