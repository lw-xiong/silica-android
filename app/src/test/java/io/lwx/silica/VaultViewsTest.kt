package io.lwx.silica

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

class MarkdownTest {
    @Test
    fun rendersHeadingsBoldAndWikilinks() {
        val doc = Markdown.toHtml("# Title\n\nSome **bold** and *italic* and `code` with [[Daily|today]].\n")
        assertTrue(doc.html.contains("<h1>Title</h1>"))
        assertTrue(doc.html.contains("<b>bold</b>"))
        assertTrue(doc.html.contains("<i>italic</i>"))
        assertTrue(doc.html.contains("<tt>code</tt>"))
        assertTrue(doc.html.contains("href=\"silica-note:Daily\""))
        assertTrue(doc.html.contains(">today</a>"))
    }

    @Test
    fun frontmatterBecomesPillsAndStripsFromBody() {
        val doc = Markdown.toHtml("---\ntitle: Hello\ntags: [a, b]\n---\n# Body\n")
        assertEquals(listOf("title" to "Hello", "tags" to "[a, b]"), doc.frontmatter)
        assertFalse(doc.html.contains("title: Hello"))
        assertTrue(doc.html.contains("<h1>Body</h1>"))
    }

    @Test
    fun codeBlocksAndTaskLists() {
        val doc = Markdown.toHtml("```\nlet x = 1 < 2\n```\n\n- [ ] todo\n- [x] done\n")
        assertTrue(doc.html.contains("<pre>let x = 1 &lt; 2</pre>"))
        assertTrue(doc.html.contains("☐ todo"))
        assertTrue(doc.html.contains("☑ done"))
    }

    @Test
    fun extractsLinkTargets() {
        val links = Markdown.linkTargets("See [[Daily#Today|now]], [[Notes/Other]] and [x](Third.md#h) plus [web](https://a.b).")
        assertEquals(listOf("Daily", "Notes/Other", "Third.md"), links)
    }

    @Test
    fun escapesHtmlInText() {
        val doc = Markdown.toHtml("<script>alert(1)</script>\n")
        assertFalse(doc.html.contains("<script>"))
        assertTrue(doc.html.contains("&lt;script&gt;"))
    }
}

class NoteStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun vault(): File = tmp.newFolder("vault")

    @Test
    fun listsOnlyMarkdownOutsideHiddenDirs() {
        val v = vault()
        File(v, "Notes").mkdirs()
        File(v, "Notes/A.md").writeText("a")
        File(v, "Root.md").writeText("r")
        File(v, ".obsidian/app.json").apply { parentFile.mkdirs(); writeText("{}") }
        File(v, ".trash/old.md").apply { parentFile.mkdirs(); writeText("old") }
        File(v, "Notes/pic.png").writeBytes(byteArrayOf(1, 2, 3))
        val notes = NoteStore.listNotes(v)
        assertEquals(listOf("Notes/A.md", "Root.md"), notes.map { it.path })
        assertEquals(listOf("A", "Root"), notes.map { it.title })
    }

    @Test
    fun createMakesUniqueSanitizedName() {
        val v = vault()
        assertEquals("My note.md", NoteStore.create(v, "My note"))
        assertEquals("My note 2.md", NoteStore.create(v, "My note"))
        assertEquals("a-b.md", NoteStore.create(v, "a/b"))
        assertEquals("Untitled.md", NoteStore.create(v, "   "))
        assertEquals("# My note\n\n", File(v, "My note.md").readText())
    }

    @Test
    fun resolveMatchesPathAndBasenameIgnoringCase() {
        val notes = listOf(Note("Notes/Daily.md", "Daily"), Note("Other/Deep.md", "Deep"))
        assertEquals("Notes/Daily.md", NoteStore.resolve("Daily", notes)?.path)
        assertEquals("Notes/Daily.md", NoteStore.resolve("daily", notes)?.path)
        assertEquals("Notes/Daily.md", NoteStore.resolve("Notes/Daily.md", notes)?.path)
        assertEquals("Notes/Daily.md", NoteStore.resolve("Notes/Daily", notes)?.path)
        assertEquals("Other/Deep.md", NoteStore.resolve("deep", notes)?.path)
        assertNull(NoteStore.resolve("Nope", notes))
        assertNull(NoteStore.resolve("", notes))
    }

    @Test
    fun backlinksFindsIncomingLinks() {
        val v = vault()
        File(v, "A.md").writeText("links to [[B]] and [[Missing]]")
        File(v, "B.md").writeText("no links")
        File(v, "C.md").writeText("links to [b](B.md)")
        val notes = NoteStore.listNotes(v)
        val b = notes.first { it.path == "B.md" }
        val back = NoteStore.backlinks(v, notes, b)
        assertEquals(listOf("A.md", "C.md"), back.map { it.path })
    }
}

class GraphTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun vaultWith(files: Map<String, String>): File {
        val v = tmp.newFolder("vault")
        for ((path, text) in files) {
            val f = File(v, path)
            f.parentFile.mkdirs()
            f.writeText(text)
        }
        return v
    }

    @Test
    fun buildsNodesEdgesAndDegrees() {
        val v = vaultWith(
            mapOf(
                "A.md" to "[[B]] [[C|alias]] [[A]] [[Missing]]",
                "B.md" to "[[A]] and [[Notes/C]]",
                "C.md" to "no links",
                "Notes/C.md" to "other C",
            ),
        )
        val g = GraphData.build(v)
        assertEquals(4, g.nodes.size)
        val byPath = g.nodes.associateBy { it.path }
        // A<->B (deduped), A->C(notes/C via basename? C resolves to first title "C" = C.md)...
        val idxA = g.nodes.indexOfFirst { it.path == "A.md" }
        val idxB = g.nodes.indexOfFirst { it.path == "B.md" }
        assertTrue(g.edges.any { (it.a == idxA && it.b == idxB) || (it.a == idxB && it.b == idxA) })
        assertTrue(g.nodes.all { it.degree >= 0 })
        assertTrue(byPath.containsKey("A.md"))
        // No self edges.
        assertTrue(g.edges.none { it.a == it.b })
    }

    @Test
    fun layoutIsDeterministicFiniteAndSpread() {
        val edges = listOf(GraphEdge(0, 1), GraphEdge(1, 2), GraphEdge(2, 3))
        val l1 = GraphLayout(4, edges).apply { run() }
        val l2 = GraphLayout(4, edges).apply { run() }
        for (i in 0 until 4) {
            assertTrue(l1.x[i].isFinite() && l1.y[i].isFinite())
            assertEquals(l1.x[i], l2.x[i], 0.0001f)
            assertEquals(l1.y[i], l2.y[i], 0.0001f)
        }
        val b = l1.bounds()
        assertTrue(b[2] - b[0] > 1f)
        assertTrue(b[3] - b[1] > 1f)
        // Linked pair ends closer than link distance after settling (attraction works).
        val d01 = kotlin.math.hypot(l1.x[1] - l1.x[0], l1.y[1] - l1.y[0])
        assertTrue(d01 < 400f)
    }

    @Test
    fun layoutHandlesEmptyAndSingleNode() {
        val empty = GraphLayout(0, emptyList()).apply { run() }
        assertNotNull(empty.bounds())
        val one = GraphLayout(1, emptyList()).apply { run() }
        assertTrue(abs(one.x[0]) < 10000f)
    }
}
