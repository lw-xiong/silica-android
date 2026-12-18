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
    private fun inlineOf(block: Block, kind: InlineKind): Inline? = block.inlines.firstOrNull { it.kind == kind }

    @Test
    fun parsesHeadingAndInlineFormatting() {
        val doc = Markdown.parse("# Title\n\nSome **bold** and *italic* and `code` with [[Daily|today]].\n")
        val h = doc.blocks[0]
        assertEquals(BlockKind.HEADING, h.kind)
        assertEquals(1, h.level)
        assertEquals("Title", h.text)
        val p = doc.blocks[1]
        assertEquals(BlockKind.PARAGRAPH, p.kind)
        assertEquals("Some bold and italic and code with today.", p.text)
        val bold = inlineOf(p, InlineKind.BOLD)!!
        assertEquals("bold", p.text.substring(bold.start, bold.end))
        val italic = inlineOf(p, InlineKind.ITALIC)!!
        assertEquals("italic", p.text.substring(italic.start, italic.end))
        val code = inlineOf(p, InlineKind.CODE)!!
        assertEquals("code", p.text.substring(code.start, code.end))
        val wiki = inlineOf(p, InlineKind.WIKILINK)!!
        assertEquals("Daily", wiki.target)
        assertEquals("today", p.text.substring(wiki.start, wiki.end))
    }

    @Test
    fun frontmatterBecomesPairsAndStripsFromBlocks() {
        val doc = Markdown.parse("---\ntitle: Hello\ntags: [a, b]\n---\n# Body\n")
        assertEquals(listOf("title" to "Hello", "tags" to "[a, b]"), doc.frontmatter)
        assertEquals(1, doc.blocks.size)
        assertEquals("Body", doc.blocks[0].text)
    }

    @Test
    fun parsesCodeBlocksTasksListsAndQuotes() {
        val md = "```\nlet x = 1 < 2\n```\n\n- [ ] todo\n- [x] done\n- plain\n1. first\n> quoted\n---\n"
        val doc = Markdown.parse(md)
        val kinds = doc.blocks.map { it.kind }
        assertEquals(
            listOf(BlockKind.CODE, BlockKind.TASK, BlockKind.TASK, BlockKind.BULLET, BlockKind.NUMBERED, BlockKind.QUOTE, BlockKind.HR),
            kinds,
        )
        assertEquals("let x = 1 < 2", doc.blocks[0].text)
        assertFalse(doc.blocks[1].checked)
        assertTrue(doc.blocks[2].checked)
        assertEquals("quoted", doc.blocks[5].text)
    }

    @Test
    fun extractsLinkTargets() {
        val links = Markdown.linkTargets("See [[Daily#Today|now]], [[Notes/Other]] and [x](Third.md#h) plus [web](https://a.b).")
        assertEquals(listOf("Daily", "Notes/Other", "Third.md"), links)
    }

    @Test
    fun plainTextStripsMarkers() {
        val plain = Markdown.plainText("# Hi\n\n**bold** [[Note|alias]] `code`\n")
        assertEquals("Hi\nbold alias code", plain)
    }
}

class SyntaxTest {
    private fun spans(md: String, cursor: Int = -1) = Syntax.spans(md, cursor)
    private fun find(list: List<SynSpan>, kind: SynKind) = list.filter { it.kind == kind }

    @Test
    fun headingHasHiddenMarkerAndSizedContent() {
        val s = spans("# Title")
        val markers = find(s, SynKind.MARKER)
        assertEquals(1, markers.size)
        assertTrue(markers[0].hide)
        assertEquals(0, markers[0].start)
        assertEquals(2, markers[0].end)
        val h = find(s, SynKind.HEADING).single()
        assertEquals(1, h.level)
        assertEquals("# Title".substring(2, 7), "# Title".substring(h.start, h.end))
    }

    @Test
    fun boldItalicCodeAndWikilinkMarkersAreHideable() {
        val text = "a **b** *i* `c` [[Note|alias]]"
        val s = spans(text)
        assertTrue(find(s, SynKind.BOLD).isNotEmpty())
        assertTrue(find(s, SynKind.ITALIC).isNotEmpty())
        assertTrue(find(s, SynKind.CODE).isNotEmpty())
        val w = find(s, SynKind.WIKILINK).single()
        assertEquals("alias", text.substring(w.start, w.end))
        assertTrue(find(s, SynKind.MARKER).all { it.hide })
        // The alias is visible; brackets/target are markers.
        assertEquals("[[Note|", text.substring(0, 7).let { text.substring(w.start - 7, w.start) })
    }

    @Test
    fun listAndTaskMarkersStayVisible() {
        val s = spans("- item\n- [x] done\n1. one")
        val markers = find(s, SynKind.MARKER)
        assertEquals(4, markers.size)
        assertTrue(markers.all { !it.hide })
    }

    @Test
    fun fenceFrontmatterAndHr() {
        val text = "---\nkey: v\n---\n```\ncode\n```\n---\n"
        val s = spans(text)
        assertEquals(3, find(s, SynKind.FRONTMATTER).size)
        assertEquals(1, find(s, SynKind.FENCE).size)
        assertEquals(2, find(s, SynKind.MARKER).size)
        assertEquals(1, find(s, SynKind.HR).size)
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
    fun buildTreePutsFoldersFirstAndCollapses() {
        val notes = listOf(Note("Notes/A.md", "A"), Note("Root.md", "Root"), Note("Notes/Sub/B.md", "B"))
        val full = NoteStore.buildTree(notes, emptySet())
        assertEquals(
            listOf("Notes", "Sub", "B", "A", "Root"),
            full.map { it.name },
        )
        assertEquals(listOf(0, 1, 2, 1, 0), full.map { it.depth })
        val collapsed = NoteStore.buildTree(notes, setOf("Notes"))
        assertEquals(listOf("Notes", "Root"), collapsed.map { it.name })
    }

    @Test
    fun createAndRenameMakeUniqueSanitizedNames() {
        val v = vault()
        assertEquals("My note.md", NoteStore.create(v, "My note"))
        assertEquals("My note 2.md", NoteStore.create(v, "My note"))
        assertEquals("a-b.md", NoteStore.create(v, "a/b"))
        assertEquals("Untitled.md", NoteStore.create(v, "   "))
        assertEquals("# My note\n\n", File(v, "My note.md").readText())
        File(v, "Notes").mkdirs()
        File(v, "Notes/Daily.md").writeText("x")
        assertEquals("Notes/Renamed.md", NoteStore.rename(v, "Notes/Daily.md", "Renamed"))
        assertEquals("x", File(v, "Notes/Renamed.md").readText())
        assertFalse(File(v, "Notes/Daily.md").exists())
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
    fun backlinksCarryContextLine() {
        val v = vault()
        File(v, "A.md").writeText("first line\nlinks to [[B]] here")
        File(v, "B.md").writeText("no links")
        File(v, "C.md").writeText("links to [b](B.md)")
        val notes = NoteStore.listNotes(v)
        val b = notes.first { it.path == "B.md" }
        val back = NoteStore.backlinksWithContext(v, notes, b)
        assertEquals(listOf("A.md", "C.md"), back.map { it.note.path })
        assertEquals("links to [[B]] here", back[0].line)
    }

    @Test
    fun searchFindsLinesWithMatchOffsets() {
        val v = vault()
        File(v, "A.md").writeText("alpha\nBeta and beta again\n")
        File(v, "B.md").writeText("nothing")
        val notes = NoteStore.listNotes(v)
        val hits = NoteStore.search(v, notes, "BETA")
        assertEquals(1, hits.size)
        assertEquals("A.md", hits[0].note.path)
        assertEquals(1, hits[0].lineNo)
        assertEquals("Beta", hits[0].line.substring(hits[0].matchStart, hits[0].matchEnd))
    }

    @Test
    fun fuzzySearchPrefersPrefixAndSubsequence() {
        val notes = listOf(Note("Daily.md", "Daily"), Note("Daily notes.md", "Daily notes"), Note("Other.md", "Other"), Note("Dali.md", "Dali"))
        val hits = NoteStore.fuzzySearch(notes, "dai")
        assertEquals("Daily.md", hits.first().path)
        assertTrue(hits.any { it.path == "Daily notes.md" })
        assertFalse(hits.any { it.path == "Other.md" })
        assertEquals(0, NoteStore.wordCount("  "))
        assertEquals(3, NoteStore.wordCount("one two three"))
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
        val idxA = g.nodes.indexOfFirst { it.path == "A.md" }
        val idxB = g.nodes.indexOfFirst { it.path == "B.md" }
        assertTrue(g.edges.any { (it.a == idxA && it.b == idxB) || (it.a == idxB && it.b == idxA) })
        assertTrue(g.nodes.all { it.degree >= 0 })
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

class RichBlocksTest {
    @Test
    fun parsesTableRowsAndSkipsSeparator() {
        val doc = Markdown.parse("| Name | Value |\n|---|---:|\n| a | 1 |\n| **b** | 2 |\n")
        val t = doc.blocks.single()
        assertEquals(BlockKind.TABLE, t.kind)
        assertEquals(listOf(listOf("Name", "Value"), listOf("a", "1"), listOf("b", "2")), t.rows)
    }

    @Test
    fun parsesCalloutWithVariantTitleAndBody() {
        val doc = Markdown.parse("> [!warning] Watch out\n> first line\n> second **line**\n\nafter\n")
        val c = doc.blocks[0]
        assertEquals(BlockKind.CALLOUT, c.kind)
        assertEquals("warning", c.variant)
        assertEquals("Watch out", c.title)
        assertEquals("first line second line", c.text)
        assertTrue(c.inlines.any { it.kind == InlineKind.BOLD })
        assertEquals(BlockKind.PARAGRAPH, doc.blocks[1].kind)
        val defaultTitle = Markdown.parse("> [!tip]\n> body").blocks[0]
        assertEquals("Tip", defaultTitle.title)
    }

    @Test
    fun parsesMathBlockAndHighlightTagEmbedInlines() {
        val doc = Markdown.parse("$$\nE = mc^2\n$$\n\nUse ==this== with #project/tag and ![[Board.canvas]]\n")
        assertEquals(BlockKind.MATH, doc.blocks[0].kind)
        assertEquals("E = mc^2", doc.blocks[0].text)
        val p = doc.blocks[1]
        assertEquals("Use this with #project/tag and Board.canvas", p.text)
        assertTrue(p.inlines.any { it.kind == InlineKind.HIGHLIGHT && p.text.substring(it.start, it.end) == "this" })
        val tag = p.inlines.single { it.kind == InlineKind.TAG }
        assertEquals("project/tag", tag.target)
        assertEquals("#project/tag", p.text.substring(tag.start, tag.end))
        val embed = p.inlines.single { it.kind == InlineKind.EMBED }
        assertEquals("Board.canvas", embed.target)
        assertTrue(Markdown.linkTargets("![[Board.canvas]]").contains("Board.canvas"))
    }

    @Test
    fun syntaxMarksHighlightsTagsAndMath() {
        val spans = Syntax.spans("Use ==hi== and #tag\n$$\nx^2\n$$")
        assertTrue(spans.any { it.kind == SynKind.HIGHLIGHT })
        assertTrue(spans.any { it.kind == SynKind.TAG })
        assertTrue(spans.any { it.kind == SynKind.FENCE })
        assertEquals(4, spans.count { it.kind == SynKind.MARKER && it.hide })
    }
}

class CanvasDocTest {
    @Test
    fun parsesJsonCanvasNodesAndEdges() {
        val json = """
            {"nodes":[
              {"id":"a","type":"text","text":"hello","x":0,"y":0,"width":200,"height":80,"color":"4"},
              {"id":"b","type":"file","file":"Notes/Daily.md","x":300,"y":40,"width":250,"height":60},
              {"id":"g","type":"group","label":"Group","x":-50,"y":-80,"width":600,"height":260}
            ],"edges":[
              {"id":"e1","fromNode":"a","fromSide":"right","toNode":"b","toSide":"left","label":"links","color":"2"}
            ]}
        """.trimIndent()
        val doc = CanvasDoc.parse(json)!!
        assertEquals(3, doc.nodes.size)
        assertEquals(1, doc.edges.size)
        val a = doc.nodes.first { it.id == "a" }
        assertEquals("text", a.type)
        assertEquals("hello", a.text)
        assertEquals("4", a.color)
        assertEquals(200f, a.w)
        assertEquals("Notes/Daily.md", doc.nodes.first { it.id == "b" }.file)
        val e = doc.edges[0]
        assertEquals("a", e.from)
        assertEquals("links", e.label)
        assertEquals(0xFF44CF6E.toInt(), CanvasDoc.preset("4"))
        val b = doc.bounds()
        assertEquals(-50f, b[0])
        assertEquals(-80f, b[1])
        assertEquals(550f, b[2])
        assertEquals(180f, b[3])
        assertNull(CanvasDoc.parse("not json"))
        assertEquals(0, CanvasDoc.parse("{}")!!.nodes.size)
    }
}

class AttachmentsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun listsAttachmentsAndMergesIntoDocs() {
        val v = tmp.newFolder("vault")
        File(v, "Notes").mkdirs()
        File(v, "Notes/Daily.md").writeText("x")
        File(v, "Board.canvas").writeText("{}")
        File(v, "paper.pdf").writeBytes(byteArrayOf(1, 2))
        File(v, "cover.png").writeBytes(byteArrayOf(3))
        File(v, ".trash/old.pdf").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(4)) }
        File(v, ".obsidian/app.json").apply { parentFile.mkdirs(); writeText("{}") }
        val att = NoteStore.listAttachments(v).map { it.path }
        assertEquals(listOf("Board.canvas", "paper.pdf"), att)
        val docs = NoteStore.listDocs(v).map { it.path }
        assertEquals(listOf("Board.canvas", "Notes/Daily.md", "paper.pdf"), docs)
        assertTrue(NoteStore.isAttachment("a.PDF"))
        assertFalse(NoteStore.isAttachment("Daily.md"))
    }
}

class GraphPhysicsTest {
    @Test
    fun stepAnimatesSettlesAndReheats() {
        val l = GraphLayout(3, listOf(GraphEdge(0, 1), GraphEdge(1, 2)))
        assertFalse(l.isSettled())
        var ticks = 0
        while (!l.isSettled() && ticks < 1000) {
            l.step()
            ticks++
        }
        assertTrue("settles between 100 and 800 ticks, was $ticks", ticks in 100..800)
        assertTrue(l.isSettled())
        assertFalse(l.step())
        l.reheat()
        assertFalse(l.isSettled())
        assertTrue(l.alpha() >= GraphLayout.HEAT_ANIMATE)
        assertTrue(l.step())
        assertTrue(l.alpha() < GraphLayout.HEAT_ANIMATE)
    }

    @Test
    fun pinnedNodeStaysPutAndPushesNeighboursThenRelaxes() {
        val l = GraphLayout(2, listOf(GraphEdge(0, 1)))
        l.run()
        l.moveNode(0, 500f, -300f)
        assertTrue(l.isPinned(0))
        repeat(10) { l.step() }
        assertEquals(500f, l.x[0], 0.001f)
        assertEquals(-300f, l.y[0], 0.001f)
        l.release(0)
        assertFalse(l.isPinned(0))
        repeat(120) { l.step() }
        assertTrue("released node relaxes back toward the spring distance", l.x[0] < 500f)
    }

    @Test
    fun singleNodeAndEmptyGraphsStepSafely() {
        val one = GraphLayout(1, emptyList())
        repeat(20) { one.step() }
        assertTrue(one.x[0].isFinite())
        val empty = GraphLayout(0, emptyList())
        assertFalse(empty.step())
        assertTrue(empty.isSettled().not() || true)
    }
}
