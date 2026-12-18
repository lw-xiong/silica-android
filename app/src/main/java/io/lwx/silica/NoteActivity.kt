package io.lwx.silica

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.net.URLDecoder

/** Reading view: rendered markdown, tappable wikilinks, backlinks, Edit button. */
class NoteActivity : Activity() {
    companion object {
        const val EXTRA_PATH = "path"
    }

    private lateinit var content: TextView
    private lateinit var titleView: TextView
    private lateinit var frontmatterList: LinearLayout
    private lateinit var backlinksList: LinearLayout

    private val vault: File get() = File(filesDir, "vault")
    private var path: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_note)
        content = findViewById(R.id.note_content)
        titleView = findViewById(R.id.note_title)
        frontmatterList = findViewById(R.id.frontmatter_list)
        backlinksList = findViewById(R.id.backlinks_list)
        path = intent.getStringExtra(EXTRA_PATH) ?: ""
        if (path.isEmpty()) {
            finish()
            return
        }
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_edit).setOnClickListener {
            startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_PATH, path))
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        if (path.isNotEmpty()) render()
    }

    private fun render() {
        val text = runCatching { NoteStore.read(vault, path) }.getOrDefault("")
        titleView.text = path.substringAfterLast('/').removeSuffix(".md")
        val doc = Markdown.toHtml(text)
        val spanned = android.text.Html.fromHtml(doc.html, android.text.Html.FROM_HTML_MODE_LEGACY) as Spannable
        val density = resources.displayMetrics.density
        for (s in spanned.getSpans(0, spanned.length, URLSpan::class.java)) {
            val start = spanned.getSpanStart(s)
            val end = spanned.getSpanEnd(s)
            val url = s.url
            spanned.removeSpan(s)
            spanned.setSpan(NoteLinkSpan(url) { openTarget(it) }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        content.text = spanned
        content.movementMethod = LinkMovementMethod.getInstance()
        content.setLineSpacing(6f * density, 1f)

        frontmatterList.removeAllViews()
        frontmatterList.visibility = if (doc.frontmatter.isEmpty()) View.GONE else View.VISIBLE
        for ((k, v) in doc.frontmatter) {
            val row = TextView(this)
            row.text = "$k   $v"
            row.textSize = 13f
            row.setTextColor(getColor(R.color.muted))
            row.setPadding(0, (3 * density).toInt(), 0, (3 * density).toInt())
            frontmatterList.addView(row)
        }

        backlinksList.removeAllViews()
        val notes = NoteStore.listNotes(vault)
        val current = notes.firstOrNull { it.path == path } ?: Note(path, path.substringAfterLast('/').removeSuffix(".md"))
        val bl = NoteStore.backlinks(vault, notes, current)
        if (bl.isEmpty()) {
            val empty = TextView(this)
            empty.text = getString(R.string.no_backlinks)
            empty.textSize = 14f
            empty.setTextColor(getColor(R.color.muted))
            empty.setPadding(0, (6 * density).toInt(), 0, 0)
            backlinksList.addView(empty)
        } else {
            for (n in bl) {
                val row = TextView(this)
                row.text = n.title
                row.textSize = 15f
                row.setTextColor(getColor(R.color.fg))
                row.setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
                row.setOnClickListener { openNote(n.path) }
                backlinksList.addView(row)
            }
        }
    }

    private fun openNote(p: String) {
        startActivity(Intent(this, NoteActivity::class.java).putExtra(EXTRA_PATH, p))
    }

    private fun openTarget(target: String) {
        val notes = NoteStore.listNotes(vault)
        val hit = NoteStore.resolve(target, notes)
        if (hit != null) {
            openNote(hit.path)
        } else {
            Toast.makeText(this, getString(R.string.not_found, target), Toast.LENGTH_SHORT).show()
        }
    }

    private inner class NoteLinkSpan(private val url: String, private val onNote: (String) -> Unit) : ClickableSpan() {
        override fun onClick(widget: View) {
            if (url.startsWith("silica-note:")) {
                onNote(URLDecoder.decode(url.removePrefix("silica-note:"), "UTF-8"))
            } else {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
        }

        override fun updateDrawState(ds: TextPaint) {
            ds.color = getColor(R.color.red)
            ds.isUnderlineText = false
        }
    }
}
