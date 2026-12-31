package app.customgram.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.*

object Stories { data class Show(val chats: List<Long>, val start: Int, val list: List<StoryUi>? = null, val at: Int = 0); val show = MutableStateFlow<Show?>(null); val make = MutableStateFlow(false)
    /** Opens stories of a chat and lets the person swipe on to the next ones. */
    fun show(chat: Long) { val all = Tg.rings.value.map { it.chat }; Play.pause(); show.value = if (chat in all) Show(all, all.indexOf(chat)) else Show(listOf(chat), 0) }
    fun list(l: List<StoryUi>, at: Int) { if (l.isNotEmpty()) { Play.pause(); show.value = Show(listOf(l[0].chat), 0, l, at) } }
    fun create() { Play.pause(); make.value = true } }

/** Story ring: one arc for each story, new ones are bright. */
@Composable fun StoryRing(r: RingUi, size: Dp, modifier: Modifier = Modifier, thin: Boolean = false) { val l = LocalLook.current; val hot = when { l.ash -> listOf(Color(0xFFFFD0A8), Color(0xFFFF7A33), Color(0xFFB4491A), Color(0xFFFFD0A8)); l.pendant -> listOf(lerp(l.accent, Color.White, .55f), l.accent, Color(0xFFD9E0EA), lerp(l.accent, Color.White, .55f)); else -> listOf(lerp(l.accent, Color.White, .5f), l.accent, lerp(l.accent, Color.White, .5f)) }
    Box(modifier.size(size), Alignment.Center) { Canvas(Modifier.fillMaxSize()) { val w = (if (thin) 1.7f else 2.6f) * density; val n = r.total.coerceIn(1, 24); val gap = if (n == 1) 0f else min(14f, 150f / n); val b = Brush.sweepGradient(hot); for (i in 0 until n) { val fresh = i >= r.total - r.fresh; val a = -90f + 360f * i / n + gap / 2; val s = 360f / n - gap; val o = Offset(w / 2, w / 2); val z = Size(this.size.width - w, this.size.height - w); if (r.total > 0) { if (fresh) drawArc(b, a, s, false, o, z, style = Stroke(w, cap = StrokeCap.Round)) else drawArc(l.sub.copy(alpha = .5f), a, s, false, o, z, style = Stroke(w * .7f, cap = StrokeCap.Round)) } } }
        val k = if (r.total == 0) size * .92f else size - (if (thin) 6.dp else 9.dp); Box(Modifier.size(k).clip(CircleShape).background(Brush.linearGradient(listOf(lerp(l.panel, Color.White, .22f), l.panel))), Alignment.Center) { if (r.pic != null) Remote(r.pic, Modifier.fillMaxSize()) else Title(r.title.take(1).uppercase(), k.value * .4f, color = Color.White) } } }

val RowHeight = 104.dp
/** How far the story row is pulled out: 0 hidden in small circles by the title, 1 fully open. */
@Stable class Shelf { val open = Animatable(0f); var px = 1f
    val link = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { val v = open.value; if (available.y < 0 && v > 0f) { val to = (v + available.y / px).coerceAtLeast(0f); snap(to); return Offset(0f, (to - v) * px) }; return Offset.Zero }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { val v = open.value; if (available.y > 0 && v < 1f && source == NestedScrollSource.UserInput) { val to = (v + available.y * .62f / px).coerceAtMost(1f); snap(to); return available }; return Offset.Zero }
        override suspend fun onPreFling(available: Velocity): Velocity { val v = open.value; if (v > 0f && v < 1f) { open.animateTo(if (available.y > 500f || v > .42f && available.y > -500f) 1f else 0f, soft()); return available }; return Velocity.Zero }
    }
    lateinit var scope: CoroutineScope
    private fun snap(v: Float) { scope.launch(start = CoroutineStart.UNDISPATCHED) { open.snapTo(v) } }
    fun toggle() { scope.launch { open.animateTo(if (open.value > .5f) 0f else 1f, soft()) } }
}
@Composable fun rememberShelf(): Shelf { val s = remember { Shelf() }; s.scope = rememberCoroutineScope(); s.px = with(LocalDensity.current) { RowHeight.toPx() }; return s }

/** Up to three overlapping circles next to the title. They leave while the row opens. */
@Composable fun TinyRings(shelf: Shelf, modifier: Modifier = Modifier) { val all by Tg.rings.collectAsState(); val some = remember(all) { all.filter { !it.mine }.let { l -> l.filter { it.fresh > 0 }.ifEmpty { l } }.take(3) }; val l = LocalLook.current
    Row(modifier.graphicsLayer { val v = 1f - shelf.open.value * 1.6f; alpha = v.coerceIn(0f, 1f); translationY = shelf.open.value * 40 * density; val z = 1f + shelf.open.value * .7f; scaleX = z; scaleY = z }.tap(tr("Показать истории"), depth = .9f) { shelf.toggle() }) {
        if (some.isEmpty()) Box(Modifier.size(38.dp).border(1.6.dp, l.sub.copy(alpha = .6f), CircleShape), Alignment.Center) { I(Ic.Plus, 18.dp, l.sub) } else some.forEachIndexed { i, r -> Box(Modifier.zIndex((3 - i).toFloat()).offset(x = (-12 * i).dp).background(l.bg, CircleShape).padding(1.5.dp)) { StoryRing(r, 36.dp, thin = true) } } } }

/** The full row, own story first. Its height follows the pull. */
@Composable fun StoryShelf(shelf: Shelf) { val all by Tg.rings.collectAsState(); val face = rememberFace(); val l = LocalLook.current; val own = all.firstOrNull { it.mine }
    Box(Modifier.fillMaxWidth().height(RowHeight * shelf.open.value.coerceIn(0f, 1.05f)).clipToBounds()) { if (shelf.open.value > .01f) LazyRow(Modifier.requiredHeight(RowHeight).fillMaxWidth().align(Alignment.BottomCenter).graphicsLayer { val v = shelf.open.value; alpha = ((v - .25f) / .6f).coerceIn(0f, 1f); val z = .7f + .3f * v; scaleX = z; scaleY = z; transformOrigin = TransformOrigin(.9f, 0f) }, contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "me") { Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box { StoryRing((own ?: RingUi(0, tr("Моя история"), null, 0, 0, true)).copy(pic = own?.pic ?: face), 68.dp, Modifier.tap(tr("Моя история")) { if (own != null) Stories.show(own.chat) else Stories.create() }); Box(Modifier.align(Alignment.BottomEnd).size(27.dp).tap(tr("Добавить историю")) { Stories.create() }.background(l.bg, CircleShape).padding(2.5.dp).background(l.accent, CircleShape), Alignment.Center) { I(Ic.Plus, 15.dp, l.onAccent) } }; Spacer(Modifier.height(5.dp)); T(tr("Моя история"), 12f, l.sub, lines = 1) } }
        items(all.filter { !it.mine }, key = { it.chat }) { r -> Column(Modifier.animateItem().width(76.dp).tap(r.title) { Stories.show(r.chat) }, horizontalAlignment = Alignment.CenterHorizontally) { StoryRing(r, 68.dp); Spacer(Modifier.height(5.dp)); T(r.title, 12f, if (r.fresh > 0) l.text else l.sub, lines = 1, align = TextAlign.Center) } } } } }

@Composable fun StoryHost() { val s by Stories.show.collectAsState(); s?.let { key(it) { StoryPager(it) } } }
@Composable private fun StoryPager(s: Stories.Show) { val z = remember { Animatable(0f) }; val drag = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val pager = rememberPagerState(s.start) { s.chats.size }; var out by remember { mutableStateOf(false) }
    fun close() { if (!out) { out = true; scope.launch { z.animateTo(0f, tween(190)); Stories.show.value = null } } }; LaunchedEffect(Unit) { z.animateTo(1f, spring(.85f, 380f)) }; BackHandler { close() }
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = z.value.coerceIn(0f, 1f) * (1 - (drag.value / size.height).coerceIn(0f, .8f)))) }.graphicsLayer { val k = (.7f + .3f * z.value) * (1 - drag.value / size.height * .4f); scaleX = k; scaleY = k; alpha = z.value.coerceIn(0f, 1f); translationY = drag.value }
        .pointerInput(Unit) { detectVerticalDragGestures(onDragEnd = { if (drag.value > size.height * .12f) close() else scope.launch { drag.animateTo(0f, bouncy()) } }) { c, d -> c.consume(); scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(0f)) } } }) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = s.chats.size > 1) { i -> val turn = (pager.currentPage - i) + pager.currentPageOffsetFraction
            Box(Modifier.fillMaxSize().graphicsLayer { if (turn != 0f) { rotationY = -42f * turn.coerceIn(-1f, 1f); transformOrigin = TransformOrigin(if (turn > 0) 1f else 0f, .5f); cameraDistance = 22 * density } }) { StoryPage(s.chats[i], s.list, s.at, pager.settledPage == i && !out && drag.value < 8f, ::close) { d -> val n = i + d; if (n in s.chats.indices) scope.launch { pager.animateScrollToPage(n, animationSpec = tween(330)) } else if (d > 0) close() } } } } }

@Composable private fun StoryPage(chat: Long, given: List<StoryUi>?, first: Int, active: Boolean, close: () -> Unit, go: (Int) -> Unit) {
    val l = LocalLook.current; val scope = rememberCoroutineScope(); val got by produceState(if (given != null) given to first else null, chat) { if (value == null) value = More.activeStories(chat) }; val list = got?.first; var at by remember(got) { mutableIntStateOf(got?.second ?: 0) }; val who = remember(chat) { Tg.rings.value.firstOrNull { it.chat == chat } }; val row = remember(chat) { Tg.row(chat) }
    val time = remember { Animatable(0f) }; var held by remember { mutableStateOf(false) }; var answer by remember { mutableStateOf("") }; var typing by remember { mutableStateOf(false) }; var sheet by remember { mutableStateOf(false) }; var vt by remember { mutableFloatStateOf(0f) }; var sound by remember { mutableStateOf(true) }
    val s = list?.getOrNull(at); val run = active && !held && !typing && !sheet; val pic = s?.photo?.let { p -> remember(p.fileId) { Tg.file(p.fileId, p.path) }.collectAsState().value.path }; val liked = remember(s?.id) { mutableStateOf(s?.liked == true) }
    fun step(d: Int) { val n = at + d; if (list == null) return; if (n in list.indices) { at = n; scope.launch { time.snapTo(0f) } } else go(d) }
    LaunchedEffect(s?.id, active) { if (s != null && active) { time.snapTo(0f); vt = 0f; More.openStory(chat, s.id); try { awaitCancellation() } finally { More.closeStory(chat, s.id) } } }
    LaunchedEffect(s?.id, run, pic != null) { if (s?.photo != null && run && pic != null) { time.animateTo(1f, tween(((1 - time.value) * 6000).toInt(), easing = LinearEasing)); step(1) } }
    LaunchedEffect(list) { if (list?.isEmpty() == true) { Tg.toast.value = tr("Истории уже недоступны"); close() } }
    Box(Modifier.fillMaxSize().systemBarsPadding()) { Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.weight(1f), Alignment.Center) { Box(Modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp)).background(Color(0xFF151515))) {
        if (s != null) key(s.id) { s.photo?.let { Remote(it, Modifier.fillMaxSize()) }; s.video?.let { v -> v.thumb?.let { Remote(it, Modifier.fillMaxSize()) }; if (active) VideoView(v.path, Modifier.fillMaxSize(), v.fileId to v.size, run, false, !sound, onEnd = { step(1) }) { x, _ -> vt = x } } } else Box(Modifier.fillMaxSize(), Alignment.Center) { Spin(34.dp, Color.White) }
        Box(Modifier.fillMaxSize().pointerInput(list, at) { awaitEachGesture { val d = awaitFirstDown(); val up = withTimeoutOrNull(220) { waitForUpOrCancellation() }; if (up != null) { if (typing) typing = false else step(if (d.position.x < size.width * .32f) -1 else 1) } else if (currentEvent.changes.any { it.pressed && !it.isConsumed }) { held = true; waitForUpOrCancellation(); held = false } } })
        val bars by animateFloatAsState(if (held) 0f else 1f, label = "b"); Column(Modifier.fillMaxWidth().graphicsLayer { alpha = bars }.background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))).padding(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(3.dp)) { list?.forEachIndexed { i, x -> Box(Modifier.weight(1f).height(2.6.dp).clip(CircleShape).drawBehind { drawRect(Color(0x59FFFFFF)); val p = if (i < at) 1f else if (i > at) 0f else if (x.video != null) vt else time.value; drawRect(Color.White, size = Size(size.width * p, size.height)) }) } }; Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).tap(tr("Профиль"), depth = .97f) { close(); Nav.push(Page.Profile(chat)) }, verticalAlignment = Alignment.CenterVertically) { Avatar(who?.title ?: row?.title.orEmpty(), who?.pic ?: row?.pic, Kind.Person, 40.dp); Spacer(Modifier.width(10.dp)); Column { T(if (s?.mine == true) tr("Моя история") else who?.title ?: row?.title.orEmpty(), 15.5f, Color.White, weight = 600, lines = 1); T(s?.time.orEmpty() + if (s?.mine == true) ", " + s.who.lowercase() else "", 12.5f, Color(0xFFD5D5D5), lines = 1) } }
                if (s?.video != null && !s.video.gif) Box(Modifier.size(42.dp).tap(if (sound) tr("Без звука") else tr("Со звуком")) { sound = !sound }, Alignment.Center) { I(if (sound) Ic.Bell else Ic.Mute, 21.dp, Color.White) }; Box(Modifier.size(42.dp).tap(tr("Закрыть"), onClick = close), Alignment.Center) { I(Ic.Close, 23.dp, Color.White) } } }
        if (!s?.text.isNullOrBlank()) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { alpha = bars }.background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000)))).padding(start = 16.dp, end = 16.dp, top = 34.dp, bottom = 16.dp)) { T(s!!.text, 15.5f, Color.White, lines = 5) } } }
        CompositionLocalProvider(LocalGlass provides null) { Row(Modifier.imePadding().fillMaxWidth().height(64.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { if (s != null) { if (s.mine) { Row(Modifier.weight(1f).height(46.dp).tap(tr("Кто посмотрел"), depth = .98f) { sheet = true }.background(Color(0x26FFFFFF), CircleShape).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { I(Ic.Eye, 20.dp, Color.White); Spacer(Modifier.width(9.dp)); T(if (s.views == 0) tr("Пока никто не смотрел") else TextOf.count(s.views, listOf(tr("просмотр"), tr("просмотра"), tr("просмотров"))) + if (s.likes > 0) ", ♥ ${s.likes}" else "", 15f, Color.White, lines = 1) }
                Box(Modifier.size(46.dp).tap(tr("Удалить историю")) { More.dropStory(chat, s.id); Tg.toast.value = tr("История удалена"); if (list!!.size > 1) step(if (at == list.lastIndex) -1 else 1) else close() }.background(Color(0x26FFFFFF), CircleShape), Alignment.Center) { I(Ic.Trash, 20.dp, Color(0xFFFF9A9E)) } }
            else { if (s.canReply) BasicTextField(answer, { answer = it }, Modifier.weight(1f).onFocusChanged { typing = it.isFocused }, singleLine = true, textStyle = TextStyle(Color.White, 16.sp, fontFamily = l.body), cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { if (answer.isNotBlank()) { More.answerStory(chat, s.id, answer); answer = "" } })) { inner -> Box(Modifier.height(46.dp).background(Color(0x26FFFFFF), CircleShape).padding(horizontal = 18.dp), Alignment.CenterStart) { if (answer.isEmpty()) T(tr("Ответить"), 16f, Color(0xFFBDBDBD)); inner() } } else Spacer(Modifier.weight(1f))
                AnimatedContent(answer.isNotBlank(), label = "h", transitionSpec = { scaleIn(bouncy(), .5f) + fadeIn() togetherWith fadeOut(tween(80)) }) { w -> Box(Modifier.size(46.dp).tap(if (w) tr("Отправить") else tr("Нравится"), depth = .75f) { if (w) { More.answerStory(chat, s.id, answer); answer = "" } else { liked.value = !liked.value; More.likeStory(chat, s.id, liked.value) } }.background(Color(0x26FFFFFF), CircleShape), Alignment.Center) { if (w) I(Ic.Send, 21.dp, Color.White) else I(if (liked.value) Ic.HeartOn else Ic.Heart, 23.dp, if (liked.value) Color(0xFFFF4D5E) else Color.White) } } } } } } } }
    if (sheet && s != null) Sheet({ sheet = false }) { val seen by produceState<List<Pair<MemberUi, Boolean>>?>(null) { value = More.viewers(s.id) }; Title(tr("Просмотры"), 25f, Modifier.padding(12.dp)); T(tr("Видят: ") + s.who.lowercase(), 14.5f, l.sub, Modifier.padding(horizontal = 12.dp)); Switch(s.pinned, tr("Оставить в профиле"), tr("История не исчезнет со страницы профиля")) { More.keepStory(chat, s.id, it); sheet = false }
        seen?.forEach { (m, h) -> PersonRow(m.name, m.status, m.pic, false, side = { if (h) I(Ic.HeartOn, 19.dp, Color(0xFFFF4D5E)) }) { sheet = false; close(); scope.launch { runCatching { Nav.push(Page.Profile(Tg.chatWith(m.id))) } } } }; if (seen?.isEmpty() == true) T(tr("Пока никто не смотрел."), 15f, l.sub, Modifier.padding(12.dp)) }
}
