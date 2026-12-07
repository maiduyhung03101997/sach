package com.example.reader

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class PdfActivity : Activity() {
    private var renderer: PdfRenderer? = null
    private lateinit var img: ImageView
    private lateinit var label: TextView
    private var page = 0
    private var night = false
    private var key = ""
    private val prefs by lazy { getSharedPreferences("reader", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null) { finish(); return }
        key = "p" + uri.toString().hashCode()
        try {
            val f = File(cacheDir, "book.pdf")
            contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            renderer = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))
        } catch (e: Exception) {
            Toast.makeText(this, "Không đọc được file PDF", Toast.LENGTH_LONG).show()
            finish(); return
        }
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.BLACK)
        img = ImageView(this)
        img.scaleType = ImageView.ScaleType.FIT_CENTER
        label = TextView(this)
        label.setTextColor(Color.LTGRAY)
        label.gravity = Gravity.CENTER
        root.addView(img, FrameLayout.LayoutParams(-1, -1))
        root.addView(label, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        img.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val x = e.x / v.width
                if (x < 0.33f) go(-1) else if (x > 0.67f) go(1) else toggleNight()
            }
            true
        }
        setContentView(root)
        page = prefs.getInt(key, 0).coerceIn(0, renderer!!.pageCount - 1)
        show()
    }

    private fun toggleNight() {
        night = !night
        if (night) {
            val m = floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)
            img.colorFilter = ColorMatrixColorFilter(ColorMatrix(m))
        } else {
            img.colorFilter = null
        }
    }

    private fun go(d: Int) {
        val r = renderer ?: return
        val n = page + d
        if (n in 0 until r.pageCount) { page = n; show() }
    }

    private fun show() {
        val r = renderer ?: return
        val p = r.openPage(page)
        val w = resources.displayMetrics.widthPixels * 2
        val h = (w.toFloat() * p.height / p.width).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        p.close()
        img.setImageBitmap(bmp)
        label.text = "${page + 1} / ${r.pageCount}"
        prefs.edit().putInt(key, page).apply()
    }

    override fun onDestroy() {
        try { renderer?.close() } catch (e: Exception) { }
        super.onDestroy()
    }
}
