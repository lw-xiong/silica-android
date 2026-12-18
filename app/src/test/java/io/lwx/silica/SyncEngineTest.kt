package io.lwx.silica

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.Executors

/** Minimal re-implementation of the Silica LAN Direct hub (crates/silica-lan-sync/src/lib.rs). */
class FakeHub : AutoCloseable {
    val files = HashMap<String, ByteArray>()
    var token = "123456"
    var manifestTransform: ((MutableList<JSONObject>) -> Unit)? = null
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val pool = Executors.newCachedThreadPool()
    @Volatile
    private var running = true

    val port: Int get() = server.localPort

    init {
        pool.execute {
            while (running) {
                val s = try {
                    server.accept()
                } catch (e: Exception) {
                    break
                }
                pool.execute { runCatching { s.use { serve(it) } } }
            }
        }
    }

    override fun close() {
        running = false
        runCatching { server.close() }
        pool.shutdownNow()
    }

    private fun readLine(inp: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = inp.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\r'.code) continue
            if (b == '\n'.code) return sb.toString()
            sb.append(b.toChar())
        }
    }

    private fun serve(sock: Socket) {
        val inp = sock.getInputStream()
        val requestLine = readLine(inp) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0]
        val target = parts[1]
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(inp) ?: break
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val body = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = inp.read(body, off, length - off)
            if (n < 0) break
            off += n
        }
        val q = target.indexOf('?')
        val pathPart = if (q >= 0) target.substring(0, q) else target
        val rawQuery = if (q >= 0) target.substring(q + 1) else ""
        val query = HashMap<String, String>()
        for (kv in rawQuery.split('&')) {
            if (kv.isEmpty()) continue
            val i = kv.indexOf('=')
            val k = if (i < 0) kv else kv.substring(0, i)
            val v = if (i < 0) "" else kv.substring(i + 1)
            query[URLDecoder.decode(k, "UTF-8")] = URLDecoder.decode(v, "UTF-8")
        }
        val authed = headers["x-silica-token"] == token
        val (code, respBody, ctype) = route(method, pathPart, query, body, authed)
        val out = sock.getOutputStream()
        val head = "HTTP/1.1 $code OK\r\nContent-Type: $ctype\r\nContent-Length: ${respBody.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray())
        out.write(respBody)
        out.flush()
    }

    private fun json(code: Int, s: String): Triple<Int, ByteArray, String> =
        Triple(code, s.toByteArray(), "application/json")

    private fun route(
        method: String,
        pathPart: String,
        query: Map<String, String>,
        body: ByteArray,
        authed: Boolean,
    ): Triple<Int, ByteArray, String> {
        if (!authed) return json(401, "{\"error\":\"bad pairing code\"}")
        return when {
            method == "GET" && pathPart == "/v1/ping" -> json(
                200,
                JSONObject().put("app", "silica-lan-sync").put("version", 1).put("vault", "TestVault").toString(),
            )
            method == "GET" && pathPart == "/v1/manifest" -> {
                val list = ArrayList<JSONObject>()
                for ((path, bytes) in files.toSortedMap()) {
                    list.add(
                        JSONObject().put("path", path).put("sha256", sha256Hex(bytes))
                            .put("size", bytes.size).put("mtime", 1700000000000L),
                    )
                }
                manifestTransform?.invoke(list)
                val out = JSONArray()
                for (o in list) out.put(o)
                json(200, JSONObject().put("files", out).toString())
            }
            method == "GET" && pathPart == "/v1/file" -> {
                val p = query["path"]
                val bytes = if (p == null) null else files[p]
                when {
                    p == null -> json(400, "{\"error\":\"bad path\"}")
                    bytes != null -> Triple(200, bytes, "application/octet-stream")
                    else -> json(404, "{\"error\":\"no such file\"}")
                }
            }
            method == "PUT" && pathPart == "/v1/file" -> {
                val p = query["path"] ?: return json(400, "{\"error\":\"bad path\"}")
                files[p] = body
                json(200, "{\"ok\":true}")
            }
            method == "DELETE" && pathPart == "/v1/file" -> {
                val p = query["path"]
                if (p != null && files.remove(p) != null) json(200, "{\"ok\":true}")
                else json(404, "{\"error\":\"no such file\"}")
            }
            else -> json(404, "{\"error\":\"no route\"}")
        }
    }
}

class SyncEngineTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var hub: FakeHub
    private lateinit var vault: File
    private lateinit var stateFile: File

    @Before
    fun setUp() {
        hub = FakeHub()
        vault = tmp.newFolder("vault")
        stateFile = File(tmp.root, "state.json")
    }

    @After
    fun tearDown() {
        hub.close()
    }

    private fun client(token: String = "123456") = HubClient("127.0.0.1", hub.port, token)

    private fun sync(token: String = "123456"): SyncResult =
        SyncEngine(vault, SyncState(stateFile).apply { load() }, client(token), "phone").run()

    private fun putHub(path: String, text: String) {
        hub.files[path] = text.toByteArray()
    }

    private fun hubText(path: String): String = String(hub.files[path]!!)

    private fun localFile(path: String, text: String): File {
        val f = File(vault, path)
        f.parentFile?.mkdirs()
        f.writeText(text)
        return f
    }

    private fun conflictCopies(): List<String> =
        vault.walkTopDown()
            .filter { it.isFile && it.name.contains(".sync-conflict-") }
            .map { it.relativeTo(vault).path.replace('\\', '/') }
            .sorted()
            .toList()

    @Test
    fun initialSyncPullsManifestAndRepeatIsNoOp() {
        putHub("Notes/A.md", "alpha")
        putHub(".obsidian/app.json", "{}")
        putHub("Notes/B.md", "beta")

        val r = sync()
        assertEquals(listOf(".obsidian/app.json", "Notes/A.md", "Notes/B.md"), r.pulled)
        assertEquals("alpha", File(vault, "Notes/A.md").readText())
        assertEquals("beta", File(vault, "Notes/B.md").readText())
        assertTrue(r.pushed.isEmpty())
        assertTrue(r.conflicts.isEmpty())
        assertTrue(r.errors.isEmpty())
        assertTrue(r.changed)

        val r2 = sync()
        assertFalse(r2.changed)
        assertTrue(r2.errors.isEmpty())
    }

    @Test
    fun excludedPathsNeverSync() {
        putHub(".obsidian/workspace.json", "{\"x\":1}")
        putHub(".obsidian/lan-sync.json", "{}")
        putHub("Notes/A.md", "a")
        localFile(".obsidian/workspace.json", "local")
        localFile(".stfolder/marker", "x")
        localFile("Notes/local.sync-conflict-1-phone.md", "c")

        val r = sync()
        assertEquals(listOf("Notes/A.md"), r.pulled)
        assertEquals("{\"x\":1}", hubText(".obsidian/workspace.json"))
        assertEquals("local", File(vault, ".obsidian/workspace.json").readText())
        assertNull(hub.files[".stfolder/marker"])
        assertNull(hub.files["Notes/local.sync-conflict-1-phone.md"])
        assertFalse(File(vault, ".obsidian/lan-sync.json").exists())
    }

    @Test
    fun remoteEditPullsAndLocalEditPushes() {
        putHub("Notes/A.md", "v1")
        sync()

        putHub("Notes/A.md", "v2-remote")
        val r = sync()
        assertEquals(listOf("Notes/A.md"), r.pulled)
        assertEquals("v2-remote", File(vault, "Notes/A.md").readText())

        localFile("Notes/A.md", "v3-local")
        val r2 = sync()
        assertEquals(listOf("Notes/A.md"), r2.pushed)
        assertEquals("v3-local", hubText("Notes/A.md"))

        localFile("Notes/New.md", "new")
        val r3 = sync()
        assertEquals(listOf("Notes/New.md"), r3.pushed)
        assertEquals("new", hubText("Notes/New.md"))
    }

    @Test
    fun deletionsPropagateOnlyWhenOtherSideUnchanged() {
        putHub("Notes/A.md", "a")
        putHub("Notes/B.md", "b")
        sync()

        File(vault, "Notes/A.md").delete()
        hub.files.remove("Notes/B.md")
        val r = sync()
        assertEquals(listOf("Notes/A.md"), r.deletedRemote)
        assertNull(hub.files["Notes/A.md"])
        assertEquals(listOf("Notes/B.md"), r.deletedLocal)
        assertFalse(File(vault, "Notes/B.md").exists())
        assertTrue(r.errors.isEmpty())
        assertFalse(sync().changed)
    }

    @Test
    fun deletionRacingRemoteEditKeepsData() {
        putHub("Notes/A.md", "v1")
        putHub("Notes/B.md", "v1")
        sync()

        File(vault, "Notes/A.md").delete()
        putHub("Notes/A.md", "v2-remote")
        hub.files.remove("Notes/B.md")
        localFile("Notes/B.md", "v2-local")

        val r = sync()
        assertEquals(listOf("Notes/A.md"), r.pulled)
        assertEquals("v2-remote", File(vault, "Notes/A.md").readText())
        assertEquals(listOf("Notes/B.md"), r.pushed)
        assertEquals("v2-local", hubText("Notes/B.md"))
        assertTrue(r.deletedLocal.isEmpty())
        assertTrue(r.deletedRemote.isEmpty())
    }

    @Test
    fun concurrentEditsKeepBothVersions() {
        putHub("Notes/A.md", "base")
        sync()

        localFile("Notes/A.md", "local-edit")
        putHub("Notes/A.md", "remote-edit")
        val r = sync()
        assertEquals(1, r.conflicts.size)
        assertEquals("local-edit", File(vault, "Notes/A.md").readText())
        assertEquals("local-edit", hubText("Notes/A.md"))
        val copies = conflictCopies()
        assertEquals(1, copies.size)
        assertEquals("remote-edit", File(vault, copies[0]).readText())
        assertTrue(copies[0].contains(".sync-conflict-"))
        assertTrue(copies[0].endsWith("-phone.md"))

        val r2 = sync()
        assertFalse(r2.changed)
        assertEquals(1, conflictCopies().size)
    }

    @Test
    fun firstSyncWithDifferentContentIsAConflict() {
        putHub("Notes/A.md", "remote")
        localFile("Notes/A.md", "local")
        val r = sync()
        assertEquals(1, r.conflicts.size)
        assertEquals("local", File(vault, "Notes/A.md").readText())
        assertEquals("local", hubText("Notes/A.md"))
        val copies = conflictCopies()
        assertEquals(1, copies.size)
        assertEquals("remote", File(vault, copies[0]).readText())
    }

    @Test
    fun traversalEntriesInManifestAreIgnored() {
        putHub("Notes/Ok.md", "ok")
        hub.manifestTransform = { list ->
            for (bad in listOf("../evil.md", "/etc/evil.md", "Notes/../../evil.md")) {
                list.add(
                    JSONObject().put("path", bad).put("sha256", sha256Hex("evil".toByteArray()))
                        .put("size", 4).put("mtime", 1L),
                )
            }
        }
        val r = sync()
        assertEquals(listOf("Notes/Ok.md"), r.pulled)
        assertFalse(File(tmp.root, "evil.md").exists())
        assertFalse(File(vault, "Notes/../../evil.md").exists())
    }

    @Test
    fun badTokenGives401() {
        putHub("Notes/A.md", "a")
        try {
            sync("000000")
            fail("expected HubException")
        } catch (e: HubException) {
            assertEquals(401, e.code)
        }
        assertEquals(401, try {
            client("000000").ping(); 0
        } catch (e: HubException) {
            e.code
        })
    }

    @Test
    fun unicodeAndSpacePathsRoundTrip() {
        putHub("Notes/Café note.md", "café")
        localFile("Notes/has space & 100%.md", "x")
        val r = sync()
        assertEquals(listOf("Notes/Café note.md"), r.pulled)
        assertEquals(listOf("Notes/has space & 100%.md"), r.pushed)
        assertEquals("café", File(vault, "Notes/Café note.md").readText())
        assertEquals("x", hubText("Notes/has space & 100%.md"))
        assertFalse(sync().changed)
    }

    @Test
    fun stateRoundTrips() {
        val s = SyncState(stateFile)
        s.set("Notes/A.md", "abc")
        s.set("Notes/B.md", "def")
        s.remove("Notes/A.md")
        val s2 = SyncState(stateFile).apply { load() }
        assertNull(s2["Notes/A.md"])
        assertEquals("def", s2["Notes/B.md"])
        assertEquals(listOf("Notes/B.md"), s2.paths())
    }

    @Test
    fun pathRulesMatchHub() {
        assertNull(isSafeRel("../x"))
        assertNull(isSafeRel("..\\x"))
        assertNull(isSafeRel("/abs"))
        assertNull(isSafeRel(""))
        assertNull(isSafeRel("a/../b"))
        assertEquals("a/b.md", isSafeRel("a/./b.md"))
        assertTrue(isExcluded(".obsidian/workspace.json"))
        assertTrue(isExcluded(".obsidian/lan-sync.json"))
        assertTrue(isExcluded("Notes/x.sync-conflict-20260101-phone.md"))
        assertTrue(isExcluded(".trash/x.md"))
        assertFalse(isExcluded("Notes/A.md"))
    }
}
