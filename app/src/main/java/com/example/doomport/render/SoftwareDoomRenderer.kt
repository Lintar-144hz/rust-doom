package com.example.doomport.render

import com.example.doomport.ai.Mobj
import com.example.doomport.engine.AngleTables
import com.example.doomport.engine.FixedMath
import com.example.doomport.game.CardColor
import com.example.doomport.game.DoomEngine
import com.example.doomport.game.GamePhase
import com.example.doomport.wad.DoomPalette
import com.example.doomport.wad.DoomPatch
import com.example.doomport.wad.FlatTexture
import com.example.doomport.wad.WallTexture
import com.example.doomport.world.BspNode
import com.example.doomport.world.LevelMap
import com.example.doomport.world.LineDef
import com.example.doomport.world.SubSector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * 320x200 software DOOM BSP/column/span/sprite renderer producing RGBA8888 pixels.
 */
class SoftwareDoomRenderer {

    companion object {
        const val WIDTH = 320
        const val HEIGHT = 200
        const val ST_HEIGHT = 32
        const val VIEW_HEIGHT = HEIGHT - ST_HEIGHT // 168
        const val HALF_W = WIDTH / 2.0
        const val HALF_H = VIEW_HEIGHT / 2.0
        const val FOV_RAD = PI / 2.0 // 90 deg horizontal FOV
    }

    val framebuffer = IntArray(WIDTH * HEIGHT)
    private val upperClip = IntArray(WIDTH)
    private val lowerClip = IntArray(WIDTH)
    private val depthBuffer = DoubleArray(WIDTH)

    private val focalLength = HALF_W / tan(FOV_RAD / 2.0) // 160.0

    fun render(engine: DoomEngine) {
        val map = engine.map
        val palette = engine.archive.palette
        val palIdx = engine.activePaletteIndex()

        if (engine.showAutomap) {
            renderAutomap(engine, palette, palIdx)
            renderStatusBar(engine)
            return
        }

        // Reset column clips & depth
        for (x in 0 until WIDTH) {
            upperClip[x] = 0
            lowerClip[x] = VIEW_HEIGHT - 1
            depthBuffer[x] = Double.MAX_VALUE
        }
        // Clear view area
        framebuffer.fill(0xFF101014.toInt(), 0, WIDTH * VIEW_HEIGHT)

        val viewX = FixedMath.toDouble(engine.player.x)
        val viewY = FixedMath.toDouble(engine.player.y)
        val viewZ = FixedMath.toDouble(engine.player.z + engine.viewZOffset)
        val viewAngle = AngleTables.bamToRadians(engine.player.angleBam)
        val cosA = cos(viewAngle)
        val sinA = sin(viewAngle)

        // Traverse BSP front-to-back
        if (map.nodes.isNotEmpty()) {
            renderBspNode(
                map = map,
                nodeNum = map.nodes.size - 1,
                viewX = viewX,
                viewY = viewY,
                viewZ = viewZ,
                viewAngle = viewAngle,
                cosA = cosA,
                sinA = sinA,
                engine = engine,
                palette = palette,
                palIdx = palIdx
            )
        } else if (map.subSectors.isNotEmpty()) {
            renderSubSector(map, map.subSectors[0], viewX, viewY, viewZ, viewAngle, cosA, sinA, engine, palette, palIdx)
        }

        // Render sprites sorted back-to-front
        renderSprites(engine, viewX, viewY, viewZ, cosA, sinA, palette, palIdx)

        // Render player weapon overlay
        if (engine.phase == GamePhase.PLAYING) {
            renderWeaponSprite(engine, palette, palIdx)
        }

        // Classic status bar
        renderStatusBar(engine)

        // Red death/damage screen tint
        if (engine.phase == GamePhase.PLAYER_DEAD) {
            for (i in 0 until WIDTH * VIEW_HEIGHT) {
                val c = framebuffer[i]
                val r = (((c ushr 16) and 0xFF) * 2 / 3 + 85).coerceAtMost(255)
                val g = ((c ushr 8) and 0xFF) / 3
                val b = (c and 0xFF) / 3
                framebuffer[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun renderBspNode(
        map: LevelMap,
        nodeNum: Int,
        viewX: Double,
        viewY: Double,
        viewZ: Double,
        viewAngle: Double,
        cosA: Double,
        sinA: Double,
        engine: DoomEngine,
        palette: DoomPalette,
        palIdx: Int
    ) {
        if ((nodeNum and 0x8000) != 0) {
            val ssIdx = (nodeNum and 0x7FFF).coerceIn(0, map.subSectors.lastIndex)
            renderSubSector(map, map.subSectors[ssIdx], viewX, viewY, viewZ, viewAngle, cosA, sinA, engine, palette, palIdx)
            return
        }
        val node: BspNode = map.nodes.getOrNull(nodeNum) ?: return
        val side = map.pointOnSide(FixedMath.fromDouble(viewX), FixedMath.fromDouble(viewY), node)
        val nearChild = if (side == 0) node.rightChild else node.leftChild
        val farChild = if (side == 0) node.leftChild else node.rightChild

        renderBspNode(map, nearChild, viewX, viewY, viewZ, viewAngle, cosA, sinA, engine, palette, palIdx)
        if (!allColumnsClipped()) {
            renderBspNode(map, farChild, viewX, viewY, viewZ, viewAngle, cosA, sinA, engine, palette, palIdx)
        }
    }

    private fun allColumnsClipped(): Boolean {
        for (x in 0 until WIDTH) {
            if (upperClip[x] <= lowerClip[x]) return false
        }
        return true
    }

    private fun renderSubSector(
        map: LevelMap,
        ss: SubSector,
        viewX: Double,
        viewY: Double,
        viewZ: Double,
        viewAngle: Double,
        cosA: Double,
        sinA: Double,
        engine: DoomEngine,
        palette: DoomPalette,
        palIdx: Int
    ) {
        val archive = engine.archive
        val defaultWall = archive.wallTextures["STARTAN3"] ?: archive.wallTextures.values.firstOrNull()
        val defaultFlat = archive.flats["FLOOR4_8"] ?: archive.flats.values.firstOrNull()

        for (i in 0 until ss.numSegs) {
            val seg = map.segs.getOrNull(ss.firstSeg + i) ?: continue
            val v1 = map.vertices.getOrNull(seg.v1) ?: continue
            val v2 = map.vertices.getOrNull(seg.v2) ?: continue
            val ld = map.lineDefs.getOrNull(seg.linedefIndex) ?: continue

            val frontSdIdx = if (seg.side == 0) ld.frontSide else ld.backSide
            val backSdIdx = if (seg.side == 0) ld.backSide else ld.frontSide
            val frontSd = map.sideDefs.getOrNull(frontSdIdx) ?: continue
            val frontSec = map.sectors.getOrNull(frontSd.sectorIndex) ?: continue
            val backSec = if (backSdIdx >= 0) map.sideDefs.getOrNull(backSdIdx)?.let { map.sectors.getOrNull(it.sectorIndex) } else null

            // Transform endpoints into view space:
            // fwd = depth along view direction, right = perpendicular right
            val dx1 = FixedMath.toDouble(v1.x) - viewX
            val dy1 = FixedMath.toDouble(v1.y) - viewY
            val dx2 = FixedMath.toDouble(v2.x) - viewX
            val dy2 = FixedMath.toDouble(v2.y) - viewY

            var f1 = dx1 * cosA + dy1 * sinA
            var r1 = dx1 * sinA - dy1 * cosA
            var f2 = dx2 * cosA + dy2 * sinA
            var r2 = dx2 * sinA - dy2 * cosA

            // Near plane clip (f >= 1.0)
            val near = 2.0
            if (f1 < near && f2 < near) continue

            val segDx = FixedMath.toDouble(v2.x - v1.x)
            val segDy = FixedMath.toDouble(v2.y - v1.y)
            val segLength = kotlin.math.hypot(segDx, segDy)
            var u1 = 0.0
            var u2 = segLength

            if (f1 < near) {
                val t = (near - f1) / (f2 - f1)
                r1 += (r2 - r1) * t
                u1 += (u2 - u1) * t
                f1 = near
            } else if (f2 < near) {
                val t = (near - f2) / (f1 - f2)
                r2 += (r1 - r2) * t
                u2 += (u1 - u2) * t
                f2 = near
            }

            val sx1 = HALF_W + (r1 / f1) * focalLength
            val sx2 = HALF_W + (r2 / f2) * focalLength
            // Backface cull: front-facing segs go left-to-right on screen (sx1 < sx2)
            if (sx1 >= sx2) continue

            val xStart = max(0, kotlin.math.ceil(sx1).toInt())
            val xEnd = min(WIDTH - 1, kotlin.math.floor(sx2).toInt())
            if (xStart > xEnd) continue

            ld.mapped = true

            val frontFloor = FixedMath.toDouble(frontSec.floorHeight)
            val frontCeil = FixedMath.toDouble(frontSec.ceilingHeight)
            val isSkyCeil = frontSec.ceilingPic == "F_SKY1"

            val ceilFlat = archive.flats[frontSec.ceilingPic] ?: defaultFlat
            val floorFlat = archive.flats[frontSec.floorPic] ?: defaultFlat
            val skyTex = archive.wallTextures["SKY1"]

            val midTex = if (frontSd.midTexture != "-") archive.wallTextures[frontSd.midTexture] ?: defaultWall else null
            val topTex = if (frontSd.topTexture != "-") archive.wallTextures[frontSd.topTexture] ?: defaultWall else null
            val botTex = if (frontSd.bottomTexture != "-") archive.wallTextures[frontSd.bottomTexture] ?: defaultWall else null

            val segOfs = FixedMath.toDouble(seg.offset + frontSd.textureOffset)
            val rowOfs = FixedMath.toDouble(frontSd.rowOffset)
            val spanX = sx2 - sx1

            for (x in xStart..xEnd) {
                val cTop = upperClip[x]
                val cBot = lowerClip[x]
                if (cTop > cBot) continue

                // Perspective-correct interpolation factor alpha along screen x
                val tScreen = if (spanX > 0.0001) (x - sx1) / spanX else 0.0
                val invF = (1.0 - tScreen) / f1 + tScreen / f2
                val depth = if (invF > 1e-6) 1.0 / invF else 10000.0
                val uOverF = (1.0 - tScreen) * (u1 / f1) + tScreen * (u2 / f2)
                val texU = uOverF * depth + segOfs

                val worldFrontCeilY = HALF_H - ((frontCeil - viewZ) / depth) * focalLength
                val worldFrontFloorY = HALF_H - ((frontFloor - viewZ) / depth) * focalLength

                val lightDistShift = (depth / 28.0).toInt().coerceIn(0, 24)
                val sectorLight = ((255 - frontSec.lightLevel) * 31 / 255).coerceIn(0, 31)
                val cmapIdx = (sectorLight + lightDistShift).coerceIn(0, 31)

                // Draw ceiling span (cTop until min(cBot, worldFrontCeilY))
                val ceilDrawEnd = min(cBot, kotlin.math.floor(worldFrontCeilY).toInt())
                if (ceilDrawEnd >= cTop) {
                    if (isSkyCeil && skyTex != null) {
                        val skyCol = (((x + (viewAngle * 180.0 / PI * 2.0)).toInt() % skyTex.width) + skyTex.width) % skyTex.width
                        for (y in cTop..ceilDrawEnd) {
                            val sy = (y * skyTex.height / VIEW_HEIGHT).coerceIn(0, skyTex.height - 1)
                            val cIdx = skyTex.pixels[sy * skyTex.width + skyCol]
                            framebuffer[y * WIDTH + x] = if (cIdx >= 0) palette.shadeToArgb(palIdx, 0, cIdx) else 0xFF331818.toInt()
                        }
                    } else if (ceilFlat != null) {
                        drawVerticalFlatSpan(
                            x = x, y0 = cTop, y1 = ceilDrawEnd,
                            planeZ = frontCeil, viewX = viewX, viewY = viewY, viewZ = viewZ,
                            cosA = cosA, sinA = sinA, flat = ceilFlat,
                            palette = palette, palIdx = palIdx, sectorLight = sectorLight
                        )
                    }
                }

                // Draw floor span (max(cTop, worldFrontFloorY) .. cBot)
                val floorDrawStart = max(cTop, kotlin.math.ceil(worldFrontFloorY).toInt())
                if (floorDrawStart <= cBot && floorFlat != null) {
                    drawVerticalFlatSpan(
                        x = x, y0 = floorDrawStart, y1 = cBot,
                        planeZ = frontFloor, viewX = viewX, viewY = viewY, viewZ = viewZ,
                        cosA = cosA, sinA = sinA, flat = floorFlat,
                        palette = palette, palIdx = palIdx, sectorLight = sectorLight
                    )
                }

                if (backSec == null) {
                    // Solid 1-sided wall
                    if (depth < depthBuffer[x]) depthBuffer[x] = depth
                    val wallY0 = max(cTop, kotlin.math.ceil(worldFrontCeilY).toInt())
                    val wallY1 = min(cBot, kotlin.math.floor(worldFrontFloorY).toInt())
                    if (wallY0 <= wallY1 && midTex != null) {
                        val pegTop = if ((ld.flags and LineDef.ML_DONTPEGBOTTOM) != 0) frontFloor + midTex.height else frontCeil
                        drawWallColumn(
                            x = x, y0 = wallY0, y1 = wallY1,
                            worldTopY = worldFrontCeilY, worldBotY = worldFrontFloorY,
                            worldTopH = frontCeil, worldBotH = frontFloor,
                            pegTopH = pegTop + rowOfs, texU = texU, tex = midTex,
                            palette = palette, palIdx = palIdx, cmapIdx = cmapIdx
                        )
                    }
                    upperClip[x] = VIEW_HEIGHT
                    lowerClip[x] = -1
                } else {
                    // Two-sided portal
                    val backFloor = FixedMath.toDouble(backSec.floorHeight)
                    val backCeil = FixedMath.toDouble(backSec.ceilingHeight)
                    val worldBackCeilY = HALF_H - ((backCeil - viewZ) / depth) * focalLength
                    val worldBackFloorY = HALF_H - ((backFloor - viewZ) / depth) * focalLength

                    var newTop = max(cTop, kotlin.math.ceil(worldFrontCeilY).toInt())
                    var newBot = min(cBot, kotlin.math.floor(worldFrontFloorY).toInt())

                    // Upper wall (door / drop ceiling)
                    if (backCeil < frontCeil && !(isSkyCeil && backSec.ceilingPic == "F_SKY1")) {
                        val uY0 = max(cTop, kotlin.math.ceil(worldFrontCeilY).toInt())
                        val uY1 = min(cBot, kotlin.math.floor(worldBackCeilY).toInt())
                        if (uY0 <= uY1 && topTex != null) {
                            val pegTop = if ((ld.flags and LineDef.ML_DONTPEGTOP) != 0) frontCeil else backCeil + topTex.height
                            drawWallColumn(
                                x = x, y0 = uY0, y1 = uY1,
                                worldTopY = worldFrontCeilY, worldBotY = worldBackCeilY,
                                worldTopH = frontCeil, worldBotH = backCeil,
                                pegTopH = pegTop + rowOfs, texU = texU, tex = topTex,
                                palette = palette, palIdx = palIdx, cmapIdx = cmapIdx
                            )
                        }
                        newTop = max(newTop, uY1 + 1)
                    }

                    // Lower wall (step / lift)
                    if (backFloor > frontFloor) {
                        val lY0 = max(cTop, kotlin.math.ceil(worldBackFloorY).toInt())
                        val lY1 = min(cBot, kotlin.math.floor(worldFrontFloorY).toInt())
                        if (lY0 <= lY1 && botTex != null) {
                            val pegTop = if ((ld.flags and LineDef.ML_DONTPEGBOTTOM) != 0) frontCeil else backFloor
                            drawWallColumn(
                                x = x, y0 = lY0, y1 = lY1,
                                worldTopY = worldBackFloorY, worldBotY = worldFrontFloorY,
                                worldTopH = backFloor, worldBotH = frontFloor,
                                pegTopH = pegTop + rowOfs, texU = texU, tex = botTex,
                                palette = palette, palIdx = palIdx, cmapIdx = cmapIdx
                            )
                        }
                        newBot = min(newBot, lY0 - 1)
                    }

                    // Closed door completely blocks further columns
                    if (backCeil <= frontFloor || backFloor >= frontCeil || backCeil <= backFloor) {
                        if (depth < depthBuffer[x]) depthBuffer[x] = depth
                        upperClip[x] = VIEW_HEIGHT
                        lowerClip[x] = -1
                    } else {
                        if (depth < depthBuffer[x]) depthBuffer[x] = depth
                        upperClip[x] = newTop
                        lowerClip[x] = newBot
                    }
                }
            }
        }
    }

    private fun drawWallColumn(
        x: Int,
        y0: Int,
        y1: Int,
        worldTopY: Double,
        worldBotY: Double,
        worldTopH: Double,
        worldBotH: Double,
        pegTopH: Double,
        texU: Double,
        tex: WallTexture,
        palette: DoomPalette,
        palIdx: Int,
        cmapIdx: Int
    ) {
        val spanPx = worldBotY - worldTopY
        if (spanPx <= 0.001) return
        val uCol = ((texU.toInt() % tex.width) + tex.width) % tex.width
        val spanH = worldTopH - worldBotH

        for (y in y0..y1) {
            val frac = (y - worldTopY) / spanPx
            val worldZ = worldTopH - frac * spanH
            val vRaw = (pegTopH - worldZ).toInt()
            val vRow = ((vRaw % tex.height) + tex.height) % tex.height
            val colorIdx = tex.pixels[vRow * tex.width + uCol]
            if (colorIdx >= 0) {
                framebuffer[y * WIDTH + x] = palette.shadeToArgb(palIdx, cmapIdx, colorIdx)
            }
        }
    }

    private fun drawVerticalFlatSpan(
        x: Int,
        y0: Int,
        y1: Int,
        planeZ: Double,
        viewX: Double,
        viewY: Double,
        viewZ: Double,
        cosA: Double,
        sinA: Double,
        flat: FlatTexture,
        palette: DoomPalette,
        palIdx: Int,
        sectorLight: Int
    ) {
        val dz = planeZ - viewZ
        val dirXBase = (x - HALF_W) / focalLength
        val rayDirX = cosA + sinA * dirXBase
        val rayDirY = sinA - cosA * dirXBase

        for (y in y0..y1) {
            val dyScreen = HALF_H - y
            if (abs(dyScreen) < 0.25) {
                framebuffer[y * WIDTH + x] = palette.shadeToArgb(palIdx, sectorLight, flat.pixels[0].toInt() and 0xFF)
                continue
            }
            val rowDist = (dz * focalLength) / dyScreen
            if (rowDist <= 0.0 || rowDist > 4096.0) continue
            val wx = (viewX + rayDirX * rowDist).toInt()
            val wy = (viewY + rayDirY * rowDist).toInt()
            val tx = wx and 63
            val ty = wy and 63
            val cIdx = flat.pixels[(ty shl 6) or tx].toInt() and 0xFF
            val distShift = (rowDist / 30.0).toInt().coerceIn(0, 22)
            framebuffer[y * WIDTH + x] = palette.shadeToArgb(palIdx, (sectorLight + distShift).coerceIn(0, 31), cIdx)
        }
    }

    private fun renderSprites(
        engine: DoomEngine,
        viewX: Double,
        viewY: Double,
        viewZ: Double,
        cosA: Double,
        sinA: Double,
        palette: DoomPalette,
        palIdx: Int
    ) {
        val archive = engine.archive
        data class VisSprite(val mobj: Mobj, val depth: Double, val right: Double)

        val visible = ArrayList<VisSprite>()
        for (m in engine.mobjs) {
            if (m.isPlayer) continue
            val dx = FixedMath.toDouble(m.x) - viewX
            val dy = FixedMath.toDouble(m.y) - viewY
            val depth = dx * cosA + dy * sinA
            if (depth <= 8.0) continue
            val right = dx * sinA - dy * cosA
            visible.add(VisSprite(m, depth, right))
        }
        visible.sortByDescending { it.depth }

        for (vs in visible) {
            val patch = archive.sprites[vs.mobj.currentSpriteName()] ?: continue
            val scale = focalLength / vs.depth
            val screenCx = HALF_W + (vs.right / vs.depth) * focalLength
            val footY = HALF_H - ((FixedMath.toDouble(vs.mobj.z) - viewZ) / vs.depth) * focalLength
            val drawW = patch.width * scale
            val drawH = patch.height * scale
            val x0 = (screenCx - patch.leftOffset * scale).toInt()
            val x1 = (x0 + drawW).toInt()
            val y0 = (footY - patch.topOffset * scale).toInt()
            val y1 = (y0 + drawH).toInt()

            val sec = engine.map.sectorAt(vs.mobj.x, vs.mobj.y)
            val sectorLight = ((255 - sec.lightLevel) * 31 / 255).coerceIn(0, 31)
            val distShift = (vs.depth / 30.0).toInt().coerceIn(0, 22)
            val cmapIdx = (sectorLight + distShift).coerceIn(0, 31)

            val cx0 = max(0, x0)
            val cx1 = min(WIDTH - 1, x1)
            val cy0 = max(0, y0)
            val cy1 = min(VIEW_HEIGHT - 1, y1)
            if (cx0 > cx1 || cy0 > cy1) continue

            for (sx in cx0..cx1) {
                if (vs.depth >= depthBuffer[sx] + 12.0) continue
                val px = (((sx - x0) / drawW) * patch.width).toInt().coerceIn(0, patch.width - 1)
                for (sy in cy0..cy1) {
                    val py = (((sy - y0) / drawH) * patch.height).toInt().coerceIn(0, patch.height - 1)
                    val colorIdx = patch.pixels[py * patch.width + px]
                    if (colorIdx >= 0) {
                        framebuffer[sy * WIDTH + sx] = palette.shadeToArgb(palIdx, cmapIdx, colorIdx)
                    }
                }
            }
        }
    }

    private fun renderWeaponSprite(engine: DoomEngine, palette: DoomPalette, palIdx: Int) {
        val w = engine.currentWeapon
        val spriteName = if (engine.muzzleFlashTics > 0) w.spriteFlash else w.spriteIdle
        val patch: DoomPatch = engine.archive.sprites[spriteName] ?: return
        val bobX = (cos(engine.bobPhase * 0.5) * engine.bobAmplitude * 1.3).toInt()
        val bobY = (abs(sin(engine.bobPhase * 0.5)) * engine.bobAmplitude * 1.1).toInt()
        val recoilY = if (engine.weaponCooldownTics > 0) (engine.weaponCooldownTics.coerceAtMost(8)) else 0

        val scale = 2
        val drawW = patch.width * scale
        val drawH = patch.height * scale
        val startX = (WIDTH - drawW) / 2 + bobX
        val startY = VIEW_HEIGHT - drawH + bobY + recoilY + 6

        for (py in 0 until patch.height) {
            for (px in 0 until patch.width) {
                val cIdx = patch.pixels[py * patch.width + px]
                if (cIdx < 0) continue
                val argb = palette.shadeToArgb(palIdx, 0, cIdx)
                for (dy in 0 until scale) {
                    val sy = startY + py * scale + dy
                    if (sy !in 0 until VIEW_HEIGHT) continue
                    for (dx in 0 until scale) {
                        val sx = startX + px * scale + dx
                        if (sx in 0 until WIDTH) {
                            framebuffer[sy * WIDTH + sx] = argb
                        }
                    }
                }
            }
        }
    }

    private fun renderAutomap(engine: DoomEngine, palette: DoomPalette, palIdx: Int) {
        framebuffer.fill(0xFF0A0A0C.toInt(), 0, WIDTH * VIEW_HEIGHT)
        val px = FixedMath.toDouble(engine.player.x)
        val py = FixedMath.toDouble(engine.player.y)
        val zoom = 0.16

        for (ld in engine.map.lineDefs) {
            val v1 = engine.map.vertices.getOrNull(ld.v1) ?: continue
            val v2 = engine.map.vertices.getOrNull(ld.v2) ?: continue
            val x1 = (HALF_W + (FixedMath.toDouble(v1.x) - px) * zoom).toInt()
            val y1 = (HALF_H - (FixedMath.toDouble(v1.y) - py) * zoom).toInt()
            val x2 = (HALF_W + (FixedMath.toDouble(v2.x) - px) * zoom).toInt()
            val y2 = (HALF_H - (FixedMath.toDouble(v2.y) - py) * zoom).toInt()
            val color = when {
                ld.special in listOf(26, 32) -> 0xFF3B82F6.toInt()
                ld.special in listOf(27, 34) -> 0xFFFACC15.toInt()
                ld.special in listOf(28, 33) -> 0xFFEF4444.toInt()
                ld.special == 1 || ld.special == 31 -> 0xFFF97316.toInt()
                ld.backSide >= 0 -> 0xFF6B7280.toInt()
                else -> 0xFFDC2626.toInt()
            }
            drawLine(x1, y1, x2, y2, color)
        }

        // Player arrow
        val ang = AngleTables.bamToRadians(engine.player.angleBam)
        val tipX = (HALF_W + cos(ang) * 8.0).toInt()
        val tipY = (HALF_H - sin(ang) * 8.0).toInt()
        val leftX = (HALF_W + cos(ang + 2.4) * 6.0).toInt()
        val leftY = (HALF_H - sin(ang + 2.4) * 6.0).toInt()
        val rightX = (HALF_W + cos(ang - 2.4) * 6.0).toInt()
        val rightY = (HALF_H - sin(ang - 2.4) * 6.0).toInt()
        drawLine(tipX, tipY, leftX, leftY, 0xFF22C55E.toInt())
        drawLine(tipX, tipY, rightX, rightY, 0xFF22C55E.toInt())
        drawLine(leftX, leftY, rightX, rightY, 0xFF22C55E.toInt())
    }

    private fun drawLine(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        var cx = x0
        var cy = y0
        val dx = abs(x1 - x0)
        val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        var steps = 0
        while (steps++ < 600) {
            if (cx in 0 until WIDTH && cy in 0 until VIEW_HEIGHT) {
                framebuffer[cy * WIDTH + cx] = color
            }
            if (cx == x1 && cy == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; cx += sx }
            if (e2 <= dx) { err += dx; cy += sy }
        }
    }

    private fun renderStatusBar(engine: DoomEngine) {
        // Metallic DOOM status bar background
        for (y in VIEW_HEIGHT until HEIGHT) {
            val shade = if (y == VIEW_HEIGHT || y == HEIGHT - 1) 0xFF2B2D31.toInt() else 0xFF3E4046.toInt()
            for (x in 0 until WIDTH) {
                val border = (x % 64 == 0)
                framebuffer[y * WIDTH + x] = if (border) 0xFF1F2024.toInt() else shade
            }
        }
        // Key indicators
        if (CardColor.BLUE in engine.keys) fillRect(238, VIEW_HEIGHT + 5, 10, 6, 0xFF3B82F6.toInt())
        if (CardColor.YELLOW in engine.keys) fillRect(238, VIEW_HEIGHT + 13, 10, 6, 0xFFFACC15.toInt())
        if (CardColor.RED in engine.keys) fillRect(238, VIEW_HEIGHT + 21, 10, 6, 0xFFEF4444.toInt())

        // Health & Armor bars for crisp visibility at 320x200
        val hpFrac = (engine.health.coerceIn(0, 100) * 44) / 100
        fillRect(72, VIEW_HEIGHT + 22, 44, 5, 0xFF1B1B1E.toInt())
        fillRect(72, VIEW_HEIGHT + 22, hpFrac, 5, if (engine.health > 30) 0xFFDC2626.toInt() else 0xFFF59E0B.toInt())

        val arFrac = (engine.armor.coerceIn(0, 200) * 44) / 200
        fillRect(178, VIEW_HEIGHT + 22, 44, 5, 0xFF1B1B1E.toInt())
        fillRect(178, VIEW_HEIGHT + 22, arFrac, 5, if (engine.armorType == 2) 0xFF3B82F6.toInt() else 0xFF22C55E.toInt())

        // Doomguy face box in center
        fillRect(148, VIEW_HEIGHT + 4, 24, 24, 0xFF232428.toInt())
        val faceTone = if (engine.health > 50) 0xFFD4A373.toInt() else 0xFFB87060.toInt()
        fillRect(153, VIEW_HEIGHT + 8, 14, 16, faceTone)
        fillRect(155, VIEW_HEIGHT + 12, 3, 3, 0xFF111111.toInt())
        fillRect(162, VIEW_HEIGHT + 12, 3, 3, 0xFF111111.toInt())
        fillRect(156, VIEW_HEIGHT + 19, 8, 2, 0xFF451A1A.toInt())
    }

    private fun fillRect(x0: Int, y0: Int, w: Int, h: Int, color: Int) {
        val cx0 = max(0, x0)
        val cy0 = max(0, y0)
        val cx1 = min(WIDTH, x0 + w)
        val cy1 = min(HEIGHT, y0 + h)
        for (y in cy0 until cy1) {
            for (x in cx0 until cx1) {
                framebuffer[y * WIDTH + x] = color
            }
        }
    }
}
