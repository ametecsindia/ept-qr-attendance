package com.ametecs.smartept.qr

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * 12-Nov-2026 (Ejaz): the phone's front door is SIGN IN with the employee's SmartEPT login (the agent's e-mail or employee
 * code + password), like the SmartEPT Agent, with "Remember" for the Server URL and login ID.
 *  - Phone already registered to that employee → straight to Home (no activation code).
 *  - Not registered yet → only the Activation code is asked; Server URL and employee come from the sign-in.
 *  - "Activate with a code instead" keeps the old three-line form for employees who have no SmartEPT password.
 */
class ActivateActivity : Activity() {
    private lateinit var store: Store
    private lateinit var sheet: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        statusBar(C.NAVY, true)
        navBar(C.WHITE, false)

        val root = vbox().apply { background = gradient(C.NAVY2, C.NAVY, o = android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM) }
        val hero = vbox().apply { setPadding(dp(24), dp(22), dp(24), dp(20)) } // 07-Nov-2026: compact header
        hero.add(hbox().apply {
            add(icon(R.drawable.ic_qr, C.TEAL2, 30), w = dp(30), h = dp(30), end = 10)
            add(text("SmartEPT", F.H1, C.WHITE, true), w = WRAP)
            add(text("QR Attendance", F.BODY, C.ON_DARK), w = WRAP, start = 8)
        })
        root.add(hero)
        sheet = vbox(24).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(C.WHITE); val r = dp(28).toFloat(); setCornerRadii(floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f))
            }
        }
        root.add(sheet, h = 0, weight = 1f)
        setContentView(ScrollView(this).apply {
            isFillViewport = true; setBackgroundColor(C.WHITE)
            addView(root, LinearLayout.LayoutParams(MATCH, WRAP))
        })
        signIn()
    }

    private fun errorBox() = text("", F.BODY, C.RED).apply {
        visibility = View.GONE; background = round(C.RED_SOFT, dp(12).toFloat()); setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    private fun TextView.show(msg: String) { text = msg; visibility = View.VISIBLE }

    private fun link(label: String, onClick: () -> Unit) = text(label, F.BODY, C.TEAL, true, Gravity.CENTER).apply {
        setPadding(dp(8), dp(12), dp(8), dp(12)); isClickable = true; setOnClickListener { onClick() }
    }

    private fun footer(note: String) {
        sheet.add(hbox(Gravity.CENTER).apply {
            add(icon(R.drawable.ic_shield, C.TEAL, 16), w = dp(16), h = dp(16), end = 6)
            add(text(note, F.SMALL, C.SLATE), w = WRAP)
        }, top = 18)
        sheet.add(View(this), h = 0, weight = 1f)
        sheet.add(poweredBy(), top = 20)
    }

    /** Server URL check shared by both forms; null = OK. */
    private fun badUrl(base: String, slug: String) =
        if (base.substringAfter("://").isBlank() || slug.isBlank() || (!BuildConfig.DEBUG && !base.startsWith("https://")))
            "Type the Server URL exactly as given by your company, e.g. https://admin.smartept.com/acme" else null

    private fun home(token: String) {
        store.token = token
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    // ------------------------------------------------------------------ 1. Sign in

    private fun signIn() {
        sheet.removeAllViews()
        // 07-Nov-2026 (Ejaz): ONE address, like the SmartEPT Agent (https://admin.smartept.com/acme). The last part is the company.
        val url = input("https://admin.smartept.com/yourcompany", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, store.savedUrl ?: "")
        val login = input("you@company.com or employee code", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, store.savedLogin ?: "")
        val pw = input("Your SmartEPT password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val remember = CheckBox(this).apply {
            text = "Remember Server URL and login ID on this phone"; isChecked = store.remember
            setTextColor(C.INK2); textSize = F.BODY * Zoom.scale(this@ActivateActivity); typeface = font(false)
        }
        val err = errorBox()

        sheet.add(text("Sign in", F.H2, C.INK, true))
        sheet.add(text("Use your SmartEPT login — the same as the SmartEPT Agent on your PC.", F.SMALL, C.SLATE), top = 4)
        sheet.add(field("Server URL", url), top = 18)
        sheet.add(text("Your company's SmartEPT address, e.g. https://admin.smartept.com/acme", F.SMALL, C.SLATE), top = 6)
        sheet.add(field("Login ID (e-mail or employee code)", login), top = 14)
        sheet.add(field("Password", pw), top = 14)
        sheet.add(remember, top = 10)
        sheet.add(err, top = 12)

        lateinit var go: TextView
        go = button("Sign in") {
            err.visibility = View.GONE
            val (base, slug) = Addr.split(url.text.toString())
            if (url.text.isBlank() || login.text.isBlank() || pw.text.isEmpty()) return@button err.show("Fill in Server URL, Login ID and Password.")
            badUrl(base, slug)?.let { return@button err.show(it) }
            store.remember = remember.isChecked
            store.savedUrl = if (remember.isChecked) url.text.toString().trim() else null
            store.savedLogin = if (remember.isChecked) login.text.toString().trim() else null
            store.server = base; store.company = slug.lowercase(); store.token = null
            go.isEnabled = false; go.text = "Signing in…"
            val body = JSONObject().put("company", store.company).put("login", login.text.toString().trim())
                .put("password", pw.text.toString()).put("install_ref", store.installRef)
            bg {
                val r = Api.call(store, "POST", "sign-in", body) // signed with this phone's key when it has one = proof it is the registered phone
                ui {
                    go.isEnabled = true; go.text = "Sign in"
                    when {
                        !r.ok -> err.show(r.message())
                        r.json.optBoolean("registered") -> home(r.json.optString("token"))
                        else -> code(r.json.optJSONObject("employee") ?: JSONObject())
                    }
                }
            }
        }
        sheet.add(go, top = 8)
        sheet.add(link("No SmartEPT password? Activate with a code") { full() }, top = 4)
        footer("This phone gets its own security key.")
    }

    // ------------------------------------------------------------------ 2. Activation code only (after sign-in)

    private fun code(emp: JSONObject) {
        sheet.removeAllViews()
        val otp = input("e.g. K7QX-2M9P", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val err = errorBox()
        val name = emp.optString("name"); val empCode = emp.optString("code")

        sheet.add(text("Activate this phone", F.H2, C.INK, true))
        sheet.add(text("Signed in as $name ($empCode). This phone is not registered yet — enter the activation code from your administrator, once.", F.SMALL, C.SLATE), top = 4)
        sheet.add(field("Activation code", otp), top = 18)
        sheet.add(err, top = 12)
        lateinit var go: TextView
        go = button("Activate") {
            err.visibility = View.GONE
            if (otp.text.isBlank()) return@button err.show("Enter the activation code.")
            activate(empCode, otp.text.toString(), go, "Activate", err)
        }
        sheet.add(go, top = 8)
        sheet.add(link("Not you? Sign in again") { signIn() }, top = 4)
        footer("The next time, Sign in is enough on this phone.")
    }

    // ------------------------------------------------------------------ 3. Old three-line activation (no SmartEPT password)

    private fun full() {
        sheet.removeAllViews()
        val url = input("https://admin.smartept.com/yourcompany", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, store.savedUrl ?: "")
        val code = input("e.g. SF-1042", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        val otp = input("e.g. K7QX-2M9P", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val err = errorBox()

        sheet.add(text("Activate with a code", F.H2, C.INK, true))
        sheet.add(text("Enter the three lines from your SmartEPT activation email.", F.SMALL, C.SLATE), top = 4)
        sheet.add(field("Server URL", url), top = 18)
        sheet.add(text("Exactly as on the Server URL line of the email, e.g. https://admin.smartept.com/acme", F.SMALL, C.SLATE), top = 6)
        sheet.add(field("Employee code", code), top = 14)
        sheet.add(field("Activation code", otp), top = 14)
        sheet.add(err, top = 12)
        lateinit var go: TextView
        go = button("Activate") {
            err.visibility = View.GONE
            val (base, slug) = Addr.split(url.text.toString())
            if (url.text.isBlank() || code.text.isBlank() || otp.text.isBlank()) return@button err.show("Fill in all three fields.")
            badUrl(base, slug)?.let { return@button err.show(it) }
            store.server = base; store.company = slug.lowercase()
            activate(code.text.toString().trim(), otp.text.toString(), go, "Activate", err)
        }
        sheet.add(go, top = 8)
        sheet.add(link("Back to Sign in") { signIn() }, top = 4)
        footer("This phone gets its own security key. Codes work once.")
    }

    /** Link this phone to the employee with the activation code (new hardware key), then Home. */
    private fun activate(empCode: String, otp: String, go: TextView, label: String, err: TextView) {
        go.isEnabled = false; go.text = "Activating…"
        bg {
            // ponytail: a new key replaces this phone's old one, as before; a shared phone needs its old employee revoked first.
            val key = Keys.create()
            val body = JSONObject()
                .put("company", store.company).put("employee_code", empCode)
                .put("activation_code", otp.trim()).put("platform", "android")
                .put("model", "${Build.MANUFACTURER} ${Build.MODEL}".trim()).put("os_version", "Android ${Build.VERSION.RELEASE}")
                .put("install_ref", store.installRef)
            key?.let { body.put("public_key", it) }
            store.token = null
            val r = Api.call(store, "POST", "activate", body)
            ui {
                go.isEnabled = true; go.text = label
                if (r.ok) home(r.json.optString("token")) else { Keys.delete(); err.show(r.message()) }
            }
        }
    }
}
