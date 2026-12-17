package com.example.doomport.wad

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parses and manages IWAD / PWAD binary files according to id Software WAD spec.
 */
object WadParser {

    fun parse(bytes: ByteArray, sourceName: String = "unknown.wad"): WadFile {
        require(bytes.size >= 12) { "WAD file too small (${bytes.size} bytes)" }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val ident = String(bytes, 0, 4, Charsets.US_ASCII)
        val type = when (ident) {
            "IWAD" -> WadType.IWAD
            "PWAD" -> WadType.PWAD
            else -> throw IllegalArgumentException("Invalid WAD magic header: '$ident'")
        }

        val numLumps = buf.getInt(4)
        val infoTableOfs = buf.getInt(8)
        require(numLumps >= 0) { "Negative lump count: $numLumps" }
        require(infoTableOfs >= 12 && infoTableOfs + numLumps * 16 <= bytes.size) {
            "WAD directory out of bounds (offset=$infoTableOfs, lumps=$numLumps, size=${bytes.size})"
        }

        val lumps = ArrayList<WadLump>(numLumps)
        for (i in 0 until numLumps) {
            val entryOfs = infoTableOfs + i * 16
            val filePos = buf.getInt(entryOfs)
            val size = buf.getInt(entryOfs + 4)
            val name = readLumpName(bytes, entryOfs + 8)
            val data = if (size > 0) {
                require(filePos >= 0 && filePos + size <= bytes.size) {
                    "Lump '$name' out of bounds (pos=$filePos, size=$size, total=${bytes.size})"
                }
                bytes.copyOfRange(filePos, filePos + size)
            } else {
                ByteArray(0)
            }
            lumps.add(WadLump(name = name, offset = filePos, size = size, data = data))
        }

        return WadFile(sourceName = sourceName, type = type, lumps = lumps)
    }

    fun readLumpName(bytes: ByteArray, offset: Int): String {
        val sb = StringBuilder(8)
        for (i in 0 until 8) {
            val b = bytes[offset + i].toInt() and 0xFF
            if (b == 0) break
            sb.append(b.toChar().uppercaseChar())
        }
        return sb.toString()
    }

    /**
     * Decodes DOOM column-post patch_t format into column-major or row-major pixel array.
     * Returned pixels are row-major (y * width + x), -1 for transparent.
     */
    fun parsePatch(data: ByteArray): DoomPatch? {
        if (data.size < 8) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val width = buf.getShort(0).toInt() and 0xFFFF
        val height = buf.getShort(2).toInt() and 0xFFFF
        val leftOffset = buf.getShort(4).toInt()
        val topOffset = buf.getShort(6).toInt()
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096) return null
        if (data.size < 8 + width * 4) return null

        val pixels = IntArray(width * height) { -1 }
        for (x in 0 until width) {
            var ofs = buf.getInt(8 + x * 4)
            if (ofs < 0 || ofs >= data.size) continue
            while (ofs < data.size) {
                val topDelta = data[ofs].toInt() and 0xFF
                if (topDelta == 0xFF) break
                if (ofs + 3 >= data.size) break
                val length = data[ofs + 1].toInt() and 0xFF
                // ofs + 2 is unused padding byte
                var p = ofs + 3
                for (i in 0 until length) {
                    if (p >= data.size) break
                    val y = topDelta + i
                    if (y in 0 until height) {
                        pixels[y * width + x] = data[p].toInt() and 0xFF
                    }
                    p++
                }
                ofs += 4 + length
            }
        }
        return DoomPatch(
            width = width,
            height = height,
            leftOffset = leftOffset,
            topOffset = topOffset,
            pixels = pixels
        )
    }

    /**
     * Parses DMX sound lump (DS*):
     * uint16 format (3), uint16 sampleRate, uint32 sampleCount (incl 32 padding bytes), uint8[] PCM.
     */
    fun parseDmxSound(name: String, data: ByteArray): DmxSound? {
        if (data.size < 8) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val format = buf.getShort(0).toInt() and 0xFFFF
        if (format != 3) return null
        val sampleRate = buf.getShort(2).toInt() and 0xFFFF
        val totalLen = buf.getInt(4)
        if (sampleRate < 4000 || sampleRate > 48000) return null
        val available = (data.size - 8).coerceAtMost(totalLen.coerceAtLeast(0))
        if (available <= 0) return null
        // DMX pads 16 bytes at start and 16 at end if available > 32
        val start = if (available > 32) 8 + 16 else 8
        val end = if (available > 32) 8 + available - 16 else 8 + available
        if (end <= start) return null
        return DmxSound(
            name = name,
            sampleRate = sampleRate,
            samples = data.copyOfRange(start, end)
        )
    }
}
