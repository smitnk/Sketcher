package com.smitnk.sketcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.smitnk.sketcher.export.Renderer
import com.smitnk.sketcher.model.Layer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class ProjectMeta(val id: String, val name: String, val updatedAt: Long, val thumbPath: String?)

class LoadedProject(val snapshot: ProjectSnapshot, val source: Bitmap?)

private const val MAX_SOURCE_SIDE = 2048
private const val LEGACY_SOURCE = "source.jpg"

class ProjectRepository(context: Context) : ProjectStore {
    private val root = File(context.applicationContext.filesDir, "projects")

    private fun dir(id: String) = File(root, id)

    private fun safeId(id: String): Boolean = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /**
     * Saves [snapshot] (take it with Project.toSnapshot() on the main thread first). Each frame's reference photo
     * (FrameSnapshot.source) is stored as frame_<frameId>.jpg (JPEG 90); [source] is only the fallback photo of the
     * open frame for callers that do not attach photos to the snapshot. Returns the project id (new if [id] null).
     */
    override suspend fun save(id: String?, name: String, snapshot: ProjectSnapshot, source: Bitmap?): String =
        withContext(Dispatchers.IO) {
            val pid = id?.takeIf { safeId(it) } ?: UUID.randomUUID().toString()
            val d = dir(pid)
            d.mkdirs()
            // Photos first, project file last: a crash in between leaves the old project readable.
            val keep = HashSet<String>()
            for ((i, f) in snapshot.frames.withIndex()) {
                val fileName = frameFileName(f.id)
                val bmp = f.source ?: if (i == snapshot.currentFrameIndex) source else null
                val file = File(d, fileName)
                if (bmp != null && !bmp.isRecycled) {
                    keep.add(fileName)
                    // Re-encode the photo only when it is a different bitmap than the one last written (or the file is gone).
                    val key = "$pid/${f.id}"
                    val unchanged = synchronized(this@ProjectRepository) { lastSources[key]?.get() === bmp } && file.exists()
                    if (!unchanged) {
                        val tmp = File(d, "$fileName.tmp")
                        FileOutputStream(tmp).use {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)
                            it.fd.sync()
                        }
                        moveReplace(tmp, file)
                        synchronized(this@ProjectRepository) { lastSources[key] = java.lang.ref.WeakReference(bmp) }
                    }
                } else {
                    synchronized(this@ProjectRepository) { lastSources.remove("$pid/${f.id}") }
                }
            }
            writeAtomic(File(d, "project.skch"), ProjectCodec.encode(snapshot))
            writeAtomic(File(d, "name.txt"), name.toByteArray(Charsets.UTF_8))
            // Drop photos of deleted frames and the pre-frames single photo (its content now lives in frame_<id>.jpg).
            d.listFiles { f -> f.isFile && ((f.name.startsWith("frame_") && f.name.endsWith(".jpg") && f.name !in keep) || f.name == LEGACY_SOURCE) }
                ?.forEach { it.delete() }
            writeThumb(d, snapshot, source)
            pid
        }

    // Identity of the photo last written to disk per "<project>/<frame>", so autosaves skip the JPEG encode.
    private val lastSources = HashMap<String, java.lang.ref.WeakReference<Bitmap>>()

    private fun frameFileName(frameId: Long) = "frame_$frameId.jpg"

    suspend fun load(id: String): LoadedProject? = withContext(Dispatchers.IO) {
        if (!safeId(id)) return@withContext null
        val d = dir(id)
        val f = File(d, "project.skch")
        if (!f.exists()) return@withContext null
        val snap = try {
            ProjectCodec.decode(f.readBytes())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) { // includes OutOfMemoryError from a corrupt file
            android.util.Log.w("SketcherLoad", "cannot read project $id", t)
            return@withContext null
        }
        val sources = HashMap<Long, Bitmap?>()
        for (fr in snap.frames) {
            var file = File(d, frameFileName(fr.id))
            // Projects saved before frames existed keep their one photo in source.jpg.
            if (!file.exists() && snap.frames.size == 1) file = File(d, LEGACY_SOURCE)
            sources[fr.id] = if (file.exists()) decodeSource(file) else null
        }
        val withPhotos = snap.withSources(sources)
        LoadedProject(withPhotos, withPhotos.frames[withPhotos.currentFrameIndex].source)
    }

    /** Decodes the photo, subsampling so the long side stays <= [MAX_SOURCE_SIDE]; null on failure or OOM. */
    private fun decodeSource(src: File): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.absolutePath, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SOURCE_SIDE) sample *= 2
        BitmapFactory.decodeFile(
            src.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 },
        )
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        android.util.Log.w("SketcherLoad", "cannot decode source photo", t)
        null
    }

    /** Newest first. */
    suspend fun list(): List<ProjectMeta> = withContext(Dispatchers.IO) {
        val dirs = root.listFiles { f -> f.isDirectory } ?: return@withContext emptyList()
        dirs.mapNotNull { d ->
            val proj = File(d, "project.skch")
            if (!proj.exists()) return@mapNotNull null
            runCatching {
                val nameFile = File(d, "name.txt")
                val name = if (nameFile.exists()) nameFile.readText().ifBlank { "Untitled" } else "Untitled"
                val thumb = File(d, "thumb.png")
                ProjectMeta(d.name, name, proj.lastModified(), if (thumb.exists()) thumb.absolutePath else null)
            }.getOrElse { ProjectMeta(d.name, "Untitled", 0L, null) }
        }.sortedByDescending { it.updatedAt }
    }

    override suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        safeId(id) && dir(id).deleteRecursively()
    }

    override suspend fun rename(id: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        if (!safeId(id) || !File(dir(id), "project.skch").exists()) return@withContext false
        writeAtomic(File(dir(id), "name.txt"), newName.toByteArray(Charsets.UTF_8))
        true
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
        moveReplace(tmp, target)
    }

    /** Atomic rename over [target]; never deletes the old file first. */
    private fun moveReplace(tmp: File, target: File) {
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun writeThumb(d: File, s: ProjectSnapshot, source: Bitmap?) {
        var bmp: Bitmap? = null
        try {
            val f0 = s.frames.firstOrNull() ?: return // the first frame is the project's cover
            val photo = f0.source ?: if (s.currentFrameIndex == 0) source else null
            val scale = 360f / max(s.width, s.height).coerceAtLeast(1)
            val tw = max(1, (s.width * scale).roundToInt())
            val th = max(1, (s.height * scale).roundToInt())
            val b = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            bmp = b
            val c = Canvas(b)
            c.drawColor(Color.WHITE)
            c.scale(scale, scale)
            if (photo != null && !photo.isRecycled && f0.backgroundVisible) {
                val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                p.alpha = (f0.backgroundOpacity * 255f).roundToInt().coerceIn(0, 255)
                c.drawBitmap(photo, null, android.graphics.RectF(0f, 0f, s.width.toFloat(), s.height.toFloat()), p)
            }
            val layers = f0.layers.map { ls ->
                Layer(ls.id, ls.name).also { l ->
                    l.visible = ls.visible
                    l.opacity = ls.opacity
                    applyInk(l, ls)
                    val brushes = com.smitnk.sketcher.image.BrushType.values()
                    for (st in ls.strokes) {
                        l.strokes.add(
                            com.smitnk.sketcher.image.Stroke(
                                st.points, st.color, st.width,
                                brushes.getOrElse(st.brush) { com.smitnk.sketcher.image.BrushType.PEN }, st.alpha,
                            ),
                        )
                    }
                }
            }
            Renderer.drawLayers(c, s.width, s.height, layers)
            val tmp = File(d, "thumb.png.tmp")
            FileOutputStream(tmp).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            moveReplace(tmp, File(d, "thumb.png"))
        } catch (e: Throwable) {
            // thumbnail is best-effort
        } finally {
            bmp?.recycle()
        }
    }
}
