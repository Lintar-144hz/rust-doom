package com.example.doomport.engine

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * 32-bit Binary Angle Measurement (BAM) and trigonometric lookup tables
 * matching DOOM tables.c / tables.h.
 */
object AngleTables {
    const val FINEANGLES = 8192
    const val FINEMASK = FINEANGLES - 1
    const val ANGLETOFINESHIFT = 19

    const val ANG45: Long = 0x20000000L
    const val ANG90: Long = 0x40000000L
    const val ANG180: Long = 0x80000000L
    const val ANG270: Long = 0xC0000000L
    const val ANGLE_MASK: Long = 0xFFFFFFFFL

    val fineSine: IntArray = IntArray(5 * FINEANGLES / 4)
    val fineTangent: IntArray = IntArray(FINEANGLES / 2)

    init {
        for (i in fineSine.indices) {
            val rad = (i.toDouble() + 0.5) * (2.0 * PI / FINEANGLES)
            fineSine[i] = (sin(rad) * FixedMath.FRACUNIT).toInt()
        }
        for (i in 0 until FINEANGLES / 2) {
            val rad = (i.toDouble() - FINEANGLES / 4.0 + 0.5) * (2.0 * PI / FINEANGLES)
            val t = tan(rad)
            val clamped = t.coerceIn(-32767.0, 32767.0)
            fineTangent[i] = (clamped * FixedMath.FRACUNIT).toInt()
        }
    }

    inline fun fineSin(fineIndex: Int): Int = fineSine[fineIndex and FINEMASK]

    inline fun fineCos(fineIndex: Int): Int = fineSine[(fineIndex + FINEANGLES / 4) and FINEMASK]

    inline fun bamToFine(bam: UInt): Int = (bam shr ANGLETOFINESHIFT).toInt() and FINEMASK

    fun bamToRadians(bam: UInt): Double {
        return (bam.toDouble() / 4294967296.0) * (2.0 * PI)
    }

    fun radiansToBam(rad: Double): UInt {
        val norm = ((rad % (2.0 * PI)) + (2.0 * PI)) % (2.0 * PI)
        return ((norm / (2.0 * PI)) * 4294967296.0).toLong().toUInt()
    }

    fun pointToAngle(x1: Int, y1: Int, x2: Int, y2: Int): UInt {
        val dx = (x2 - x1).toDouble()
        val dy = (y2 - y1).toDouble()
        if (dx == 0.0 && dy == 0.0) return 0u
        return radiansToBam(atan2(dy, dx))
    }

    fun bamCos(bam: UInt): Double = cos(bamToRadians(bam))
    fun bamSin(bam: UInt): Double = sin(bamToRadians(bam))
}
