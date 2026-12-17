package com.example.doomport.physics

import com.example.doomport.ai.Mobj
import com.example.doomport.engine.AngleTables
import com.example.doomport.engine.FixedMath
import com.example.doomport.world.LevelMap
import com.example.doomport.world.LineDef
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class MoveCheckResult(
    val allowed: Boolean,
    val floorZ: Int,
    val ceilingZ: Int,
    val dropoffZ: Int,
    val hitLine: LineDef? = null
)

data class HitscanResult(
    val hitX: Int,
    val hitY: Int,
    val hitZ: Int,
    val hitMobj: Mobj?,
    val hitLine: LineDef?,
    val distance: Int
)

/**
 * DOOM collision detection, wall sliding, hitscan raycasting, and line-of-sight checks.
 */
object CollisionSystem {

    private const val MAX_STEP_HEIGHT = 24 * FixedMath.FRACUNIT

    fun checkPosition(
        map: LevelMap,
        mobjs: List<Mobj>,
        mover: Mobj?,
        x: Int,
        y: Int,
        radius: Int,
        height: Int,
        isMissile: Boolean = false
    ): MoveCheckResult {
        val sec = map.sectorAt(x, y)
        var floorZ = sec.floorHeight
        var ceilingZ = sec.ceilingHeight
        var dropoffZ = floorZ
        var blocked = false
        var hitLine: LineDef? = null

        val boxLeft = x - radius
        val boxRight = x + radius
        val boxBottom = y - radius
        val boxTop = y + radius

        for (ld in map.lineDefs) {
            val v1 = map.vertices[ld.v1]
            val v2 = map.vertices[ld.v2]
            if (max(v1.x, v2.x) < boxLeft || min(v1.x, v2.x) > boxRight ||
                max(v1.y, v2.y) < boxBottom || min(v1.y, v2.y) > boxTop
            ) continue

            if (!boxIntersectsSegment(boxLeft, boxBottom, boxRight, boxTop, v1.x, v1.y, v2.x, v2.y)) {
                continue
            }

            if (ld.backSide < 0 || (ld.flags and LineDef.ML_TWOSIDED) == 0) {
                blocked = true
                hitLine = ld
                break
            }

            if ((ld.flags and LineDef.ML_BLOCKING) != 0) {
                blocked = true
                hitLine = ld
                break
            }

            if (mover != null && !mover.isPlayer && !isMissile && (ld.flags and LineDef.ML_BLOCKMONSTERS) != 0) {
                blocked = true
                hitLine = ld
                break
            }

            val frontSec = map.sectors[map.sideDefs[ld.frontSide].sectorIndex]
            val backSec = map.sectors[map.sideDefs[ld.backSide].sectorIndex]
            val openTop = min(frontSec.ceilingHeight, backSec.ceilingHeight)
            val openBottom = max(frontSec.floorHeight, backSec.floorHeight)
            val lowFloor = min(frontSec.floorHeight, backSec.floorHeight)

            if (openTop < ceilingZ) ceilingZ = openTop
            if (openBottom > floorZ) floorZ = openBottom
            if (lowFloor < dropoffZ) dropoffZ = lowFloor

            if (openTop - openBottom < height) {
                blocked = true
                hitLine = ld
                break
            }
        }

        if (!blocked && mover != null) {
            for (other in mobjs) {
                if (other === mover || !other.alive || !other.solid) continue
                val blockDist = radius + other.radius
                if (abs(x - other.x) < blockDist && abs(y - other.y) < blockDist) {
                    if (isMissile && other === mover.owner) continue
                    blocked = true
                    break
                }
            }
        }

        return MoveCheckResult(!blocked, floorZ, ceilingZ, dropoffZ, hitLine)
    }

    fun tryMove(
        map: LevelMap,
        mobjs: List<Mobj>,
        mover: Mobj,
        newX: Int,
        newY: Int
    ): MoveCheckResult {
        val check = checkPosition(
            map = map,
            mobjs = mobjs,
            mover = mover,
            x = newX,
            y = newY,
            radius = mover.radius,
            height = mover.height,
            isMissile = mover.isMissile
        )
        if (!check.allowed) return check

        if (!mover.isMissile && !mover.floating) {
            if (check.ceilingZ - check.floorZ < mover.height) {
                return check.copy(allowed = false)
            }
            if (check.floorZ - mover.z > MAX_STEP_HEIGHT) {
                return check.copy(allowed = false)
            }
            if (!mover.isPlayer && check.floorZ - check.dropoffZ > MAX_STEP_HEIGHT) {
                return check.copy(allowed = false)
            }
        }

        mover.x = newX
        mover.y = newY
        mover.floorZ = check.floorZ
        mover.ceilingZ = check.ceilingZ
        return check
    }

    fun slideMove(
        map: LevelMap,
        mobjs: List<Mobj>,
        mover: Mobj,
        dx: Int,
        dy: Int
    ) {
        if (tryMove(map, mobjs, mover, mover.x + dx, mover.y + dy).allowed) return
        // Axis-separated slide fallback (matching P_SlideMove intent smoothly)
        if (dx != 0) tryMove(map, mobjs, mover, mover.x + dx, mover.y)
        if (dy != 0) tryMove(map, mobjs, mover, mover.x, mover.y + dy)
    }

    fun checkSight(map: LevelMap, x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int): Boolean {
        val dx = FixedMath.toDouble(x2 - x1)
        val dy = FixedMath.toDouble(y2 - y1)
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < 1.0) return true

        for (ld in map.lineDefs) {
            val v1 = map.vertices[ld.v1]
            val v2 = map.vertices[ld.v2]
            val t = segmentIntersectT(x1, y1, x2, y2, v1.x, v1.y, v2.x, v2.y) ?: continue
            if (ld.backSide < 0 || (ld.flags and LineDef.ML_TWOSIDED) == 0) return false
            val fSec = map.sectors[map.sideDefs[ld.frontSide].sectorIndex]
            val bSec = map.sectors[map.sideDefs[ld.backSide].sectorIndex]
            val openTop = min(fSec.ceilingHeight, bSec.ceilingHeight)
            val openBot = max(fSec.floorHeight, bSec.floorHeight)
            if (openTop <= openBot) return false
            val zAt = z1 + ((z2 - z1) * t).toInt()
            if (zAt < openBot || zAt > openTop) return false
        }
        return true
    }

    fun lineAttack(
        map: LevelMap,
        mobjs: List<Mobj>,
        shooter: Mobj,
        angleBam: UInt,
        rangeUnits: Int = 2048
    ): HitscanResult {
        val cos = AngleTables.bamCos(angleBam)
        val sin = AngleTables.bamSin(angleBam)
        val endX = shooter.x + FixedMath.fromDouble(cos * rangeUnits)
        val endY = shooter.y + FixedMath.fromDouble(sin * rangeUnits)
        val startZ = shooter.z + shooter.height * 2 / 3

        var bestT = 1.0
        var bestLine: LineDef? = null
        var bestMobj: Mobj? = null

        for (ld in map.lineDefs) {
            val v1 = map.vertices[ld.v1]
            val v2 = map.vertices[ld.v2]
            val t = segmentIntersectT(shooter.x, shooter.y, endX, endY, v1.x, v1.y, v2.x, v2.y) ?: continue
            if (t >= bestT) continue
            if (ld.backSide < 0 || (ld.flags and LineDef.ML_TWOSIDED) == 0) {
                bestT = t
                bestLine = ld
            } else {
                val fSec = map.sectors[map.sideDefs[ld.frontSide].sectorIndex]
                val bSec = map.sectors[map.sideDefs[ld.backSide].sectorIndex]
                val openTop = min(fSec.ceilingHeight, bSec.ceilingHeight)
                val openBot = max(fSec.floorHeight, bSec.floorHeight)
                if (openTop <= openBot || startZ < openBot || startZ > openTop) {
                    bestT = t
                    bestLine = ld
                }
            }
        }

        // Check shootable mobjs along ray
        for (m in mobjs) {
            if (m === shooter || !m.alive || !m.shootable) continue
            val t = rayCircleT(shooter.x, shooter.y, endX, endY, m.x, m.y, m.radius) ?: continue
            if (t < bestT) {
                if (startZ in (m.z - 8 * FixedMath.FRACUNIT)..(m.z + m.height + 12 * FixedMath.FRACUNIT)) {
                    bestT = t
                    bestMobj = m
                    bestLine = null
                }
            }
        }

        val hitX = shooter.x + ((endX - shooter.x) * bestT).toInt()
        val hitY = shooter.y + ((endY - shooter.y) * bestT).toInt()
        val dist = FixedMath.fromDouble(bestT * rangeUnits)
        return HitscanResult(hitX, hitY, startZ, bestMobj, bestLine, dist)
    }

    fun findUseLine(map: LevelMap, x: Int, y: Int, angleBam: UInt): LineDef? {
        val reach = 64.0
        val endX = x + FixedMath.fromDouble(AngleTables.bamCos(angleBam) * reach)
        val endY = y + FixedMath.fromDouble(AngleTables.bamSin(angleBam) * reach)
        var bestT = 1.0
        var bestLine: LineDef? = null
        for (ld in map.lineDefs) {
            if (ld.special == 0) continue
            val v1 = map.vertices[ld.v1]
            val v2 = map.vertices[ld.v2]
            val t = segmentIntersectT(x, y, endX, endY, v1.x, v1.y, v2.x, v2.y) ?: continue
            if (t < bestT) {
                bestT = t
                bestLine = ld
            }
        }
        return bestLine
    }

    private fun boxIntersectsSegment(
        left: Int, bottom: Int, right: Int, top: Int,
        x1: Int, y1: Int, x2: Int, y2: Int
    ): Boolean {
        val dx = (x2 - x1).toLong()
        val dy = (y2 - y1).toLong()
        fun side(px: Int, py: Int): Int {
            val c = dx * (py - y1).toLong() - dy * (px - x1).toLong()
            return if (c > 0) 1 else if (c < 0) -1 else 0
        }
        val s1 = side(left, bottom)
        val s2 = side(right, bottom)
        val s3 = side(right, top)
        val s4 = side(left, top)
        return !(s1 == s2 && s2 == s3 && s3 == s4 && s1 != 0)
    }

    fun segmentIntersectT(
        ax: Int, ay: Int, bx: Int, by: Int,
        cx: Int, cy: Int, dx: Int, dy: Int
    ): Double? {
        val rdx = (bx - ax).toDouble()
        val rdy = (by - ay).toDouble()
        val sdx = (dx - cx).toDouble()
        val sdy = (dy - cy).toDouble()
        val denom = rdx * sdy - rdy * sdx
        if (abs(denom) < 1e-6) return null
        val qpx = (cx - ax).toDouble()
        val qpy = (cy - ay).toDouble()
        val t = (qpx * sdy - qpy * sdx) / denom
        val u = (qpx * rdy - qpy * rdx) / denom
        return if (t in 0.0..1.0 && u in 0.0..1.0) t else null
    }

    private fun rayCircleT(
        ax: Int, ay: Int, bx: Int, by: Int,
        cx: Int, cy: Int, radius: Int
    ): Double? {
        val dx = (bx - ax).toDouble()
        val dy = (by - ay).toDouble()
        val fx = (ax - cx).toDouble()
        val fy = (ay - cy).toDouble()
        val a = dx * dx + dy * dy
        if (a < 1.0) return null
        val b = 2.0 * (fx * dx + fy * dy)
        val c = fx * fx + fy * fy - radius.toDouble() * radius.toDouble()
        val disc = b * b - 4.0 * a * c
        if (disc < 0.0) return null
        val t = (-b - sqrt(disc)) / (2.0 * a)
        return if (t in 0.0..1.0) t else null
    }
}
