package com.ametecs.smartept.qr

import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * "My day" card on Home (07-Nov-2026): today's QR punches, agent sign-ins, Active / Idle / Away / Break, and each break
 * with how much is taken and how much is left. Data: GET my-day (the same day ledger as the Productivity report).
 * Shown only while punched IN, like the Dashboard tab.
 */
fun MainActivity.loadMyDay() {
    if (me?.optJSONObject("device")?.optString("status") != "approved" || !punchedIn()) { myDay = null; return }
    Api.go(store, "GET", "my-day") { r ->
        if (r.code == 403 && r.json.optString("reason_code") == "punched_out") return@go refresh() // punched out elsewhere → update Home
        val next = if (r.ok) r.json else null
        if (next?.toString() == myDay?.toString()) return@go // nothing changed: no redraw, scroll stays put
        myDay = next
        if (tab == "home") render()
    }
}

/** "13:05" → "1:05 PM" (one time format app-wide). */
private fun t12(hm: String?): String {
    if (hm.isNullOrBlank() || hm == "null") return "—"
    return runCatching { SimpleDateFormat("h:mm a", Locale.ENGLISH).format(SimpleDateFormat("HH:mm", Locale.ENGLISH).parse(hm)!!) }.getOrDefault(hm)
}

private fun tileIcon(cap: String) = when (cap) {
    "Present" -> R.drawable.ic_present; "Active" -> R.drawable.ic_active; "Idle" -> R.drawable.ic_idle
    "Away" -> R.drawable.ic_away; "Break" -> R.drawable.ic_break; else -> R.drawable.ic_meeting
}

private fun dur(sec: Int) = T.duration(sec * 1000L)

private fun JSONArray.objs() = (0 until length()).map { getJSONObject(it) }

fun MainActivity.myDayCard(d: JSONObject) = card(16).apply {
    add(hbox().apply {
        add(sectionTitle(R.drawable.ic_chart, "My day", "Today so far · updates every minute"), w = 0, weight = 1f)
        d.optDouble("productivity").takeIf { !it.isNaN() }?.let { add(chip("Productivity: ${it.toInt()}%", C.TEAL, C.MINT), w = WRAP, start = 8) }
    })

    // Time tiles: always shown
    val sec = d.optJSONObject("seconds") ?: JSONObject()
    val tiles = listOf("Present" to sec.optInt("present"), "Active" to sec.optInt("active"), "Idle" to sec.optInt("idle"),
        "Away" to sec.optInt("away"), "Break" to sec.optInt("break"), "Meeting" to sec.optInt("meeting"))
    tiles.chunked(3).forEachIndexed { row, three ->
        add(statRow(three.map { (cap, v) -> stat(tileIcon(cap), dur(v), cap, if (cap == "Active") C.TEAL else C.NAVY) }), top = if (row == 0) 14 else 8)
    }

    // The detail lists fold (07-Nov-2026, Ejaz): a summary line each, tap to open.
    fun LinearLayout.line(label: String, value: String, color: Int = C.INK) = add(hbox().apply {
        add(text("$label:", F.BODY, C.SLATE).apply { maxLines = 1 }, w = 0, weight = 1f)
        add(text(value, F.BODY, color, true), w = WRAP)
    }, top = 6, start = 12, end = 12)
    val folds = vbox()
    add(folds, top = 14, start = -12, end = -12) // fold headers line up with the tiles

    val punches = d.optJSONArray("punches")?.objs().orEmpty()
    val signs = d.optJSONArray("sign_ins")?.objs().orEmpty()
    folds.add(android.view.View(context).apply { setBackgroundColor(C.LINE) }, h = dp(1))
    folds.add(collapsible("myday:times", "Punches and sign-ins", punches.firstOrNull()?.let { "IN: " + t12(it.optString("in")) } ?: "No punch yet") {
        if (punches.isEmpty()) line("IN / OUT", "—") else punches.forEachIndexed { i, p ->
            line(if (punches.size > 1) "IN / OUT ${i + 1}" else "IN / OUT", "${t12(p.optString("in"))} → ${t12(p.optString("out"))}")
        }
        if (signs.isEmpty()) line("Agent sign-in", "—") else signs.forEachIndexed { i, s ->
            line(if (signs.size > 1) "Agent sign-in ${i + 1}" else "Agent sign-in", "${t12(s.optString("in"))} → ${t12(s.optString("out"))}")
        }
        d.optInt("late_minutes").takeIf { it > 0 }?.let { line("Late", dur(it * 60), C.AMBER) }
        add(android.view.View(context), h = dp(8))
    })

    val left = d.optInt("break_left"); val allowed = d.optInt("break_allowed")
    val breaks = d.optJSONArray("breaks")?.objs().orEmpty()
    folds.add(android.view.View(context).apply { setBackgroundColor(C.LINE) }, h = dp(1))
    folds.add(collapsible("myday:breaks", "Breaks", if (allowed > 0) "Left: ${dur(left)} of ${dur(allowed)}" else "${breaks.size} taken") {
        d.optJSONArray("break_limits")?.objs().orEmpty().forEach { b ->
            if (b.isNull("limit")) return@forEach
            val lim = b.optInt("limit"); val used = b.optInt("used")
            add(vbox().apply {
                add(hbox().apply {
                    add(text("${b.optString("type")}: ${dur(used)} taken", F.BODY, C.INK), w = 0, weight = 1f)
                    add(text(if (used > lim) "Over by ${dur(used - lim)}" else "${dur(lim - used)} left", F.BODY, if (used > lim) C.RED else C.SLATE, true), w = WRAP)
                })
                add(android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = maxOf(lim, 1); progress = minOf(used, lim)
                    progressTintList = android.content.res.ColorStateList.valueOf(if (used > lim) C.RED else C.TEAL)
                }, h = dp(6), top = 4)
            }, top = 8, start = 12, end = 12)
        }
        if (breaks.isEmpty()) add(text("No breaks taken today.", F.SMALL, C.SLATE), top = 8, start = 12)
        else breaks.forEach { b -> line("${b.optString("type")} ${t12(b.optString("from"))} → ${t12(b.optString("to"))}", dur(b.optInt("seconds"))) }
        add(android.view.View(context), h = dp(8))
    })

    val idle = d.optJSONArray("idle")?.objs().orEmpty().filter { it.optInt("seconds") > 0 }
    folds.add(android.view.View(context).apply { setBackgroundColor(C.LINE) }, h = dp(1))
    folds.add(collapsible("myday:idle", "Idle spells", "${dur(sec.optInt("idle"))} · ${idle.size} spell${if (idle.size == 1) "" else "s"}") {
        if (idle.isEmpty()) add(text("No idle time today.", F.SMALL, C.SLATE), top = 6, start = 12)
        idle.forEach { i -> line("${t12(i.optString("from"))} → ${t12(i.optString("to"))}", dur(i.optInt("seconds"))) }
        add(android.view.View(context), h = dp(8))
    })
}
