package ai.aagu.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * v0.1 share-to-check screen: receives text from ACTION_SEND or ACTION_PROCESS_TEXT
 * and displays it. Plan step 4: the analyzers and RiskEngine from aagu-core plug in here next.
 * Works fully offline: there is no INTERNET permission.
 */
class CheckActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render(receivedText(intent))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render(receivedText(intent))
    }

    private fun render(text: String?) {
        val pad = dp(20)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        if (text.isNullOrBlank()) {
            column.addView(label(getString(R.string.empty_hint), 18f))
        } else {
            column.addView(label(getString(R.string.received_header), 22f))
            column.addView(label(text, 16f).apply { setTextIsSelectable(true) })
            column.addView(label(getString(R.string.no_model_yet), 14f))
        }
        setContentView(ScrollView(this).apply { addView(column) })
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
