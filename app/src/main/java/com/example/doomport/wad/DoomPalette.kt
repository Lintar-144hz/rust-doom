package com.example.doomport.wad

/**
 * Holds PLAYPAL (14 palettes x 256 RGB) and COLORMAP (34 maps x 256 palette indices)
 * for authentic Doom software lighting & screen tints.
 */
class DoomPalette(
    playpalData: ByteArray,
    colormapData: ByteArray
) {
    /** 14 palettes x 256 ARGB ints */
    val palettes: Array<IntArray> = Array(14) { IntArray(256) }
    /** 34 colormaps x 256 palette indices */
    val colormaps: Array<IntArray> = Array(34) { IntArray(256) { it } }

    init {
        for (p in 0 until 14) {
            val base = p * 768
            for (c in 0 until 256) {
                val idx = base + c * 3
                if (idx + 2 < playpalData.size) {
                    val r = playpalData[idx].toInt() and 0xFF
                    val g = playpalData[idx + 1].toInt() and 0xFF
                    val b = playpalData[idx + 2].toInt() and 0xFF
                    palettes[p][c] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    palettes[p][c] = (0xFF shl 24) or (c shl 16) or (c shl 8) or c
                }
            }
        }
        for (m in 0 until 34) {
            val base = m * 256
            for (c in 0 until 256) {
                val idx = base + c
                colormaps[m][c] = if (idx < colormapData.size) {
                    colormapData[idx].toInt() and 0xFF
                } else {
                    c
                }
            }
        }
    }

    inline fun shadeToArgb(paletteIdx: Int, lightMapIdx: Int, colorIdx: Int): Int {
        val pal = palettes[paletteIdx.coerceIn(0, 13)]
        val cmap = colormaps[lightMapIdx.coerceIn(0, 33)]
        return pal[cmap[colorIdx and 0xFF] and 0xFF]
    }
}
