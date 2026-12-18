package io.lwx.silica

/** Live-preview syntax spans over the raw editor text (markers still present). */
enum class SynKind {
    HEADING, BOLD, ITALIC, STRIKE, CODE, WIKILINK, LINK, IMAGE, HIGHLIGHT, TAG,
    MARKER, QUOTE, BULLET, TASK_CHECKED, TASK_OPEN, FENCE, FRONTMATTER, HR,
}

data class SynSpan(val start: Int, val end: Int, val kind: SynKind, val level: Int = 0, val hide: Boolean = true)

/**
 * Obsidian-style live preview: walks the raw markdown line by line and reports
 * spans the editor styles. MARKER spans are the characters Obsidian hides while
 * the cursor is on another line (#, **, *, ~~, `, [[ ]], list bullets, fence).
 * Pure Kotlin so the rules are JVM-tested; the Android layer maps spans to
 * EditText spans and applies the cursor-line hiding rule.
 */
object Syntax {
    private val headingRe = Regex("^(#{1,6})(\\s+)(.*)$")
    private val hrRe = Regex("^([-*_])\\1{2,}\\s*$")
    private val bulletRe = Regex("^(\\s*)([-*+])(\\s+)(.*)$")
    private val numberedRe = Regex("^(\\s*)(\\d+[.)])(\\s+)(.*)$")
    private val taskRe = Regex("^(\\[)([ xX])(\\])(\\s+)(.*)$")
    private val quoteRe = Regex("^(>\\s?)(.*)$")

    fun spans(text: String, cursorLine: Int = -1): List<SynSpan> {
        val out = ArrayList<SynSpan>()
        val lines = text.split("\n")
        var offset = 0

        // Frontmatter region: leading --- ... --- lines.
        var fmEnd = -1
        if (lines.size >= 2 && lines[0].trim() == "---") {
            for (j in 1 until lines.size) {
                if (lines[j].trim() == "---") {
                    fmEnd = j
                    break
                }
            }
        }

        var inFence = false
        var inMath = false
        for ((li, line) in lines.withIndex()) {
            val lineStart = offset
            val lineEnd = lineStart + line.length
            offset = lineEnd + 1

            if (li <= fmEnd && fmEnd >= 0) {
                if (line.isNotEmpty()) out.add(SynSpan(lineStart, lineEnd, SynKind.FRONTMATTER))
                continue
            }
            if (line.trim() == "$$") {
                out.add(SynSpan(lineStart, lineEnd, SynKind.MARKER, hide = true))
                inMath = !inMath
                continue
            }
            if (inMath) {
                if (line.isNotEmpty()) out.add(SynSpan(lineStart, lineEnd, SynKind.FENCE))
                continue
            }
            if (line.trim().startsWith("```")) {
                out.add(SynSpan(lineStart, lineEnd, SynKind.MARKER, hide = true))
                inFence = !inFence
                continue
            }
            if (inFence) {
                if (line.isNotEmpty()) out.add(SynSpan(lineStart, lineEnd, SynKind.FENCE))
                continue
            }
            if (line.isEmpty()) continue

            if (hrRe.matches(line.trim())) {
                out.add(SynSpan(lineStart, lineEnd, SynKind.HR))
                continue
            }
            val h = headingRe.matchEntire(line)
            if (h != null) {
                val mEnd = lineStart + h.groupValues[1].length + h.groupValues[2].length
                out.add(SynSpan(lineStart, mEnd, SynKind.MARKER))
                if (mEnd < lineEnd) {
                    out.add(SynSpan(mEnd, lineEnd, SynKind.HEADING, h.groupValues[1].length))
                    scanInline(line, mEnd - lineStart, line.length, out, lineStart)
                }
                continue
            }
            val q = quoteRe.matchEntire(line)
            if (q != null) {
                out.add(SynSpan(lineStart, lineStart + q.groupValues[1].length, SynKind.MARKER))
                val restStart = lineStart + q.groupValues[1].length
                if (restStart < lineEnd) {
                    out.add(SynSpan(restStart, lineEnd, SynKind.QUOTE))
                    scanInline(line, restStart - lineStart, line.length, out, lineStart)
                }
                continue
            }
            val b = bulletRe.matchEntire(line)
            if (b != null) {
                val markerStart = lineStart + b.groupValues[1].length
                val markerEnd = markerStart + b.groupValues[2].length + b.groupValues[3].length
                out.add(SynSpan(markerStart, markerEnd, SynKind.MARKER, hide = false))
                var restStart = markerEnd
                val task = taskRe.matchEntire(line.substring(markerEnd - lineStart))
                if (task != null) {
                    val checkStart = restStart
                    val checkEnd = restStart + 3
                    out.add(SynSpan(checkStart, checkEnd, SynKind.MARKER, hide = false))
                    if (checkEnd < lineEnd) scanInline(line, checkEnd - lineStart, line.length, out, lineStart)
                } else if (restStart < lineEnd) {
                    scanInline(line, restStart - lineStart, line.length, out, lineStart)
                }
                continue
            }
            val n = numberedRe.matchEntire(line)
            if (n != null) {
                val markerStart = lineStart + n.groupValues[1].length
                val markerEnd = markerStart + n.groupValues[2].length + n.groupValues[3].length
                out.add(SynSpan(markerStart, markerEnd, SynKind.MARKER, hide = false))
                if (markerEnd < lineEnd) scanInline(line, markerEnd - lineStart, line.length, out, lineStart)
                continue
            }
            scanInline(line, 0, line.length, out, lineStart)
        }
        return out
    }

    /** Scans inline markers inside local [from, to) of one line, appending spans offset by base. */
    private fun scanInline(line: String, from: Int, to: Int, out: MutableList<SynSpan>, base: Int) {
        fun add(s: Int, e: Int, kind: SynKind) { out.add(SynSpan(base + s, base + e, kind)) }
        var i = from
        while (i < to) {
            if (line.startsWith("[[", i)) {
                val close = line.indexOf("]]", i + 2)
                if (close in (i + 2) until to) {
                    add(i, i + 2, SynKind.MARKER)
                    val inside = line.substring(i + 2, close)
                    val bar = inside.indexOf('|')
                    val hash = inside.indexOf('#')
                    val contentStart = i + 2
                    val contentEnd = close
                    if (bar >= 0) {
                        // target + | are hidden on non-cursor lines; alias is the visible text
                        add(contentStart, i + 2 + bar + 1, SynKind.MARKER)
                        add(i + 2 + bar + 1, contentEnd, SynKind.WIKILINK)
                    } else if (hash >= 0) {
                        add(contentStart, i + 2 + hash, SynKind.WIKILINK)
                        add(i + 2 + hash, contentEnd, SynKind.MARKER)
                    } else {
                        add(contentStart, contentEnd, SynKind.WIKILINK)
                    }
                    add(close, close + 2, SynKind.MARKER)
                    i = close + 2
                    continue
                }
            }
            if (line.startsWith("==", i)) {
                val close = line.indexOf("==", i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    add(i, i + 2, SynKind.MARKER)
                    add(i + 2, close, SynKind.HIGHLIGHT)
                    add(close, close + 2, SynKind.MARKER)
                    scanInline(line, i + 2, close, out, base)
                    i = close + 2
                    continue
                }
            }
            if (line[i] == '#' && (i == 0 || line[i - 1] == ' ' || line[i - 1] == '\t' || line[i - 1] == '(') &&
                i + 1 < to && line[i + 1].isLetter()) {
                var j = i + 1
                while (j < to && (line[j].isLetterOrDigit() || line[j] == '_' || line[j] == '-' || line[j] == '/')) j++
                if (j > i + 1) {
                    add(i, j, SynKind.TAG)
                    i = j
                    continue
                }
            }
            if (line.startsWith("**", i) || line.startsWith("__", i)) {
                val marker = line.substring(i, i + 2)
                val close = line.indexOf(marker, i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    add(i, i + 2, SynKind.MARKER)
                    add(i + 2, close, SynKind.BOLD)
                    add(close, close + 2, SynKind.MARKER)
                    scanInline(line, i + 2, close, out, base)
                    i = close + 2
                    continue
                }
            }
            if (line.startsWith("~~", i)) {
                val close = line.indexOf("~~", i + 2)
                if (close in (i + 2) until to && close > i + 2) {
                    add(i, i + 2, SynKind.MARKER)
                    add(i + 2, close, SynKind.STRIKE)
                    add(close, close + 2, SynKind.MARKER)
                    scanInline(line, i + 2, close, out, base)
                    i = close + 2
                    continue
                }
            }
            if (line[i] == '*' || line[i] == '_') {
                val marker = line[i]
                if (line.startsWith("$marker$marker", i)) {
                    i += 2
                    continue
                }
                val close = line.indexOf(marker, i + 1)
                if (close in (i + 1) until to && close > i + 1 && line.getOrNull(close + 1) != marker) {
                    add(i, i + 1, SynKind.MARKER)
                    add(i + 1, close, SynKind.ITALIC)
                    add(close, close + 1, SynKind.MARKER)
                    scanInline(line, i + 1, close, out, base)
                    i = close + 1
                    continue
                }
            }
            if (line[i] == '`') {
                val close = line.indexOf('`', i + 1)
                if (close in (i + 1) until to && close > i + 1) {
                    add(i, i + 1, SynKind.MARKER)
                    add(i + 1, close, SynKind.CODE)
                    add(close, close + 1, SynKind.MARKER)
                    i = close + 1
                    continue
                }
            }
            if (line.startsWith("[", i) && !line.startsWith("[[", i)) {
                val close = line.indexOf("](", i + 1)
                if (close in (i + 1) until to) {
                    val paren = line.indexOf(')', close + 2)
                    if (paren in (close + 2) until to) {
                        add(i, i + 1, SynKind.MARKER)
                        add(i + 1, close, SynKind.LINK)
                        add(close, paren + 1, SynKind.MARKER)
                        i = paren + 1
                        continue
                    }
                }
            }
            i++
        }
    }
}
