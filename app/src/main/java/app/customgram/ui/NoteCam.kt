package app.customgram.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.customgram.core.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

/** Records a round message: either camera or both at once, with pauses and camera changes on the way. */
@Stable class NoteCam(front: Boolean, dual: Boolean) {
    var rolling by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var front by mutableStateOf(front); private set
    var dual by mutableStateOf(dual); private set
    var done by mutableStateOf(false); private set
    /** Length in seconds, refreshed on every frame by the input bar. */
    var at by mutableFloatStateOf(0f)
    val rig = Rig(480, 480, false, 1_700_000); private val eyes = Eyes(rig, false); private var file: File? = null; private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main); private var where: Pair<Context, LifecycleOwner>? = null
    val seconds get() = rig.seconds; val level get() = rig.level

    /** What went wrong, shown in the circle together with a way out. */
    var trouble by mutableStateOf<String?>(null); private set
    suspend fun start(ctx: Context, owner: LifecycleOwner) { if (sample) { rolling = true; return }; where = ctx to owner; trouble = null; CamLog.begin(ctx, "Кружок, ${if (dual) "две камеры" else if (front) "фронтальная" else "основная"}"); Eyes.describe(ctx); rig.onError = { m -> scope.launch { trouble = m } }
        eyes.onLost = { scope.launch { if (!done) { if (rolling && !paused) pause(); Tg.toast.value = tr("Камера отключилась. Запись на паузе"); delay(800); if (!done) rebind() } } }
        try { if (!eyes.bind(ctx, owner, front, dual)) { lone(); eyes.bind(ctx, owner, front, false) }; if (done) return
            // Recording begins with the first picture, so a camera that stays silent never leaves a running clock over a black circle.
            val f = File(ctx.filesDir, "out/${System.nanoTime()}").apply { mkdirs() }.let { File(it, "note.mp4") }; file = f; rig.record(f, true) { ok -> scope.launch { if (ok) rolling = true else trouble = tr("Камера работает, но запись не началась") } }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { CamLog.fail("кружок", e); if (!done) trouble = tr("Камера не дала картинку") }; CamLog.save() }
    fun again() { val (c, o) = where ?: return; scope.launch { start(c, o) } }
    private fun lone() { dual = false; Tg.toast.value = tr("Вторая камера не включилась, снимаю одной") }
    fun flip() { front = !front; if (dual) rig.swap = front else rebind() }
    fun both() { dual = !dual; if (!dual) rig.swap = false; rebind() }
    private fun rebind() { val (c, o) = where ?: return; scope.launch { try { if (!eyes.bind(c, o, front, dual)) { lone(); eyes.bind(c, o, front, false) } } catch (e: CancellationException) { throw e } catch (e: Exception) { CamLog.fail("смена камеры", e); if (!done) Tg.toast.value = tr("Не получилось сменить камеру") }; CamLog.save() } }
    /** Out of sight the system takes the camera away, so the recording waits on pause. */
    fun asleep() { if (sample || done || where == null) return; if (rolling && !paused) pause(); scope.launch { eyes.sleep() } }
    fun awake() { if (sample || done || where == null || trouble != null) return; rebind() }
    fun pause() { paused = !paused; rig.pause(paused) }
    fun stop(send: Boolean, then: (File, Int, Int) -> Unit) { if (done) return; val f = file; val keep = send && rolling; if (send && !rolling) Tg.toast.value = tr("Слишком коротко"); rolling = false; done = true
        rig.stop { s -> end(); if (keep && f != null && s != null && s > .7f) then(f, 480, maxOf(1, s.roundToInt()).coerceAtMost(60)) else { f?.delete(); if (keep) Tg.toast.value = if (s == null) tr("Кружок записать не получилось") else tr("Слишком коротко") } } }
    private fun end() { done = true; rolling = false; scope.launch { eyes.close(); rig.release() } }
    fun cancel() { if (!done) stop(false) { _, _, _ -> } }
    companion object { /** Swipes on the chat are off while the camera screen is open. */ var busy = false; internal var sample = false }
}

/** Live picture of the mixer. */
@Composable fun RigView(rig: Rig, modifier: Modifier) { val ctx = LocalContext.current; val conf = androidx.compose.ui.platform.LocalConfiguration.current; LaunchedEffect(conf) { rig.turn = runCatching { ctx.display?.rotation }.getOrNull() ?: 0 }
    AndroidView({ c -> TextureView(c).apply { surfaceTextureListener = object : TextureView.SurfaceTextureListener { var s: Surface? = null
        override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { s = Surface(t).also { rig.screen(it, w, h) } }
        override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) { rig.resize(w, h) }
        override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { val x = s; rig.noScreen { x?.release(); t.release() }; return false }
        override fun onSurfaceTextureUpdated(t: SurfaceTexture) {} } } }, modifier) }

/** Camera screen of a round message. It lies over the whole chat, [foot] keeps it clear of the input bar with the send button. */
@Composable fun NoteOverlay(c: NoteCam, l: Look, foot: Dp, onGone: () -> Unit) { val progress = { c.at / 60f }
    val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val z = remember { Animatable(0f) }; val hot = if (l.ash) Color(0xFFFF7A33) else lerp(l.accent, Color.White, .25f); val spin = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val cuts = remember { mutableStateListOf<Float>() }
    LaunchedEffect(c) { launch { z.animateTo(1f, spring(.68f, 300f)) }; c.start(ctx, owner) }; androidx.lifecycle.compose.LifecycleStartEffect(c) { c.awake(); onStopOrDispose { c.asleep() } }; LaunchedEffect(c.done) { if (c.done) { z.animateTo(0f, tween(180)); onGone() } }; DisposableEffect(c) { NoteCam.busy = true; onDispose { NoteCam.busy = false; c.cancel() } }; LaunchedEffect(c.paused) { if (c.paused) cuts += progress() }
    fun flip() { if (c.dual) c.flip() else scope.launch { spin.animateTo(90f, tween(140)); c.flip(); spin.snapTo(-90f); spin.animateTo(0f, tween(260)) } }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = z.value.coerceIn(0f, 1f) }) {
        Box(Modifier.matchParentSize().background(Color(0xD9000000)).pointerInput(Unit) { detectTapGestures {} })
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(bottom = foot), Alignment.Center) { val side = minOf(maxWidth - 44.dp, maxHeight - 150.dp, 420.dp).coerceAtLeast(110.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.testTag("note").size(side).graphicsLayer { scaleX = .4f + .6f * z.value; scaleY = scaleX; rotationY = spin.value; cameraDistance = 14f * density }) {
                RigView(c.rig, Modifier.fillMaxSize().padding(10.dp).clip(CircleShape).background(Color(0xFF111111)))
                if (c.dual) { val s = c.rig.inset; val w = side - 20.dp; Box(Modifier.offset(10.dp + w * (s[0] - s[2]), 10.dp + w * (s[1] - s[2])).size(w * s[2] * 2).clip(CircleShape).tap(tr("Поменять камеры местами"), depth = .9f) { c.flip() }) }
                Canvas(Modifier.fillMaxSize()) { val w = 4.5f * density; val a = 360f * progress().coerceIn(0f, 1f); val tl = Offset(w, w); val s = Size(size.width - 2 * w, size.height - 2 * w); drawArc(Color(0x33FFFFFF), 0f, 360f, false, tl, s, style = Stroke(w)); drawArc(hot.copy(alpha = if (c.paused) .55f else 1f), -90f, a, false, tl, s, style = Stroke(w, cap = StrokeCap.Round)); val r = s.width / 2
                    fun on(t: Float) = Math.toRadians((t - 90).toDouble()).let { Offset(center.x + r * cos(it).toFloat(), center.y + r * sin(it).toFloat()) }
        cuts.forEach { drawCircle(Color.White, 2.6f * density, on(360f * it)) }
        val p = on(a); drawCircle(Brush.radialGradient(listOf(hot.copy(alpha = .8f), Color.Transparent), p, 18 * density), 18 * density, p) }
                if (!c.rolling && !c.done && c.trouble == null) Box(Modifier.align(Alignment.Center)) { Spin(36.dp, Color.White) }
                c.trouble?.let { t -> Column(Modifier.align(Alignment.Center).padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) { T(t, 17f, Color.White, weight = 500, align = androidx.compose.ui.text.style.TextAlign.Center); Spacer(Modifier.height(16.dp)); Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { NoteWord(tr("Ещё раз")) { c.again() }; NoteWord(tr("Скопировать отчёт")) { copyReport(ctx) } } } }
                androidx.compose.animation.AnimatedVisibility(c.paused, Modifier.align(Alignment.Center), enter = scaleIn(bouncy(), .5f) + fadeIn(), exit = scaleOut() + fadeOut()) { Box(Modifier.size(78.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { I(Ic.Pause, 34.dp, Color.White) } } }
            Spacer(Modifier.height(22.dp)); CompositionLocalProvider(LocalGlass provides null) { Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                NoteKey(Ic.Flip, if (c.dual) tr("Поменять местами") else tr("Другая камера"), false, 58.dp, l) { flip() }; NoteKey(if (c.paused) Ic.Play else Ic.Pause, if (c.paused) tr("Продолжить") else tr("Пауза"), c.paused, 70.dp, l) { c.pause() }; NoteKey(Ic.Duo, tr("Две камеры"), c.dual, 58.dp, l) { c.both() } } } }
    } }
}
@Composable private fun NoteWord(t: String, f: () -> Unit) = Box(Modifier.tap(t, depth = .94f, onClick = f).background(Color(0x40FFFFFF), CircleShape).padding(horizontal = 14.dp, vertical = 10.dp)) { T(t, 14.5f, Color.White, weight = 500, lines = 1) }
fun copyReport(ctx: Context) { val s = CamLog.text(ctx); if (s.isBlank()) { Tg.toast.value = tr("Отчёта пока нет. Нажми «Проверить»"); return }; ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("", s)); Tg.toast.value = tr("Отчёт скопирован") }
/** Checks both cameras and the recording on this very phone. */
@Composable fun CameraPage(back: (() -> Unit)?) { val ctx = LocalContext.current; val owner = LocalLifecycleOwner.current; val scope = rememberCoroutineScope(); var busy by remember { mutableStateOf<String?>(null) }; var res by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }; var text by remember { mutableStateOf(CamLog.text(ctx)) }; val l = LocalLook.current
    val need = arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO); fun go() { if (busy != null) return; busy = ""; res = emptyList(); scope.launch { try { Play.stop(); res = Eyes.check(ctx.applicationContext, owner) { busy = it } } finally { busy = null; text = CamLog.text(ctx) } } }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { if (need.all { ctx.has(it) }) go() else Tg.toast.value = tr("Для кружка нужны камера и микрофон") }
    Page1(tr("Проверка камеры"), back) { MainBtn(busy?.let { if (it.isEmpty()) tr("Проверяю…") else tr("Проверяю: {0}", it) } ?: tr("Проверить"), enabled = busy == null) { if (need.all { ctx.has(it) }) go() else ask.launch(need) }
        if (res.isNotEmpty()) Card { res.forEach { (n, ok) -> Item(n, value = if (ok) tr("работает") else tr("не работает"), color = if (ok) l.text else Color(0xFFFF7A7F)) } }
        if (text.isNotBlank() && busy == null) { GhostBtn(tr("Скопировать отчёт"), Ic.Copy) { copyReport(ctx) }; Hint(text) } else Hint(tr("Приложение по очереди включит каждую камеру, снимет пару секунд и сотрёт запись. Займёт около 15 секунд.")) } }
@Composable private fun NoteKey(i: ImageVectorAlias, t: String, on: Boolean, size: Dp, l: Look, f: () -> Unit) { val c by animateColorAsState(if (on) l.accent else Color(0x33FFFFFF), label = "k"); Column(Modifier.width(92.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(size).tap(t, depth = .86f, onClick = f).background(c, CircleShape).border(1.3.dp, Color.White.copy(alpha = .28f), CircleShape), Alignment.Center) { AnimatedContent(i, transitionSpec = { scaleIn(bouncy(), .4f) + fadeIn() togetherWith fadeOut(tween(80)) }, label = "nk") { I(it, size * .42f, if (on) l.onAccent else Color.White) } }; Spacer(Modifier.height(6.dp)); T(t, 11.5f, Color(0xFFD0D0D0), lines = 2, align = androidx.compose.ui.text.style.TextAlign.Center) } }
private typealias ImageVectorAlias = androidx.compose.ui.graphics.vector.ImageVector
