package com.ametecs.smartept.qr

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.integration.android.IntentIntegrator
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

class MainActivity : Activity() {
    lateinit var store: Store
    private lateinit var content: FrameLayout
    private lateinit var nav: LinearLayout
    var tab = "home"
    var me: JSONObject? = null
    var events = JSONArray()
    var requests: JSONObject? = null
    private var clock: TextView? = null
    var dashView: FrameLayout? = null
    var dashWeb: android.webkit.WebView? = null
    var myDay: JSONObject? = null
    private var lastTab = ""

    // punch in progress
    private var remote = false
    private var qr: String? = null
    private var loc: Location? = null
    private var locDone = false
    private var waiting: Dialog? = null
    private var waitText: TextView? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        if (store.token == null) { startActivity(Intent(this, ActivateActivity::class.java)); finish(); return }
        me = store.me
        T.setZone(me?.optJSONObject("company")?.optString("timezone")) // 09-Nov-2026: Organisation time zone

        navBar(C.WHITE, false)
        content = FrameLayout(this)
        nav = hbox(Gravity.CENTER).apply { setBackgroundColor(C.WHITE); setPadding(dp(8), dp(6), dp(8), dp(2)) }
        setContentView(vbox().apply {
            setBackgroundColor(C.BG)
            add(content, h = 0, weight = 1f)
            add(vbox().apply {
                setBackgroundColor(C.WHITE); elevation = dp(12).toFloat()
                add(nav); add(poweredBy())
            })
        })
        render()
        tick()
    }

    // Pinch anywhere (except the Dashboard page, which zooms by itself) to make all text bigger or smaller.
    private val pinch by lazy {
        android.view.ScaleGestureDetector(this, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            var f = 1f
            override fun onScaleBegin(d: android.view.ScaleGestureDetector): Boolean { f = 1f; return tab != "dashboard" }
            override fun onScale(d: android.view.ScaleGestureDetector): Boolean { f *= d.scaleFactor; return true }
            override fun onScaleEnd(d: android.view.ScaleGestureDetector) {
                val i = Zoom.index(this@MainActivity)
                val next = when { f > 1.12f -> i + 1; f < 0.88f -> i - 1; else -> i }.coerceIn(0, Zoom.steps.size - 1)
                if (next != i) setZoom(next)
            }
        })
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        pinch.onTouchEvent(ev)
        return super.dispatchTouchEvent(ev)
    }

    fun setZoom(i: Int) {
        Zoom.set(this, Zoom.steps[i])
        dashWeb?.settings?.textZoom = (Zoom.steps[i] * 100).toInt()
        lastTab = "" // redraw everything at the new size
        render(); renderNav()
        toast("Text size: " + Zoom.names[i])
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (store.token != null) { refresh(); syncPhoto() }
    }

    private var ticks = 0
    private var visible = false

    override fun onPause() { visible = false; super.onPause() }

    // 08-Nov-2026 (Ejaz): approvals made in the console show on the phone within seconds, without tapping Check again.
    // ponytail: quick polling only while something waits for the admin (5–10 s), else every 30 s; real push needs Firebase.
    private fun tick() {
        clock?.text = T.time(Date())
        ticks++
        if (visible && store.token != null) {
            val waitingPhone = me?.optJSONObject("device")?.optString("status") == "pending"
            when {
                waitingPhone -> refresh()                         // every 5 s until the phone is approved
                ticks % 6 == 0 -> refresh()                       // every 30 s: approvals, punches from other places
                tab == "home" && ticks % 12 == 3 -> loadMyDay()   // My day once a minute
            }
            if (ticks % 2 == 0 && (tab == "requests" || pendingRequest())) loadRequests() // every 10 s while a request waits
        }
        later(5000) { if (!isFinishing) tick() }
    }

    private fun pendingRequest(): Boolean {
        val r = requests ?: return false
        return listOf("remote", "corrections").any { k ->
            val a = r.optJSONArray(k) ?: return@any false
            (0 until a.length()).any { a.optJSONObject(it)?.optString("status").equals("pending", true) }
        }
    }

    fun refresh() {
        Api.go(store, "GET", "me") { r ->
            if (r.code == 401) return@go signedOut(r.message())
            if (r.ok) {
                val was = me?.optJSONObject("device")?.optString("status")
                me = r.json; store.me = r.json
                T.setZone(r.json.optJSONObject("company")?.optString("timezone"))
                val now = r.json.optJSONObject("device")?.optString("status")
                if (was == "pending" && now == "approved") { toast("Your phone is approved. You can punch now."); render() }
            }
            // Dashboard follows the punch: opens after IN, closes after OUT.
            if (tab == "dashboard") { if ((dashView != null) != punchedIn()) render() } else if (!punchedIn()) dashboardClose()
            loadMyDay()
            Api.go(store, "GET", "history?days=30") { h ->
                if (h.ok) events = h.json.optJSONArray("events") ?: JSONArray()
                if (tab == "home" || tab == "history") render()
            }
            if (tab == "home") render()
        }
        if (tab == "requests") loadRequests()
    }

    fun loadRequests() = Api.go(store, "GET", "requests") { r -> if (r.ok) { requests = r.json; if (tab == "requests") render() } }

    override fun onBackPressed() {
        if (tab == "dashboard" && dashboardBack()) return
        @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onDestroy() {
        dashWeb?.destroy()
        super.onDestroy()
    }

    fun signedOut(msg: String) {
        store.signOut()
        toast(if (msg.contains("not signed in")) "This phone was signed out. Please sign in again." else msg)
        startActivity(Intent(this, ActivateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    fun show(t: String) {
        tab = t
        if (t == "requests" && requests == null) loadRequests()
        render()
        if (t == "history" || t == "home") refresh() // always the latest punches (IN / OUT) when the tab opens
    }

    fun render() {
        clock = null
        val page: View = when (tab) {
            "history" -> historyTab()
            "requests" -> requestsTab()
            "profile" -> profileTab()
            "dashboard" -> dashboardTab()
            else -> homeTab()
        }
        statusBar(if (tab == "home" || tab == "profile") C.NAVY else C.WHITE, tab == "home" || tab == "profile")
        // Same tab redrawn with fresh data (live refresh): keep the scroll position, no fade.
        val same = tab == lastTab
        val y = if (same) (content.getChildAt(0) as? ScrollView)?.scrollY ?: 0 else 0
        content.removeAllViews()
        content.addView(page)
        if (same) (page as? ScrollView)?.post { page.scrollTo(0, y) }
        else { page.alpha = 0f; page.translationY = dp(8).toFloat(); page.animate().alpha(1f).translationY(0f).setDuration(220).start() }
        lastTab = tab
        renderNav()
    }

    fun renderNav() {
        nav.removeAllViews()
        for ((key, label, ic) in listOf(Triple("home", "Home", R.drawable.ic_home), Triple("dashboard", "Dashboard", R.drawable.ic_dashboard), Triple("history", "Attendance", R.drawable.ic_clock), Triple("requests", "Requests", R.drawable.ic_requests), Triple("profile", "Profile", R.drawable.ic_profile))) {
            val on = key == tab
            nav.add(vbox(gravity = Gravity.CENTER).apply {
                setPadding(0, dp(4), 0, dp(2))
                add(FrameLayout(context).apply {
                    background = if (on) round(C.MINT, dp(99).toFloat()) else null
                    addView(icon(ic, if (on) C.TEAL else C.MUTED, 22), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
                }, w = dp(56), h = dp(30))
                add(text(label, F.LABEL * minOf(1.3f, Zoom.scale(this@MainActivity)) / Zoom.scale(this@MainActivity), if (on) C.TEAL else C.MUTED, on, Gravity.CENTER).apply { maxLines = 1 }, top = 3) // bottom bar: grows to 130% at most, so 5 tabs always fit
                isClickable = true
                background = ripple(android.graphics.drawable.ColorDrawable(0), 0x110E2747)
                setOnClickListener { if (!on) show(key) }
            }, w = 0, weight = 1f)
        }
    }

    /** Scrollable page with the standard background. */
    fun page(build: LinearLayout.() -> Unit): ScrollView = ScrollView(this).apply {
        isFillViewport = true; setBackgroundColor(C.BG)
        addView(vbox().apply(build), FrameLayout.LayoutParams(MATCH, WRAP))
    }

    /** Header for the white-topped tabs. */
    fun LinearLayout.titleBar(title: String, sub: String) {
        add(vbox().apply {
            setBackgroundColor(C.WHITE); setPadding(dp(20), dp(16), dp(20), dp(12))
            add(text(title, F.H2, C.INK, true))
            add(text(sub, F.SMALL, C.SLATE), top = 2)
        })
    }

    fun todayEvents(): List<JSONObject> {
        val today = T.day(Date())
        return (0 until events.length()).map { events.getJSONObject(it) }
            .filter { T.parse(it.optString("at"))?.let { d -> T.day(d) == today } == true }
            .sortedBy { it.optString("at") }
    }

    // ---------------- Home ----------------

    private fun homeTab() = page {
        val m = me
        val emp = m?.optJSONObject("employee")
        val name = emp?.optString("name") ?: ""
        val device = m?.optJSONObject("device")
        val next = m?.optString("next_type")?.ifBlank { null } ?: "IN"

        // Navy hero
        add(vbox().apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(C.NAVY2, C.NAVY)).apply {
                val r = dp(32).toFloat(); setCornerRadii(floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r))
            }
            setPadding(dp(20), dp(14), dp(20), dp(20)) // 07-Nov-2026: compact header
            add(hbox().apply {
                add(profileAvatar(name, 40), w = dp(40), h = dp(40), end = 12)
                add(vbox().apply {
                    add(text(T.greeting() + ",", F.SMALL, C.ON_DARK))
                    add(text(name.ifBlank { "Welcome" }.substringBefore(" "), F.H2, C.WHITE, true))
                }, w = 0, weight = 1f)
                add(chip(m?.optJSONObject("company")?.optString("name") ?: "SmartEPT", C.WHITE, 0x26FFFFFF).apply { maxWidth = dp(160) }, w = WRAP)
            })
            add(hbox(Gravity.BOTTOM).apply {
                add(text(T.time(Date()), F.DISPLAY, C.WHITE, true).also { clock = it }, w = WRAP)
                add(text("  " + T.date(Date()), F.SMALL, C.ON_DARK).apply { setPadding(0, 0, 0, dp(4)) }, w = WRAP)
            }, top = 14)
            val office = emp?.optString("office")?.takeIf { it.isNotBlank() && it != "null" }
            add(text(if (office != null) "Office: $office" else "Scan the QR at your office entrance", F.SMALL, C.ON_DARK), top = 2)
        })

        val body = vbox().apply { setPadding(dp(18), 0, dp(18), dp(28)) }
        add(body)

        // Today summary card — below the header (it used to overlap it and got hidden behind the blue header on some phones)
        val today = todayEvents()
        val firstIn = today.firstOrNull { it.optString("type") == "IN" }
        val lastOut = today.lastOrNull()?.takeIf { it.optString("type") == "OUT" }
        body.add(card(12).apply {
            add(statRow(listOf(
                stat(R.drawable.ic_in, firstIn?.let { T.parse(it.optString("at"))?.let(T::time) } ?: "—", "Check in", C.TEAL),
                stat(R.drawable.ic_out, lastOut?.let { T.parse(it.optString("at"))?.let(T::time) } ?: "—", "Check out"),
                stat(R.drawable.ic_timer, if (today.isEmpty()) "—" else T.duration(T.worked(today, true)), "Worked")
            )))
        }, top = 14)

        if (device?.optString("status") != "pending") body.add(statusBanner(m), top = 12)

        if (device?.optString("status") == "pending") {
            body.add(pendingCard(device), top = 18)
        } else {
            val btn = PunchButton(this@MainActivity).apply {
                title = "Punch $next"
                out = next == "OUT"
                subtitle = if (out) "Scan the QR when you leave" else "Scan the entrance QR"
                isClickable = true
                setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); startPunch(false) }
            }
            body.add(btn, h = dp(290), top = 6)

            m?.optJSONObject("remote_permission")?.takeIf { it.optString("status") == "approved" }?.let { body.add(remoteCard(it, next), top = 4) }

            // My day: only while punched IN (same rule as the Dashboard tab).
            myDay?.takeIf { punchedIn() }?.let { body.add(myDayCard(it), top = 12) }

            m?.optJSONObject("last_event")?.let { e ->
                body.add(card(16).apply {
                    add(hbox().apply {
                        val isIn = e.optString("type") == "IN"
                        add(text(if (isIn) "IN" else "OUT", F.SMALL, C.WHITE, true, Gravity.CENTER).apply { background = round(if (isIn) C.TEAL else C.NAVY, dp(12).toFloat()) }, w = dp(46), h = dp(46), end = 14)
                        add(vbox().apply {
                            add(label("Last punch"))
                            val at = T.parse(e.optString("at"))
                            add(text((at?.let { T.dayLabel(it) + " · " + T.time(it) } ?: ""), F.VALUE, C.INK, true), top = 2)
                            add(text(listOf(e.optString("office"), e.optString("gate")).filter { it.isNotBlank() && it != "null" }.joinToString(" · ").ifBlank { "SmartEPT" }, F.SMALL, C.SLATE), top = 1)
                        }, w = 0, weight = 1f)
                        if (e.optBoolean("adjusted")) add(chip("Adjusted", C.AMBER, C.AMBER_SOFT), w = WRAP)
                    })
                }, top = 12)
            }
        }

        m?.optJSONObject("policy")?.optString("location_notice")?.takeIf { it.isNotBlank() && it != "null" }?.let {
            body.add(hbox(Gravity.TOP).apply {
                add(icon(R.drawable.ic_shield, C.TEAL, 16), w = dp(16), h = dp(16), top = 2, end = 8)
                add(text(it, F.SMALL, C.SLATE), w = 0, weight = 1f)
            }, top = 18)
        }
    }

    /** 08-Nov-2026 (Ejaz): one clear line saying whether the employee is checked IN or OUT right now. */
    fun statusBanner(m: JSONObject?) = hbox().apply {
        val e = m?.optJSONObject("last_event")
        val at = e?.let { T.parse(it.optString("at")) }
        val today = at != null && T.day(at) == T.day(Date())
        val where = e?.let { listOf(it.optString("office"), it.optString("gate")).filter { x -> x.isNotBlank() && x != "null" }.joinToString(" · ") }.orEmpty()
        val (title, sub, fg, bg) = when {
            punchedIn() -> Quad("You are checked IN", "Since " + (at?.let { (if (today) "" else T.dayLabel(it) + ", ") + T.time(it) } ?: "today") + (if (where.isNotBlank()) " · $where" else ""), C.GREEN, C.GREEN_SOFT)
            e?.optString("type") == "OUT" && today -> Quad("You are checked OUT", "Checked out at " + T.time(at!!) + (if (where.isNotBlank()) " · $where" else ""), C.NAVY, C.MINT)
            e?.optString("type") == "IN" && at != null -> Quad("Not checked in today", "Your last IN (" + T.dayLabel(at) + ", " + T.time(at) + ") had no check-out", C.AMBER, C.AMBER_SOFT)
            else -> Quad("Not checked in today", "Scan the QR at your office entrance to check in", C.NAVY, C.MINT)
        }
        background = round(bg, dp(14).toFloat()); setPadding(dp(14), dp(12), dp(14), dp(12))
        add(android.view.View(context).apply { background = round(fg, dp(6).toFloat()) }, w = dp(10), h = dp(10), end = 12)
        add(vbox().apply {
            add(text(title, F.H2, fg, true))
            add(text(sub, F.SMALL, C.INK2).apply { maxLines = 2 }, top = 2)
        }, w = 0, weight = 1f)
    }

    private data class Quad(val a: String, val b: String, val c: Int, val d: Int)

    private fun pendingCard(device: JSONObject) = card(22).apply {
        setGravity(Gravity.CENTER_HORIZONTAL)
        add(Dots(this@MainActivity, C.TEAL), w = dp(60), h = dp(16))
        add(text("Waiting for approval", F.H2, C.INK, true, Gravity.CENTER), top = 14)
        add(text("Your administrator needs to approve this phone before you can punch. Give them this code:", F.BODY, C.SLATE, gravity = Gravity.CENTER), top = 6)
        add(text(device.optString("approval_code").ifBlank { "—" }, F.DISPLAY, C.NAVY, true, Gravity.CENTER).apply {
            letterSpacing = 0.18f; background = round(C.MINT, dp(16).toFloat()); setPadding(dp(20), dp(12), dp(20), dp(12))
        }, w = WRAP, top = 16)
        add(button("Check again", "outline") { refresh(); toast("Checking…") }, top = 18)
    }

    private fun remoteCard(p: JSONObject, next: String) = card(18).apply {
        background = gradient(C.MINT, C.WHITE, dp(20).toFloat())
        add(hbox().apply {
            add(chip("Approved", C.GREEN, C.GREEN_SOFT), w = WRAP, end = 8)
            add(text(p.optString("type_label"), F.BODY, C.INK, true), w = 0, weight = 1f)
        })
        val dates = if (p.optString("from") == p.optString("to")) T.short(p.optString("from")) else "${T.short(p.optString("from"))} – ${T.short(p.optString("to"))}"
        val where = if (p.optBoolean("location_waived")) "Any location" else p.optJSONObject("location")?.optString("label")?.takeIf { it.isNotBlank() && it != "null" } ?: "Approved location"
        add(text("$dates · $where", F.BODY, C.SLATE), top = 6)
        add(button("Check $next remotely", "navy") { startPunch(true) }, top = 14)
    }

    // ---------------- Punch flow ----------------

    private fun startPunch(isRemote: Boolean) {
        remote = isRemote
        val need = listOfNotNull(Manifest.permission.ACCESS_FINE_LOCATION, if (isRemote) null else Manifest.permission.CAMERA)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) return requestPermissions(need.toTypedArray(), 7)
        if (!Loc.enabled(this)) {
            AlertDialog.Builder(this).setTitle("Turn on location")
                .setMessage("SmartEPT checks you are at the office when you punch. Turn on location, then try again.")
                .setPositiveButton("Open settings") { _, _ -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                .setNegativeButton("Cancel", null).show()
            return
        }
        qr = null; loc = null; locDone = false
        Loc.once(this) { l -> loc = l; locDone = true; submitIfReady() }
        if (isRemote) {
            waitScreen("Getting your location")
        } else {
            IntentIntegrator(this).apply {
                setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
                setPrompt("Point at the QR code on the entrance screen")
                setBeepEnabled(false)
                setOrientationLocked(false)
            }.initiateScan()
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        if (code != 7) return
        if (res.isNotEmpty() && res.all { it == PackageManager.PERMISSION_GRANTED }) startPunch(remote)
        else AlertDialog.Builder(this).setTitle("Permission needed")
            .setMessage("EPT QR Attendance needs the camera to read the QR code and your location to confirm you are at the office. Location is read only when you punch.")
            .setPositiveButton("App settings") { _, _ -> startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$packageName"))) }
            .setNegativeButton("Not now", null).show()
    }

    @Deprecated("Activity result for the ZXing scanner")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 9) { if (resultCode == RESULT_FIRST_USER) startPunch(remote); return }
        if (requestCode == PICK_PHOTO) { if (resultCode == RESULT_OK) data?.data?.let { photoPicked(it) }; return }
        val r = IntentIntegrator.parseActivityResult(requestCode, resultCode, data)
        if (r == null) return super.onActivityResult(requestCode, resultCode, data)
        val contents = r.contents ?: return // cancelled
        qr = contents
        waitScreen(if (locDone) "Verifying with SmartEPT" else "Getting your location")
        submitIfReady()
    }

    private fun waitScreen(msg: String) {
        if (waiting == null) {
            waiting = Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen).apply {
                requestWindowFeature(Window.FEATURE_NO_TITLE)
                setCancelable(false)
                setContentView(vbox(32, Gravity.CENTER).apply {
                    background = gradient(C.NAVY2, C.NAVY)
                    add(PunchButton(this@MainActivity).apply { busy = true; subtitle = "Please hold still" }, w = dp(240), h = dp(240))
                    add(text("", F.H2, C.WHITE, true, Gravity.CENTER).also { waitText = it }, top = 8)
                    add(Dots(this@MainActivity), w = dp(60), h = dp(14), top = 12)
                    add(text("Checking the QR, your approved phone and the office location.", F.BODY, C.ON_DARK, gravity = Gravity.CENTER), top = 18)
                })
            }
            waiting?.show()
        }
        waitText?.text = msg
    }

    private fun submitIfReady() {
        if (!locDone || (!remote && qr == null)) return
        val l = loc
        if (l == null) {
            waiting?.dismiss(); waiting = null
            return showResult(JSONObject().put("ok", false).put("reason_code", "NO_LOCATION")
                .put("reason", "We couldn't get your location. Step near a window or outside and try again."))
        }
        waitText?.text = "Verifying with SmartEPT"
        val body = Loc.json(l)
        if (!remote) body.put("qr", qr)
        Api.go(store, "POST", if (remote) "remote-scan" else "scan", body) { r ->
            waiting?.dismiss(); waiting = null
            if (r.code == 401) return@go signedOut(r.message())
            val j = if (r.json.has("ok")) r.json else JSONObject().put("ok", false).put("reason_code", r.json.optString("reason_code", "ERROR")).put("reason", r.message())
            showResult(j)
        }
    }

    private fun showResult(j: JSONObject) {
        startActivityForResult(Intent(this, ResultActivity::class.java).putExtra("json", j.toString()).putExtra("remote", remote), 9)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }
}
