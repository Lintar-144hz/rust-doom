package com.example.doomport.wad

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Manages merged IWAD + PWAD lump directories, composite wall textures, flats, sprites, and audio.
 */
class WadArchive(
    val iwad: WadFile,
    val pwads: List<WadFile> = emptyList()
) {
    private val lumps: List<WadLump>
    private val lumpIndexByName: Map<String, Int>
    val palette: DoomPalette
    val wallTextures: Map<String, WallTexture>
    val flats: Map<String, FlatTexture>
    val sprites: Map<String, DoomPatch>
    val sounds: Map<String, DmxSound>
    val mapNames: List<String>

    init {
        val merged = ArrayList<WadLump>(iwad.lumps.size)
        merged.addAll(iwad.lumps)
        for (pwad in pwads) {
            merged.addAll(pwad.lumps)
        }
        lumps = merged

        val indexMap = HashMap<String, Int>(lumps.size)
        for (i in lumps.indices) {
            indexMap[lumps[i].name] = i
        }
        lumpIndexByName = indexMap

        val playpal = getLumpData("PLAYPAL") ?: ByteArray(14 * 768)
        val colormap = getLumpData("COLORMAP") ?: ByteArray(34 * 256)
        palette = DoomPalette(playpal, colormap)

        wallTextures = loadWallTextures()
        flats = loadFlats()
        sprites = loadSprites()
        sounds = loadSounds()
        mapNames = discoverMapNames()
    }

    fun checkNumForName(name: String): Int {
        return lumpIndexByName[name.uppercase()] ?: -1
    }

    fun getLump(index: Int): WadLump? = lumps.getOrNull(index)

    fun getLumpData(name: String): ByteArray? {
        val idx = checkNumForName(name)
        return if (idx >= 0) lumps[idx].data else null
    }

    fun lumpCount(): Int = lumps.size

    fun findMapStartIndex(mapName: String): Int {
        val upper = mapName.uppercase()
        // Search backwards so PWAD maps override IWAD maps
        for (i in lumps.indices.reversed()) {
            if (lumps[i].name == upper && i + 8 < lumps.size && lumps[i + 1].name == "THINGS") {
                return i
            }
        }
        return -1
    }

    fun getMapLump(mapName: String, lumpName: String): ByteArray? {
        val start = findMapStartIndex(mapName)
        if (start < 0) return null
        val target = lumpName.uppercase()
        val limit = (start + 12).coerceAtMost(lumps.size)
        for (i in (start + 1) until limit) {
            val l = lumps[i]
            if (l.name == target) return l.data
            if (isMapMarker(l.name)) break
        }
        return null
    }

    private fun discoverMapNames(): List<String> {
        val found = LinkedHashSet<String>()
        for (i in 0 until lumps.size - 1) {
            val name = lumps[i].name
            if (isMapMarker(name) && lumps[i + 1].name == "THINGS") {
                found.add(name)
            }
        }
        return found.toList()
    }

    private fun isMapMarker(name: String): Boolean {
        if (name.length == 4 && name[0] == 'E' && name[2] == 'M' &&
            name[1].isDigit() && name[3].isDigit()
        ) return true
        if (name.length == 5 && name.startsWith("MAP") &&
            name[3].isDigit() && name[4].isDigit()
        ) return true
        return false
    }

    private fun loadWallTextures(): Map<String, WallTexture> {
        val pnamesData = getLumpData("PNAMES") ?: return emptyMap()
        if (pnamesData.size < 4) return emptyMap()
        val pBuf = ByteBuffer.wrap(pnamesData).order(ByteOrder.LITTLE_ENDIAN)
        val numPatches = pBuf.getInt(0).coerceAtLeast(0)
        val patchNames = ArrayList<String>(numPatches)
        for (i in 0 until numPatches) {
            val ofs = 4 + i * 8
            if (ofs + 8 <= pnamesData.size) {
                patchNames.add(WadParser.readLumpName(pnamesData, ofs))
            }
        }

        val patchCache = HashMap<String, DoomPatch?>()
        fun resolvePatch(name: String): DoomPatch? {
            return patchCache.getOrPut(name) {
                getLumpData(name)?.let { WadParser.parsePatch(it) }
            }
        }

        val result = HashMap<String, WallTexture>()
        for (texLumpName in listOf("TEXTURE1", "TEXTURE2")) {
            val data = getLumpData(texLumpName) ?: continue
            if (data.size < 4) continue
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val count = buf.getInt(0).coerceAtLeast(0)
            for (t in 0 until count) {
                val ptrOfs = 4 + t * 4
                if (ptrOfs + 4 > data.size) break
                val ofs = buf.getInt(ptrOfs)
                if (ofs < 0 || ofs + 22 > data.size) continue
                val texName = WadParser.readLumpName(data, ofs)
                val width = buf.getShort(ofs + 12).toInt() and 0xFFFF
                val height = buf.getShort(ofs + 14).toInt() and 0xFFFF
                val patchCount = buf.getShort(ofs + 20).toInt() and 0xFFFF
                if (width <= 0 || height <= 0 || width > 2048 || height > 2048) continue

                val pixels = IntArray(width * height) { -1 }
                for (p in 0 until patchCount) {
                    val pOfs = ofs + 22 + p * 10
                    if (pOfs + 10 > data.size) break
                    val originX = buf.getShort(pOfs).toInt()
                    val originY = buf.getShort(pOfs + 2).toInt()
                    val patchIdx = buf.getShort(pOfs + 4).toInt() and 0xFFFF
                    val patchName = patchNames.getOrNull(patchIdx) ?: continue
                    val patch = resolvePatch(patchName) ?: continue
                    for (py in 0 until patch.height) {
                        val destY = originY + py
                        if (destY !in 0 until height) continue
                        for (px in 0 until patch.width) {
                            val destX = originX + px
                            if (destX !in 0 until width) continue
                            val color = patch.pixels[py * patch.width + px]
                            if (color >= 0) {
                                pixels[destY * width + destX] = color
                            }
                        }
                    }
                }
                result[texName] = WallTexture(texName, width, height, pixels)
            }
        }
        return result
    }

    private fun loadFlats(): Map<String, FlatTexture> {
        val result = HashMap<String, FlatTexture>()
        var inFlats = false
        for (lump in lumps) {
            when (lump.name) {
                "F_START", "FF_START" -> inFlats = true
                "F_END", "FF_END" -> inFlats = false
                else -> if (inFlats && lump.data.size == 4096) {
                    result[lump.name] = FlatTexture(lump.name, lump.data)
                }
            }
        }
        return result
    }

    private fun loadSprites(): Map<String, DoomPatch> {
        val result = HashMap<String, DoomPatch>()
        var inSprites = false
        for (lump in lumps) {
            when (lump.name) {
                "S_START", "SS_START" -> inSprites = true
                "S_END", "SS_END" -> inSprites = false
                else -> if (inSprites && lump.data.isNotEmpty()) {
                    WadParser.parsePatch(lump.data)?.let { patch ->
                        result[lump.name] = patch
                    }
                }
            }
        }
        return result
    }

    private fun loadSounds(): Map<String, DmxSound> {
        val result = HashMap<String, DmxSound>()
        for (lump in lumps) {
            if (lump.name.startsWith("DS") && lump.data.size > 8) {
                WadParser.parseDmxSound(lump.name, lump.data)?.let { sound ->
                    result[lump.name] = sound
                }
            }
        }
        return result
    }
}
