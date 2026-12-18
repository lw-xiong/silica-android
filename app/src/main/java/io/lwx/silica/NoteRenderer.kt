package io.lwx.silica

import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.View

/**
 * Renders a parsed note to Spanned text with Obsidian's typography:
 * h1 1.618em .. h6 1em bold, 16sp body, muted bullets, accent links,
 * monospace code with a #2E2E2E background, struck-through checked tasks.
 */
class NoteRenderer(
    private val density: Float,
    private val onWikilink: (String) -> Unit,
    private val onUrl: (String) -> Unit,
) {
    fun render(doc: ParsedDoc): Spanned {
        val sb = SpannableStringBuilder()
        var prev: BlockKind? = null
        var number = 0
        for (b in doc.blocks) {
            val tight = b.kind == BlockKind.BULLET || b.kind == BlockKind.NUMBERED ||
                b.kind == BlockKind.TASK || b.kind == BlockKind.QUOTE
            if (sb.isNotEmpty()) {
                sb.append("\n")
                val prevTight = prev == BlockKind.BULLET || prev == BlockKind.NUMBERED ||
                    prev == BlockKind.TASK || prev == BlockKind.QUOTE
                if (!tight || !prevTight) sb.append("\n")
            }
            if (b.kind == BlockKind.NUMBERED) {
                number++
            } else {
                number = 0
            }
            val base = sb.length
            when (b.kind) {
                BlockKind.HEADING -> {
                    sb.append(b.text)
                    val end = sb.length
                    if (end > base) {
                        sb.setSpan(RelativeSizeSpan(Palette.HEADING_SCALE[b.level.coerceIn(1, 6)]), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StyleSpan(Typeface.BOLD), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(ForegroundColorSpan(Palette.FG), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    applyInlines(sb, b, base)
                }
                BlockKind.PARAGRAPH -> {
                    sb.append(b.text)
                    sb.setSpan(ForegroundColorSpan(Palette.FG), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    applyInlines(sb, b, base)
                }
                BlockKind.BULLET -> {
                    val prefix = "    ".repeat(b.level) + "•  "
                    sb.append(prefix)
                    sb.setSpan(ForegroundColorSpan(Palette.MUTED), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val textStart = sb.length
                    sb.append(b.text)
                    sb.setSpan(ForegroundColorSpan(Palette.FG), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    applyInlines(sb, b, textStart)
                }
                BlockKind.NUMBERED -> {
                    val prefix = "    ".repeat(b.level) + "$number.  "
                    sb.append(prefix)
                    sb.setSpan(ForegroundColorSpan(Palette.MUTED), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val textStart = sb.length
                    sb.append(b.text)
                    sb.setSpan(ForegroundColorSpan(Palette.FG), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    applyInlines(sb, b, textStart)
                }
                BlockKind.TASK -> {
                    val prefix = "    ".repeat(b.level)
                    sb.append(prefix)
                    val boxStart = sb.length
                    sb.append(if (b.checked) "☑  " else "☐  ")
                    sb.setSpan(ForegroundColorSpan(if (b.checked) Palette.ACCENT else Palette.MUTED), boxStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val textStart = sb.length
                    sb.append(b.text)
                    if (b.checked) {
                        sb.setSpan(ForegroundColorSpan(Palette.MUTED), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(StrikethroughSpan(), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    } else {
                        sb.setSpan(ForegroundColorSpan(Palette.FG), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    applyInlines(sb, b, textStart)
                }
                BlockKind.QUOTE -> {
                    sb.append("▎ ")
                    sb.setSpan(ForegroundColorSpan(Palette.BORDER_STRONG), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val textStart = sb.length
                    sb.append(b.text)
                    sb.setSpan(ForegroundColorSpan(Palette.MUTED), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(StyleSpan(Typeface.ITALIC), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    applyInlines(sb, b, textStart)
                }
                BlockKind.CODE -> {
                    sb.append(b.text)
                    val end = sb.length
                    if (end > base) {
                        sb.setSpan(BackgroundColorSpan(Palette.CODE_BG), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(TypefaceSpan("monospace"), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(RelativeSizeSpan(0.9f), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(ForegroundColorSpan(Palette.FG), base, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
                BlockKind.HR -> {
                    sb.append("────────────────")
                    sb.setSpan(ForegroundColorSpan(Palette.FAINT), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                BlockKind.TABLE -> {
                    val cols = b.rows.maxOfOrNull { it.size } ?: 0
                    if (cols > 0) {
                        val widths = IntArray(cols) { c -> b.rows.maxOf { row -> (row.getOrNull(c) ?: "").length.coerceAtMost(22) } }
                        for ((ri, row) in b.rows.withIndex()) {
                            if (ri > 0) sb.append("\n")
                            val lineStart = sb.length
                            for (c in 0 until cols) {
                                val cell = (row.getOrNull(c) ?: "").take(22)
                                sb.append(cell.padEnd(widths[c]))
                                if (c < cols - 1) sb.append("  ")
                            }
                            if (ri == 0) sb.setSpan(StyleSpan(Typeface.BOLD), lineStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                        if (sb.length > base) {
                            sb.setSpan(TypefaceSpan("monospace"), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(RelativeSizeSpan(0.88f), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            sb.setSpan(ForegroundColorSpan(Palette.FG), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        }
                    }
                }
                BlockKind.CALLOUT -> {
                    val color = calloutColor(b.variant)
                    sb.append("▎ ")
                    sb.setSpan(ForegroundColorSpan(color), base, base + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    val titleStart = sb.length
                    sb.append(b.title)
                    sb.setSpan(StyleSpan(Typeface.BOLD), titleStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(ForegroundColorSpan(color), titleStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (b.text.isNotEmpty()) {
                        sb.append("\n▎ ")
                        val barStart = sb.length - 2
                        sb.setSpan(ForegroundColorSpan(color), barStart, barStart + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        val bodyStart = sb.length
                        sb.append(b.text)
                        sb.setSpan(ForegroundColorSpan(Palette.FG), bodyStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        applyInlines(sb, b, bodyStart)
                    }
                }
                BlockKind.MATH -> {
                    sb.append(b.text)
                    if (sb.length > base) {
                        sb.setSpan(BackgroundColorSpan(Palette.CODE_BG), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(TypefaceSpan("monospace"), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(RelativeSizeSpan(0.95f), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        sb.setSpan(ForegroundColorSpan(Palette.ACCENT), base, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                }
            }
            prev = b.kind
        }
        return sb
    }

    private fun applyInlines(sb: SpannableStringBuilder, b: Block, base: Int) {
        for (inl in b.inlines) {
            val s = base + inl.start
            val e = base + inl.end
            if (e <= s) continue
            when (inl.kind) {
                InlineKind.BOLD -> sb.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.ITALIC -> sb.setSpan(StyleSpan(Typeface.ITALIC), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.STRIKE -> sb.setSpan(StrikethroughSpan(), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.CODE -> {
                    sb.setSpan(TypefaceSpan("monospace"), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(BackgroundColorSpan(Palette.CODE_BG), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(0.9f), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                InlineKind.WIKILINK -> {
                    sb.setSpan(ForegroundColorSpan(Palette.ACCENT), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(NoteLinkSpan(inl.target, false, onWikilink, onUrl), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                InlineKind.LINK -> {
                    val external = inl.target.startsWith("http://") || inl.target.startsWith("https://") || inl.target.startsWith("mailto:")
                    sb.setSpan(ForegroundColorSpan(Palette.ACCENT), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(NoteLinkSpan(inl.target, external, onWikilink, onUrl), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                InlineKind.IMAGE -> sb.setSpan(ForegroundColorSpan(Palette.FAINT), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.HIGHLIGHT -> sb.setSpan(BackgroundColorSpan(0x55F2C94C), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.TAG -> sb.setSpan(ForegroundColorSpan(Palette.ACCENT), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                InlineKind.EMBED -> {
                    sb.setSpan(ForegroundColorSpan(Palette.ACCENT), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(NoteLinkSpan(inl.target, false, onWikilink, onUrl), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(StyleSpan(Typeface.BOLD), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
    }

    /** Obsidian callout hue for a type name (defaults to the accent). */
    private fun calloutColor(variant: String): Int = when (variant) {
        "note", "info", "abstract", "summary", "todo", "question", "help", "faq" -> 0xFF5B9DFF.toInt()
        "tip", "hint", "important", "success", "check", "done" -> 0xFF44CF6E.toInt()
        "warning", "caution", "attention" -> 0xFFE9973F.toInt()
        "danger", "error", "failure", "fail", "missing", "bug" -> Palette.ACCENT
        "example", "quote", "cite" -> Palette.MUTED
        else -> Palette.ACCENT
    }

    private class NoteLinkSpan(
        private val target: String,
        private val external: Boolean,
        private val onWikilink: (String) -> Unit,
        private val onUrl: (String) -> Unit,
    ) : ClickableSpan() {
        override fun onClick(widget: View) {
            if (external) onUrl(target) else onWikilink(target.substringBefore('#').removeSuffix(".md"))
        }

        override fun updateDrawState(ds: TextPaint) {
            ds.color = Palette.ACCENT
            ds.isUnderlineText = false
        }
    }
}
