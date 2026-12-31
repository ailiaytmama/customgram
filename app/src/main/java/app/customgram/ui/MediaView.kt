package app.customgram.ui

import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.customgram.core.*
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieConstants
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream

/** Plays a file, or a Telegram file that is still downloading when [file] gives its id and size. The player lives exactly as long as the view is on screen. */
@OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable fun VideoView(path: String?, modifier: Modifier, file: Pair<Int, Long>? = null, play: Boolean = true, loop: Boolean = true, muted: Boolean = true, seekTo: Float? = null, onEnd: () -> Unit = {}, onTime: ((Float, Long) -> Unit)? = null) {
    val ctx = LocalContext.current; val player = remember(file?.first ?: path) { ExoPlayer.Builder(ctx).setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(Play.source(ctx))).build().apply { setMediaItem(MediaItem.fromUri(if (path != null) Uri.fromFile(File(path)) else Play.uri(file!!.first, null, file.second))); prepare() } }; val end by rememberUpdatedState(onEnd)
    DisposableEffect(player) { val l = object : Player.Listener { override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) end() } }; player.addListener(l); onDispose { player.release() } }
    LaunchedEffect(player, play, loop, muted) { player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF; player.volume = if (muted) 0f else 1f; player.playWhenReady = play }
    LaunchedEffect(player, seekTo) { if (seekTo != null && player.duration > 0) player.seekTo((player.duration * seekTo).toLong()) }
    if (onTime != null) LaunchedEffect(player) { while (true) { withFrameNanos {}; if (player.duration > 0) onTime(player.currentPosition.toFloat() / player.duration, player.duration) } }
    AndroidView({ TextureView(it).apply { isOpaque = false; player.setVideoTextureView(this) } }, modifier, update = { player.setVideoTextureView(it) })
}

@Composable fun rememberTgs(path: String?): LottieComposition? = produceState<LottieComposition?>(null, path) { if (path != null) value = withContext(Dispatchers.IO) { runCatching { LottieCompositionFactory.fromJsonInputStreamSync(GZIPInputStream(FileInputStream(path)), path).value }.getOrNull() } }.value
/** Sticker of any kind: picture, vector animation or video. */
@Composable fun StickerView(fileId: Int, path: String?, anim: String?, thumb: Pic?, modifier: Modifier, move: Boolean = true) {
    if (fileId == 0 || anim == null) { if (thumb != null) Remote(thumb, modifier, ContentScale.Fit); return }
    if (!move && thumb != null) { Remote(thumb, modifier, ContentScale.Fit); return }
    val st by remember(fileId) { Tg.file(fileId, path) }.collectAsState(); LaunchedEffect(fileId) { if (st.path == null) Tg.download(fileId, 6) }; val p = st.path
    when { anim == "tgs" -> { val c = rememberTgs(p); if (c != null) LottieAnimation(c, modifier, isPlaying = move, iterations = if (move) LottieConstants.IterateForever else 1) else if (thumb != null) Remote(thumb, modifier, ContentScale.Fit) else Box(modifier) }
        p != null && move -> Moving(fileId, p, "webm", thumb, modifier, px = 256, fps = 20); thumb != null -> Remote(thumb, modifier, ContentScale.Fit); else -> Box(modifier) }
}

private fun fit(w: Int, h: Int, max: Dp): DpSize { val r = if (w > 0 && h > 0) (w.toFloat() / h).coerceIn(.45f, 2.4f) else 1.3f; val mw = max.coerceAtMost(320.dp); val ww = if (r < .8f) mw * .74f else mw; return DpSize(ww, ww / r) }

@Composable fun BodyView(m: MsgUi, ink: Color, dim: Color, max: Dp, wide: Dp = max) {
    val ctx = LocalContext.current; val l = LocalLook.current
    when (val b = m.body) {
        is Body.Photo -> MediaTile(m, Modifier.size(fit(b.pic.w, b.pic.h, max)))
        is Body.Video -> if (b.note) Note(m, b, wide, dim) else MediaTile(m, Modifier.size(fit(b.w, b.h, max)))
        is Body.Voice -> { val n by Play.now.collectAsState(); val mine = n?.takeIf { it.song.msgId == m.id && it.song.chatId == m.chatId }; val play = { Play.toggle(Play.song(m)!!, Play.follow(m, Tg.open.value?.msgs.orEmpty())) }
            Column { Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp, if (l.pendant) 50.dp else 44.dp).tap(if (mine?.on == true) tr("Пауза") else tr("Слушать"), depth = .86f) { play() }.clip(if (l.pendant) GemShape else CircleShape).background(if (l.pendant) Brush.linearGradient(listOf(Color(0xFFEEF2F8), Color(0xFF7F8BA0))) else SolidColor(if (l.ash && m.out) Color(0xFF111111) else Color(0xFFF0F0F0))), Alignment.Center) { val c = if (l.ash && m.out) Color.White else Color(0xFF111111); if (mine?.waiting == true && mine.on) Spin(22.dp, c) else PlayIcon(mine?.on == true, 20.dp, c) }
                Spacer(Modifier.width(11.dp)); val on = if (l.pendant && !m.out) lerp(l.accent, Color.White, .35f) else ink
                Canvas(Modifier.size(132.dp, 32.dp).pointerInput(mine != null) { if (mine != null) { detectTapGestures { Play.seek(it.x / size.width) } } }.pointerInput(mine != null) { if (mine != null) detectHorizontalDragGestures { c, _ -> c.consume(); Play.seek((c.position.x / size.width).coerceIn(0f, 1f)) } }) { val f = if (mine != null) Play.at.floatValue else 0f; val k = b.wave.size; val s = size.width / k; b.wave.forEachIndexed { i, v -> val h = (4 + 26 * v) * density; val p = (f * k - i).coerceIn(0f, 1f); drawRoundRect(ink.copy(alpha = if (!b.listened && !m.out) .65f else .38f), Offset(i * s, (size.height - h) / 2), Size(2.6f * density, h), CornerRadius(2 * density)); if (p > 0) drawRoundRect(on, Offset(i * s, (size.height - h) / 2), Size(2.6f * density, h), CornerRadius(2 * density), alpha = p) } }
                Spacer(Modifier.width(7.dp)); if (mine != null) Box(Modifier.tap(tr("Скорость")) { Play.faster() }.background(ink.copy(alpha = .16f), CircleShape).padding(horizontal = 7.dp, vertical = 3.dp)) { T(mine.label, 12.5f, ink, weight = 600) } else T(TextOf.duration(b.duration), 13f, dim)
                Spacer(Modifier.width(7.dp)); Decode(m, b.said, b.duration, ink) }
                SaidText(b.said, ink, dim) } }
        is Body.Audio -> SongRow(b.song, ink, dim, { Tg.open.value?.msgs?.mapNotNull { (it.body as? Body.Audio)?.song }?.asReversed().orEmpty() })
        is Body.Sticker -> { val r = (b.w.toFloat() / maxOf(1, b.h)).coerceIn(.4f, 2f); val side = if (b.fileId == 0) 90.dp else 172.dp; if (b.fileId != 0 || b.pic != null) StickerView(b.fileId, null, b.anim, b.pic, Modifier.width(side * minOf(1f, r)).aspectRatio(r)) else Text(b.emoji.ifBlank { tr("Стикер") }, fontSize = 68.sp, lineHeight = 82.sp) }
        is Body.Doc -> { val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState()
            Row(Modifier.padding(vertical = 3.dp).tap(if (st.path != null) tr("Открыть файл") else tr("Скачать файл"), depth = .97f) { val p = st.path; if (p == null) Tg.download(b.fileId, 16) else if (ThemeFile.fits(b.name)) ThemeFile.ask.value = File(p) to b.name else Attach.open(ctx, p, b.mime) }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).background(ink.copy(alpha = .14f), RoundedCornerShape(14.dp)), Alignment.Center) { if (st.active) Ring(st.progress, ink, 30.dp) else I(if (st.path != null) Ic.File else Ic.Save, 22.dp, ink) }; Spacer(Modifier.width(11.dp))
                Column { T(b.name, 15f, ink, weight = 500, lines = 1); T(if (st.active) tr("Скачиваю, {0}%", (st.progress * 100).toInt()) else if (st.path != null && ThemeFile.fits(b.name)) tr("Применить тему") else if (st.path != null) tr("Открыть, ") + TextOf.size(b.size) else tr("Скачать, ") + TextOf.size(b.size), 13f, dim) } } }
        else -> {}
    }
}
@Composable fun Ring(p: Float, c: Color, size: Dp) { val a by animateFloatAsState(p.coerceIn(.03f, 1f), tween(200), label = "r"); val w = with(androidx.compose.ui.platform.LocalDensity.current) { 2.6.dp.toPx() }; Canvas(Modifier.size(size)) { drawArc(c.copy(alpha = .25f), 0f, 360f, false, style = Stroke(w)); drawArc(c, -90f, 360 * a, false, style = Stroke(w, cap = StrokeCap.Round)) } }

/** Photo, video or GIF inside a bubble. Opens the viewer from its own place on screen. */
@Composable fun MediaTile(m: MsgUi, modifier: Modifier, corner: Dp = 14.dp) {
    val at = remember { arrayOfNulls<LayoutCoordinates>(1) }; val b = m.body; val shape = RoundedCornerShape(corner); val open = { at[0]?.takeIf { it.isAttached }?.let { Viewer.open(m, it.boundsInWindow()) }; Unit }
    val video = b as? Body.Video; val thumb = (b as? Body.Photo)?.pic ?: video?.thumb; val st = if (video != null) remember(video.fileId) { Tg.file(video.fileId, video.path) }.collectAsState().value else null
    LaunchedEffect(video?.fileId) { if (video != null && video.gif && st?.path == null && video.size < 12_000_000) Tg.download(video.fileId, 4) }
    Box(modifier.onGloballyPositioned { at[0] = it }.tap(if (video != null) tr("Открыть видео") else tr("Открыть фото"), depth = .98f) { open() }.clip(shape).background(Color(0x33808080)), Alignment.Center) {
        if (thumb != null) Remote(thumb, Modifier.fillMaxSize())
        if (video != null) { if (video.gif && st?.path != null) VideoView(st.path, Modifier.fillMaxSize()) else Box(Modifier.size(52.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { if (st?.active == true) Ring(st.progress, Color.White, 40.dp) else I(Ic.Play, 24.dp, Color.White) }
            Box(Modifier.align(Alignment.TopStart).padding(7.dp).background(Color(0x99000000), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)) { T(if (video.gif) "GIF" else TextOf.duration(video.duration) + if (st?.path == null) ", " + TextOf.size(video.size) else "", 12f, Color.White) } }
        if (m.sent == Sent.Sending) Box(Modifier.size(46.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { Spin(30.dp, Color.White) }
    }
}

/** Rows sized so that every picture keeps close to its own proportions. */
@Composable fun AlbumGrid(ms: List<MsgUi>, width: Dp) {
    val ratio = { m: MsgUi -> val (w, h) = when (val b = m.body) { is Body.Photo -> b.pic.w to b.pic.h; is Body.Video -> b.w to b.h; else -> 1 to 1 }; (if (w > 0 && h > 0) w.toFloat() / h else 1f).coerceIn(.62f, 1.75f) }
    val rows = remember(ms.map { it.id }) { split(ms.map(ratio)) }; var i = 0; val gap = 3.dp
    Column(verticalArrangement = Arrangement.spacedBy(gap)) { rows.forEach { n -> val part = ms.subList(i, i + n); i += n; val sum = part.sumOf { ratio(it).toDouble() }.toFloat(); val free = width - gap * (n - 1); val h = (free / sum).coerceIn(74.dp, 300.dp)
        Row(Modifier.width(width), Arrangement.spacedBy(gap)) { part.forEach { m -> key(m.id) { MediaTile(m, Modifier.width(free * (ratio(m) / sum)).height(h), 9.dp) } } } } }
}
/** How many pictures go into each row. */
fun split(r: List<Float>): List<Int> = when (r.size) { 1 -> listOf(1); 2 -> if (r.sum() > 2.7f) listOf(1, 1) else listOf(2); 3 -> if (r.sum() < 2.6f) listOf(3) else listOf(1, 2); 4 -> if (r[0] > 1.2f) listOf(1, 3) else listOf(2, 2); 5 -> listOf(2, 3); 6 -> listOf(3, 3); 7 -> listOf(2, 2, 3); 8 -> listOf(3, 2, 3); 9 -> listOf(3, 3, 3); else -> listOf(2, 3, 2, 3).let { if (r.size == 10) it else List(r.size / 3) { 3 } + listOf(r.size % 3).filter { x -> x > 0 } } }

/** Button that turns speech into text, as in Telegram. */
@Composable private fun Decode(m: MsgUi, said: Said?, seconds: Int, ink: Color, modifier: Modifier = Modifier) { val scope = rememberCoroutineScope(); var ask by remember { mutableStateOf(false) }; if (said?.state == 1) return
    Box(modifier.size(38.dp, 32.dp).tap(tr("Расшифровать в текст"), depth = .85f, enabled = !ask && said?.state != 0) { ask = true; scope.launch { Tg.recognize(m.chatId, m.id, seconds); ask = false } }.background(ink.copy(alpha = .16f), RoundedCornerShape(11.dp)), Alignment.Center) { if (ask || said?.state == 0) Spin(17.dp, ink) else I(Ic.Letters, 21.dp, ink) } }
@Composable private fun SaidText(s: Said?, ink: Color, dim: Color) { var open by remember { mutableStateOf(true) }; if (s == null || s.state == 0 && s.text.isBlank()) return
    Column(Modifier.widthIn(max = 290.dp).animateContentSize(soft()).tap(if (open) tr("Скрыть текст") else tr("Показать текст"), depth = .99f) { open = !open }.padding(top = 4.dp, bottom = 2.dp)) { if (open) T(if (s.state == 0) s.text + "…" else s.text.ifBlank { tr("Слов не слышно") }, LocalLook.current.cfg.textSize, if (s.state == 2) dim else ink) else T(tr("Показать текст"), 13f, dim) } }

/** Round video message: a silent loop until tapped, then it grows, plays with sound and shows a ring that can be dragged. */
@Composable private fun Note(m: MsgUi, b: Body.Video, wide: Dp, dim: Color) { val l = LocalLook.current; val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState(); val n by Play.now.collectAsState(); val mine = n?.takeIf { it.song.msgId == m.id && it.song.chatId == m.chatId }; val big = mine != null
    val side by animateDpAsState(if (big) minOf(wide, 420.dp) else minOf(wide * .62f, 214.dp), spring(.72f, 320f), label = "note"); LaunchedEffect(b.fileId) { if (st.path == null && b.size < 14_000_000) Tg.download(b.fileId, 10) }; val ring = if (l.ash) Color(0xFFFF7A33) else lerp(l.accent, Color.White, .3f); val scope = rememberCoroutineScope()
    Column(horizontalAlignment = if (m.out) Alignment.End else Alignment.Start) { Box(Modifier.size(side).tap(if (mine?.on == true) tr("Пауза") else tr("Смотреть кружок со звуком"), depth = .97f) { Play.toggle(Play.song(m)!!, Play.follow(m, Tg.open.value?.msgs.orEmpty())) }, Alignment.Center) {
        Box(Modifier.fillMaxSize().padding(if (big) 9.dp else 3.dp).clip(CircleShape).background(Color(0x33808080))) { b.thumb?.let { Remote(it, Modifier.fillMaxSize()) }
            if (big) AndroidView({ TextureView(it).apply { isOpaque = false } }, Modifier.fillMaxSize(), onRelease = { Play.hide(it) }, update = { Play.show(it) }) else st.path?.let { VideoView(it, Modifier.fillMaxSize()) } }
        if (big) Canvas(Modifier.fillMaxSize().pointerInput(Unit) { fun f(p: Offset): Float { return ((kotlin.math.atan2(p.x - size.width / 2f, size.height / 2f - p.y) / (2 * Math.PI) + 1) % 1).toFloat() }
            awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false); val r = (d.position - Offset(size.width / 2f, size.height / 2f)).getDistance(); if (r > size.width * .42f && r < size.width * .54f) { d.consume(); Play.seek(f(d.position)); drag(d.id) { it.consume(); Play.seek(f(it.position)) } } } }) { val w = 3.6f * density; val at = Play.at.floatValue; val tl = Offset(w, w); val s = Size(size.width - 2 * w, size.height - 2 * w); drawArc(Color(0x40FFFFFF), 0f, 360f, false, tl, s, style = Stroke(w)); drawArc(ring, -90f, 360f * at, false, tl, s, style = Stroke(w, cap = StrokeCap.Round)); val a = (at * 360 - 90) * Math.PI / 180; drawCircle(Color.White, 6 * density, Offset(center.x + s.width / 2 * kotlin.math.cos(a).toFloat(), center.y + s.width / 2 * kotlin.math.sin(a).toFloat())) }
        if (mine != null && !mine.on) Box(Modifier.size(62.dp).background(Color(0x80000000), CircleShape), Alignment.Center) { I(Ic.Play, 27.dp, Color.White) } else if (!big && st.path == null) Ring(st.progress, Color.White, 44.dp) else if (!big) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).size(28.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { I(Ic.Mute, 15.dp, Color.White, tr("без звука")) }
        Box(Modifier.align(if (m.out) Alignment.BottomStart else Alignment.BottomEnd)) { Decode(m, b.said, b.duration, Color.White, Modifier.background(Color(0x66000000), RoundedCornerShape(11.dp))) } }
        if (b.said != null) Box(Modifier.padding(top = 4.dp).background(l.panel.copy(alpha = .9f), RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 4.dp)) { SaidText(b.said, l.text, l.sub) } } }

// ---------------------------------------------------------------- full screen

object Viewer { data class Shot(val list: List<MsgUi>, val start: Int, val from: Rect); val shot = MutableStateFlow<Shot?>(null)
    fun open(m: MsgUi, from: Rect, among: List<MsgUi>? = null) { val all = (among ?: Tg.open.value?.msgs?.reversed().orEmpty()).filter { it.body is Body.Photo || it.body is Body.Video && !(it.body as Body.Video).note }; val i = all.indexOfFirst { it.id == m.id }; shot.value = if (i >= 0) Shot(all, i, from) else Shot(listOf(m), 0, from) } }

@Composable fun ViewerHost() { val s by Viewer.shot.collectAsState(); s?.let { key(it) { ViewerView(it) } } }
@Composable private fun ViewerView(s: Viewer.Shot) {
    val z = remember { Animatable(0f) }; val drag = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); var bars by remember { mutableStateOf(true) }; val pager = rememberPagerState(s.start) { s.list.size }; var zoomed by remember { mutableStateOf(false) }; val ctx = LocalContext.current; var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { z.animateTo(1f, spring(.84f, 340f)) }
    fun close() { if (closing) return; closing = true; scope.launch { launch { drag.animateTo(0f, soft()) }; z.animateTo(0f, spring(1f, 480f)); Viewer.shot.value = null } }
    BackHandler { close() }
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = z.value.coerceIn(0f, 1f) * (1f - (kotlin.math.abs(drag.value) / size.height * 1.6f)).coerceIn(.2f, 1f))) }
        .pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (kotlin.math.abs(drag.value) > size.height * .13f) close() else scope.launch { drag.animateTo(0f, bouncy()) } }) { c, d -> if (!zoomed) { c.consume(); scope.launch { drag.snapTo(drag.value + d) } } } }) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        HorizontalPager(pager, Modifier.fillMaxSize().graphicsLayer { val p = z.value; val f = s.from; val home = pager.currentPage == s.start && f.width > 0
            if (home) { val k = maxOf(f.width / w, .08f); val sc = k + (1f - k) * p; scaleX = sc; scaleY = sc; translationX = (f.center.x - w / 2) * (1 - p); translationY = (f.center.y - h / 2) * (1 - p) + drag.value } else { alpha = p.coerceIn(0f, 1f); translationY = drag.value } }, userScrollEnabled = !zoomed, beyondViewportPageCount = 1, pageSpacing = 14.dp) { i ->
            val m = s.list[i]; when (val b = m.body) { is Body.Photo -> Zoom(pager.currentPage == i, { zoomed = it }, { bars = !bars }) { Remote(b.pic, Modifier.fillMaxSize(), ContentScale.Fit) }; is Body.Video -> Player(b, pager.currentPage == i && !closing, bars) { bars = !bars }; else -> {} } }
        val m = s.list[pager.currentPage]; val on by animateFloatAsState(if (bars && !closing) 1f else 0f, tween(180), label = "bars")
        if (on > .01f) CompositionLocalProvider(LocalGlass provides null) { Box(Modifier.fillMaxSize().graphicsLayer { alpha = on * z.value.coerceIn(0f, 1f) }) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) { RoundBtn(Ic.Close, tr("Закрыть")) { close() }; Column(Modifier.weight(1f)) { T(m.sender ?: if (m.out) tr("Ты") else Tg.open.value?.title.orEmpty(), 16f, Color.White, weight = 600, lines = 1); T(TextOf.day(m.date) + ", " + m.time + if (s.list.size > 1) tr("   {0} из {1}", pager.currentPage + 1, s.list.size) else "", 13f, Color(0xFFBDBDBD), lines = 1) }
                val f = when (val b = m.body) { is Body.Photo -> b.pic.fileId; is Body.Video -> b.fileId; else -> 0 }; val v = m.body is Body.Video; fun path() = Tg.file(f, null).value.path ?: run { Tg.toast.value = tr("Ещё загружается"); null }
                RoundBtn(Ic.Save, tr("Сохранить в галерею")) { path()?.let { scope.launch { Attach.save(ctx, it, v) } } }
        RoundBtn(Ic.Share, tr("Поделиться")) { path()?.let { Attach.share(ctx, it, if (v) "video/mp4" else "image/jpeg") } } }
            if (m.text.isNotBlank()) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).navigationBarsPadding().padding(start = 18.dp, end = 18.dp, top = 40.dp, bottom = if (m.body is Body.Video) 76.dp else 22.dp)) { T(m.text, 16f, Color.White, lines = 6) } } }
    }
}
@Composable private fun Zoom(active: Boolean, onZoom: (Boolean) -> Unit, onTap: () -> Unit, content: @Composable () -> Unit) {
    val z = remember { Animatable(1f) }; val o = remember { Animatable(Offset.Zero, Offset.VectorConverter) }; val scope = rememberCoroutineScope(); LaunchedEffect(active) { if (!active) { z.snapTo(1f); o.snapTo(Offset.Zero) } }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onTap = { onTap() }, onDoubleTap = { p -> scope.launch { val to = if (z.value > 1.1f) 1f else 2.6f; onZoom(to > 1f); launch { o.animateTo(if (to == 1f) Offset.Zero else (Offset(size.width / 2f, size.height / 2f) - p) * (to - 1f), soft()) }; z.animateTo(to, soft()) } }) }
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); do { val e = awaitPointerEvent(); val n = e.changes.count { it.pressed }; if (n >= 2 || z.value > 1.05f) { val k = e.calculateZoom(); val p = e.calculatePan(); scope.launch { z.snapTo((z.value * k).coerceIn(.8f, 7f)); val mx = size.width * (z.value - 1) / 2; val my = size.height * (z.value - 1) / 2; o.snapTo(if (z.value <= 1f) Offset.Zero else Offset((o.value.x + p.x).coerceIn(-mx, mx), (o.value.y + p.y).coerceIn(-my, my))) }; onZoom(z.value > 1.05f || n >= 2); e.changes.forEach { it.consume() } } } while (e.changes.any { it.pressed }); if (z.value < 1.05f) { scope.launch { launch { o.animateTo(Offset.Zero, soft()) }; z.animateTo(1f, soft()) }; onZoom(false) } } }
        .graphicsLayer { scaleX = z.value; scaleY = z.value; translationX = o.value.x; translationY = o.value.y }) { content() }
}
@Composable private fun Player(b: Body.Video, active: Boolean, bars: Boolean, onTap: () -> Unit) { val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState(); var play by remember { mutableStateOf(true) }; var at by remember { mutableFloatStateOf(0f) }; var len by remember { mutableLongStateOf(0L) }; var seek by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(active) { if (active) Play.pause() }
    Box(Modifier.fillMaxSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = onTap), Alignment.Center) { val r = if (b.w > 0 && b.h > 0) b.w.toFloat() / b.h else 1.6f; val p = st.path
        if (active) VideoView(p, Modifier.aspectRatio(r), b.fileId to b.size, play, b.gif, b.gif, seek, { play = false }) { x, n -> at = x; len = n } else { b.thumb?.let { Remote(it, Modifier.aspectRatio(r), ContentScale.Fit) }; Box(Modifier.size(64.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { Ring(st.progress, Color.White, 50.dp) } }
        if (bars && len > 0 && !b.gif) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth().background(Color(0xB0101010), RoundedCornerShape(26.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(44.dp).tap(if (play) tr("Пауза") else tr("Играть")) { if (at > .995f) seek = 0f; play = !play }, Alignment.Center) { I(if (play) Ic.Pause else Ic.Play, 22.dp, Color.White) }; T(TextOf.duration((len * at / 1000).toInt()), 13f, Color.White)
            BoxWithConstraints(Modifier.weight(1f).height(44.dp).padding(horizontal = 12.dp).pointerInput(Unit) { detectTapGestures { seek = (it.x / size.width).coerceIn(0f, 1f) } }.pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); seek = (c.position.x / size.width).coerceIn(0f, 1f) } }, Alignment.CenterStart) { Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF), CircleShape)); Box(Modifier.fillMaxWidth(at.coerceIn(0f, 1f)).height(3.dp).background(Color.White, CircleShape)); Box(Modifier.offset(maxWidth * at.coerceIn(0f, 1f) - 7.dp).size(14.dp).background(Color.White, CircleShape)) }; T(TextOf.duration((len / 1000).toInt()), 13f, Color(0xFFBDBDBD)); Spacer(Modifier.width(8.dp)) } } }
