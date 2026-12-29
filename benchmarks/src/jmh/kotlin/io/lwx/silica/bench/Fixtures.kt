package io.lwx.silica.bench

import io.lwx.silica.GraphEdge
import java.io.File
import kotlin.random.Random

/** Deterministic synthetic vaults and notes in Obsidian-flavoured Markdown. */
object Fixtures {
    const val FOLDERS = 10

    fun title(i: Int) = "Note $i"

    fun path(i: Int) = "Folder ${i % FOLDERS}/${title(i)}.md"

    /**
     * One note of [sections] sections, each mixing every block and inline
     * kind the parser and highlighter handle, with wikilinks to other notes
     * of a vault of [total] notes. Every tenth note holds the word "needle".
     */
    fun note(i: Int, total: Int, sections: Int, rnd: Random = Random(i)): String {
        fun link() = title(rnd.nextInt(total))
        val sb = StringBuilder()
        sb.append("---\ntitle: ${title(i)}\ntags: [bench, vault]\ncreated: 2026-01-01\n---\n\n")
        sb.append("# ${title(i)}\n\n")
        for (s in 0 until sections) {
            sb.append("## Section $s\n\n")
            sb.append("Some **bold** text, *italic* words, `inline code`, ==a highlight==, #tag/sub-$s, ")
            sb.append("a link to [[${link()}]], an alias [[${link()}|see this]], ")
            sb.append("an [external link](https://example.com/$s) and ~~struck~~ text.\n")
            sb.append("A second line of the paragraph with __more bold__ and _more italic_ and [[${link()}#Heading]].\n\n")
            if (i % 10 == 0 && s == sections / 2) sb.append("The needle is hidden in this line.\n\n")
            sb.append("- bullet one with [[${link()}]]\n")
            sb.append("- bullet two with **bold [[${link()}]]**\n")
            sb.append("  - nested bullet with `code`\n")
            sb.append("- [ ] open task #todo\n")
            sb.append("- [x] done task\n")
            sb.append("1. first step\n2. second step with ![[image-$s.png]]\n\n")
            sb.append("> [!note] Callout $s\n> Callout body linking [[${link()}]].\n> Another callout line.\n\n")
            sb.append("> A plain quote with *emphasis*.\n\n")
            sb.append("| Name | Value | Link |\n|---|:---:|---|\n")
            sb.append("| alpha | $s | [[${link()}]] |\n| beta | ${s * 2} | none |\n\n")
            sb.append("```kotlin\nfun section$s() = println(\"**not bold**\")\n```\n\n")
            sb.append("$$\n\\sum_{k=0}^{$s} k^2\n$$\n\n")
            sb.append("---\n\n")
        }
        return sb.toString()
    }

    /** Writes a vault of [count] notes under [dir] in [FOLDERS] folders. */
    fun writeVault(dir: File, count: Int, sections: Int) {
        for (i in 0 until count) {
            val f = File(dir, path(i))
            f.parentFile.mkdirs()
            f.writeText(note(i, count, sections))
        }
    }

    /** A random graph of [n] nodes with about [perNode] links each. */
    fun graphEdges(n: Int, perNode: Int, seed: Int = 7): List<GraphEdge> {
        val rnd = Random(seed)
        val out = ArrayList<GraphEdge>()
        for (a in 0 until n) {
            repeat(perNode) {
                val b = rnd.nextInt(n)
                if (a != b) out.add(GraphEdge(minOf(a, b), maxOf(a, b)))
            }
        }
        return out.distinct()
    }
}
