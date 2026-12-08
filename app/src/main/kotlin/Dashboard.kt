package com.ametecs.smartept.qr

import android.annotation.SuppressLint
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ProgressBar
import org.json.JSONObject

/**
 * Dashboard tab: the employee's SmartEPT portal inside the app with NO second login.
 * While the phone is approved and the employee is punched IN, the server (POST portal-session) hands the app a portal
 * sign-in; the app puts it where the portal keeps its own (sessionStorage "ept_token") and opens the portal.
 * Punched OUT → nothing is shown and the page is wiped; the server also cancels the sign-in at the OUT punch.
 * ponytail: file downloads from the portal (Excel/PDF built in the page) are not handled — add a blob bridge if needed.
 */

/** Punched IN today = the next punch would be OUT. */
fun MainActivity.punchedIn() = me?.optString("next_type") == "OUT"

fun MainActivity.dashboardTab(): View {
    val approved = me?.optJSONObject("device")?.optString("status") == "approved"
    if (!approved || !punchedIn()) {
        dashboardClose()
        return page {
            titleBar("Dashboard", "Your SmartEPT information")
            add(vbox().apply {
                setPadding(dp(18), dp(16), dp(18), dp(28))
                add(if (!approved) empty(R.drawable.ic_shield, "Phone not approved yet", "Your SmartEPT dashboard opens here once your administrator approves this phone.")
                    else empty(R.drawable.ic_qr, "You are punched out", "Punch IN to see your SmartEPT dashboard."))
            })
        }
    }
    // 09-Nov-2026 (Ejaz: "Dashboard stuck on Opening your dashboard"): only a dashboard that actually signed in is reused.
    // A half-open one was shown again on every visit to the tab — stuck until the app was closed.
    if (dashReady) dashView?.let { (it.parent as? android.view.ViewGroup)?.removeView(it); return it }
    dashboardClose()
    return dashboardOpen()
}

/** A Dashboard card: portal section (+ report part, + which dashboard card) with its icon and line of text. */
private class Tile(val view: String, val rsec: String, val focus: String, val title: String, val sub: String, val icon: Int)

/** Sections an employee may open from the app (only those the portal itself shows to this login appear). */
private fun tileFor(view: String, rsec: String, label: String): List<Tile> = when (view) {
    "dashboard" -> listOf(
        Tile(view, "", "tu", "Time utilization", "Where your work hours went", R.drawable.ic_timer),
        Tile(view, "", "prod", "Productivity", "Working vs present time", R.drawable.ic_chart))
    "attendance" -> listOf(Tile(view, "", "", "Attendance", "Your days, check-in and check-out", R.drawable.ic_clock))
    "screenshots" -> listOf(Tile(view, "", "", "Screenshots", "Screen captures from your PC", R.drawable.ic_monitor))
    "webcam" -> listOf(Tile(view, "", "", "Webcam", "Presence checks from your PC", R.drawable.ic_profile))
    "usage" -> listOf(Tile(view, "", "", "Apps & websites", "What you used and for how long", R.drawable.ic_active))
    "violations" -> listOf(Tile(view, "", "", "Violations", "Policy alerts on your PC", R.drawable.ic_shield))
    "meetings" -> listOf(Tile(view, "", "", "Meetings", "Your meetings and attendance", R.drawable.ic_meeting))
    "extrahours" -> listOf(Tile(view, "", "", "Extra hours", "Work outside your shift", R.drawable.ic_timer))
    "reports" -> listOf(when (rsec) {
        "break" -> Tile(view, rsec, "", "Break report", "Breaks taken, day by day", R.drawable.ic_break)
        "meet" -> Tile(view, rsec, "", "Meeting report", "Meeting time, day by day", R.drawable.ic_meeting)
        else -> Tile(view, rsec, "", "Daily report", "Your figures, day by day", R.drawable.ic_present)
    })
    else -> emptyList()
}

// Which portal sections this login can see (the portal's own menu), as JSON [[view, rsec, label], …].
private const val JS_SECTIONS = "(function(){var ok={dashboard:1,attendance:1,screenshots:1,webcam:1,usage:1,violations:1,meetings:1,reports:1,extrahours:1};" +
    "var out=[];document.querySelectorAll('.side .nav').forEach(function(n){var v=n.dataset.view;if(!ok[v])return;" +
    "if(getComputedStyle(n).display==='none')return;var s=n.closest('.navsec');if(s&&getComputedStyle(s).display==='none')return;" +
    "out.push([v,n.dataset.rsec||'',n.textContent.trim()]);});return JSON.stringify(out);})()"

// Open one section full-screen: no portal menu or header (the app shows its own Back bar); on the dashboard, only the one card.
private fun jsOpen(t: Tile) = "(function(v,r,f){var st=document.getElementById('app-mode-css');if(!st){st=document.createElement('style');st.id='app-mode-css';" +
    "st.textContent='.side,.top,#nav-toggle{display:none!important}.main{margin:0!important;padding:10px 12px 28px!important;min-height:0!important}.app-hide{display:none!important}.card{overflow-x:auto!important}" +
    // 09-Nov-2026 (Ejaz): compact phone layout — tables fit the screen width (no sideways scroll), small filters, tight cards.
    "body,.main{background:#F5F7F9!important}.main{padding:8px 8px 20px!important}.view .filters{flex-wrap:wrap!imp" +
    "ortant;align-items:center!important;gap:6px!important;padding:8px 10px!important;margin:0 0 8px!important;bord" +
    "er-radius:12px!important;font-size:12px!important}.view .filters>b{font-size:12.5px!important;margin-right:2px" +
    "!important}.view .filters label{font-size:11px!important;margin:0!important;color:#5B6875!important}.view .fil" +
    "ters .btn{padding:5px 10px!important;font-size:12px!important;min-height:0!important;line-height:1.3!important" +
    ";border-radius:9px!important}.view .filters input,.view .filters select{height:30px!important;padding:3px 6px!" +
    "important;font-size:12px!important;min-width:0!important;flex:1 1 0!important;width:auto!important;border-radi" +
    "us:8px!important}.view .filters .mut{display:none!important}.view .card{padding:10px 8px 6px!important;margin:" +
    "0 0 8px!important;border-radius:12px!important;overflow-x:hidden!important}.view .card h3{font-size:13px!impor" +
    "tant;margin:0 0 6px!important;line-height:1.3!important}.view .card h3 .hint,.view .card>.hint{display:none!im" +
    "portant}.view .grid2{display:block!important}.view table,.view .card table{width:100%!important;min-width:0!im" +
    "portant;table-layout:auto!important;font-size:12px!important;border-collapse:collapse!important}.view th{font-" +
    "size:9px!important;padding:5px 2px!important;letter-spacing:0!important;white-space:normal!important;line-heig" +
    "ht:1.15!important;vertical-align:bottom!important}.view td{padding:5px 2px!important;line-height:1.25!importan" +
    "t;overflow-wrap:anywhere!important}.view td:not(:first-child){white-space:nowrap!important;font-size:11px!impo" +
    "rtant;width:1%!important}.view th:not(:first-child){width:1%!important}.view td:first-child{font-size:11px!imp" +
    "ortant}.view .tag{font-size:10px!important;padding:2px 6px!important}.view .filters input[type=date]{flex:1 1 " +
    "118px!important}.view .filters select{flex:1 1 96px!important}.view .filters input:not([type=date]){flex:1 1 1" +
    "20px!important}" +
    "';" +
    "document.head.appendChild(st);}var n=document.querySelector('.side .nav[data-view=\"'+v+'\"]'+(r?'[data-rsec=\"'+r+'\"]':''));if(n)n.click();" +
    "document.querySelectorAll('.app-hide').forEach(function(c){c.classList.remove('app-hide');});" +
    "var d=document.getElementById('v-dashboard');if(d&&f){d.querySelectorAll('.card').forEach(function(c){var keep=f==='tu'?c.querySelector('#tu-grid'):c.querySelector('#dash-prod-q');if(!keep)c.classList.add('app-hide');});" +
    "var o=document.getElementById('dash-org');if(o)o.classList.add('app-hide');}window.scrollTo(0,0);})(" +
    JSONObject.quote(t.view) + "," + JSONObject.quote(t.rsec) + "," + JSONObject.quote(t.focus) + ")"

/** Back on the Dashboard tab: from a section back to the cards. Set while the Dashboard is open. */
private var dashBack: (() -> Boolean)? = null

/** The open dashboard signed in at least once (only then is it kept between visits to the tab). */
private var dashReady = false

@SuppressLint("SetJavaScriptEnabled")
private fun MainActivity.dashboardOpen(): View {
    val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progressTintList = android.content.res.ColorStateList.valueOf(C.TEAL)
    }
    // Shown until the cards are ready — the portal's own sign-in screen is never shown.
    val msg = vbox(28, Gravity.CENTER)
    fun note(title: String, sub: String, retry: Boolean) {
        msg.removeAllViews()
        msg.add(empty(if (retry) R.drawable.ic_shield else R.drawable.ic_dashboard, title, sub).apply {
            if (retry) add(button("Try again", "outline") { dashboardClose(); render() }, top = 16)
        })
        msg.visibility = View.VISIBLE
    }
    note("Opening your dashboard", "Signing you in to SmartEPT…", false)
    // 09-Nov-2026: every step has a deadline and says which step failed — this screen can never wait for ever.
    // 1 = waiting for the server's sign-in, 2 = the portal page loading in the app, 3 = the portal accepting it (15 s, below).
    var stage = 1
    var token: String? = null
    var injected = false
    var signedIn = false
    val web = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.builtInZoomControls = true; settings.displayZoomControls = false // pinch to zoom, like a browser
        settings.textZoom = (Zoom.scale(this@dashboardOpen) * 100).toInt() // same text size as the rest of the app
        settings.userAgentString = settings.userAgentString + " EPT-QR-Attendance/${BuildConfig.VERSION_NAME}"
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { bar.progress = p; bar.visibility = if (p >= 100) View.GONE else View.VISIBLE }
        }
        webViewClient = object : WebViewClient() {
            // Stay inside the app for this server; anything else (help links, maps) opens in the phone's browser.
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.toString().startsWith(store.server)) return false
                runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }
                return true
            }
            override fun onPageFinished(v: WebView, url: String?) {
                val t = token ?: return
                if (!injected) {
                    // The portal restores its sign-in from sessionStorage on load, so set it and reload once.
                    injected = true; stage = 3
                    v.evaluateJavascript("sessionStorage.setItem('ept_token'," + JSONObject.quote(t) + ");location.reload();", null)
                }
            }
        }
    }
    dashWeb = web

    // Cards page (native) and the section page (portal, with the app's Back bar).
    val grid = vbox()
    val cards = ScrollView(this).apply { isFillViewport = true; setBackgroundColor(C.BG); addView(grid); visibility = View.INVISIBLE }
    val title = text("", F.H2, C.INK, true)
    val detail = vbox().apply {
        setBackgroundColor(C.WHITE); visibility = View.INVISIBLE
        add(hbox().apply {
            setPadding(dp(8), dp(8), dp(16), dp(8)); setBackgroundColor(C.WHITE); elevation = dp(2).toFloat()
            add(hbox().apply {
                setPadding(dp(8), dp(8), dp(12), dp(8)); isClickable = true
                background = ripple(round(C.MINT, dp(10).toFloat()), 0x220E2747)
                add(icon(R.drawable.ic_back, C.TEAL, 18), w = dp(18), h = dp(18), end = 4)
                add(text("Dashboard", F.BODY, C.TEAL, true), w = WRAP)
                setOnClickListener { dashBack?.invoke() }
            }, w = WRAP, end = 12)
            add(title.apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, w = 0, weight = 1f)
        })
        add(web, h = 0, weight = 1f)
    }
    fun showCards() { detail.visibility = View.INVISIBLE; cards.visibility = View.VISIBLE; msg.visibility = View.GONE }
    fun open(t: Tile) {
        title.text = t.title
        web.evaluateJavascript(jsOpen(t), null)
        cards.visibility = View.INVISIBLE; detail.visibility = View.VISIBLE
    }
    dashBack = { if (detail.visibility == View.VISIBLE) { showCards(); true } else false }

    fun buildCards(list: List<Tile>) {
        grid.removeAllViews()
        grid.add(vbox().apply {
            setBackgroundColor(C.WHITE); setPadding(dp(20), dp(16), dp(20), dp(12))
            add(text("Dashboard", F.H2, C.INK, true))
            add(text("Tap an icon to open it", F.SMALL, C.SLATE), top = 2)
        })
        val body = vbox().apply { setPadding(dp(14), dp(14), dp(14), dp(24)) }
        grid.add(body)
        if (list.isEmpty()) { body.add(empty(R.drawable.ic_dashboard, "Nothing to show yet", "Your administrator has not given your login any dashboard pages.")); return }
        // 07-Nov-2026 (Ejaz): app-style icon grid — three per row, icon with its name under it.
        list.chunked(3).forEach { row ->
            body.add(hbox(Gravity.TOP).apply {
                row.forEachIndexed { i, t ->
                    add(vbox(gravity = Gravity.CENTER_HORIZONTAL).apply {
                        background = round(C.WHITE, dp(18).toFloat(), C.LINE, dp(1)); setPadding(dp(6), dp(16), dp(6), dp(14))
                        isClickable = true; contentDescription = t.title
                        foreground = ripple(android.graphics.drawable.ColorDrawable(0), 0x220E2747)
                        setOnClickListener { open(t) }
                        add(LinearLayout(context).apply {
                            setGravity(Gravity.CENTER); background = round(C.MINT, dp(16).toFloat())
                            add(icon(t.icon, C.TEAL, 28), w = dp(28), h = dp(28))
                        }, w = dp(56), h = dp(56))
                        add(text(t.title, F.SMALL, C.INK, true, Gravity.CENTER).apply { maxLines = 2 }, w = MATCH, top = 10)
                    }, w = 0, weight = 1f, end = if (i < 2) 10 else 0)
                }
                repeat(3 - row.size) { k -> add(View(context), w = 0, weight = 1f, end = if (row.size + k < 2) 10 else 0) }
            }, bottom = 10)
        }
    }

    // Watch the portal: cards once it is signed in; signed out later → message. Never signed in within 15 s → message.
    var waited = 0
    fun watch() {
        if (dashWeb !== web) return
        if (!injected) { later(500) { watch() }; return }
        web.evaluateJavascript("(typeof ME!=='undefined'&&ME)?1:0") { v ->
            if (dashWeb !== web) return@evaluateJavascript
            val inNow = v == "1"
            if (!signedIn) waited += 500
            when {
                inNow && !signedIn -> {
                    signedIn = true; dashReady = true
                    later(800) { // let the portal finish its own menu for this role
                        web.evaluateJavascript(JS_SECTIONS) { j ->
                            val arr = runCatching { org.json.JSONArray(org.json.JSONTokener(j).nextValue() as String) }.getOrNull() ?: org.json.JSONArray()
                            buildCards((0 until arr.length()).map { arr.getJSONArray(it) }.flatMap { tileFor(it.optString(0), it.optString(1), it.optString(2)) })
                            showCards()
                        }
                    }
                }
                !inNow && signedIn -> {
                    signedIn = false; cards.visibility = View.INVISIBLE; detail.visibility = View.INVISIBLE
                    note("Dashboard closed", "Your dashboard session ended. Tap Try again to open it.", true)
                }
                !inNow && !signedIn && waited >= 15000 ->
                    { note("Couldn't open your dashboard", "SmartEPT did not accept the sign-in from this phone (step 3 of 3). Try again.", true); return@evaluateJavascript }
            }
            later(if (signedIn) 2000 else 500) { watch() }
        }
    }
    val box = FrameLayout(this).apply {
        setBackgroundColor(C.BG)
        addView(msg, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(detail, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(cards, FrameLayout.LayoutParams(MATCH, MATCH))
        addView(bar, FrameLayout.LayoutParams(MATCH, dp(3), Gravity.TOP))
    }
    dashView = box

    Api.go(store, "POST", "portal-session", JSONObject()) { r ->
        if (dashWeb !== web) return@go // tab was closed meanwhile
        if (!r.ok) {
            note("Couldn't open your dashboard", r.message(), true)
            if (r.json.optString("reason_code") == "punched_out") refresh()
            return@go
        }
        token = r.json.optString("token")
        val slug = r.json.optString("slug").takeIf { it.isNotBlank() && it != "null" }
        stage = 2
        web.loadUrl(store.server + (slug?.let { "/$it" } ?: "/admin"))
        watch()
    }
    // Deadline for steps 1 and 2 (the server's answer itself gives up after 40 s; the page gets 30 s after that).
    fun deadline(at: Int, after: Long) = later(after) {
        if (dashWeb !== web || signedIn || stage != at) return@later
        if (at == 1) note("Couldn't open your dashboard", "SmartEPT did not answer this phone (step 1 of 3). Check your connection and try again.", true)
        else note("Couldn't open your dashboard", "Your SmartEPT page did not load on this phone (step 2 of 3). Check your connection and try again.", true)
    }
    deadline(1, 45000)
    fun pageDeadline() { if (stage == 2) deadline(2, 30000) else if (stage == 1 && dashWeb === web) later(1000) { pageDeadline() } }
    pageDeadline()
    return box
}

/** Back button on the Dashboard tab: from a section back to the cards. */
fun MainActivity.dashboardBack(): Boolean = dashBack?.invoke() ?: false

/** Close the portal page and wipe what it stored (punched out, or phone signed out). */
fun MainActivity.dashboardClose() {
    dashWeb?.destroy(); dashWeb = null; dashView = null; dashBack = null; dashReady = false
    dashboardReset()
}

fun dashboardReset() {
    android.webkit.WebStorage.getInstance().deleteAllData()
    android.webkit.CookieManager.getInstance().removeAllCookies(null)
}
