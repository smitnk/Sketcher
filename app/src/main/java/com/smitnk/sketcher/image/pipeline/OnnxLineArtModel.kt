package com.smitnk.sketcher.image.pipeline

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.providers.NNAPIFlags
import android.content.Context
import android.os.Debug
import android.util.Log
import com.smitnk.sketcher.image.models.ModelSpec
import com.smitnk.sketcher.image.models.ModelSpecs
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.EnumSet
import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Execution provider preference. NNAPI_* differ only in flags: ORT cannot pick the NNAPI device (Android decides
 * between GPU, NPU/DSP and its own CPU reference), so the UI presents both as one "NNAPI accelerator" option.
 */
enum class Accel(val label: String) {
    CPU("CPU"),
    XNNPACK("CPU + XNNPACK"),
    NNAPI_GPU(NNAPI_LABEL),
    NNAPI_NPU(NNAPI_LABEL),
}

/** What made the engine consider tripping the circuit breaker. */
enum class BreakerCause { TIMEOUT, CANCEL, CRASH }

/** Honest name for the NNAPI provider: which hardware actually runs it is up to the phone's driver. */
const val NNAPI_LABEL = "NNAPI accelerator (GPU/NPU)"

/** Stage/timing/memory log under one tag ("SketcherML") so a bug report contains real numbers. */
object MlLog {
    const val TAG = "SketcherML"

    fun mem(): String {
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()) shr 20
        return "java=${used}/${rt.maxMemory() shr 20}MB native=${Debug.getNativeHeapAllocatedSize() shr 20}MB"
    }

    fun i(msg: String) { Log.i(TAG, "$msg [${mem()}]") }
    fun w(msg: String, t: Throwable? = null) { if (t != null) Log.w(TAG, "$msg [${mem()}]", t) else Log.w(TAG, "$msg [${mem()}]") }
}

/**
 * ONNX Runtime line-art model driven by a [ModelSpec] (normalisation, output polarity, size multiple).
 * [infer] returns an ink map (1 = ink). Weights come from [modelFile] if given, else the spec's bundled asset.
 * Throws on failure so the caller can fall back.
 *
 * Safety rules (a phone-level UI crash was traced to GPU/NNAPI + fp16 + big inputs + several sessions):
 *  - at most ONE OrtSession exists process-wide (a global lock; creating one evicts the previous owner's);
 *  - NNAPI is never used for fp16 models or for inputs above [NNAPI_MAX_PIXELS];
 *  - every inference runs on a dedicated thread with a [TIMEOUT_MS] watchdog; a stuck run is terminated and, if it
 *    still does not release, the global lock is replaced (circuit breaker) so later runs never wait on it;
 *  - [close] is terminal: a closed instance never builds a session again;
 *  - input size is capped by [ModelSpec.maxPixels] and never padded to a square.
 */
class OnnxLineArtModel(
    context: Context,
    private val spec: ModelSpec = ModelSpecs.INFORMATIVE,
    private val modelFile: File? = null,
    /** Inference long side (768 default; 1024 allowed). Rounded to the spec's size multiple and capped by maxPixels. */
    @Volatile var longSide: Int = DEFAULT_LONG_SIDE,
    /** Null = last persisted choice, else XNNPACK. */
    accel: Accel? = null,
) : LineArtModel, AutoCloseable {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    // Mutated only under the global engine lock (or the breaker's synchronized block); @Volatile for the unlocked peeks.
    @Volatile private var env: OrtEnvironment? = null
    @Volatile private var session: OrtSession? = null
    private val failedAtRuntime = EnumSet.noneOf(Accel::class.java)
    @Volatile private var runOptions: OrtSession.RunOptions? = null
    @Volatile private var closed = false
    @Volatile private var cancelRequested = false
    @Volatile private var accelDirty = false

    /** True once [close] was called; terminal. */
    val isClosed: Boolean get() = closed

    @Volatile private var runToken = 0L

    /** Call at the start of a generation: clears a previous [cancelRun]; returns the token for [cancelRun]. */
    @Synchronized fun beginRun(): Long { cancelRequested = false; return ++runToken }

    /**
     * Asks the running (or next) [infer] to stop; ORT's run is terminated, blocked waiters return quickly.
     * With a [token] from [beginRun], a stale canceller (an older run) cannot cancel a newer one.
     */
    @Synchronized fun cancelRun(token: Long = runToken) {
        if (token != runToken) return
        cancelRequested = true
        terminateRun()
    }

    val specId: String get() = spec.id
    val specName: String get() = spec.name
    val isBundled: Boolean get() = spec.isBundled

    /** Requested provider. Changing it drops the current session; the next infer rebuilds it. */
    @Volatile var accel: Accel = accel ?: savedAccel(appContext) ?: Accel.XNNPACK
        set(value) {
            if (value == field) return
            field = value
            accelDirty = true
            tryApplyAccel() // never throws; if the engine is busy the next run applies it under the lock
        }

    /** Provider actually running (null until a session exists). */
    @Volatile var activeAccel: Accel? = null
        private set

    /** Why [accel] was not honoured (session creation or first run failed); null if it was. */
    @Volatile var lastFallbackReason: String? = null
        private set

    /** Kept for API compatibility with the settings UI; the resolution is controlled by [longSide]. */
    @Volatile var detail: Float = 0.5f

    /** Wall time of the last successful [infer] in ms (pre + run + post); null until one ran. */
    @Volatile var lastInferenceMs: Long? = null
        private set

    /** Pure session.run time of the last successful [infer] in ms (what the accelerator actually did). */
    @Volatile var lastRunMs: Long? = null
        private set

    @Volatile private var warming = false
    /** Measured run time per megapixel of the last successful run (device speed); null until one ran. */
    @Volatile private var lastMsPerMp: Long? = null

    /** One-shot inference long side used by the timeout retry; null = [longSide]. */
    @Volatile private var sideOverride: Int? = null

    private var inBuf: ByteBuffer? = null
    private var xi0 = IntArray(0)
    private var xi1 = IntArray(0)
    private var xw = FloatArray(0)

    /** Persists and applies [a] as the user's choice. */
    fun selectAccel(a: Accel) {
        prefs.edit().putString(KEY_ACCEL, a.name).apply()
        accel = a
    }

    /**
     * CPU-EP intra-op threads. Dimensity 7200 = 2x A715 + 6x A510: more than 4 threads only adds sync cost on the
     * little cores (ORT threading doc: intra-op pool size is the main knob; tune by measurement, see docs/perf-notes.md).
     */
    private fun threads() = min(MAX_THREADS, max(1, Runtime.getRuntime().availableProcessors()))

    private inline fun <T> locked(waitMs: Long = LOCK_WAIT_MS, block: () -> T): T {
        val l = GLOBAL
        if (!l.tryLock(waitMs, TimeUnit.MILLISECONDS)) throw EngineBusyException("AI engine busy (a previous run is still finishing)")
        try { return block() } finally { l.unlock() }
    }

    private fun tryApplyAccel() {
        val l = GLOBAL
        if (!l.tryLock()) return
        try { applyAccelLocked() } finally { l.unlock() }
    }

    /** Caller holds the global lock. */
    private fun applyAccelLocked() {
        if (!accelDirty) return
        accelDirty = false
        failedAtRuntime.clear()
        lastFallbackReason = null
        closeSession()
    }

    /** Drops this instance's references to a session that a stuck thread may still be using (it closes it itself). */
    private fun abandonSession() {
        session = null
        activeAccel = null
        if (owner === this) owner = null
    }

    /** Strict: throws if [a] cannot be created. Model weights are only held while the session is created. */
    private fun buildSession(e: OrtEnvironment, a: Accel): OrtSession {
        val opts = OrtSession.SessionOptions()
        try {
            val t = threads()
            // XNNPACK EP doc: it has its own pool (size = physical cores) so keep the ORT pool small to avoid
            // contention; ops XNNPACK does not take (InstanceNorm...) still run on the CPU EP, so 2 not 1.
            opts.setIntraOpNumThreads(if (a == Accel.XNNPACK) min(2, t) else t)
            opts.setInterOpNumThreads(1)
            opts.setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            // Idle pool threads spin by default: burns battery on phones; the model runs are long enough that
            // wake-up latency is irrelevant. Dynamic block size (doc-recommended 4) lowers latency variance.
            opts.addConfigEntry("session.intra_op.allow_spinning", "0")
            opts.addConfigEntry("session.dynamic_block_base", "4")
            // fp16 graphs: skip the extended fusions/layout rewrites (copies = peak memory).
            opts.setOptimizationLevel(
                if (spec.fp16) OrtSession.SessionOptions.OptLevel.BASIC_OPT else OrtSession.SessionOptions.OptLevel.ALL_OPT,
            )
            // Lower peak memory: no pre-planned memory pattern, no caching arena.
            opts.setMemoryPatternOptimization(false)
            opts.setCPUArenaAllocator(false)
            when (a) {
                Accel.CPU -> Unit
                Accel.XNNPACK -> opts.addXnnpack(mapOf("intra_op_num_threads" to t.toString()))
                Accel.NNAPI_GPU -> opts.addNnapi(EnumSet.of(NNAPIFlags.USE_FP16, NNAPIFlags.CPU_DISABLED))
                Accel.NNAPI_NPU -> opts.addNnapi(EnumSet.of(NNAPIFlags.USE_NCHW, NNAPIFlags.CPU_DISABLED))
            }
            return when {
                modelFile != null -> e.createSession(modelFile.absolutePath, opts)
                spec.assetPath != null -> e.createSession(assetFile(spec.assetPath).absolutePath, opts)
                else -> throw IllegalStateException("model ${spec.id} has no file")
            }
        } finally {
            opts.close()
        }
    }

    /** Copies a bundled asset once to noBackupFilesDir (skipped when a same-size copy exists) so ORT can mmap it. */
    private fun assetFile(assetPath: String): File {
        val dir = File(appContext.noBackupFilesDir, "bundled_models").also { it.mkdirs() }
        val dest = File(dir, spec.fileName)
        val size = appContext.assets.openFd(assetPath).use { it.length }
        if (dest.isFile && dest.length() == size) return dest
        val tmp = File(dir, spec.fileName + ".tmp")
        appContext.assets.open(assetPath).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        if (!tmp.renameTo(dest)) { tmp.delete(); throw IOException("cannot stage $assetPath") }
        return dest
    }

    private fun chain(skipNnapi: Boolean): List<Accel> {
        val order = when {
            spec.fp16 || spec.int8 -> listOf(Accel.CPU) // fp16/int8: plain CPU only (XNNPACK/NNAPI gain nothing, fp16 crashed)
            accel == Accel.CPU -> listOf(Accel.CPU)
            accel == Accel.XNNPACK -> listOf(Accel.XNNPACK, Accel.CPU)
            skipNnapi -> listOf(Accel.XNNPACK, Accel.CPU)
            else -> listOf(accel, Accel.XNNPACK, Accel.CPU)
        }
        return order.filter { it == Accel.CPU || it !in failedAtRuntime }
    }

    private fun closeSession() {
        try { session?.close() } catch (_: Throwable) {}
        session = null
        activeAccel = null
        if (owner === this) owner = null
    }

    /** Caller holds the global lock. */
    private fun ensureSession(ep: Long, skipNnapi: Boolean = false): Pair<OrtEnvironment, OrtSession> {
        if (closed) throw ModelClosedException()
        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        val cur = session
        if (cur != null) {
            val nn = activeAccel == Accel.NNAPI_GPU || activeAccel == Accel.NNAPI_NPU
            if (!(nn && skipNnapi)) return e to cur
            closeSession() // large input: leave NNAPI for this run
        }
        owner?.takeIf { it !== this }?.let { MlLog.i("closing session of ${it.spec.id} before creating ${spec.id}"); it.closeSession() }
        val t0 = System.nanoTime()
        var firstError: String? = null
        for (a in chain(skipNnapi)) {
            try {
                MlLog.i("session create ${spec.id} accel=$a")
                val s = buildSession(e, a)
                if (ep != epoch) { // the breaker tripped while we were building: this thread is an orphan
                    try { s.close() } catch (_: Throwable) {}
                    throw CancellationException("engine reset")
                }
                if (closed) {
                    try { s.close() } catch (_: Throwable) {}
                    throw ModelClosedException()
                }
                session = s
                activeAccel = a
                owner = this
                lastFallbackReason = if (a == accel && failedAtRuntime.isEmpty()) null else (firstError ?: lastFallbackReason)
                MlLog.i("session ready ${spec.id} accel=$a (wanted $accel) in ${(System.nanoTime() - t0) / 1_000_000} ms")
                return e to s
            } catch (t: CancellationException) {
                throw t
            } catch (t: ModelClosedException) {
                throw t
            } catch (t: Throwable) {
                val msg = "$a failed: ${t.javaClass.simpleName}: ${t.message}"
                MlLog.w(msg)
                if (firstError == null) firstError = msg
            }
        }
        lastFallbackReason = firstError
        throw IllegalStateException("could not create ONNX session: $firstError")
    }

    /**
     * Runs [block] on [worker]'s thread, polling so a [cancelRun] returns within ~[POLL_MS]. After [timeoutMs] the run
     * is terminated; if it still holds the engine after [GRACE_MS] the breaker trips (fresh lock + worker).
     */
    private fun <T> guarded(worker: Worker, timeoutMs: Long, what: String, block: () -> T): T {
        val ex = worker.ex
        val fut = ex.submit(Callable { block() })
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        try {
            while (true) {
                try {
                    return fut.get(POLL_MS, TimeUnit.MILLISECONDS)
                } catch (e: TimeoutException) {
                    if (cancelRequested || closed) {
                        terminateRun()
                        fut.cancel(true)
                        releaseOrTrip(worker, ex)
                        throw CancellationException("$what cancelled")
                    }
                    if (System.nanoTime() >= deadline) {
                        MlLog.w("WATCHDOG $what ${spec.id} timed out after ${timeoutMs / 1000}s")
                        terminateRun()
                        fut.cancel(true)
                        // A plain timeout does NOT open the breaker unless the engine stays held (see shouldTripBreaker).
                        releaseOrTrip(worker, ex, BreakerCause.TIMEOUT)
                        throw InferenceTimeoutException("${spec.name} model timed out after ${timeoutMs / 1000}s")
                    }
                }
            }
        } catch (e: ExecutionException) {
            val c = e.cause
            if (c is OutOfMemoryError || c is LinkageError) { // crash class: the session state is not trustworthy
                MlLog.w("native/OOM failure in $what: tripping circuit breaker", c)
                if (shouldTripBreaker(BreakerCause.CRASH, released = true)) tripBreaker(this)
            }
            throw c ?: e
        } catch (e: InterruptedException) {
            terminateRun()
            fut.cancel(true)
            releaseOrTrip(worker, ex)
            throw e
        }
    }

    /** Waits briefly for the engine to be released after a terminate; else trips the circuit breaker. */
    private fun releaseOrTrip(worker: Worker, ex: ExecutorService, cause: BreakerCause = BreakerCause.CANCEL) {
        val released = awaitRelease(if (cause == BreakerCause.TIMEOUT) TIMEOUT_GRACE_MS else GRACE_MS)
        if (shouldTripBreaker(cause, released)) {
            MlLog.w("engine still held after terminate ($cause): tripping circuit breaker")
            tripBreaker(this)
        }
        worker.replace(ex)
    }

    private fun terminateRun() {
        val ro = runOptions ?: return
        try { ro.setTerminate(true) } catch (_: Throwable) {} // public API of RunOptions (ORT Java docs)
    }

    /**
     * Creates the session and runs a tiny dummy inference on a background thread so the first real
     * generation does not pay model load + kernel init. Skipped for fp16 models (heavy; built on demand).
     * Safe to call repeatedly; never throws.
     */
    fun warmUp() {
        if (warming || session != null || spec.fp16 || closed) return
        warming = true
        Thread({
            try {
                locked(WARM_WAIT_MS) {
                    if (closed) return@locked
                    applyAccelLocked()
                    val (env, session) = ensureSession(epoch)
                    val name = session.inputNames.iterator().next()
                    val side = max(64, spec.sizeMultiple)
                    val ch = if (spec.grayPlusSobel) 2 else 3
                    val buf = ByteBuffer.allocateDirect(ch * side * side * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                    OnnxTensor.createTensor(env, buf, longArrayOf(1, ch.toLong(), side.toLong(), side.toLong())).use { t ->
                        session.run(mapOf(name to t)).close()
                    }
                }
            } catch (_: Throwable) {
                // Warm-up is best effort; infer() will surface real errors.
            } finally {
                warming = false
            }
        }, "onnx-warmup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    override fun infer(argb: IntArray, w: Int, h: Int): FloatArray {
        if (closed) throw ModelClosedException()
        if (cancelRequested) throw CancellationException("cancelled")
        val first = longSide
        var attempts = 1
        try {
            return timedInfer(argb, w, h, first)
        } catch (e: InferenceTimeoutException) {
            val small = min(first, RETRY_LONG_SIDE)
            if (small >= first || closed || cancelRequested) { noteAttempts(attempts, first); throw e }
            // Retry ONCE at a smaller inference size; the ink is upsampled back to w x h as usual.
            attempts = 2
            MlLog.w("AI timeout at long side $first: retrying once at $small")
            try {
                return timedInfer(argb, w, h, small)
            } finally {
                noteAttempts(attempts, small)
            }
        }
    }

    private fun noteAttempts(n: Int, side: Int) { lastAiAttempts = n; lastAiInferSize = side }

    private fun timedInfer(argb: IntArray, w: Int, h: Int, side: Int): FloatArray {
        val px = plannedPixels(w, h, side)
        val ms = watchdogMs(px, lastMsPerMp)
        sideOverride = side
        try {
            val r = guarded(INFER, ms, "infer") { locked { inferLocked(argb, w, h) } }
            noteAttempts(if (side == longSide) 1 else 2, side)
            return r
        } finally {
            sideOverride = null
        }
    }

    /** Model input pixels (tw*th) for a [w]x[h] image at long side [side]; what the watchdog scales with. */
    private fun plannedPixels(w: Int, h: Int, side: Int): Long {
        val (tw, th) = if (spec.grayPlusSobel) {
            val (rw, rh) = AniLinesPrep.fitSize(w, h, side, spec.maxPixels)
            AniLinesPrep.padded(rw) to AniLinesPrep.padded(rh)
        } else spec.targetSize(w, h, side)
        return tw.toLong() * th
    }

    private fun inferLocked(argb: IntArray, w: Int, h: Int): FloatArray {
        require(w > 0 && h > 0 && argb.size >= w * h) { "bad image" }
        val ep = epoch
        applyAccelLocked()
        try {
            return inferCore(ep, argb, w, h)
        } finally {
            // Only the live (non-orphaned) thread may touch shared state; a closed instance releases its session.
            if (ep == epoch && closed) { closeSession(); inBuf = null }
        }
    }

    private fun inferCore(ep: Long, argb: IntArray, w: Int, h: Int): FloatArray {
        if (closed) throw ModelClosedException()
        if (cancelRequested) throw CancellationException("cancelled")
        val tStart = System.nanoTime()
        val ani = spec.grayPlusSobel
        val side = sideOverride ?: longSide
        val (rw, rh) = if (ani) AniLinesPrep.fitSize(w, h, side, spec.maxPixels) else (0 to 0)
        val (tw, th) = if (ani) AniLinesPrep.padded(rw) to AniLinesPrep.padded(rh) else spec.targetSize(w, h, side)
        MlLog.i("infer start ${spec.id} ${w}x$h -> ${tw}x$th (${tw.toLong() * th} px, cap ${spec.maxPixels}) fp16=${spec.fp16}")
        val skipNnapi = spec.fp16 || spec.int8 || tw.toLong() * th > NNAPI_MAX_PIXELS
        val fb = if (ani) aniInput(argb, w, h, rw, rh) else fillInput(argb, w, h, tw, th)
        val tPre = System.nanoTime()
        MlLog.i("infer preprocessed in ${(tPre - tStart) / 1_000_000} ms")
        val raw = FloatArray(tw * th)
        var attempts = 0
        while (true) {
            val (env, session) = ensureSession(ep, skipNnapi)
            try {
                MlLog.i("run begin ${spec.id} accel=$activeAccel")
                runInto(env, session, fb, tw, th, raw, if (ani) 2 else 3)
                if (ep != epoch) { // abandoned by the breaker while running: release our session, report nothing
                    try { session.close() } catch (_: Throwable) {}
                    throw CancellationException("engine reset")
                }
                break
            } catch (t: Throwable) {
                if (ep != epoch) {
                    try { session.close() } catch (_: Throwable) {}
                    throw if (t is CancellationException) t else CancellationException("engine reset")
                }
                if (cancelRequested) throw CancellationException("cancelled")
                val a = activeAccel
                // A provider that built fine but fails to run: block it and rebuild down the chain.
                if (a == null || a == Accel.CPU || t is InterruptedException || ++attempts > 3) throw t
                val msg = "$a run failed: ${t.javaClass.simpleName}: ${t.message}"
                MlLog.w(msg)
                failedAtRuntime.add(a)
                closeSession()
                lastFallbackReason = msg
            }
        }
        val tRun = System.nanoTime()
        inBuf = null // release the native input buffer between runs
        val src = if (ani) AniLinesPrep.crop(raw, tw, rw, rh) else raw
        val out = FloatArray(src.size)
        for (i in out.indices) out[i] = spec.inkFromOutput(src[i]).let { if (ani && cleanInk) (if (it > 0.5f) 1f else 0f) else it }
        val ow = if (ani) rw else tw
        val oh = if (ani) rh else th
        val res = if (ow == w && oh == h) out else upsample(out, ow, oh, w, h)
        val totalMs = (System.nanoTime() - tStart) / 1_000_000
        lastInferenceMs = totalMs
        lastRunMs = (tRun - tPre) / 1_000_000
        lastMsPerMp = ((tRun - tPre) / 1_000_000) * 1_000_000L / max(1L, tw.toLong() * th)
        MlLog.i(
            "infer done ${spec.id} ${w}x$h -> ${tw}x$th accel=$activeAccel pre=${(tPre - tStart) / 1_000_000}ms " +
                "run=${(tRun - tPre) / 1_000_000}ms post=${(System.nanoTime() - tRun) / 1_000_000}ms total=${totalMs}ms",
        )
        return res
    }

    private fun runInto(env: OrtEnvironment, session: OrtSession, fb: FloatBuffer, tw: Int, th: Int, out: FloatArray, channels: Int = 3) {
        val inputName = session.inputNames.iterator().next()
        fb.position(0)
        OrtSession.RunOptions().use { ro ->
            runOptions = ro
            if (cancelRequested) terminateRun()
            try {
                OnnxTensor.createTensor(env, fb, longArrayOf(1, channels.toLong(), th.toLong(), tw.toLong())).use { tensor ->
                    session.run(mapOf(inputName to tensor), ro).use { result ->
                        val ot = result.get(0) as OnnxTensor
                        val ofb = ot.floatBuffer
                        check(ofb.remaining() >= out.size) { "unexpected model output size ${ofb.remaining()}" }
                        ofb.get(out, 0, out.size)
                    }
                }
            } finally {
                if (runOptions === ro) runOptions = null
            }
        }
    }

    /**
     * Times CPU and CPU+XNNPACK (plus NNAPI only if [includeNnapi], never for fp16) on a flat gray [side]x[side]
     * input, one session at a time: creation must succeed, the first run is a warm-up, the second is timed.
     * Blocking; call off the main thread. Evicts any live session first (single-session rule).
     */
    fun benchmark(side: Int = 384, includeNnapi: Boolean = false): Map<Accel, Long> =
        guarded(BENCH, BENCH_TIMEOUT_MS, "benchmark") { locked { benchmarkLocked(side, includeNnapi) } }

    private fun benchmarkLocked(side: Int, includeNnapi: Boolean): Map<Accel, Long> {
        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        owner?.closeSession()
        closeSession()
        val m = spec.sizeMultiple
        val s = max(m, (side + m - 1) / m * m)
        val plane = s * s
        val ch = if (spec.grayPlusSobel) 2 else 3
        val fb = ByteBuffer.allocateDirect(ch * plane * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (i in 0 until ch * plane) fb.put(i, 0.5f)
        val out = FloatArray(plane)
        val results = LinkedHashMap<Accel, Long>()
        val candidates = when {
            spec.fp16 || spec.int8 -> listOf(Accel.CPU)
            includeNnapi -> Accel.values().toList()
            else -> listOf(Accel.CPU, Accel.XNNPACK)
        }
        for (a in candidates) {
            if (cancelRequested || closed) break
            try {
                MlLog.i("benchmark ${spec.id} $a begin")
                buildSession(e, a).use { sess ->
                    runInto(e, sess, fb, s, s, out, ch)
                    val t0 = System.nanoTime()
                    runInto(e, sess, fb, s, s, out, ch)
                    val ms = (System.nanoTime() - t0) / 1_000_000
                    results[a] = ms
                    MlLog.i("benchmark ${spec.id} $a ${s}px: $ms ms")
                }
            } catch (t: Throwable) {
                MlLog.w("benchmark $a skipped: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
        val ed = prefs.edit()
        for ((a, ms) in results) ed.putLong(KEY_BENCH_PREFIX + a.name, ms)
        ed.apply()
        return results
    }

    /** Terminal: after this the instance never builds a session again. Safe to call repeatedly. */
    override fun close() {
        closed = true
        terminateRun()
        try {
            locked(CLOSE_WAIT_MS) {
                closeSession()
                inBuf = null
                // OrtEnvironment is a process-wide singleton; leave it open.
                env = null
            }
        } catch (t: EngineBusyException) {
            // A stuck run still holds the engine: abandon it so nothing waits on it; it closes its own session.
            MlLog.w("close: engine stuck, tripping breaker")
            tripBreaker(this)
        }
    }

    /** AniLines "Clean ink": binarise the ink map at 0.5 (only for [ModelSpec.grayPlusSobel] models). */
    @Volatile var cleanInk: Boolean = false

    /** [gray, inverted Sobel] planes, reflect-padded to x16, in a direct buffer. */
    private fun aniInput(src: IntArray, w: Int, h: Int, rw: Int, rh: Int): FloatBuffer {
        val p = AniLinesPrep.planes(src, w, h, rw, rh)
        val bytes = p.size * 4
        var bb = inBuf
        if (bb == null || bb.capacity() < bytes) {
            bb = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            inBuf = bb
        }
        bb.clear()
        val fb = bb.asFloatBuffer()
        fb.limit(p.size)
        fb.put(p)
        fb.position(0)
        return fb
    }

    /** Bilinear resize of [src] to [tw]x[th] + NCHW split into a direct buffer (exactly the model input size). */
    private fun fillInput(src: IntArray, w: Int, h: Int, tw: Int, th: Int): FloatBuffer {
        val plane = tw * th
        val bytes = 3 * plane * 4
        var bb = inBuf
        if (bb == null || bb.capacity() < bytes) {
            bb = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            inBuf = bb
        }
        bb.clear()
        val fb = bb.asFloatBuffer()
        fb.limit(3 * plane)

        if (xi0.size < tw) { xi0 = IntArray(tw); xi1 = IntArray(tw); xw = FloatArray(tw) }
        val sx = w.toFloat() / tw
        val sy = h.toFloat() / th
        for (x in 0 until tw) {
            val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (w - 1).toFloat())
            val x0 = floor(fx).toInt()
            xi0[x] = x0
            xi1[x] = min(w - 1, x0 + 1)
            xw[x] = fx - x0
        }
        val inv = spec.inputScale
        val off = spec.inputOffset
        for (y in 0 until th) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (h - 1).toFloat())
            val y0 = floor(fy).toInt()
            val ay = fy - y0
            val r0 = y0 * w
            val r1 = min(h - 1, y0 + 1) * w
            val row = y * tw
            for (x in 0 until tw) {
                val ax = xw[x]
                val a0 = r0 + xi0[x]; val a1 = r0 + xi1[x]
                val b0 = r1 + xi0[x]; val b1 = r1 + xi1[x]
                val p00 = src[a0]; val p10 = src[a1]; val p01 = src[b0]; val p11 = src[b1]
                val i = row + x
                var sh = 16
                var c = 0
                while (c < 3) {
                    val a = ((p00 shr sh) and 255) * (1 - ax) + ((p10 shr sh) and 255) * ax
                    val b = ((p01 shr sh) and 255) * (1 - ax) + ((p11 shr sh) and 255) * ax
                    fb.put(c * plane + i, (a * (1 - ay) + b * ay) * inv + off)
                    sh -= 8
                    c++
                }
            }
        }
        fb.position(0)
        return fb
    }

    companion object {
        const val DEFAULT_LONG_SIDE = 768

        /** Upper bound for CPU threads (big cores + a couple of littles). */
        private const val MAX_THREADS = 4
        const val PREFS = "sketcher_ml"
        private const val KEY_ACCEL = "accel"
        private const val KEY_BENCH_PREFIX = "bench_ms_"
        private const val KEY_PREFS_VERSION = "prefs_version"
        private const val PREFS_VERSION = 2

        /** Inference watchdog floor (session creation + run); the real limit is [watchdogMs]. */
        const val TIMEOUT_MS = 45_000L
        const val TIMEOUT_MAX_MS = 120_000L
        /** Covers lock wait + asset copy + session creation + warm-up overlap. */
        const val TIMEOUT_BASE_MS = 30_000L
        /** Cold estimate (no measurement yet): slow CI emulator needs ~70 s per megapixel. */
        const val COLD_MS_PER_MP = 70_000L
        /** Safety factor on the measured ms/MP of the previous run. */
        const val SPEED_MARGIN = 3.0
        /** Long side of the single retry after a timeout. */
        const val RETRY_LONG_SIDE = 512
        private const val TIMEOUT_GRACE_MS = 15_000L

        /** Last AI attempt count (1 or 2) and inference long side used; read by the pipeline/debug dump. */
        @Volatile var lastAiAttempts: Int = 0
        @Volatile var lastAiInferSize: Int = 0

        /** Watchdog for an input of [pixels] model pixels: base + per-megapixel (measured or cold), clamped 45..120 s. */
        fun watchdogMs(pixels: Long, msPerMp: Long?): Long {
            val mp = pixels / 1_000_000.0
            val perMp = if (msPerMp != null) msPerMp * SPEED_MARGIN else COLD_MS_PER_MP.toDouble()
            return (TIMEOUT_BASE_MS + perMp * mp).toLong().coerceIn(TIMEOUT_MS, TIMEOUT_MAX_MS)
        }

        /**
         * Circuit-breaker rule. Crashes (OOM / native errors) always trip. A plain timeout or cancel trips only if the
         * engine is STILL held after terminate + grace (a genuinely hung native run), never merely because it was slow.
         */
        fun shouldTripBreaker(cause: BreakerCause, released: Boolean): Boolean = when (cause) {
            BreakerCause.CRASH -> true
            BreakerCause.TIMEOUT, BreakerCause.CANCEL -> !released
        }
        private const val BENCH_TIMEOUT_MS = 60_000L
        private const val LOCK_WAIT_MS = 8_000L
        private const val CLOSE_WAIT_MS = 10_000L

        /** NNAPI (opt-in only) is skipped for inputs larger than this. */
        const val NNAPI_MAX_PIXELS = 512 * 512

        /** Process-wide: one ORT session at a time, one inference at a time. */
        @Volatile private var GLOBAL = ReentrantLock()
        @Volatile private var epoch = 0L
        @Volatile private var owner: OnnxLineArtModel? = null

        private const val POLL_MS = 200L
        private const val GRACE_MS = 2_000L
        private const val WARM_WAIT_MS = 500L

        /** A single-thread executor that can be swapped out when its thread is stuck. Benchmarks get their own. */
        private class Worker(private val name: String) {
            @Volatile var ex: ExecutorService = make()
            private fun make(): ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, name).apply { isDaemon = true } }
            fun replace(old: ExecutorService) {
                synchronized(this) {
                    if (ex === old) {
                        old.shutdownNow()
                        ex = make()
                    }
                }
            }
        }

        private val INFER = Worker("onnx-infer")
        private val BENCH = Worker("onnx-bench")

        /** True when the engine lock was free within [ms] (used to await a cancelled run's release). */
        fun awaitRelease(ms: Long): Boolean {
            val l = GLOBAL
            if (!l.tryLock(ms, TimeUnit.MILLISECONDS)) return false
            l.unlock()
            return true
        }

        /**
         * Circuit breaker: abandon whatever holds the engine (a stuck native run) and continue with a fresh lock.
         * The orphan closes its own session when (if) it returns; nothing else ever waits on it.
         */
        fun tripBreaker(by: OnnxLineArtModel? = null) {
            synchronized(this) {
                epoch++
                GLOBAL = ReentrantLock()
                val o = owner
                owner = null
                o?.abandonSession()
                by?.abandonSession()
            }
        }

        /**
         * v2: NNAPI used to be auto-selected by a first-launch benchmark and crashed the system UI on fp16
         * models. Reset any stored NNAPI/auto choice to XNNPACK and drop old NNAPI timings. Idempotent.
         */
        fun migratePrefs(context: Context) {
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (p.getInt(KEY_PREFS_VERSION, 0) >= PREFS_VERSION) return
            val e = p.edit()
            if (p.getString(KEY_ACCEL, null)?.startsWith("NNAPI") == true) e.putString(KEY_ACCEL, "XNNPACK")
            val choice = p.getString("accel_choice", null)
            if (choice == null || choice == "auto" || choice.startsWith("nnapi")) e.putString("accel_choice", "xnnpack")
            e.remove(KEY_BENCH_PREFIX + "NNAPI_GPU").remove(KEY_BENCH_PREFIX + "NNAPI_NPU").remove("auto_accel_done")
            e.putInt(KEY_PREFS_VERSION, PREFS_VERSION).apply()
        }

        fun savedAccel(context: Context): Accel? =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ACCEL, null)?.let { n -> Accel.values().firstOrNull { it.name == n } }

        /** Last benchmark result (ms) stored for [a], if any. */
        fun savedBenchmarkMs(context: Context, a: Accel): Long? =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_BENCH_PREFIX + a.name, -1L).takeIf { it >= 0 }
    }

    private fun upsample(src: FloatArray, sw: Int, sh: Int, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        val sx = sw.toFloat() / w
        val sy = sh.toFloat() / h
        for (y in 0 until h) {
            val fy = ((y + 0.5f) * sy - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = floor(fy).toInt()
            val y1 = min(sh - 1, y0 + 1)
            val ay = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) * sx - 0.5f).coerceIn(0f, (sw - 1).toFloat())
                val x0 = floor(fx).toInt()
                val x1 = min(sw - 1, x0 + 1)
                val ax = fx - x0
                val a = src[y0 * sw + x0] * (1 - ax) + src[y0 * sw + x1] * ax
                val b = src[y1 * sw + x0] * (1 - ax) + src[y1 * sw + x1] * ax
                out[y * w + x] = a * (1 - ay) + b * ay
            }
        }
        return out
    }
}
