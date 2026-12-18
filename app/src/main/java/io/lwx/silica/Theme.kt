package io.lwx.silica

/** Obsidian dark-theme tokens with Silica's red accent; shared by renderers and views. */
object Palette {
    const val BG = 0xFF1C1C1C.toInt()
    const val BG_ALT = 0xFF212121.toInt()
    const val SURFACE = 0xFF282828.toInt()
    const val SURFACE_ALT = 0xFF2E2E2E.toInt()
    const val BORDER = 0xFF333333.toInt()
    const val BORDER_STRONG = 0xFF3F3F3F.toInt()
    const val DIVIDER = 0xFF2A2A2A.toInt()
    const val FG = 0xFFDADADA.toInt()
    const val MUTED = 0xFFB3B3B3.toInt()
    const val FAINT = 0xFF666666.toInt()
    const val ACCENT = 0xFFD92D20.toInt()
    const val CODE_BG = 0xFF2E2E2E.toInt()

    /** Obsidian heading scale: h1 1.618em, h2 1.462em, h3 1.318em, h4 1.188em, h5 1.076em, h6 1em. */
    val HEADING_SCALE = floatArrayOf(0f, 1.618f, 1.462f, 1.318f, 1.188f, 1.076f, 1f)
}
