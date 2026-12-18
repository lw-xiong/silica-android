package io.lwx.silica

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.method.LinkMovementMethod
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.min

class MainActivity : Activity() {

    private enum class TabKind { NOTE, GRAPH, SEARCH, SYNC, EMPTY }
    private data class Tab(var kind: TabKind, var key: String = "")

    private lateinit var prefs: SharedPreferences
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Workspace
    private lateinit var root: FrameLayout
    private lateinit var tabContainer: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var paneNote: ScrollView
    private lateinit var paneEdit: View
    private lateinit var paneGraph: View
    private lateinit var paneCanvas: View
    private lateinit var panePdf: View
    private lateinit var canvasView: CanvasView
    private lateinit var canvasInfo: TextView
    private lateinit var pdfStatus: TextView
    private lateinit var pdfPages: LinearLayout
    private lateinit var paneSearch: View
    private lateinit var paneSync: View
    private lateinit var paneEmpty: View
    private lateinit var btnModeToggle: ImageView
    private lateinit var inlineTitle: TextView
    private lateinit var frontmatterList: LinearLayout
    private lateinit var noteContent: TextView
    private lateinit var backlinksHeader: TextView
    private lateinit var backlinksList: LinearLayout
    private lateinit var noteWords: TextView
    private lateinit var editor: LiveEditor
    private lateinit var toolbar: LinearLayout
    private lateinit var graphView: GraphView
    private lateinit var graphInfo: TextView
    private lateinit var navBack: ImageView
    private lateinit var navForward: ImageView
    private lateinit var navTabCount: TextView

    // Search
    private lateinit var searchInput: EditText
    private lateinit var searchSummary: TextView
    private lateinit var searchResults: ListView
    private var searchHits: List<SearchHit> = emptyList()
    private val searchAdapter = SearchAdapter()

    // Sync
    private lateinit var inputHost: EditText
    private lateinit var inputPort: EditText
    private lateinit var inputToken: EditText
    private lateinit var btnConnect: Button
    private lateinit var btnSync: Button
    private lateinit var btnReset: Button
    private lateinit var connectionState: TextView
    private lateinit var connectError: TextView
    private lateinit var syncStatus: TextView
    private lateinit var lastSync: TextView
    private lateinit var resultSummary: TextView
    private lateinit var progress: ProgressBar
    private lateinit var activityList: LinearLayout
    private lateinit var activityEmpty: TextView

    // State
    private val tabs = ArrayList<Tab>()
    private var active = 0
    private var editing = false
    private var editorDirty = false
    private var loadingEditor = false
    private var lastRenderedPath: String? = null
    private val backStack = ArrayDeque<String>()
    private val forwardStack = ArrayDeque<String>()
    private val collapsedFolders = HashSet<String>()
    private var graphDirty = true
    private val overlays = ArrayList<View>()
    private var searchRunnable: Runnable? = null
    private var drawerRefresh: (() -> Unit)? = null

    private val density: Float get() = resources.displayMetrics.density
    private val vaultDir: File get() = File(filesDir, "vault")
    private val stateFile: File get() = File(filesDir, "sync-state.json")
    private val renderer by lazy { NoteRenderer(density, { target -> openWikilink(target) }, { url -> openUrl(url) }) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("silica", MODE_PRIVATE)
        setTheme(Schemes.byKey(prefs.getString("scheme", null)).style)
        setContentView(R.layout.activity_main)
        Palette.load(this)

        root = findViewById(R.id.root)
        tabContainer = findViewById(R.id.tab_container)
        tabScroll = findViewById(R.id.tab_scroll)
        paneNote = findViewById(R.id.pane_note)
        paneEdit = findViewById(R.id.pane_edit)
        paneGraph = findViewById(R.id.pane_graph)
        paneCanvas = findViewById(R.id.pane_canvas)
        panePdf = findViewById(R.id.pane_pdf)
        canvasView = findViewById(R.id.canvas_view)
        canvasInfo = findViewById(R.id.canvas_info)
        pdfStatus = findViewById(R.id.pdf_status)
        pdfPages = findViewById(R.id.pdf_pages)
        canvasView.onOpenFile = { f -> openNote(f) }
        paneSearch = findViewById(R.id.pane_search)
        paneSync = findViewById(R.id.pane_sync)
        paneEmpty = findViewById(R.id.pane_empty)
        btnModeToggle = findViewById(R.id.btn_mode_toggle)
        inlineTitle = findViewById(R.id.inline_title)
        frontmatterList = findViewById(R.id.frontmatter_list)
        noteContent = findViewById(R.id.note_content)
        backlinksHeader = findViewById(R.id.backlinks_header)
        backlinksList = findViewById(R.id.backlinks_list)
        noteWords = findViewById(R.id.note_words)
        editor = findViewById(R.id.editor)
        toolbar = findViewById(R.id.toolbar)
        graphView = findViewById(R.id.graph_view)
        graphInfo = findViewById(R.id.graph_info)
        navBack = findViewById(R.id.nav_back)
        navForward = findViewById(R.id.nav_forward)
        navTabCount = findViewById(R.id.nav_tab_count)

        searchInput = findViewById(R.id.search_input)
        searchSummary = findViewById(R.id.search_summary)
        searchResults = findViewById(R.id.search_results)

        inputHost = findViewById(R.id.input_host)
        inputPort = findViewById(R.id.input_port)
        inputToken = findViewById(R.id.input_token)
        btnConnect = findViewById(R.id.btn_connect)
        btnSync = findViewById(R.id.btn_sync)
        btnReset = findViewById(R.id.btn_reset)
        connectionState = findViewById(R.id.connection_state)
        connectError = findViewById(R.id.connect_error)
        syncStatus = findViewById(R.id.sync_status)
        lastSync = findViewById(R.id.last_sync)
        resultSummary = findViewById(R.id.result_summary)
        progress = findViewById(R.id.progress)
        activityList = findViewById(R.id.activity_list)
        activityEmpty = findViewById(R.id.activity_empty)

        inputHost.setText(prefs.getString("host", ""))
        inputPort.setText(prefs.getString("port", "8787"))
        inputToken.setText(prefs.getString("token", ""))

        // Navigation bar actions (Obsidian mobile order: back, forward, search, +, tabs, menu)
        navBack.setOnClickListener { goBack() }
        navForward.setOnClickListener { goForward() }
        findViewById<View>(R.id.nav_search).setOnClickListener { showQuickSwitcher() }
        findViewById<View>(R.id.nav_new).setOnClickListener { createNoteAndEdit("") }
        findViewById<View>(R.id.nav_tabs).setOnClickListener { showTabSwitcher() }
        findViewById<View>(R.id.nav_menu).setOnClickListener { showDrawer() }
        findViewById<View>(R.id.btn_tab_new).setOnClickListener { createNoteAndEdit("") }
        btnModeToggle.setOnClickListener { toggleMode() }
        findViewById<View>(R.id.btn_empty_new).setOnClickListener { createNoteAndEdit("") }
        findViewById<View>(R.id.btn_empty_files).setOnClickListener { showDrawer() }

        // Editor
        LivePreviewController(editor).attach()
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!loadingEditor) editorDirty = true
            }
        })
        buildToolbar()

        // Search
        searchResults.adapter = searchAdapter
        searchResults.setOnItemClickListener { _, _, position, _ ->
            searchHits.getOrNull(position)?.let { openNote(it.note.path, newTab = true) }
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { scheduleSearch() }
        })

        // Graph
        graphView.onNodeTap = { node -> openNote(node.path, newTab = true) }

        // Sync
        btnConnect.setOnClickListener { doConnect() }
        btnSync.setOnClickListener { doSync() }
        btnReset.setOnClickListener { confirmReset() }

        restoreSaved()
        tabs.add(Tab(TabKind.EMPTY))
        active = 0
        renderTabStrip()
        showTab(0)
        prefs.getString("reopen", null)?.let { path ->
            prefs.edit().remove("reopen").apply()
            if (File(vaultDir, path).isFile) openNote(path)
        }
        maybeRunFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        maybeRunFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (currentTab()?.kind == TabKind.NOTE && !editing) showRead()
        if (currentTab()?.kind == TabKind.GRAPH && graphDirty) ensureGraph()
    }

    override fun onPause() {
        super.onPause()
        val saved = editing && currentTab()?.kind == TabKind.NOTE && saveEditor()
        // Auto-sync on save: the LAN hub is free and local, so a saved edit goes out without a tap.
        if (saved && prefs.getString("host", "").orEmpty().isNotEmpty() && prefs.getString("token", "").orEmpty().isNotEmpty()) {
            doSync()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        exec.shutdownNow()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (overlays.isNotEmpty()) {
            closeOverlays()
            return
        }
        when {
            backStack.isNotEmpty() -> goBack()
            tabs.size > 1 -> closeTab(active)
            else -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ---- Tabs ------------------------------------------------------------

    private fun currentTab(): Tab? = tabs.getOrNull(active)

    private fun addTab(tab: Tab): Int {
        tabs.add(tab)
        return tabs.size - 1
    }

    private fun renderTabStrip() {
        tabContainer.removeAllViews()
        val tabIcon = mapOf(
            TabKind.NOTE to R.drawable.ic_file, TabKind.GRAPH to R.drawable.ic_graph,
            TabKind.SEARCH to R.drawable.ic_search, TabKind.SYNC to R.drawable.ic_sync,
            TabKind.EMPTY to R.drawable.ic_file,
        )
        for ((i, t) in tabs.withIndex()) {
            val isActive = i == active
            val title = when (t.kind) {
                TabKind.NOTE -> t.key.substringAfterLast('/').removeSuffix(".md")
                TabKind.GRAPH -> getString(R.string.tab_graph)
                TabKind.SEARCH -> getString(R.string.drawer_search)
                TabKind.SYNC -> getString(R.string.drawer_sync)
                TabKind.EMPTY -> getString(R.string.tab_notes)
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(2), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                }
                setBackgroundResource(if (isActive) R.drawable.bg_tab_active else R.drawable.bg_row)
                isClickable = true
                setOnClickListener { activateTab(i) }
                setOnLongClickListener { showTabMenu(i); true }
            }
            val icon = ImageView(this).apply {
                setImageResource(tabIcon.getValue(t.kind))
                setColorFilter(if (isActive) Palette.ACCENT else Palette.MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15))
            }
            val label = TextView(this).apply {
                text = title
                textSize = 13f
                setTextColor(if (isActive) Palette.FG else Palette.MUTED)
                typeface = if (isActive) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
                maxWidth = dp(132)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(6), 0, dp(2), 0)
            }
            val close = TextView(this).apply {
                text = "×"
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(Palette.FAINT)
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                setBackgroundResource(R.drawable.bg_nav_action)
                setOnClickListener { closeTab(i) }
            }
            row.addView(icon)
            row.addView(label)
            row.addView(close)
            tabContainer.addView(row)
        }
        navTabCount.visibility = if (tabs.size > 1) View.VISIBLE else View.GONE
        navTabCount.text = tabs.size.toString()
        updateNavState()
    }
    private fun updateNavState() {
        navBack.setColorFilter(if (backStack.isNotEmpty()) Palette.FG else Palette.FAINT)
        navForward.setColorFilter(if (forwardStack.isNotEmpty()) Palette.FG else Palette.FAINT)
    }

    private fun activateTab(index: Int) {
        if (index == active) return
        if (editing && currentTab()?.kind == TabKind.NOTE) saveEditor()
        editing = false
        active = index
        renderTabStrip()
        showTab(index)
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        if (editing && index == active && currentTab()?.kind == TabKind.NOTE) saveEditor()
        tabs.removeAt(index)
        if (tabs.isEmpty()) tabs.add(Tab(TabKind.EMPTY))
        active = active.coerceAtMost(tabs.size - 1)
        if (index < active) active--
        editing = false
        renderTabStrip()
        showTab(active)
    }

    private fun showTabMenu(index: Int) {
        val t = tabs.getOrNull(index) ?: return
        val items = if (t.kind == TabKind.NOTE) arrayOf("Rename note", "Delete note", "Close tab") else arrayOf("Close tab")
        AlertDialog.Builder(this)
            .setItems(items) { _, which ->
                when (items[which]) {
                    "Rename note" -> renameNoteDialog(t.key)
                    "Delete note" -> confirmDeleteNote(t.key)
                    "Close tab" -> closeTab(index)
                }
            }
            .show()
    }

    private fun showTab(index: Int) {
        val t = tabs.getOrNull(index) ?: return
        val noteMode = t.kind == TabKind.NOTE
        btnModeToggle.visibility = if (noteMode) View.VISIBLE else View.GONE
        paneNote.visibility = View.GONE
        paneEdit.visibility = View.GONE
        paneCanvas.visibility = View.GONE
        panePdf.visibility = View.GONE
        paneGraph.visibility = View.GONE
        paneSearch.visibility = View.GONE
        paneSync.visibility = View.GONE
        paneEmpty.visibility = View.GONE
        when (t.kind) {
            TabKind.NOTE -> if (editing && isMarkdown(t.key)) showEdit() else showRead()
            TabKind.GRAPH -> {
                paneGraph.visibility = View.VISIBLE
                ensureGraph()
            }
            TabKind.SEARCH -> {
                paneSearch.visibility = View.VISIBLE
                runSearchNow()
            }
            TabKind.SYNC -> paneSync.visibility = View.VISIBLE
            TabKind.EMPTY -> paneEmpty.visibility = View.VISIBLE
        }
        updateModeButton()
    }

    private fun isMarkdown(path: String): Boolean = path.endsWith(".md", true) || !NoteStore.isAttachment(path)

    private fun updateModeButton() {
        val t = currentTab()
        if (t == null || t.kind != TabKind.NOTE || !isMarkdown(t.key)) {
            btnModeToggle.visibility = View.GONE
            return
        }
        btnModeToggle.visibility = View.VISIBLE
        btnModeToggle.setImageResource(if (editing) R.drawable.ic_book else R.drawable.ic_pencil)
        btnModeToggle.contentDescription = getString(if (editing) R.string.toggle_to_reading else R.string.toggle_to_editing)
    }

    // ---- Opening notes & history -----------------------------------------

    private fun openNote(path: String, newTab: Boolean = false, pushHistory: Boolean = true) {
        if (!File(vaultDir, path).isFile) {
            Toast.makeText(this, getString(R.string.not_found, path), Toast.LENGTH_SHORT).show()
            return
        }
        if (editing && currentTab()?.kind == TabKind.NOTE) saveEditor()
        editing = false
        if (newTab) {
            active = addTab(Tab(TabKind.NOTE, path))
        } else {
            val cur = currentTab()
            if (cur != null && cur.kind == TabKind.NOTE) {
                if (pushHistory && cur.key != path) {
                    backStack.addLast(cur.key)
                    forwardStack.clear()
                }
                cur.key = path
            } else if (cur != null) {
                cur.kind = TabKind.NOTE
                cur.key = path
            } else {
                tabs.add(Tab(TabKind.NOTE, path))
                active = tabs.size - 1
            }
        }
        renderTabStrip()
        showTab(active)
    }

    private fun openSpecial(kind: TabKind) {
        val existing = tabs.indexOfFirst { it.kind == kind }
        if (existing >= 0) {
            if (existing == active) showTab(active) else activateTab(existing)
            return
        }
        if (editing && currentTab()?.kind == TabKind.NOTE) saveEditor()
        editing = false
        active = addTab(Tab(kind))
        renderTabStrip()
        showTab(active)
    }

    private fun goBack() {
        if (backStack.isEmpty()) return
        val cur = currentTab()
        if (cur != null && cur.kind == TabKind.NOTE) {
            if (editing) saveEditor()
            forwardStack.addLast(cur.key)
            cur.key = backStack.removeLast()
            editing = false
            renderTabStrip()
            showTab(active)
        }
    }

    private fun goForward() {
        if (forwardStack.isEmpty()) return
        val cur = currentTab()
        if (cur != null && cur.kind == TabKind.NOTE) {
            if (editing) saveEditor()
            backStack.addLast(cur.key)
            cur.key = forwardStack.removeLast()
            editing = false
            renderTabStrip()
            showTab(active)
        }
    }

    private fun openWikilink(target: String) {
        val notes = NoteStore.listNotes(vaultDir)
        val hit = NoteStore.resolve(target, notes)
        if (hit != null) openNote(hit.path) else Toast.makeText(this, getString(R.string.not_found, target), Toast.LENGTH_SHORT).show()
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    // ---- Reading view ----------------------------------------------------

    private fun showRead() {
        val t = currentTab() ?: return
        if (t.kind != TabKind.NOTE) return
        val path = t.key
        when {
            path.endsWith(".pdf", true) -> { showPdf(path); return }
            path.endsWith(".canvas", true) -> { showCanvas(path); return }
        }
        val mdText = runCatching { NoteStore.read(vaultDir, path) }.getOrDefault("")
        lastRenderedPath = path
        paneNote.visibility = View.VISIBLE
        paneEdit.visibility = View.GONE
        paneCanvas.visibility = View.GONE
        panePdf.visibility = View.GONE
        updateModeButton()

        inlineTitle.text = path.substringAfterLast('/').removeSuffix(".md")
        val doc = Markdown.parse(mdText)

        frontmatterList.removeAllViews()
        frontmatterList.visibility = if (doc.frontmatter.isEmpty()) View.GONE else View.VISIBLE
        for ((k, v) in doc.frontmatter) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3)) }
            val key = TextView(this).apply {
                text = k
                textSize = 12f
                setTextColor(Palette.MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            val value = TextView(this).apply {
                text = v
                textSize = 13f
                setTextColor(Palette.FG)
            }
            row.addView(key)
            row.addView(value)
            frontmatterList.addView(row)
        }

        noteContent.text = renderer.render(doc)
        noteContent.movementMethod = LinkMovementMethod.getInstance()
        noteContent.setLinkTextColor(Palette.ACCENT)

        val notes = NoteStore.listNotes(vaultDir)
        val current = notes.firstOrNull { it.path == path } ?: Note(path, inlineTitle.text.toString())
        val bl = NoteStore.backlinksWithContext(vaultDir, notes, current)
        backlinksHeader.text = getString(R.string.linked_mentions_fmt, bl.size)
        backlinksList.removeAllViews()
        if (bl.isEmpty()) {
            val empty = TextView(this).apply {
                text = getString(R.string.no_backlinks)
                textSize = 13f
                setTextColor(Palette.FAINT)
                setPadding(0, dp(4), 0, 0)
            }
            backlinksList.addView(empty)
        } else {
            for ((index, b) in bl.withIndex()) {
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    setBackgroundResource(R.drawable.bg_row)
                    isClickable = true
                    setOnClickListener { openNote(b.note.path) }
                }
                val title = TextView(this).apply {
                    text = b.note.title
                    textSize = 15f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(Palette.FG)
                }
                val ctx = TextView(this).apply {
                    text = b.line.take(140)
                    textSize = 13f
                    setTextColor(Palette.MUTED)
                    maxLines = 2
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setPadding(0, dp(3), 0, 0)
                }
                box.addView(title)
                box.addView(ctx)
                backlinksList.addView(box)
                if (index < bl.size - 1) {
                    backlinksList.addView(View(this).apply {
                        setBackgroundColor(Palette.DIVIDER)
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                    })
                }
            }
        }
        noteWords.text = getString(R.string.words_fmt, NoteStore.wordCount(Markdown.plainText(mdText)))
        paneNote.scrollTo(0, 0)
    }

    // ---- PDF & canvas viewers --------------------------------------------

    private fun showPdf(path: String) {
        val t = currentTab() ?: return
        if (t.kind != TabKind.NOTE) return
        lastRenderedPath = path
        paneNote.visibility = View.GONE
        paneEdit.visibility = View.GONE
        paneCanvas.visibility = View.GONE
        panePdf.visibility = View.VISIBLE
        updateModeButton()
        pdfPages.removeAllViews()
        pdfStatus.visibility = View.VISIBLE
        pdfStatus.text = getString(R.string.pdf_loading)
        val file = File(vaultDir, path)
        val targetW = (resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(120)
        exec.execute {
            val bitmaps = ArrayList<android.graphics.Bitmap>()
            var err: String? = null
            var renderer: android.graphics.pdf.PdfRenderer? = null
            try {
                val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = android.graphics.pdf.PdfRenderer(fd)
                for (i in 0 until renderer.pageCount) {
                    val page = renderer.openPage(i)
                    try {
                        val h = (page.height.toFloat() * targetW / page.width).toInt().coerceAtLeast(1)
                        val bmp = android.graphics.Bitmap.createBitmap(targetW, h, android.graphics.Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(bmp).drawColor(0xFFFFFFFF.toInt())
                        page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps.add(bmp)
                    } finally {
                        page.close()
                    }
                }
            } catch (e: Exception) {
                err = e.message ?: e.javaClass.simpleName
            } finally {
                runCatching { renderer?.close() }
            }
            main.post {
                if (isFinishing) return@post
                val cur = currentTab()
                if (cur == null || cur.kind != TabKind.NOTE || cur.key != path) return@post
                if (err != null) {
                    pdfStatus.visibility = View.VISIBLE
                    pdfStatus.text = getString(R.string.pdf_error, err)
                } else if (bitmaps.isEmpty()) {
                    pdfStatus.visibility = View.VISIBLE
                    pdfStatus.text = getString(R.string.pdf_empty)
                } else {
                    pdfStatus.visibility = View.GONE
                    for (bmp in bitmaps) {
                        pdfPages.addView(ImageView(this).apply {
                            setImageBitmap(bmp)
                            adjustViewBounds = true
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                            ).apply { bottomMargin = dp(12) }
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(0xFFFFFFFF.toInt())
                                cornerRadius = dp(6).toFloat()
                            }
                            elevation = dp(3).toFloat()
                        })
                    }
                }
            }
        }
    }

    private fun showCanvas(path: String) {
        val t = currentTab() ?: return
        if (t.kind != TabKind.NOTE) return
        lastRenderedPath = path
        paneNote.visibility = View.GONE
        paneEdit.visibility = View.GONE
        panePdf.visibility = View.GONE
        paneCanvas.visibility = View.VISIBLE
        updateModeButton()
        canvasInfo.text = getString(R.string.canvas_loading)
        val text = runCatching { File(vaultDir, path).readText() }.getOrDefault("")
        val doc = CanvasDoc.parse(text)
        if (doc == null) {
            canvasView.setDoc(CanvasDoc(emptyList(), emptyList()))
            canvasInfo.text = getString(R.string.canvas_error, path.substringAfterLast('/'))
            return
        }
        canvasView.setDoc(doc)
        canvasInfo.text = getString(R.string.canvas_hint_fmt, doc.nodes.size, doc.edges.size)
    }

    // ---- Editing view (live preview) -------------------------------------

    private fun showEdit() {
        val t = currentTab() ?: return
        if (t.kind != TabKind.NOTE || !isMarkdown(t.key)) return
        val path = t.key
        val text = runCatching { NoteStore.read(vaultDir, path) }.getOrDefault("")
        loadingEditor = true
        editor.setText(text)
        loadingEditor = false
        editorDirty = false
        lastRenderedPath = path
        paneNote.visibility = View.GONE
        paneEdit.visibility = View.VISIBLE
        updateModeButton()
        val line = 0
        editor.post { LiveHighlighter.apply(editor.text, line) }
        editor.setSelection(0)
    }

    private fun saveEditor(): Boolean {
        val t = currentTab() ?: return false
        if (t.kind != TabKind.NOTE || t.key.isEmpty() || !isMarkdown(t.key)) return false
        val changed = editorDirty
        runCatching { NoteStore.write(vaultDir, t.key, editor.text.toString()) }
        editorDirty = false
        return changed
    }

    private fun toggleMode() {
        val t = currentTab() ?: return
        if (t.kind != TabKind.NOTE || !isMarkdown(t.key)) return
        if (editing) {
            saveEditor()
            editing = false
            showRead()
        } else {
            editing = true
            showEdit()
        }
    }

    private fun buildToolbar() {
        val options = listOf(
            R.string.tb_wikilink to { insertPair("[[", "]]") },
            R.string.tb_bold to { insertPair("**", "**") },
            R.string.tb_italic to { insertPair("*", "*") },
            R.string.tb_strike to { insertPair("~~", "~~") },
            R.string.tb_heading to { insertLineStart("# ") },
            R.string.tb_code to { insertPair("`", "`") },
            R.string.tb_bullet to { insertLineStart("- ") },
            R.string.tb_task to { insertLineStart("- [ ] ") },
            R.string.tb_quote to { insertLineStart("> ") },
            R.string.tb_link to { insertPair("[", "]()") },
        )
        for ((res, action) in options) {
            val b = TextView(this).apply {
                text = getString(res)
                textSize = 15f
                typeface = Typeface.MONOSPACE
                setTextColor(Palette.FG)
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_btn_text)
                minWidth = dp(42)
                setPadding(dp(8), 0, dp(8), 0)
                isClickable = true
                setOnClickListener { action() }
            }
            toolbar.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)).apply {
                marginStart = dp(1)
                marginEnd = dp(1)
            })
        }
    }

    private fun insertPair(prefix: String, suffix: String) {
        val s = editor.selectionStart.coerceAtLeast(0)
        val e = editor.selectionEnd.coerceAtLeast(s)
        val selected = editor.text.subSequence(s, e).toString()
        editor.text.replace(s, e, prefix + selected + suffix)
        editor.setSelection(s + prefix.length + selected.length)
        editor.requestFocus()
    }

    private fun insertLineStart(marker: String) {
        val s = editor.selectionStart.coerceAtLeast(0)
        val text = editor.text
        var lineStart = s
        while (lineStart > 0 && text[lineStart - 1] != '\n') lineStart--
        editor.text.insert(lineStart, marker)
        editor.setSelection(s + marker.length)
        editor.requestFocus()
    }

    // ---- Drawer ----------------------------------------------------------

    private fun showDrawer() {
        closeOverlays()
        val overlay = FrameLayout(this)
        val backdrop = View(this).apply {
            setBackgroundColor(0xB3000000.toInt())
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            alpha = 0f
            setOnClickListener { closeOverlays() }
        }
        val panelWidth = min((resources.displayMetrics.widthPixels * 0.84f).toInt(), dp(336))
        val panel = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Palette.SURFACE)
                setStroke(dp(1) / 2, Palette.BORDER)
            }
            elevation = dp(16).toFloat()
            layoutParams = FrameLayout.LayoutParams(panelWidth, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(12))
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 21f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Palette.FG)
        })
        header.addView(TextView(this).apply {
            text = vaultLabelText()
            textSize = 12f
            setTextColor(Palette.MUTED)
            setPadding(0, dp(2), 0, 0)
        })
        inner.addView(header)
        inner.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        })

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(16))
        }

        fun fillRows() {
            col.removeAllViews()
            col.addView(drawerRow(getString(R.string.drawer_new_note), R.drawable.ic_plus, 0, false) {
                closeOverlays()
                createNoteAndEdit("")
            })
            col.addView(drawerSection(getString(R.string.drawer_files)))
            val notes = NoteStore.listDocs(vaultDir)
            val tree = NoteStore.buildTree(notes, collapsedFolders)
            val currentPath = if (currentTab()?.kind == TabKind.NOTE) currentTab()!!.key else null
            for (item in tree) {
                if (item.isFolder) {
                    val expanded = item.path !in collapsedFolders
                    col.addView(drawerRow(
                        item.name,
                        if (expanded) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right,
                        item.depth, false, iconSize = 14,
                    ) {
                        if (expanded) collapsedFolders.add(item.path) else collapsedFolders.remove(item.path)
                        fillRows()
                    })
                } else {
                    val isCurrent = item.path == currentPath
                    val iconRes = if (item.path.endsWith(".canvas", true)) R.drawable.ic_graph else R.drawable.ic_file
                    col.addView(drawerRow(item.name, 0, item.depth, isCurrent, icon = iconRes, longClick = {
                        AlertDialog.Builder(this)
                            .setItems(arrayOf("Rename note", "Delete note")) { _, which ->
                                if (which == 0) renameNoteDialog(item.path) else confirmDeleteNote(item.path)
                            }.show()
                    }) {
                        closeOverlays()
                        openNote(item.path)
                    })
                }
            }
            col.addView(drawerDivider())
            col.addView(drawerSection(getString(R.string.drawer_views)))
            col.addView(drawerRow(getString(R.string.drawer_graph), R.drawable.ic_graph, 0, false) {
                closeOverlays(); openSpecial(TabKind.GRAPH)
            })
            col.addView(drawerRow(getString(R.string.drawer_search), R.drawable.ic_search, 0, false) {
                closeOverlays(); openSpecial(TabKind.SEARCH)
            })
            col.addView(drawerRow(getString(R.string.drawer_sync), R.drawable.ic_sync, 0, false) {
                closeOverlays(); openSpecial(TabKind.SYNC)
            })
            col.addView(drawerRow(getString(R.string.drawer_palette), R.drawable.ic_command, 0, false) {
                closeOverlays(); showPalette()
            })
            col.addView(drawerRow(getString(R.string.drawer_scheme), R.drawable.ic_palette, 0, false) {
                closeOverlays(); showSchemePicker()
            })
        }
        fillRows()
        drawerRefresh = { fillRows() }
        scroll.addView(col)
        inner.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        panel.addView(inner)
        panel.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER_STRONG)
            layoutParams = FrameLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END)
        })

        overlay.addView(backdrop)
        overlay.addView(panel)
        root.addView(overlay)
        overlays.add(overlay)
        panel.translationX = -panelWidth.toFloat()
        panel.animate().translationX(0f).setDuration(200)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        backdrop.animate().alpha(1f).setDuration(200).start()
    }

    private fun drawerSection(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 11f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.1f
        setTextColor(Palette.FAINT)
        setPadding(dp(12), dp(16), dp(12), dp(6))
    }

    private fun drawerDivider(): View = View(this).apply {
        setBackgroundColor(Palette.BORDER)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = dp(12)
            bottomMargin = dp(4)
            marginStart = dp(8)
            marginEnd = dp(8)
        }
    }

    private fun drawerRow(
        label: String,
        iconRes: Int,
        depth: Int,
        highlight: Boolean,
        icon: Int = iconRes,
        iconSize: Int = 17,
        longClick: (() -> Unit)? = null,
        onClick: () -> Unit,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12 + depth * 16), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
            setBackgroundResource(R.drawable.bg_row)
            isClickable = true
            setOnClickListener { onClick() }
            if (longClick != null) setOnLongClickListener { longClick(); true }
        }
        val iconView = ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(if (highlight) Palette.ACCENT else Palette.MUTED)
            layoutParams = LinearLayout.LayoutParams(dp(iconSize), dp(iconSize))
        }
        val labelView = TextView(this).apply {
            text = label
            textSize = 14.5f
            typeface = if (highlight) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
            setTextColor(if (highlight) Palette.ACCENT else Palette.FG)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(10), 0, 0, 0)
        }
        row.addView(iconView)
        row.addView(labelView)
        return row
    }

    private fun vaultLabelText(): String {
        val label = prefs.getString("connection_label", null)
        return if (label != null) getString(R.string.vault_fmt, label.removePrefix("Connected · ")) else getString(R.string.vault_local)
    }

    // ---- Quick switcher / tab switcher / command palette -----------------

    private fun overlayBase(panel: LinearLayout, marginTop: Int = dp(14)) {
        closeOverlays()
        val overlay = FrameLayout(this)
        val backdrop = View(this).apply {
            setBackgroundColor(0xB3000000.toInt())
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            alpha = 0f
            setOnClickListener { closeOverlays() }
        }
        panel.elevation = dp(16).toFloat()
        panel.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            leftMargin = dp(12)
            rightMargin = dp(12)
            topMargin = marginTop
        }
        overlay.addView(backdrop)
        overlay.addView(panel)
        root.addView(overlay)
        overlays.add(overlay)
        panel.alpha = 0f
        panel.translationY = -dp(8).toFloat()
        panel.animate().alpha(1f).translationY(0f).setDuration(160)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        backdrop.animate().alpha(1f).setDuration(160).start()
    }

    private fun closeOverlays() {
        for (v in overlays) root.removeView(v)
        overlays.clear()
        drawerRefresh = null
    }

    private fun showQuickSwitcher() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val input = EditText(this).apply {
            hint = getString(R.string.quick_switcher_hint)
            setTextColor(Palette.FG)
            setHintTextColor(Palette.FAINT)
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            textSize = 16f
            isSingleLine = true
        }
        val list = ListView(this).apply {
            divider = android.graphics.drawable.ColorDrawable(Palette.DIVIDER)
            dividerHeight = 1
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340))
        }
        panel.addView(input)
        panel.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = dp(8)
            }
        })
        panel.addView(list)
        panel.addView(TextView(this).apply {
            text = getString(R.string.switcher_footer)
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Palette.FAINT)
            setPadding(0, dp(10), 0, dp(4))
        })
        overlayBase(panel)

        val notes = NoteStore.listDocs(vaultDir)
        var rows: List<Pair<String, Any>> = emptyList()
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = rows.size
            override fun getItem(position: Int): Any = rows[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val (title, payload) = rows[position]
                val isCreate = payload is String
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                }
                row.addView(ImageView(this@MainActivity).apply {
                    setImageResource(if (isCreate) R.drawable.ic_plus else R.drawable.ic_file)
                    setColorFilter(if (isCreate) Palette.ACCENT else Palette.MUTED)
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                })
                val texts = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, 0, 0)
                }
                texts.addView(TextView(this@MainActivity).apply {
                    text = title
                    textSize = 15f
                    setTextColor(if (isCreate) Palette.ACCENT else Palette.FG)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
                if (payload is Note) {
                    texts.addView(TextView(this@MainActivity).apply {
                        text = payload.path
                        textSize = 12f
                        setTextColor(Palette.MUTED)
                    })
                }
                row.addView(texts)
                return row
            }
        }
        list.adapter = adapter
        fun refresh(q: String) {
            val query = q.trim()
            val out = ArrayList<Pair<String, Any>>()
            if (query.isNotEmpty()) {
                out.add(getString(R.string.quick_switcher_create_fmt, query) to query)
                for (n in NoteStore.fuzzySearch(notes, query, 30)) out.add(n.title to n)
            } else {
                for (n in notes.take(40)) out.add(n.title to n)
            }
            rows = out
            adapter.notifyDataSetChanged()
        }
        refresh("")
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh(s?.toString().orEmpty()) }
        })
        list.setOnItemClickListener { _, _, position, _ ->
            val (_, payload) = rows.getOrNull(position) ?: return@setOnItemClickListener
            closeOverlays()
            if (payload is Note) openNote(payload.path) else createNoteAndEdit(payload as String)
        }
        input.requestFocus()
    }

    private fun showTabSwitcher() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dp(8), dp(14), dp(8), dp(10))
        }
        panel.addView(TextView(this).apply {
            text = getString(R.string.tab_switcher_title)
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Palette.FG)
            setPadding(dp(14), dp(2), dp(10), dp(10))
        })
        panel.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        })
        val tabIcon = mapOf(
            TabKind.NOTE to R.drawable.ic_file, TabKind.GRAPH to R.drawable.ic_graph,
            TabKind.SEARCH to R.drawable.ic_search, TabKind.SYNC to R.drawable.ic_sync,
            TabKind.EMPTY to R.drawable.ic_file,
        )
        for ((i, t) in tabs.withIndex()) {
            val title = when (t.kind) {
                TabKind.NOTE -> t.key.substringAfterLast('/').removeSuffix(".md")
                TabKind.GRAPH -> getString(R.string.tab_graph)
                TabKind.SEARCH -> getString(R.string.drawer_search)
                TabKind.SYNC -> getString(R.string.drawer_sync)
                TabKind.EMPTY -> getString(R.string.tab_notes)
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(2) }
                setBackgroundResource(R.drawable.bg_row)
                isClickable = true
                setOnClickListener {
                    closeOverlays()
                    activateTab(i)
                }
            }
            row.addView(ImageView(this).apply {
                setImageResource(tabIcon.getValue(t.kind))
                setColorFilter(if (i == active) Palette.ACCENT else Palette.MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
            })
            row.addView(TextView(this).apply {
                text = title
                textSize = 15f
                setTextColor(if (i == active) Palette.ACCENT else Palette.FG)
                typeface = if (i == active) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
                setPadding(dp(12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(TextView(this).apply {
                text = "×"
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(Palette.MUTED)
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                setBackgroundResource(R.drawable.bg_nav_action)
                setOnClickListener {
                    closeOverlays()
                    closeTab(i)
                }
            })
            panel.addView(row)
        }
        panel.addView(TextView(this).apply {
            text = getString(R.string.tab_switcher_new)
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Palette.ACCENT)
            setPadding(dp(14), dp(12), dp(10), dp(12))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(4) }
            setBackgroundResource(R.drawable.bg_row)
            setOnClickListener {
                closeOverlays()
                createNoteAndEdit("")
            }
        })
        overlayBase(panel)
    }

    private fun showPalette() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val input = EditText(this).apply {
            hint = getString(R.string.palette_hint)
            setTextColor(Palette.FG)
            setHintTextColor(Palette.FAINT)
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            textSize = 16f
            isSingleLine = true
        }
        val list = ListView(this).apply {
            divider = android.graphics.drawable.ColorDrawable(Palette.DIVIDER)
            dividerHeight = 1
            selector = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(340))
        }
        panel.addView(input)
        panel.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = dp(8)
            }
        })
        panel.addView(list)
        panel.addView(TextView(this).apply {
            text = getString(R.string.palette_footer)
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Palette.FAINT)
            setPadding(0, dp(10), 0, dp(4))
        })
        overlayBase(panel)

        val commands = listOf<Pair<Int, () -> Unit>>(
            R.string.cmd_new_note to { closeOverlays(); createNoteAndEdit("") },
            R.string.cmd_quick_switcher to { closeOverlays(); showQuickSwitcher() },
            R.string.cmd_graph to { closeOverlays(); openSpecial(TabKind.GRAPH) },
            R.string.cmd_search to { closeOverlays(); openSpecial(TabKind.SEARCH) },
            R.string.cmd_sync to { closeOverlays(); openSpecial(TabKind.SYNC) },
            R.string.cmd_toggle_mode to { closeOverlays(); toggleMode() },
            R.string.cmd_sync_now to { closeOverlays(); openSpecial(TabKind.SYNC); doSync() },
            R.string.cmd_close_tab to { closeOverlays(); closeTab(active) },
            R.string.cmd_rename to { closeOverlays(); currentTab()?.takeIf { it.kind == TabKind.NOTE }?.let { renameNoteDialog(it.key) } },
            R.string.cmd_delete to { closeOverlays(); currentTab()?.takeIf { it.kind == TabKind.NOTE }?.let { confirmDeleteNote(it.key) } },
            R.string.cmd_scheme to { closeOverlays(); showSchemePicker() },
        )
        var shown = commands
        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = shown.size
            override fun getItem(position: Int): Any = shown[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val row = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                }
                row.addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_command)
                    setColorFilter(Palette.MUTED)
                    layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                })
                row.addView(TextView(this@MainActivity).apply {
                    text = getString(shown[position].first)
                    textSize = 15f
                    setTextColor(Palette.FG)
                    setPadding(dp(12), 0, 0, 0)
                })
                return row
            }
        }
        list.adapter = adapter
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                shown = if (q.isEmpty()) commands else commands.filter { getString(it.first).lowercase().contains(q) }
                adapter.notifyDataSetChanged()
            }
        })
        list.setOnItemClickListener { _, _, position, _ ->
            shown.getOrNull(position)?.second?.invoke()
        }
        input.requestFocus()
    }

    private fun showSchemePicker() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sheet)
            setPadding(dp(8), dp(14), dp(8), dp(10))
        }
        panel.addView(TextView(this).apply {
            text = getString(R.string.scheme_title)
            textSize = 16f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Palette.FG)
            setPadding(dp(14), dp(2), dp(10), dp(10))
        })
        panel.addView(View(this).apply {
            setBackgroundColor(Palette.BORDER)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply {
                marginStart = dp(8)
                marginEnd = dp(8)
            }
        })
        val activeKey = prefs.getString("scheme", "silica")
        for (sc in Schemes.ALL) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)).apply { topMargin = dp(2) }
                setBackgroundResource(R.drawable.bg_row)
                isClickable = true
                setOnClickListener { selectScheme(sc.key) }
            }
            val swatch = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(sc.swatchBg)
                    setStroke(if (sc.key == activeKey) dp(2) else dp(1), if (sc.key == activeKey) Palette.ACCENT else Palette.BORDER_STRONG)
                    cornerRadius = dp(9).toFloat()
                }
            }
            swatch.addView(View(this).apply {
                layoutParams = FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(sc.swatchAccent)
                    cornerRadius = dp(4).toFloat()
                }
            })
            row.addView(swatch)
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(TextView(this).apply {
                text = sc.name
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (sc.key == activeKey) Palette.ACCENT else Palette.FG)
            })
            texts.addView(TextView(this).apply {
                text = sc.subtitle
                textSize = 12f
                setTextColor(Palette.MUTED)
            })
            row.addView(texts)
            if (sc.key == activeKey) {
                row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_check)
                    setColorFilter(Palette.ACCENT)
                    layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                })
            }
            panel.addView(row)
        }
        overlayBase(panel)
    }

    private fun selectScheme(key: String) {
        val cur = currentTab()
        val edit = prefs.edit().putString("scheme", key)
        if (cur != null && cur.kind == TabKind.NOTE && cur.key.isNotEmpty()) edit.putString("reopen", cur.key)
        edit.apply()
        recreate()
    }

    // ---- Note actions ----------------------------------------------------

    private fun createNoteAndEdit(name: String) {
        val path = NoteStore.create(vaultDir, name)
        graphDirty = true
        editing = true
        active = addTab(Tab(TabKind.NOTE, path))
        renderTabStrip()
        showTab(active)
        editor.requestFocus()
    }

    private fun renameNoteDialog(path: String) {
        val input = EditText(this).apply {
            setText(path.substringAfterLast('/').removeSuffix(".md"))
            setTextColor(Palette.FG)
            setHintTextColor(Palette.FAINT)
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            textSize = 16f
            isSingleLine = true
        }
        val wrap = FrameLayout(this).apply {
            setPadding(dp(20), dp(12), dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.rename_title)
            .setView(wrap)
            .setPositiveButton(R.string.rename_positive) { _, _ ->
                val newPath = runCatching { NoteStore.rename(vaultDir, path, input.text.toString()) }.getOrNull() ?: return@setPositiveButton
                graphDirty = true
                for (t in tabs) if (t.kind == TabKind.NOTE && t.key == path) t.key = newPath
                replaceInStack(backStack, path, newPath)
                replaceInStack(forwardStack, path, newPath)
                renderTabStrip()
                showTab(active)
            }
            .setNegativeButton(R.string.reset_negative, null)
            .show()
    }

    private fun replaceInStack(stack: ArrayDeque<String>, old: String, new: String) {
        val copy = stack.map { if (it == old) new else it }
        stack.clear()
        for (s in copy) stack.addLast(s)
    }

    private fun confirmDeleteNote(path: String) {
        val title = path.substringAfterLast('/').removeSuffix(".md")
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, title))
            .setPositiveButton(R.string.delete_positive) { _, _ ->
                NoteStore.delete(vaultDir, path)
                graphDirty = true
                for (t in tabs) if (t.kind == TabKind.NOTE && t.key == path) { t.kind = TabKind.EMPTY; t.key = "" }
                backStack.remove(path)
                forwardStack.remove(path)
                editing = false
                renderTabStrip()
                showTab(active)
            }
            .setNegativeButton(R.string.reset_negative, null)
            .show()
    }

    // ---- Search ----------------------------------------------------------

    private fun scheduleSearch() {
        searchRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable { runSearchNow() }
        searchRunnable = r
        main.postDelayed(r, 180)
    }

    private fun runSearchNow() {
        val q = searchInput.text?.toString()?.trim().orEmpty()
        if (q.isEmpty()) {
            searchHits = emptyList()
            searchAdapter.notifyDataSetChanged()
            searchSummary.text = getString(R.string.search_pane_empty)
            return
        }
        val notes = NoteStore.listNotes(vaultDir)
        exec.execute {
            val hits = NoteStore.search(vaultDir, notes, q)
            main.post {
                if (isFinishing) return@post
                searchHits = hits
                searchAdapter.notifyDataSetChanged()
                val files = hits.map { it.note.path }.distinct().size
                searchSummary.text = if (hits.isEmpty()) getString(R.string.search_pane_no_results, q)
                else getString(R.string.search_pane_results_fmt, hits.size, files)
            }
        }
    }

    private inner class SearchAdapter : BaseAdapter() {
        override fun getCount(): Int = searchHits.size
        override fun getItem(position: Int): Any = searchHits[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val hit = searchHits[position]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
            }
            row.addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_file)
                setColorFilter(Palette.FAINT)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { topMargin = dp(2) }
            })
            val col = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
            }
            col.addView(TextView(this@MainActivity).apply {
                text = hit.note.title
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Palette.FG)
            })
            val line = hit.line.trim()
            val trimmedStart = if (line.isEmpty()) 0 else hit.line.indexOf(line.take(1))
            val snippet = SpannableStringBuilder(line.take(160))
            val ms = (hit.matchStart - trimmedStart).coerceIn(0, snippet.length)
            val me = (hit.matchEnd - trimmedStart).coerceIn(ms, snippet.length)
            if (me > ms) {
                snippet.setSpan(ForegroundColorSpan(Palette.ACCENT), ms, me, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                snippet.setSpan(StyleSpan(Typeface.BOLD), ms, me, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            col.addView(TextView(this@MainActivity).apply {
                text = snippet
                textSize = 13f
                setTextColor(Palette.MUTED)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(3), 0, 0)
            })
            row.addView(col)
            return row
        }
    }

    // ---- Graph -----------------------------------------------------------

    private fun ensureGraph() {
        if (!graphDirty && graphView.hasGraph()) return
        graphDirty = false
        graphInfo.text = getString(R.string.graph_loading)
        exec.execute {
            val g = GraphData.build(vaultDir)
            main.post {
                if (isFinishing) return@post
                graphView.setGraph(g)
                graphInfo.text = if (g.nodes.isEmpty()) getString(R.string.graph_empty)
                else getString(R.string.graph_hint_fmt, g.nodes.size, g.edges.size)
            }
        }
    }

    // ---- Debug-build automation hook -------------------------------------

    private fun maybeRunFromIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        intent.getStringExtra("scheme")?.let { key ->
            if (key != prefs.getString("scheme", "silica")) { selectScheme(key); return }
        }
        when (intent.getStringExtra("tab")) {
            "graph" -> openSpecial(TabKind.GRAPH)
            "search" -> openSpecial(TabKind.SEARCH)
            "sync" -> openSpecial(TabKind.SYNC)
        }
        intent.getStringExtra("query")?.let {
            searchInput.setText(it)
            runSearchNow()
        }
        intent.getStringExtra("open")?.let { openNote(it, newTab = intent.getBooleanExtra("newtab", false)) }
        intent.getStringExtra("edit")?.let { p ->
            openNote(p)
            editing = true
            showEdit()
            intent.getStringExtra("append")?.let { text ->
                editor.append(text)
                if (intent.getBooleanExtra("dirty", false)) editorDirty = true else saveEditor()
            }
        }
        if (intent.getBooleanExtra("drawer", false)) {
            showDrawer()
            intent.getStringExtra("collapse")?.let { path ->
                if (path in collapsedFolders) collapsedFolders.remove(path) else collapsedFolders.add(path)
                drawerRefresh?.invoke()
            }
        }
        if (intent.getBooleanExtra("switcher", false)) showQuickSwitcher()
        if (intent.getBooleanExtra("palette", false)) showPalette()
        if (intent.getBooleanExtra("schemes", false)) showSchemePicker()
        if (intent.getBooleanExtra("tabs", false)) showTabSwitcher()
        val host = intent.getStringExtra("host") ?: return
        inputHost.setText(host)
        intent.getStringExtra("port")?.let { inputPort.setText(it) }
        intent.getStringExtra("token")?.let { inputToken.setText(it) }
        if (intent.getBooleanExtra("autosync", false)) {
            openSpecial(TabKind.SYNC)
            inputHost.post { doSync() }
        } else if (intent.getBooleanExtra("autoconnect", false)) {
            openSpecial(TabKind.SYNC)
            inputHost.post { doConnect() }
        }
    }

    // ---- Sync & hub (unchanged flow) -------------------------------------

    private fun readConfig(): Triple<String, Int, String>? {
        val host = inputHost.text.toString().trim()
        val port = inputPort.text.toString().trim().toIntOrNull()
        val token = inputToken.text.toString().trim()
        if (host.isEmpty()) {
            showConnectError(getString(R.string.err_host))
            return null
        }
        if (port == null || port !in 1..65535) {
            showConnectError(getString(R.string.err_port))
            return null
        }
        if (token.isEmpty()) {
            showConnectError(getString(R.string.err_code))
            return null
        }
        showConnectError(null)
        return Triple(host, port, token)
    }

    private fun saveConfig(host: String, port: Int, token: String) {
        prefs.edit()
            .putString("host", host)
            .putString("port", port.toString())
            .putString("token", token)
            .apply()
    }

    private fun showConnectError(msg: String?) {
        if (msg == null) {
            connectError.visibility = View.GONE
        } else {
            connectError.text = msg
            connectError.visibility = View.VISIBLE
        }
    }

    private fun setBusy(on: Boolean) {
        btnSync.isEnabled = !on
        btnConnect.isEnabled = !on
        progress.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun describe(e: Throwable): String = when {
        e is HubException && e.code == 401 -> getString(R.string.err_bad_token)
        e is SocketTimeoutException -> getString(R.string.err_timeout)
        e is ConnectException || e is UnknownHostException -> getString(R.string.err_connect)
        e is HubException -> "Hub error (${e.code}): ${e.message}"
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun setConnectedLabel(vaultName: String) {
        val connected = getString(R.string.connected_fmt, vaultName)
        prefs.edit().putString("connection_label", connected).apply()
        connectionState.text = connected
    }

    private fun doConnect() {
        val (host, port, token) = readConfig() ?: return
        setBusy(true)
        syncStatus.text = getString(R.string.checking_hub)
        exec.execute {
            try {
                val ping = HubClient(host, port, token).ping()
                saveConfig(host, port, token)
                main.post {
                    if (isFinishing) return@post
                    setBusy(false)
                    setConnectedLabel(ping.vault)
                    showConnectError(null)
                    if (syncStatus.text == getString(R.string.checking_hub)) {
                        syncStatus.text = getString(R.string.sync_idle)
                    }
                }
            } catch (e: Exception) {
                val msg = describe(e)
                main.post {
                    if (isFinishing) return@post
                    setBusy(false)
                    syncStatus.text = getString(R.string.sync_idle)
                    showConnectError(msg)
                }
            }
        }
    }

    private fun doSync() {
        val (host, port, token) = readConfig() ?: return
        saveConfig(host, port, token)
        setBusy(true)
        syncStatus.text = getString(R.string.syncing)
        resultSummary.visibility = View.GONE
        val vault = vaultDir
        val statePath = stateFile
        exec.execute {
            try {
                val client = HubClient(host, port, token)
                val ping = client.ping()
                val state = SyncState(statePath).apply { load() }
                val result = SyncEngine(vault, state, client, "phone").run()

                val timeText = SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date())
                val summary = getString(
                    R.string.summary_fmt,
                    result.pulled.size, result.pushed.size, result.conflicts.size,
                    result.deletedLocal.size + result.deletedRemote.size, result.errors.size,
                )
                val status = when {
                    result.errors.isNotEmpty() -> getString(R.string.status_synced_errors)
                    result.conflicts.isNotEmpty() -> getString(R.string.status_synced_conflict)
                    result.changed -> getString(R.string.status_synced_fmt, ping.vault)
                    else -> getString(R.string.status_up_to_date)
                }
                val items = ArrayList<Pair<String, String>>()
                result.conflicts.forEach { items.add("Conflict" to it) }
                result.pulled.forEach { items.add("Pulled" to it) }
                result.pushed.forEach { items.add("Pushed" to it) }
                result.deletedLocal.forEach { items.add("Removed locally" to it) }
                result.deletedRemote.forEach { items.add("Removed on hub" to it) }
                result.errors.forEach { items.add("Error" to it) }
                val encodedItems = encodeItems(items)
                val connected = getString(R.string.connected_fmt, ping.vault)
                prefs.edit()
                    .putString("connection_label", connected)
                    .putString("last_summary", summary)
                    .putString("last_time", timeText)
                    .putString("last_status", status)
                    .putString("last_items", encodedItems)
                    .apply()
                main.post {
                    if (isFinishing) return@post
                    setBusy(false)
                    setConnectedLabel(ping.vault)
                    syncStatus.text = status
                    lastSync.text = timeText
                    resultSummary.text = summary
                    resultSummary.visibility = View.VISIBLE
                    renderItems(items)
                    graphDirty = true
                    if (currentTab()?.kind == TabKind.NOTE && !editing) showRead()
                }
            } catch (e: Exception) {
                val msg = describe(e)
                main.post {
                    if (isFinishing) return@post
                    setBusy(false)
                    syncStatus.text = getString(R.string.sync_idle)
                    showConnectError(msg)
                }
            }
        }
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setTitle(R.string.reset_title)
            .setMessage(R.string.reset_message)
            .setPositiveButton(R.string.reset_positive) { _, _ ->
                stateFile.delete()
                prefs.edit()
                    .remove("last_summary")
                    .remove("last_time")
                    .remove("last_status")
                    .remove("last_items")
                    .apply()
                resultSummary.visibility = View.GONE
                lastSync.text = getString(R.string.never_synced)
                syncStatus.text = getString(R.string.status_state_reset)
                renderItems(emptyList())
            }
            .setNegativeButton(R.string.reset_negative, null)
            .show()
    }

    private fun restoreSaved() {
        connectionState.text = prefs.getString("connection_label", null)
            ?: getString(R.string.status_not_connected)
        prefs.getString("last_status", null)?.let { syncStatus.text = it }
        prefs.getString("last_time", null)?.let { lastSync.text = it }
        prefs.getString("last_summary", null)?.let {
            resultSummary.text = it
            resultSummary.visibility = View.VISIBLE
        }
        renderItems(decodeItems(prefs.getString("last_items", null)))
    }

    private fun encodeItems(items: List<Pair<String, String>>): String {
        val arr = JSONArray()
        for ((action, text) in items.take(40)) {
            arr.put(JSONArray().put(action).put(text))
        }
        return arr.toString()
    }

    private fun decodeItems(raw: String?): List<Pair<String, String>> {
        if (raw.isNullOrEmpty()) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val pair = arr.optJSONArray(i) ?: continue
                val action = pair.optString(0)
                val text = pair.optString(1)
                if (action.isNotEmpty()) out.add(action to text)
            }
        }
        return out
    }

    private fun renderItems(items: List<Pair<String, String>>) {
        activityList.removeAllViews()
        activityEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        for ((action, text) in items.take(12)) {
            val row = TextView(this)
            row.text = "$action   $text"
            row.textSize = 13f
            row.setPadding(0, dp(6), 0, dp(6))
            row.setTextColor(
                when (action) {
                    "Conflict", "Error" -> Palette.ACCENT
                    "Removed locally", "Removed on hub" -> Palette.MUTED
                    else -> Palette.FG
                }
            )
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            activityList.addView(row)
        }
    }

    private fun dp(v: Int): Int = (v * density).toInt()
}
