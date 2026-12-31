package app.customgram.core

import app.customgram.ui.tr
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import app.customgram.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.InterruptedIOException
import java.io.RandomAccessFile

/** Reads a Telegram file while it is still downloading, so playback starts at once. */
@OptIn(UnstableApi::class)
class TgSource : BaseDataSource(true) {
    private var uri: Uri? = null; private var id = 0; private var pos = 0L; private var left = 0L; private var raf: RandomAccessFile? = null; private var begun = false
    override fun open(spec: DataSpec): Long {
        transferInitializing(spec); uri = spec.uri; id = spec.uri.lastPathSegment!!.toInt(); pos = spec.position; val size = spec.uri.getQueryParameter("size")?.toLongOrNull() ?: 0L
        left = if (spec.length != C.LENGTH_UNSET.toLong()) spec.length else if (size > 0) maxOf(0, size - pos) else Long.MAX_VALUE
        if (Tg.file(id, null).value.path == null) Tg.fetch(id, pos); begun = true; transferStarted(spec); return if (left == Long.MAX_VALUE) C.LENGTH_UNSET.toLong() else left
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0; if (left == 0L) return C.RESULT_END_OF_INPUT
        val want = minOf(len.toLong(), left).toInt()
        try { while (true) {
            if (raf == null) Tg.file(id, null).value.path?.let { p -> raf = RandomAccessFile(p, "r").also { it.seek(pos) } }
            val r = raf; val n = if (r != null) r.read(b, off, want) else runBlocking { Tg.part(id, pos, minOf(want, 262144)) }?.let { d -> System.arraycopy(d, 0, b, off, d.size); d.size } ?: 0
            if (r != null && n < 0) return C.RESULT_END_OF_INPUT
            if (n > 0) { pos += n; if (left != Long.MAX_VALUE) left -= n; bytesTransferred(n); return n }
            Thread.sleep(60)
        } } catch (e: InterruptedException) { throw InterruptedIOException() }
    }
    override fun getUri() = uri
    override fun close() { raf?.close(); raf = null; uri = null; if (begun) { begun = false; transferEnded() } }
}

@Immutable data class Now(val song: Song, val on: Boolean, val length: Long, val speed: Float, val queue: List<Song>, val loop: Int = 0, val shuffle: Boolean = false, val waiting: Boolean = false) {
    val label get() = when (speed) { 1f -> "1×"; 2f -> "2×"; 1.5f -> "1,5×"; else -> "0,5×" }
}

/** The one player for voice messages, round videos and music. It keeps going when the person leaves the chat or the app. */
@OptIn(UnstableApi::class)
object Play {
    val now = MutableStateFlow<Now?>(null)
    /** Position from 0 to 1. Read it in draw code: it changes every frame. */
    val at = mutableFloatStateOf(0f)
    private var ctx: Context? = null
    private var player: ExoPlayer? = null; private var control: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null; private var tick: Job? = null; private var talk = 1f; private var view: TextureView? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    fun init(c: Context) { ctx = c.applicationContext }

    fun uri(id: Int, path: String?, size: Long): Uri = if (path != null) Uri.fromFile(File(path)) else Uri.parse("tg://file/${id}?size=${size}")
    fun source(c: Context): DataSource.Factory { val plain = DefaultDataSource.Factory(c); return DataSource.Factory { object : DataSource { var d: DataSource? = null; val l = ArrayList<TransferListener>()
        override fun addTransferListener(t: TransferListener) { l += t }
        override fun open(s: DataSpec): Long { val x: DataSource = if (s.uri.scheme == "tg") TgSource() else plain.createDataSource(); l.forEach { x.addTransferListener(it) }; d = x; return x.open(s) }
        override fun read(b: ByteArray, o: Int, n: Int) = d!!.read(b, o, n)
        override fun getUri() = d?.uri
        override fun close() { d?.close(); d = null } } } }
    fun engine(): ExoPlayer? { player?.let { return it }; val c = ctx ?: return null
        return ExoPlayer.Builder(c).setMediaSourceFactory(DefaultMediaSourceFactory(source(c))).setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true).setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build().also { p -> player = p
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(on: Boolean) = sync()
                override fun onPlayWhenReadyChanged(on: Boolean, r: Int) = sync()
                override fun onMediaItemTransition(m: MediaItem?, r: Int) { sync(); val s = now.value?.song ?: return; if (s.fresh) Tg.listened(s.chatId, s.msgId) }
                override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) { if (now.value?.song?.track == Track.Music) { p.pause(); p.seekTo(0, 0) } else stop() } else sync() }
                override fun onPlayerError(e: PlaybackException) { Tg.toast.value = tr("Не удалось воспроизвести запись"); stop() }
            }) } }
    private fun sync() { val p = player ?: return; val n = now.value ?: return; val i = p.currentMediaItemIndex
        now.value = n.copy(song = n.queue.getOrNull(i) ?: n.song, on = p.playWhenReady && p.playbackState != Player.STATE_ENDED, length = p.duration.takeIf { it > 0 } ?: 0L, waiting = p.playbackState == Player.STATE_BUFFERING, loop = p.repeatMode, shuffle = p.shuffleModeEnabled)
        if (p.isPlaying) { if (tick?.isActive != true) tick = scope.launch { while (isActive) { val d = p.duration; if (d > 0) at.floatValue = (p.currentPosition.toFloat() / d).coerceIn(0f, 1f); delay(24) } } } else { tick?.cancel(); if (p.duration > 0) at.floatValue = (p.currentPosition.toFloat() / p.duration).coerceIn(0f, 1f) } }

    /** Plays [s], or pauses and continues it when it is already the current one. */
    fun toggle(s: Song, queue: List<Song> = listOf(s)) {
        val n = now.value; if (n?.song?.key == s.key && n.song.fileId == s.fileId) { pause(n.on); return }
        val p = engine() ?: return; val q = if (queue.any { it.key == s.key }) queue else listOf(s); val i = q.indexOfFirst { it.key == s.key }; val music = s.track == Track.Music; at.floatValue = 0f
        now.value = Now(q[i], true, s.seconds * 1000L, if (music) 1f else talk, q, waiting = true)
        p.repeatMode = Player.REPEAT_MODE_OFF; p.shuffleModeEnabled = false; p.setPlaybackSpeed(if (music) 1f else talk)
        p.setMediaItems(q.map { x -> MediaItem.Builder().setMediaId("${x.key}").setUri(uri(x.fileId, Tg.file(x.fileId, x.path).value.path ?: x.path, x.size)).setMediaMetadata(MediaMetadata.Builder().setTitle(x.title).setArtist(x.artist).apply { x.cover?.let { c -> (Tg.file(c.fileId, c.path).value.path ?: c.path)?.let { setArtworkUri(Uri.fromFile(File(it))) } } }.build()).build() }, i, 0L)
        view?.let { p.setVideoTextureView(it) }; p.prepare(); p.play(); if (s.fresh) Tg.listened(s.chatId, s.msgId)
        if (control == null) ctx?.let { c -> runCatching { control = MediaController.Builder(c, SessionToken(c, ComponentName(c, PlayService::class.java))).buildAsync() } }
    }
    fun pause(on: Boolean = true) { val p = player ?: return; if (on) p.pause() else p.play() }
    fun next() { player?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() else it.seekTo(0, 0) } }
    fun previous() { player?.let { if (it.currentPosition > 3000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun seek(f: Float) { val p = player ?: return; if (p.duration > 0) { p.seekTo((p.duration * f.coerceIn(0f, 1f)).toLong()); at.floatValue = f.coerceIn(0f, 1f) } }
    fun jump(i: Int) { player?.let { it.seekTo(i, 0); it.play() } }
    fun loop() { player?.let { it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }; sync() } }
    fun shuffle() { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled; sync() } }
    fun faster() { val n = now.value ?: return; val v = when (n.speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> .5f; else -> 1f }; if (n.song.track != Track.Music) talk = v; player?.setPlaybackSpeed(v); now.value = n.copy(speed = v) }
    fun stop() { tick?.cancel(); now.value = null; at.floatValue = 0f; player?.run { stop(); clearMediaItems() }; control?.let { MediaController.releaseFuture(it) }; control = null; ctx?.stopService(Intent(ctx, PlayService::class.java)) }
    fun show(v: TextureView) { view = v; player?.setVideoTextureView(v) }
    fun hide(v: TextureView) { if (view === v) { view = null; player?.clearVideoTextureView(v) } }
    /** Voice and round messages play one after another while they have not been heard yet. */
    fun follow(m: MsgUi, all: List<MsgUi>): List<Song> { val i = all.indexOfFirst { it.id == m.id }; val first = song(m) ?: return emptyList(); if (i < 0 || !first.fresh) return listOf(first)
        return listOf(first) + all.subList(0, i).asReversed().mapNotNull { x -> song(x) }.takeWhile { it.fresh } }
    fun song(m: MsgUi): Song? { val who = m.sender ?: if (m.out) tr("Ты") else Tg.open.value?.takeIf { it.id == m.chatId }?.title.orEmpty(); return when (val b = m.body) {
        is Body.Voice -> Song(m.id, b.fileId, b.path, b.size, Track.Voice, who, tr("Голосовое, ") + m.time, b.duration, chatId = m.chatId, msgId = m.id, fresh = !m.out && !b.listened)
        is Body.Video -> if (b.note) Song(m.id, b.fileId, b.path, b.size, Track.Note, who, tr("Кружок, ") + m.time, b.duration, b.thumb, m.chatId, m.id, !m.out && !b.viewed) else null
        else -> null } }
}

/** Lock-screen and notification controls. */
@OptIn(UnstableApi::class)
class PlayService : MediaSessionService() {
    private var session: MediaSession? = null
    override fun onCreate() { super.onCreate(); val p = Play.engine() ?: return
        setMediaNotificationProvider(androidx.media3.session.DefaultMediaNotificationProvider.Builder(this).setChannelId("play").setChannelName(app.customgram.R.string.playing).build().apply { setSmallIcon(app.customgram.R.drawable.ic_stat) })
        session = MediaSession.Builder(this, p).setSessionActivity(PendingIntent.getActivity(this, 7, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build() }
    override fun onGetSession(c: MediaSession.ControllerInfo) = session
    override fun onTaskRemoved(i: Intent?) { if (Play.now.value?.on != true) stopSelf() }
    override fun onDestroy() { session?.release(); session = null; super.onDestroy() }
}
