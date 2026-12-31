package app.customgram.core

import app.customgram.ui.tr
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.lifecycle.LifecycleOwner
import app.customgram.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

/** What happened to the camera, step by step. It stays on the phone; the person can copy it when something goes wrong. */
object CamLog {
    private val lines = ArrayDeque<String>(); private var t0 = 0L; private var file: File? = null
    @Synchronized fun begin(c: Context, what: String) { file = File(c.filesDir, "camera.txt"); lines.clear(); t0 = System.nanoTime(); add("${what}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), Customgram ${BuildConfig.VERSION_NAME}") }
    @Synchronized fun add(s: String) { android.util.Log.i("Eyes", s); if (lines.size > 400) lines.removeFirst(); lines += "%.2f %s".format(java.util.Locale.ROOT, (System.nanoTime() - t0) / 1e9, s) }
    fun fail(what: String, e: Throwable) { android.util.Log.e("Eyes", what, e); add("ОШИБКА ${what}: ${e.javaClass.simpleName} ${e.message.orEmpty().take(300)}" + (e.cause?.let { " ← ${it.javaClass.simpleName} ${it.message.orEmpty().take(160)}" } ?: "")) }
    @Synchronized fun save() { runCatching { file?.writeText(lines.joinToString("\n")) } }
    @Synchronized fun text(c: Context): String = if (lines.isNotEmpty()) lines.joinToString("\n") else runCatching { File(c.filesDir, "camera.txt").readText() }.getOrDefault("")
}

/** Opens cameras for the mixer. First directly through the system, for both cameras in every pair the phone has; when a single camera stays silent that way, through CameraX. */
class Eyes(private val rig: Rig, private val wide: Boolean) {
    private val thread = HandlerThread("eyes").apply { start() }; private val h = Handler(thread.looper); private val exec = Executor { r -> if (!h.post(r)) r.run() }
    private val lock = Mutex(); private var provider: ProcessCameraProvider? = null; @Volatile private var closed = false
    private class Cam(val id: String) { var dev: CameraDevice? = null; var port: Rig.Port? = null; val gone = CompletableDeferred<Unit>() }
    private val cams = ArrayList<Cam>()
    /** The system or another app took a camera that was already showing a picture. */
    var onLost: () -> Unit = {}
    // The emulator needs far longer than a phone.
    private val slow = if (BuildConfig.DEMO) 6 else 1

    /** True when the wanted picture is there; false when a second camera was wanted and only one works. Throws when there is no picture at all. */
    suspend fun bind(ctx: Context, owner: LifecycleOwner, front: Boolean, dual: Boolean): Boolean = lock.withLock {
        val cm = ctx.getSystemService(CameraManager::class.java); rest(); live(); for (n in 1..8) if (cm.cameraIdList.isEmpty()) delay(250); rig.fault?.let { throw IllegalStateException(it) }
        if (dual) { val all = pairs(cm); CamLog.add("пары камер: ${all.joinToString { "${it.first}+${it.second}" }.ifEmpty { "нет" }}")
            for ((b, f) in all.take(4)) { rig.blank(); rig.dual = true; rig.swap = front; if (start(cm, listOf(b to 0, f to 1))) { CamLog.add("две камеры дают картинку"); return true }; CamLog.add("пара ${b}+${f} картинку не дала") }
            rig.dual = false; return false }
        rig.dual = false; rig.blank(); val id = ids(cm, if (front) CameraMetadata.LENS_FACING_FRONT else CameraMetadata.LENS_FACING_BACK).firstOrNull() ?: ids(cm, null).firstOrNull()
        if (id != null) { if (start(cm, listOf(id to 0))) { CamLog.add("камера ${id} даёт картинку"); return true }; CamLog.add("камера ${id} напрямую картинку не дала") }
        rig.blank(); x(ctx, owner, front); if (!rig.awaitLit(6000L * slow) { closed }) { live(); throw IllegalStateException("no picture") }; CamLog.add("картинка есть через CameraX"); true }
    /** A camera may refuse once, for instance while another app is still letting it go, so a refusal is tried again. */
    private suspend fun start(cm: CameraManager, want: List<Pair<String, Int>>): Boolean { for (n in 0..1) { val opened = direct(cm, want); if (opened && rig.awaitLit(4500L * slow) { closed }) return true; rest(); live(); if (opened) return false; delay(700); rig.blank() }; return false }
    private fun live() { if (closed) throw CancellationException("closed") }

    private fun facing(cm: CameraManager, id: String) = runCatching { cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) }.getOrNull()
    private fun ids(cm: CameraManager, side: Int?) = cm.cameraIdList.filter { id -> val c = runCatching { cm.getCameraCharacteristics(id) }.getOrNull(); c != null && (side == null || c.get(CameraCharacteristics.LENS_FACING) == side) && c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE) == true }
    /** Pairs the phone itself lists come first, then the main back camera with every front one: many phones open them together without announcing it. */
    private fun pairs(cm: CameraManager): List<Pair<String, String>> { val b = ids(cm, CameraMetadata.LENS_FACING_BACK); val f = ids(cm, CameraMetadata.LENS_FACING_FRONT); fun rank(l: List<String>, s: String) = l.indexOf(s).let { if (it < 0) 50 else it }
        val sets = if (Build.VERSION.SDK_INT >= 30) runCatching { cm.concurrentCameraIds.toList() }.getOrDefault(emptyList()) else emptyList()
        val listed = sets.flatMap { s -> s.filter { facing(cm, it) == CameraMetadata.LENS_FACING_BACK }.flatMap { x -> s.filter { facing(cm, it) == CameraMetadata.LENS_FACING_FRONT }.map { x to it } } }.sortedBy { rank(b, it.first) * 10 + rank(f, it.second) }
        return (listed + b.take(1).flatMap { x -> f.map { x to it } }).distinct() }

    private suspend fun direct(cm: CameraManager, want: List<Pair<String, Int>>): Boolean = withContext(Dispatchers.IO) { try {
        // Both cameras have to be open before either starts, otherwise the phone refuses the second one.
        val opened = want.map { (id, i) -> i to open(cm, id) }
        for ((i, c) in opened) { val ch = cm.getCameraCharacteristics(c.id); val z = size(ch, want.size > 1); val sensor = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90; val port = rig.port(i, z, sensor); c.port = port; val d = c.dev!!
            val s = session(d, port.surface); val q = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD); q.addTarget(port.surface); fps(ch)?.let { q.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
            if (ch.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.contains(CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO) == true) q.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            s.setRepeatingRequest(q.build(), object : CameraCaptureSession.CaptureCallback() { var n = 0; override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, t: TotalCaptureResult) { if (n++ == 0) CamLog.add("камера ${c.id}: первый снимок") }
                override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) { if (n++ < 3) CamLog.add("камера ${c.id}: снимок не удался, ${f.reason}") } }, h)
            CamLog.add("камера ${c.id}: ${z.width}×${z.height}, поворот ${sensor}") }
        true } catch (e: TimeoutCancellationException) { CamLog.fail("камера", e); false } catch (e: CancellationException) { throw e } catch (e: Exception) { CamLog.fail("камера", e); false } }

    @SuppressLint("MissingPermission") private suspend fun open(cm: CameraManager, id: String): Cam { val c = Cam(id); synchronized(cams) { cams += c }
        withTimeout(4000L * slow) { suspendCancellableCoroutine<Unit> { k -> cm.openCamera(id, exec, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) { c.dev = d; CamLog.add("камера ${id} открыта"); if (k.isActive) k.resume(Unit) else d.close() }
            override fun onClosed(d: CameraDevice) { c.gone.complete(Unit) }
            override fun onDisconnected(d: CameraDevice) { lost(d, "отобрана системой") }
            override fun onError(d: CameraDevice, e: Int) { lost(d, "ошибка ${e}") }
            private fun lost(d: CameraDevice, s: String) { CamLog.add("камера ${id}: ${s}"); val was = c.dev != null; d.close(); if (k.isActive) k.resumeWithException(IllegalStateException(s)) else if (was && !closed) onLost() } }) } }; return c }
    private suspend fun session(d: CameraDevice, s: Surface): CameraCaptureSession = withTimeout(4000L * slow) { suspendCancellableCoroutine { k -> d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, listOf(OutputConfiguration(s)), exec, object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(x: CameraCaptureSession) { if (k.isActive) k.resume(x) }
        override fun onConfigureFailed(x: CameraCaptureSession) { if (k.isActive) k.resumeWithException(IllegalStateException("session refused")) } })) } }
    private fun size(ch: CameraCharacteristics, two: Boolean): Size { val all = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.let { it.getOutputSizes(SurfaceTexture::class.java) ?: it.getOutputSizes(ImageFormat.PRIVATE) }.orEmpty().toList(); val want = if (wide) 16f / 9 else 4f / 3; val low = if (wide && !two) 1080 else 720; 
        fun area(z: Size) = z.width * z.height
        fun short(z: Size) = minOf(z.width, z.height)
        val fit = all.filter { short(it) <= 1080 && maxOf(it.width, it.height) <= 1920 }.ifEmpty { all }; val shaped = fit.filter { abs(maxOf(it.width, it.height).toFloat() / short(it) - want) < .03f }
        return shaped.filter { short(it) >= low }.minByOrNull(::area) ?: shaped.maxByOrNull(::area) ?: fit.filter { short(it) >= 480 }.minByOrNull(::area) ?: fit.maxByOrNull(::area) ?: Size(640, 480) }
    private fun fps(ch: CameraCharacteristics): Range<Int>? = ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.filter { it.upper == 30 && it.lower >= 10 }?.minByOrNull { it.lower }

    private suspend fun x(ctx: Context, owner: LifecycleOwner, front: Boolean) = withContext(Dispatchers.Main) { CamLog.add("пробую через CameraX"); val p = provider ?: ProcessCameraProvider.awaitInstance(ctx).also { provider = it }; p.unbindAll()
        val want = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA; val sel = if (p.hasCamera(want)) want else if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA; val info = p.getCameraInfo(sel)
        p.bindToLifecycle(owner, sel, Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(if (wide) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy(if (wide) Size(1920, 1080) else Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build().apply { setSurfaceProvider({ it.run() }) { r -> rig.input(0, r, info.getSensorRotationDegrees(Surface.ROTATION_0)) } }) }

    /** Lets every camera go and waits until the phone has really closed them. */
    private suspend fun rest() = withContext(NonCancellable) { provider?.let { p -> withContext(Dispatchers.Main) { runCatching { p.unbindAll() } }; delay(350) }; provider = null
        val old = synchronized(cams) { cams.toList().also { cams.clear() } }; if (old.isEmpty()) return@withContext
        withContext(Dispatchers.IO) { old.forEach { runCatching { it.dev?.close() } }; withTimeoutOrNull(1500L * slow) { old.forEach { if (it.dev != null) it.gone.await() } } }; old.forEach { it.port?.free?.invoke() } }
    /** Gives the cameras back while the app is out of sight. */
    suspend fun sleep() = lock.withLock { rest() }
    @OptIn(DelicateCoroutinesApi::class) fun close() { if (closed) return; closed = true; GlobalScope.launch { lock.withLock { rest() }; thread.quitSafely(); CamLog.save() } }

    companion object {
        /** Cameras of this phone, for the report. */
        fun describe(ctx: Context) { val cm = ctx.getSystemService(CameraManager::class.java); runCatching { cm.cameraIdList.forEach { id -> val c = cm.getCameraCharacteristics(id); CamLog.add("камера ${id}: ${when (c.get(CameraCharacteristics.LENS_FACING)) { 0 -> "фронтальная"; 1 -> "основная"; else -> "внешняя" }}, поворот ${c.get(CameraCharacteristics.SENSOR_ORIENTATION)}, уровень ${c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)}, линз ${if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds.size else 0}") } }.onFailure { CamLog.fail("список камер", it) }
            if (Build.VERSION.SDK_INT >= 30) runCatching { CamLog.add("вместе по списку телефона: ${cm.concurrentCameraIds.joinToString { it.joinToString("+") }.ifEmpty { "нет" }}, признак ${ctx.packageManager.hasSystemFeature("android.hardware.camera.concurrent")}") }.onFailure { CamLog.fail("список пар", it) } }
        /** Tries every way of filming for a moment and writes down what came out of it. */
        suspend fun check(ctx: Context, owner: LifecycleOwner, say: (String) -> Unit): List<Pair<String, Boolean>> { CamLog.begin(ctx, "Проверка камеры"); describe(ctx); val out = ArrayList<Pair<String, Boolean>>()
            for ((name, front, dual) in listOf(Triple(app.customgram.ui.tr("Основная камера"), false, false), Triple(app.customgram.ui.tr("Фронтальная камера"), true, false), Triple(app.customgram.ui.tr("Обе камеры сразу"), false, true))) { say(name); CamLog.add("— ${name}"); val rig = Rig(480, 480, false, 1_700_000); val eyes = Eyes(rig, false); val f = File(ctx.cacheDir, "check.mp4")
                val ok = try { eyes.bind(ctx, owner, front, dual) && run { delay(900); val b = rig.photo(96, 96); val px = b?.let { p -> (0 until 96 step 8).flatMap { x -> (0 until 96 step 8).map { y -> p.getPixel(x, y).let { ((it shr 16 and 255) + (it shr 8 and 255) + (it and 255)) / 3 } } } }.orEmpty(); CamLog.add("снимок: ${if (px.isEmpty()) "нет" else "яркость ${px.min()}–${px.max()}, средняя ${px.average().toInt()}"}")
                    val began = CompletableDeferred<Boolean>(); rig.record(f, true) { began.complete(it) }; val go = withTimeoutOrNull(8000) { began.await() } == true; delay(2200); val end = CompletableDeferred<Float?>(); rig.stop { end.complete(it) }; val s = withTimeoutOrNull(30_000) { end.await() }; CamLog.add("запись: ${if (go) "началась" else "не началась"}, ${s?.let { "%.1f с".format(it) } ?: "файла нет"}, ${f.length()} байт, кадров ${rig.drawn}/${rig.coded}"); px.isNotEmpty() && px.max() > 6 && s != null }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { CamLog.fail(name, e); false } finally { eyes.close(); rig.release(); f.delete() }
                out += name to ok; CamLog.add(if (ok) "${name}: работает" else "${name}: НЕ работает"); delay(700) }
            CamLog.save(); return out }
    }
}
