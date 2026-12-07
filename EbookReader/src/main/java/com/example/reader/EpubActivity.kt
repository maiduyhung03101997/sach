package com.example.reader

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Xml
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.webkit.MimeTypeMap
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipFile

class EpubActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var info: TextView
    private lateinit var bar: LinearLayout
    private var zip: ZipFile? = null
    private val spine = ArrayList<String>()
    private var idx = 0
    private var restoreY = 0
    private var key = ""
    private val prefs by lazy { getSharedPreferences("reader", MODE_PRIVATE) }
    private val themes = arrayOf(
        arrayOf("#ffffff", "#111111"),
        arrayOf("#f4ecd8", "#5b4636"),
        arrayOf("#121212", "#c8c8c8")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.data
        if (uri == null) { finish(); return }
        key = "p" + uri.toString().hashCode()
        try {
            val f = File(cacheDir, "book.epub")
            contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            zip = ZipFile(f)
            loadSpine()
        } catch (e: Exception) {
            Toast.makeText(this, "Không đọc được file EPUB", Toast.LENGTH_LONG).show()
            finish(); return
        }
        buildUi()
        idx = prefs.getInt(key + "c", 0).coerceIn(0, spine.size - 1)
        restoreY = prefs.getInt(key + "y", 0)
        openChapter(idx)
    }

    private fun parse(path: String, cb: (XmlPullParser) -> Unit) {
        val e = zip!!.getEntry(path) ?: throw Exception("missing")
        val p = Xml.newPullParser()
        p.setInput(zip!!.getInputStream(e), null)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) cb(p)
            ev = p.next()
        }
    }

    private fun norm(path: String): String {
        val out = ArrayList<String>()
        for (s in path.split("/")) {
            if (s == "..") { if (out.isNotEmpty()) out.removeAt(out.size - 1) }
            else if (s != "." && s != "") out.add(s)
        }
        return out.joinToString("/")
    }

    private fun loadSpine() {
        var opf = ""
        parse("META-INF/container.xml") { p ->
            if (opf.isEmpty() && p.name.substringAfter(':') == "rootfile") {
                opf = p.getAttributeValue(null, "full-path") ?: ""
            }
        }
        val base = opf.substringBeforeLast('/', "")
        val manifest = HashMap<String, String>()
        val ids = ArrayList<String>()
        parse(opf) { p ->
            val tag = p.name.substringAfter(':')
            if (tag == "item") {
                val i = p.getAttributeValue(null, "id")
                val h = p.getAttributeValue(null, "href")
                if (i != null && h != null) manifest[i] = h
            } else if (tag == "itemref") {
                val r = p.getAttributeValue(null, "idref")
                if (r != null) ids.add(r)
            }
        }
        for (id in ids) {
            val h = manifest[id] ?: continue
            spine.add(norm((if (base.isEmpty()) "" else "$base/") + Uri.decode(h)))
        }
        if (spine.isEmpty()) throw Exception("empty")
    }

    private fun btn(t: String, a: () -> Unit): Button {
        val b = Button(this)
        b.text = t
        b.setOnClickListener { a() }
        return b
    }

    private fun buildUi() {
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.allowFileAccess = false
        web.settings.textZoom = prefs.getInt("zoom", 110)
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val empty = WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                val url = request?.url ?: return empty
                if (url.host != "epub.local") return empty
                val path = Uri.decode(url.path ?: "").removePrefix("/")
                val z = zip ?: return empty
                val e = z.getEntry(path) ?: return empty
                val ext = path.substringAfterLast('.', "").lowercase()
                val mime = if (ext == "xhtml" || ext == "html" || ext == "htm") "text/html"
                else MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                return WebResourceResponse(mime, "UTF-8", z.getInputStream(e))
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                val p = Uri.decode(Uri.parse(url ?: "").path ?: "").removePrefix("/")
                val i = spine.indexOf(p)
                if (i >= 0) idx = i
                applyTheme()
                info.text = "  ${idx + 1} / ${spine.size}"
                if (restoreY > 0) {
                    val y = restoreY
                    restoreY = 0
                    view?.postDelayed({ view.scrollTo(0, y) }, 250)
                }
            }
        }
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val x = e.x / web.width
                if (x < 0.25f) {
                    if (!web.pageUp(false)) go(-1)
                } else if (x > 0.75f) {
                    if (!web.pageDown(false)) go(1)
                } else {
                    bar.visibility = if (bar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                }
                return false
            }
        })
        web.setOnTouchListener { _, e -> gd.onTouchEvent(e); false }

        info = TextView(this)
        bar = LinearLayout(this)
        bar.gravity = android.view.Gravity.CENTER
        bar.addView(btn("A-") { zoom(-10) })
        bar.addView(btn("A+") { zoom(10) })
        bar.addView(btn("Giao diện") {
            prefs.edit().putInt("theme", (prefs.getInt("theme", 0) + 1) % 3).apply()
            applyTheme()
        })
        bar.addView(info)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar)
        setContentView(root)
    }

    private fun zoom(d: Int) {
        val z = (prefs.getInt("zoom", 110) + d).coerceIn(70, 250)
        prefs.edit().putInt("zoom", z).apply()
        web.settings.textZoom = z
    }

    private fun applyTheme() {
        val t = themes[prefs.getInt("theme", 0)]
        web.setBackgroundColor(Color.parseColor(t[0]))
        web.evaluateJavascript(
            "(function(){var s=document.getElementById('rd')||document.createElement('style');" +
                "s.id='rd';s.innerHTML='body{background:" + t[0] + "!important;padding:0 5%!important;line-height:1.6}" +
                "body,body *{color:" + t[1] + "!important}';document.head.appendChild(s)})()", null
        )
    }

    private fun go(d: Int) {
        val n = idx + d
        if (n in spine.indices) openChapter(n)
    }

    private fun openChapter(n: Int) {
        idx = n
        web.loadUrl("https://epub.local/" + Uri.encode(spine[n], "/"))
    }

    override fun onPause() {
        super.onPause()
        if (spine.isNotEmpty()) {
            prefs.edit().putInt(key + "c", idx).putInt(key + "y", web.scrollY).apply()
        }
    }

    override fun onDestroy() {
        try { zip?.close() } catch (e: Exception) { }
        super.onDestroy()
    }
}
