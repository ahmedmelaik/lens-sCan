package com.lensscan.app.core

import java.util.stream.IntStream

/** A picture as packed ARGB numbers. Plain Kotlin, so everything in this package can be tested without a phone. */
class Frame(val px: IntArray, val w: Int, val h: Int)

/** Corners in the order top left, top right, bottom right, bottom left; x and y run 0..1 over the picture. */
data class Quad(val pts: List<Float>) {
    fun x(i: Int) = pts[i * 2]

    fun y(i: Int) = pts[i * 2 + 1]

    fun with(i: Int, x: Float, y: Float) = Quad(pts.toMutableList().also { it[i * 2] = x.coerceIn(0f, 1f); it[i * 2 + 1] = y.coerceIn(0f, 1f) })

    /** Largest distance any corner moved. */
    fun moved(o: Quad): Float = (0..3).maxOf { kotlin.math.hypot(x(it) - o.x(it), y(it) - o.y(it)) }

    /** False when the sides cross or the sheet folds over itself. */
    val convex: Boolean
        get() = (0..3).all { i ->
            val a = i
            val b = (i + 1) % 4
            val c = (i + 2) % 4
            (x(b) - x(a)) * (y(c) - y(b)) - (y(b) - y(a)) * (x(c) - x(b)) > 0.0004f
        }

    companion object {
        val FULL = Quad(listOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
    }
}

internal inline fun rows(h: Int, crossinline body: (Int) -> Unit) = IntStream.range(0, h).parallel().forEach { body(it) }
