package io.lwx.silica

import java.io.File
import java.io.IOException

data class Note(val path: String, val title: String)

/** Flat tree row for the file explorer: folders first, then notes, alphabetically. */
data class TreeItem(
    val name: String,
    val path: String,
    val isFolder: Boolean,
    val depth: Int,
    val note: Note? = null,
)

data class SearchHit(val note: Note, val lineNo: Int, val line: String, val matchStart: Int, val matchEnd: Int)
data class Backlink(val note: Note, val line: String)

/** Vault note access: listing, tree, atomic writes, resolution, search, backlinks. */
object NoteStore {
    private val ATTACHMENT_EXT = setOf("pdf", "canvas")

    fun isAttachment(path: String): Boolean = path.substringAfterLast('.', "").lowercase() in ATTACHMENT_EXT

    /** Attachments the app can open (PDF, JSON Canvas), sorted by path. */
    fun listAttachments(vault: File): List<Note> {
        val out = ArrayList<Note>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles() ?: return
            for (f in children) {
                val name = f.name
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (isExcluded(rel) || name == ".silica-tmp" || name.endsWith(".silica-tmp")) continue
                if (f.isDirectory) {
                    if (name.startsWith(".")) continue
                    walk(f, rel)
                } else if (f.isFile && isAttachment(name)) {
                    out.add(Note(rel, name))
                }
            }
        }
        walk(vault, "")
        return out.sortedBy { it.path.lowercase() }
    }

    /** Notes plus attachments — what the explorer and quick switcher list. */
    fun listDocs(vault: File): List<Note> = (listNotes(vault) + listAttachments(vault)).sortedBy { it.path.lowercase() }

    fun listNotes(vault: File): List<Note> {
        val out = ArrayList<Note>()
        fun walk(dir: File, prefix: String) {
            val children = dir.listFiles() ?: return
            for (f in children) {
                val name = f.name
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (isExcluded(rel) || name == ".silica-tmp" || name.endsWith(".silica-tmp")) continue
                if (f.isDirectory) {
                    if (name.startsWith(".")) continue
                    walk(f, rel)
                } else if (f.isFile && name.endsWith(".md")) {
                    out.add(Note(rel, name.removeSuffix(".md")))
                }
            }
        }
        walk(vault, "")
        return out.sortedBy { it.path.lowercase() }
    }

    /** Flattens the note list into explorer rows; collapsed folders hide their children. */
    fun buildTree(notes: List<Note>, collapsed: Set<String>): List<TreeItem> {
        data class Node(val folders: LinkedHashMap<String, Node> = LinkedHashMap(), val files: ArrayList<Note> = ArrayList())
        val root = Node()
        for (n in notes) {
            val parts = n.path.split('/')
            var cur = root
            for (i in 0 until parts.size - 1) {
                cur = cur.folders.getOrPut(parts[i]) { Node() }
            }
            cur.files.add(n)
        }
        val out = ArrayList<TreeItem>()
        fun walk(node: Node, prefix: String, depth: Int) {
            for (name in node.folders.keys.sortedBy { it.lowercase() }) {
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                out.add(TreeItem(name, path, isFolder = true, depth = depth))
                if (path !in collapsed) walk(node.folders[name]!!, path, depth + 1)
            }
            for (n in node.files.sortedBy { it.title.lowercase() }) {
                out.add(TreeItem(n.title, n.path, isFolder = false, depth = depth, note = n))
            }
        }
        walk(root, "", 0)
        return out
    }

    fun read(vault: File, path: String): String = File(vault, path).readText()

    fun write(vault: File, path: String, text: String) {
        val target = File(vault, path)
        val parent = target.parentFile ?: throw IOException("no parent for ${target.name}")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("cannot create ${parent.name}")
        val tmp = File(parent, "." + target.name + ".silica-tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("cannot save ${target.name}")
            }
        }
    }

    fun delete(vault: File, path: String) {
        File(vault, path).delete()
    }

    /** Creates a new note with a unique name; returns its vault-relative path. */
    fun create(vault: File, rawName: String): String {
        val cleaned = rawName.trim()
            .removeSuffix(".md")
            .replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "-")
            .trim()
        val base = if (cleaned.isEmpty()) "Untitled" else cleaned
        var name = base
        var n = 2
        while (File(vault, "$name.md").exists()) {
            name = "$base $n"
            n++
        }
        val path = "$name.md"
        write(vault, path, "# $name\n\n")
        return path
    }

    /** Renames a note in place; returns the new vault-relative path (suffix 2.. on collision). */
    fun rename(vault: File, path: String, rawName: String): String {
        val dir = path.substringBeforeLast('/', "")
        val cleaned = rawName.trim().removeSuffix(".md").replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "-").trim()
        val base = if (cleaned.isEmpty()) "Untitled" else cleaned
        var name = base
        var n = 2
        while (File(vault, if (dir.isEmpty()) "$name.md" else "$dir/$name.md").exists()) {
            name = "$base $n"
            n++
        }
        val newPath = if (dir.isEmpty()) "$name.md" else "$dir/$name.md"
        val src = File(vault, path)
        if (!src.renameTo(File(vault, newPath))) throw IOException("cannot rename ${src.name}")
        return newPath
    }

    /** Resolve a wikilink target (heading/alias already stripped) to a note, Obsidian-style. */
    fun resolve(target: String, notes: List<Note>): Note? {
        val t = target.trim().replace('\\', '/').removePrefix("./")
        if (t.isEmpty()) return null
        val withMd = if (t.endsWith(".md")) t else "$t.md"
        notes.firstOrNull { it.path == withMd }?.let { return it }
        notes.firstOrNull { it.path.equals(withMd, ignoreCase = true) }?.let { return it }
        val base = t.substringAfterLast('/').removeSuffix(".md").lowercase()
        notes.firstOrNull { it.title.lowercase() == base }?.let { return it }
        return null
    }

    fun backlinks(vault: File, notes: List<Note>, target: Note): List<Note> {
        return backlinksWithContext(vault, notes, target).map { it.note }
    }

    fun backlinksWithContext(vault: File, notes: List<Note>, target: Note): List<Backlink> {
        val out = ArrayList<Backlink>()
        for (n in notes) {
            if (n.path == target.path) continue
            val text = runCatching { read(vault, n.path) }.getOrDefault("")
            val line = text.lineSequence().firstOrNull { ln ->
                Markdown.linkTargets(ln).any { resolve(it, notes)?.path == target.path }
            } ?: continue
            out.add(Backlink(n, line.trim()))
        }
        return out
    }

    /** Case-insensitive full-text search; one hit per matching line. */
    fun search(vault: File, notes: List<Note>, query: String, limit: Int = 200): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val ql = q.lowercase()
        val out = ArrayList<SearchHit>()
        for (n in notes) {
            val text = runCatching { read(vault, n.path) }.getOrDefault("")
            var lineNo = 0
            for (line in text.lineSequence()) {
                val idx = line.lowercase().indexOf(ql)
                if (idx >= 0) {
                    out.add(SearchHit(n, lineNo, line, idx, idx + q.length))
                    if (out.size >= limit) return out
                }
                lineNo++
            }
        }
        return out
    }

    /** Obsidian-style quick switcher: ordered subsequence match on the title. Null = no match. */
    fun fuzzyScore(query: String, title: String): Int? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val t = title.lowercase()
        var ti = 0
        var matched = 0
        var first = -1
        var last = -1
        for (ch in q) {
            if (ch == ' ') continue
            val idx = t.indexOf(ch, ti)
            if (idx < 0) return null
            if (first < 0) first = idx
            last = idx
            matched++
            ti = idx + 1
        }
        if (matched == 0) return 0
        val span = last - first + 1
        var score = 1000 - span * 2 - (t.length - matched)
        if (t.startsWith(q)) score += 500
        if (t.contains(q)) score += 200
        if (first == 0) score += 100
        return score
    }

    fun fuzzySearch(notes: List<Note>, query: String, limit: Int = 30): List<Note> {
        val scored = ArrayList<Pair<Note, Int>>()
        for (n in notes) {
            val s = fuzzyScore(query, n.title) ?: continue
            scored.add(n to s)
        }
        scored.sortWith(compareByDescending<Pair<Note, Int>> { it.second }.thenBy { it.first.title.lowercase() })
        return scored.take(limit).map { it.first }
    }

    fun wordCount(text: String): Int = text.split(Regex("\\s+")).count { it.isNotEmpty() }
}
