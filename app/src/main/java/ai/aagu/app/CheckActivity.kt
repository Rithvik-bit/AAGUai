package ai.aagu.app

import ai.aagu.core.RiskLevel
import ai.aagu.core.text.Reason
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Share-to-check screen: receives text from ACTION_SEND or ACTION_PROCESS_TEXT, scores it on the
 * phone with aagu1.o and shows the verdict with reasons. Placeholder UI: the branded interface
 * replaces this view later; the [Checker] flow stays.
 */
class CheckActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Checker.preload()
        handle(receivedText(intent))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(receivedText(intent))
    }

    private fun handle(text: String?) {
        if (text.isNullOrBlank()) {
            show(listOf(label(getString(R.string.empty_hint), 18f)))
            return
        }
        show(listOf(label(getString(R.string.checking), 18f), quote(text)))
        Checker.check(
            text,
            onResult = { r -> runOnUiThread { if (!isFinishing) showResult(text, r) } },
            onError = { runOnUiThread { show(listOf(label(getString(R.string.check_failed), 18f), quote(text))) } },
        )
    }

    private fun showResult(text: String, r: Checker.Result) {
        val scam = r.verdict.isSuspicious
        val headline = label(getString(if (scam) R.string.verdict_scam else R.string.verdict_ok), 24f).apply {
            setTextColor(if (scam) Color.rgb(176, 0, 32) else Color.rgb(0, 110, 60))
        }
        val views = mutableListOf(headline)
        if (r.verdict.reasons.isNotEmpty()) {
            views += label(getString(R.string.reasons_header), 16f)
            r.verdict.reasons.forEach { views += label("• " + reasonText(it), 16f) }
        }
        if (r.assessment.level >= RiskLevel.HIGH) views += label(getString(R.string.helpline), 16f)
        views += quote(text)
        views += label(getString(R.string.footer, r.verdict.modelName, (r.verdict.score * 100).toInt()), 12f)
        show(views)
    }

    private fun reasonText(reason: Reason): String = getString(
        when (reason) {
            Reason.SCAM_WORDING -> R.string.reason_scam_wording
            Reason.LINK_LOOKALIKE -> R.string.reason_link_lookalike
            Reason.LINK_SHORTENED -> R.string.reason_link_shortened
            Reason.LINK_IP -> R.string.reason_link_ip
            Reason.LINK_APK -> R.string.reason_link_apk
            Reason.LINK_CHEAP_DOMAIN -> R.string.reason_link_cheap_domain
            Reason.LINK_UNKNOWN -> R.string.reason_link_unknown
            Reason.MOBILE_NUMBER -> R.string.reason_mobile_number
            Reason.LINK_OFFICIAL -> R.string.reason_link_official
        },
    )

    private fun show(views: List<TextView>) {
        val pad = dp(20)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        views.forEach(column::addView)
        setContentView(ScrollView(this).apply { addView(column) })
    }

    private fun quote(text: String) = label(text, 15f).apply {
        setTextIsSelectable(true)
        setBackgroundColor(Color.rgb(245, 245, 245))
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    private fun label(value: String, sizeSp: Float) = TextView(this).apply {
        this.text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setPadding(0, 0, 0, dp(12))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        fun receivedText(intent: Intent?): String? = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> null
        }
    }
}
