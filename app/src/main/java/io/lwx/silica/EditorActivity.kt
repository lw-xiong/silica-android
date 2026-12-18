package io.lwx.silica

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Source editor: plain EditText, a mobile-style insert toolbar, autosave on pause/back. */
class EditorActivity : Activity() {
    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_APPEND = "append"
    }

    private lateinit var editor: EditText
    private lateinit var titleView: TextView
    private val vault: File get() = File(filesDir, "vault")
    private var path: String = ""
    private var dirty = false
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        editor = findViewById(R.id.editor)
        titleView = findViewById(R.id.editor_title)
        path = intent.getStringExtra(EXTRA_PATH) ?: ""
        if (path.isEmpty()) {
            finish()
            return
        }
        titleView.text = getString(R.string.editor_title_fmt, path.substringAfterLast('/').removeSuffix(".md"))
        findViewById<View>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<View>(R.id.btn_save).setOnClickListener { save() }

        loading = true
        editor.setText(runCatching { NoteStore.read(vault, path) }.getOrDefault(""))
        editor.setSelection(editor.text.length)
        loading = false
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!loading) dirty = true
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        findViewById<View>(R.id.btn_tb_wikilink).setOnClickListener { insertPair("[[", "]]") }
        findViewById<View>(R.id.btn_tb_bold).setOnClickListener { insertPair("**", "**") }
        findViewById<View>(R.id.btn_tb_code).setOnClickListener { insertPair("`", "`") }
        findViewById<View>(R.id.btn_tb_heading).setOnClickListener { insertHeading() }

        // Debug-build automation hook: append text then save (tests the save path).
        if (BuildConfig.DEBUG) {
            intent.getStringExtra(EXTRA_APPEND)?.let {
                editor.append(it)
                save()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (dirty) save()
    }

    private fun save() {
        if (path.isEmpty()) return
        runCatching { NoteStore.write(vault, path, editor.text.toString()) }
            .onSuccess {
                dirty = false
                Toast.makeText(this, R.string.save_ok, Toast.LENGTH_SHORT).show()
            }
            .onFailure { Toast.makeText(this, it.message ?: "save failed", Toast.LENGTH_LONG).show() }
    }

    private fun insertPair(prefix: String, suffix: String) {
        val s = editor.selectionStart.coerceAtLeast(0)
        val e = editor.selectionEnd.coerceAtLeast(s)
        val selected = editor.text.subSequence(s, e).toString()
        editor.text.replace(s, e, prefix + selected + suffix)
        editor.setSelection(s + prefix.length + selected.length)
    }

    private fun insertHeading() {
        val s = editor.selectionStart.coerceAtLeast(0)
        val text = editor.text
        var lineStart = s
        while (lineStart > 0 && text[lineStart - 1] != '\n') lineStart--
        editor.text.insert(lineStart, "# ")
        editor.setSelection(s + 2)
    }
}
