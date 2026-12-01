package com.smitnk.sketcher.image.pipeline

import com.smitnk.sketcher.image.Stroke
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** CLASSIC must draw the silhouette of a dark figure on a light backdrop even when a bright face dominates the max gradient. */
class ClassicLowContrastTest {
    private val w = 600
    private val h = 800
    private val R = (System.getProperty("blurR") ?: "6").toInt()
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Figure mask: head, torso, arms akimbo (hands on hips), two legs. */
    private fun figure(): BooleanArray = BooleanArray(w * h) { i ->
        val x = i % w; val y = i / w
        val head = ((x - 300) / 45.0).let { it * it } + ((y - 150) / 60.0).let { it * it } < 1.0
        val torso = x in 250..350 && y in 210..480
        val armL = x in 205..250 && y in 215..400 && (x - 205) * 2 + 0 <= (y - 215) * 0 + 90 + (y - 215) / 2   // upper arm
        val armR = x in 350..395 && y in 215..400
        val legs = (x in 252..294 || x in 306..348) && y in 480..760
        head || torso || armL || armR || legs
    }

    private fun scene(): IntArray {
        val fig = figure()
        val px = IntArray(w * h) { if (fig[it]) rgb(20, 30, 60) else { val g = 200 - 25 * ((it % w) - 300).let { d -> d * d } / 90000 - 10 * (it / w) / 800; rgb(g, g, g) } }
        // bright small face area (dominates the max gradient)
        for (y in 0 until h) for (x in 0 until w) {
            val f = ((x - 300) / 22.0).let { it * it } + ((y - 155) / 30.0).let { it * it }
            if (f < 1.0) px[y * w + x] = rgb(250, 235, 220)
        }
        // dark hair cap + thin darker suit folds / seams (what makes a photo look "inked" to the cartoon scorer)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!fig[i]) continue
            val hair = y < 120 && ((x - 300) / 45.0).let { it * it } + ((y - 150) / 60.0).let { it * it } < 1.0
            val fold = y in 215..700 && (((x + y / 3) % 37 in 0..1) || ((y % 53) in 0..1 && x in 250..350))
            if (hair) px[i] = rgb(8, 8, 10) else if (fold) px[i] = rgb(5, 8, 20)
        }
        // soften like a photo + faint deterministic noise
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (dy in -R..R) for (dx in -R..R) {
                val c = px[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
                r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255; n++
            }
            val nz = ((x * 7 + y * 13) % 5) - 2
            out[y * w + x] = rgb((r / n + nz).coerceIn(0, 255), (g / n + nz).coerceIn(0, 255), (b / n + nz).coerceIn(0, 255))
        }
        return out
    }

    private fun coverage(strokes: List<Stroke>, fig: BooleanArray, tol: Int = 3): Float {
        val hit = BooleanArray(w * h)
        for (s in strokes) {
            val p = s.points
            var i = 0
            while (i + 3 < p.size) {
                val x0 = p[i]; val y0 = p[i + 1]; val x1 = p[i + 2]; val y1 = p[i + 3]
                val n = max(1, max(abs(x1 - x0), abs(y1 - y0)).toInt())
                for (k in 0..n) {
                    val x = (x0 + (x1 - x0) * k / n).toInt(); val y = (y0 + (y1 - y0) * k / n).toInt()
                    if (x in 0 until w && y in 0 until h) hit[y * w + x] = true
                }
                i += 2
            }
        }
        var edge = 0; var cov = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (!fig[i] || (fig[i - 1] && fig[i + 1] && fig[i - w] && fig[i + w])) continue
            edge++
            var ok = false
            loop@ for (dy in -tol..tol) for (dx in -tol..tol) {
                val yy = y + dy; val xx = x + dx
                if (yy in 0 until h && xx in 0 until w && hit[yy * w + xx]) { ok = true; break@loop }
            }
            if (ok) cov++
        }
        return cov.toFloat() / max(1, edge)
    }

    @Test fun classicCoversDarkFigureSilhouette() {
        val d = runBlocking { SketchPipeline.run(scene(), w, h, PipelineSettings(lineSource = LineSource.CLASSIC), null) }
        val c = coverage(d.outline, figure())
        println("silhouette coverage = $c strokes=${d.outline.size}")
        assertTrue("silhouette coverage $c must be >= 0.85", c >= 0.85f)
    }

    @Test fun classicInkDensityIsCapped() {
        val d = runBlocking { SketchPipeline.run(scene(), w, h, PipelineSettings(lineSource = LineSource.CLASSIC), null) }
        var len = 0f
        for (s in d.outline) len += s.length
        println("total stroke length = $len")
        assertTrue("ink density capped (length $len)", len < 0.5f * w * h / 3f)
    }

    @Test fun extractCoversSilhouetteDespiteBrightFace() {
        val px = scene()
        val sub = SubjectCrop.detect(px, w, h)
        val e = ClassicEdges.extract(px, w, h, sub.bgMask)
        val hit = BooleanArray(w * h) { e[it] > 0.3f }
        val fig = figure()
        var edge = 0; var cov = 0
        for (y in 4 until h - 4) for (x in 4 until w - 4) {
            val i = y * w + x
            if (!fig[i] || (fig[i - 1] && fig[i + 1] && fig[i - w] && fig[i + w])) continue
            edge++
            var ok = false
            loop@ for (dy in -(R + 3)..(R + 3)) for (dx in -(R + 3)..(R + 3)) if (hit[(y + dy) * w + x + dx]) { ok = true; break@loop }
            if (ok) cov++
        }
        val c = cov.toFloat() / edge
        println("extract silhouette coverage = $c")
        assertTrue("edge ink covers silhouette: $c", c >= 0.85f)
        val keepArea = ClassicEdges.keepMask(sub.bgMask, w, h)!!.count { it }
        assertTrue("density capped", e.count { it > 0.5f } <= ClassicEdges.MAX_DENSITY * keepArea + 1)
    }

    @Test fun fragmentsDoNotCountAsSilhouette() {
        val sub = SubjectCrop.detect(scene(), w, h)
        val bg = sub.bgMask!!
        val frag = FloatArray(w * h)
        for (y in 100..200) for (x in 255..345) frag[y * w + x] = 1f   // a blob (hair) only
        assertTrue(ClassicEdges.silhouetteCoverage(frag, bg, w, h) < ClassicEdges.MIN_SILHOUETTE)
        val full = ClassicEdges.extract(scene(), w, h, bg)
        assertTrue(ClassicEdges.silhouetteCoverage(full, bg, w, h) >= ClassicEdges.MIN_SILHOUETTE)
    }

    @Test fun capDensityKeepsStrongestOnly() {
        val ink = FloatArray(1000) { 0.5f + 0.5f * it / 1000f }
        ClassicEdges.capDensity(ink, null, 0.10f)
        val n = ink.count { it > 0f }
        assertTrue("kept $n", n in 80..130)
        assertTrue(ink[999] > 0.99f)
    }
}
