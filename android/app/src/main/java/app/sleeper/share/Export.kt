package app.sleeper.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import app.sleeper.core.Mode
import app.sleeper.core.Night
import app.sleeper.core.Stats
import app.sleeper.design.Look
import app.sleeper.design.LookPainter
import app.sleeper.design.Sticker
import app.sleeper.design.dawn
import app.sleeper.design.nightLashes
import app.sleeper.night.Reel
import app.sleeper.phone.Store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max

/** Makes the files that leave the phone. Everything is drawn by the same code as the editor's preview. */
@OptIn(UnstableApi::class)
object Export {
    private const val W = 720
    private const val H = 1280

    private fun folder(c: Context) = File(c.cacheDir, "share").apply { mkdirs() }
    private fun painter(c: Context, goal: Float) = LookPainter(TextMeasurer(createFontFamilyResolver(c), Density(1f), LayoutDirection.Ltr, 64), goal)

    private fun picture(w: Int, h: Int, draw: DrawScope.() -> Unit): Bitmap {
        val b = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(b), Size(w.toFloat(), h.toFloat()), draw)
        return b.asAndroidBitmap()
    }

    suspend fun film(c: Context, night: Night, look: Look, goal: Float, onProgress: (Float) -> Unit): File = withContext(Dispatchers.Main) {
        folder(c).listFiles().orEmpty().forEach { it.delete() }
        val out = File(folder(c), "Sleeper ${night.day}.mp4")
        val millis = night.frames * 1000L / Reel.FPS
        val from = (millis * look.from).toLong(); val to = (millis * look.to).toLong().coerceAtLeast(from + 200)
        val paint = painter(c, goal)

        val overlay = object : BitmapOverlay() {
            private var last: Bitmap? = null; private var key = -1L
            override fun getBitmap(us: Long): Bitmap {
                // Overlays are drawn before the film is sped up, so this is time on the original film.
                val at = ((from + us / 1000f) / millis).coerceIn(0f, 1f)
                val frame = us * Reel.FPS / 1_000_000
                last?.let { if (look.timer == app.sleeper.design.Timer.None || frame == key) return it }
                key = frame
                return picture(W, H) { with(paint) { paint(night, look, at) } }.also { last = it }
            }
        }
        val item = MediaItem.Builder().setUri(Uri.fromFile(Store.file(night, night.video!!)))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(from).setEndPositionMs(to).build()).build()
        val effects = buildList {
            add(Presentation.createForWidthAndHeight(W, H, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP))
            add(OverlayEffect(listOf(overlay)))
            if (look.speed != 1f) add(SpeedChangeEffect(look.speed))
            if (look.speed > 1f) add(FrameDropEffect.createDefaultFrameDropEffect(Reel.FPS.toFloat()))
        }
        val edited = EditedMediaItem.Builder(item).setRemoveAudio(true).setEffects(Effects(emptyList(), effects)).build()
        var watch: kotlinx.coroutines.Job? = null
        try {
            suspendCancellableCoroutine { k ->
                val t = Transformer.Builder(c).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(object : Transformer.Listener {
                    override fun onCompleted(x: Composition, r: ExportResult) { if (k.isActive) k.resume(Unit) }
                    override fun onError(x: Composition, r: ExportResult, e: ExportException) { if (k.isActive) k.resumeWithException(e) }
                }).build()
                t.start(edited, out.path)
                k.invokeOnCancellation { t.cancel() }
                watch = CoroutineScope(Dispatchers.Main).launch { val h = ProgressHolder(); while (isActive) { if (t.getProgress(h) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(h.progress / 100f); delay(100) } }
            }
        } finally { watch?.cancel() }
        out
    }

    suspend fun still(c: Context, night: Night, look: Look, goal: Float): File = withContext(Dispatchers.Default) {
        val cover = night.cover?.takeIf { night.mode == Mode.Film }?.let { BitmapFactory.decodeFile(Store.file(night, it).path) }?.asImageBitmap()
        val b = picture(W * 3 / 2, H * 3 / 2) {
            if (cover != null) {
                val s = max(size.width / cover.width, size.height / cover.height); val w = (cover.width * s).toInt(); val h = (cover.height * s).toInt()
                drawImage(cover, dstOffset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), dstSize = IntSize(w, h))
            } else {
                dawn(0.18f + night.hours.coerceIn(0f, 9f) / 9f * 0.42f)
                if (look.sticker != Sticker.Lashes) {
                    drawContext.canvas.save(); drawContext.transform.translate(size.width * 0.07f, size.height * 0.33f)
                    val was = drawContext.size; drawContext.size = Size(was.width * 0.86f, was.height * 0.3f)
                    nightLashes(night, 54, still = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f), snore = androidx.compose.ui.graphics.Color(0xFF2A0A05))
                    drawContext.size = was; drawContext.canvas.restore()
                }
            }
            with(painter(c, goal)) { paint(night, look.copy(timer = app.sleeper.design.Timer.None), 1f) }
        }
        write(c, b, "Sleeper ${night.day}.png")
    }

    suspend fun week(c: Context, stats: Stats, name: String): File = withContext(Dispatchers.Default) {
        write(c, picture(W * 3 / 2, H * 3 / 2) { with(painter(c, stats.goal)) { week(stats, name) } }, "Sleeper week.png")
    }

    private fun write(c: Context, b: Bitmap, name: String): File { val f = File(folder(c), name); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return f }

    fun send(c: Context, f: File) {
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val type = if (f.extension == "mp4") "video/mp4" else "image/png"
        c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).apply { clipData = android.content.ClipData.newRawUri("", uri) }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    suspend fun keep(c: Context, f: File) = withContext(Dispatchers.IO) {
        val film = f.extension == "mp4"
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, if (film) "video/mp4" else "image/png") }
        val where = if (film) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        if (Build.VERSION.SDK_INT >= 29) { v.put(MediaStore.MediaColumns.RELATIVE_PATH, "$where/Sleeper"); v.put(MediaStore.MediaColumns.IS_PENDING, 1) }
        else @Suppress("DEPRECATION") { val d = File(Environment.getExternalStoragePublicDirectory(where), "Sleeper").apply { mkdirs() }; v.put(MediaStore.MediaColumns.DATA, File(d, f.name).path) }
        val table = if (film) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = c.contentResolver.insert(table, v) ?: error("The gallery said no")
        c.contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        if (Build.VERSION.SDK_INT >= 29) c.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }
}
