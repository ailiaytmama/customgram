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

data class Playing(val fileId: Int, val fraction: Float, val on: Boolean, val speed: Float = 1f) { val speedLabel get() = if (speed == 1f) "1×" else if (speed == 2f) "2×" else "1,5×" }

object VoicePlayer {
    val state = MutableStateFlow<Playing?>(null)
    private var mp: MediaPlayer? = null
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var speed = 1f
    fun faster() { speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }; mp?.takeIf { it.isPlaying }?.let { runCatching { it.playbackParams = it.playbackParams.setSpeed(speed) } }; state.value = state.value?.copy(speed = speed) }

    fun toggle(id: Int, path: String) {
        val p = mp; val s = state.value
        if (p != null && s?.fileId == id) { if (p.isPlaying) { p.pause(); state.value = s.copy(on = false) } else { p.start(); state.value = s.copy(on = true); tick(id) }; return }
        stop()
        mp = runCatching { MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            setDataSource(path); setOnCompletionListener { this@VoicePlayer.stop() }; prepare(); start(); if (speed != 1f) playbackParams = playbackParams.setSpeed(speed)
        } }.onFailure { Tg.toast.value = "Не удалось воспроизвести запись" }.getOrNull() ?: return
        state.value = Playing(id, 0f, true, speed); tick(id)
    }
    private fun tick(id: Int) { job?.cancel(); job = scope.launch { while (isActive) { val p = mp ?: break; if (!p.isPlaying) break; state.value = Playing(id, p.currentPosition.toFloat() / maxOf(1, p.duration), true, speed); delay(32) } } }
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
    /** Copies the picked items (TDLib needs real paths) and sends them; several photos and videos go out as one album. */
    suspend fun sendAll(ctx: Context, chat: Long, uris: List<Uri>, asFile: Boolean, album: Boolean, caption: String, replyTo: Long) = withContext(Dispatchers.IO) {
        val ready = uris.map { u -> async { runCatching { prepare(ctx, u, asFile) }.getOrNull() } }.awaitAll().filterNotNull()
        if (ready.size < uris.size) Tg.toast.value = if (ready.isEmpty()) "Не удалось прочитать файл" else "Часть файлов прочитать не удалось"
        Tg.sendAll(chat, ready.mapIndexed { i, f -> f(if (i == 0) caption.trim() else "") }, replyTo, album)
    }
    private fun prepare(ctx: Context, uri: Uri, asFile: Boolean): (String) -> org.drinkless.tdlib.TdApi.InputMessageContent {
        val cr = ctx.contentResolver; val mime = cr.getType(uri) ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(uri.toString().substringAfterLast('.', "").lowercase()).orEmpty()
        val dir = File(ctx.filesDir, "out/${System.nanoTime()}").apply { mkdirs() }
        if (!asFile && mime.startsWith("image/") && mime != "image/gif") return photo(cr, uri, File(dir, "photo.jpg")).let { (f, w, h) -> { c -> Tg.photo(f, w, h, c) } }
        val f = File(dir, name(cr, uri, mime)); cr.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        if (asFile || !mime.startsWith("video/")) return { c -> Tg.doc(f, c) }
        val (w, h, d) = videoSize(f); return { c -> Tg.video(f, w, h, d, c) }
    }
    fun avatar(cr: ContentResolver, uri: Uri, out: File) { photo(cr, uri, out, 1280) }
    fun videoSize(f: File): Triple<Int, Int, Int> = MediaMetadataRetriever().run {
        setDataSource(f.path); fun n(k: Int) = extractMetadata(k)?.toIntOrNull() ?: 0
        val r = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION); val w = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val h = n(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT); val d = n(MediaMetadataRetriever.METADATA_KEY_DURATION); release()
        Triple(if (r % 180 == 0) w else h, if (r % 180 == 0) h else w, (d + 500) / 1000) }
    /** Puts a downloaded photo or video into the phone gallery. */
    suspend fun save(ctx: Context, path: String, video: Boolean) = withContext(Dispatchers.IO) {
        val ok = runCatching { val f = File(path); val v = android.content.ContentValues().apply { put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "customgram-${System.currentTimeMillis()}." + if (video) "mp4" else "jpg"); put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg"); put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/Customgram" else "Pictures/Customgram") }
            val u = ctx.contentResolver.insert(if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)!!; ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } } }.isSuccess
        Tg.toast.value = if (ok) "Сохранено в галерею" else "Не удалось сохранить" }
    fun share(ctx: Context, path: String, mime: String) { val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(path))
        runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } }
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
