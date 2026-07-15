package com.raahil.terminal

/**
 * xterm-style 256 colour palette plus the 16 standard colours.
 *
 * Palette index 0 is reserved for "default" (use the theme colour). Indices
 * 1..16 are the standard colours, 17..256 are the xterm 6x6x6 colour cube and
 * the 24-step grey ramp. Style integers in [TerminalEmulator] store an FG index
 * in bits 0..7 and a BG index in bits 8..15.
 */
object TerminalColors {

    const val DEFAULT: Int = 0

    // Standard 16 ANSI colours (xterm values).
    private val STANDARD = intArrayOf(
        0x000000, 0x800000, 0x008000, 0x808000,
        0x000080, 0x800080, 0x008080, 0xc0c0c0,
        0x808080, 0xff0000, 0x00ff00, 0xffff00,
        0x0000ff, 0xff00ff, 0x00ffff, 0xffffff
    )

    private val cubeLevels = intArrayOf(0, 95, 135, 175, 215, 255)

    /** palette[0] unused, palette[1..16] standard, palette[17..256] xterm. */
    val palette: IntArray = IntArray(257)

    init {
        for (i in 0..15) palette[i + 1] = STANDARD[i]
        // 6x6x6 colour cube: xterm colour 16..231 -> palette 17..232
        var p = 17
        for (r in 0..5) for (g in 0..5) for (b in 0..5) {
            val color = (cubeLevels[r] shl 16) or (cubeLevels[g] shl 8) or cubeLevels[b]
            palette[p++] = color
        }
        // Grayscale ramp: xterm colour 232..255 -> palette 233..256
        var v = 8
        for (i in 0..23) {
            val c = (v shl 16) or (v shl 8) or v
            palette[p++] = c
            v += 10
        }
    }

    /** Pack fg/bg/attr into a single style integer. */
    fun packStyle(fg: Int, bg: Int, bold: Boolean, underline: Boolean): Int {
        var s = (fg and 0xFF) or ((bg and 0xFF) shl 8)
        if (bold) s = s or (1 shl 16)
        if (underline) s = s or (1 shl 17)
        return s
    }

    fun fg(style: Int): Int = style and 0xFF
    fun bg(style: Int): Int = (style shr 8) and 0xFF
    fun bold(style: Int): Boolean = (style and (1 shl 16)) != 0
    fun underline(style: Int): Boolean = (style and (1 shl 17)) != 0
}
