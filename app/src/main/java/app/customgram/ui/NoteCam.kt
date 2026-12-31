package app.customgram.ui

import android.annotation.SuppressLint
import android.content.Context
import android.util.Rational
import android.view.Surface
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.customgram.core.*
import kotlinx.coroutines.*
import java.io.File

/** Records a square video for a round message. The camera can be flipped while recording. */
@Stable class NoteCam {
    var rolling by mutableStateOf(false); private set
    var front by mutableStateOf(true); private set
    var done by mutableStateOf(false); private set
    private var rec: Recording? = null; private var provider: ProcessCameraProvider? = null; private var file: File? = null; private var after: ((File, Int, Int) -> Unit)? = null; private var keep = false; private var t0 = 0L
    private val capture = VideoCapture.withOutput(androidx.camera.video.Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.SD, FallbackStrategy.higherQualityOrLowerThan(Quality.SD))).setTargetVideoEncodingBitRate(1_400_000).build())
    private val preview = Preview.Builder().build()

    suspend fun start(ctx: Context, owner: LifecycleOwner, view: PreviewView) {
        try { val p = ProcessCameraProvider.awaitInstance(ctx); provider = p; preview.surfaceProvider = view.surfaceProvider; bind(owner); if (!done) roll(ctx) } catch (e: CancellationException) { throw e } catch (e: Exception) { Tg.toast.value = "Камера сейчас недоступна"; end() }
    }
    private fun bind(owner: LifecycleOwner) { val p = provider ?: return; val sel = if (front && p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA; p.unbindAll()
        p.bindToLifecycle(owner, sel, UseCaseGroup.Builder().setViewPort(ViewPort.Builder(Rational(1, 1), Surface.ROTATION_0).setScaleType(ViewPort.FILL_CENTER).build()).addUseCase(preview).addUseCase(capture).build()) }
    fun flip(owner: LifecycleOwner) { front = !front; runCatching { bind(owner) } }
    @OptIn(ExperimentalPersistentRecording::class) @SuppressLint("MissingPermission")
    private fun roll(ctx: Context) { val f = File(ctx.filesDir, "out/${System.nanoTime()}").apply { mkdirs() }.let { File(it, "note.mp4") }; file = f
        rec = capture.output.prepareRecording(ctx, FileOutputOptions.Builder(f).build()).withAudioEnabled().asPersistentRecording().start(ContextCompat.getMainExecutor(ctx)) { e -> if (e is VideoRecordEvent.Start) { rolling = true; t0 = System.currentTimeMillis() } else if (e is VideoRecordEvent.Finalize) deliver() } }
    fun stop(send: Boolean, then: (File, Int, Int) -> Unit) { keep = send && rolling && System.currentTimeMillis() - t0 > 700; after = then; if (rec == null) end() else rec?.stop(); rolling = false; done = true }
    private fun deliver() { val f = file; val a = after; end(); if (!keep || f == null || a == null) { f?.delete(); return }
        Attach.scope.launch { runCatching { val (w, h, s) = Attach.videoSize(f); if (w != h) error("not square: $w×$h"); a(f, w, maxOf(1, s)) }.onFailure { Tg.toast.value = "Кружок записать не получилось" } } }
    private fun end() { runCatching { provider?.unbindAll() }; provider = null; rec = null; rolling = false; done = true }
    fun cancel() { keep = false; rec?.stop() ?: end(); done = true }
}

@Composable fun NoteOverlay(c: NoteCam, progress: () -> Float, l: Look, onGone: () -> Unit) {
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val z = remember { Animatable(0f) }; val view = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER } }; val hot = if (l.ash) Color(0xFFFF7A33) else lerp(l.accent, Color.White, .25f); val spin = remember { Animatable(0f) }; val scope = rememberCoroutineScope()
    LaunchedEffect(c) { launch { z.animateTo(1f, spring(.68f, 300f)) }; c.start(ctx, owner, view) }; LaunchedEffect(c.done) { if (c.done) { z.animateTo(0f, tween(180)); onGone() } }; DisposableEffect(c) { onDispose { if (!c.done) c.cancel() } }
    androidx.compose.ui.window.Popup(Alignment.TopCenter, properties = androidx.compose.ui.window.PopupProperties(clippingEnabled = false)) { BoxWithConstraints(Modifier.fillMaxWidth().fillMaxHeight(.82f).graphicsLayer { alpha = z.value.coerceIn(0f, 1f) }, Alignment.Center) { val side = minOf(maxWidth - 56.dp, 380.dp)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color(0xD9000000), Color(0xB0000000), Color.Transparent))))
        Box(Modifier.size(side).graphicsLayer { scaleX = .4f + .6f * z.value; scaleY = scaleX; rotationY = spin.value; cameraDistance = 14f * density }) { AndroidView({ view }, Modifier.fillMaxSize().padding(9.dp).clip(CircleShape).background(Color(0xFF111111)))
            Canvas(Modifier.fillMaxSize()) { val w = 4.5f * density; val a = 360f * progress().coerceIn(0f, 1f); val tl = Offset(w, w); val s = Size(size.width - 2 * w, size.height - 2 * w); drawArc(Color(0x33FFFFFF), 0f, 360f, false, tl, s, style = Stroke(w)); drawArc(hot, -90f, a, false, tl, s, style = Stroke(w, cap = StrokeCap.Round))
                val r = s.width / 2; val t = Math.toRadians((a - 90).toDouble()); val p = Offset(center.x + r * kotlin.math.cos(t).toFloat(), center.y + r * kotlin.math.sin(t).toFloat()); drawCircle(Brush.radialGradient(listOf(hot.copy(alpha = .8f), Color.Transparent), p, 18 * density), 18 * density, p) } }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)) { CompositionLocalProvider(LocalGlass provides null) { RoundBtn(Ic.Flip, "Сменить камеру") { scope.launch { spin.animateTo(90f, tween(140)); c.flip(owner); spin.snapTo(-90f); spin.animateTo(0f, tween(220)) } } } }
    } }
}
