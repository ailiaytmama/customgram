package app.customgram.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import app.customgram.core.*
import kotlinx.coroutines.*

/** How a new message enters the chat. */
@Composable private fun Modifier.pop(k: Pop, fresh: Boolean, out: Boolean): Modifier { if (!fresh || k == Pop.None) return this; val p = remember { Animatable(0f) }; LaunchedEffect(Unit) { p.animateTo(1f, if (k == Pop.Jump) bouncy() else soft()) }
    return graphicsLayer { val x = p.value; val q = 1 - x; transformOrigin = TransformOrigin(if (out) 1f else 0f, 1f); when (k) { Pop.Soft -> { translationY = 26 * density * q; alpha = x.coerceIn(0f, 1f) }; Pop.Jump -> { scaleX = .5f + .5f * x; scaleY = scaleX }; Pop.Side -> translationX = (if (out) 1 else -1) * size.width * .5f * q; Pop.Unfold -> { scaleY = x.coerceAtLeast(.02f); rotationX = -70f * q; cameraDistance = 14 * density }; else -> {} } } }

/** One row of the conversation: a message or a whole album. */
@Immutable data class Cell(val msgs: List<MsgUi>) { val main get() = msgs.firstOrNull { it.text.isNotEmpty() } ?: msgs.last(); val key get() = msgs.last().id }
fun cells(m: List<MsgUi>): List<Cell> { val out = ArrayList<Cell>(m.size); var i = 0
    while (i < m.size) { val a = m[i].album; if (a == 0L) { out += Cell(listOf(m[i])); i++; continue }; var j = i; while (j < m.size && m[j].album == a) j++; out += Cell(m.subList(i, j).toList()); i = j }; return out }

@Composable fun ChatScreen(id: Long, back: (() -> Unit)?) {
    val any by Tg.open.collectAsState(); var kept by remember { mutableStateOf<OpenUi?>(null) }; if (any?.id == id) kept = any; val r = kept
    val l = LocalLook.current; val glass = rememberGlass(); val scope = rememberCoroutineScope(); val d = LocalDensity.current; val cig = remember { CigState() }; val focus by Tg.focus.collectAsState()
    var menu by remember { mutableStateOf<Pair<MsgUi, Rect>?>(null) }; var reply by remember { mutableStateOf<MsgUi?>(null) }; var edit by remember { mutableStateOf<MsgUi?>(null) }; val sel = remember { mutableStateListOf<Long>() }; var forward by remember { mutableStateOf<List<Long>?>(null) }; var drop by remember { mutableStateOf<List<Long>?>(null) }; var search by remember { mutableStateOf(false) }; var mark by remember { mutableLongStateOf(0L) }
    val shot = remember { mutableStateOf<NoteCam?>(null) }; var topH by remember { mutableIntStateOf(0) }; var barH by remember { mutableIntStateOf(0) }; val state = rememberLazyListState(); val list = remember(r?.msgs) { cells(r?.msgs.orEmpty()) }; val ready = r?.ready == true && list.isNotEmpty()
    BackHandler(sel.isNotEmpty()) { sel.clear() }; BackHandler(menu != null) { menu = null }; BackHandler(search) { search = false }

    val shown by rememberUpdatedState(list)
    // Keep the newest message in view when it arrives and the person is already at the bottom.
    val newest = list.firstOrNull()?.main; val last = remember { longArrayOf(0) }; val openedAt = remember { longArrayOf(0) }; if (ready && openedAt[0] == 0L && newest != null) openedAt[0] = newest.id
    if (ready && newest != null && newest.id != last[0]) { val first = last[0] == 0L; last[0] = newest.id; if (!first && r?.hasNewer != true && (newest.out || state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset < 300)) state.requestScrollToItem(0) }
    LaunchedEffect(state, ready) { if (ready) snapshotFlow { state.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }.collect { keys -> val s = keys.toSet(); Tg.seen(shown.filter { it.key in s }.flatMap { c -> c.msgs.map { it.id } }) } }
    LaunchedEffect(state, ready) { if (ready) snapshotFlow { Triple(state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0, state.firstVisibleItemIndex, state.layoutInfo.totalItemsCount) }.collect { (hi, lo, n) -> if (hi >= n - 16) Tg.loadOlder(); if (lo <= 6) Tg.loadNewer() } }
    LaunchedEffect(focus, list.size) { if (focus != 0L) { val i = list.indexOfFirst { c -> c.msgs.any { it.id == focus } }; if (i >= 0) { val at = rowIndex(list, i, r); if (kotlin.math.abs(state.firstVisibleItemIndex - at) < 30) state.animateScrollToItem(at, -barH - 260) else state.scrollToItem(at, -barH - 260); mark = focus; Tg.focus.value = 0; delay(1500); mark = 0 } } }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassSource(glass, l.cfg.glass)) {
            Backdrop(Place.Chat)
            Box(Modifier.fillMaxSize().imePadding()) {
                if (l.ash && l.cfg.smoke && r?.canWrite == true) Smoke({ cig.tip + 9 * d.density + 8 }, { .8f + .5f * cig.level + .3f * cig.flare }, l.cfg.motion, Modifier.align(Alignment.BottomCenter).padding(bottom = with(d) { (barH.toDp() - 26.dp).coerceAtLeast(46.dp) }).fillMaxWidth().height(470.dp))
                if (ready) LazyColumn(Modifier.fillMaxSize(), state, reverseLayout = true, contentPadding = with(d) { PaddingValues(start = 12.dp, end = 12.dp, top = topH.toDp() + 8.dp, bottom = barH.toDp() + 8.dp) }) {
                    r!!.sponsor?.let { s -> item(key = "ad") { Sponsor(s) } }
                    list.forEachIndexed { i, c -> val older = list.getOrNull(i + 1); val m = c.main
                        item(key = c.key, contentType = m.body::class) {
                            val z by animateFloatAsState(if (mark != 0L && c.msgs.any { it.id == mark }) 1f else 0f, tween(400), label = "mark")
                            val fresh = remember { m.id == newest?.id && m.id > openedAt[0] && openedAt[0] != 0L }; Box(Modifier.animateItem(fadeInSpec = if (l.cfg.pop == Pop.None) null else tween(220), placementSpec = soft(), fadeOutSpec = tween(160)).pop(l.cfg.pop, fresh, m.out).drawBehind { if (z > 0) drawRect(l.text.copy(alpha = .13f * z), Offset(-40f, 0f), Size(size.width + 80f, size.height)) }) {
                                MessageRow(c, older?.main, list.getOrNull(i - 1)?.main, r.kind, sel.isNotEmpty(), c.msgs.all { it.id in sel },
                                    onPick = { val ids = c.msgs.map { it.id }; if (ids.all { it in sel }) sel.removeAll(ids) else sel.addAll(ids.filter { it !in sel }) }, onMenu = { x, b -> menu = x to b }, onReply = { reply = m; edit = null }) } }
                        if (r.unreadAfter != 0L && m.id > r.unreadAfter && !m.out && (older == null || older.main.id <= r.unreadAfter)) item(key = "unread") { Mark(tr("Новые сообщения"), true) }
                        if (older == null && !r.loading || older != null && TextOf.day(older.main.date) != TextOf.day(m.date)) item(key = "d${TextOf.day(m.date)}") { Mark(TextOf.day(m.date)) }
                    }
                    if (r.loading) item(key = "load") { Box(Modifier.fillMaxWidth().height(54.dp), Alignment.Center) { Spin() } }
                } else Box(Modifier.fillMaxSize(), Alignment.Center) { if (r?.ready == true) T(tr("Сообщений пока нет. Напиши первым."), 16f, l.sub) else { var slow by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { delay(500); slow = true }; if (slow) Spin() } }
            }
        }
        if (l.cfg.fx.isNotEmpty() && l.cfg.fxFront) Effects(l.cfg.fx, l.cfg.fxSpeed, l.cfg.motion, l.accent)
        // Clock, battery and the header stay readable over light messages.
        Spacer(Modifier.fillMaxWidth().height(with(d) { (topH + 34).toDp() }).background(Brush.verticalGradient(0f to l.bg.copy(alpha = .86f), .55f to l.bg.copy(alpha = .5f), 1f to Color.Transparent)))
        CompositionLocalProvider(LocalGlass provides glass) {
            Column(Modifier.fillMaxWidth().statusBarsPadding().onGloballyPositioned { val h = it.boundsInParent().bottom.toInt(); if (h != topH) topH = h }) {
                AnimatedContent(if (sel.isNotEmpty()) 1 else if (search) 2 else 0, transitionSpec = { (fadeIn(tween(160)) + slideInVertically(soft()) { -it / 3 }) togetherWith fadeOut(tween(90)) }, label = "head") { mode -> when (mode) {
                    1 -> SelectHead(sel.size, { sel.clear() }, { forward = sel.toList() }, { copy(sel.sorted().mapNotNull { i -> r?.msgs?.firstOrNull { it.id == i }?.text?.ifBlank { null } }.joinToString("\n\n")); sel.clear() }) { drop = sel.toList() }
                    2 -> SearchHead { search = false }
                    else -> ChatHead(r, id, back) { search = true } } }
                NowBar(); r?.pinned?.let { p -> if (sel.isEmpty() && !search) PinnedBar(p) }
            }
            shot.value?.let { c -> NoteOverlay(c, l, with(d) { barH.toDp() }) { shot.value = null } }
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                val far by remember { derivedStateOf { state.firstVisibleItemIndex > 3 } }
                AnimatedVisibility((far || r?.hasNewer == true) && shot.value == null, Modifier.align(Alignment.End).padding(end = 14.dp, bottom = 8.dp), enter = scaleIn(bouncy()) + fadeIn(), exit = scaleOut(tween(130)) + fadeOut()) { RoundBtn(Ic.Down, tr("К последним сообщениям")) { if (r?.hasNewer == true) Tg.toLatest() else scope.launch { if (state.firstVisibleItemIndex > 25) state.scrollToItem(12); state.animateScrollToItem(0) } } }
                Box(Modifier.onSizeChanged { barH = it.height }) {
                    if (r == null || r.canWrite) InputBar(id, reply, edit, cig, shot) { reply = null; edit = null }
                    else Row(Modifier.navigationBarsPadding().padding(12.dp).fillMaxWidth().tap(depth = .97f) { Tg.setMuted(r.id, !r.muted) }.glass(cardShape(), 22.dp, l.smoky).padding(17.dp), Arrangement.Center, Alignment.CenterVertically) { I(if (r.muted) Ic.Bell else Ic.Mute, 21.dp); Spacer(Modifier.width(10.dp)); T(if (r.muted) tr("Включить звук") else tr("Выключить звук"), 16f, weight = 500) } }
            }
            MessageMenu(menu, r, { menu = null }, { reply = it; edit = null }, { edit = it; reply = null }, { forward = listOf(it.id) }, { sel += it.id }, { drop = listOf(it.id) })
        }
    }
    forward?.let { ids -> ForwardSheet(ids.size, { forward = null }) { to -> Tg.forward(id, ids, to.id); forward = null; sel.clear(); Nav.openRow(to) } }
    drop?.let { ids -> DropSheet(id, ids) { drop = null; if (it) sel.clear() } }
}
/** Index of a message row in the lazy list, counting day marks and the sponsor. */
private fun rowIndex(list: List<Cell>, i: Int, r: OpenUi?): Int { var n = if (r?.sponsor != null) 1 else 0; for (k in 0 until i) { n++; val m = list[k].main; val o = list.getOrNull(k + 1)?.main; if (o != null && TextOf.day(o.date) != TextOf.day(m.date)) n++; if (r != null && r.unreadAfter != 0L && m.id > r.unreadAfter && !m.out && (o == null || o.id <= r.unreadAfter)) n++ }; return n }
private fun copy(s: String) { val c = Style.app ?: return; c.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", s)) }

@Composable fun Spin(size: Dp = 26.dp, color: Color = LocalLook.current.text) { val a by rememberInfiniteTransition(label = "s").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "s"); Canvas(Modifier.size(size)) { drawArc(color.copy(alpha = .25f), 0f, 360f, false, style = Stroke(2.4f * density)); drawArc(color, a, 80f, false, style = Stroke(2.4f * density, cap = StrokeCap.Round)) } }

// ---------------------------------------------------------------- header

@Composable private fun ChatHead(r: OpenUi?, id: Long, back: (() -> Unit)?, onSearch: () -> Unit) {
    val l = LocalLook.current; val conn by Tg.conn.collectAsState(); val status = if (conn != Conn.Ready) conn.label else r?.status.orEmpty()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (back != null) RoundBtn(Ic.Back, tr("Назад"), onClick = back)
        Row(Modifier.weight(1f).height(56.dp).tap(tr("Профиль"), depth = .97f) { Nav.push(Page.Profile(id)) }.glass(if (l.pendant) HexShape(18.dp) else if (l.ash) RoundedCornerShape(28.dp, 12.dp, 28.dp, 12.dp) else RoundedCornerShape(l.cfg.panel.dp), if (l.ash) 24.dp else 20.dp, l.smoky).padding(start = if (l.pendant) 16.dp else 6.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r != null) { Avatar(r.title, r.pic, r.kind, if (l.pendant) 48.dp else 44.dp, ring = r.ring, modifier = if (r.ring > 0) Modifier.tap(tr("Истории")) { Stories.show(r.id) } else Modifier); Spacer(Modifier.width(11.dp)) }
            Column(Modifier.weight(1f)) { Name(r?.title.orEmpty(), if (l.pendant) 20f else 19f, r?.badge ?: 0, r?.mark ?: 0); AnimatedContent(status, transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut()) }, label = "st") { T(it, 12.5f, l.sub, lines = 1) } }
        }
        RoundBtn(Ic.Search, tr("Поиск в чате"), onClick = onSearch)
    }
}
@Composable private fun SelectHead(n: Int, close: () -> Unit, forward: () -> Unit, copy: () -> Unit, drop: () -> Unit) { val l = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { RoundBtn(Ic.Close, tr("Отменить выбор"), onClick = close); Box(Modifier.weight(1f).height(48.dp).glass(RoundedCornerShape(24.dp), 24.dp, l.smoky).padding(horizontal = 18.dp), Alignment.CenterStart) { AnimatedContent(n, transitionSpec = { slideInVertically { it } + fadeIn() togetherWith slideOutVertically { -it } + fadeOut() }, label = "n") { Title("${it}", 20f) } }; RoundBtn(Ic.Copy, tr("Скопировать"), onClick = copy); RoundBtn(Ic.Forward, tr("Переслать"), onClick = forward); RoundBtn(Ic.Trash, tr("Удалить"), tint = Color(0xFFFF7A7F), onClick = drop) } }
@Composable private fun SearchHead(close: () -> Unit) { var q by remember { mutableStateOf("") }; var found by remember { mutableStateOf<List<Long>>(emptyList()) }; var at by remember { mutableIntStateOf(0) }; val l = LocalLook.current; val f = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { f.requestFocus() } }; LaunchedEffect(q) { delay(350); found = Tg.searchHere(q.trim()); at = 0; found.firstOrNull()?.let { Tg.jump(it) } }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { RoundBtn(Ic.Back, tr("Закрыть поиск"), onClick = close); Spacer(Modifier.width(8.dp)); Field(q, { q = it }, tr("Поиск в чате"), Modifier.weight(1f).focusRequester(f), icon = Ic.Search) }
        if (q.isNotBlank()) Row(Modifier.padding(top = 8.dp).align(Alignment.End), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.glass(CircleShape, 18.dp, l.smoky).padding(horizontal = 14.dp, vertical = 8.dp)) { T(if (found.isEmpty()) tr("Не найдено") else tr("{0} из {1}", at + 1, found.size), 14f) }; if (found.size > 1) { RoundBtn(Ic.Up, tr("Раньше")) { at = (at + 1) % found.size; Tg.jump(found[at]) }; RoundBtn(Ic.Down, tr("Позже")) { at = (at + found.size - 1) % found.size; Tg.jump(found[at]) } } } } }
@Composable private fun PinnedBar(p: MsgUi) { val l = LocalLook.current
    Row(Modifier.padding(horizontal = 12.dp).fillMaxWidth().tap(tr("Закреплённое сообщение"), depth = .98f) { Tg.jump(p.id) }.glass(cardShape(), 16.dp, l.smoky).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { I(Ic.Pin, 19.dp, l.sub); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { T(tr("Закреплено"), 12.5f, l.sub, weight = 500); T(p.text.ifBlank { label(p) }.replace('\n', ' '), 14.5f, lines = 1) } } }
fun label(m: MsgUi) = when (val b = m.body) { is Body.Photo -> tr("Фото"); is Body.Video -> if (b.note) tr("Кружок") else if (b.gif) "GIF" else tr("Видео"); is Body.Voice -> tr("Голосовое"); is Body.Audio -> b.song.title; is Body.Sticker -> tr("Стикер ") + b.emoji; is Body.Doc -> b.name; is Body.Service -> b.text; Body.None -> tr("Сообщение") }

@Composable private fun Mark(s: String, strong: Boolean = false) { val l = LocalLook.current; Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) { Box(Modifier.background(if (strong) l.accent.copy(alpha = .85f) else l.bg.copy(alpha = .66f), CircleShape).padding(horizontal = 13.dp, vertical = 5.dp)) { T(s, 13f, if (strong) l.onAccent else l.sub, weight = if (strong) 500 else 400) } } }

@Composable private fun Sponsor(s: SponsorUi) { val l = LocalLook.current; val ctx = LocalContext.current; LaunchedEffect(s.id) { Tg.sponsorSeen(s) }
    Column(Modifier.padding(top = 10.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(16.dp)).background(l.panel).border(1.dp, l.line, RoundedCornerShape(16.dp)).padding(14.dp)) { T(tr("Реклама Telegram"), 12.5f, l.sub); T(s.title, 16f, weight = 600); T(s.text, 15f); if (s.info.isNotBlank()) T(s.info, 12f, l.sub)
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().tap(depth = .97f) { Tg.sponsorClicked(s); link(ctx, s.url) }.background(l.accent, RoundedCornerShape(12.dp)).padding(11.dp), Alignment.Center) { T(s.button, 15f, l.onAccent, weight = 500) } } }
fun link(ctx: Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Tg.toast.value = tr("Нечем открыть ссылку") } }

// ---------------------------------------------------------------- bubbles

@Composable fun MessageRow(c: Cell, older: MsgUi?, newer: MsgUi?, kind: Kind, picking: Boolean = false, picked: Boolean = false, onPick: () -> Unit = {}, onMenu: (MsgUi, Rect) -> Unit = { _, _ -> }, onReply: () -> Unit = {}) {
    val m = c.main; val l = LocalLook.current; val ctx = LocalContext.current; val haptic = LocalHapticFeedback.current; val body = m.body
    if (body is Body.Service) { Mark(body.text); return }
    val group = kind == Kind.Group && !m.out; val joined = older != null && older.out == m.out && older.senderId == m.senderId && older.body !is Body.Service && m.date - older.date < 900; val lastOne = newer == null || newer.senderId != m.senderId || newer.out != m.out || newer.body is Body.Service
    val ink = if (m.out) l.outText else l.inText; val dim = if (m.out) l.outSub else l.inSub; val dx = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val trip = with(LocalDensity.current) { 58.dp.toPx() }; var armed by remember { mutableStateOf(false) }; val shift by animateDpAsState(if (picking && !m.out) 34.dp else 0.dp, soft(), label = "sh")
    Box(Modifier.fillMaxWidth().then(if (picked) Modifier.background(l.text.copy(alpha = .08f)) else Modifier).padding(top = (if (joined) 3.dp else 10.dp) * l.cfg.gap).hDrag(-1, m.id, { !picking }, onEnd = { if (armed) onReply(); armed = false; scope.launch { dx.animateTo(0f, bouncy()) } }) { d -> scope.launch { dx.snapTo((dx.value + d * .62f).coerceIn(-trip * 1.5f, 0f)); val on = dx.value < -trip; if (on != armed) { armed = on; if (on) haptic.performHapticFeedback(HapticFeedbackType.LongPress) } } }) {
        Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { val p = (-dx.value / trip).coerceIn(0f, 1f); alpha = p; val z = if (armed) 1.15f else .5f + .45f * p; scaleX = z; scaleY = z }.size(36.dp).background(l.panel, CircleShape), Alignment.Center) { I(Ic.Reply, 20.dp) }
        if (picking) Box(Modifier.align(Alignment.CenterStart)) { Tick(picked) }
        Row(Modifier.fillMaxWidth().padding(start = shift).graphicsLayer { translationX = dx.value }, if (m.out) Arrangement.End else Arrangement.Start, Alignment.Bottom) {
            if (group) { if (lastOne) Avatar(m.sender ?: "?", m.senderPic, Kind.Person, 36.dp, modifier = Modifier.tap(tr("Профиль")) { if (m.senderId != 0L) scope.launch { runCatching { Nav.push(Page.Profile(Tg.chatWith(m.senderId))) } } }) else Spacer(Modifier.width(36.dp)); Spacer(Modifier.width(7.dp)) }
            val bare = body is Body.Sticker || body is Body.Video && body.note; val media = c.msgs.size > 1 || body is Body.Photo || body is Body.Video && !body.note; val shape = bubbleShape(l, m.out, (m.id % 17).toInt() + 1); val worn = rememberWear(l.cfg.wear, l.cfg.wearBubbles); val at = remember { arrayOfNulls<LayoutCoordinates>(1) }
            fun menu() = at[0]?.takeIf { it.isAttached }?.let { onMenu(m, it.boundsInRoot()) }
            val press = Modifier.tap(tr("Действия с сообщением"), { if (picking) onPick() else menu() }, .975f) { if (picking) onPick() else if (m.sent == Sent.Failed) Tg.resend(m.chatId, m.id) else if (bare && body is Body.Sticker) menu() }
            BoxWithConstraints(Modifier.weight(1f, false)) { val whole = maxWidth; val max = minOf(maxWidth * (if (group) (l.cfg.wide + .08f).coerceAtMost(1f) else l.cfg.wide), 560.dp); val form = l.form(m.out); val burnPad = if (form == Form.Burnt && m.out) 7.dp else 0.dp; val ins = form.inset(); val px = l.cfg.pad; val note = body is Body.Video && body.note
                Column(Modifier.onGloballyPositioned { at[0] = it }.widthIn(max = if (note) whole else max).then(press).then(if (bare) Modifier else Modifier.bubble(l, m.out, shape, worn, (m.id % 31).toInt())).padding(if (bare) PaddingValues(0.dp) else if (media) PaddingValues(5.dp + ins, 5.dp, 5.dp + ins + burnPad, 6.dp) else PaddingValues(start = 14.dp * px + ins, end = 14.dp * px + ins + burnPad, top = 8.dp * px + ins / 3, bottom = 7.dp * px + ins / 3)).then(if (note) Modifier else Modifier.width(IntrinsicSize.Max))) {
                    val pad = if (media) Modifier.padding(horizontal = 9.dp) else Modifier
                    if (group && !joined && m.sender != null) Row(pad, verticalAlignment = Alignment.CenterVertically) { T(m.sender, 14f, if (l.ash && l.own("inText") == null) Color.White else tone(m.senderId, l), Modifier.weight(1f, false), 600, lines = 1); if (m.senderBadge != 0L || m.senderMark != 0) { Spacer(Modifier.width(4.dp)); Badge(m.senderBadge, m.senderMark, 17.dp) } }
                    m.forwarded?.let { T(tr("Переслано от: {0}", it), 13f, dim, pad, lines = 1) }
                    m.replyText?.let { Row(pad.padding(vertical = 4.dp).height(IntrinsicSize.Min).tap(tr("К сообщению"), depth = .97f) { Tg.jump(m.replyTo) }) { Box(Modifier.width(2.5.dp).fillMaxHeight().background(ink.copy(alpha = .6f), CircleShape)); Column(Modifier.padding(start = 9.dp)) { T(m.replyName.orEmpty(), 13.5f, if (bare) l.text else ink, weight = 600, lines = 1); T(it, 13.5f, if (bare) l.sub else dim, lines = 1) } } }
                    if (c.msgs.size > 1 && c.msgs.all { it.body is Body.Photo || it.body is Body.Video }) AlbumGrid(c.msgs.reversed(), max - 10.dp - burnPad) else c.msgs.reversed().forEach { x -> BodyView(x, ink, dim, max - 10.dp - burnPad, whole) }
                    if (m.text.isNotEmpty()) Box(pad.padding(top = if (media) 5.dp else 0.dp)) { RichText(m, ink, l, ctx, media) { Stamp(m, dim) } }
                    if (m.reactions.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(pad.padding(top = 5.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) { m.reactions.forEach { (e, n, mine) -> key(e) { val z = remember { Animatable(.4f) }; LaunchedEffect(Unit) { z.animateTo(1f, bouncy()) }; Row(Modifier.graphicsLayer { scaleX = z.value; scaleY = z.value }.tap { Tg.react(m.chatId, m.id, e, !mine) }.background(if (bare) l.panel else ink.copy(alpha = if (mine) .3f else .12f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) { val k = if (bare) l.text else ink; if (e.startsWith("c:")) EmojiView(e.drop(2).toLong(), 19.dp, k) else T(e, 13.5f, k); T(" ${n}", 13.5f, k) } } } }
                    if (!inline(m) || media) Row(pad.align(Alignment.End).padding(top = 2.dp).then(if (bare) Modifier.background(l.bg.copy(alpha = .7f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) { Stamp(m, if (bare) l.sub else dim) }
                } }
        }
    }
}
private fun tone(id: Long, l: Look): Color = if (l.pendant) lerp(l.accent, Color.White, .35f + .1f * (id % 4)) else Color.hsl((id * 47 % 360).toFloat(), .55f, .72f)

@Composable private fun Stamp(m: MsgUi, c: Color) {
    if (m.pinned) { I(Ic.Pin, 13.dp, c); Spacer(Modifier.width(4.dp)) }
    if (m.views > 0) { T(TextOf.count(m.views, listOf(tr("просмотр"), tr("просмотра"), tr("просмотров"))), 11.5f, c); Spacer(Modifier.width(7.dp)) }
    T((if (m.edited) tr("изм. ") else "") + m.time, 11.5f, c, lines = 1); if (m.sent == Sent.None) return
    Spacer(Modifier.width(3.dp)); val fresh = remember { m.sent == Sent.Sending || m.sent == Sent.Sent }; val mark = @Composable { s: Sent -> val (i, t) = when (s) { Sent.Sending -> Ic.Clock to tr("отправляется"); Sent.Sent -> Ic.One to tr("отправлено"); Sent.Read -> Ic.Two to tr("прочитано"); else -> Ic.Alert to tr("не отправлено, нажми, чтобы повторить") }; I(i, 15.dp, if (s == Sent.Failed) Color(0xFFE5484D) else c, t) }
    if (fresh) AnimatedContent(m.sent, transitionSpec = { scaleIn(bouncy(), .4f) + fadeIn() togetherWith fadeOut(tween(80)) }, label = "sent") { mark(it) } else mark(m.sent)
}

// ---------------------------------------------------------------- menu

/** Actions grow out of the pressed bubble. */
@Composable private fun MessageMenu(open: Pair<MsgUi, Rect>?, r: OpenUi?, close: () -> Unit, onReply: (MsgUi) -> Unit, onEdit: (MsgUi) -> Unit, onForward: (MsgUi) -> Unit, onSelect: (MsgUi) -> Unit, onDrop: (MsgUi) -> Unit) {
    var kept by remember { mutableStateOf(open) }; if (open != null) kept = open; val z by animateFloatAsState(if (open != null) 1f else 0f, if (open != null) spring(.68f, 480f) else tween(130), label = "menu"); if (z <= .001f && open == null) return
    val (m, b) = kept ?: return; val l = LocalLook.current; val ctx = LocalContext.current; val d = LocalDensity.current; val scope = rememberCoroutineScope(); var rights by remember(m.id) { mutableStateOf(Triple(false, false, false)) }; LaunchedEffect(m.id) { rights = Tg.rights(m.chatId, m.id) }
    var root by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionInRoot() }.drawBehind { drawRect(Color.Black.copy(alpha = .5f * z.coerceIn(0f, 1f))) }.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onClick = close)) {
        val acts = buildList<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>> {
            if (r?.canWrite != false) add(Triple(tr("Ответить"), Ic.Reply) { onReply(m) }); if (m.text.isNotEmpty()) add(Triple(tr("Скопировать"), Ic.Copy) { copy(m.text) }); add(Triple(tr("Переслать"), Ic.Forward) { onForward(m) })
            if (rights.first && (m.body is Body.None || m.text.isNotEmpty())) add(Triple(tr("Изменить"), Ic.Pen) { onEdit(m) }); if (r?.canPin == true) add(Triple(if (m.pinned) tr("Открепить") else tr("Закрепить"), Ic.Pin) { Tg.pin(m.chatId, m.id, !m.pinned) })
            val file = when (val x = m.body) { is Body.Photo -> x.pic.fileId to false; is Body.Video -> x.fileId to true; else -> null }; if (file != null) add(Triple(tr("Сохранить в галерею"), Ic.Save) { scope.launch { Tg.file(file.first, null).value.path?.let { Attach.save(ctx, it, file.second) } ?: run { Tg.toast.value = tr("Сначала дождись загрузки") } } })
            (m.body as? Body.Sticker)?.takeIf { it.fileId != 0 }?.let { s -> add(Triple(tr("В избранные стикеры"), Ic.Smile) { More.favorite(s.fileId, true) }) }
            add(Triple(tr("Выбрать"), Ic.Select) { onSelect(m) }); if (rights.second || rights.third) add(Triple(tr("Удалить"), Ic.Trash) { onDrop(m) }) }
        val w = 256.dp; val rowH = 46.dp; val h = rowH * acts.size + 12.dp + 66.dp; val top = with(d) { (b.top - root.y).toDp() }; val bottom = with(d) { (b.bottom - root.y).toDp() }; val y = (if (bottom + h + 30.dp < maxHeight) bottom + 6.dp else top - h - 6.dp).coerceIn(44.dp, (maxHeight - h - 24.dp).coerceAtLeast(44.dp)); val x = (if (m.out) with(d) { (b.right - root.x).toDp() } - w else with(d) { (b.left - root.x).toDp() }).coerceIn(12.dp, (maxWidth - w - 12.dp).coerceAtLeast(12.dp))
        Column(Modifier.offset(x, y).width(w).graphicsLayer { alpha = z.coerceIn(0f, 1f); scaleX = .55f + .45f * z; scaleY = .55f + .45f * z; transformOrigin = TransformOrigin(if (m.out) 1f else 0f, if (y > top) 0f else 1f) }) {
            val some by produceState(listOf("👍", "❤", "🔥", "😁", "😢"), m.id) { Tg.reactions(m.chatId, m.id).takeIf { it.isNotEmpty() }?.let { value = it } }
            LazyRow(Modifier.fillMaxWidth().height(58.dp).glass(RoundedCornerShape(29.dp), 29.dp, l.panel.copy(alpha = .62f), 14f), contentPadding = PaddingValues(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(1.dp), verticalAlignment = Alignment.CenterVertically) { itemsIndexed(some, key = { _, e -> e }) { i, e -> val mine = m.reactions.any { it.first == e && it.third }; val p = remember { Animatable(if (i > 6) 1f else 0f) }; LaunchedEffect(m.id) { if (i <= 6) { delay(40L * i); p.animateTo(1f, bouncy()) } }
                Box(Modifier.size(45.dp).graphicsLayer { scaleX = p.value; scaleY = p.value }.tap(if (e.startsWith("c:")) tr("Реакция") else tr("Реакция {0}", e), depth = .8f) { Tg.react(m.chatId, m.id, e, !mine); close() }.background(if (mine) l.text.copy(alpha = .22f) else Color.Transparent, CircleShape), Alignment.Center) { if (e.startsWith("c:")) EmojiView(e.drop(2).toLong(), 28.dp, l.text) else Text(e, fontSize = 25.sp) } } }
            Spacer(Modifier.height(8.dp)); Column(Modifier.fillMaxWidth().glass(cardShape(), 22.dp, l.panel.copy(alpha = .66f), 14f).padding(vertical = 6.dp)) { acts.forEach { (t, i, f) -> val c = if (i == Ic.Trash) Color(0xFFFF7A7F) else l.text; Row(Modifier.fillMaxWidth().height(rowH).tap(depth = .97f) { f(); close() }.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { I(i, 21.dp, c); Spacer(Modifier.width(14.dp)); T(t, 16f, c, lines = 1) } } }
        }
    }
}

@Composable private fun DropSheet(chat: Long, ids: List<Long>, close: (Boolean) -> Unit) { var r by remember { mutableStateOf(Triple(false, false, false)) }; LaunchedEffect(ids) { val all = ids.take(20).map { Tg.rights(chat, it) }; r = Triple(false, all.all { it.second }, all.all { it.third }) }; val red = Color(0xFFFF7A7F)
    Sheet({ close(false) }) { Title(if (ids.size == 1) tr("Удалить сообщение?") else tr("Удалить сообщения: {0}?", ids.size), 23f, Modifier.padding(12.dp)); if (r.second) GhostBtn(tr("Удалить у всех"), Ic.Trash, Modifier.fillMaxWidth(), red) { Tg.deleteAll(chat, ids, true); close(true) }; if (r.third) GhostBtn(tr("Удалить только у меня"), Ic.Trash, Modifier.fillMaxWidth()) { Tg.deleteAll(chat, ids, false); close(true) }; if (!r.second && !r.third) T(tr("Часть этих сообщений удалить нельзя."), 15f, LocalLook.current.sub, Modifier.padding(12.dp)); GhostBtn(tr("Оставить"), Ic.Back, Modifier.fillMaxWidth()) { close(false) } } }

@Composable private fun ForwardSheet(n: Int, close: () -> Unit, pick: (ChatUi) -> Unit) { val lists by Tg.lists.collectAsState(); var q by remember { mutableStateOf("") }; val all = lists[0].orEmpty().filter { q.isBlank() || it.title.contains(q.trim(), true) }
    androidx.compose.ui.window.Dialog(close, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { val l = LocalLook.current; Column(Modifier.fillMaxSize().background(l.bg).systemBarsPadding().padding(top = 10.dp)) { Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { RoundBtn(Ic.Close, tr("Закрыть"), onClick = close); Spacer(Modifier.width(12.dp)); Title(if (n == 1) tr("Переслать") else tr("Переслать: {0}", n), 24f) }; Field(q, { q = it }, tr("Кому"), Modifier.padding(14.dp), icon = Ic.Search); LazyColumn { items(all, key = { it.id }) { c -> ChatRow(c, modifier = Modifier.animateItem()) { pick(c) } } } } } }
