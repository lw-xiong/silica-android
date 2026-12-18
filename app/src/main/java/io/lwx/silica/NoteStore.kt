package io.lwx.silica

import java.io.File
import java.io.IOException

data class Note(val path: String, val title: String)

/** Vault note access: listing, atomic writes, wikilink resolution, backlinks. */
object NoteStore {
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
        val out = ArrayList<Note>()
        for (n in notes) {
            if (n.path == target.path) continue
            val links = Markdown.linkTargets(runCatching { read(vault, n.path) }.getOrDefault(""))
            if (links.any { resolve(it, notes)?.path == target.path }) out.add(n)
        }
        return out
    }
}
