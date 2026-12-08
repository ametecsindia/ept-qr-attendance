package com.ametecs.smartept.qr

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** SmartEPT design tokens — the same palette as the SmartEPT web console and agent (07-Nov-2026). */
object C {
    const val NAVY = 0xFF0B1F33.toInt()      // header / hero
    const val NAVY2 = 0xFF00557F.toInt()     // accent, deep
    const val TEAL = 0xFF006699.toInt()      // accent (buttons, active tab, icons)
    const val TEAL2 = 0xFF2E86B8.toInt()     // accent, light (gradients only)
    const val MINT = 0xFFE8F2F7.toInt()      // accent, weak (icon chips, selected)
    const val BG = 0xFFF5F7F9.toInt()        // canvas
    const val INK = 0xFF14212E.toInt()       // titles, values
    const val INK2 = 0xFF34414D.toInt()      // body text
    const val SLATE = 0xFF5B6875.toInt()     // captions, secondary lines
    const val MUTED = 0xFF5B6875.toInt()     // ponytail: same as SLATE — no light-grey text anywhere
    const val HINT = 0xFF8A96A3.toInt()      // input hints only
    const val LINE = 0xFFDCE3EA.toInt()
    const val ON_DARK = 0xD9FFFFFF.toInt()   // secondary text on navy
    const val WHITE = Color.WHITE
    const val RED = 0xFFC0392B.toInt()
    const val RED_SOFT = 0xFFFBE9E7.toInt()
    const val AMBER = 0xFF8A5A00.toInt()
    const val AMBER_SOFT = 0xFFFDF3DC.toInt()
    const val GREEN = 0xFF17744A.toInt()
    const val GREEN_SOFT = 0xFFE3F3EA.toInt()
}

/**
 * The ONE type scale for the whole app (sp), system font (Roboto) only. Weight: regular for text, medium for titles and
 * values — never bold, never light. Every text uses one of these sizes.
 */
object F {
    const val XL = 28f       // hero clock, result time
    const val DISPLAY = 22f  // approval code, home clock
    const val H1 = 18f       // screen titles
    const val H2 = 15f       // card and section titles
    const val VALUE = 14f    // figures, list row titles, inputs
    const val BODY = 13f     // normal text, buttons
    const val SMALL = 11.5f  // captions, secondary lines
    const val LABEL = 10.5f  // chips, bottom bar
}

/**
 * 07-Nov-2026 (Ejaz): zoom for people who need bigger text, like a browser — pinch on any screen, or Profile → Text size.
 * One multiplier on the whole type scale, saved on the phone. Android's own Settings → Font size still applies on top.
 */
object Zoom {
    val steps = floatArrayOf(1f, 1.15f, 1.3f, 1.5f, 1.75f)
    val names = arrayOf("Normal (100%)", "Large (115%)", "Larger (130%)", "Extra large (150%)", "Largest (175%)")
    private var cached: Float? = null
    fun scale(ctx: Context): Float = cached ?: ctx.getSharedPreferences("eptqr_v1", Context.MODE_PRIVATE).getFloat("zoom", 1f).also { cached = it }
    fun set(ctx: Context, v: Float) { cached = v; ctx.getSharedPreferences("eptqr_v1", Context.MODE_PRIVATE).edit().putFloat("zoom", v).apply() }
    fun index(ctx: Context) = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - scale(ctx)) } ?: 0
}

private val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
@Suppress("UnusedReceiverParameter")
fun Context.font(isBold: Boolean): Typeface = if (isBold) medium else regular

fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun round(color: Int, radius: Float, stroke: Int = 0, strokeW: Int = 0) = GradientDrawable().apply {
    setColor(color); setCornerRadius(radius); if (strokeW > 0) setStroke(strokeW, stroke)
}

fun gradient(a: Int, b: Int, radius: Float = 0f, o: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR) =
    GradientDrawable(o, intArrayOf(a, b)).apply { setCornerRadius(radius) }

fun ripple(content: Drawable, color: Int = 0x22000000) = RippleDrawable(ColorStateList.valueOf(color), content, content)

/** Adds a child to a LinearLayout with size, margins and weight in one call. */
fun <T : View> LinearLayout.add(v: T, w: Int = MATCH, h: Int = WRAP, top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0, weight: Float = 0f): T {
    addView(v, LinearLayout.LayoutParams(w, h, weight).apply {
        topMargin = context.dp(top); bottomMargin = context.dp(bottom); marginStart = context.dp(start); marginEnd = context.dp(end)
    })
    return v
}

fun Context.vbox(pad: Int = 0, gravity: Int = Gravity.NO_GRAVITY) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; setPadding(dp(pad), dp(pad), dp(pad), dp(pad)); setGravity(gravity)
}

fun Context.hbox(gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setGravity(gravity) }

fun Context.text(s: CharSequence, size: Float = F.BODY, color: Int = C.INK, isBold: Boolean = false, gravity: Int = Gravity.NO_GRAVITY) =
    TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size * Zoom.scale(this@text)); setTextColor(color); typeface = font(isBold); setGravity(gravity)
        setLineSpacing(0f, 1.15f); includeFontPadding = false
    }

/**
 * 07-Nov-2026 (Ejaz): lists never run on down the screen — a log is a header line (title, a short summary, chevron)
 * that opens and closes on tap. The open/closed choice is kept by key while the app runs, so a live refresh keeps it.
 */
object Fold { val state = mutableMapOf<String, Boolean>() }

fun Context.collapsible(key: String, title: String, summary: String?, @Suppress("UNUSED_PARAMETER") openByDefault: Boolean = false, content: LinearLayout.() -> Unit) = vbox().apply {
    // 07-Nov-2026 (Ejaz): always closed at first; the Expand / Collapse button (or the whole row) opens and closes it.
    val open = Fold.state[key] ?: false
    val body = vbox().apply { content(); visibility = if (open) View.VISIBLE else View.GONE }
    val word = text(if (open) "Collapse" else "Expand", F.SMALL, C.TEAL, true)
    val chev = icon(R.drawable.ic_chevron, C.TEAL, 14).apply { rotation = if (open) 180f else 0f }
    val btn = hbox().apply {
        background = round(C.MINT, dp(99).toFloat()); setPadding(dp(10), dp(4), dp(8), dp(4))
        add(word, w = WRAP, end = 3); add(chev, w = dp(14), h = dp(14))
    }
    add(hbox().apply {
        setPadding(dp(12), dp(10), dp(10), dp(10)); isClickable = true
        background = ripple(android.graphics.drawable.ColorDrawable(0), 0x110E2747)
        add(vbox().apply {
            add(text(title, F.BODY, C.INK, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            summary?.let { add(text(it, F.SMALL, C.SLATE).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, top = 1) }
        }, w = 0, weight = 1f, end = 8)
        add(btn, w = WRAP)
        setOnClickListener {
            val o = body.visibility != View.VISIBLE
            Fold.state[key] = o
            body.visibility = if (o) View.VISIBLE else View.GONE
            word.text = if (o) "Collapse" else "Expand"
            chev.animate().rotation(if (o) 180f else 0f).setDuration(150).start()
        }
    })
    add(body)
}

/** Small section label above a card ("This phone", "Settings"). */
fun Context.label(s: String, color: Int = C.SLATE) = text(s, F.SMALL, color, true)

fun Context.icon(res: Int, color: Int, size: Int = 22) = ImageView(this).apply {
    setImageResource(res); setColorFilter(color); layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

/** Stat block used on every summary card: icon on top, the value, a small caption below. Text wraps, never cuts off. */
fun Context.stat(ic: Int, value: String, caption: String, accent: Int = C.NAVY) = vbox(gravity = Gravity.CENTER_HORIZONTAL).apply {
    background = round(C.BG, dp(14).toFloat()); setPadding(dp(6), dp(12), dp(6), dp(12))
    add(LinearLayout(context).apply {
        setGravity(Gravity.CENTER); background = round(C.WHITE, dp(99).toFloat())
        add(icon(ic, accent, 18), w = dp(18), h = dp(18))
    }, w = dp(34), h = dp(34))
    add(text(value, F.VALUE, C.INK, true, Gravity.CENTER), w = MATCH, top = 8)
    add(text(caption, F.SMALL, C.SLATE, gravity = Gravity.CENTER), w = MATCH, top = 2)
}

/** Row of stat blocks with equal widths and even gaps. */
fun Context.statRow(items: List<View>) = hbox(Gravity.TOP).apply {
    items.forEachIndexed { i, v -> add(v, w = 0, weight = 1f, end = if (i < items.size - 1) 8 else 0) }
}

/** Section/card title with its icon. */
fun Context.sectionTitle(ic: Int, title: String, sub: String? = null) = hbox(Gravity.CENTER_VERTICAL).apply {
    add(LinearLayout(context).apply {
        setGravity(Gravity.CENTER); background = round(C.MINT, dp(10).toFloat())
        add(icon(ic, C.TEAL, 18), w = dp(18), h = dp(18))
    }, w = dp(32), h = dp(32), end = 10)
    add(vbox().apply {
        add(text(title, F.H2, C.INK, true))
        sub?.let { add(text(it, F.SMALL, C.SLATE), top = 1) }
    }, w = 0, weight = 1f)
}

/** White rounded card with a soft hairline. */
fun Context.card(pad: Int = 18) = vbox(pad).apply { background = round(C.WHITE, dp(20).toFloat(), C.LINE, dp(1)); elevation = dp(1).toFloat() }

fun Context.button(label: String, kind: String = "primary", onClick: (View) -> Unit) = text(label, F.BODY, isBold = true, gravity = Gravity.CENTER).apply {
    val r = dp(12).toFloat()
    val (bgd, fg) = when (kind) {
        "primary" -> round(C.TEAL, r) to C.WHITE
        "navy" -> round(C.NAVY, r) to C.WHITE
        "light" -> round(0x26FFFFFF, r, 0x40FFFFFF, dp(1)) to C.WHITE
        "danger" -> round(C.RED_SOFT, r) to C.RED
        else -> round(C.WHITE, r, C.LINE, dp(1)) to C.NAVY
    }
    background = ripple(bgd, if (fg == C.WHITE) 0x33FFFFFF else 0x220E2747)
    setTextColor(fg); minHeight = dp(50); setPadding(dp(18), dp(13), dp(18), dp(13))
    isClickable = true; setOnClickListener(onClick)
}

fun Context.chip(s: String, fg: Int, bgc: Int) = text(s, F.LABEL, fg, true).apply {
    background = round(bgc, dp(99).toFloat()); setPadding(dp(10), dp(4), dp(10), dp(4))
}

fun Context.statusChip(status: String) = when (status) {
    "approved" -> chip("Approved", C.GREEN, C.GREEN_SOFT)
    "rejected" -> chip("Rejected", C.RED, C.RED_SOFT)
    "pending" -> chip("Pending", C.AMBER, C.AMBER_SOFT)
    "revoked", "cancelled" -> chip(status.replaceFirstChar { it.uppercase() }, C.SLATE, C.BG)
    else -> chip(status, C.SLATE, C.BG)
}

fun Context.input(hint: String, type: Int = InputType.TYPE_CLASS_TEXT, value: String = "") = EditText(this).apply {
    this.hint = hint; inputType = type; setText(value); setSingleLine(type and InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, F.VALUE * Zoom.scale(this@input)); typeface = font(false); setTextColor(C.INK); setHintTextColor(C.HINT)
    background = round(C.BG, dp(14).toFloat(), C.LINE, dp(1)); setPadding(dp(16), dp(14), dp(16), dp(14))
    setOnFocusChangeListener { _, f -> background = round(if (f) C.WHITE else C.BG, dp(14).toFloat(), if (f) C.TEAL else C.LINE, dp(if (f) 2 else 1)) }
}

/** Label + field stacked. */
fun Context.field(caption: String, v: View) = vbox().apply {
    add(text(caption, F.SMALL, C.SLATE, true), bottom = 6); add(v)
}

/** Initials in a gradient circle. */
fun Context.avatar(name: String, size: Int = 46, light: Boolean = false) = text(
    name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "Q" },
    size / 2.8f / Zoom.scale(this), if (light) C.NAVY else C.WHITE, true, Gravity.CENTER // fixed circle: initials don't zoom
).apply {
    background = if (light) round(C.WHITE, dp(size).toFloat()) else gradient(C.TEAL2, C.TEAL, dp(size).toFloat())
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

/** "Powered by" + Ametecs logo — the bottom of every screen (same logo file as the SmartEPT Admin app). */
fun Context.poweredBy(bg: Int = C.WHITE) = hbox(Gravity.CENTER).apply {
    setBackgroundColor(bg); setPadding(0, dp(6), 0, dp(6))
    add(text("Powered by", F.LABEL, C.SLATE), w = WRAP, end = 6)
    add(ImageView(context).apply { setImageResource(R.drawable.logo_ametecs_on_light); adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER },
        w = WRAP, h = dp(13))
}

/**
 * 09-Nov-2026 (Play Store, targetSdk 36): Android 15+ draws every app edge-to-edge and ignores
 * statusBarColor / navigationBarColor. So on those phones the screen is padded clear of the status bar,
 * navigation bar, camera cut-out and keyboard, and those strips are painted in the colours the screen asks for.
 * Android 14 and older keep the classic coloured bars.
 */
private class BarsBackground : Drawable() {
    var top = 0; var bottom = 0; var topColor = C.NAVY; var bottomColor = C.WHITE
    private val p = Paint()
    override fun draw(c: Canvas) {
        val b = bounds
        p.color = topColor; c.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), (b.top + top).toFloat(), p)
        p.color = bottomColor; c.drawRect(b.left.toFloat(), (b.bottom - bottom).toFloat(), b.right.toFloat(), b.bottom.toFloat(), p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

private fun Activity.bars(): BarsBackground? {
    if (android.os.Build.VERSION.SDK_INT < 35) return null
    val root = findViewById<View>(android.R.id.content) ?: return null
    (root.background as? BarsBackground)?.let { return it }
    val bg = BarsBackground()
    root.background = bg
    root.setOnApplyWindowInsetsListener { v, ins ->
        val t = android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
        val sb = ins.getInsets(t)
        val bottom = maxOf(sb.bottom, ins.getInsets(android.view.WindowInsets.Type.ime()).bottom)
        v.setPadding(sb.left, sb.top, sb.right, bottom)
        bg.top = sb.top; bg.bottom = bottom; bg.invalidateSelf()
        android.view.WindowInsets.CONSUMED
    }
    root.requestApplyInsets()
    return bg
}

private fun Activity.barIcons(flag: Int, dark: Boolean) {
    if (android.os.Build.VERSION.SDK_INT >= 30) {
        window.insetsController?.setSystemBarsAppearance(if (dark) flag else 0, flag)
    }
}

/** Status bar tint per screen (navy header vs. white). lightIcons = white icons (for a dark bar). */
fun Activity.statusBar(color: Int, lightIcons: Boolean) {
    val b = bars()
    @Suppress("DEPRECATION")
    window.statusBarColor = color
    b?.let { it.topColor = color; it.invalidateSelf() }
    if (android.os.Build.VERSION.SDK_INT >= 30) {
        barIcons(android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS, !lightIcons)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (lightIcons) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    }
}

/** Navigation bar (bottom) tint per screen. lightIcons = white icons (for a dark bar). */
fun Activity.navBar(color: Int, lightIcons: Boolean) {
    val b = bars()
    @Suppress("DEPRECATION")
    window.navigationBarColor = color
    b?.let { it.bottomColor = color; it.invalidateSelf() }
    barIcons(android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS, !lightIcons)
}

/** The big round punch button: gradient core, breathing halo rings and a QR glyph. */
class PunchButton(ctx: Context) : View(ctx) {
    var title = "Punch IN"
    var subtitle = "Scan the entrance QR"
    /** 08-Nov-2026 (Ejaz): checked IN → the circle turns warm red-amber ("Punch OUT"), so IN and OUT never look alike. */
    var out = false
        set(v) { field = v; invalidate() }
    var busy = false
        set(v) { field = v; invalidate() }
    private var phase = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Path()
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2600; repeatCount = ValueAnimator.INFINITE
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val core = minOf(width, height) * 0.34f
        // two halo rings expanding out of phase
        for (i in 0..1) {
            val t = (phase + i * 0.5f) % 1f
            p.style = Paint.Style.FILL; p.shader = null
            p.color = if (out) Color.argb(((1 - t) * 60).toInt(), 192, 57, 43) else Color.argb(((1 - t) * 60).toInt(), 0, 102, 153)
            c.drawCircle(cx, cy, core * (1f + t * 0.42f), p)
        }
        // soft outer glow
        p.shader = RadialGradient(cx, cy, core * 1.12f, if (out) intArrayOf(0x55C0392B, 0x00C0392B) else intArrayOf(0x55006699, 0x00006699), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, core * 1.12f, p)
        // gradient core
        p.shader = LinearGradient(cx - core, cy - core, cx + core, cy + core, if (out) C.RED else C.TEAL2, if (out) C.AMBER else C.NAVY2, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, core, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dp(2).toFloat(); p.color = 0x40FFFFFF
        c.drawCircle(cx, cy, core - context.dp(6), p)

        // QR glyph: three finder squares + a few modules; a scan line sweeps across it
        val g = core * 0.32f
        val top = cy - core * 0.52f
        p.color = Color.WHITE; p.strokeWidth = context.dp(2.4f).toFloat(); p.strokeJoin = Paint.Join.ROUND
        val s = g * 0.42f
        glyph.reset()
        for ((ox, oy) in listOf(-g to top, g - s to top, -g to top + g * 2 - s)) {
            glyph.addRoundRect(cx + ox, oy, cx + ox + s, oy + s, s * 0.22f, s * 0.22f, Path.Direction.CW)
        }
        c.drawPath(glyph, p)
        p.style = Paint.Style.FILL
        val m = s * 0.28f
        for ((ox, oy) in listOf(0.15f to 1.25f, 0.62f to 1.62f, 0.95f to 1.2f, 0.4f to 0.9f)) c.drawRect(cx - g + g * 2 * ox - m / 2, top + g * oy, cx - g + g * 2 * ox + m / 2, top + g * oy + m, p)
        if (!busy) {
            val ly = top + (g * 2) * ((phase * 2) % 1f)
            p.color = C.ON_DARK; c.drawRect(cx - g - context.dp(4), ly, cx + g + context.dp(4), ly + context.dp(2), p)
        }

        p.textAlign = Paint.Align.CENTER
        p.typeface = context.font(true); p.textSize = core * 0.2f; p.color = Color.WHITE
        c.drawText(if (busy) "Getting ready…" else title, cx, cy + core * 0.36f, p)
        p.typeface = context.font(false); p.textSize = core * 0.1f; p.color = C.ON_DARK
        c.drawText(subtitle, cx, cy + core * 0.56f, p)
    }
}

/** Animated tick or cross drawn stroke by stroke inside a ring. */
class ResultMark(ctx: Context, private val ok: Boolean) : View(ctx) {
    private var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE }
    private val seg = Path()

    fun play() = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 900; interpolator = DecelerateInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
        start()
    }

    override fun onDraw(c: Canvas) {
        val r = minOf(width, height) / 2f - context.dp(6)
        val cx = width / 2f; val cy = height / 2f
        p.strokeWidth = context.dp(5).toFloat()
        p.alpha = 70; c.drawCircle(cx, cy, r, p)
        p.alpha = 255
        c.drawArc(cx - r, cy - r, cx + r, cy + r, -90f, 360f * minOf(1f, t * 1.6f), false, p)
        val k = ((t - 0.45f) / 0.55f).coerceIn(0f, 1f)
        if (k <= 0f) return
        val path = Path()
        if (ok) {
            path.moveTo(cx - r * 0.42f, cy + r * 0.02f); path.lineTo(cx - r * 0.1f, cy + r * 0.34f); path.lineTo(cx + r * 0.46f, cy - r * 0.3f)
        } else {
            path.moveTo(cx - r * 0.32f, cy - r * 0.32f); path.lineTo(cx + r * 0.32f, cy + r * 0.32f)
            path.moveTo(cx + r * 0.32f, cy - r * 0.32f); path.lineTo(cx - r * 0.32f, cy + r * 0.32f)
        }
        p.strokeWidth = context.dp(7).toFloat()
        val pm = PathMeasure(path, false)
        do {
            seg.reset(); pm.getSegment(0f, pm.length * k, seg, true); c.drawPath(seg, p)
        } while (pm.nextContour())
    }
}

/** Three dots that pulse in turn — "working on it". */
class Dots(ctx: Context, private val color: Int = Color.WHITE) : View(ctx) {
    private var t = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val a = ValueAnimator.ofFloat(0f, 3f).apply { duration = 1100; repeatCount = ValueAnimator.INFINITE; addUpdateListener { t = it.animatedValue as Float; invalidate() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); a.start() }
    override fun onDetachedFromWindow() { a.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) {
        val r = height / 4f
        for (i in 0..2) {
            val d = kotlin.math.abs(t - i - 0.5f).coerceAtMost(1.5f) / 1.5f
            p.alpha = (255 * (1 - d * 0.7f)).toInt()
            c.drawCircle(width / 2f + (i - 1) * r * 3.2f, height / 2f, r * (1.2f - d * 0.4f), p)
        }
    }
}
