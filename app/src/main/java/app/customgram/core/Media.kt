package app.customgram.core

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class Playing(val fileId: Int, val fraction: Float, val on: Boolean)

object VoicePlayer {
    val state = MutableStateFlow<Playing?>(null)
    private var mp: MediaPlayer? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun toggle(id: Int, path: String) {
        val p = mp; val s = state.value
        if (p != null && s?.fileId == id) { if (p.isPlaying) { p.pause(); state.value = s.copy(on = false) } else { p.start(); state.value = s.copy(on = true); tick(id) }; return }
        stop()
        mp = runCatching { MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            setDataSource(path); setOnCompletionListener { this@VoicePlayer.stop() }; prepare(); start()
        } }.onFailure { Tg.toast.value = "Не удалось воспроизвести запись" }.getOrNull() ?: return
        state.value = Playing(id, 0f, true); tick(id)
    }
    private fun tick(id: Int) { job?.cancel(); job = scope.launch { while (isActive) { val p = mp ?: break; if (!p.isPlaying) break; state.value = Playing(id, p.currentPosition.toFloat() / maxOf(1, p.duration), true); delay(60) } } }
    fun seek(f: Float) { mp?.let { it.seekTo((it.duration * f).toInt()); state.value = state.value?.copy(fraction = f) } }
    fun stop() { job?.cancel(); mp?.release(); mp = null; state.value = null }
}

class Recorder(private val ctx: Context) {
    private var rec: MediaRecorder? = null; private var file: File? = null; private var t0 = 0L
    private val levels = ArrayList<Int>()
    @Suppress("DEPRECATION")
    fun start(): Boolean {
        VoicePlayer.stop()
        val f = File(ctx.cacheDir, "voice-${System.currentTimeMillis()}.ogg")
        return runCatching {
            rec = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.OGG); setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                setAudioSamplingRate(48000); setAudioChannels(1); setAudioEncodingBitRate(32000); setOutputFile(f.path); prepare(); start()
            }
            file = f; t0 = System.currentTimeMillis(); levels.clear()
        }.onFailure { rec?.release(); rec = null }.isSuccess
    }
    fun level(): Int = (runCatching { rec?.maxAmplitude }.getOrNull() ?: 0).also { levels += it }
    fun stop(send: Boolean): Triple<File, Int, ByteArray>? {
        val ok = runCatching { rec?.stop() }.isSuccess; rec?.release(); rec = null
        val f = file ?: return null; file = null; val ms = System.currentTimeMillis() - t0
        if (!send || !ok || ms < 700) { f.delete(); return null }
        return Triple(f, maxOf(1, (ms / 1000).toInt()), TextOf.packWave(levels))
    }
}

object Attach {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Copies the picked item (TDLib needs a real path) and sends it as a photo, a video or a file. */
    suspend fun send(ctx: Context, chat: Long, uri: Uri, asFile: Boolean, replyTo: Long) = withContext(Dispatchers.IO) {
        try {
            val cr = ctx.contentResolver; val mime = cr.getType(uri).orEmpty()
            val dir = File(ctx.filesDir, "out/${System.nanoTime()}").apply { mkdirs() }
            when {
                !asFile && mime.startsWith("image/") && mime != "image/gif" -> photo(cr, uri, File(dir, "photo.jpg")).let { (f, w, h) -> Tg.sendPhoto(chat, f, w, h, replyTo = replyTo) }
                else -> {
                    val f = File(dir, name(cr, uri, mime)); cr.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
                    if (!asFile && mime.startsWith("video/")) MediaMetadataRetriever().run {
                        setDataSource(f.path); fun n(k: Int) = extractMetadata(k)?.toIntOrNull() ?: 0
                        val r = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION); val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        val d = n(MediaMetadataRetriever.METADATA_KEY_DURATION) / 1000; release()
                        Tg.sendVideo(chat, f, if (r % 180 == 0) w else h, if (r % 180 == 0) h else w, d, replyTo)
                    } else Tg.sendDoc(chat, f, replyTo)
                }
            }
        } catch (e: Exception) { Tg.toast.value = "Не удалось прочитать файл" }
        Unit
    }
    private fun name(cr: ContentResolver, uri: Uri, mime: String): String {
        val n = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        return n?.replace(Regex("[/\\\\\\u0000]"), "_")?.takeIf { it.isNotBlank() && it != "." && it != ".." } ?: ("file." + (MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"))
    }
    private fun photo(cr: ContentResolver, uri: Uri, out: File, max: Int = 1600): Triple<File, Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        val rot = cr.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= max) s *= 2
        val b = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }!!
        val k = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postScale(k, k); postRotate(rot.toFloat()) }, true)
        out.outputStream().use { r.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Triple(out, r.width, r.height)
    }
    fun open(ctx: Context, path: String, mime: String) {
        val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(path))
        val m = mime.ifBlank { MimeTypeMap.getSingleton().getMimeTypeFromExtension(File(path).extension.lowercase()) ?: "*/*" }
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, m).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { Tg.toast.value = "Нет приложения, которое открывает такой файл" }
    }
}
