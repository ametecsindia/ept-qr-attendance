package com.ametecs.smartept.qr

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Outline
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject
import java.io.File

/**
 * 07-Nov-2026 (Ejaz): tap your initials (Home or Profile) to set your photo. It is saved on the SmartEPT server
 * (admins see the same photo in Attendance) and kept on this phone so it shows without waiting.
 */
const val PICK_PHOTO = 21
private const val SIZE = 384

private fun MainActivity.photoFile() = File(filesDir, "photo.jpg")
private var cached: Bitmap? = null
private var fetched = false

fun MainActivity.photo(): Bitmap? = cached ?: photoFile().takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }?.also { cached = it }

/** Once per app start: fetch the photo saved on the server (new phone, reinstall, or changed elsewhere). */
fun MainActivity.syncPhoto() {
    if (fetched) return
    fetched = true
    Api.go(store, "GET", "photo") { r ->
        val b = r.json.optString("photo").takeIf { r.ok && it.isNotBlank() } ?: return@go
        val bytes = Base64.decode(b, Base64.DEFAULT)
        photoFile().writeBytes(bytes)
        cached = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (tab == "home" || tab == "profile") render()
    }
}

fun clearPhoto(ctx: android.content.Context) { File(ctx.filesDir, "photo.jpg").delete(); cached = null; fetched = false }

fun MainActivity.pickPhoto() {
    runCatching { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), PICK_PHOTO) }
        .onFailure { toast("No app on this phone can choose a photo.") }
}

/** Square-cropped, upright, 384 px JPEG → server → this phone. */
fun MainActivity.photoPicked(uri: Uri) {
    toast("Saving your photo…")
    bg {
        val jpg = runCatching { squareJpeg(uri) }.getOrNull()
        if (jpg == null) { ui { toast("That photo could not be read. Please choose another one.") }; return@bg }
        val r = Api.call(store, "POST", "photo", JSONObject().put("photo", Base64.encodeToString(jpg, Base64.NO_WRAP)))
        ui {
            if (r.code == 401) return@ui signedOut(r.message())
            if (!r.ok) return@ui toast(r.message())
            photoFile().writeBytes(jpg)
            cached = BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
            toast("Photo updated.")
            render()
        }
    }
}

private fun MainActivity.squareJpeg(uri: Uri): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
    val raw = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
    val deg = runCatching {
        contentResolver.openInputStream(uri)!!.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
            }
        }
    }.getOrDefault(0f)
    val side = minOf(raw.width, raw.height)
    val m = Matrix().apply { postRotate(deg); val k = SIZE.toFloat() / side; postScale(k, k) }
    val sq = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side, m, true)
    return java.io.ByteArrayOutputStream().also { sq.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

/** Photo if set, else the initials circle. Tap → choose a new photo. */
fun MainActivity.profileAvatar(name: String, size: Int, light: Boolean = false): View {
    val bmp = photo()
    val v: View = if (bmp == null) avatar(name, size, light) else ImageView(this).apply {
        setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(view: View, o: Outline) { o.setOval(0, 0, view.width, view.height) } }
        clipToOutline = true
    }
    v.layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    v.isClickable = true
    v.contentDescription = "Change your photo"
    v.setOnClickListener { pickPhoto() }
    return v
}
