package io.lwx.silica

import android.content.Context
import android.util.TypedValue

/**
 * Colour tokens for code-drawn views (renderer, editor highlighter, graph, drawer, sheets).
 * The XML layout and drawables read the same values through theme attributes (?attr/c*);
 * [load] mirrors the active theme into these fields so both halves always match.
 */
object Palette {
    var BG = 0xFF1C1C1C.toInt()
    var BG_ALT = 0xFF232323.toInt()
    var SURFACE = 0xFF282828.toInt()
    var SURFACE_ALT = 0xFF2E2E2E.toInt()
    var SURFACE_PRESSED = 0xFF333333.toInt()
    var BORDER = 0xFF333333.toInt()
    var BORDER_STRONG = 0xFF3F3F3F.toInt()
    var DIVIDER = 0xFF2A2A2A.toInt()
    var FG = 0xFFDADADA.toInt()
    var MUTED = 0xFFB3B3B3.toInt()
    var FAINT = 0xFF666666.toInt()
    var ACCENT = 0xFFD92D20.toInt()
    var ACCENT_SOFT = 0x33D92D20.toInt()
    var CODE_BG = 0xFF2E2E2E.toInt()
    var SCRIM = 0xB3000000.toInt()

    /** Obsidian heading scale: h1 1.618em, h2 1.462em, h3 1.318em, h4 1.188em, h5 1.076em, h6 1em. */
    val HEADING_SCALE = floatArrayOf(0f, 1.618f, 1.462f, 1.318f, 1.188f, 1.076f, 1f)

    fun load(ctx: Context) {
        BG = attr(ctx, R.attr.cBg)
        BG_ALT = attr(ctx, R.attr.cBgAlt)
        SURFACE = attr(ctx, R.attr.cSurface)
        SURFACE_ALT = attr(ctx, R.attr.cSurfaceAlt)
        SURFACE_PRESSED = attr(ctx, R.attr.cSurfacePressed)
        BORDER = attr(ctx, R.attr.cBorder)
        BORDER_STRONG = attr(ctx, R.attr.cBorderStrong)
        DIVIDER = attr(ctx, R.attr.cDivider)
        FG = attr(ctx, R.attr.cFg)
        MUTED = attr(ctx, R.attr.cMuted)
        FAINT = attr(ctx, R.attr.cFaint)
        ACCENT = attr(ctx, R.attr.cAccent)
        ACCENT_SOFT = attr(ctx, R.attr.cAccentSoft)
        CODE_BG = attr(ctx, R.attr.cCodeBg)
        SCRIM = attr(ctx, R.attr.cScrim)
    }

    private fun attr(ctx: Context, id: Int): Int {
        val tv = TypedValue()
        ctx.theme.resolveAttribute(id, tv, true)
        return tv.data
    }
}

/** Color schemes: desktop Silica's Obsidian dark / Moonstone light bases plus accent variants. */
data class Scheme(
    val key: String,
    val name: String,
    val subtitle: String,
    val style: Int,
    val swatchBg: Int,
    val swatchAccent: Int,
)

object Schemes {
    val ALL = listOf(
        Scheme("silica", "Silica", "Obsidian dark · Signal red", R.style.Theme_Silica_SchemeSilica, 0xFF1C1C1C.toInt(), 0xFFD92D20.toInt()),
        Scheme("obsidian", "Obsidian", "Obsidian dark · Violet", R.style.Theme_Silica_SchemeObsidian, 0xFF1C1C1C.toInt(), 0xFFA882FF.toInt()),
        Scheme("moonstone", "Moonstone", "Obsidian light · Violet", R.style.Theme_Silica_SchemeMoonstone, 0xFFFFFFFF.toInt(), 0xFF7B5CF6.toInt()),
        Scheme("magma", "Magma", "Warm dark · Magma orange", R.style.Theme_Silica_SchemeMagma, 0xFF1A1210.toInt(), 0xFFF27127.toInt()),
        Scheme("pacific", "Pacific", "Cool dark · Blue", R.style.Theme_Silica_SchemePacific, 0xFF141821.toInt(), 0xFF5B9DFF.toInt()),
    )

    fun byKey(key: String?): Scheme = ALL.firstOrNull { it.key == key } ?: ALL.first()
}
