package com.example.doomport.wad

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Generates valid DOOM BSP trees (NODES, SSECTORS, SEGS) and BLOCKMAP/REJECT lumps
 * from convex sector/linedef geometry for the built-in Freedoom-compatible Demo IWAD.
 */
object BspBuilder {

    data class InputVertex(val x: Int, val y: Int)

    data class InputSector(
        val floorHeight: Int,
        val ceilingHeight: Int,
        val floorPic: String,
        val ceilingPic: String,
        val lightLevel: Int,
        val special: Int = 0,
        val tag: Int = 0
    )

    data class InputSideDef(
        val xOffset: Int = 0,
        val yOffset: Int = 0,
        val topTexture: String = "-",
        val bottomTexture: String = "-",
        val midTexture: String = "-",
        val sectorIndex: Int
    )

    data class InputLineDef(
        val v1: Int,
        val v2: Int,
        val flags: Int,
        val special: Int = 0,
        val tag: Int = 0,
        val rightSide: Int,
        val leftSide: Int = -1
    )

    data class InputThing(
        val x: Int,
        val y: Int,
        val angleDeg: Int,
        val type: Int,
        val options: Int = 7 // easy | medium | hard
    )

    data class CompiledMapLumps(
        val things: ByteArray,
        val linedefs: ByteArray,
        val sidedefs: ByteArray,
        val vertexes: ByteArray,
        val segs: ByteArray,
        val ssectors: ByteArray,
        val nodes: ByteArray,
        val sectors: ByteArray,
        val reject: ByteArray,
        val blockmap: ByteArray
    )

    private data class SegWork(
        val v1: Int,
        val v2: Int,
        val angleBam16: Int,
        val linedefIdx: Int,
        val side: Int, // 0 = front, 1 = back
        val offset: Int
    )

    private data class SubSectorOut(val numSegs: Int, val firstSeg: Int)
    private data class NodeOut(
        val x: Int,
        val y: Int,
        val dx: Int,
        val dy: Int,
        val rightBbox: IntArray, // top, bottom, left, right
        val leftBbox: IntArray,
        val rightChild: Int,
        val leftChild: Int
    )

    fun compile(
        verticesInput: List<InputVertex>,
        sectors: List<InputSector>,
        sideDefs: List<InputSideDef>,
        lineDefs: List<InputLineDef>,
        things: List<InputThing>
    ): CompiledMapLumps {
        val vertices = verticesInput.toMutableList()
        val initialSegs = ArrayList<SegWork>()
        for ((idx, ld) in lineDefs.withIndex()) {
            val a = vertices[ld.v1]
            val b = vertices[ld.v2]
            val angFront = doomAngle16(a.x, a.y, b.x, b.y)
            initialSegs.add(SegWork(ld.v1, ld.v2, angFront, idx, 0, 0))
            if (ld.leftSide >= 0) {
                val angBack = doomAngle16(b.x, b.y, a.x, a.y)
                initialSegs.add(SegWork(ld.v2, ld.v1, angBack, idx, 1, 0))
            }
        }

        val finalSegs = ArrayList<SegWork>()
        val subSectors = ArrayList<SubSectorOut>()
        val nodes = ArrayList<NodeOut>()

        fun buildNode(segList: List<SegWork>): Int {
            if (segList.isEmpty()) {
                val ssIdx = subSectors.size
                subSectors.add(SubSectorOut(0, finalSegs.size))
                return ssIdx or 0x8000
            }
            if (isConvexOrLeaf(segList, vertices)) {
                val first = finalSegs.size
                finalSegs.addAll(segList)
                val ssIdx = subSectors.size
                subSectors.add(SubSectorOut(segList.size, first))
                return ssIdx or 0x8000
            }

            val splitter = chooseSplitter(segList, vertices)
            if (splitter == null) {
                val first = finalSegs.size
                finalSegs.addAll(segList)
                val ssIdx = subSectors.size
                subSectors.add(SubSectorOut(segList.size, first))
                return ssIdx or 0x8000
            }

            val p1 = vertices[splitter.v1]
            val p2 = vertices[splitter.v2]
            val px = p1.x
            val py = p1.y
            val pdx = p2.x - p1.x
            val pdy = p2.y - p1.y

            val rightSegs = ArrayList<SegWork>()
            val leftSegs = ArrayList<SegWork>()

            for (seg in segList) {
                val sv1 = vertices[seg.v1]
                val sv2 = vertices[seg.v2]
                val d1 = cross(px, py, pdx, pdy, sv1.x, sv1.y)
                val d2 = cross(px, py, pdx, pdy, sv2.x, sv2.y)

                when {
                    d1 >= 0 && d2 >= 0 -> {
                        // Coincident segs stay on right if same direction, else left
                        if (d1 == 0L && d2 == 0L) {
                            val dot = (sv2.x - sv1.x).toLong() * pdx + (sv2.y - sv1.y).toLong() * pdy
                            if (dot >= 0) rightSegs.add(seg) else leftSegs.add(seg)
                        } else {
                            rightSegs.add(seg)
                        }
                    }
                    d1 <= 0 && d2 <= 0 -> leftSegs.add(seg)
                    else -> {
                        // Split seg at intersection
                        val denom = (d1 - d2).toDouble()
                        val t = (d1.toDouble() / denom).coerceIn(0.001, 0.999)
                        val ix = (sv1.x + (sv2.x - sv1.x) * t).roundToInt()
                        val iy = (sv1.y + (sv2.y - sv1.y) * t).roundToInt()
                        val splitIdx = vertices.size
                        vertices.add(InputVertex(ix, iy))
                        val lenFirst = hypot((ix - sv1.x).toDouble(), (iy - sv1.y).toDouble()).roundToInt()
                        val firstHalf = seg.copy(v2 = splitIdx)
                        val secondHalf = seg.copy(v1 = splitIdx, offset = seg.offset + lenFirst)
                        if (d1 > 0) {
                            rightSegs.add(firstHalf)
                            leftSegs.add(secondHalf)
                        } else {
                            leftSegs.add(firstHalf)
                            rightSegs.add(secondHalf)
                        }
                    }
                }
            }

            if (rightSegs.isEmpty() || leftSegs.isEmpty()) {
                val first = finalSegs.size
                finalSegs.addAll(segList)
                val ssIdx = subSectors.size
                subSectors.add(SubSectorOut(segList.size, first))
                return ssIdx or 0x8000
            }

            val rightChild = buildNode(rightSegs)
            val leftChild = buildNode(leftSegs)
            val rBox = computeBbox(rightSegs, vertices)
            val lBox = computeBbox(leftSegs, vertices)

            val nodeIdx = nodes.size
            nodes.add(NodeOut(px, py, pdx, pdy, rBox, lBox, rightChild, leftChild))
            return nodeIdx
        }

        buildNode(initialSegs)

        return CompiledMapLumps(
            things = serializeThings(things),
            linedefs = serializeLineDefs(lineDefs),
            sidedefs = serializeSideDefs(sideDefs),
            vertexes = serializeVertices(vertices),
            segs = serializeSegs(finalSegs),
            ssectors = serializeSubSectors(subSectors),
            nodes = serializeNodes(nodes),
            sectors = serializeSectors(sectors),
            reject = ByteArray(((sectors.size * sectors.size) + 7) / 8),
            blockmap = buildBlockmap(vertices, lineDefs)
        )
    }

    private fun cross(px: Int, py: Int, dx: Int, dy: Int, x: Int, y: Int): Long {
        // Doom side convention: right side is negative or positive?
        // In Doom R_PointOnSide: left = (dx*(y-py) - dy*(x-px))
        // Here we define > 0 as front/right, < 0 as back/left consistently for seg direction v1->v2.
        return dx.toLong() * (py - y).toLong() - dy.toLong() * (px - x).toLong()
    }

    private fun isConvexOrLeaf(segs: List<SegWork>, vertices: List<InputVertex>): Boolean {
        if (segs.size <= 1) return true
        for (candidate in segs) {
            val p1 = vertices[candidate.v1]
            val p2 = vertices[candidate.v2]
            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            for (other in segs) {
                val o1 = vertices[other.v1]
                val o2 = vertices[other.v2]
                val c1 = cross(p1.x, p1.y, dx, dy, o1.x, o1.y)
                val c2 = cross(p1.x, p1.y, dx, dy, o2.x, o2.y)
                if (c1 < -2 || c2 < -2) return false
            }
        }
        return true
    }

    private fun chooseSplitter(segs: List<SegWork>, vertices: List<InputVertex>): SegWork? {
        var best: SegWork? = null
        var bestScore = Int.MAX_VALUE
        for (cand in segs) {
            val p1 = vertices[cand.v1]
            val p2 = vertices[cand.v2]
            val dx = p2.x - p1.x
            val dy = p2.y - p1.y
            if (dx == 0 && dy == 0) continue
            var left = 0
            var right = 0
            var splits = 0
            for (other in segs) {
                val o1 = vertices[other.v1]
                val o2 = vertices[other.v2]
                val d1 = cross(p1.x, p1.y, dx, dy, o1.x, o1.y)
                val d2 = cross(p1.x, p1.y, dx, dy, o2.x, o2.y)
                when {
                    d1 >= 0 && d2 >= 0 -> right++
                    d1 <= 0 && d2 <= 0 -> left++
                    else -> {
                        splits++
                        left++
                        right++
                    }
                }
            }
            if (left > 0 && right > 0) {
                val score = kotlin.math.abs(left - right) + splits * 8
                if (score < bestScore) {
                    bestScore = score
                    best = cand
                }
            }
        }
        return best
    }

    private fun computeBbox(segs: List<SegWork>, vertices: List<InputVertex>): IntArray {
        var top = Int.MIN_VALUE
        var bottom = Int.MAX_VALUE
        var left = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        for (s in segs) {
            for (vi in intArrayOf(s.v1, s.v2)) {
                val v = vertices[vi]
                top = max(top, v.y)
                bottom = min(bottom, v.y)
                left = min(left, v.x)
                right = max(right, v.x)
            }
        }
        return intArrayOf(top, bottom, left, right)
    }

    private fun doomAngle16(x1: Int, y1: Int, x2: Int, y2: Int): Int {
        val rad = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val norm = ((rad % (2.0 * Math.PI)) + (2.0 * Math.PI)) % (2.0 * Math.PI)
        return ((norm / (2.0 * Math.PI)) * 65536.0).roundToInt() and 0xFFFF
    }

    private fun serializeThings(things: List<InputThing>): ByteArray {
        val buf = ByteBuffer.allocate(things.size * 10).order(ByteOrder.LITTLE_ENDIAN)
        for (t in things) {
            buf.putShort(t.x.toShort())
            buf.putShort(t.y.toShort())
            buf.putShort(t.angleDeg.toShort())
            buf.putShort(t.type.toShort())
            buf.putShort(t.options.toShort())
        }
        return buf.array()
    }

    private fun serializeLineDefs(lines: List<InputLineDef>): ByteArray {
        val buf = ByteBuffer.allocate(lines.size * 14).order(ByteOrder.LITTLE_ENDIAN)
        for (l in lines) {
            buf.putShort(l.v1.toShort())
            buf.putShort(l.v2.toShort())
            buf.putShort(l.flags.toShort())
            buf.putShort(l.special.toShort())
            buf.putShort(l.tag.toShort())
            buf.putShort(l.rightSide.toShort())
            buf.putShort(l.leftSide.toShort())
        }
        return buf.array()
    }

    private fun serializeSideDefs(sides: List<InputSideDef>): ByteArray {
        val buf = ByteBuffer.allocate(sides.size * 30).order(ByteOrder.LITTLE_ENDIAN)
        for (s in sides) {
            buf.putShort(s.xOffset.toShort())
            buf.putShort(s.yOffset.toShort())
            putName8(buf, s.topTexture)
            putName8(buf, s.bottomTexture)
            putName8(buf, s.midTexture)
            buf.putShort(s.sectorIndex.toShort())
        }
        return buf.array()
    }

    private fun serializeVertices(verts: List<InputVertex>): ByteArray {
        val buf = ByteBuffer.allocate(verts.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in verts) {
            buf.putShort(v.x.toShort())
            buf.putShort(v.y.toShort())
        }
        return buf.array()
    }

    private fun serializeSegs(segs: List<SegWork>): ByteArray {
        val buf = ByteBuffer.allocate(segs.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        for (s in segs) {
            buf.putShort(s.v1.toShort())
            buf.putShort(s.v2.toShort())
            buf.putShort(s.angleBam16.toShort())
            buf.putShort(s.linedefIdx.toShort())
            buf.putShort(s.side.toShort())
            buf.putShort(s.offset.toShort())
        }
        return buf.array()
    }

    private fun serializeSubSectors(ssectors: List<SubSectorOut>): ByteArray {
        val buf = ByteBuffer.allocate(ssectors.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (ss in ssectors) {
            buf.putShort(ss.numSegs.toShort())
            buf.putShort(ss.firstSeg.toShort())
        }
        return buf.array()
    }

    private fun serializeNodes(nodes: List<NodeOut>): ByteArray {
        val buf = ByteBuffer.allocate(nodes.size * 28).order(ByteOrder.LITTLE_ENDIAN)
        for (n in nodes) {
            buf.putShort(n.x.toShort())
            buf.putShort(n.y.toShort())
            buf.putShort(n.dx.toShort())
            buf.putShort(n.dy.toShort())
            for (v in n.rightBbox) buf.putShort(v.toShort())
            for (v in n.leftBbox) buf.putShort(v.toShort())
            buf.putShort(n.rightChild.toShort())
            buf.putShort(n.leftChild.toShort())
        }
        return buf.array()
    }

    private fun serializeSectors(sectors: List<InputSector>): ByteArray {
        val buf = ByteBuffer.allocate(sectors.size * 26).order(ByteOrder.LITTLE_ENDIAN)
        for (s in sectors) {
            buf.putShort(s.floorHeight.toShort())
            buf.putShort(s.ceilingHeight.toShort())
            putName8(buf, s.floorPic)
            putName8(buf, s.ceilingPic)
            buf.putShort(s.lightLevel.toShort())
            buf.putShort(s.special.toShort())
            buf.putShort(s.tag.toShort())
        }
        return buf.array()
    }

    private fun buildBlockmap(vertices: List<InputVertex>, lines: List<InputLineDef>): ByteArray {
        if (vertices.isEmpty()) return ByteArray(8)
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        for (v in vertices) {
            minX = min(minX, v.x)
            minY = min(minY, v.y)
            maxX = max(maxX, v.x)
            maxY = max(maxY, v.y)
        }
        val cols = (((maxX - minX) / 128) + 1).coerceAtLeast(1)
        val rows = (((maxY - minY) / 128) + 1).coerceAtLeast(1)
        val blocks = Array(cols * rows) { ArrayList<Int>() }

        for ((idx, ld) in lines.withIndex()) {
            val a = vertices[ld.v1]
            val b = vertices[ld.v2]
            val lx0 = ((min(a.x, b.x) - minX) / 128).coerceIn(0, cols - 1)
            val lx1 = ((max(a.x, b.x) - minX) / 128).coerceIn(0, cols - 1)
            val ly0 = ((min(a.y, b.y) - minY) / 128).coerceIn(0, rows - 1)
            val ly1 = ((max(a.y, b.y) - minY) / 128).coerceIn(0, rows - 1)
            for (by in ly0..ly1) {
                for (bx in lx0..lx1) {
                    blocks[by * cols + bx].add(idx)
                }
            }
        }

        val out = ByteArrayOutputStream()
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        val headerWords = 4 + cols * rows
        var curWord = headerWords
        val offsets = IntArray(cols * rows)
        for (i in blocks.indices) {
            offsets[i] = curWord
            curWord += 2 + blocks[i].size // 0x0000 start + lines + 0xFFFF end
        }

        writeShortLE(minX)
        writeShortLE(minY)
        writeShortLE(cols)
        writeShortLE(rows)
        for (o in offsets) writeShortLE(o)
        for (blk in blocks) {
            writeShortLE(0)
            for (lineIdx in blk) writeShortLE(lineIdx)
            writeShortLE(-1)
        }
        return out.toByteArray()
    }

    private fun putName8(buf: ByteBuffer, name: String) {
        val bytes = name.uppercase().toByteArray(Charsets.US_ASCII)
        for (i in 0 until 8) {
            buf.put(if (i < bytes.size) bytes[i] else 0)
        }
    }
}
