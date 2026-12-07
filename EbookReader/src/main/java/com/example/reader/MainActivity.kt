package com.example.reader

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView

class MainActivity : Activity() {
    private val uris = ArrayList<String>()
    private val names = ArrayList<String>()
    private lateinit var adapter: ArrayAdapter<String>
    private val prefs by lazy { getSharedPreferences("reader", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        for (line in prefs.getString("lib", "")!!.split("\n")) {
            val x = line.split("\t")
            if (x.size == 2) { uris.add(x[0]); names.add(x[1]) }
        }
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val add = Button(this)
        add.text = "+ Thêm sách (EPUB / PDF)"
        add.setOnClickListener {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "*/*"
            i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/epub+zip", "application/pdf"))
            startActivityForResult(i, 1)
        }
        val list = ListView(this)
        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, names)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, p, _ -> open(p) }
        list.setOnItemLongClickListener { _, _, p, _ ->
            uris.removeAt(p); names.removeAt(p); save(); true
        }
        root.addView(add)
        root.addView(list)
        setContentView(root)
    }

    private fun save() {
        val sb = StringBuilder()
        for (i in uris.indices) sb.append(uris[i]).append('\t').append(names[i]).append('\n')
        prefs.edit().putString("lib", sb.toString()).apply()
        adapter.notifyDataSetChanged()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val u = data?.data ?: return
        if (res != RESULT_OK) return
        try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) { }
        var idx = uris.indexOf(u.toString())
        if (idx < 0) {
            var name = "Sách"
            contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) name = it.getString(0)
            }
            uris.add(u.toString()); names.add(name); save()
            idx = uris.size - 1
        }
        open(idx)
    }

    private fun open(p: Int) {
        val u = Uri.parse(uris[p])
        val pdf = names[p].lowercase().endsWith(".pdf") || contentResolver.getType(u) == "application/pdf"
        val i = Intent(this, if (pdf) PdfActivity::class.java else EpubActivity::class.java)
        i.data = u
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(i)
    }
}
