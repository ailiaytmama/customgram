package app.customgram.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.customgram.R
import app.customgram.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.*

val PlayerOpen = MutableStateFlow(false)
private val pics = HashMap<Int, ImageBitmap>()
/** Large picture decoded away from the main thread and kept afterwards. */
@Composable fun rememberPic(id: Int): ImageBitmap? { val ctx = LocalContext.current; return produceState(pics[id], id) { if (value == null) value = withContext(Dispatchers.IO) { BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap() }.also { pics[id] = it } }.value }

/** Small panel on top while something plays: pause, speed, close. Shown on every screen. */
@Composable fun NowBar(modifier: Modifier = Modifier) { val n by Play.now.collectAsState(); val l = LocalLook.current; var kept by remember { mutableStateOf(n) }; if (n != null) kept = n
    AnimatedVisibility(n != null, modifier, enter = expandVertically(soft()) + fadeIn(), exit = shrinkVertically(soft()) + fadeOut()) { val x = kept ?: return@AnimatedVisibility; val s = x.song; val music = s.track == Track.Music; val hot = if (l.ash) Color(0xFFFF7A33) else lerp(l.accent, Color.White, .3f)
        Row(Modifier.padding(horizontal = 12.dp).padding(bottom = 6.dp).fillMaxWidth().height(54.dp).tap(tr("Открыть"), depth = .985f) { if (music) PlayerOpen.value = true else if (s.chatId != 0L) { if (Nav.chatId == s.chatId) Tg.jump(s.msgId) else Nav.open(s.chatId) } }.glass(cardShape(), 18.dp, l.smoky).drawWithContent { drawContent(); drawRect(hot, Offset(0f, size.height - 2.5f * density), Size(size.width * Play.at.floatValue, 2.5f * density)) }.padding(start = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).tap(if (x.on) tr("Пауза") else tr("Играть"), depth = .82f) { Play.pause(x.on) }, Alignment.Center) { PlayIcon(x.on, 21.dp, l.text) }
            if (s.track == Track.Note || music && s.cover != null) { Box(Modifier.size(36.dp).clip(if (music) RoundedCornerShape(9.dp) else CircleShape)) { s.cover?.let { Remote(it, Modifier.fillMaxSize()) } }; Spacer(Modifier.width(9.dp)) } else Spacer(Modifier.width(3.dp))
            Column(Modifier.weight(1f)) { T(s.title, 14.5f, weight = 500, lines = 1); T(if (music) s.artist.ifBlank { tr("Музыка") } else s.artist, 12.5f, l.sub, lines = 1) }
            if (music) Box(Modifier.size(40.dp).tap(tr("Следующий трек")) { Play.next() }, Alignment.Center) { I(Ic.SkipNext, 20.dp) }
            Box(Modifier.heightIn(min = 40.dp).widthIn(min = 44.dp).tap(tr("Скорость")) { Play.faster() }, Alignment.Center) { AnimatedContent(x.label, transitionSpec = { slideInVertically { it } + fadeIn() togetherWith slideOutVertically { -it } + fadeOut() }, label = "sp") { T(it, 14f, if (x.speed == 1f) l.sub else hot, weight = 600) } }
            Box(Modifier.size(42.dp).tap(tr("Закрыть"), depth = .82f) { Play.stop() }, Alignment.Center) { I(Ic.Close, 20.dp, l.sub) } } } }
@Composable fun PlayIcon(on: Boolean, size: Dp, c: Color) = AnimatedContent(on, transitionSpec = { scaleIn(bouncy(), .3f) + fadeIn() togetherWith fadeOut(tween(80)) }, label = "pp") { I(if (it) Ic.Pause else Ic.Play, size, c) }

/** Track inside a message or a profile. */
@Composable fun SongRow(s: Song, ink: Color, dim: Color, queue: () -> List<Song>, modifier: Modifier = Modifier, side: @Composable () -> Unit = {}) { val n by Play.now.collectAsState(); val l = LocalLook.current; val mine = n?.takeIf { it.song.key == s.key && it.song.fileId == s.fileId }
    Row(modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(50.dp).tap(if (mine?.on == true) tr("Пауза") else tr("Слушать"), depth = .88f) { Play.toggle(s, queue()) }, Alignment.Center) {
            val spin = rememberClock(mine?.on == true && l.cfg.motion)
            if (l.ash || l.pendant) { Image(painterResource(if (l.ash) R.drawable.play_vinyl_s else R.drawable.play_disc_s), null, if (l.pendant && mine?.on == true) Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value * 100f % 360 } else Modifier.fillMaxSize(), colorFilter = if (l.pendant) l.cfg.metal.filter() else null); Box(Modifier.size(if (l.ash) 25.dp else 17.dp).then(if (mine?.on == true) Modifier.graphicsLayer { rotationZ = spin.value * 100f % 360 } else Modifier).clip(CircleShape)) { if (s.cover != null) Remote(s.cover, Modifier.fillMaxSize()) else if (l.ash) Image(painterResource(R.drawable.play_label_s), null, Modifier.fillMaxSize()) } }
            else Box(Modifier.fillMaxSize().clip(RoundedCornerShape(13.dp)).background(ink.copy(alpha = .15f))) { s.cover?.let { Remote(it, Modifier.fillMaxSize()) } }
            Box(Modifier.size(24.dp).background(Color(0xA6000000), CircleShape), Alignment.Center) { if (mine?.waiting == true) Spin(17.dp, Color.White) else PlayIcon(mine?.on == true, 13.dp, Color.White) } }
        Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f, false).tap(tr("Открыть плеер"), depth = .98f) { if (mine == null) Play.toggle(s, queue()); PlayerOpen.value = true }) { T(s.title, 15.5f, ink, weight = 500, lines = 1); T(s.artist.ifBlank { TextOf.size(s.size) } + ", " + TextOf.duration(s.seconds), 13f, dim, lines = 1) }; side() } }

/** Silver disc. Ten baked frames cover one step of its 24-fold pattern, so the light stays still while the metal turns. */
@Composable private fun Disc(modifier: Modifier, spin: Boolean, l: Look) { val img = rememberPic(R.drawable.play_disc) ?: return; val clock = rememberClock(spin && l.cfg.motion); val f = l.cfg.metal.filter()
    Canvas(modifier) { val p = clock.value * 16f; val i = p.toInt(); val x = p - i; val z = IntSize(size.width.toInt(), size.height.toInt()); fun one(n: Int, a: Float) = drawImage(img, IntOffset((n % 5) * 480, (n % 10 / 5) * 480), IntSize(480, 480), IntOffset.Zero, z, a, colorFilter = f, filterQuality = FilterQuality.Medium)
        one(i, 1f)
        if (x > .02f) one(i + 1, x) } }

@Composable fun PlayerHost() { val open by PlayerOpen.collectAsState(); val n by Play.now.collectAsState(); val z = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val show = open && n?.song?.track == Track.Music
    LaunchedEffect(show) { z.animateTo(if (show) 1f else 0f, if (show) slide() else tween(200)); if (!show) PlayerOpen.value = false }; var kept by remember { mutableStateOf(n) }; if (n?.song?.track == Track.Music) kept = n
    if (!show && z.value < .005f) return; val x = kept ?: return; BackHandler(show) { PlayerOpen.value = false }
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = size.height * (1 - z.value) }.pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (z.value < .8f) PlayerOpen.value = false else scope.launch { z.animateTo(1f, soft()) } }) { c, d -> c.consume(); scope.launch { z.snapTo((z.value - d / size.height).coerceIn(0f, 1f)) } } }) { CompositionLocalProvider(LocalGlass provides null) { PlayerView(x) } } }

@Composable private fun PlayerView(n: Now) { val l = LocalLook.current; val s = n.song; val run = rememberDo(); var list by remember { mutableStateOf(false) }; val live = l.cfg.motion
    BoxWithConstraints(Modifier.fillMaxSize().background(l.bg)) { val wide = maxWidth > 640.dp; val side = if (wide) min(maxWidth * .44f, maxHeight * .74f) else min(maxWidth - 40.dp, maxHeight * .46f)
        if (l.ash) { Street(Modifier.fillMaxSize(), l.cfg, live); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xCC0B0B0B), Color(0x990B0B0B), Color(0xF20B0B0B))))) } else if (l.pendant) Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(lerp(l.accent, Color(0xFF0B101C), .72f), Color(0xFF070B14))))) else { s.cover?.let { Remote(it, Modifier.fillMaxSize().blur(60.dp)) }; Box(Modifier.fillMaxSize().background(l.bg.copy(alpha = .62f))) }
        val art = @Composable { Box(Modifier.size(side), Alignment.Center) { if (l.ash) Turntable(n, Modifier.fillMaxSize(), live) else if (l.pendant) { Spacer(Modifier.fillMaxSize().drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .35f), Color.Transparent)), size.width * .62f) }); Disc(Modifier.fillMaxSize().padding(8.dp), n.on, l); if (s.cover != null) Remote(s.cover, Modifier.size(side * .31f).clip(CircleShape)) else Gem(side * .24f) }
            else { val k by animateFloatAsState(if (n.on) 1f else .86f, bouncy(), label = "k"); Box(Modifier.fillMaxSize(.92f).graphicsLayer { scaleX = k; scaleY = k }.shadow(30.dp, RoundedCornerShape(34.dp)).clip(RoundedCornerShape(34.dp)).background(Brush.linearGradient(listOf(l.accent, l.panel))), Alignment.Center) { if (s.cover != null) Remote(s.cover, Modifier.fillMaxSize()) else I(Ic.Note, side * .3f, Color.White.copy(alpha = .85f)) } } } }
        val panel = @Composable { Column(Modifier.fillMaxWidth().padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(s, transitionSpec = { slideInHorizontally(soft()) { it / 4 } + fadeIn() togetherWith slideOutHorizontally(soft()) { -it / 4 } + fadeOut() }, label = "t") { x -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Title(x.title, 27f, lines = 2); T(x.artist, 16f, l.sub, lines = 1, align = TextAlign.Center) } }
            Spacer(Modifier.height(18.dp)); Progress(n); Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { val sec = n.length / 1000f; val now by remember(sec) { derivedStateOf { (Play.at.floatValue * sec).toInt() } }; T(TextOf.duration(now), 13f, l.sub); T(TextOf.duration(sec.toInt()), 13f, l.sub) }
            Spacer(Modifier.height(14.dp)); Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { val dim = l.text.copy(alpha = .5f)
                Box(Modifier.size(48.dp).tap(tr("Перемешать")) { Play.shuffle() }, Alignment.Center) { I(Ic.Shuffle, 23.dp, if (n.shuffle) l.text else dim) }; Box(Modifier.size(58.dp).tap(tr("Предыдущий трек")) { Play.previous() }, Alignment.Center) { I(Ic.SkipBack, 31.dp) }
                val big = @Composable { if (n.waiting && n.on) Spin(30.dp, if (l.ash) Color(0xFF111111) else Color.White) else PlayIcon(n.on, 32.dp, if (l.ash) Color(0xFF111111) else if (l.own) l.onAccent else Color.White) }; val go = { Play.pause(n.on) }
                if (l.pendant) Gem(84.dp, Modifier.tap(if (n.on) tr("Пауза") else tr("Играть"), onClick = go)) { big() } else Box(Modifier.size(80.dp).tap(if (n.on) tr("Пауза") else tr("Играть"), onClick = go).background(if (l.ash) Color(0xFFF1F1EF) else l.accent, if (l.ash) CircleShape else RoundedCornerShape(30.dp)), Alignment.Center) { big() }
                Box(Modifier.size(58.dp).tap(tr("Следующий трек")) { Play.next() }, Alignment.Center) { I(Ic.SkipNext, 31.dp) }; Box(Modifier.size(48.dp).tap(tr("Повтор")) { Play.loop() }, Alignment.Center) { I(Ic.Loop, 23.dp, if (n.loop != 0) l.text else dim); if (n.loop == 1) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(15.dp).background(l.text, CircleShape), Alignment.Center) { T("1", 10.5f, l.bg, weight = 600) } } }
            Spacer(Modifier.height(16.dp)); Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) { Chip(n.label, n.speed != 1f) { Play.faster() }; Chip(tr("В профиль"), false, Ic.Plus) { run { More.keepSong(s, true) } }; if (n.queue.size > 1) Chip(tr("Очередь"), false, Ic.List) { list = true } } } }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) { Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) { RoundBtn(Ic.Down, tr("Свернуть")) { PlayerOpen.value = false } }
            if (wide) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f), Alignment.Center) { art() }; Box(Modifier.weight(1f)) { panel() } } else { Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { art() }; panel(); Spacer(Modifier.height(30.dp)) } } }
    if (list) Sheet({ list = false }) { Title(tr("Очередь"), 25f, Modifier.padding(12.dp)); n.queue.forEachIndexed { i, x -> Row(Modifier.fillMaxWidth().tap(x.title, depth = .98f) { Play.jump(i) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.width(30.dp)) { if (x.key == s.key) I(Ic.Note, 19.dp, l.text) else T("${i + 1}", 14f, l.sub) }; Column(Modifier.weight(1f)) { T(x.title, 15.5f, weight = if (x.key == s.key) 600 else 400, lines = 1); T(x.artist, 13f, l.sub, lines = 1) }; T(TextOf.duration(x.seconds), 13f, l.sub) } } } }

/** Record player: the arm follows the track towards the centre and lifts off on pause; its cigarette smokes. */
@Composable private fun Turntable(n: Now, modifier: Modifier, live: Boolean) { val clock = rememberClock(n.on && live); val vinyl = rememberPic(R.drawable.play_vinyl) ?: return; val label = rememberPic(R.drawable.play_label) ?: return; val arm = rememberPic(R.drawable.play_arm) ?: return; val dust = rememberPic(R.drawable.wear_scratch) ?: return; val rest by animateFloatAsState(if (n.on) 1f else 0f, spring(.75f, 60f), label = "arm")
    BoxWithConstraints(modifier) { val w = constraints.maxWidth.toFloat(); val r = w * .455f; val c = Offset(w * .47f, w * .5f); val k = w * 1.02f / 770f; val hub = Offset(w * .955f, w * .09f)
        val angle = { -8f + rest * (13.9f + 22.4f * Play.at.floatValue) }; fun tip(): Offset { val a = angle() * PI.toFloat() / 180; val x = -109f * k; val y = 581f * k; return Offset(hub.x + x * cos(a) - y * sin(a), hub.y + x * sin(a) + y * cos(a)) }
        Canvas(Modifier.fillMaxSize()) { drawCircle(Brush.radialGradient(listOf(Color(0x99000000), Color.Transparent), c + Offset(0f, r * .1f), r * 1.2f), r * 1.2f, c + Offset(0f, r * .1f)); val z = IntSize((r * 2).toInt(), (r * 2).toInt()); val o = IntOffset((c.x - r).toInt(), (c.y - r).toInt()); drawImage(vinyl, dstOffset = o, dstSize = z, filterQuality = FilterQuality.Medium)
            val a = clock.value * 200f % 360; clipPath(Path().apply { addOval(Rect(c, r * .97f)) }) { rotate(a, c) { drawImage(dust, IntOffset(0, 200), IntSize(540, 540), o, z, .5f, blendMode = BlendMode.Overlay) } }
            if (n.song.cover == null) { val q = r * .34f; rotate(a, c) { drawImage(label, dstOffset = IntOffset((c.x - q).toInt(), (c.y - q).toInt()), dstSize = IntSize((q * 2).toInt(), (q * 2).toInt()), filterQuality = FilterQuality.Medium) } } }
        n.song.cover?.let { cv -> val q = with(LocalDensity.current) { (r * .68f).toDp() }; Remote(cv, Modifier.offset { IntOffset((c.x - r * .34f).toInt(), (c.y - r * .34f).toInt()) }.size(q).graphicsLayer { rotationZ = clock.value * 200f % 360 }.clip(CircleShape)); Spacer(Modifier.offset { IntOffset((c.x - r * .025f).toInt(), (c.y - r * .025f).toInt()) }.size(q * .073f).background(Color(0xFF9A9A9A), CircleShape)) }
        if (LocalLook.current.cfg.smoke) Smoke({ tip().x }, { .9f }, live, Modifier.fillMaxWidth().height(with(LocalDensity.current) { (w * .86f).toDp() }).graphicsLayer { translationY = tip().y - size.height + 6 })
        Canvas(Modifier.fillMaxSize()) { val z = density; val lift = (1 - rest) * 8 * z; for (p in 0..1) withTransform({ translate(hub.x + if (p == 0) 5 * z + lift else 0f, hub.y + if (p == 0) 7 * z + lift else 0f); rotate(angle(), Offset.Zero); scale(k, k, Offset.Zero) }) { drawImage(arm, Offset(-208f, -134f), alpha = if (p == 0) .4f else 1f, colorFilter = if (p == 0) ColorFilter.tint(Color.Black) else null) } } } }

/** Track position. Ash burns a cigarette from end to filter, the pendant slides along its chain. */
@Composable private fun Progress(n: Now) { val l = LocalLook.current; var hold by remember { mutableStateOf<Float?>(null) }; val at = { hold ?: Play.at.floatValue }; val cig = remember { CigState() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(if (l.ash) 58.dp else 44.dp).semantics { contentDescription = tr("Перемотка"); setProgress { Play.seek(it); true } }.pointerInput(n.song.key) { detectTapGestures { Play.seek(pos(it.x, size.width, l.ash)) } }.pointerInput(n.song.key) { detectHorizontalDragGestures(onDragEnd = { hold?.let { Play.seek(it) }; hold = null }, onDragCancel = { hold = null }) { c, _ -> c.consume(); hold = pos(c.position.x, size.width, l.ash) } }, Alignment.CenterStart) { val w = constraints.maxWidth.toFloat()
        if (l.ash) { val k = with(LocalDensity.current) { 34.dp.toPx() / 180f }; LaunchedEffect(Unit) { snapshotFlow { at() }.collect { f -> cig.burned = f * (w / k - 330 - 148) } }; LaunchedEffect(n.on) { cig.level = if (n.on) .35f else 0f }; Cigarette(cig, l.cfg.motion && n.on, Modifier.fillMaxSize(), 34.dp) {} }
        else if (l.pendant) { val h = 13.dp; Chain(Modifier.fillMaxWidth().height(h).alpha(.35f), false); Box(Modifier.fillMaxWidth().height(h).drawWithContent { clipRect(right = size.width * at()) { this@drawWithContent.drawContent() } }) { Chain(Modifier.fillMaxSize(), false) }; Gem(27.dp, Modifier.offset { IntOffset(((w - 27.dp.toPx()) * at()).toInt(), 0) }) }
        else Canvas(Modifier.fillMaxSize()) { val y = size.height / 2; drawLine(l.text.copy(alpha = .2f), Offset(0f, y), Offset(size.width, y), 5 * density, StrokeCap.Round); drawLine(l.accent, Offset(0f, y), Offset(size.width * at(), y), 5 * density, StrokeCap.Round); drawCircle(Color.White, 8 * density, Offset(size.width * at(), y)) } } }
/** The cigarette burns from its right end, so the finger on it counts backwards from the filter. */
private fun pos(x: Float, w: Int, ash: Boolean) = if (ash) (1f - (x / w - .2f) / .72f).coerceIn(0f, 1f) else (x / w).coerceIn(0f, 1f)
