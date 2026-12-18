package io.lwx.silica

data class MarkdownDoc(val html: String, val frontmatter: List<Pair<String, String>>)

/**
 * Minimal Obsidian-flavoured Markdown to HTML for the reading view. One
 * converter feeds the reading view, wikilink extraction and backlinks, the
 * same way silica-markdown feeds Silica's desktop views.
 *
 * Supported: frontmatter (stripped into key/value pills), headings, bold,
 * italic, strikethrough, inline code, fenced code, blockquotes, lists and
 * task lists, horizontal rules, wikilinks, markdown links, images (as text).
 */
object Markdown {
    private val wikilinkRe = Regex("\\[\\[([^\\[\\]\\n]+?)\\]\\]")
    private val mdLinkRe = Regex("\\[([^\\[\\]\\n]+?)\\]\\(([^)\\s]+)\\)")
    private val headingRe = Regex("^#{1,6}\\s+.*")
    private val ulRe = Regex("^\\s*[-*+]\\s+.*")
    private val olRe = Regex("^\\s*\\d+[.)]\\s+.*")
    private val taskRe = Regex("^\\[([ xX])\\]\\s+(.*)$")

    fun linkTargets(md: String): List<String> {
        val body = splitFrontmatter(md.replace("\r\n", "\n")).second
        val out = ArrayList<String>()
        for (m in wikilinkRe.findAll(body)) {
            val target = m.groupValues[1].substringBefore('|').substringBefore('#').trim()
            if (target.isNotEmpty()) out.add(target)
        }
        for (m in mdLinkRe.findAll(body)) {
            val url = m.groupValues[2].substringBefore('#')
            if (url.endsWith(".md")) out.add(url)
        }
        return out
    }

    fun toHtml(md: String): MarkdownDoc {
        val (fm, body) = splitFrontmatter(md.replace("\r\n", "\n"))
        val lines = body.split("\n")
        val sb = StringBuilder()
        val para = StringBuilder()
        val code = StringBuilder()
        var inCode = false
        var i = 0

        fun flushPara() {
            if (para.isNotEmpty()) {
                sb.append("<p>").append(inline(para.toString().trim())).append("</p>")
                para.setLength(0)
            }
        }
        fun flushCode() {
            sb.append("<pre>").append(escape(code.toString().trimEnd('\n'))).append("</pre>")
            code.setLength(0)
            inCode = false
        }

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (inCode) {
                if (trimmed.startsWith("```")) flushCode() else code.append(line).append('\n')
                i++
                continue
            }
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    inCode = true
                }
                trimmed.isEmpty() -> flushPara()
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                    flushPara()
                    sb.append("<hr/>")
                }
                headingRe.matches(trimmed) -> {
                    flushPara()
                    val level = trimmed.takeWhile { it == '#' }.length
                    sb.append("<h$level>").append(inline(trimmed.drop(level).trim())).append("</h$level>")
                }
                trimmed.startsWith(">") -> {
                    flushPara()
                    sb.append("<blockquote>").append(inline(trimmed.removePrefix(">").trim())).append("</blockquote>")
                }
                ulRe.matches(line) -> {
                    flushPara()
                    sb.append("<ul>")
                    while (i < lines.size && ulRe.matches(lines[i])) {
                        val item = lines[i].trim().replaceFirst(Regex("^[-*+]\\s+"), "")
                        sb.append("<li>").append(listItem(item)).append("</li>")
                        i++
                    }
                    sb.append("</ul>")
                    continue
                }
                olRe.matches(line) -> {
                    flushPara()
                    sb.append("<ol>")
                    while (i < lines.size && olRe.matches(lines[i])) {
                        val item = lines[i].trim().replaceFirst(Regex("^\\d+[.)]\\s+"), "")
                        sb.append("<li>").append(listItem(item)).append("</li>")
                        i++
                    }
                    sb.append("</ol>")
                    continue
                }
                else -> {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(trimmed)
                }
            }
            i++
        }
        flushPara()
        if (inCode) flushCode()
        return MarkdownDoc(sb.toString(), fm)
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

    private fun listItem(item: String): String {
        val m = taskRe.matchEntire(item) ?: return inline(item)
        val box = if (m.groupValues[1].lowercase() == "x") "☑ " else "☐ "
        return box + inline(m.groupValues[2])
    }

    private fun inline(text: String): String {
        val out = StringBuilder()
        val codeRe = Regex("`([^`\\n]+)`")
        var last = 0
        for (m in codeRe.findAll(text)) {
            out.append(inlineText(text.substring(last, m.range.first)))
            out.append("<tt>").append(escape(m.groupValues[1])).append("</tt>")
            last = m.range.last + 1
        }
        out.append(inlineText(text.substring(last)))
        return out.toString()
    }

    private fun inlineText(raw: String): String {
        var t = escape(raw)
        t = wikilinkRe.replace(t) { m ->
            val inside = m.groupValues[1]
            val target = inside.substringBefore('|').substringBefore('#').trim()
            val shown = if (inside.contains('|')) inside.substringAfter('|').trim() else inside.substringBefore('#').trim()
            "<a href=\"silica-note:${escapeAttr(target)}\">${shown.ifEmpty { target }}</a>"
        }
        t = Regex("!\\[([^\\[\\]\\n]*?)\\]\\(([^)\\s]+)\\)").replace(t) { m ->
            val alt = m.groupValues[1].ifEmpty { m.groupValues[2].substringAfterLast('/') }
            "[image: $alt]"
        }
        t = mdLinkRe.replace(t) { m ->
            val label = m.groupValues[1]
            val url = m.groupValues[2]
            if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:")) {
                "<a href=\"${escapeAttr(url)}\">$label</a>"
            } else {
                val target = url.substringBefore('#').removeSuffix(".md")
                "<a href=\"silica-note:${escapeAttr(target)}\">$label</a>"
            }
        }
        t = Regex("\\*\\*([^*\\n]+?)\\*\\*").replace(t, "<b>$1</b>")
        t = Regex("__([^_\\n]+?)__").replace(t, "<b>$1</b>")
        t = Regex("~~([^~\\n]+?)~~").replace(t, "<s>$1</s>")
        t = Regex("(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)").replace(t, "<i>$1</i>")
        t = Regex("(?<!_)_([^_\\n]+?)_(?!_)").replace(t, "<i>$1</i>")
        return t
    }

    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun escapeAttr(s: String): String = s.replace("\"", "&quot;")
}
