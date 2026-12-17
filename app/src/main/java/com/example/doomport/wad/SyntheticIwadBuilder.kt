package com.example.doomport.wad

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Builds a complete, spec-compliant binary IWAD ("FREEDOOM DEMO") in memory so the app
 * is immediately playable out of the box without bundling copyrighted commercial assets.
 * Every lump is parsed through the exact same WadParser/WadArchive pipeline as external WADs.
 */
object SyntheticIwadBuilder {

    fun buildDemoIwadBytes(): ByteArray {
        val lumps = ArrayList<Pair<String, ByteArray>>()

        // 1. PLAYPAL (14 palettes x 768 bytes) & COLORMAP (34 x 256 bytes)
        val paletteRgb = buildMasterPaletteRgb()
        lumps.add("PLAYPAL" to buildPlaypal(paletteRgb))
        lumps.add("COLORMAP" to buildColormap(paletteRgb))

        // 2. Patch graphics for walls & textures
        val wallPatchSpecs = listOf(
            "WALL01" to ::drawTechWallPatch,
            "WALL02" to ::drawStoneBrickPatch,
            "WALL03" to ::drawMetalPanelPatch,
            "DOOR01" to ::drawDoorPatch,
            "DOORB1" to { drawKeyDoorPatch(0xC0) }, // blue trim
            "DOORR1" to { drawKeyDoorPatch(0xA0) }, // red trim
            "DOORY1" to { drawKeyDoorPatch(0xE0) }, // yellow trim
            "SW1P" to { drawSwitchPatch(false) },
            "SW2P" to { drawSwitchPatch(true) },
            "EXITP" to ::drawExitSignPatch,
            "SKY1P" to ::drawSkyPatch
        )

        for ((pName, generator) in wallPatchSpecs) {
            lumps.add(pName to generator())
        }

        // PNAMES & TEXTURE1
        val patchNames = wallPatchSpecs.map { it.first }
        lumps.add("PNAMES" to buildPnames(patchNames))
        val textureDefs = listOf(
            Triple("STARTAN3", 64, 128) to 0,
            Triple("TEKWALL1", 64, 128) to 2,
            Triple("STONE2", 64, 128) to 1,
            Triple("BIGDOOR2", 64, 128) to 3,
            Triple("DOOR2_1", 64, 128) to 3,
            Triple("DOORBLU", 64, 128) to 4,
            Triple("DOORRED", 64, 128) to 5,
            Triple("DOORYEL", 64, 128) to 6,
            Triple("SW1COMP", 64, 128) to 7,
            Triple("SW2COMP", 64, 128) to 8,
            Triple("EXITSIGN", 64, 128) to 9,
            Triple("SKY1", 128, 128) to 10
        )
        lumps.add("TEXTURE1" to buildTexture1(textureDefs))

        // 3. Flats (F_START .. F_END)
        lumps.add("F_START" to ByteArray(0))
        lumps.add("FLOOR0_1" to drawTileFlat(0x52, 0x58, 0x4E))
        lumps.add("FLOOR4_8" to drawHexMetalFlat(0x5C, 0x62))
        lumps.add("CEIL3_5" to drawGridCeilingFlat(0x58, 0x64))
        lumps.add("FLAT14" to drawAccentFlat(0xB8, 0xC2))
        lumps.add("NUKAGE1" to drawNukageFlat())
        lumps.add("F_SKY1" to ByteArray(4096) { 0xC8.toByte() })
        lumps.add("GATE1" to drawTeleporterFlat())
        lumps.add("F_END" to ByteArray(0))

        // 4. Sprites (S_START .. S_END)
        lumps.add("S_START" to ByteArray(0))
        // Weapons HUD
        lumps.add("PUNGA0" to drawFistSprite(false))
        lumps.add("PUNGB0" to drawFistSprite(true))
        lumps.add("PISGA0" to drawPistolSprite(false))
        lumps.add("PISFA0" to drawPistolSprite(true))
        lumps.add("SHTGA0" to drawShotgunSprite(false))
        lumps.add("SHTFA0" to drawShotgunSprite(true))
        lumps.add("CHGGA0" to drawChaingunSprite(false))
        lumps.add("CHGFA0" to drawChaingunSprite(true))
        lumps.add("MISGA0" to drawLauncherSprite(false))
        lumps.add("MISFA0" to drawLauncherSprite(true))
        lumps.add("PLSGA0" to drawPlasmaSprite(false))
        lumps.add("PLSFA0" to drawPlasmaSprite(true))
        lumps.add("BFGGA0" to drawBfgSprite())
        lumps.add("SAWGA0" to drawChainsawSprite())

        // Monsters
        lumps.add("POSSA0" to drawHumanoidSprite(0x70, 0x38, 0xA8, false)) // Zombieman
        lumps.add("POSSD0" to drawCorpseSprite(0x70, 0xA8))
        lumps.add("SPOSA0" to drawHumanoidSprite(0x28, 0xA0, 0xAA, false)) // Shotgunner
        lumps.add("SPOSD0" to drawCorpseSprite(0x28, 0xAA))
        lumps.add("TROOA0" to drawImpSprite(false)) // Imp
        lumps.add("TROOD0" to drawCorpseSprite(0x88, 0xA6))
        lumps.add("SARGA0" to drawDemonSprite()) // Pinky Demon
        lumps.add("SARGD0" to drawCorpseSprite(0xA4, 0xA8))
        lumps.add("HEADA0" to drawCacoSprite()) // Cacodemon
        lumps.add("HEADD0" to drawCorpseSprite(0xA2, 0xC0))

        // Props, Projectiles & Pickups
        lumps.add("BAR1A0" to drawBarrelSprite())
        lumps.add("MISLA0" to drawRocketSprite())
        lumps.add("BAL1A0" to drawFireballSprite(0xE4, 0xA4))
        lumps.add("PLSSA0" to drawFireballSprite(0xC2, 0xC8))
        lumps.add("PUFFA0" to drawPuffSprite())
        lumps.add("STIMA0" to drawMedkitSprite(false))
        lumps.add("MEDIA0" to drawMedkitSprite(true))
        lumps.add("ARM1A0" to drawArmorSprite(0x72))
        lumps.add("ARM2A0" to drawArmorSprite(0xC2))
        lumps.add("CLIPA0" to drawAmmoSprite(0xE4))
        lumps.add("SHELA0" to drawAmmoSprite(0xA6))
        lumps.add("ROCKA0" to drawAmmoSprite(0x84))
        lumps.add("CELLA0" to drawAmmoSprite(0xC2))
        lumps.add("BKEYA0" to drawKeySprite(0xC2))
        lumps.add("YKEYA0" to drawKeySprite(0xE4))
        lumps.add("RKEYA0" to drawKeySprite(0xA4))
        lumps.add("SHOTA0" to drawWeaponPickupSprite(0x5C))
        lumps.add("MGUNA0" to drawWeaponPickupSprite(0xEC))
        lumps.add("LAUNA0" to drawWeaponPickupSprite(0x74))
        lumps.add("PLASA0" to drawWeaponPickupSprite(0xC2))
        lumps.add("S_END" to ByteArray(0))

        // 5. DMX PCM Sound Lumps
        lumps.add("DSPISTOL" to synthDmxBurst(freq = 280.0, decay = 14.0, noise = 0.7f, ms = 160))
        lumps.add("DSSHOTGN" to synthDmxBurst(freq = 150.0, decay = 9.0, noise = 0.9f, ms = 280))
        lumps.add("DSPUNCH" to synthDmxBurst(freq = 110.0, decay = 18.0, noise = 0.5f, ms = 110))
        lumps.add("DSDOROPN" to synthDmxSweep(f0 = 140.0, f1 = 260.0, ms = 320))
        lumps.add("DSDORCLS" to synthDmxSweep(f0 = 240.0, f1 = 110.0, ms = 320))
        lumps.add("DSITEMUP" to synthDmxSweep(f0 = 520.0, f1 = 880.0, ms = 120))
        lumps.add("DSWPNUP" to synthDmxSweep(f0 = 330.0, f1 = 660.0, ms = 200))
        lumps.add("DSPLPAIN" to synthDmxBurst(freq = 190.0, decay = 10.0, noise = 0.4f, ms = 200))
        lumps.add("DSPLDETH" to synthDmxSweep(f0 = 260.0, f1 = 75.0, ms = 420))
        lumps.add("DSBGSIT1" to synthDmxSweep(f0 = 180.0, f1 = 310.0, ms = 220))
        lumps.add("DSPOPAIN" to synthDmxBurst(freq = 220.0, decay = 12.0, noise = 0.3f, ms = 150))
        lumps.add("DSPODTH1" to synthDmxSweep(f0 = 210.0, f1 = 80.0, ms = 300))
        lumps.add("DSFIRSHT" to synthDmxSweep(f0 = 600.0, f1 = 220.0, ms = 180))
        lumps.add("DSRLAUNC" to synthDmxBurst(freq = 130.0, decay = 7.0, noise = 0.85f, ms = 300))
        lumps.add("DSBAREXP" to synthDmxBurst(freq = 75.0, decay = 5.0, noise = 0.95f, ms = 450))
        lumps.add("DSSWTCHN" to synthDmxSweep(f0 = 440.0, f1 = 580.0, ms = 90))
        lumps.add("DSNOWAY" to synthDmxBurst(freq = 160.0, decay = 15.0, noise = 0.25f, ms = 130))
        lumps.add("DSBGACT" to synthDmxSweep(f0 = 150.0, f1 = 210.0, ms = 170))

        // 6. Maps: E1M1, E1M2, E1M3
        addCompiledMap(lumps, "E1M1", buildE1M1())
        addCompiledMap(lumps, "E1M2", buildE1M2())
        addCompiledMap(lumps, "E1M3", buildE1M3())

        return serializeIwad(lumps)
    }

    private fun addCompiledMap(
        lumps: MutableList<Pair<String, ByteArray>>,
        mapName: String,
        m: BspBuilder.CompiledMapLumps
    ) {
        lumps.add(mapName to ByteArray(0))
        lumps.add("THINGS" to m.things)
        lumps.add("LINEDEFS" to m.linedefs)
        lumps.add("SIDEDEFS" to m.sidedefs)
        lumps.add("VERTEXES" to m.vertexes)
        lumps.add("SEGS" to m.segs)
        lumps.add("SSECTORS" to m.ssectors)
        lumps.add("NODES" to m.nodes)
        lumps.add("SECTORS" to m.sectors)
        lumps.add("REJECT" to m.reject)
        lumps.add("BLOCKMAP" to m.blockmap)
    }

    private fun serializeIwad(lumps: List<Pair<String, ByteArray>>): ByteArray {
        var offset = 12
        val body = ByteArrayOutputStream()
        val entries = ArrayList<Triple<Int, Int, String>>(lumps.size)
        for ((name, data) in lumps) {
            entries.add(Triple(offset, data.size, name))
            body.write(data)
            offset += data.size
        }
        val dirOffset = offset
        val totalSize = 12 + body.size() + entries.size * 16
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put("IWAD".toByteArray(Charsets.US_ASCII))
        out.putInt(entries.size)
        out.putInt(dirOffset)
        out.put(body.toByteArray())
        for ((pos, size, name) in entries) {
            out.putInt(pos)
            out.putInt(size)
            val nameBytes = name.uppercase().toByteArray(Charsets.US_ASCII)
            for (i in 0 until 8) {
                out.put(if (i < nameBytes.size) nameBytes[i] else 0)
            }
        }
        return out.array()
    }

    // --- Palette & Colormap ---
    // Index ranges:
    // 0x00..0x4F: cool grayscale / slate
    // 0x50..0x6F: industrial steel / gunmetal
    // 0x70..0x8F: olive / tan / brown
    // 0x90..0x9F: toxic green / nukage
    // 0xA0..0xBF: crimson / blood / red
    // 0xC0..0xDF: cobalt / plasma blue
    // 0xE0..0xFF: amber / gold / fire
    private fun buildMasterPaletteRgb(): ByteArray {
        val rgb = ByteArray(256 * 3)
        for (i in 0 until 256) {
            val (r, g, b) = when {
                i == 0 -> Triple(8, 8, 10)
                i < 0x50 -> {
                    val v = (i * 255) / 0x4F
                    Triple(v, v, (v * 1.03f).toInt().coerceAtMost(255))
                }
                i < 0x70 -> {
                    val t = (i - 0x50) / 31f
                    val base = (40 + t * 185).toInt()
                    Triple(base, (base * 0.98f).toInt(), (base * 1.05f).toInt().coerceAtMost(255))
                }
                i < 0x90 -> {
                    val t = (i - 0x70) / 31f
                    Triple((45 + t * 165).toInt(), (35 + t * 135).toInt(), (20 + t * 80).toInt())
                }
                i < 0xA0 -> {
                    val t = (i - 0x90) / 15f
                    Triple((18 + t * 90).toInt(), (55 + t * 195).toInt(), (16 + t * 55).toInt())
                }
                i < 0xC0 -> {
                    val t = (i - 0xA0) / 31f
                    Triple((50 + t * 205).toInt(), (12 + t * 65).toInt(), (12 + t * 50).toInt())
                }
                i < 0xE0 -> {
                    val t = (i - 0xC0) / 31f
                    Triple((16 + t * 90).toInt(), (40 + t * 155).toInt(), (75 + t * 180).toInt())
                }
                else -> {
                    val t = (i - 0xE0) / 31f
                    Triple((80 + t * 175).toInt(), (55 + t * 175).toInt(), (12 + t * 85).toInt())
                }
            }
            rgb[i * 3] = r.coerceIn(0, 255).toByte()
            rgb[i * 3 + 1] = g.coerceIn(0, 255).toByte()
            rgb[i * 3 + 2] = b.coerceIn(0, 255).toByte()
        }
        return rgb
    }

    private fun buildPlaypal(baseRgb: ByteArray): ByteArray {
        val out = ByteArray(14 * 768)
        for (p in 0 until 14) {
            for (c in 0 until 256) {
                var r = baseRgb[c * 3].toInt() and 0xFF
                var g = baseRgb[c * 3 + 1].toInt() and 0xFF
                var b = baseRgb[c * 3 + 2].toInt() and 0xFF
                when {
                    p in 1..8 -> {
                        val amt = p / 9.0
                        r = (r + (255 - r) * amt).toInt()
                        g = (g * (1.0 - amt * 0.7)).toInt()
                        b = (b * (1.0 - amt * 0.7)).toInt()
                    }
                    p in 9..12 -> {
                        val amt = (p - 8) / 6.0
                        r = (r + (255 - r) * amt).toInt()
                        g = (g + (215 - g) * amt).toInt()
                        b = (b * (1.0 - amt * 0.4)).toInt()
                    }
                    p == 13 -> {
                        g = (g + (220 - g) * 0.35).toInt()
                    }
                }
                val idx = p * 768 + c * 3
                out[idx] = r.coerceIn(0, 255).toByte()
                out[idx + 1] = g.coerceIn(0, 255).toByte()
                out[idx + 2] = b.coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun buildColormap(baseRgb: ByteArray): ByteArray {
        val out = ByteArray(34 * 256)
        for (m in 0 until 34) {
            val scale = if (m < 32) (31 - m) / 31.0 else 1.0
            for (c in 0 until 256) {
                val r = baseRgb[c * 3].toInt() and 0xFF
                val g = baseRgb[c * 3 + 1].toInt() and 0xFF
                val b = baseRgb[c * 3 + 2].toInt() and 0xFF
                val tr: Int
                val tg: Int
                val tb: Int
                if (m == 32) {
                    val inv = 255 - ((r * 30 + g * 59 + b * 11) / 100)
                    tr = inv; tg = inv; tb = inv
                } else {
                    tr = (r * scale).toInt()
                    tg = (g * scale).toInt()
                    tb = (b * scale).toInt()
                }
                out[m * 256 + c] = nearestColor(baseRgb, tr, tg, tb).toByte()
            }
        }
        return out
    }

    private fun nearestColor(rgb: ByteArray, tr: Int, tg: Int, tb: Int): Int {
        var best = 0
        var bestDist = Int.MAX_VALUE
        for (i in 0 until 256) {
            val r = rgb[i * 3].toInt() and 0xFF
            val g = rgb[i * 3 + 1].toInt() and 0xFF
            val b = rgb[i * 3 + 2].toInt() and 0xFF
            val dr = r - tr
            val dg = g - tg
            val db = b - tb
            val d = dr * dr + dg * dg + db * db
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    // --- Patch Encoding ---
    private fun encodePatch(
        width: Int,
        height: Int,
        leftOffset: Int = width / 2,
        topOffset: Int = height,
        pixelAt: (x: Int, y: Int) -> Int
    ): ByteArray {
        val headerSize = 8 + width * 4
        val postData = ByteArrayOutputStream()
        val colOffsets = IntArray(width)

        for (x in 0 until width) {
            colOffsets[x] = headerSize + postData.size()
            var y = 0
            while (y < height) {
                while (y < height && pixelAt(x, y) < 0) y++
                if (y >= height) break
                val startY = y
                val run = ArrayList<Int>()
                while (y < height && pixelAt(x, y) >= 0 && run.size < 128) {
                    run.add(pixelAt(x, y))
                    y++
                }
                postData.write(startY and 0xFF)
                postData.write(run.size and 0xFF)
                postData.write(0) // dummy
                for (p in run) postData.write(p and 0xFF)
                postData.write(0) // dummy
            }
            postData.write(0xFF)
        }

        val out = ByteBuffer.allocate(headerSize + postData.size()).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(width.toShort())
        out.putShort(height.toShort())
        out.putShort(leftOffset.toShort())
        out.putShort(topOffset.toShort())
        for (o in colOffsets) out.putInt(o)
        out.put(postData.toByteArray())
        return out.array()
    }

    private fun drawTechWallPatch(): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val border = x == 0 || x == 63 || y % 64 == 0 || y % 64 == 63
        val rivet = (x == 5 || x == 58) && (y % 32 == 6 || y % 32 == 26)
        val stripe = y in 60..67 && (x / 8) % 2 == 0
        when {
            rivet -> 0xE8
            stripe -> 0xE4
            border -> 0x54
            x in 10..53 && y % 64 in 10..53 -> if ((x + y) % 16 == 0) 0x76 else 0x7A
            else -> 0x74
        }
    }

    private fun drawStoneBrickPatch(): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val row = y / 16
        val ox = (x + (row % 2) * 16) % 32
        val mortar = y % 16 == 0 || ox == 0
        val noise = ((x * 13 + y * 29) xor (x * y)) and 3
        if (mortar) 0x52 else 0x58 + noise * 2
    }

    private fun drawMetalPanelPatch(): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val trim = x < 3 || x > 60 || y < 3 || y > 124
        val lightBar = x in 28..35 && y in 16..111
        when {
            lightBar -> if (y % 12 < 2) 0xC2 else 0xD2
            trim -> 0x54
            else -> 0x5E + ((x xor y) and 3)
        }
    }

    private fun drawDoorPatch(): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val seam = x == 31 || x == 32 || x < 4 || x > 59
        val hazard = y in 114..125 && ((x + y) / 8) % 2 == 0
        val panel = x in 10..26 || x in 37..53
        when {
            hazard -> 0xEA
            seam -> 0x52
            panel && y in 16..104 -> 0x62
            else -> 0x5A
        }
    }

    private fun drawKeyDoorPatch(accentBase: Int): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val trim = x in 4..8 || x in 55..59
        val centerLock = x in 24..39 && y in 52..76
        when {
            centerLock -> accentBase + 14
            trim -> accentBase + 10
            x == 31 || x == 32 -> 0x50
            else -> 0x5C
        }
    }

    private fun drawSwitchPatch(active: Boolean): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val box = x in 18..45 && y in 46..82
        val led = x in 24..39 && y in 54..72
        when {
            led -> if (active) 0x9A else 0xB2
            box -> 0x54
            else -> 0x60
        }
    }

    private fun drawExitSignPatch(): ByteArray = encodePatch(64, 128, 0, 0) { x, y ->
        val plate = x in 12..51 && y in 46..74
        val glow = x in 18..45 && y in 54..66
        when {
            glow -> 0xB6
            plate -> 0x52
            else -> 0x5E
        }
    }

    private fun drawSkyPatch(): ByteArray = encodePatch(128, 128, 0, 0) { x, y ->
        val mountain = 95 + (sin(x * 0.08) * 14).toInt() + (sin(x * 0.21) * 7).toInt()
        when {
            y > mountain -> 0x72 + ((x + y) and 3)
            y < 35 -> 0xA2 + (y / 8)
            else -> 0xA6 + ((128 - y) / 6).coerceIn(0, 12)
        }
    }

    private fun buildPnames(names: List<String>): ByteArray {
        val buf = ByteBuffer.allocate(4 + names.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(names.size)
        for (n in names) {
            val b = n.uppercase().toByteArray(Charsets.US_ASCII)
            for (i in 0 until 8) buf.put(if (i < b.size) b[i] else 0)
        }
        return buf.array()
    }

    private fun buildTexture1(defs: List<Pair<Triple<String, Int, Int>, Int>>): ByteArray {
        val count = defs.size
        val headerSize = 4 + count * 4
        val entrySize = 22 + 10
        val buf = ByteBuffer.allocate(headerSize + count * entrySize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(count)
        for (i in 0 until count) {
            buf.putInt(headerSize + i * entrySize)
        }
        for ((meta, patchIdx) in defs) {
            val (name, w, h) = meta
            val nb = name.uppercase().toByteArray(Charsets.US_ASCII)
            for (i in 0 until 8) buf.put(if (i < nb.size) nb[i] else 0)
            buf.putInt(0) // masked
            buf.putShort(w.toShort())
            buf.putShort(h.toShort())
            buf.putInt(0) // coldir
            buf.putShort(1) // patchcount
            buf.putShort(0) // originx
            buf.putShort(0) // originy
            buf.putShort(patchIdx.toShort())
            buf.putShort(1) // stepdir
            buf.putShort(0) // colormap
        }
        return buf.array()
    }

    // --- 64x64 Flats ---
    private fun drawTileFlat(c1: Int, c2: Int, grout: Int): ByteArray = ByteArray(4096) { idx ->
        val x = idx and 63
        val y = idx shr 6
        val v = if (x % 32 == 0 || y % 32 == 0) grout else if (((x / 32) + (y / 32)) % 2 == 0) c1 else c2
        v.toByte()
    }

    private fun drawHexMetalFlat(c1: Int, c2: Int): ByteArray = ByteArray(4096) { idx ->
        val x = idx and 63
        val y = idx shr 6
        val border = x % 16 == 0 || y % 16 == 0
        (if (border) c1 - 6 else c2 + ((x + y) and 1)).toByte()
    }

    private fun drawGridCeilingFlat(c1: Int, c2: Int): ByteArray = ByteArray(4096) { idx ->
        val x = idx and 63
        val y = idx shr 6
        val light = x in 24..39 && y in 24..39
        (if (light) 0xEB else if (x % 16 == 0 || y % 16 == 0) c1 else c2).toByte()
    }

    private fun drawAccentFlat(c1: Int, c2: Int): ByteArray = ByteArray(4096) { idx ->
        val x = idx and 63
        val y = idx shr 6
        (if ((x / 8 + y / 8) % 2 == 0) c1 else c2).toByte()
    }

    private fun drawNukageFlat(): ByteArray = ByteArray(4096) { idx ->
        val x = idx and 63
        val y = idx shr 6
        val wave = ((sin(x * 0.35) + sin(y * 0.35)) * 3).toInt()
        (0x96 + wave.coerceIn(-4, 6)).toByte()
    }

    private fun drawTeleporterFlat(): ByteArray = ByteArray(4096) { idx ->
        val x = (idx and 63) - 32
        val y = (idx shr 6) - 32
        val r = hypot(x.toDouble(), y.toDouble())
        (if (r < 24 && r.toInt() % 6 < 3) 0xB8 else 0x56).toByte()
    }

    // --- Sprites ---
    private fun drawFistSprite(punch: Boolean): ByteArray = encodePatch(64, 48, 32, 48) { x, y ->
        val dx = abs(x - 32)
        val dy = y - (if (punch) 10 else 20)
        when {
            dx < 14 && dy in 0..16 -> if (dy < 4) 0x88 else 0x82
            dx < 11 && dy in 17..28 -> 0x7A
            else -> -1
        }
    }

    private fun drawPistolSprite(flash: Boolean): ByteArray = encodePatch(48, 64, 24, 64) { x, y ->
        val inFlash = flash && y in 4..18 && abs(x - 24) < (19 - y)
        val inBarrel = x in 20..28 && y in 20..42
        val inGrip = x in 18..30 && y in 43..63
        when {
            inFlash -> if (y in 9..15 && abs(x - 24) < 5) 0xFC else 0xEA
            inBarrel -> if (x in 22..26) 0x62 else 0x58
            inGrip -> 0x74
            else -> -1
        }
    }

    private fun drawShotgunSprite(flash: Boolean): ByteArray = encodePatch(64, 64, 32, 64) { x, y ->
        val inFlash = flash && y in 2..20 && abs(x - 32) < (22 - y)
        val inBarrel = x in 27..36 && y in 18..48
        val inStock = x in 24..40 && y in 49..63
        when {
            inFlash -> 0xEE
            inBarrel -> if (x in 30..33) 0x64 else 0x56
            inStock -> 0x78
            else -> -1
        }
    }

    private fun drawChaingunSprite(flash: Boolean): ByteArray = encodePatch(64, 64, 32, 64) { x, y ->
        val inFlash = flash && y in 2..18 && abs(x - 32) < 12
        val barrels = (x in 23..26 || x in 30..33 || x in 37..40) && y in 20..45
        val housing = x in 20..43 && y in 46..63
        when {
            inFlash -> 0xF0
            barrels -> 0x64
            housing -> 0x56
            else -> -1
        }
    }

    private fun drawLauncherSprite(flash: Boolean): ByteArray = encodePatch(64, 64, 32, 64) { x, y ->
        val inFlash = flash && y in 2..18 && abs(x - 32) < 10
        val tube = x in 24..39 && y in 22..63
        when {
            inFlash -> 0xF4
            tube -> if (y in 22..26) 0xAE else 0x78
            else -> -1
        }
    }

    private fun drawPlasmaSprite(flash: Boolean): ByteArray = encodePatch(64, 64, 32, 64) { x, y ->
        val inFlash = flash && y in 4..20 && abs(x - 32) < 10
        val coil = x in 26..37 && y in 22..44
        val body = x in 22..41 && y in 45..63
        when {
            inFlash -> 0xD8
            coil -> if (y % 4 == 0) 0xD4 else 0xC4
            body -> 0x5A
            else -> -1
        }
    }

    private fun drawBfgSprite(): ByteArray = encodePatch(72, 64, 36, 64) { x, y ->
        val core = x in 28..43 && y in 24..42
        val body = x in 18..53 && y in 36..63
        when {
            core -> 0x9C
            body -> 0x58
            else -> -1
        }
    }

    private fun drawChainsawSprite(): ByteArray = encodePatch(64, 64, 32, 64) { x, y ->
        val blade = x in 27..36 && y in 8..44
        val motor = x in 20..43 && y in 45..63
        when {
            blade -> if ((y % 4) == 0 && (x == 27 || x == 36)) 0x6A else 0x5E
            motor -> 0xAC
            else -> -1
        }
    }

    private fun drawHumanoidSprite(suit: Int, helmet: Int, visor: Int, dead: Boolean): ByteArray {
        return encodePatch(40, 56, 20, 56) { x, y ->
            val dx = abs(x - 20)
            when {
                y in 4..14 && dx < 6 -> if (y in 8..10 && dx < 4) visor else helmet
                y in 15..34 && dx < 10 -> if (x in 25..31 && y in 20..24) 0x58 else suit
                y in 35..55 && dx in 2..8 -> suit - 4
                else -> -1
            }
        }
    }

    private fun drawImpSprite(attacking: Boolean): ByteArray = encodePatch(44, 56, 22, 56) { x, y ->
        val dx = abs(x - 22)
        when {
            y in 2..6 && dx in 4..7 -> 0xEC // horns
            y in 6..15 && dx < 6 -> if (y in 9..11 && dx in 2..3) 0xE8 else 0x7A
            y in 16..34 && dx < (if (attacking) 14 else 11) -> 0x7C
            y in 35..55 && dx in 2..8 -> 0x76
            else -> -1
        }
    }

    private fun drawDemonSprite(): ByteArray = encodePatch(56, 56, 28, 56) { x, y ->
        val dx = abs(x - 28)
        when {
            y in 6..20 && dx < 12 -> if (y in 10..13 && dx in 3..6) 0xEE else 0xB4
            y in 21..38 && dx < 16 -> 0xAE
            y in 39..55 && dx in 4..13 -> 0xA8
            else -> -1
        }
    }

    private fun drawCacoSprite(): ByteArray = encodePatch(56, 56, 28, 56) { x, y ->
        val r = hypot((x - 28).toDouble(), (y - 26).toDouble())
        when {
            r < 22 -> {
                if (abs(x - 28) < 4 && y in 16..21) 0x9C // single green eye
                else if (y in 28..36 && abs(x - 28) < 12) 0xCE // mouth
                else 0xB0
            }
            else -> -1
        }
    }

    private fun drawCorpseSprite(body: Int, blood: Int): ByteArray = encodePatch(48, 20, 24, 20) { x, y ->
        val dx = abs(x - 24)
        when {
            y in 10..18 && dx < 18 -> if ((x + y) % 5 == 0) blood else body
            else -> -1
        }
    }

    private fun drawBarrelSprite(): ByteArray = encodePatch(28, 42, 14, 42) { x, y ->
        val dx = abs(x - 14)
        when {
            dx <= 10 && y in 4..40 -> if (y in 6..11) 0x9A else if (y == 14 || y == 30) 0x54 else 0x5E
            else -> -1
        }
    }

    private fun drawRocketSprite(): ByteArray = encodePatch(16, 16, 8, 12) { x, y ->
        val r = hypot((x - 8).toDouble(), (y - 8).toDouble())
        if (r < 6) 0xEC else -1
    }

    private fun drawFireballSprite(core: Int, edge: Int): ByteArray = encodePatch(20, 20, 10, 14) { x, y ->
        val r = hypot((x - 10).toDouble(), (y - 10).toDouble())
        when {
            r < 4 -> core
            r < 8 -> edge
            else -> -1
        }
    }

    private fun drawPuffSprite(): ByteArray = encodePatch(12, 12, 6, 8) { x, y ->
        val r = hypot((x - 6).toDouble(), (y - 6).toDouble())
        if (r < 5) 0x48 else -1
    }

    private fun drawMedkitSprite(big: Boolean): ByteArray {
        val w = if (big) 28 else 20
        val h = if (big) 20 else 16
        return encodePatch(w, h, w / 2, h) { x, y ->
            val cx = w / 2
            val cy = h / 2
            val cross = (abs(x - cx) <= 1 && abs(y - cy) <= 4) || (abs(y - cy) <= 1 && abs(x - cx) <= 4)
            when {
                cross -> 0xB4
                x in 1 until w - 1 && y in 1 until h - 1 -> 0x48
                else -> 0x52
            }
        }
    }

    private fun drawArmorSprite(color: Int): ByteArray = encodePatch(28, 24, 14, 24) { x, y ->
        val dx = abs(x - 14)
        if (y in 4..22 && dx < 11 && !(y < 8 && dx < 4)) color else -1
    }

    private fun drawAmmoSprite(color: Int): ByteArray = encodePatch(20, 14, 10, 14) { x, y ->
        if (x in 2..17 && y in 2..12) {
            if (y < 5) color else 0x78
        } else -1
    }

    private fun drawKeySprite(color: Int): ByteArray = encodePatch(16, 20, 8, 20) { x, y ->
        val bow = y in 2..8 && x in 4..11
        val shaft = y in 9..17 && x in 7..8
        val teeth = y in 14..17 && x in 9..11
        if (bow || shaft || teeth) color else -1
    }

    private fun drawWeaponPickupSprite(color: Int): ByteArray = encodePatch(36, 16, 18, 16) { x, y ->
        val barrel = y in 5..8 && x in 4..32
        val stock = y in 9..13 && x in 4..16
        if (barrel || stock) color else -1
    }

    // --- DMX Audio Synthesizers ---
    private fun wrapDmx(sampleRate: Int, pcm: ByteArray): ByteArray {
        val total = pcm.size + 32
        val buf = ByteBuffer.allocate(8 + total).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(3)
        buf.putShort(sampleRate.toShort())
        buf.putInt(total)
        for (i in 0 until 16) buf.put(0x80.toByte())
        buf.put(pcm)
        for (i in 0 until 16) buf.put(0x80.toByte())
        return buf.array()
    }

    private fun synthDmxBurst(freq: Double, decay: Double, noise: Float, ms: Int): ByteArray {
        val rate = 11025
        val count = (rate * ms) / 1000
        val pcm = ByteArray(count)
        var seed = 0x1234567
        for (i in 0 until count) {
            val t = i.toDouble() / rate
            val env = exp(-decay * t)
            seed = seed * 1664525 + 1013904223
            val rnd = ((seed ushr 16) and 0xFFFF) / 32768.0 - 1.0
            val tone = sin(2.0 * PI * freq * t)
            val s = ((tone * (1.0 - noise) + rnd * noise) * env * 115.0 + 128.0).toInt().coerceIn(0, 255)
            pcm[i] = s.toByte()
        }
        return wrapDmx(rate, pcm)
    }

    private fun synthDmxSweep(f0: Double, f1: Double, ms: Int): ByteArray {
        val rate = 11025
        val count = (rate * ms) / 1000
        val pcm = ByteArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val frac = i.toDouble() / count
            val f = f0 + (f1 - f0) * frac
            phase += 2.0 * PI * f / rate
            val env = sin(PI * frac)
            val s = (sin(phase) * env * 110.0 + 128.0).toInt().coerceIn(0, 255)
            pcm[i] = s.toByte()
        }
        return wrapDmx(rate, pcm)
    }

    // --- Playable Maps ---
    private fun addRectRoom(
        verts: MutableList<BspBuilder.InputVertex>,
        sides: MutableList<BspBuilder.InputSideDef>,
        lines: MutableList<BspBuilder.InputLineDef>,
        x0: Int, y0: Int, x1: Int, y1: Int,
        sectorIdx: Int,
        wallTex: String = "STARTAN3",
        skipNorth: Boolean = false,
        skipSouth: Boolean = false,
        skipEast: Boolean = false,
        skipWest: Boolean = false
    ) {
        val vBL = verts.size; verts.add(BspBuilder.InputVertex(x0, y0))
        val vTL = verts.size; verts.add(BspBuilder.InputVertex(x0, y1))
        val vTR = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
        val vBR = verts.size; verts.add(BspBuilder.InputVertex(x1, y0))

        fun addWall(a: Int, b: Int) {
            val s = sides.size
            sides.add(BspBuilder.InputSideDef(midTexture = wallTex, sectorIndex = sectorIdx))
            lines.add(BspBuilder.InputLineDef(a, b, flags = 1, rightSide = s, leftSide = -1))
        }
        if (!skipWest) addWall(vBL, vTL)
        if (!skipNorth) addWall(vTL, vTR)
        if (!skipEast) addWall(vTR, vBR)
        if (!skipSouth) addWall(vBR, vBL)
    }

    private fun buildE1M1(): BspBuilder.CompiledMapLumps {
        val verts = mutableListOf<BspBuilder.InputVertex>()
        val sectors = mutableListOf<BspBuilder.InputSector>()
        val sides = mutableListOf<BspBuilder.InputSideDef>()
        val lines = mutableListOf<BspBuilder.InputLineDef>()
        val things = mutableListOf<BspBuilder.InputThing>()

        // Sector 0: Starting Hangar Bay (x: 0..384, y: 0..384)
        sectors.add(BspBuilder.InputSector(0, 128, "FLOOR4_8", "CEIL3_5", 192))
        // Sector 1: North Doorway (x: 144..240, y: 384..432) -> Manual Door (floor=0, ceil=0)
        sectors.add(BspBuilder.InputSector(0, 0, "FLOOR0_1", "CEIL3_5", 160))
        // Sector 2: Central Tech Hub (x: 0..512, y: 432..832)
        sectors.add(BspBuilder.InputSector(0, 144, "FLOOR0_1", "F_SKY1", 208))
        // Sector 3: East Blue-Key Wing (x: 512..832, y: 496..768)
        sectors.add(BspBuilder.InputSector(16, 128, "FLAT14", "CEIL3_5", 176))
        // Sector 4: Blue Locked Door (x: 192..288, y: 832..880)
        sectors.add(BspBuilder.InputSector(0, 0, "FLOOR0_1", "CEIL3_5", 160))
        // Sector 5: Exit Citadel (x: 64..416, y: 880..1184)
        sectors.add(BspBuilder.InputSector(0, 128, "NUKAGE1", "CEIL3_5", 192))

        // Helper for two-sided portal between sectors
        fun portal(
            x1: Int, y1: Int, x2: Int, y2: Int,
            frontSec: Int, backSec: Int,
            topTex: String = "-", botTex: String = "-",
            special: Int = 0, tag: Int = 0, flags: Int = 4
        ) {
            val va = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
            val vb = verts.size; verts.add(BspBuilder.InputVertex(x2, y2))
            val sf = sides.size
            sides.add(BspBuilder.InputSideDef(topTexture = topTex, bottomTexture = botTex, sectorIndex = frontSec))
            val sb = sides.size
            sides.add(BspBuilder.InputSideDef(topTexture = topTex, bottomTexture = botTex, sectorIndex = backSec))
            lines.add(BspBuilder.InputLineDef(va, vb, flags = flags, special = special, tag = tag, rightSide = sf, leftSide = sb))
        }

        // Sector 0 walls (0..384, 0..384) with North gap 144..240
        fun wall(x1: Int, y1: Int, x2: Int, y2: Int, sec: Int, tex: String, special: Int = 0) {
            val va = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
            val vb = verts.size; verts.add(BspBuilder.InputVertex(x2, y2))
            val s = sides.size
            sides.add(BspBuilder.InputSideDef(midTexture = tex, sectorIndex = sec))
            lines.add(BspBuilder.InputLineDef(va, vb, flags = 1, special = special, rightSide = s))
        }

        // Room 0
        wall(0, 0, 0, 384, 0, "STARTAN3")
        wall(0, 384, 144, 384, 0, "TEKWALL1")
        wall(240, 384, 384, 384, 0, "TEKWALL1")
        wall(384, 384, 384, 0, 0, "STARTAN3")
        wall(384, 0, 0, 0, 0, "STARTAN3")

        // Door 1 (Sector 1: 144..240, 384..432)
        portal(144, 384, 240, 384, 0, 1, topTex = "BIGDOOR2", special = 1) // DR Door open/close
        portal(240, 432, 144, 432, 2, 1, topTex = "BIGDOOR2", special = 1)
        wall(144, 384, 144, 432, 1, "STONE2")
        wall(240, 432, 240, 384, 1, "STONE2")

        // Room 2 (0..512, 432..832)
        wall(0, 432, 0, 832, 2, "STONE2")
        wall(0, 432, 144, 432, 2, "STARTAN3")
        wall(240, 432, 512, 432, 2, "STARTAN3")
        wall(0, 832, 192, 832, 2, "TEKWALL1")
        wall(288, 832, 512, 832, 2, "TEKWALL1")
        wall(512, 432, 512, 496, 2, "STARTAN3")
        wall(512, 768, 512, 832, 2, "STARTAN3")
        // Portal to East Wing (512, 496..768)
        portal(512, 768, 512, 496, 2, 3, topTex = "STARTAN3", botTex = "STONE2")

        // Room 3 East Wing (512..832, 496..768)
        wall(512, 768, 832, 768, 3, "TEKWALL1")
        wall(832, 768, 832, 496, 3, "TEKWALL1")
        wall(832, 496, 512, 496, 3, "TEKWALL1")

        // Blue Door 4 (192..288, 832..880)
        portal(192, 832, 288, 832, 2, 4, topTex = "DOORBLU", special = 26) // DR Blue Key Door
        portal(288, 880, 192, 880, 5, 4, topTex = "DOORBLU", special = 26)
        wall(192, 832, 192, 880, 4, "DOORBLU")
        wall(288, 880, 288, 832, 4, "DOORBLU")

        // Room 5 Exit Citadel (64..416, 880..1184)
        wall(64, 880, 192, 880, 5, "STONE2")
        wall(288, 880, 416, 880, 5, "STONE2")
        wall(64, 880, 64, 1184, 5, "STONE2")
        wall(416, 1184, 416, 880, 5, "STONE2")
        // Exit switch wall at North
        wall(64, 1184, 192, 1184, 5, "STONE2")
        wall(192, 1184, 288, 1184, 5, "EXITSIGN", special = 11) // S1 Exit Level
        wall(288, 1184, 416, 1184, 5, "STONE2")

        // Things: Player 1, Enemies, Pickups, Keys
        things.add(BspBuilder.InputThing(192, 128, 90, 1)) // Player 1 start
        things.add(BspBuilder.InputThing(110, 220, 0, 2018)) // Green armor
        things.add(BspBuilder.InputThing(280, 220, 0, 2001)) // Shotgun
        things.add(BspBuilder.InputThing(192, 290, 270, 3004)) // Zombieman
        things.add(BspBuilder.InputThing(320, 300, 180, 2035)) // Barrel
        // Central Hub
        things.add(BspBuilder.InputThing(160, 620, 270, 3001)) // Imp
        things.add(BspBuilder.InputThing(360, 660, 270, 3004)) // Zombieman
        things.add(BspBuilder.InputThing(120, 540, 0, 2011)) // Stimpack
        things.add(BspBuilder.InputThing(420, 540, 0, 2008)) // Shells
        things.add(BspBuilder.InputThing(240, 740, 270, 3002)) // Pinky Demon
        // East Wing
        things.add(BspBuilder.InputThing(740, 632, 180, 5)) // Blue Keycard
        things.add(BspBuilder.InputThing(660, 580, 180, 3001)) // Imp
        things.add(BspBuilder.InputThing(660, 690, 180, 9)) // Shotgunner
        things.add(BspBuilder.InputThing(770, 540, 0, 2012)) // Medikit
        // Exit Citadel
        things.add(BspBuilder.InputThing(240, 1020, 270, 3001)) // Imp
        things.add(BspBuilder.InputThing(140, 1080, 270, 3002)) // Demon
        things.add(BspBuilder.InputThing(340, 1080, 270, 9)) // Shotgunner
        things.add(BspBuilder.InputThing(120, 950, 0, 2002)) // Chaingun

        return BspBuilder.compile(verts, sectors, sides, lines, things)
    }

    private fun buildE1M2(): BspBuilder.CompiledMapLumps {
        val verts = mutableListOf<BspBuilder.InputVertex>()
        val sectors = mutableListOf<BspBuilder.InputSector>()
        val sides = mutableListOf<BspBuilder.InputSideDef>()
        val lines = mutableListOf<BspBuilder.InputLineDef>()
        val things = mutableListOf<BspBuilder.InputThing>()

        sectors.add(BspBuilder.InputSector(0, 144, "FLOOR0_1", "CEIL3_5", 176))
        sectors.add(BspBuilder.InputSector(0, 0, "FLOOR0_1", "CEIL3_5", 160))
        sectors.add(BspBuilder.InputSector(0, 160, "FLOOR4_8", "F_SKY1", 216))

        fun wall(x1: Int, y1: Int, x2: Int, y2: Int, sec: Int, tex: String, special: Int = 0) {
            val va = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
            val vb = verts.size; verts.add(BspBuilder.InputVertex(x2, y2))
            val s = sides.size
            sides.add(BspBuilder.InputSideDef(midTexture = tex, sectorIndex = sec))
            lines.add(BspBuilder.InputLineDef(va, vb, flags = 1, special = special, rightSide = s))
        }
        fun portal(x1: Int, y1: Int, x2: Int, y2: Int, f: Int, b: Int, top: String, special: Int) {
            val va = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
            val vb = verts.size; verts.add(BspBuilder.InputVertex(x2, y2))
            val sf = sides.size; sides.add(BspBuilder.InputSideDef(topTexture = top, sectorIndex = f))
            val sb = sides.size; sides.add(BspBuilder.InputSideDef(topTexture = top, sectorIndex = b))
            lines.add(BspBuilder.InputLineDef(va, vb, flags = 4, special = special, rightSide = sf, leftSide = sb))
        }

        wall(0, 0, 0, 384, 0, "TEKWALL1")
        wall(0, 384, 144, 384, 0, "STARTAN3")
        wall(240, 384, 384, 384, 0, "STARTAN3")
        wall(384, 384, 384, 0, 0, "TEKWALL1")
        wall(384, 0, 0, 0, 0, "TEKWALL1")

        portal(144, 384, 240, 384, 0, 1, "BIGDOOR2", 1)
        portal(240, 432, 144, 432, 2, 1, "BIGDOOR2", 1)
        wall(144, 384, 144, 432, 1, "STONE2")
        wall(240, 432, 240, 384, 1, "STONE2")

        wall(-64, 432, -64, 960, 2, "STONE2")
        wall(-64, 432, 144, 432, 2, "STONE2")
        wall(240, 432, 448, 432, 2, "STONE2")
        wall(448, 960, 448, 432, 2, "STONE2")
        wall(-64, 960, 144, 960, 2, "STARTAN3")
        wall(144, 960, 240, 960, 2, "EXITSIGN", special = 11)
        wall(240, 960, 448, 960, 2, "STARTAN3")

        things.add(BspBuilder.InputThing(192, 128, 90, 1))
        things.add(BspBuilder.InputThing(120, 220, 0, 2001)) // Shotgun
        things.add(BspBuilder.InputThing(260, 220, 0, 2019)) // Blue armor
        things.add(BspBuilder.InputThing(192, 260, 270, 9)) // Shotgunner
        things.add(BspBuilder.InputThing(80, 650, 270, 3001)) // Imp
        things.add(BspBuilder.InputThing(320, 650, 270, 3001)) // Imp
        things.add(BspBuilder.InputThing(192, 780, 270, 3005)) // Cacodemon
        things.add(BspBuilder.InputThing(192, 560, 0, 2004)) // Plasma rifle
        things.add(BspBuilder.InputThing(100, 520, 0, 2012)) // Medikit

        return BspBuilder.compile(verts, sectors, sides, lines, things)
    }

    private fun buildE1M3(): BspBuilder.CompiledMapLumps {
        val verts = mutableListOf<BspBuilder.InputVertex>()
        val sectors = mutableListOf<BspBuilder.InputSector>()
        val sides = mutableListOf<BspBuilder.InputSideDef>()
        val lines = mutableListOf<BspBuilder.InputLineDef>()
        val things = mutableListOf<BspBuilder.InputThing>()

        sectors.add(BspBuilder.InputSector(0, 160, "FLAT14", "F_SKY1", 200))

        fun wall(x1: Int, y1: Int, x2: Int, y2: Int, tex: String, special: Int = 0) {
            val va = verts.size; verts.add(BspBuilder.InputVertex(x1, y1))
            val vb = verts.size; verts.add(BspBuilder.InputVertex(x2, y2))
            val s = sides.size
            sides.add(BspBuilder.InputSideDef(midTexture = tex, sectorIndex = 0))
            lines.add(BspBuilder.InputLineDef(va, vb, flags = 1, special = special, rightSide = s))
        }

        wall(0, 0, 0, 640, 0.let { "STONE2" })
        wall(0, 640, 256, 640, "STONE2")
        wall(256, 640, 384, 640, "EXITSIGN", special = 11)
        wall(384, 640, 640, 640, "STONE2")
        wall(640, 640, 640, 0, "TEKWALL1")
        wall(640, 0, 0, 0, "TEKWALL1")

        things.add(BspBuilder.InputThing(320, 96, 90, 1))
        things.add(BspBuilder.InputThing(200, 160, 0, 2003)) // Rocket launcher
        things.add(BspBuilder.InputThing(440, 160, 0, 2002)) // Chaingun
        things.add(BspBuilder.InputThing(320, 420, 270, 3005)) // Cacodemon
        things.add(BspBuilder.InputThing(160, 460, 270, 3002)) // Demon
        things.add(BspBuilder.InputThing(480, 460, 270, 3001)) // Imp
        things.add(BspBuilder.InputThing(320, 260, 0, 2012)) // Medikit

        return BspBuilder.compile(verts, sectors, sides, lines, things)
    }
}
