package ai.aagu.app

import ai.aagu.core.text.Reason
import ai.aagu.core.text.RiskBand
import ai.aagu.core.text.band
import ai.aagu.core.text.meterPosition
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The whole v0.2 app: one screen with three states, branded from design/landing/index.html.
 *  - HOME: paste box, how to share, languages, privacy, 1930 help (launcher entry).
 *  - CHECKING: the message and three checks ticking in (a deliberate short pause).
 *  - RESULT: Low / Medium / High verdict, meter, reasons, what to do, the message.
 * Share (ACTION_SEND) and text selection (ACTION_PROCESS_TEXT) jump straight to CHECKING.
 * Everything runs on the phone: the app has no INTERNET permission.
 */
class CheckActivity : Activity() {

    private enum class State { HOME, CHECKING, RESULT }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var home: View
    private lateinit var checking: View
    private lateinit var result: ScrollView
    private lateinit var input: EditText
    private var state = State.HOME
    /** True when opened from share/select: "Done" and Back then return to the other app. */
    private var fromOutside = false
    /** Ignores results from a check the user has already left. */
    private var token = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_check)
        // Android writes the Recents thumbnail to disk; keep checked message text out of it.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        Checker.preload()
        home = findViewById(R.id.home)
        checking = findViewById(R.id.checking)
        result = findViewById(R.id.result)
        input = findViewById(R.id.input)
        val root = findViewById<View>(R.id.root)
        applyInsets(root)
        styleWordmarks(root)
        buildChips()
        wireHome()
        wireResult()
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    @Deprecated("Fine on our minSdk; avoids an AndroidX dependency.")
    override fun onBackPressed() {
        if (state == State.HOME || fromOutside) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        } else {
            show(State.HOME)
        }
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun handle(intent: Intent?) {
        val text = receivedText(intent)
        if (text.isNullOrBlank()) {
            fromOutside = false
            show(State.HOME)
        } else {
            fromOutside = true
            startCheck(text)
        }
    }

    // ---------------------------------------------------------------- home

    private fun wireHome() {
        val check = findViewById<Button>(R.id.check)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                check.isEnabled = !s.isNullOrBlank()
            }
        })
        check.setOnClickListener {
            val text = input.text.toString()
            if (text.isNotBlank()) {
                hideKeyboard()
                fromOutside = false
                startCheck(text)
            }
        }
        findViewById<Button>(R.id.home_call).setOnClickListener { dial1930() }
        findViewById<Button>(R.id.home_report).setOnClickListener { openReport() }
        findViewById<Button>(R.id.auto_button).setOnClickListener {
            // Anything missing: go straight into the guided setup.
            startActivity(
                Intent(this, AutoCheckActivity::class.java)
                    .putExtra(AutoCheckActivity.EXTRA_GUIDE, Protection.missing(this).isNotEmpty()),
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val on = AutoCheckSettings.isActive(this)
        if (on) runCatching {
            android.service.notification.NotificationListenerService.requestRebind(AutoCheckSettings.listenerComponent(this))
        }
        val missing = Protection.missing(this)
        findViewById<TextView>(R.id.auto_status).setText(
            when {
                on && AutoCheckSettings.isBlind(this) -> R.string.home_auto_blind
                on && missing.isEmpty() -> R.string.home_auto_on
                on -> R.string.home_auto_needs_battery
                Protection.Step.ACCESS in missing -> R.string.home_auto_off
                else -> R.string.home_auto_partial
            },
        )
        findViewById<Button>(R.id.auto_button).setText(if (missing.isEmpty()) R.string.home_auto_manage else R.string.home_protect)
    }

    private fun buildChips() {
        val box = findViewById<LinearLayout>(R.id.chips)
        val labels = listOf(R.string.lang_en, R.string.lang_hinglish, R.string.lang_te_latn, R.string.lang_te)
        // Two per row keeps long labels readable on 360 dp phones.
        labels.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEach { id ->
                row.addView(
                    TextView(this, null, 0, R.style.Aagu_Chip).apply { setText(id) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        .apply { setMargins(0, 0, dp(8), dp(8)) },
                )
            }
            box.addView(row)
        }
    }

    // ---------------------------------------------------------------- checking

    private fun startCheck(text: String) {
        val my = ++token
        findViewById<TextView>(R.id.checking_msg).text = text
        val list = findViewById<LinearLayout>(R.id.checklist).apply { removeAllViews() }
        val dots = listOf(R.string.check_words, R.string.check_link, R.string.check_numbers).map { addCheckRow(list, it) }
        show(State.CHECKING)

        val started = System.currentTimeMillis()
        val pause = if (animationsOff()) 0L else STEP_MS * dots.size
        dots.forEachIndexed { i, dot ->
            ui.postDelayed({ if (my == token) dot.setBackgroundResource(R.drawable.bg_dot_on) }, STEP_MS * (i + 1) - 120)
        }

        Checker.check(
            text,
            onResult = { r ->
                val wait = (pause - (System.currentTimeMillis() - started)).coerceAtLeast(0)
                ui.postDelayed({ if (my == token && !isFinishing) showResult(text, r) }, wait)
            },
            onError = {
                ui.post {
                    if (my == token && !isFinishing) findViewById<TextView>(R.id.checking_msg).setText(R.string.check_failed)
                }
            },
        )
    }

    private fun addCheckRow(list: LinearLayout, label: Int): View {
        val dot = View(this).apply { setBackgroundResource(R.drawable.bg_dot_off) }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
            addView(dot, LinearLayout.LayoutParams(dp(16), dp(16)))
            addView(TextView(this@CheckActivity).apply {
                setText(label)
                textSize = 16f
                setTextColor(getColor(R.color.navy))
                setPadding(dp(12), 0, 0, 0)
            })
        }
        list.addView(row)
        return dot
    }

    // ---------------------------------------------------------------- result

    private fun wireResult() {
        findViewById<Button>(R.id.again).setOnClickListener {
            input.setText("")
            fromOutside = false
            show(State.HOME)
            input.requestFocus()
        }
        findViewById<Button>(R.id.done).setOnClickListener { if (fromOutside) finish() else show(State.HOME) }
        findViewById<Button>(R.id.result_call).setOnClickListener { dial1930() }
        findViewById<Button>(R.id.result_report).setOnClickListener { openReport() }
    }

    private fun showResult(text: String, r: Checker.Result) {
        val band = r.verdict.band(r.assessment.level)
        val look = when (band) {
            RiskBand.HIGH -> Look(R.string.band_high, R.drawable.bg_verdict_high, R.color.risk_high_ink, R.color.risk_high, R.string.next_high)
            RiskBand.MEDIUM -> Look(R.string.band_mid, R.drawable.bg_verdict_mid, R.color.risk_mid_ink, R.color.risk_mid_ink, R.string.next_mid)
            RiskBand.LOW -> Look(R.string.band_low, R.drawable.bg_verdict_low, R.color.risk_low_ink, R.color.risk_low, R.string.next_low)
        }
        val verdict = findViewById<View>(R.id.verdict)
        verdict.setBackgroundResource(look.bg)
        findViewById<TextView>(R.id.verdict_title).apply {
            setText(look.title)
            setTextColor(getColor(look.titleColor))
        }
        listOf(R.id.meter_low, R.id.meter_mid, R.id.meter_high).forEach { findViewById<TextView>(it).setTextColor(getColor(look.ink)) }
        verdict.contentDescription = getString(R.string.risk_a11y, getString(look.title), (r.verdict.score * 100).toInt())

        val reasons = findViewById<LinearLayout>(R.id.reasons).apply { removeAllViews() }
        val shown = r.verdict.reasons.filter { band != RiskBand.LOW || it == Reason.LINK_OFFICIAL || it == Reason.SENDER_REGISTERED }
        if (shown.isEmpty()) {
            reasons.addView(bodyText(getString(R.string.no_reasons)))
        } else {
            shown.forEach { reasons.addView(reasonRow(reasonText(it), warning = it != Reason.LINK_OFFICIAL && it != Reason.SENDER_REGISTERED)) }
        }

        findViewById<TextView>(R.id.next_body).setText(look.next)
        findViewById<View>(R.id.help_actions).visibility = if (band == RiskBand.HIGH) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.result_msg).text = text
        findViewById<TextView>(R.id.footer).text = getString(R.string.footer, r.verdict.modelName)
        findViewById<Button>(R.id.done).visibility = if (fromOutside) View.VISIBLE else View.GONE
        show(State.RESULT)
        result.scrollTo(0, 0)
        placeThumb(meterPosition(band, r.verdict.score))
    }

    /** Runs after the now-visible result screen is laid out, so the meter has its real width. */
    private fun placeThumb(position: Float) {
        val meter = findViewById<View>(R.id.meter)
        val thumb = findViewById<View>(R.id.meter_thumb)
        thumb.animate().cancel()
        thumb.translationX = 0f
        meter.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                if (meter.width == 0) return
                meter.viewTreeObserver.removeOnGlobalLayoutListener(this)
                val x = (meter.width - thumb.width) * position
                if (animationsOff()) thumb.translationX = x
                else thumb.animate().translationX(x).setDuration(700).setStartDelay(150).start()
            }
        })
        meter.requestLayout()
    }

    private fun reasonRow(text: String, warning: Boolean): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        setPadding(0, dp(6), 0, dp(6))
        val mark = TextView(this@CheckActivity).apply {
            this.text = if (warning) "!" else "✓"
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, 0, 0, 0)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.white))
            setBackgroundResource(R.drawable.bg_reason_high)
            if (!warning) background.mutate().setTint(getColor(R.color.risk_low))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        addView(mark, LinearLayout.LayoutParams(dp(22), dp(22)).apply { topMargin = dp(1) })
        addView(
            bodyText(text).apply { setPadding(dp(10), 0, 0, 0) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
    }

    private fun bodyText(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
        setTextColor(getColor(R.color.navy))
        setLineSpacing(0f, 1.25f)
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
            Reason.SENDER_REGISTERED -> R.string.reason_sender_registered
            Reason.WORDING_BORDERLINE -> R.string.reason_wording_borderline
            Reason.SENDER_LINK_MISMATCH -> R.string.reason_sender_link_mismatch
            Reason.MOBILE_SENDER_OFFICIAL_CLAIM -> R.string.reason_mobile_sender_claim
        },
    )

    // ---------------------------------------------------------------- shared

    private fun show(next: State) {
        if (state == State.CHECKING && next != State.CHECKING) ui.removeCallbacksAndMessages(null)
        if (next == State.HOME) token++
        state = next
        home.visibility = if (next == State.HOME) View.VISIBLE else View.GONE
        checking.visibility = if (next == State.CHECKING) View.VISIBLE else View.GONE
        result.visibility = if (next == State.RESULT) View.VISIBLE else View.GONE
    }

    private fun dial1930() = launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:1930")))

    /** Opens the official portal in the user's browser; Aagu itself never goes online. */
    private fun openReport() = launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://cybercrime.gov.in")))

    private fun launch(i: Intent) {
        try {
            startActivity(i)
        } catch (_: ActivityNotFoundException) {
            // No dialer or browser: the number and the site stay visible on screen.
        }
    }

    private fun hideKeyboard() {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(input.windowToken, 0)
    }

    private fun animationsOff(): Boolean =
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** "AAGU AI" with AI in brand blue, in every included brand bar. */
    private fun styleWordmarks(v: View) {
        if (v is TextView && v.id == R.id.wordmark) {
            v.text = SpannableString("AAGU AI").apply {
                setSpan(ForegroundColorSpan(getColor(R.color.blue)), 5, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) styleWordmarks(v.getChildAt(i))
    }

    /** targetSdk 35 draws edge to edge: keep content clear of the status bar, nav bar and keyboard. */
    private fun applyInsets(root: View) {
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private data class Look(val title: Int, val bg: Int, val ink: Int, val titleColor: Int, val next: Int)

    companion object {
        private const val STEP_MS = 380L

        fun receivedText(intent: Intent?): String? = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Alerts.ACTION_SHOW -> intent.getStringExtra(Alerts.EXTRA_TEXT)
            else -> null
        }
    }
}
