package com.example.doomport.engine

/**
 * 16.16 fixed-point arithmetic matching original id Software DOOM m_fixed.c.
 */
object FixedMath {
    const val FRACBITS = 16
    const val FRACUNIT = 1 shl FRACBITS // 65536
    const val MAP_UNIT = FRACUNIT

    inline fun fromInt(v: Int): Int = v shl FRACBITS
    inline fun toInt(v: Int): Int = v shr FRACBITS
    inline fun fromFloat(v: Float): Int = (v * FRACUNIT).toInt()
    inline fun toFloat(v: Int): Float = v.toFloat() / FRACUNIT.toFloat()
    inline fun fromDouble(v: Double): Int = (v * FRACUNIT).toInt()
    inline fun toDouble(v: Int): Double = v.toDouble() / FRACUNIT.toDouble()

    fun mul(a: Int, b: Int): Int {
        return ((a.toLong() * b.toLong()) shr FRACBITS).toInt()
    }

    fun div(a: Int, b: Int): Int {
        if ((kotlin.math.abs(a.toLong()) shr 14) >= kotlin.math.abs(b.toLong())) {
            return if ((a xor b) < 0) Int.MIN_VALUE else Int.MAX_VALUE
        }
        return (((a.toLong()) shl FRACBITS) / b.toLong()).toInt()
    }

    fun approxDist(dx: Int, dy: Int): Int {
        val adx = kotlin.math.abs(dx)
        val ady = kotlin.math.abs(dy)
        return if (adx < ady) adx + ady - (adx shr 1) else adx + ady - (ady shr 1)
    }
}
