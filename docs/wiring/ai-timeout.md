# AI -> CLASSIC silent fallback (45 s watchdog)

## Evidence
CI emulator (API 31, slow CPU): runs that fell back report genMs 51-54 s; runs that stayed AI took 40-47 s.
The watchdog was a fixed `OnnxLineArtModel.TIMEOUT_MS = 45_000`. 45 s of inference + ~6-9 s of pre/post work
(prep, crop, vectorize) = 51-54 s total. So the fallbacks are exactly the runs whose inference crossed 45 s.

## Root cause
1. `infer()` wrapped `locked { inferLocked }` in `guarded(..., 45 s)`. The 45 s covers lock wait (warm-up may hold
   the lock, up to 8 s), copying `lineart.onnx` from assets, session creation (ALL_OPT) AND the run. No scaling.
2. Input is ~768x768 (informative `maxPixels` = 768*768 = 0.59 MP; 1024 only at detail > 0.7, capped by maxPixels).
   workingSize 1024 only affects crop/prep, not inference size. On the emulator that run is ~40-50 s, right at the limit.
3. Timeout -> `InferenceTimeoutException` -> `withFallback` rethrows for the informative model (no other model to fall
   back to) -> `SketchPipeline.runAi` catches Throwable -> CLASSIC, silently (only `lastError` set).
4. Consecutive runs: a timeout called `releaseOrTrip`; if ORT did not release within 2 s (terminate is only checked
   between ops; slow CPU) the circuit breaker tripped: new lock, session abandoned, orphan thread keeps burning CPU
   (4 threads). The next run must rebuild the session and shares the CPU with the orphan -> slower -> times out again.
   There is no sticky "CLASSIC" flag; the breaker never forces CLASSIC itself.
5. Warm-up and asset copy: copy is one-time (size-checked); warm-up runs a 64 px dummy, small, but it holds the global
   lock during session creation, which counts against the 45 s.
Fallback=XNNPACK in dumps is the accel chain note (XNNPACK requested -> CPU etc.), not the timeout.

## Fix
- `watchdogMs(pixels, msPerMp)` = 30 s base + per-MP (cold 70 s/MP, or 3x the measured ms/MP of the last run),
  clamped 45..120 s. 768x768 cold = 71 s; 512x512 = 48 s.
- Plain timeout no longer opens the breaker: terminate, wait 15 s for release, trip only if still held
  (`shouldTripBreaker`). OOM / LinkageError (native) always trip.
- On timeout `infer` retries ONCE at long side 512 (`RETRY_LONG_SIDE`); ink is upsampled to the canvas as before.
- Still failing -> `SketcherGen AI_FALLBACK reason=... attempts=.. inferSize=..` and a toast:
  "AI was too slow - used Classic lines. Try a smaller size."
- Debug dump fields to add to crop.txt (DebugDump, not owned here): `aiAttempts=${SketchPipeline.lastAiAttempts}`,
  `aiInferSize=${SketchPipeline.lastAiInferSize}`, `fallbackReason=${SketchPipeline.lastFallbackReason}`.

Test: `AiWatchdogTest` (formula + breaker rule).
