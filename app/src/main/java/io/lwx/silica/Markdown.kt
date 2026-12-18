package io.lwx.silica

enum class BlockKind { HEADING, PARAGRAPH, CODE, QUOTE, BULLET, NUMBERED, TASK, HR, TABLE, CALLOUT, MATH }
enum class InlineKind { BOLD, ITALIC, STRIKE, CODE, WIKILINK, LINK, IMAGE, HIGHLIGHT, TAG, EMBED }

data class Inline(val start: Int, val end: Int, val kind: InlineKind, val target: String = "")
data class Block(
    val kind: BlockKind,
    val text: String,
    val level: Int = 0,
    val checked: Boolean = false,
    val inlines: List<Inline> = emptyList(),
    /** Cal/ callout kind ("note", "warning", ...) or "" */
    val variant: String = "",
    /** Callout title or "" */
    val title: String = "",
    /** Table rows (header first), plain text cells */
    val rows: List<List<String>> = emptyList(),
)
data class ParsedDoc(val frontmatter: List<Pair<String, String>>, val blocks: List<Block>)

/**
 * Obsidian-flavoured Markdown parser shared by the reading view, the live
 * preview highlighter, link extraction and backlinks. Pure Kotlin, JVM-tested.
 *
 * Block structure follows Obsidian's renderer; inline markers are stripped
 * into Inline spans so the reader renders styled text directly and the
 * highlighter can dim/hide the same markers on non-active lines.
 */
object Markdown {
    private val headingRe = Regex("^(#{1,6})\\s+(.*)$")
    private val hrRe = Regex("^([-*_])\\1{2,}\\s*$")
    private val bulletRe = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val taskRe = Regex("^\\[([ xX])\\]\\s+(.*)$")
    private val numberedRe = Regex("^(\\s*)\\d+[.)]\\s+(.*)$")
    private val quoteRe = Regex("^>\\s?(.*)$")
    private val tableSepRe = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")
    private val calloutRe = Regex("^\\[!([A-Za-z0-9_-]+)\\][+-]?\\s*(.*)$")

    private fun tableCells(line: String): List<String> {
        var t = line.trim()
        if (t.startsWith("|")) t = t.substring(1)
        if (t.endsWith("|")) t = t.dropLast(1)
        return t.split("|").map { it.trim() }
    }

    fun parse(md: String): ParsedDoc {
        val norm = md.replace("\r\n", "\n")
        val (fm, body) = splitFrontmatter(norm)
        val lines = body.split("\n")
        val blocks = ArrayList<Block>()
        val para = StringBuilder()
        val code = StringBuilder()
        var inCode = false

        fun flushPara() {
            if (para.isNotEmpty()) {
                blocks.add(paragraph(para.toString().trim()))
                para.setLength(0)
            }
        }

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (inCode) {
                if (trimmed.startsWith("```")) {
                    blocks.add(Block(BlockKind.CODE, code.toString().trimEnd('\n')))
                    code.setLength(0)
                    inCode = false
                } else {
                    code.append(line).append('\n')
                }
                i++
                continue
            }
            val h = headingRe.matchEntire(trimmed)
            // Table: header line with pipes followed by a |---|---| separator.
            if (!inCode && trimmed.contains('|') && i + 1 < lines.size && tableSepRe.matches(lines[i + 1].trim())) {
                flushPara()
                val rows = ArrayList<List<String>>()
                rows.add(tableCells(line).map { inlineParse(it).first })
                var j = i + 2
                while (j < lines.size && lines[j].contains('|') && lines[j].trim().isNotEmpty()) {
                    rows.add(tableCells(lines[j]).map { inlineParse(it).first })
                    j++
                }
                blocks.add(Block(BlockKind.TABLE, "", rows = rows))
                i = j
                continue
            }
            // Callout: > [!type] Optional title, then contiguous > lines as the body.
            if (!inCode) {
                val qm = quoteRe.matchEntire(trimmed)
                val cm = qm?.let { calloutRe.matchEntire(it.groupValues[1].trim()) }
                if (cm != null) {
                    flushPara()
                    val variant = cm.groupValues[1].lowercase()
                    val rawTitle = cm.groupValues[2].trim()
                    val title = if (rawTitle.isNotEmpty()) rawTitle else variant.replaceFirstChar { it.uppercase() }
                    val body = ArrayList<String>()
                    var j = i + 1
                    while (j < lines.size) {
                        val q2 = quoteRe.matchEntire(lines[j].trim()) ?: break
                        val r = q2.groupValues[1].trim()
                        if (r.isNotEmpty()) body.add(r)
                        j++
                    }
                    val (text, inl) = inlineParse(body.joinToString(" "))
                    blocks.add(Block(BlockKind.CALLOUT, text, inlines = inl, variant = variant, title = title))
                    i = j
                    continue
                }
            }
            // Display math: $$ ... $$ block.
            if (!inCode && trimmed == "$$") {
                flushPara()
                val body = ArrayList<String>()
                var j = i + 1
                while (j < lines.size && lines[j].trim() != "$$") {
                    body.add(lines[j])
                    j++
                }
                blocks.add(Block(BlockKind.MATH, body.joinToString("\n")))
                i = j + 1
                continue
            }
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    inCode = true
                }
                trimmed.isEmpty() -> flushPara()
                hrRe.matches(trimmed) -> {
                    flushPara()
                    blocks.add(Block(BlockKind.HR, ""))
                }
                h != null -> {
                    flushPara()
                    val lvl = h.groupValues[1].length
                    val (text, inl) = inlineParse(h.groupValues[2].trim())
                    blocks.add(Block(BlockKind.HEADING, text, level = lvl, inlines = inl))
                }
                quoteRe.matches(trimmed) -> {
                    flushPara()
                    val rest = quoteRe.matchEntire(trimmed)!!.groupValues[1]
                    val (text, inl) = inlineParse(rest.trim())
                    blocks.add(Block(BlockKind.QUOTE, text, inlines = inl))
                }
                bulletRe.matches(line) -> {
                    flushPara()
                    val m = bulletRe.matchEntire(line)!!
                    val depth = m.groupValues[1].length / 2
                    val item = m.groupValues[2]
                    val t = taskRe.matchEntire(item)
                    if (t != null) {
                        val (text, inl) = inlineParse(t.groupValues[2])
                        blocks.add(
                            Block(
                                BlockKind.TASK, text, level = depth,
                                checked = t.groupValues[1].lowercase() == "x", inlines = inl,
                            ),
                        )
                    } else {
                        val (text, inl) = inlineParse(item)
                        blocks.add(Block(BlockKind.BULLET, text, level = depth, inlines = inl))
                    }
                }
                numberedRe.matches(line) -> {
                    flushPara()
                    val m = numberedRe.matchEntire(line)!!
                    val depth = m.groupValues[1].length / 2
                    val (text, inl) = inlineParse(m.groupValues[2])
                    blocks.add(Block(BlockKind.NUMBERED, text, level = depth, inlines = inl))
                }
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(trimmed)
                }
            }
            i++
        }
        flushPara()
        if (inCode) blocks.add(Block(BlockKind.CODE, code.toString().trimEnd('\n')))
        return ParsedDoc(fm, blocks)
    }

    private fun paragraph(raw: String): Block {
        val (text, inl) = inlineParse(raw)
        return Block(BlockKind.PARAGRAPH, text, inlines = inl)
    }

    fun linkTargets(md: String): List<String> {
        val out = ArrayList<String>()
        for (b in parse(md).blocks) {
            for (inl in b.inlines) {
                when (inl.kind) {
                    InlineKind.WIKILINK, InlineKind.EMBED -> if (inl.target.isNotEmpty()) out.add(inl.target)
                    InlineKind.LINK -> {
                        val t = inl.target.substringBefore('#')
                        if (t.endsWith(".md")) out.add(t.substringAfterLast('/'))
                    }
                    else -> {}
                }
            }
        }
        return out
    }

    /** Plain text (markers stripped) — used for word count and previews. */
    fun plainText(md: String): String {
        val doc = parse(md)
        val sb = StringBuilder()
        for (b in doc.blocks) {
            if (b.kind == BlockKind.HR) continue
            if (b.text.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(b.text)
            }
        }
        return sb.toString()
    }

    private fun splitFrontmatter(norm: String): Pair<List<Pair<String, String>>, String> {
        if (!norm.startsWith("---\n")) return emptyList<Pair<String, String>>() to norm
        val end = norm.indexOf("\n---", 4)
        if (end < 0) return emptyList<Pair<String, String>>() to norm
        val fmText = norm.substring(4, end)
        val after = norm.substring(end + 4).removePrefix("\n")
        val pairs = ArrayList<Pair<String, String>>()
        for (line in fmText.split("\n")) {
            if (line.startsWith(" ") || line.startsWith("-") || line.startsWith("\t")) continue
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim().trim('"')
            if (key.isNotEmpty()) pairs.add(key to value)
        }
        return pairs to after
    }

    /** Strips inline markers and reports where each span landed in the stripped text. */
    private fun inlineParse(raw: String): Pair<String, List<Inline>> {
        val out = StringBuilder()
        val spans = ArrayList<Inline>()
        parseInto(raw, 0, raw.length, out, spans)
        return out.toString() to spans
    }

    private fun parseInto(raw: String, from: Int, to: Int, out: StringBuilder, spans: MutableList<Inline>) {
        var i = from
        while (i < to) {
            if (raw.startsWith("[[", i)) {
                val close = raw.indexOf("]]", i + 2)
                if (close in (i + 2) until to) {
                    val inside = raw.substring(i + 2, close)
                    val target = inside.substringBefore('|').substringBefore('#').trim()
                    val alias = if (inside.contains('|')) inside.substringAfter('|').trim() else inside.substringBefore('#').trim()
                    val start = out.length
                    out.append(alias.ifEmpty { target })
                    spans.add(Inline(start, out.length, InlineKind.WIKILINK, target))
                    i = close + 2
                    continue
                }
            }
            if (raw.startsWith("![[", i)) {
                val close = raw.indexOf("]]", i + 3)
                if (close in (i + 3) until to) {
                    val inside = raw.substring(i + 3, close)
                    val target = inside.substringBefore('|').substringBefore('#').trim()
                    val alias = if (inside.contains('|')) inside.substringAfter('|').trim() else inside.substringBefore('#').trim()
                    val start = out.length
                    out.append(alias.ifEmpty { target })
                    spans.add(Inline(start, out.length, InlineKind.EMBED, target))
                    i = close + 2
                    continue
                }
            }
            if (raw.startsWith("![", i)) {
                val close = raw.indexOf("](", i + 2)
                if (close in (i + 2) until to) {
                    val paren = raw.indexOf(')', close + 2)
                    if (paren in (close + 2) until to) {
                        val alt = raw.substring(i + 2, close)
                        val src = raw.substring(close + 2, paren)
                        val start = out.length
                        out.append("[image: ${alt.ifEmpty { src.substringAfterLast('/') }}]")
                        spans.add(Inline(start, out.length, InlineKind.IMAGE, src))
                        i = paren + 1
                        continue
                    }
                }
            }
            if (raw.startsWith("[", i)) {
                val close = raw.indexOf("](", i + 1)
                if (close in (i + 1) until to) {
                    val paren = raw.indexOf(')', close + 2)
                    if (paren in (close + 2) until to) {
                        val url = raw.substring(close + 2, paren)
                        val start = out.length
                        parseInto(raw, i + 1, close, out, spans)
                        spans.add(Inline(start, out.length, InlineKind.LINK, url))
                        i = paren + 1
                        continue
                    }
                }
            }
            if (raw.startsWith("**", i) || raw.startsWith("__", i)) {
                val marker = raw.substring(i, i + 2)
                val close = raw.indexOf(marker, i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    val start = out.length
                    parseInto(raw, i + 2, close, out, spans)
                    spans.add(Inline(start, out.length, InlineKind.BOLD))
                    i = close + 2
                    continue
                }
            }
            if (raw.startsWith("==", i)) {
                val close = raw.indexOf("==", i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    val start = out.length
                    parseInto(raw, i + 2, close, out, spans)
                    spans.add(Inline(start, out.length, InlineKind.HIGHLIGHT))
                    i = close + 2
                    continue
                }
            }
            if (raw[i] == '#' && (i == from || raw[i - 1] == ' ' || raw[i - 1] == '\t' || raw[i - 1] == '(') &&
                i + 1 < to && raw[i + 1].isLetter()) {
                var j = i + 1
                while (j < to && (raw[j].isLetterOrDigit() || raw[j] == '_' || raw[j] == '-' || raw[j] == '/')) j++
                if (j > i + 1) {
                    val start = out.length
                    out.append(raw, i, j)
                    spans.add(Inline(start, out.length, InlineKind.TAG, raw.substring(i + 1, j)))
                    i = j
                    continue
                }
            }
            if (raw.startsWith("~~", i)) {
                val close = raw.indexOf("~~", i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    val start = out.length
                    parseInto(raw, i + 2, close, out, spans)
                    spans.add(Inline(start, out.length, InlineKind.STRIKE))
                    i = close + 2
                    continue
                }
            }
            if (raw.startsWith("*", i) || raw.startsWith("_", i)) {
                val marker = raw[i]
                val close = raw.indexOf(marker, i + 1)
                if (close in (i + 1) until to && close > i + 1 && !raw.startsWith("$marker$marker", i) && raw.getOrNull(close + 1) != marker) {
                    val start = out.length
                    parseInto(raw, i + 1, close, out, spans)
                    spans.add(Inline(start, out.length, InlineKind.ITALIC))
                    i = close + 1
                    continue
                }
            }
            if (raw[i] == '`') {
                val close = raw.indexOf('`', i + 1)
                if (close in (i + 1) until to && close > i + 1) {
                    val start = out.length
                    out.append(raw, i + 1, close)
                    spans.add(Inline(start, out.length, InlineKind.CODE))
                    i = close + 1
                    continue
                }
            }
            out.append(raw[i])
            i++
        }
    }
}
