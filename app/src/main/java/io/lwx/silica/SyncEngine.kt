package io.lwx.silica

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Protocol v1 of the Silica LAN Direct hub (crates/silica-lan-sync/src/lib.rs in
 * lw-xiong/Silica is the source of truth). Implemented by [HubClient] on device
 * and by a fake hub in tests.
 */
interface Transport {
    fun manifest(): List<RemoteFile>
    fun get(path: String): ByteArray?
    fun put(path: String, bytes: ByteArray, mtimeMs: Long)
    fun delete(path: String)
}

data class RemoteFile(val path: String, val sha256: String, val size: Long, val mtime: Long)

class SyncResult(
    val pulled: MutableList<String> = mutableListOf(),
    val pushed: MutableList<String> = mutableListOf(),
    val conflicts: MutableList<String> = mutableListOf(),
    val deletedLocal: MutableList<String> = mutableListOf(),
    val deletedRemote: MutableList<String> = mutableListOf(),
    val errors: MutableList<String> = mutableListOf(),
) {
    val changed: Boolean
        get() = pulled.isNotEmpty() || pushed.isNotEmpty() || conflicts.isNotEmpty() ||
            deletedLocal.isNotEmpty() || deletedRemote.isNotEmpty()
}

/** Last-synced sha256 per vault-relative path, persisted as JSON outside the vault. */
class SyncState(private val file: File) {
    private val entries = LinkedHashMap<String, String>()

    fun load() {
        entries.clear()
        if (!file.isFile) return
        val files = JSONObject(file.readText()).optJSONObject("files") ?: return
        for (key in files.keys()) {
            val sha = files.optJSONObject(key)?.optString("sha256") ?: continue
            if (sha.isNotEmpty()) entries[key] = sha
        }
    }

    fun save() {
        val files = JSONObject()
        for ((path, sha) in entries) files.put(path, JSONObject().put("sha256", sha))
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(JSONObject().put("files", files).toString())
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) throw IOException("cannot write ${file.name}")
        }
    }

    fun paths(): List<String> = entries.keys.toList()

    operator fun get(path: String): String? = entries[path]

    fun set(path: String, sha256: String) {
        if (entries[path] == sha256) return
        entries[path] = sha256
        save()
    }

    fun remove(path: String) {
        if (entries.remove(path) != null) save()
    }

    fun clear() {
        entries.clear()
        save()
    }
}

/** Path rules copied from the hub's `is_excluded` so both sides agree on what never syncs. */
fun isExcluded(path: String): Boolean {
    val p = path.replace('\\', '/')
    return p == ".obsidian/workspace.json" ||
        p.startsWith(".obsidian/.silica-versions/") ||
        p.startsWith(".obsidian/.silica-lan-state") ||
        p.startsWith(".obsidian/.silica-flashcards.json") ||
        p == ".obsidian/lan-sync.json" ||
        p == ".stfolder" || p.startsWith(".stfolder/") ||
        p == ".stignore" ||
        p.contains(".sync-conflict-") ||
        p.startsWith(".trash/")
}

/** Returns the normalized vault-relative path, or null when the path could escape the vault. */
fun isSafeRel(raw: String): String? {
    val cleaned = raw.replace('\\', '/')
    if (cleaned.startsWith("/")) return null
    val parts = ArrayList<String>()
    for (seg in cleaned.split('/')) {
        when (seg) {
            "", "." -> {}
            ".." -> return null
            else -> {
                if (seg.indexOf('\u0000') >= 0) return null
                parts.add(seg)
            }
        }
    }
    return if (parts.isEmpty()) null else parts.joinToString("/")
}

fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val sb = StringBuilder(digest.size * 2)
    for (b in digest) sb.append(String.format(Locale.US, "%02x", b))
    return sb.toString()
}

private fun writeAtomic(target: File, bytes: ByteArray, mtimeMs: Long) {
    val parent = target.parentFile ?: throw IOException("no parent for ${target.name}")
    if (!parent.exists() && !parent.mkdirs()) throw IOException("cannot create ${parent.name}")
    val tmp = File(parent, "." + target.name + ".silica-tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(target)) {
        target.delete()
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw IOException("cannot move ${target.name} into place")
        }
    }
    if (mtimeMs > 0) target.setLastModified(mtimeMs)
}

/**
 * Three-way vault sync: the hub's manifest, the local vault, and the last-synced
 * hashes decide every file. A deletion is only propagated when the other side is
 * unchanged since the last sync; concurrent edits on both sides keep the local
 * file at the path and write the hub's version to a `.sync-conflict-` copy
 * (excluded from sync on both sides). Nothing is ever silently overwritten.
 */
class SyncEngine(
    private val root: File,
    private val state: SyncState,
    private val transport: Transport,
    private val deviceTag: String = "phone",
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun run(): SyncResult {
        val result = SyncResult()
        root.mkdirs()
        val remote = HashMap<String, RemoteFile>()
        for (f in transport.manifest()) {
            val safe = isSafeRel(f.path) ?: continue
            if (safe != f.path || isExcluded(safe)) continue
            remote[safe] = f
        }
        val local = scanLocal()
        val paths = (remote.keys + local.keys + state.paths()).toSortedSet()
        for (path in paths) {
            try {
                syncOne(path, local[path], remote[path], result)
            } catch (e: Exception) {
                result.errors.add("$path: ${e.message ?: e.javaClass.simpleName}")
            }
        }
        return result
    }

    private fun syncOne(path: String, localFile: File?, remote: RemoteFile?, result: SyncResult) {
        val localBytes = localFile?.readBytes()
        val localHash = localBytes?.let { sha256Hex(it) }
        val remoteHash = remote?.sha256
        val base = state[path]
        when {
            localFile != null && remote != null && localHash == remoteHash -> state.set(path, remoteHash!!)

            localFile != null && remote == null -> {
                if (base != null && localHash == base) {
                    if (!localFile.delete()) throw IOException("cannot delete local file")
                    result.deletedLocal.add(path)
                    state.remove(path)
                } else {
                    transport.put(path, localBytes!!, localFile.lastModified())
                    result.pushed.add(path)
                    state.set(path, localHash!!)
                }
            }

            localFile == null && remote != null -> {
                if (base != null && remoteHash == base) {
                    transport.delete(path)
                    result.deletedRemote.add(path)
                    state.remove(path)
                } else {
                    pull(path, remote)
                    result.pulled.add(path)
                    state.set(path, remoteHash!!)
                }
            }

            localFile != null && remote != null -> {
                when {
                    base != null && localHash == base -> {
                        pull(path, remote)
                        result.pulled.add(path)
                        state.set(path, remoteHash!!)
                    }
                    base != null && remoteHash == base -> {
                        transport.put(path, localBytes!!, localFile.lastModified())
                        result.pushed.add(path)
                        state.set(path, localHash!!)
                    }
                    else -> conflict(path, remote, localBytes!!, localFile.lastModified(), result)
                }
            }

            else -> state.remove(path)
        }
    }

    private fun pull(path: String, remote: RemoteFile) {
        val bytes = transport.get(path) ?: throw IOException("file vanished on hub")
        if (sha256Hex(bytes) != remote.sha256) throw IOException("hash mismatch from hub")
        writeAtomic(File(root, path), bytes, remote.mtime)
    }

    private fun conflict(path: String, remote: RemoteFile, localBytes: ByteArray, localMtime: Long, result: SyncResult) {
        // Read the hub's version before touching anything; if it is gone or
        // unreadable the whole path is left alone and reported as an error.
        val remoteBytes = transport.get(path) ?: throw IOException("file vanished on hub")
        if (sha256Hex(remoteBytes) != remote.sha256) throw IOException("hash mismatch from hub")
        val copy = conflictPath(path, remoteBytes)
        transport.put(path, localBytes, localMtime)
        state.set(path, sha256Hex(localBytes))
        result.conflicts.add("$path -> $copy")
    }

    private fun conflictPath(path: String, remoteBytes: ByteArray): String {
        val slash = path.lastIndexOf('/')
        val dir = if (slash >= 0) path.substring(0, slash + 1) else ""
        val name = if (slash >= 0) path.substring(slash + 1) else path
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now()))
        var candidate = "$dir$stem.sync-conflict-$stamp-$deviceTag$ext"
        var n = 2
        while (true) {
            val file = File(root, candidate)
            if (!file.exists()) {
                writeAtomic(file, remoteBytes, 0)
                return candidate
            }
            if (file.isFile && file.readBytes().contentEquals(remoteBytes)) return candidate
            candidate = "$dir$stem.sync-conflict-$stamp-$deviceTag-$n$ext"
            n++
        }
    }

    private fun scanLocal(): Map<String, File> {
        val out = LinkedHashMap<String, File>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles() ?: return
            for (f in children) {
                val name = f.name
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (isExcluded(rel) || name == ".silica-tmp" || name.endsWith(".silica-tmp")) continue
                if (f.isDirectory) {
                    if (name.startsWith(".") && name != ".obsidian") continue
                    if (rel == ".obsidian/.silica-versions") continue
                    walk(f, rel)
                } else if (f.isFile) {
                    out[rel] = f
                }
            }
        }
        walk(root, "")
        return out
    }
}
