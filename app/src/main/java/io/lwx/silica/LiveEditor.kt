package io.lwx.silica

import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.util.AttributeSet
import android.widget.EditText

/** EditText that reports cursor-line changes so the live preview can hide markers elsewhere. */
class LiveEditor(context: Context, attrs: AttributeSet? = null) : EditText(context, attrs) {
    var onCursorLineChanged: ((Int) -> Unit)? = null
    private var lastLine = -1

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (selStart < 0) return
        val line = lineAt(text, selStart)
        if (line != lastLine) {
            lastLine = line
            onCursorLineChanged?.invoke(line)
        }
    }

    private fun lineAt(text: CharSequence, pos: Int): Int {
        var n = 0
        val end = pos.coerceAtMost(text.length)
        for (i in 0 until end) if (text[i] == '\n') n++
        return n
    }
}

/**
 * Obsidian live-preview styling: maps [Syntax] spans onto the editable text.
 * MARKER spans hide on every line except the cursor's line (headings, bold,
 * italics, strikethrough, inline code, wikilink/link punctuation, quotes);
 * list bullets and task boxes stay visible.
 */
object LiveHighlighter {
    private class HeadingSpan(val scale: Float) : MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) {
            paint.textSize *= scale
        }

        override fun updateDrawState(ds: TextPaint) {
            ds.textSize *= scale
            ds.isFakeBoldText = true
        }
    }

    private class HiddenSpan : MetricAffectingSpan() {
        override fun updateMeasureState(paint: TextPaint) {
            paint.textSize = 0.01f
        }

        override fun updateDrawState(ds: TextPaint) {
            ds.textSize = 0.01f
            ds.color = 0
        }
    }

    private class DimSpan(val color: Int) : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.color = color
        }
    }

    private class CodeSpan : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.typeface = Typeface.MONOSPACE
            ds.textSize *= 0.9f
        }
    }

    private class BgSpan(val color: Int) : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.bgColor = color
        }
    }

    private class BoldSpan : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.isFakeBoldText = true
        }
    }

    private class ItalicSpan : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.textSkewX = -0.25f
        }
    }

    private class StrikeSpan : CharacterStyle() {
        override fun updateDrawState(ds: TextPaint) {
            ds.isStrikeThruText = true
        }
    }

    private val classes = listOf(
        HeadingSpan::class.java, HiddenSpan::class.java, DimSpan::class.java, CodeSpan::class.java,
        BgSpan::class.java, BoldSpan::class.java, ItalicSpan::class.java, StrikeSpan::class.java,
    )

    fun apply(e: Editable, cursorLine: Int) {
        for (cls in classes) {
            for (s in e.getSpans(0, e.length, cls)) e.removeSpan(s)
        }
        val text = e.toString()
        var line = 0
        var lineStart = 0
        for (sp in Syntax.spans(text, cursorLine)) {
            // Compute the line of the span start (Syntax emits spans in text order).
            while (lineStart <= sp.start && lineStart < text.length) {
                val nl = text.indexOf('\n', lineStart)
                if (nl < 0 || nl >= sp.start) break
                line++
                lineStart = nl + 1
            }
            val flag = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            when (sp.kind) {
                SynKind.HEADING -> {
                    e.setSpan(HeadingSpan(Palette.HEADING_SCALE[sp.level.coerceIn(1, 6)]), sp.start, sp.end, flag)
                }
                SynKind.BOLD -> e.setSpan(BoldSpan(), sp.start, sp.end, flag)
                SynKind.ITALIC -> e.setSpan(ItalicSpan(), sp.start, sp.end, flag)
                SynKind.STRIKE -> e.setSpan(StrikeSpan(), sp.start, sp.end, flag)
                SynKind.CODE -> {
                    e.setSpan(CodeSpan(), sp.start, sp.end, flag)
                    e.setSpan(BgSpan(Palette.CODE_BG), sp.start, sp.end, flag)
                }
                SynKind.WIKILINK, SynKind.LINK -> e.setSpan(DimSpan(Palette.ACCENT), sp.start, sp.end, flag)
                SynKind.IMAGE -> e.setSpan(DimSpan(Palette.FAINT), sp.start, sp.end, flag)
                SynKind.HIGHLIGHT -> e.setSpan(DimSpan(Palette.FG), sp.start, sp.end, flag)
                SynKind.TAG -> e.setSpan(DimSpan(Palette.ACCENT), sp.start, sp.end, flag)
                SynKind.QUOTE -> {
                    e.setSpan(DimSpan(Palette.MUTED), sp.start, sp.end, flag)
                    e.setSpan(ItalicSpan(), sp.start, sp.end, flag)
                }
                SynKind.FENCE -> {
                    e.setSpan(CodeSpan(), sp.start, sp.end, flag)
                    e.setSpan(DimSpan(Palette.MUTED), sp.start, sp.end, flag)
                    e.setSpan(BgSpan(Palette.CODE_BG), sp.start, sp.end, flag)
                }
                SynKind.FRONTMATTER -> {
                    e.setSpan(CodeSpan(), sp.start, sp.end, flag)
                    e.setSpan(DimSpan(Palette.FAINT), sp.start, sp.end, flag)
                }
                SynKind.HR -> e.setSpan(DimSpan(Palette.FAINT), sp.start, sp.end, flag)
                SynKind.MARKER -> {
                    if (sp.hide && line != cursorLine) {
                        e.setSpan(HiddenSpan(), sp.start, sp.end, flag)
                    } else {
                        e.setSpan(DimSpan(Palette.MUTED), sp.start, sp.end, flag)
                    }
                }
                else -> {}
            }
        }
    }
}

/** Debounced driver: re-highlights on text change and cursor-line change without loops. */
class LivePreviewController(private val editor: LiveEditor) {
    private var scheduled = false
    private val run = Runnable {
        scheduled = false
        val e = editor.text ?: return@Runnable
        val line = lineAt(e, editor.selectionStart.coerceAtLeast(0))
        LiveHighlighter.apply(e, line)
    }
    private var cursorLine = 0

    fun attach() {
        editor.onCursorLineChanged = { line ->
            cursorLine = line
            schedule()
        }
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                schedule()
            }
        })
    }

    private fun schedule() {
        if (scheduled) return
        scheduled = true
        editor.postDelayed(run, 60)
    }

    private fun lineAt(text: CharSequence, pos: Int): Int {
        var n = 0
        val end = pos.coerceAtMost(text.length)
        for (i in 0 until end) if (text[i] == '\n') n++
        return n
    }
}
