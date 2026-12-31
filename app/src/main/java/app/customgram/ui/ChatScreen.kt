package app.customgram.ui

import android.Manifest
import android.content.*
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.core.net.toUri
import app.customgram.R
import app.customgram.core.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.*
import java.io.File

@Composable fun ChatScreen(back: Boolean) {
    val room by Tg.open.collectAsState(); val l = LocalLook.current; val state = rememberLazyListState(); val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf<MsgUi?>(null) }; var reply by remember { mutableStateOf<MsgUi?>(null) }; var edit by remember { mutableStateOf<MsgUi?>(null) }; var photo by remember { mutableStateOf<Pic?>(null) }
    var burned by remember { mutableFloatStateOf(0f) }; var barH by remember { mutableIntStateOf(0) }; val r = room
    LaunchedEffect(state) { snapshotFlow { state.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? Long } }.collect { Tg.seen(it) } }
    LaunchedEffect(state) { snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 14 }.collect { if (it) Tg.loadOlder() } }
    LaunchedEffect(r?.msgs?.size) { Tg.loadOlder().takeIf { r != null && state.layoutInfo.totalItemsCount > 0 && (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 14 } }
    val newest = r?.msgs?.firstOrNull(); LaunchedEffect(newest?.id) { if (newest != null && (newest.out || state.firstVisibleItemIndex <= 2)) state.scrollToItem(0) }
    Box(Modifier.fillMaxSize()) {
        Backdrop(Place.Chat)
        if (l.ash && l.cfg.smoke && r?.canWrite != false) with(LocalDensity.current) { Smoke(Modifier.align(Alignment.BottomEnd).padding(bottom = (barH.toDp() - 22.dp).coerceAtLeast(40.dp)).offset(x = 92.dp - 250.dp * burned).size(330.dp, 640.dp), l.cfg.motion) }
        Column(Modifier.fillMaxSize().imePadding()) {
            ChatHead(r, back, Modifier.statusBarsPadding())
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (r != null) LazyColumn(Modifier.fillMaxSize().clipToBounds(), state, reverseLayout = true, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    r.sponsor?.let { s -> item(key = "ad") { Sponsor(s) } }
                    r.msgs.forEachIndexed { i, m -> val older = r.msgs.getOrNull(i + 1)
                        item(key = m.id, contentType = m.body::class) { MessageRow(m, older, r.kind, { menu = m }, { reply = m; edit = null }, { photo = it }) }
                        if (older == null && !r.loading || older != null && TextOf.day(older.date) != TextOf.day(m.date)) item(key = "d${m.id}") { DayMark(TextOf.day(m.date)) }
                    }
                    if (r.loading) item(key = "load") { Box(Modifier.fillMaxWidth().padding(20.dp), Alignment.Center) { T("Загружаю…", 14f, l.sub) } }
                    if (r.msgs.isEmpty() && !r.loading) item(key = "empty") { Box(Modifier.fillMaxWidth().padding(30.dp), Alignment.Center) { T("Сообщений пока нет. Напиши первым.", 16f, l.sub) } }
                }
                val far by remember { derivedStateOf { state.firstVisibleItemIndex > 4 } }
                if (far) RoundBtn(Ic.Down, "К последним сообщениям", Modifier.align(Alignment.BottomEnd).padding(14.dp)) { scope.launch { state.scrollToItem(0) } }
            }
            Box(Modifier.onSizeChanged { barH = it.height }) { if (r == null || r.canWrite) InputBar(r?.id ?: Nav.chat.collectAsState().value, reply, edit, { reply = null; edit = null }, { burned = it })
                else Row(Modifier.fillMaxWidth().background(l.panel.copy(alpha = .92f)).navigationBarsPadding().tap { Tg.setMuted(r.id, !r.muted) }.padding(18.dp), Arrangement.Center, Alignment.CenterVertically) { I(if (r.muted) Ic.Bell else Ic.Mute, 21.dp); Spacer(Modifier.width(10.dp)); T(if (r.muted) "Включить звук" else "Выключить звук", 16f, weight = 500) } }
        }
    }
    menu?.let { m -> MessageMenu(m, { menu = null }, { reply = m; edit = null }, { edit = m; reply = null }) }
    photo?.let { p -> Viewer(p) { photo = null } }
}

@Composable private fun ChatHead(r: OpenUi?, back: Boolean, modifier: Modifier) {
    val l = LocalLook.current; val conn by Tg.conn.collectAsState(); val status = if (conn != Conn.Ready) conn.label else r?.status.orEmpty()
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (back) RoundBtn(Ic.Back, "Назад") { Nav.close() }
        Row(Modifier.weight(1f).height(56.dp).then(if (l.pendant) Modifier.padding(start = 4.dp) else Modifier.clip(if (l.ash) RoundedCornerShape(28.dp, 10.dp, 28.dp, 10.dp) else RoundedCornerShape(18.dp)).background(if (l.ash) Color(0xDD0F0F0F) else l.panel.copy(alpha = .88f)).padding(horizontal = 6.dp)), verticalAlignment = Alignment.CenterVertically) {
            if (r != null) { Avatar(r.title, r.pic, r.kind, if (l.pendant) 52.dp else 44.dp); Spacer(Modifier.width(11.dp)) }
            Column(Modifier.weight(1f)) { Title(r?.title.orEmpty(), if (l.pendant) 23f else 19f); if (status.isNotEmpty()) T(status, 12.5f, l.sub, lines = 1) }
        }
        if (r != null) RoundBtn(if (r.muted) Ic.Mute else Ic.Bell, if (r.muted) "Включить звук" else "Выключить звук") { Tg.setMuted(r.id, !r.muted) }
    }
}

@Composable private fun DayMark(s: String) { val l = LocalLook.current; Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) { Box(Modifier.background(l.bg.copy(alpha = .72f), CircleShape).padding(horizontal = 13.dp, vertical = 5.dp)) { T(s, 13f, l.sub) } } }

@Composable private fun Sponsor(s: SponsorUi) { val l = LocalLook.current; val ctx = LocalContext.current; LaunchedEffect(s.id) { Tg.sponsorSeen(s) }
    Column(Modifier.padding(top = 10.dp).widthIn(max = 330.dp).clip(RoundedCornerShape(16.dp)).background(l.panel).border(1.dp, l.line, RoundedCornerShape(16.dp)).padding(14.dp)) {
        T("Реклама Telegram", 12.5f, l.sub); T(s.title, 16f, weight = 600); T(s.text, 15f); if (s.info.isNotBlank()) T(s.info, 12f, l.sub)
        Box(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(l.accent).tap { Tg.sponsorClicked(s); link(ctx, s.url) }.padding(11.dp), Alignment.Center) { T(s.button, 15f, l.onAccent, weight = 500) } } }

private fun link(ctx: Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Tg.toast.value = "Нечем открыть ссылку" } }

@Composable fun bubbleShape(l: Look, out: Boolean, seed: Int): Shape = remember(l.cfg.theme, l.cfg.bubble, out, seed) { val round = if (out) RoundedCornerShape(20.dp, 20.dp, 5.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 5.dp)
    when (l.cfg.theme) {
        Theme.Ash -> when (l.cfg.bubble) { 0 -> if (out) BurntShape(seed) else RoundedCornerShape(5.dp, 22.dp, 22.dp, 22.dp); 1 -> round; else -> if (out) CutCornerShape(bottomEnd = 14.dp) else CutCornerShape(topStart = 14.dp) }
        Theme.Pendant -> when (l.cfg.bubble) { 0 -> NotchShape(8.dp); 1 -> round; else -> CutCornerShape(9.dp) }
        Theme.Own -> when (l.cfg.bubble) { 0 -> round; 1 -> RoundedCornerShape(9.dp); else -> CutCornerShape(9.dp) } } }

/** Bubble background of the current theme. */
fun Modifier.bubble(l: Look, out: Boolean, shape: Shape): Modifier = when {
    l.ash && out -> clip(shape).then(if (l.cfg.bubble == 0) Modifier.burnt() else Modifier.background(Color(0xFFF1F1F1)))
    l.ash -> clip(shape).background(Color(0xE6111111))
    l.pendant && out -> clip(shape).background(Brush.linearGradient(listOf(lerp(l.accent, Color.White, .5f), lerp(l.accent, Color.Black, .25f), lerp(l.accent, Color.White, .2f)))).padding(1.3.dp).clip(shape).background(Brush.verticalGradient(listOf(lerp(l.accent, Color.Black, .16f), lerp(l.accent, Color.Black, .56f))))
    l.pendant -> clip(shape).background(Steel).padding(1.3.dp).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF1D263A), Color(0xFF111726))))
    out -> clip(shape).background(l.accent)
    else -> clip(shape).background(l.panel.copy(alpha = .94f))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable fun MessageRow(m: MsgUi, older: MsgUi?, kind: Kind, onMenu: () -> Unit = {}, onReply: () -> Unit = {}, onPhoto: (Pic) -> Unit = {}) {
    val l = LocalLook.current; val ctx = LocalContext.current; val haptic = LocalHapticFeedback.current
    if (m.body is Body.Service) { DayMark(m.body.text); return }
    val gap = if (older != null && older.out == m.out && older.sender == m.sender && older.body !is Body.Service) 4.dp else 11.dp
    val ink = if (m.out) l.outText else l.inText; val dim = if (m.out) l.outSub else l.inSub
    var dx by remember { mutableFloatStateOf(0f) }; val shift by animateFloatAsState(dx, label = "swipe"); val trip = with(LocalDensity.current) { 56.dp.toPx() }
    Row(Modifier.fillMaxWidth().padding(top = gap).offset { IntOffset(shift.toInt(), 0) }
        .draggable(rememberDraggableState { d -> dx = (dx + d * .6f).coerceIn(-trip * 1.3f, 0f) }, Orientation.Horizontal, onDragStopped = { if (dx < -trip) { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onReply() }; dx = 0f }),
        if (m.out) Arrangement.End else Arrangement.Start) {
        val bare = m.body is Body.Sticker; val shape = bubbleShape(l, m.out, (m.id % 17).toInt() + 1)
        val press = Modifier.combinedClickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, onLongClick = onMenu, onLongClickLabel = "Действия с сообщением") { if (m.sent == Sent.Failed) Tg.resend(m.chatId, m.id) else if (bare) onMenu() }
        BoxWithConstraints { val max = minOf(maxWidth * .84f, 420.dp)
            Column(Modifier.widthIn(max = max).then(if (bare) Modifier else Modifier.bubble(l, m.out, shape)).then(press).padding(if (bare) PaddingValues(0.dp) else PaddingValues(start = 15.dp, end = if (l.ash && m.out && l.cfg.bubble == 0) 22.dp else 15.dp, top = 9.dp, bottom = 8.dp)).width(IntrinsicSize.Max)) {
                if (m.sender != null && (older?.sender != m.sender || gap > 4.dp)) T(m.sender, 14f, if (l.ash) Color.White else lerp(l.accent, Color.White, .5f), weight = 600, lines = 1)
                m.forwarded?.let { T("Переслано от: $it", 13f, dim, lines = 1) }
                m.replyText?.let { Row(Modifier.padding(vertical = 4.dp).height(IntrinsicSize.Min)) { Box(Modifier.width(2.5.dp).fillMaxHeight().background(ink.copy(alpha = .6f), CircleShape)); Column(Modifier.padding(start = 9.dp)) { T(m.replyName.orEmpty(), 13.5f, ink, weight = 600, lines = 1); T(it, 13.5f, dim, lines = 1) } } }
                BodyView(m, ink, dim, max, onPhoto, onMenu)
                if (m.text.isNotEmpty()) RichText(m, ink, l, ctx, onMenu)
                if (m.reactions.isNotEmpty()) @OptIn(ExperimentalLayoutApi::class) FlowRow(Modifier.padding(top = 5.dp), Arrangement.spacedBy(5.dp), Arrangement.spacedBy(5.dp)) { m.reactions.forEach { (e, n, mine) -> Row(Modifier.clip(CircleShape).background(ink.copy(alpha = if (mine) .3f else .12f)).tap { Tg.react(m.chatId, m.id, e, !mine) }.padding(horizontal = 9.dp, vertical = 4.dp)) { T("$e $n", 13.5f, ink) } } }
                if (m.text.isEmpty() || m.text.length > 25 || m.reactions.isNotEmpty() || '\n' in m.text || m.body !is Body.None) Row(Modifier.align(Alignment.End).padding(top = 1.dp).then(if (bare) Modifier.background(l.bg.copy(alpha = .7f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp) else Modifier), verticalAlignment = Alignment.CenterVertically) { Stamp(m, if (bare) l.sub else dim) }
            } }
    }
}

@Composable private fun Stamp(m: MsgUi, c: Color) {
    if (m.views > 0) { T(TextOf.count(m.views, listOf("просмотр", "просмотра", "просмотров")), 11.5f, c); Spacer(Modifier.width(7.dp)) }
    T((if (m.edited) "изм. " else "") + m.time, 11.5f, c, lines = 1)
    val (i, s) = when (m.sent) { Sent.Sending -> Ic.Clock to "отправляется"; Sent.Sent -> Ic.One to "отправлено"; Sent.Read -> Ic.Two to "прочитано"; Sent.Failed -> Ic.Alert to "не отправлено, нажми, чтобы повторить"; Sent.None -> return }
    Spacer(Modifier.width(3.dp)); I(i, 15.dp, if (m.sent == Sent.Failed) Color(0xFFE5484D) else c, s)
}

@Composable private fun RichText(m: MsgUi, ink: Color, l: Look, ctx: Context, onMenu: () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    val a = remember(m.text, m.spans, ink, shown) { buildAnnotatedString { append(m.text); m.spans.forEach { s -> when (s.kind) {
        "b" -> addStyle(SpanStyle(fontWeight = FontWeight(600)), s.start, s.end); "i" -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), s.start, s.end); "u" -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), s.start, s.end); "s" -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s.start, s.end)
        "code" -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = ink.copy(alpha = .1f)), s.start, s.end)
        "spoiler" -> if (!shown) addStyle(SpanStyle(color = Color.Transparent, background = ink.copy(alpha = .55f)), s.start, s.end)
        "a" -> addLink(LinkAnnotation.Url(s.url!!, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { link(ctx, s.url) }, s.start, s.end)
        else -> addStyle(SpanStyle(fontWeight = FontWeight(500)), s.start, s.end) } } } }
    val size = l.cfg.textSize; val inline = m.text.length <= 25 && m.reactions.isEmpty() && '\n' !in m.text && m.body is Body.None
    val mod = if (m.spans.any { it.kind == "spoiler" } && !shown) Modifier.tap("Показать скрытый текст") { shown = true } else Modifier
    if (inline) Row(verticalAlignment = Alignment.Bottom) { Text(a, mod.weight(1f, false), ink, fontSize = size.sp, fontFamily = Golos, lineHeight = (size * 1.38f).sp); Spacer(Modifier.width(9.dp)); Row(Modifier.padding(bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) { Stamp(m, if (m.out) l.outSub else l.inSub) } }
    else Text(a, mod, ink, fontSize = size.sp, fontFamily = Golos, lineHeight = (size * 1.38f).sp)
}

@Composable private fun BodyView(m: MsgUi, ink: Color, dim: Color, max: Dp, onPhoto: (Pic) -> Unit, onMenu: () -> Unit) {
    val ctx = LocalContext.current; val l = LocalLook.current
    fun fit(w: Int, h: Int): DpSize { val r = if (w > 0 && h > 0) w.toFloat() / h else 1.3f; val mw = (max - 34.dp).coerceAtMost(300.dp); val ww = if (r < .75f) mw * .72f else mw; return DpSize(ww, (ww / r).coerceIn(90.dp, 380.dp)) }
    when (val b = m.body) {
        is Body.Photo -> { val s = fit(b.pic.w, b.pic.h); Remote(b.pic, Modifier.padding(vertical = 3.dp).size(s).clip(RoundedCornerShape(12.dp)).background(ink.copy(alpha = .08f)).tap("Открыть фото") { onPhoto(b.pic) }) }
        is Body.Video -> { val s = fit(b.w, b.h); val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState(); var want by remember { mutableStateOf(false) }
            LaunchedEffect(st.path, want) { if (want) st.path?.let { want = false; Attach.open(ctx, it, b.mime) } }
            Box(Modifier.padding(vertical = 3.dp).size(s).clip(RoundedCornerShape(12.dp)).background(ink.copy(alpha = .08f)).tap("Открыть видео") { want = true; if (st.path == null) Tg.download(b.fileId, 16) }, Alignment.Center) {
                b.thumb?.let { Remote(it, Modifier.fillMaxSize()) }
                Box(Modifier.size(54.dp).background(Color(0x99000000), CircleShape), Alignment.Center) { if (st.active) T("${(st.progress * 100).toInt()}%", 14f, Color.White, weight = 600) else I(Ic.Play, 24.dp, Color.White) }
                Box(Modifier.align(Alignment.TopStart).padding(7.dp).background(Color(0x99000000), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp)) { T(TextOf.duration(b.duration) + if (st.path == null) ", " + TextOf.size(b.size) else "", 12f, Color.White) } } }
        is Body.Voice -> { val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState(); val pl by VoicePlayer.state.collectAsState(); val mine = pl?.takeIf { it.fileId == b.fileId }; var want by remember { mutableStateOf(false) }
            LaunchedEffect(st.path, want) { if (want) st.path?.let { want = false; VoicePlayer.toggle(b.fileId, it); if (!m.out && !b.listened) Tg.listened(m.chatId, m.id) } }
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp, if (l.pendant) 48.dp else 42.dp).clip(if (l.pendant) GemShape else CircleShape).background(if (l.pendant) Brush.linearGradient(listOf(Color(0xFFEEF2F8), Color(0xFF7F8BA0))) else SolidColor(if (l.ash && m.out) Color(0xFF111111) else Color(0xFFF0F0F0))).tap(if (mine?.on == true) "Пауза" else "Слушать") { if (st.path == null) Tg.download(b.fileId, 32); want = true }, Alignment.Center) { val c = if (l.ash && m.out) Color.White else Color(0xFF111111); if (st.active) T("…", 18f, c) else I(if (mine?.on == true) Ic.Pause else Ic.Play, 20.dp, c) }
                Spacer(Modifier.width(11.dp)); val f = mine?.fraction ?: 0f; val on = if (l.pendant && !m.out) lerp(l.accent, Color.White, .35f) else ink
                Canvas(Modifier.size(140.dp, 32.dp).pointerInput(mine != null) { if (mine != null) detectTapGestures { VoicePlayer.seek(it.x / size.width) } }) { val n = b.wave.size; val s = size.width / n; b.wave.forEachIndexed { i, v -> val h = (4 + 26 * v) * density; drawRoundRect(if (i < f * n) on else ink.copy(alpha = if (!b.listened && !m.out) .65f else .38f), Offset(i * s, (size.height - h) / 2), Size(2.6f * density, h), CornerRadius(2 * density)) } }
                Spacer(Modifier.width(10.dp)); T(TextOf.duration(if (mine != null) (b.duration * f).toInt() else b.duration), 13f, dim) } }
        is Body.Sticker -> if (b.pic != null) { val r = if (b.pic.h > 0) b.pic.w.toFloat() / b.pic.h else 1f; Remote(b.pic, Modifier.width(168.dp * minOf(1f, r)).aspectRatio(r.coerceAtLeast(.3f)), ContentScale.Fit) } else Text(b.emoji.ifBlank { "Стикер" }, fontSize = 68.sp, lineHeight = 82.sp)
        is Body.Doc -> { val st by remember(b.fileId) { Tg.file(b.fileId, b.path) }.collectAsState()
            Row(Modifier.padding(vertical = 3.dp).tap(if (st.path != null) "Открыть файл" else "Скачать файл") { st.path?.let { Attach.open(ctx, it, b.mime) } ?: Tg.download(b.fileId, 16) }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(ink.copy(alpha = .14f), RoundedCornerShape(12.dp)), Alignment.Center) { I(if (st.path != null) Ic.File else Ic.Down, 22.dp, ink) }; Spacer(Modifier.width(11.dp))
                Column { T(b.name, 15f, ink, weight = 500, lines = 1); T(if (st.active) "Скачиваю, ${(st.progress * 100).toInt()}%" else if (st.path != null) "Открыть, " + TextOf.size(b.size) else "Скачать, " + TextOf.size(b.size), 13f, dim) } } }
        else -> {}
    }
}

@Composable private fun MessageMenu(m: MsgUi, close: () -> Unit, onReply: () -> Unit, onEdit: () -> Unit) {
    val ctx = LocalContext.current; val l = LocalLook.current; var rights by remember { mutableStateOf(Triple(false, false, false)) }; var sure by remember { mutableStateOf(false) }; LaunchedEffect(m.id) { rights = Tg.rights(m.chatId, m.id) }
    Sheet(close) {
        if (sure) { Title("Удалить сообщение?", 22f, Modifier.padding(12.dp)); if (rights.second) GhostBtn("Удалить у всех", Ic.Trash, Modifier.fillMaxWidth(), Color(0xFFFF7A7F)) { Tg.delete(m.chatId, m.id, true); close() }; if (rights.third) GhostBtn("Удалить только у меня", Ic.Trash, Modifier.fillMaxWidth()) { Tg.delete(m.chatId, m.id, false); close() }; GhostBtn("Оставить", Ic.Back, Modifier.fillMaxWidth(), l.sub) { close() } }
        else {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) { listOf("👍", "❤", "🔥", "😁", "😢", "👏").forEach { e -> val mine = m.reactions.any { it.first == e && it.third }; Box(Modifier.size(50.dp).clip(CircleShape).background(if (mine) l.accent.copy(alpha = .5f) else l.line.copy(alpha = .35f)).tap("Реакция $e") { Tg.react(m.chatId, m.id, e, !mine); close() }, Alignment.Center) { Text(e, fontSize = 24.sp) } } }
            GhostBtn("Ответить", Ic.Reply, Modifier.fillMaxWidth()) { onReply(); close() }
            if (m.text.isNotEmpty()) GhostBtn("Скопировать текст", Ic.Copy, Modifier.fillMaxWidth()) { ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", m.text)); close() }
            if (rights.first && (m.body is Body.None || m.text.isNotEmpty())) GhostBtn("Изменить", Ic.Pen, Modifier.fillMaxWidth()) { onEdit(); close() }
            if (rights.second || rights.third) GhostBtn("Удалить", Ic.Trash, Modifier.fillMaxWidth(), Color(0xFFFF7A7F)) { sure = true } }
    }
}

@Composable private fun Viewer(p: Pic, close: () -> Unit) = Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    var z by remember { mutableFloatStateOf(1f) }; var o by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures(onDoubleTap = { z = if (z > 1f) 1f else 2.5f; o = Offset.Zero }) }.pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> z = (z * zoom).coerceIn(1f, 6f); o = if (z == 1f) Offset.Zero else o + pan } }, Alignment.Center) {
        Remote(p, Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z; translationX = o.x; translationY = o.y }, ContentScale.Fit); RoundBtn(Ic.Close, "Закрыть", Modifier.align(Alignment.TopStart).statusBarsPadding().padding(14.dp), close) } }

// ---------------------------------------------------------------- input

@Composable fun InputBar(chat: Long, reply: MsgUi?, edit: MsgUi?, clear: () -> Unit, onBurn: (Float) -> Unit) {
    val l = LocalLook.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current; val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    var text by remember(chat) { mutableStateOf(Tg.draft(chat)) }; var sheet by remember { mutableStateOf(false) }; val rec = remember { Recorder(ctx) }; var recording by remember { mutableStateOf(false) }; var sec by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(text); val editing by rememberUpdatedState(edit)
    LaunchedEffect(edit?.id) { if (edit != null) { text = edit.text; runCatching { focus.requestFocus() } } }; LaunchedEffect(reply?.id) { if (reply != null) runCatching { focus.requestFocus() } }
    DisposableEffect(chat) { onDispose { if (recording) rec.stop(false); if (editing == null) Tg.saveDraft(chat, latest) } }
    LaunchedEffect(recording) { if (recording) { val t0 = System.nanoTime(); var n = 0; while (true) { sec = (System.nanoTime() - t0) / 1e9f; rec.level(); if (n++ % 40 == 0) Tg.action(chat, true); delay(100) } } }
    val burn by animateFloatAsState(if (recording && l.cfg.burn) (sec / 60f).coerceIn(0f, 1f) else 0f, label = "burn"); LaunchedEffect(burn) { onBurn(burn) }
    LaunchedEffect(text.isNotEmpty(), chat) { if (text.isNotEmpty() && edit == null) while (true) { val was = text; delay(4500); if (was != latest) Tg.action(chat, false) } }
    fun startRec() { if (rec.start()) { sec = 0f; recording = true; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) } else Tg.toast.value = "Микрофон сейчас недоступен" }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) startRec() else Tg.toast.value = "Без доступа к микрофону голосовые не записать" }
    fun finish(send: Boolean) { recording = false; rec.stop(send)?.let { (f, s, w) -> Tg.sendVoice(chat, f, s, w, reply?.id ?: 0); clear() } }
    fun main() { when { recording -> finish(true); text.isNotBlank() -> { if (edit != null) Tg.editText(chat, edit.id, text, edit.body !is Body.None) else Tg.sendText(chat, text, reply?.id ?: 0); text = ""; clear() }
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED -> startRec(); else -> mic.launch(Manifest.permission.RECORD_AUDIO) } }
    fun send(u: List<Uri>, file: Boolean) { val r = reply?.id ?: 0; clear(); Attach.scope.launch { u.forEachIndexed { i, x -> Attach.send(ctx.applicationContext, chat, x, file, if (i == 0) r else 0) } } }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { send(it, false) }; val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { send(it, true) }
    BackHandler(recording) { finish(false) }; BackHandler(edit != null) { text = ""; clear() }

    val ink = if (l.ash) Color(0xFF111111) else l.text; val hint = if (l.ash) Color(0xFF555555) else l.sub
    val left = @Composable { m: Modifier -> Box(m.size(48.dp).clip(CircleShape).tap { if (recording) finish(false) else sheet = true }, Alignment.Center) { I(if (recording) Ic.Close else Ic.Clip, 23.dp, if (l.ash) Color.White else l.text, if (recording) "Отменить запись" else "Прикрепить") } }
    val field = @Composable { m: Modifier -> if (recording) Row(m.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) { val a by rememberInfiniteTransition(label = "r").animateFloat(1f, .25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "r"); Box(Modifier.size(9.dp).alpha(a).background(if (l.ash) Color(0xFF111111) else Color(0xFFE5484D), CircleShape)); Spacer(Modifier.width(9.dp)); T(TextOf.duration(sec.toInt()), 17f, ink) }
        else BasicTextField(text, { text = it }, m.focusRequester(focus).heightIn(min = 52.dp), textStyle = TextStyle(ink, l.cfg.textSize.sp, fontFamily = Golos, lineHeight = (l.cfg.textSize * 1.3f).sp), cursorBrush = SolidColor(ink), maxLines = 5, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) { inner -> Box(Modifier.padding(vertical = 13.dp), Alignment.CenterStart) { if (text.isEmpty()) T("Сообщение", l.cfg.textSize, hint, lines = 1); inner() } } }
    val go = if (recording || text.isNotBlank()) (if (edit != null) Ic.One else Ic.Send) else Ic.Mic; val goLabel = if (recording) "Отправить голосовое" else if (text.isNotBlank()) "Отправить" else "Записать голосовое"

    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp)) {
        (edit ?: reply)?.let { m -> Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).background(l.panel.copy(alpha = .95f)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { I(if (edit != null) Ic.Pen else Ic.Reply, 20.dp, l.sub); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { T(if (edit != null) "Изменение" else m.sender ?: if (m.out) "Твоё сообщение" else "Ответ", 13.5f, weight = 600, lines = 1); T(m.text.ifBlank { "Вложение" }, 14f, l.sub, lines = 1) }; Box(Modifier.size(48.dp).tap("Отменить") { if (edit != null) text = ""; clear() }, Alignment.Center) { I(Ic.Close, 20.dp, l.sub, "Отменить") } } }
        when {
            l.ash -> Cigarette(burn, Modifier.padding(horizontal = 5.dp).fillMaxWidth()) {
                left(Modifier.padding(start = 10.dp)); Spacer(Modifier.width(24.dp)); field(if (recording) Modifier.width(74.dp) else Modifier.weight(1f)); Box(Modifier.size(48.dp).clip(CircleShape).tap { main() }, Alignment.Center) { I(go, 24.dp, Color(0xFF111111), goLabel) }; if (recording) Spacer(Modifier.weight(1f)); Spacer(Modifier.width(70.dp)) }
            else -> Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(9.dp), Alignment.Bottom) { val shape = remember(l.cfg.theme) { if (l.pendant) HexShape(18.dp) else RoundedCornerShape(26.dp) }
                Row(Modifier.weight(1f).padding(bottom = if (l.pendant) 6.dp else 0.dp).clip(shape).background(if (l.pendant) Steel else SolidColor(l.line)).padding(1.5.dp).clip(shape).background(if (l.pendant) Brush.verticalGradient(listOf(Color(0xFF182034), Color(0xFF0C111D))) else SolidColor(l.panel)).padding(start = if (l.pendant) 12.dp else 4.dp, end = 20.dp), verticalAlignment = Alignment.Bottom) { left(Modifier.padding(bottom = 2.dp)); field(Modifier.weight(1f)) }
                if (l.pendant) Gem(62.dp, Modifier.drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .45f), Color.Transparent), radius = size.width * .8f), radius = size.width) }.clip(CircleShape).tap(goLabel) { main() }) { I(go, 26.dp, Color.White, goLabel) }
                else Box(Modifier.size(55.dp).clip(RoundedCornerShape(26.dp)).background(l.accent).tap(goLabel) { main() }, Alignment.Center) { I(go, 24.dp, l.onAccent, goLabel) } }
        }
    }
    if (sheet) Sheet({ sheet = false }) { GhostBtn("Фото или видео", Ic.Image, Modifier.fillMaxWidth()) { sheet = false; media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }; GhostBtn("Файл", Ic.File, Modifier.fillMaxWidth()) { sheet = false; docs.launch(arrayOf("*/*")) } }
}

/** The input field is the cigarette: filter, paper that stretches with the screen, burning end. [burn] 0..1 eats the paper. */
@Composable fun Cigarette(burn: Float, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val f = ImageBitmap.imageResource(R.drawable.cig_filter); val p = ImageBitmap.imageResource(R.drawable.cig_paper); val a = ImageBitmap.imageResource(R.drawable.cig_ash)
    Row(modifier.drawBehind {
        val k = 62f * density / 228f; val h = size.height.toInt(); val fw = (274 * k).toInt(); val aw = (296 * k).toInt(); val full = size.width.toInt() - fw - aw; val keep = minOf(full.toFloat(), 150 * density); val pw = (full - (full - keep) * burn).toInt()
        val q = FilterQuality.High
        drawImage(p, IntOffset.Zero, IntSize(p.width, p.height), IntOffset(fw - 2, 0), IntSize(pw + 8, h), filterQuality = q); drawImage(f, IntOffset.Zero, IntSize(f.width, f.height), IntOffset.Zero, IntSize(fw, h), filterQuality = q); drawImage(a, IntOffset.Zero, IntSize(a.width, a.height), IntOffset(fw + pw, 0), IntSize(aw, h), filterQuality = q)
    }.heightIn(min = 62.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}
