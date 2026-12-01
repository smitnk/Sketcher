package com.smitnk.sketcher.image.pipeline

import kotlin.math.max

/**
 * Pure JVM core of the CLASSIC photo/render line engine (no Android).
 *
 * Why it exists: on low-contrast photos (dark suit, light backdrop) the cartoon extractor finds a few dark blobs
 * (hair, shoes), passes the "has strong ink" check and its fragments replace the whole drawing. The edge path here
 * is normalised by a percentile of the SUBJECT's own gradient (a bright face cannot dominate it), never suppresses
 * the silhouette (the keep-mask is dilated by [SIL_PAD] px) and caps ink density so cartoons/renders stay clean.
 */
internal object ClassicEdges {
    /** Px the subject keep-mask is grown so edges lying on the silhouette survive background removal. */
    const val SIL_PAD = 4
    /** Max share of subject pixels carrying strong ink (> 0.5) in the edge path. */
    const val MAX_DENSITY = 0.25f
    /** Cartoon ink must cover at least this share of the subject silhouette or the edge path takes over. */
    const val MIN_SILHOUETTE = 0.55f

    /** True = pixel may carry ink: subject grown by [SIL_PAD]. Null when there is no background mask. */
    fun keepMask(bg: BooleanArray?, w: Int, h: Int): BooleanArray? =
        bg?.let { BackgroundSplit.dilate(BooleanArray(w * h) { i -> !it[i] }, w, h, SIL_PAD) }

    /** [bg] minus the silhouette margin: what later stages (stroke / reveal clipping) may treat as backdrop. */
    fun erodedBg(bg: BooleanArray?, w: Int, h: Int): BooleanArray? {
        val keep = keepMask(bg, w, h) ?: return null
        return BooleanArray(w * h) { !keep[it] }
    }

    /** Normalised (0..1) edge ink of [px]; [bg] = backdrop mask (true = background) or null. */
    fun extract(px: IntArray, w: Int, h: Int, bg: BooleanArray?): FloatArray {
        val e = SketchPipeline.edgeInk(px, w, h)
        val keep = keepMask(bg, w, h)
        if (keep != null) for (i in e.indices) if (!keep[i]) e[i] = 0f
        SketchPipeline.normaliseInk(e, keep, w, h)
        capDensity(e, keep, MAX_DENSITY)
        return e
    }

    /** Raises the cut so at most [maxFrac] of the [keep] pixels (all when null) stay above 0.5; weaker ink is dropped. */
    fun capDensity(ink: FloatArray, keep: BooleanArray?, maxFrac: Float) {
        val bins = IntArray(51)
        var area = 0; var strong = 0
        for (i in ink.indices) {
            if (keep != null && !keep[i]) continue
            area++
            if (ink[i] > 0.5f) { strong++; bins[((ink[i].coerceAtMost(1f) - 0.5f) * 100f).toInt()]++ }
        }
        val allowed = (maxFrac * area).toInt()
        if (strong <= allowed) return
        var acc = 0; var b = 50
        while (b > 0) { acc += bins[b]; if (acc > allowed) break; b-- }
        val cut = 0.5f + (b + 1) / 100f
        for (i in ink.indices) if (ink[i] < cut) ink[i] = 0f
    }

    /**
     * Share of the subject silhouette (non-[bg] pixels with a background 4-neighbour) that has ink (> [thr]) within
     * [tol] px (the backdrop mask hugs the subject only loosely, ~1% of the long side). 1 when there is no silhouette.
     */
    fun silhouetteCoverage(ink: FloatArray, bg: BooleanArray, w: Int, h: Int, tol: Int = max(4, max(w, h) / 80), thr: Float = 0.3f): Float {
        val near = BackgroundSplit.dilate(BooleanArray(w * h) { ink[it] > thr }, w, h, tol)
        var edge = 0; var cov = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (bg[i] || !(bg[i - 1] || bg[i + 1] || bg[i - w] || bg[i + w])) continue
            edge++
            if (near[i]) cov++
        }
        return if (edge == 0) 1f else cov.toFloat() / max(1, edge)
    }
}
