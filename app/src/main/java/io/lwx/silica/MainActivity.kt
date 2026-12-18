package io.lwx.silica

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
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

        inputHost.setText(prefs.getString("host", ""))
        inputPort.setText(prefs.getString("port", "8787"))
        inputToken.setText(prefs.getString("token", ""))

        btnConnect.setOnClickListener { doConnect() }
        btnSync.setOnClickListener { doSync() }
        btnReset.setOnClickListener { confirmReset() }

        restoreSaved()
        maybeRunFromIntent(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        maybeRunFromIntent(intent)
    }

    /** Debug-build automation hook: `am start ... --es host H --es port P --es token T --ez autosync true`. */
    private fun maybeRunFromIntent(intent: android.content.Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        val host = intent.getStringExtra("host") ?: return
        inputHost.setText(host)
        intent.getStringExtra("port")?.let { inputPort.setText(it) }
        intent.getStringExtra("token")?.let { inputToken.setText(it) }
        if (intent.getBooleanExtra("autosync", false)) {
            inputHost.post { doSync() }
        } else if (intent.getBooleanExtra("autoconnect", false)) {
            inputHost.post { doConnect() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        exec.shutdownNow()
    }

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

    private fun doConnect() {
        val (host, port, token) = readConfig() ?: return
        setBusy(true)
        syncStatus.text = getString(R.string.checking_hub)
        exec.execute {
            try {
                val ping = HubClient(host, port, token).ping()
                saveConfig(host, port, token)
                vprefsConnection(ping.vault)
                val connected = getString(R.string.connected_fmt, ping.vault)
                main.post {
                    if (isFinishing) return@post
                    setBusy(false)
                    connectionState.text = connected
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

    private fun vprefsConnection(vault: String) {
        prefs.edit()
            .putString("connection_label", getString(R.string.connected_fmt, vault))
            .apply()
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
                    connectionState.text = connected
                    syncStatus.text = status
                    lastSync.text = timeText
                    resultSummary.text = summary
                    resultSummary.visibility = View.VISIBLE
                    renderItems(items)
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
