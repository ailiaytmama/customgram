package app.customgram.core

import app.customgram.ui.tr
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.*
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.SurfaceRequest
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.*

/** Mixes one or two cameras into one picture, shows it and records it with sound. Cameras can be switched, swapped and paused while it records. */
class Rig(private val w: Int, private val h: Int, private val hevc: Boolean, private val bitrate: Int) {
    private class Eye { var tex = 0; var st: SurfaceTexture? = null; val m = FloatArray(16); var aspect = 1f; var fresh = false; var live = false; @Volatile var got = false; var next: SurfaceTexture? = null; var old: (() -> Unit)? = null }
    private val thread = HandlerThread("rig").apply { start() }; private val gl = Handler(thread.looper); private val eyes = arrayOf(Eye(), Eye())
    private var dpy = EGL14.EGL_NO_DISPLAY; private var egl = EGL14.EGL_NO_CONTEXT; private var conf: EGLConfig? = null; private var none = EGL14.EGL_NO_SURFACE; private var screen = EGL14.EGL_NO_SURFACE; private var sw = 0; private var sh = 0; private var target = EGL14.EGL_NO_SURFACE; private var prog = 0
    @Volatile var dual = false; @Volatile var swap = false
    /** Centre and radius of the small circle, as shares of the picture width (y from the top, as a share of the height). */
    @Volatile var inset = floatArrayOf(.737f, .737f, .155f)
    /** Display rotation in quarter turns. */
    @Volatile var turn = 0
    @Volatile private var tape: Tape? = null
    val level get() = tape?.level ?: 0f; val seconds get() = tape?.seconds() ?: 0f
    /** True once every camera asked for has delivered its first picture. */
    val lit get() = eyes[0].got && (!dual || eyes[1].got)
    fun blank() = eyes.forEach { it.got = false }
    suspend fun awaitLit(ms: Long, stop: () -> Boolean = { false }) = kotlinx.coroutines.withTimeoutOrNull(ms) { while (!lit && !stop()) kotlinx.coroutines.delay(30); lit } == true
    /** Why drawing is impossible on this phone, if it is. */
    @Volatile var fault: String? = null; private set
    /** Frames drawn and frames given to the encoder, for the log. */
    var drawn = 0; private set
    var coded = 0; private set
    var onError: (String) -> Unit = {}

    init { gl.post { runCatching { setup() }.onFailure { CamLog.fail("графика", it); fault = "${it.message}"; onError(tr("Камера сейчас недоступна")) } } }

    private fun setup() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2); check(EGL14.eglInitialize(dpy, v, 0, v, 1))
        val n = IntArray(1); val c = arrayOfNulls<EGLConfig>(1); val a = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, 0x3142, 1, EGL14.EGL_NONE)
        EGL14.eglChooseConfig(dpy, a, 0, c, 0, 1, n, 0); if (n[0] == 0) { a[12] = EGL14.EGL_NONE; EGL14.eglChooseConfig(dpy, a, 0, c, 0, 1, n, 0) }; conf = checkNotNull(c[0]) { "no egl config" }
        egl = EGL14.eglCreateContext(dpy, conf, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0); none = EGL14.eglCreatePbufferSurface(dpy, conf, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(dpy, none, none, egl)) { "egl" }
        fun sh(t: Int, s: String) = GLES20.glCreateShader(t).also { GLES20.glShaderSource(it, s); GLES20.glCompileShader(it); val ok = IntArray(1); GLES20.glGetShaderiv(it, GLES20.GL_COMPILE_STATUS, ok, 0); check(ok[0] != 0) { GLES20.glGetShaderInfoLog(it) } }
        prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, sh(GLES20.GL_VERTEX_SHADER, "attribute vec2 p; uniform vec4 box; uniform vec4 crop; uniform vec2 rot; uniform mat4 m; varying vec2 uv; varying vec2 q; void main() { q = p; gl_Position = vec4(box.xy + p * box.zw, 0.0, 1.0); vec2 c = p * 0.5 * crop.xy; c = vec2(c.x * rot.x + c.y * rot.y, -c.x * rot.y + c.y * rot.x); uv = (m * vec4(c + 0.5, 0.0, 1.0)).xy; }"))
        GLES20.glAttachShader(prog, sh(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external : require\nprecision highp float; varying vec2 uv; varying vec2 q; uniform samplerExternalOES t; uniform float px; void main() { vec3 c = texture2D(t, uv).rgb; float a = 1.0; if (px > 0.0) { float d = length(q); a = 1.0 - smoothstep(1.0 - 1.5 * px, 1.0, d); c = mix(c, vec3(1.0), smoothstep(0.945 - px, 0.945 + px, d)); } gl_FragColor = vec4(c * a, a); }"))
        GLES20.glLinkProgram(prog)
        GLES20.glUseProgram(prog)
        val ok = IntArray(1); GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0); check(ok[0] != 0) { "link ${GLES20.glGetProgramInfoLog(prog)}" }; gpu = (tr("графика: {0}, {1}, запись {2}", GLES20.glGetString(GLES20.GL_RENDERER), GLES20.glGetString(GLES20.GL_VERSION), a[12] == 0x3142))
        // The corners live in graphics memory: a plain Java buffer may be cleaned up by the system while it is still being drawn from, which leaves a black picture.
        val b = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)); b.position(0); val vbo = IntArray(1); GLES20.glGenBuffers(1, vbo, 0); GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo[0]); GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, 32, b, GLES20.GL_STATIC_DRAW)
        val p = GLES20.glGetAttribLocation(prog, "p"); GLES20.glEnableVertexAttribArray(p); GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, 0); GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private var gpu = ""
    /** A place for camera pictures: the camera draws into [surface]; [free] is called once the camera is closed. */
    class Port(val surface: Surface, val free: () -> Unit)
    private fun make(i: Int, z: Size, sensor: Int): Port { check(egl != EGL14.EGL_NO_CONTEXT) { fault ?: "no graphics" }; if (gpu.isNotEmpty()) { CamLog.add(gpu); gpu = "" }
        val e = eyes[i]; EGL14.eglMakeCurrent(dpy, none, none, egl); val id = IntArray(1); GLES20.glGenTextures(1, id, 0); GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, id[0])
        for ((k, v) in listOf(GLES20.GL_TEXTURE_MIN_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_MAG_FILTER to GLES20.GL_LINEAR, GLES20.GL_TEXTURE_WRAP_S to GLES20.GL_CLAMP_TO_EDGE, GLES20.GL_TEXTURE_WRAP_T to GLES20.GL_CLAMP_TO_EDGE)) GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, k, v)
        val st = SurfaceTexture(id[0]); st.setDefaultBufferSize(z.width, z.height); val s = Surface(st)
        val shape = if (sensor % 180 != 0) z.height.toFloat() / z.width else z.width.toFloat() / z.height; e.next = st
        // The last picture of the previous camera stays until the new one delivers its first, so a change never flashes black.
        st.setOnFrameAvailableListener({ if (e.next === st) { CamLog.add("картинка ${i + 1} пошла"); e.got = true; e.next = null; e.old?.invoke(); e.old = null; e.st = st; e.tex = id[0]; e.aspect = shape }; if (e.st === st) { e.fresh = true; if (i == 0 || !eyes[0].live) draw() } }, gl)
        return Port(s) { s.release(); val drop = { st.release(); GLES20.glDeleteTextures(1, id, 0) }; if (!gl.post { if (e.st === st) e.old = drop else { if (e.next === st) e.next = null; drop() } }) st.release() } }
    /** Connects a camera opened directly. */
    suspend fun port(i: Int, z: Size, sensor: Int): Port = suspendCancellableCoroutine { k -> val ok = gl.post { val r = runCatching { make(i, z, sensor) }; if (k.isActive) k.resumeWith(r) else r.getOrNull()?.free?.invoke() }; if (!ok && k.isActive) k.resumeWith(Result.failure(IllegalStateException("closed"))) }
    /** Connects a camera opened by CameraX. */
    fun input(i: Int, r: SurfaceRequest, sensor: Int) { val ok = gl.post { try { val p = make(i, r.resolution, sensor); r.provideSurface(p.surface, { it.run() }) { p.free() } } catch (x: Exception) { CamLog.fail("вход камеры", x); r.willNotProvideSurface() } }; if (!ok) r.willNotProvideSurface() }

    fun screen(s: Surface, ww: Int, hh: Int) { gl.post { show(s, ww, hh, 0) } }
    private fun show(s: Surface, ww: Int, hh: Int, tries: Int) { if (egl == EGL14.EGL_NO_CONTEXT || !s.isValid) return; drop(); val x = runCatching { EGL14.eglCreateWindowSurface(dpy, conf, s, intArrayOf(EGL14.EGL_NONE), 0) }.onFailure { CamLog.fail("экран", it) }.getOrNull()
        if (x == null || x == EGL14.EGL_NO_SURFACE) { CamLog.add("экран не открылся, ошибка ${EGL14.eglGetError()}"); if (tries < 8) gl.postDelayed({ if (screen == EGL14.EGL_NO_SURFACE) show(s, ww, hh, tries + 1) }, 250); return }
        CamLog.add("экран ${ww}×${hh}"); screen = x; sw = ww; sh = hh; shown = 0; draw() }
    private var shown = 0
    /** Brightness of a few points, so that a black picture can be told from a missing one. */
    private fun probe(w: Int, h: Int): String { val b = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()); return listOf(.5f to .5f, .3f to .3f, .7f to .3f, .3f to .7f, .7f to .7f).joinToString(" ") { (x, y) -> b.rewind(); GLES20.glReadPixels((w * x).toInt(), (h * y).toInt(), 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b); "${((b.get(0).toInt() and 255) + (b.get(1).toInt() and 255) + (b.get(2).toInt() and 255)) / 3}" } }
    fun resize(ww: Int, hh: Int) = gl.post { sw = ww; sh = hh }
    fun noScreen(after: () -> Unit) { if (!gl.post { drop(); after() }) after() }
    private fun drop() { if (screen != EGL14.EGL_NO_SURFACE) { EGL14.eglMakeCurrent(dpy, none, none, egl); EGL14.eglDestroySurface(dpy, screen); screen = EGL14.EGL_NO_SURFACE } }

    private fun draw() { if (egl == EGL14.EGL_NO_CONTEXT) return; EGL14.eglMakeCurrent(dpy, none, none, egl)
        drawn++; for (e in eyes) if (e.fresh) runCatching { GLES20.glActiveTexture(GLES20.GL_TEXTURE0); e.st!!.updateTexImage(); e.st!!.getTransformMatrix(e.m); e.fresh = false; e.live = true }.onFailure { e.fresh = false; CamLog.fail("кадр", it) }
        if (screen != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(dpy, screen, screen, egl)) { scene(sw, sh); if (eyes.any { it.live }) { shown++; if (shown == 2 || shown == 40 || shown == 200) CamLog.add("на экране, кадр ${shown}: ${probe(sw, sh)}, ошибка ${GLES20.glGetError()}") }; if (!EGL14.eglSwapBuffers(dpy, screen) && shown < 400) CamLog.add("экран не обновился, ошибка ${EGL14.eglGetError()}") }
        val t = tape; if (t != null && target != EGL14.EGL_NO_SURFACE && t.rolling) { EGL14.eglMakeCurrent(dpy, target, target, egl); scene(w, h); EGLExt.eglPresentationTimeANDROID(dpy, target, t.nanos()); EGL14.eglSwapBuffers(dpy, target); coded++ }
    }
    private fun scene(vw: Int, vh: Int) { GLES20.glViewport(0, 0, vw, vh); GLES20.glClearColor(0f, 0f, 0f, 1f); GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); val both = dual && eyes[0].live && eyes[1].live; val big = if (both && swap) eyes[1] else if (eyes[0].live) eyes[0] else eyes[1]; if (!big.live) return
        GLES20.glDisable(GLES20.GL_BLEND); quad(big, 0f, 0f, 1f, 1f, vw.toFloat() / vh, 0f)
        if (both) { val s = inset; val r = s[2]; val ry = r * vw / vh; GLES20.glEnable(GLES20.GL_BLEND); quad(if (swap) eyes[0] else eyes[1], s[0] * 2 - 1, 1 - s[1] * 2, r * 2, ry * 2, 1f, 1f / (r * vw)) } }
    private fun quad(e: Eye, x: Float, y: Float, kx: Float, ky: Float, aspect: Float, px: Float) { val odd = turn % 2 != 0; val a = if (odd) 1 / e.aspect else e.aspect; val sx = if (a > aspect) aspect / a else 1f; val sy = if (a > aspect) 1f else a / aspect; val an = turn * PI.toFloat() / 2
        fun u(n: String) = GLES20.glGetUniformLocation(prog, n)
        GLES20.glUniform4f(u("box"), x, y, kx, ky)
        GLES20.glUniform4f(u("crop"), sx, sy, 0f, 0f)
        GLES20.glUniform2f(u("rot"), cos(an), sin(an))
        GLES20.glUniformMatrix4fv(u("m"), 1, false, e.m, 0); GLES20.glUniform1f(u("px"), px)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, e.tex); GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4) }

    /** A still picture of what is on screen now. */
    suspend fun photo(pw: Int, ph: Int): Bitmap? = suspendCancellableCoroutine { k -> val ok = gl.post { val b = runCatching {
        val s = EGL14.eglCreatePbufferSurface(dpy, conf, intArrayOf(EGL14.EGL_WIDTH, pw, EGL14.EGL_HEIGHT, ph, EGL14.EGL_NONE), 0); check(eyes.any { it.live }); EGL14.eglMakeCurrent(dpy, s, s, egl); scene(pw, ph)
        val buf = ByteBuffer.allocateDirect(pw * ph * 4).order(ByteOrder.nativeOrder()); GLES20.glReadPixels(0, 0, pw, ph, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf); EGL14.eglMakeCurrent(dpy, none, none, egl); EGL14.eglDestroySurface(dpy, s); buf.rewind()
        val raw = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888); raw.copyPixelsFromBuffer(buf); Bitmap.createBitmap(raw, 0, 0, pw, ph, android.graphics.Matrix().apply { postScale(1f, -1f) }, false) }.onFailure { Log.e("Rig", "photo", it) }.getOrNull(); if (k.isActive) k.resume(b) }; if (!ok && k.isActive) k.resume(null) }

    /** The usual encoder gets two chances, after that the one built into Android itself. */
    private fun tape(f: File, sound: Boolean): Tape { var last: Throwable? = null; for (soft in listOf(false, false, true)) { try { return Tape(f, sound, soft) } catch (e: Exception) { last = e; CamLog.fail("кодек", e); Thread.sleep(250) } }; throw last!! }
    fun record(f: File, sound: Boolean, started: (Boolean) -> Unit) { gl.post { val ok = runCatching { val t = tape(f, sound); target = EGL14.eglCreateWindowSurface(dpy, conf, t.surface, intArrayOf(EGL14.EGL_NONE), 0); check(target != EGL14.EGL_NO_SURFACE); t.roll(); tape = t; CamLog.add("запись началась, ${t.name}") }.onFailure { CamLog.fail("запись", it) }.isSuccess; started(ok) } }
    fun pause(on: Boolean) { tape?.pause(on) }
    /** Finishes the file and reports its length in seconds, or null when nothing was recorded. */
    fun stop(done: (Float?) -> Unit) { val t = tape; if (t == null) { done(null); return }; val s = t.seconds(); t.rolling = false; gl.post { EGL14.eglMakeCurrent(dpy, none, none, egl); if (target != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, target); target = EGL14.EGL_NO_SURFACE; tape = null; t.finish { ok -> done(if (ok) s else null) } } }
    fun release() { tape?.let { it.rolling = false; it.finish {} }; tape = null; gl.post { drop(); if (target != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, target); target = EGL14.EGL_NO_SURFACE }; gl.postDelayed({ runCatching { EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT); EGL14.eglDestroySurface(dpy, none); EGL14.eglDestroyContext(dpy, egl) }; egl = EGL14.EGL_NO_CONTEXT; thread.quitSafely() }, 900) }

    /** Encoders and the MP4 file. Time stands still while paused, so the pieces join without a gap. */
    private inner class Tape(file: File, private val sound: Boolean, soft: Boolean = false) {
        private val video: MediaCodec; val surface: Surface; private val mux = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); private val id = intArrayOf(-1, -1); private var open = false; private val early = ArrayList<Triple<Int, ByteArray, MediaCodec.BufferInfo>>(); private var written = 0
        @Volatile var rolling = false; @Volatile private var alive = true; @Volatile private var paused = false; private var t0 = 0L; private var gap = 0L; private var since = 0L; @Volatile var level = 0f; private var ears: Thread? = null; private var out: Thread? = null; private var ended = false; val name get() = runCatching { video.name }.getOrDefault("?")
        init { fun make(mime: String): MediaCodec { val f = MediaFormat.createVideoFormat(mime, w, h).apply { setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface); setInteger(MediaFormat.KEY_BIT_RATE, bitrate); setInteger(MediaFormat.KEY_FRAME_RATE, 30); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1) }; val c = if (soft) MediaCodec.createByCodecName(MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.first { it.isEncoder && it.isSoftwareOnly && it.supportedTypes.any { t -> t.equals(mime, true) } }.name) else MediaCodec.createEncoderByType(mime); try { c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE) } catch (e: Exception) { c.release(); throw e }; return c }
            video = if (hevc) runCatching { make("video/hevc") }.getOrElse { make("video/avc") } else make("video/avc"); surface = video.createInputSurface() }
        fun nanos() = System.nanoTime() - t0 - gap
        fun seconds(): Float = if (t0 == 0L) 0f else ((if (paused || !rolling) since else System.nanoTime()) - t0 - gap) / 1e9f
        fun roll() { video.start(); t0 = System.nanoTime(); since = t0; rolling = true; out = Thread { drain(video, 0) }.apply { start() }; if (sound) ears = Thread { listen() }.apply { start() } }
        fun pause(on: Boolean) { if (on == paused || !alive) return; if (on) { since = System.nanoTime(); paused = true; rolling = false } else { gap += System.nanoTime() - since; paused = false; rolling = true } }
        @Synchronized private fun track(k: Int, f: MediaFormat) { if (open || id[k] >= 0) return; id[k] = mux.addTrack(f); if (id[0] >= 0 && (!sound || id[1] >= 0)) go() }
        private fun go() { mux.start(); open = true; early.forEach { (a, b, i) -> if (id[a] >= 0) mux.writeSampleData(id[a], ByteBuffer.wrap(b), i) }; early.clear() }
        @Synchronized private fun write(k: Int, b: ByteBuffer, i: MediaCodec.BufferInfo) { if (i.size <= 0 || i.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return; if (k == 0) written++; if (open) { if (id[k] >= 0) mux.writeSampleData(id[k], b, i) } else { val a = ByteArray(i.size); b.position(i.offset); b.get(a); early += Triple(k, a, MediaCodec.BufferInfo().apply { set(0, i.size, i.presentationTimeUs, i.flags) }) } }
        private fun drain(c: MediaCodec, k: Int, once: Boolean = false) { val i = MediaCodec.BufferInfo(); while (true) { val n = c.dequeueOutputBuffer(i, if (once) 0L else 10_000L); if (n == MediaCodec.INFO_TRY_AGAIN_LATER) { if (once) return; continue }; if (n == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) track(k, c.outputFormat) else if (n >= 0) { write(k, c.getOutputBuffer(n)!!, i); c.releaseOutputBuffer(n, false); if (i.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return } } }
        @SuppressLint("MissingPermission") private fun listen() { val rate = 48000; var rec: AudioRecord? = null; val aac = MediaCodec.createEncoderByType("audio/mp4a-latm"); var n = 0L
            try { aac.configure(MediaFormat.createAudioFormat("audio/mp4a-latm", rate, 1).apply { setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); setInteger(MediaFormat.KEY_BIT_RATE, 96000); setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384) }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); aac.start()
                val size = max(8192, AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2); rec = AudioRecord(MediaRecorder.AudioSource.CAMCORDER, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size); val buf = ShortArray(1920); if (rec.state == AudioRecord.STATE_INITIALIZED) rec.startRecording(); CamLog.add("микрофон: ${rec.state}/${rec.recordingState}"); var first = true; var deaf = false
                while (alive) { var got = if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) rec.read(buf, 0, buf.size) else -1; if (got <= 0) { if (!deaf) { deaf = true; CamLog.add("микрофон молчит: ${got}") }; Thread.sleep(40); buf.fill(0); got = buf.size }; if (paused) continue; if (first) { first = false; n = (seconds() * rate).toLong().minus(got).coerceAtLeast(0) }; var top = 0; for (j in 0 until got) top = max(top, abs(buf[j].toInt())); level = level * .6f + .4f * (top / 9000f).coerceIn(0f, 1f)
                    val i = aac.dequeueInputBuffer(10_000); if (i >= 0) { aac.getInputBuffer(i)!!.apply { clear(); order(ByteOrder.nativeOrder()).asShortBuffer().put(buf, 0, got) }; aac.queueInputBuffer(i, 0, got * 2, n * 1_000_000 / rate, 0); n += got }; drain(aac, 1, true) }
                var i = -1; repeat(50) { if (i < 0) i = aac.dequeueInputBuffer(10_000) }; if (i >= 0) { aac.queueInputBuffer(i, 0, 0, n * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM); drain(aac, 1) }
            } catch (e: Exception) { CamLog.fail("звук", e) } finally { runCatching { rec?.stop() }; rec?.release(); runCatching { aac.stop() }; aac.release() } }
        fun finish(done: (Boolean) -> Unit) { synchronized(this) { if (ended) return; ended = true }; if (!paused) since = System.nanoTime(); rolling = false; alive = false; Thread { runCatching { ears?.join(3000); video.signalEndOfInputStream(); out?.join(20000) }.onFailure { CamLog.fail("остановка", it) }
            val ok = runCatching { synchronized(this) { check(written > 0) { "no frames" }; if (!open) { CamLog.add("звука нет, сохраняю только видео"); check(id[0] >= 0) { "no format" }; go() }; mux.stop() } }.onFailure { CamLog.fail("файл", it) }.isSuccess; runCatching { mux.release() }; runCatching { video.stop() }; video.release(); surface.release(); done(ok) }.start() }
    }
}
