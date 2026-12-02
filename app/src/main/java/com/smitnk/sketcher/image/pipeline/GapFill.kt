package com.smitnk.sketcher.image.pipeline

import kotlin.math.abs
import kotlin.math.max

/**
 * Closes the specks a trapped-ball label map can leave: unlabeled non-ink pixels and tiny regions are merged into the
 * neighbour they share the longest border with (ties: closest source colour). A tiny region whose colour differs
 * strongly from every neighbour (an eye highlight) is kept. Ink pixels whose non-ink 3x3 neighbours all share one
 * region take that region, so colour runs under thin lines. Labels: -1 = unlabeled. Pure JVM, O(n).
 */
internal object GapFill {
    private const val MIN_FRAC = 0.0002f
    private const val MIN_PX = 12
    private const val FEATURE_DIST = 120 // sum of |dR|+|dG|+|dB| to the closest neighbour

    fun fill(lab: IntArray, ink: BooleanArray, src: IntArray, w: Int, h: Int, count: Int) {
        val n = w * h
        val area = IntArray(count)
        val sr = LongArray(count); val sg = LongArray(count); val sb = LongArray(count)
        for (i in 0 until n) {
            val l = lab[i]; if (l < 0) continue
            area[l]++; sr[l] += (src[i] shr 16) and 255; sg[l] += (src[i] shr 8) and 255; sb[l] += src[i] and 255
        }
        fun dist(a: Int, b: Int) = if (area[a] == 0 || area[b] == 0) 0 else
            abs((sr[a] / area[a] - sr[b] / area[b]).toInt()) + abs((sg[a] / area[a] - sg[b] / area[b]).toInt()) + abs((sb[a] / area[a] - sb[b] / area[b]).toInt())
        val limit = max(MIN_PX, (n * MIN_FRAC).toInt())
        val tiny = BooleanArray(count) { area[it] in 1 until limit }
        fun nb(i: Int, k: Int): Int {
            val x = i % w
            return when (k) { 0 -> if (x > 0) i - 1 else -1; 1 -> if (x < w - 1) i + 1 else -1; 2 -> if (i >= w) i - w else -1; else -> if (i < n - w) i + w else -1 }
        }
        // border length between each tiny region and each neighbouring region
        val border = HashMap<Long, Int>()
        for (i in 0 until n) {
            val l = lab[i]
            if (l < 0 || !tiny[l]) continue
            for (k in 0..3) { val j = nb(i, k); if (j >= 0 && lab[j] >= 0 && lab[j] != l) border.merge(l.toLong() * count + lab[j], 1, Int::plus) }
        }
        val target = IntArray(count) { -1 }
        val bestLen = IntArray(count)
        val minDist = IntArray(count) { Int.MAX_VALUE }
        for ((key, len) in border) {
            val t = (key / count).toInt(); val o = (key % count).toInt()
            minDist[t] = minOf(minDist[t], dist(t, o))
            if (len > bestLen[t] || (len == bestLen[t] && dist(t, o) < dist(t, target[t]))) { target[t] = o; bestLen[t] = len }
        }
        for (t in 0 until count) if (minDist[t] > FEATURE_DIST) target[t] = -1 // real feature: keep
        // merge (target -1 for a real feature keeps it); tiny regions without any neighbour stay as they are
        val queue = IntArray(n); var qn = 0
        for (i in 0 until n) {
            val l = lab[i]
            if (l >= 0 && tiny[l] && target[l] >= 0) lab[i] = target[l]
        }
        // unlabeled non-ink pixels: BFS outward from labelled pixels, majority label of labelled 4-neighbours
        for (i in 0 until n) if (lab[i] < 0 && !ink[i]) for (k in 0..3) { val j = nb(i, k); if (j >= 0 && lab[j] >= 0) { queue[qn++] = i; break } }
        var head = 0
        val seen = BooleanArray(n)
        for (q in 0 until qn) seen[queue[q]] = true
        while (head < qn) {
            val i = queue[head++]
            var bestL = -1; var bestC = 0
            for (k in 0..3) {
                val j = nb(i, k); if (j < 0 || lab[j] < 0) continue
                var c = 0
                for (m in 0..3) { val o = nb(i, m); if (o >= 0 && lab[o] == lab[j]) c++ }
                if (c > bestC || (c == bestC && colourCloser(src[i], lab[j], bestL, sr, sg, sb, area))) { bestC = c; bestL = lab[j] }
            }
            lab[i] = bestL
            for (k in 0..3) { val j = nb(i, k); if (j >= 0 && lab[j] < 0 && !ink[j] && !seen[j]) { seen[j] = true; queue[qn++] = j } }
        }
        // thin lines fully inside one region: colour runs underneath
        val under = IntArray(n) { -1 }
        for (i in 0 until n) {
            if (!ink[i] || lab[i] >= 0) continue
            val x = i % w; val y = i / w
            var r = -1; var ok = true
            loop@ for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                val j = yy * w + xx
                if (ink[j] || lab[j] < 0) continue
                if (r < 0) r = lab[j] else if (r != lab[j]) { ok = false; break@loop }
            }
            if (ok) under[i] = r
        }
        for (i in 0 until n) if (under[i] >= 0) lab[i] = under[i]
    }

    private fun colourCloser(c: Int, a: Int, b: Int, sr: LongArray, sg: LongArray, sb: LongArray, area: IntArray): Boolean {
        if (b < 0) return true
        fun d(r: Int) = if (area[r] == 0) 0 else abs(((c shr 16) and 255) - (sr[r] / area[r]).toInt()) + abs(((c shr 8) and 255) - (sg[r] / area[r]).toInt()) + abs((c and 255) - (sb[r] / area[r]).toInt())
        return d(a) < d(b)
    }
}
