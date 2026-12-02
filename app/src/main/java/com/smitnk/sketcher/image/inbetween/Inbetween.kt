package com.smitnk.sketcher.image.inbetween

import com.smitnk.sketcher.image.Stroke
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Non-AI in-between: blends two frames' vector strokes. Pure Kotlin, no Android.
 * TODO(model): a DeepInterFrames-style ONNX model could be tried here later (none has public weights today).
 */
object Inbetween {
    const val MAX_POINTS = 256

    /** Smallest allowed min/max stroke-count ratio of a layer for the two frames to count as "same structure". */
    private const val MIN_COUNT_RATIO = 0.8f

    /**
     * Strokes of the frame at [t] (0 = [a], 1 = [b]) or null when the structure differs (other layer count, or a
     * layer whose stroke counts are too far apart). Strokes pair up by index; extras of the longer layer are dropped.
     */
    fun layers(a: List<List<Stroke>>, b: List<List<Stroke>>, t: Float = 0.5f): List<List<Stroke>>? {
        if (a.size != b.size || a.isEmpty()) return null
        for (i in a.indices) {
            val lo = minOf(a[i].size, b[i].size)
            val hi = maxOf(a[i].size, b[i].size)
            if (lo < hi * MIN_COUNT_RATIO) return null
        }
        return a.indices.map { i -> a[i].zip(b[i]) { p, q -> lerpStroke(p, q, t) } }
    }

    fun lerpStroke(a: Stroke, b: Stroke, t: Float): Stroke {
        val n = maxOf(a.points.size, b.points.size).div(2).coerceIn(2, MAX_POINTS)
        val pa = resample(a.points, n)
        val pb = resample(b.points, n)
        val out = FloatArray(pa.size) { pa[it] + (pb[it] - pa[it]) * t }
        return Stroke(out, lerpArgb(a.color, b.color, t), a.width + (b.width - a.width) * t, a.brush, a.alpha + (b.alpha - a.alpha) * t)
    }

    /** [p] (x,y pairs) as exactly [n] points evenly spaced along its length. */
    fun resample(p: FloatArray, n: Int): FloatArray {
        val out = FloatArray(n * 2)
        val cnt = p.size / 2
        if (cnt == 0) return out
        val cum = FloatArray(cnt)
        for (i in 1 until cnt) cum[i] = cum[i - 1] + hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
        val total = cum[cnt - 1]
        var seg = 1
        for (k in 0 until n) {
            val s = if (n == 1) 0f else total * k / (n - 1)
            while (seg < cnt - 1 && cum[seg] < s) seg++
            if (cnt == 1 || total == 0f) { out[2 * k] = p[0]; out[2 * k + 1] = p[1]; continue }
            val len = cum[seg] - cum[seg - 1]
            val f = if (len > 0f) ((s - cum[seg - 1]) / len).coerceIn(0f, 1f) else 0f
            out[2 * k] = p[2 * seg - 2] + (p[2 * seg] - p[2 * seg - 2]) * f
            out[2 * k + 1] = p[2 * seg - 1] + (p[2 * seg + 1] - p[2 * seg - 1]) * f
        }
        return out
    }

    fun lerpArgb(a: Int, b: Int, t: Float): Int {
        var r = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val x = (a ushr shift) and 0xFF
            val y = (b ushr shift) and 0xFF
            r = r or ((x + (y - x) * t).roundToInt().coerceIn(0, 255) shl shift)
        }
        return r
    }
}
