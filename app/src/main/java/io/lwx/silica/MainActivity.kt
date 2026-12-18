package io.lwx.silica

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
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

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // Connection / sync views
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

    // Tabs / panels
    private lateinit var panelNotes: View
    private lateinit var panelGraph: View
    private lateinit var panelSync: View
    private lateinit var tabNotesLabel: TextView
    private lateinit var tabGraphLabel: TextView
    private lateinit var tabSyncLabel: TextView
    private lateinit var tabNotesInd: View
    private lateinit var tabGraphInd: View
    private lateinit var tabSyncInd: View
    private lateinit var vaultLabel: TextView

    // Notes tab
    private lateinit var inputSearch: EditText
    private lateinit var noteList: ListView
    private lateinit var notesEmpty: TextView
    private var allNotes: List<Note> = emptyList()
    private var shownNotes: List<Note> = emptyList()
    private val noteAdapter = NoteAdapter()

    // Graph tab
    private lateinit var graphView: GraphView
    private lateinit var graphInfo: TextView
    private var graphDirty = true

    private var tab = 0

    private val vaultDir: File get() = File(filesDir, "vault")
    private val stateFile: File get() = File(filesDir, "sync-state.json")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = getSharedPreferences("silica", MODE_PRIVATE)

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

        panelNotes = findViewById(R.id.panel_notes)
        panelGraph = findViewById(R.id.panel_graph)
        panelSync = findViewById(R.id.panel_sync)
        tabNotesLabel = findViewById(R.id.tab_notes_label)
        tabGraphLabel = findViewById(R.id.tab_graph_label)
        tabSyncLabel = findViewById(R.id.tab_sync_label)
        tabNotesInd = findViewById(R.id.tab_notes_ind)
        tabGraphInd = findViewById(R.id.tab_graph_ind)
        tabSyncInd = findViewById(R.id.tab_sync_ind)
        vaultLabel = findViewById(R.id.vault_label)

        inputSearch = findViewById(R.id.input_search)
        noteList = findViewById(R.id.note_list)
        notesEmpty = findViewById(R.id.notes_empty)
        graphView = findViewById(R.id.graph_view)
        graphInfo = findViewById(R.id.graph_info)

        inputHost.setText(prefs.getString("host", ""))
        inputPort.setText(prefs.getString("port", "8787"))
        inputToken.setText(prefs.getString("token", ""))

        btnConnect.setOnClickListener { doConnect() }
        btnSync.setOnClickListener { doSync() }
        btnReset.setOnClickListener { confirmReset() }
        findViewById<View>(R.id.btn_new_note).setOnClickListener { newNoteDialog() }

        findViewById<View>(R.id.tab_notes).setOnClickListener { showTab(0) }
        findViewById<View>(R.id.tab_graph).setOnClickListener { showTab(1) }
        findViewById<View>(R.id.tab_sync).setOnClickListener { showTab(2) }

        noteList.adapter = noteAdapter
        noteList.setOnItemClickListener { _, _, position, _ ->
            shownNotes.getOrNull(position)?.let { openNote(it.path) }
        }
        noteList.setOnItemLongClickListener { _, _, position, _ ->
            shownNotes.getOrNull(position)?.let { confirmDelete(it) }
            true
        }
        inputSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                refreshNoteList()
            }
        })
        graphView.onNodeTap = { node -> openNote(node.path) }

        restoreSaved()
        refreshNoteList()
        showTab(0)
        maybeRunFromIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        maybeRunFromIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshNoteList()
        if (tab == 1 && graphDirty) ensureGraph()
    }

    /** Debug-build automation hook: `am start ... --es tab graph|sync|notes --es open <path> --es edit <path>`. */
    private fun maybeRunFromIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        when (intent.getStringExtra("tab")) {
            "notes" -> showTab(0)
            "graph" -> showTab(1)
            "sync" -> showTab(2)
        }
        intent.getStringExtra("open")?.let { openNote(it) }
        intent.getStringExtra("edit")?.let { openEditor(it, intent.getStringExtra("append")) }
        val host = intent.getStringExtra("host") ?: return
        inputHost.setText(host)
        intent.getStringExtra("port")?.let { inputPort.setText(it) }
        intent.getStringExtra("token")?.let { inputToken.setText(it) }
        if (intent.getBooleanExtra("autosync", false)) {
            showTab(2)
            inputHost.post { doSync() }
        } else if (intent.getBooleanExtra("autoconnect", false)) {
            showTab(2)
            inputHost.post { doConnect() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        exec.shutdownNow()
    }

    // ---- Tabs / notes / graph --------------------------------------------

    private fun showTab(t: Int) {
        tab = t
        panelNotes.visibility = if (t == 0) View.VISIBLE else View.GONE
        panelGraph.visibility = if (t == 1) View.VISIBLE else View.GONE
        panelSync.visibility = if (t == 2) View.VISIBLE else View.GONE
        tabNotesLabel.setTextColor(getColor(if (t == 0) R.color.red else R.color.muted))
        tabGraphLabel.setTextColor(getColor(if (t == 1) R.color.red else R.color.muted))
        tabSyncLabel.setTextColor(getColor(if (t == 2) R.color.red else R.color.muted))
        tabNotesInd.visibility = if (t == 0) View.VISIBLE else View.INVISIBLE
        tabGraphInd.visibility = if (t == 1) View.VISIBLE else View.INVISIBLE
        tabSyncInd.visibility = if (t == 2) View.VISIBLE else View.INVISIBLE
        if (t == 0) refreshNoteList()
        if (t == 1) ensureGraph()
    }

    private fun refreshNoteList() {
        allNotes = NoteStore.listNotes(vaultDir)
        val q = inputSearch.text?.toString()?.trim()?.lowercase().orEmpty()
        shownNotes = if (q.isEmpty()) allNotes else allNotes.filter {
            it.title.lowercase().contains(q) || it.path.lowercase().contains(q)
        }
        noteAdapter.notifyDataSetChanged()
        notesEmpty.visibility = if (shownNotes.isEmpty()) View.VISIBLE else View.GONE
        notesEmpty.text = if (allNotes.isEmpty()) getString(R.string.notes_empty) else getString(R.string.no_matches)
    }

    private fun ensureGraph() {
        if (!graphDirty) return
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

    private fun openNote(path: String) {
        if (!File(vaultDir, path).isFile) {
            Toast.makeText(this, getString(R.string.not_found, path), Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(Intent(this, NoteActivity::class.java).putExtra(NoteActivity.EXTRA_PATH, path))
    }

    private fun openEditor(path: String, append: String? = null) {
        val intent = Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_PATH, path)
        if (append != null) intent.putExtra(EditorActivity.EXTRA_APPEND, append)
        startActivity(intent)
    }

    private fun newNoteDialog() {
        val input = EditText(this)
        input.hint = getString(R.string.new_note_hint)
        input.setTextColor(getColor(R.color.fg))
        input.setHintTextColor(getColor(R.color.hint))
        input.setBackgroundResource(R.drawable.bg_input)
        input.setPadding(28, 28, 28, 28)
        input.setTextSize(16f)
        input.isSingleLine = true
        val wrap = FrameLayout(this)
        wrap.setPadding(48, 16, 48, 0)
        wrap.addView(input)
        AlertDialog.Builder(this)
            .setTitle(R.string.new_note_title)
            .setView(wrap)
            .setPositiveButton(R.string.create_positive) { _, _ ->
                val path = NoteStore.create(vaultDir, input.text.toString())
                graphDirty = true
                refreshNoteList()
                openEditor(path)
            }
            .setNegativeButton(R.string.reset_negative, null)
            .show()
    }

    private fun confirmDelete(note: Note) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_title)
            .setMessage(getString(R.string.delete_message, note.title))
            .setPositiveButton(R.string.delete_positive) { _, _ ->
                NoteStore.delete(vaultDir, note.path)
                graphDirty = true
                refreshNoteList()
                syncStatus.text = getString(R.string.deleted_toast)
                showTab(2)
            }
            .setNegativeButton(R.string.reset_negative, null)
            .show()
    }

    private inner class NoteAdapter : BaseAdapter() {
        override fun getCount(): Int = shownNotes.size
        override fun getItem(position: Int): Any = shownNotes[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val n = shownNotes[position]
            val title = TextView(this@MainActivity).apply {
                text = n.title
                textSize = 16f
                setTextColor(getColor(R.color.fg))
            }
            val sub = TextView(this@MainActivity).apply {
                text = n.path
                textSize = 12f
                setTextColor(getColor(R.color.muted))
                setPadding(0, (2 * density).toInt(), 0, 0)
            }
            row.addView(title)
            row.addView(sub)
            return row
        }
    }

    // ---- Sync tab (same flow as v1) --------------------------------------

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
        vaultLabel.text = getString(R.string.vault_fmt, vaultName)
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
                    refreshNoteList()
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
        prefs.getString("connection_label", null)?.let {
            vaultLabel.text = getString(R.string.vault_fmt, it.removePrefix("Connected · "))
        }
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
        val density = resources.displayMetrics.density
        for ((action, text) in items.take(12)) {
            val row = TextView(this)
            row.text = "$action   $text"
            row.textSize = 13f
            row.setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
            row.setTextColor(
                when (action) {
                    "Conflict", "Error" -> getColor(R.color.red)
                    "Removed locally", "Removed on hub" -> getColor(R.color.muted)
                    else -> getColor(R.color.fg)
                }
            )
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            activityList.addView(row)
        }
    }
}
