package com.example.doomport.world

import com.example.doomport.engine.FixedMath
import com.example.doomport.wad.WadArchive
import com.example.doomport.wad.WadParser
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

data class Vertex(val x: Int, val y: Int) // fixed_t (16.16)

data class Sector(
    val index: Int,
    var floorHeight: Int,   // fixed_t
    var ceilingHeight: Int, // fixed_t
    var floorPic: String,
    var ceilingPic: String,
    var lightLevel: Int,
    val baseLight: Int,
    val special: Int,
    val tag: Int,
    var activeThinker: DoorThinker? = null
)

data class SideDef(
    val textureOffset: Int, // fixed_t
    val rowOffset: Int,     // fixed_t
    var topTexture: String,
    var bottomTexture: String,
    var midTexture: String,
    val sectorIndex: Int
)

data class LineDef(
    val index: Int,
    val v1: Int,
    val v2: Int,
    val flags: Int,
    var special: Int,
    val tag: Int,
    val frontSide: Int,
    val backSide: Int,
    var mapped: Boolean = false
) {
    companion object {
        const val ML_BLOCKING = 1
        const val ML_BLOCKMONSTERS = 2
        const val ML_TWOSIDED = 4
        const val ML_DONTPEGTOP = 8
        const val ML_DONTPEGBOTTOM = 16
        const val ML_SECRET = 32
        const val ML_DONTDRAW = 128
        const val ML_MAPPED = 256
    }
}

data class Seg(
    val v1: Int,
    val v2: Int,
    val angleBam: UInt,
    val linedefIndex: Int,
    val side: Int, // 0 = front, 1 = back
    val offset: Int // fixed_t
)

data class SubSector(
    val sectorIndex: Int,
    val numSegs: Int,
    val firstSeg: Int
)

data class BspNode(
    val x: Int,
    val y: Int,
    val dx: Int,
    val dy: Int,
    val rightChild: Int,
    val leftChild: Int
)

data class MapThing(
    val x: Int,
    val y: Int,
    val angleDeg: Int,
    val type: Int,
    val options: Int
)

enum class DoorState {
    OPENING,
    WAITING,
    CLOSING
}

class DoorThinker(
    val sectorIndex: Int,
    val topHeight: Int,     // fixed_t
    val bottomHeight: Int,  // fixed_t
    val speed: Int = 2 * FixedMath.FRACUNIT,
    val waitTics: Int = 150,
    val stayOpen: Boolean = false,
    var state: DoorState = DoorState.OPENING,
    var waitCountdown: Int = 0
)

class LevelMap(
    val mapName: String,
    val vertices: List<Vertex>,
    val sectors: List<Sector>,
    val sideDefs: List<SideDef>,
    val lineDefs: List<LineDef>,
    val segs: List<Seg>,
    val subSectors: List<SubSector>,
    val nodes: List<BspNode>,
    val things: List<MapThing>
) {
    val activeDoors = mutableListOf<DoorThinker>()

    fun pointInSubsector(x: Int, y: Int): SubSector {
        if (nodes.isEmpty()) return subSectors.first()
        var nodeNum = nodes.size - 1
        while ((nodeNum and 0x8000) == 0) {
            if (nodeNum !in nodes.indices) return subSectors.first()
            val node = nodes[nodeNum]
            val side = pointOnSide(x, y, node)
            nodeNum = if (side == 0) node.rightChild else node.leftChild
        }
        val ssIdx = (nodeNum and 0x7FFF).coerceIn(0, subSectors.lastIndex)
        return subSectors[ssIdx]
    }

    fun sectorAt(x: Int, y: Int): Sector {
        val ss = pointInSubsector(x, y)
        return sectors[ss.sectorIndex.coerceIn(0, sectors.lastIndex)]
    }

    fun pointOnSide(x: Int, y: Int, node: BspNode): Int {
        if (node.dx == 0) {
            return if (x <= node.x) {
                if (node.dy > 0) 1 else 0
            } else {
                if (node.dy < 0) 1 else 0
            }
        }
        if (node.dy == 0) {
            return if (y <= node.y) {
                if (node.dx < 0) 1 else 0
            } else {
                if (node.dx > 0) 1 else 0
            }
        }
        val dx = (x - node.x).toLong()
        val dy = (y - node.y).toLong()
        val left = (node.dy shr 16).toLong() * dx
        val right = dy * (node.dx shr 16).toLong()
        return if (right < left) 0 else 1
    }

    fun findLowestAdjacentCeiling(sectorIndex: Int): Int {
        var lowest = 32000 * FixedMath.FRACUNIT
        for (ld in lineDefs) {
            if (ld.frontSide < 0 || ld.backSide < 0) continue
            val s0 = sideDefs[ld.frontSide].sectorIndex
            val s1 = sideDefs[ld.backSide].sectorIndex
            if (s0 == sectorIndex && s1 != sectorIndex) {
                lowest = min(lowest, sectors[s1].ceilingHeight)
            } else if (s1 == sectorIndex && s0 != sectorIndex) {
                lowest = min(lowest, sectors[s0].ceilingHeight)
            }
        }
        return if (lowest >= 32000 * FixedMath.FRACUNIT) {
            sectors[sectorIndex].floorHeight + 128 * FixedMath.FRACUNIT
        } else {
            lowest - 4 * FixedMath.FRACUNIT
        }
    }

    fun triggerDoor(sectorIndex: Int, stayOpen: Boolean = false): Boolean {
        val sec = sectors.getOrNull(sectorIndex) ?: return false
        val existing = sec.activeThinker
        if (existing != null) {
            if (!existing.stayOpen) {
                existing.state = if (existing.state == DoorState.CLOSING) DoorState.OPENING else DoorState.CLOSING
            }
            return true
        }
        val top = findLowestAdjacentCeiling(sectorIndex)
        val thinker = DoorThinker(
            sectorIndex = sectorIndex,
            topHeight = max(top, sec.floorHeight + 64 * FixedMath.FRACUNIT),
            bottomHeight = sec.floorHeight,
            stayOpen = stayOpen
        )
        sec.activeThinker = thinker
        activeDoors.add(thinker)
        return true
    }

    fun tickThinkers(ticCount: Int, onDoorSound: (String) -> Unit) {
        val iter = activeDoors.iterator()
        while (iter.hasNext()) {
            val d = iter.next()
            val sec = sectors[d.sectorIndex]
            when (d.state) {
                DoorState.OPENING -> {
                    sec.ceilingHeight += d.speed
                    if (sec.ceilingHeight >= d.topHeight) {
                        sec.ceilingHeight = d.topHeight
                        if (d.stayOpen) {
                            sec.activeThinker = null
                            iter.remove()
                        } else {
                            d.state = DoorState.WAITING
                            d.waitCountdown = d.waitTics
                        }
                    }
                }
                DoorState.WAITING -> {
                    d.waitCountdown--
                    if (d.waitCountdown <= 0) {
                        d.state = DoorState.CLOSING
                        onDoorSound("DSDORCLS")
                    }
                }
                DoorState.CLOSING -> {
                    sec.ceilingHeight -= d.speed
                    if (sec.ceilingHeight <= d.bottomHeight) {
                        sec.ceilingHeight = d.bottomHeight
                        sec.activeThinker = null
                        iter.remove()
                    }
                }
            }
        }

        // Sector light effects (flicker / pulse)
        for (sec in sectors) {
            when (sec.special) {
                1, 2, 3 -> {
                    sec.lightLevel = if ((ticCount / 8 + sec.index) % 5 == 0) (sec.baseLight - 48).coerceAtLeast(64) else sec.baseLight
                }
                8 -> {
                    val wave = kotlin.math.abs(((ticCount % 64) - 32)) * 2
                    sec.lightLevel = (sec.baseLight - wave).coerceIn(48, 255)
                }
            }
        }
    }

    companion object {
        fun loadFromWad(archive: WadArchive, mapName: String): LevelMap {
            val vertBytes = archive.getMapLump(mapName, "VERTEXES") ?: ByteArray(0)
            val sectorBytes = archive.getMapLump(mapName, "SECTORS") ?: ByteArray(0)
            val sideBytes = archive.getMapLump(mapName, "SIDEDEFS") ?: ByteArray(0)
            val lineBytes = archive.getMapLump(mapName, "LINEDEFS") ?: ByteArray(0)
            val segBytes = archive.getMapLump(mapName, "SEGS") ?: ByteArray(0)
            val ssBytes = archive.getMapLump(mapName, "SSECTORS") ?: ByteArray(0)
            val nodeBytes = archive.getMapLump(mapName, "NODES") ?: ByteArray(0)
            val thingBytes = archive.getMapLump(mapName, "THINGS") ?: ByteArray(0)

            val vertices = ArrayList<Vertex>(vertBytes.size / 4)
            val vBuf = ByteBuffer.wrap(vertBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until vertBytes.size / 4) {
                val x = vBuf.getShort(i * 4).toInt()
                val y = vBuf.getShort(i * 4 + 2).toInt()
                vertices.add(Vertex(FixedMath.fromInt(x), FixedMath.fromInt(y)))
            }

            val sectors = ArrayList<Sector>(sectorBytes.size / 26)
            val sBuf = ByteBuffer.wrap(sectorBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sectorBytes.size / 26) {
                val ofs = i * 26
                val floorH = FixedMath.fromInt(sBuf.getShort(ofs).toInt())
                val ceilH = FixedMath.fromInt(sBuf.getShort(ofs + 2).toInt())
                val floorPic = WadParser.readLumpName(sectorBytes, ofs + 4)
                val ceilPic = WadParser.readLumpName(sectorBytes, ofs + 12)
                val light = sBuf.getShort(ofs + 20).toInt() and 0xFFFF
                val special = sBuf.getShort(ofs + 22).toInt()
                val tag = sBuf.getShort(ofs + 24).toInt()
                sectors.add(Sector(i, floorH, ceilH, floorPic, ceilPic, light, light, special, tag))
            }

            val sideDefs = ArrayList<SideDef>(sideBytes.size / 30)
            val sdBuf = ByteBuffer.wrap(sideBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until sideBytes.size / 30) {
                val ofs = i * 30
                val texOfs = FixedMath.fromInt(sdBuf.getShort(ofs).toInt())
                val rowOfs = FixedMath.fromInt(sdBuf.getShort(ofs + 2).toInt())
                val top = WadParser.readLumpName(sideBytes, ofs + 4)
                val bot = WadParser.readLumpName(sideBytes, ofs + 12)
                val mid = WadParser.readLumpName(sideBytes, ofs + 20)
                val secIdx = (sdBuf.getShort(ofs + 28).toInt() and 0xFFFF).coerceIn(0, max(0, sectors.lastIndex))
                sideDefs.add(SideDef(texOfs, rowOfs, top, bot, mid, secIdx))
            }

            val lineDefs = ArrayList<LineDef>(lineBytes.size / 14)
            val ldBuf = ByteBuffer.wrap(lineBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until lineBytes.size / 14) {
                val ofs = i * 14
                val v1 = ldBuf.getShort(ofs).toInt() and 0xFFFF
                val v2 = ldBuf.getShort(ofs + 2).toInt() and 0xFFFF
                val flags = ldBuf.getShort(ofs + 4).toInt() and 0xFFFF
                val special = ldBuf.getShort(ofs + 6).toInt()
                val tag = ldBuf.getShort(ofs + 8).toInt()
                val right = ldBuf.getShort(ofs + 10).toInt() // -1 if none
                val left = ldBuf.getShort(ofs + 12).toInt()
                lineDefs.add(LineDef(i, v1, v2, flags, special, tag, right, left))
            }

            val segs = ArrayList<Seg>(segBytes.size / 12)
            val segBuf = ByteBuffer.wrap(segBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until segBytes.size / 12) {
                val ofs = i * 12
                val v1 = segBuf.getShort(ofs).toInt() and 0xFFFF
                val v2 = segBuf.getShort(ofs + 2).toInt() and 0xFFFF
                val ang16 = segBuf.getShort(ofs + 4).toInt() and 0xFFFF
                val ldIdx = segBuf.getShort(ofs + 6).toInt() and 0xFFFF
                val side = segBuf.getShort(ofs + 8).toInt() and 0xFFFF
                val offset = FixedMath.fromInt(segBuf.getShort(ofs + 10).toInt())
                segs.add(Seg(v1, v2, (ang16.toUInt() shl 16), ldIdx, side, offset))
            }

            val subSectors = ArrayList<SubSector>(ssBytes.size / 4)
            val ssBuf = ByteBuffer.wrap(ssBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until ssBytes.size / 4) {
                val ofs = i * 4
                val numSegs = ssBuf.getShort(ofs).toInt() and 0xFFFF
                val firstSeg = ssBuf.getShort(ofs + 2).toInt() and 0xFFFF
                val firstSegObj = segs.getOrNull(firstSeg)
                val secIdx = if (firstSegObj != null) {
                    val ld = lineDefs.getOrNull(firstSegObj.linedefIndex)
                    val sdIdx = if (ld != null) {
                        if (firstSegObj.side == 0) ld.frontSide else ld.backSide
                    } else 0
                    sideDefs.getOrNull(sdIdx)?.sectorIndex ?: 0
                } else 0
                subSectors.add(SubSector(secIdx, numSegs, firstSeg))
            }

            val nodes = ArrayList<BspNode>(nodeBytes.size / 28)
            val nBuf = ByteBuffer.wrap(nodeBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until nodeBytes.size / 28) {
                val ofs = i * 28
                val x = FixedMath.fromInt(nBuf.getShort(ofs).toInt())
                val y = FixedMath.fromInt(nBuf.getShort(ofs + 2).toInt())
                val dx = FixedMath.fromInt(nBuf.getShort(ofs + 4).toInt())
                val dy = FixedMath.fromInt(nBuf.getShort(ofs + 6).toInt())
                val rightChild = nBuf.getShort(ofs + 24).toInt() and 0xFFFF
                val leftChild = nBuf.getShort(ofs + 26).toInt() and 0xFFFF
                nodes.add(BspNode(x, y, dx, dy, rightChild, leftChild))
            }

            val things = ArrayList<MapThing>(thingBytes.size / 10)
            val tBuf = ByteBuffer.wrap(thingBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until thingBytes.size / 10) {
                val ofs = i * 10
                val x = FixedMath.fromInt(tBuf.getShort(ofs).toInt())
                val y = FixedMath.fromInt(tBuf.getShort(ofs + 2).toInt())
                val ang = tBuf.getShort(ofs + 4).toInt()
                val type = tBuf.getShort(ofs + 6).toInt()
                val opts = tBuf.getShort(ofs + 8).toInt() and 0xFFFF
                things.add(MapThing(x, y, ang, type, opts))
            }

            return LevelMap(
                mapName = mapName,
                vertices = vertices,
                sectors = sectors,
                sideDefs = sideDefs,
                lineDefs = lineDefs,
                segs = segs,
                subSectors = subSectors,
                nodes = nodes,
                things = things
            )
        }
    }
}
