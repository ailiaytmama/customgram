package app.customgram.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.*

/** What a left swipe on a chat does. 0 keeps the swipe for switching folders. */
val SwipeActions get() = listOf(tr("Переключать папки"), tr("В архив"), tr("Закрепить"), tr("Звук"), tr("Прочитано"))

@Composable fun FolderBar(pager: PagerState, modifier: Modifier = Modifier) { val f by Tg.folders.collectAsState(); val lists by Tg.lists.collectAsState(); val scope = rememberCoroutineScope()
    val counts = remember(lists) { lists.mapValues { (_, l) -> l.count { (it.unread > 0 || it.markedUnread) && !it.muted } } }
    Folders(f, { pager.currentPage + pager.currentPageOffsetFraction }, modifier, counts) { scope.launch { pager.animateScrollToPage(it, animationSpec = soft()) } } }

@Composable fun Head(title: String) { val conn by Tg.conn.collectAsState(); val l = LocalLook.current
    Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 12.dp)) { Title(title, 42f); AnimatedVisibility(conn != Conn.Ready) { T(conn.label, 14f, l.sub) } } }
/** Room for the floating dock at the end of every tab. */
@Composable fun dockSpace(): Dp { val l = LocalLook.current; return DockHeight + 20.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (l.ash) 54.dp else 0.dp }

@Composable fun ChatsTab(pager: PagerState) {
    val conn by Tg.conn.collectAsState(); val l = LocalLook.current; val folders by Tg.folders.collectAsState()
    LaunchedEffect(pager, folders) { snapshotFlow { pager.settledPage }.collect { folders.getOrNull(it)?.let { f -> Tg.selectFolder(f.id) } } }
    val shelf = rememberShelf()
    Column(Modifier.fillMaxSize().nestedScroll(shelf.link)) {
        Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 18.dp, top = if (l.ash) (84 - 62 * shelf.open.value).dp else 18.dp, bottom = if (l.ash) 8.dp else 12.dp)) { Row(verticalAlignment = Alignment.CenterVertically) { Title(tr("Чаты"), 46f, Modifier.weight(1f)); TinyRings(shelf) }; AnimatedVisibility(conn != Conn.Ready) { T(conn.label, 14f, l.sub) } }
        StoryShelf(shelf)
        if (!l.ash) FolderBar(pager, Modifier.padding(bottom = 6.dp))
        UpdateBar(); NowBar(Modifier.padding(top = 4.dp))
        HorizontalPager(pager, Modifier.weight(1f), beyondViewportPageCount = 1, key = { folders.getOrNull(it)?.id ?: it }, userScrollEnabled = folders.size > 1 && l.cfg.swipe == 0) { i -> folders.getOrNull(i)?.let { ChatList(it.id) } }
    }
}
/** Search field at the start of the list, scrolls away with it. */
@Composable private fun SearchPill() { val l = LocalLook.current; val s = remember(l.cfg.theme, l.cfg.panel) { if (l.pendant) HexShape(14.dp) else RoundedCornerShape(l.cfg.panel.dp) }; Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(46.dp).tap(tr("Поиск"), depth = .985f) { Nav.push(Page.Search) }.background(l.panel.copy(alpha = .8f), s).border(1.dp, l.line.copy(alpha = .5f), s).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) { I(Ic.Search, 20.dp, l.sub); Spacer(Modifier.width(12.dp)); T(tr("Поиск чатов"), 16f, l.sub) } }

@Composable fun ChatList(folder: Int, swipeRow: Boolean = LocalLook.current.cfg.swipe != 0 || Tg.folders.collectAsState().value.size < 2) {
    val lists by Tg.lists.collectAsState(); val chats = lists[folder].orEmpty(); val conn by Tg.conn.collectAsState(); val l = LocalLook.current; val state = rememberLazyListState(); var menu by remember { mutableStateOf<ChatUi?>(null) }; val open = Nav.chatId; val archived = if (folder == 0) lists[-1].orEmpty() else emptyList()
    LaunchedEffect(state) { snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (last, n) -> if (n > 0 && last >= n - 12) Tg.loadMore(folder) } }
    val action = if (l.cfg.swipe == 0) 1 else l.cfg.swipe
    LazyColumn(Modifier.fillMaxSize().clipToBounds(), state, contentPadding = PaddingValues(bottom = dockSpace())) {
        if (folder != -1) item(key = "search") { SearchPill() }
        if (archived.isNotEmpty()) item(key = "archive") { ChatRow(ChatUi(-1, tr("Архив"), archived.take(4).joinToString { it.title }, "", archived.count { it.unread > 0 }, true), icon = true, modifier = Modifier.animateItem()) { Nav.push(Page.Folder(-1, tr("Архив"))) } }
        items(chats, key = { it.id }, contentType = { 1 }) { c ->
            val row = @Composable { ChatRow(c, open == c.id, { menu = c }) { Nav.openRow(c) } }
            Box(Modifier.animateItem(placementSpec = soft())) { if (swipeRow) SwipeRow(action, c, folder, row) else row() } }
        if (chats.isEmpty()) item { T(if (conn == Conn.Ready || conn == Conn.Updating) tr("Здесь пока нет чатов.") else tr("Чаты появятся, когда будет связь. Если Telegram не открывается без прокси, добавь его: Настройки → Прокси."), 16f, l.sub, Modifier.padding(24.dp)) }
    }
    menu?.let { c -> ChatMenu(c, folder) { menu = null } }
}

@Composable private fun SwipeRow(action: Int, c: ChatUi, folder: Int, content: @Composable () -> Unit) {
    val l = LocalLook.current; val x = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current; var armed by remember { mutableStateOf(false) }
    BoxWithConstraints { val w = constraints.maxWidth.toFloat(); val (ico, name) = when (action) { 1 -> Ic.Archive to if (folder == -1) tr("Вернуть") else tr("В архив"); 2 -> Ic.Pin to if (c.pinned) tr("Открепить") else tr("Закрепить"); 3 -> (if (c.muted) Ic.Bell else Ic.Mute) to if (c.muted) tr("Включить") else tr("Без звука"); else -> Ic.Two to tr("Прочитано") }
        val z by animateFloatAsState(if (armed) 1.15f else .85f, bouncy(), label = "z")
        Row(Modifier.matchParentSize().graphicsLayer { alpha = (-x.value / (w * .12f)).coerceIn(0f, 1f) }.background(if (armed) l.accent else l.line).padding(end = 24.dp), Arrangement.End, Alignment.CenterVertically) { val k = if (armed) l.onAccent else l.text; T(name, 14.5f, k, weight = 500); Spacer(Modifier.width(12.dp)); I(ico, 25.dp, k, modifier = Modifier.scale(z)) }
        Box(Modifier.graphicsLayer { translationX = x.value }.then(if (x.value != 0f) Modifier.background(l.bg) else Modifier).hDrag(-1, c.id, onEnd = { v ->
            val go = armed || v < -2600f; armed = false
            scope.launch { if (go) { if (action == 1) x.animateTo(-w, slide()); when (action) { 1 -> Tg.archive(c.id, folder != -1); 2 -> Tg.togglePin(c.id, !c.pinned, folder); 3 -> Tg.setMuted(c.id, !c.muted); 4 -> Tg.markRead(c.id) } }; if (go && action == 1) { delay(1200); x.snapTo(0f) } else x.animateTo(0f, bouncy()) }
        }) { d -> scope.launch { x.snapTo((x.value + d * (if (-x.value > w * .3f) .45f else 1f)).coerceIn(-w * .55f, 0f)); val on = -x.value > w * .24f; if (on != armed) { armed = on; haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) } } }) { content() } }
}

@Composable private fun ChatMenu(c: ChatUi, folder: Int, close: () -> Unit) { var sure by remember { mutableStateOf(false) }; val red = Color(0xFFFF7A7F)
    Sheet(close) { Title(c.title, 24f, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        if (sure) { val group = c.kind == Kind.Group || c.kind == Kind.Channel; T(if (group) tr("Ты выйдешь из чата, и он пропадёт из списка.") else tr("Переписка удалится. Вернуть её будет нельзя."), 15f, LocalLook.current.sub, Modifier.padding(horizontal = 12.dp))
            if (group) GhostBtn(tr("Выйти"), Ic.Door, Modifier.fillMaxWidth(), red) { More.leave(c.id); close() } else { GhostBtn(tr("Удалить у меня"), Ic.Trash, Modifier.fillMaxWidth(), red) { More.clear(c.id, true, false); close() }; if (c.kind == Kind.Person) GhostBtn(tr("Удалить у обоих"), Ic.Trash, Modifier.fillMaxWidth(), red) { More.clear(c.id, true, true); close() } }
            GhostBtn(tr("Оставить"), Ic.Back, Modifier.fillMaxWidth()) { close() } }
        else { GhostBtn(if (c.pinned) tr("Открепить") else tr("Закрепить"), Ic.Pin, Modifier.fillMaxWidth()) { Tg.togglePin(c.id, !c.pinned, folder); close() }
            GhostBtn(if (c.muted) tr("Включить звук") else tr("Выключить звук"), if (c.muted) Ic.Bell else Ic.Mute, Modifier.fillMaxWidth()) { Tg.setMuted(c.id, !c.muted); close() }
            if (c.unread > 0 || c.markedUnread) GhostBtn(tr("Отметить прочитанным"), Ic.Two, Modifier.fillMaxWidth()) { Tg.markRead(c.id); close() }
            GhostBtn(if (folder == -1) tr("Вернуть из архива") else tr("Убрать в архив"), Ic.Archive, Modifier.fillMaxWidth()) { Tg.archive(c.id, folder != -1); close() }
            GhostBtn(tr("Профиль"), Ic.Info, Modifier.fillMaxWidth()) { close(); Nav.push(Page.Profile(c.id)) }
            GhostBtn(if (c.kind == Kind.Group || c.kind == Kind.Channel) tr("Выйти") else tr("Удалить чат"), Ic.Trash, Modifier.fillMaxWidth(), red) { sure = true } } }
}

@Composable fun rowHeight(): Dp { val l = LocalLook.current; val h = 74.dp * l.cfg.row + 19.dp * (l.cfg.rowLines - 1); if (!(l.pendant && l.cfg.onChain)) return h; val p = chainPeriod(l.cfg); return p * kotlin.math.ceil((h + 2.dp) / p).toFloat() }

@Composable fun ChatRow(c: ChatUi, selected: Boolean = false, onLong: (() -> Unit)? = null, icon: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val l = LocalLook.current; val h = rowHeight(); val ink = if (c.draft) Color(0xFFFF8A8E) else if (c.typing) (if (l.ash) Color.White else lerp(l.accent, Color.White, .5f)) else l.sub
    Box(modifier.fillMaxWidth().height(h).then(if (selected) Modifier.background(l.text.copy(alpha = .07f)) else Modifier).tap(c.title, onLong, .975f, onClick = onClick)) {
        if (l.pendant && l.cfg.onChain) { val w = chainWidth(l.cfg); Chain(Modifier.padding(start = 16.dp + 33.dp - w / 2).width(w).fillMaxHeight(), true) }
        Row(Modifier.fillMaxSize().padding(start = if (l.pendant) 16.dp else 20.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(if (icon) "" else c.title, c.pic, c.kind, (if (l.rim == Rim.Silver) 66.dp else 54.dp) * l.cfg.faceSize, c.online, if (c.ring > 0) Modifier.tap(tr("Истории")) { Stories.show(c.id) } else Modifier, if (icon) Ic.Archive else null, c.ring); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Name(c.title, 19f, c.badge, c.mark, Modifier.weight(1f, false)); if (c.muted && !icon) I(Ic.Mute, 15.dp, l.sub, tr("без звука"), Modifier.offset(x = 6.dp)) }
                Spacer(Modifier.height(2.dp)); T(c.preview, 14.5f, ink, lines = l.cfg.rowLines)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) { c.outRead?.let { I(if (it) Ic.Two else Ic.One, 15.dp, l.sub, if (it) tr("прочитано") else tr("отправлено")); Spacer(Modifier.width(4.dp)) }; T(c.time, 12.5f, l.sub) }
                Spacer(Modifier.height(5.dp))
                Row(Modifier.height(26.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { if (c.mentions > 0) I(Ic.At, 19.dp, l.text, tr("упоминание"))
                    if (c.unread > 0 || c.markedUnread) Unread(c.unread, c.muted) else if (c.pinned) I(Ic.Pin, 16.dp, l.sub, tr("закреплён")) }
            }
        }
        if (l.cfg.dividers) Box(Modifier.align(Alignment.BottomEnd).fillMaxWidth(.78f).height(1.dp).background(l.line.copy(alpha = .4f)))
    }
}

@Composable fun PeopleTab() {
    val all by Tg.contacts.collectAsState(); val l = LocalLook.current; val scope = rememberCoroutineScope(); var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Tg.loadContacts() }
    Column(Modifier.fillMaxSize()) { Head(tr("Контакты")); Field(q, { q = it }, tr("Имя"), Modifier.padding(horizontal = 18.dp), icon = Ic.Search)
        val list = remember(all, q) { all.filter { q.isBlank() || it.name.contains(q.trim(), true) } }
        LazyColumn(Modifier.weight(1f).clipToBounds(), contentPadding = PaddingValues(top = 10.dp, bottom = dockSpace())) {
            items(list, key = { it.userId }) { p -> PersonRow(p.name, p.status, p.pic, p.online, Modifier.animateItem(), badge = p.badge, mark = p.mark) { scope.launch { runCatching { Nav.open(Tg.chatWith(p.userId)) }.onFailure { Tg.toast.value = Tg.human(it) } } } }
            if (list.isEmpty()) item { T(if (q.isBlank()) tr("Здесь появятся контакты из твоего аккаунта Telegram.") else tr("Никого не нашлось."), 16f, l.sub, Modifier.padding(24.dp)) } } }
}
@Composable fun PersonRow(name: String, sub: String, pic: Pic?, online: Boolean, modifier: Modifier = Modifier, side: @Composable () -> Unit = {}, badge: Long = 0, mark: Int = 0, onClick: () -> Unit) = Row(modifier.fillMaxWidth().tap(name, depth = .975f, onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(name, pic, Kind.Person, 52.dp, online); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Name(name, 18f, badge, mark); if (sub.isNotBlank()) T(sub, 14f, LocalLook.current.sub, lines = 1) }; side() }

@Composable fun SearchPage(back: (() -> Unit)?) {
    var q by remember { mutableStateOf("") }; var res by remember { mutableStateOf<List<ChatUi>>(emptyList()) }; var busy by remember { mutableStateOf(false) }; val l = LocalLook.current; val f = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { delay(260); runCatching { f.requestFocus() } }
    LaunchedEffect(q) { if (q.isBlank()) { res = emptyList(); busy = false } else { busy = true; delay(300); res = Tg.search(q.trim()); busy = false } }
    Box(Modifier.fillMaxSize()) { Backdrop(Place.Plain); Column(Modifier.fillMaxSize().imePadding()) { Row(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (back != null) CompositionLocalProvider(LocalGlass provides null) { RoundBtn(Ic.Back, tr("Назад"), onClick = back) }; Field(q, { q = it }, tr("Чат, человек или @имя"), Modifier.weight(1f).focusRequester(f), icon = Ic.Search, ime = androidx.compose.ui.text.input.ImeAction.Search) }
        LazyColumn(Modifier.weight(1f).clipToBounds(), contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp)) {
            items(res, key = { it.id }) { c -> ChatRow(c, modifier = Modifier.animateItem()) { Nav.openRow(c) } }
            if (res.isEmpty()) item { T(if (q.isBlank()) tr("Ищет по твоим чатам, контактам и публичным каналам.") else if (busy) tr("Ищу…") else tr("Ничего не нашлось."), 16f, l.sub, Modifier.padding(24.dp)) } } } }
}

/** Header with a back button, glass on top of scrolling content. */
@Composable fun PageFrame(title: String, back: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val glass = rememberGlass(); val l = LocalLook.current; val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 78.dp; val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) { Box(Modifier.fillMaxSize().glassSource(glass, l.cfg.glass)) { Backdrop(Place.Plain); Box(Modifier.imePadding()) { content(PaddingValues(top = top, bottom = nav + 24.dp)) } }
        CompositionLocalProvider(LocalGlass provides glass) { Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { if (back != null) RoundBtn(Ic.Back, tr("Назад"), onClick = back)
            Box(Modifier.weight(1f, false).glass(if (l.pendant) HexShape(16.dp) else RoundedCornerShape(l.cfg.panel.dp), 24.dp, l.smoky).padding(horizontal = 22.dp, vertical = 9.dp)) { Title(title, 21f) }; Spacer(Modifier.weight(.001f)); actions() } } }
}

@Composable fun ArchivePage(p: Page.Folder, back: (() -> Unit)?) = PageFrame(p.title, back) { pad -> Box(Modifier.padding(top = pad.calculateTopPadding())) { ChatList(p.id, true) } }

@Composable fun TopicsPage(p: Page.Topics, back: (() -> Unit)?) { var list by remember { mutableStateOf<List<TopicUi>?>(null) }; val l = LocalLook.current; val pulse by Tg.pulse.collectAsState()
    LaunchedEffect(p.chat, pulse) { list = More.topics(p.chat) }
    PageFrame(p.title, back, { RoundBtn(Ic.Info, tr("Профиль")) { Nav.push(Page.Profile(p.chat)) } }) { pad -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
        items(list.orEmpty(), key = { it.id }) { t -> Row(Modifier.animateItem().fillMaxWidth().tap(t.title, depth = .975f) { Nav.open(p.chat, t.id) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(if (l.pendant) GemShape else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)).background(if (l.ash) Color(0xFF3A3A3A) else lerp(Color(0xFF000000 or t.color.toLong()), l.bg, .35f)), Alignment.Center) { Title(t.title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "#", 20f, color = Color.White) }
            Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Title(t.title, 18f); T(t.preview, 14.5f, l.sub, lines = 1) }; Column(horizontalAlignment = Alignment.End) { T(t.time, 12.5f, l.sub); if (t.unread > 0) Unread(t.unread, false) else if (t.pinned) I(Ic.Pin, 16.dp, l.sub) } } }
        if (list == null) item { T(tr("Загружаю темы…"), 16f, l.sub, Modifier.padding(24.dp)) } } }
}

@Composable fun NewChatPage(channel: Boolean, back: (() -> Unit)?) { val all by Tg.contacts.collectAsState(); val l = LocalLook.current; val scope = rememberCoroutineScope(); var name by remember { mutableStateOf("") }; var about by remember { mutableStateOf("") }; val picked = remember { mutableStateListOf<Long>() }; var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Tg.loadContacts() }
    PageFrame(if (channel) tr("Новый канал") else tr("Новая группа"), back) { pad -> Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding()).padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp)) {
        Field(name, { name = it }, tr("Название")); if (channel) Field(about, { about = it }, tr("Описание, если нужно"))
        if (!channel) LazyColumn(Modifier.weight(1f)) { items(all, key = { it.userId }) { p -> val on = p.userId in picked; PersonRow(p.name, p.status, p.pic, p.online, side = { Tick(on, picked.indexOf(p.userId) + 1) }) { if (on) picked -= p.userId else picked += p.userId } } } else Spacer(Modifier.weight(1f))
        MainBtn(if (busy) tr("Создаю…") else if (channel) tr("Создать канал") else tr("Создать группу"), enabled = !busy && name.isNotBlank() && (channel || picked.isNotEmpty())) { busy = true; scope.launch { try { Nav.open(if (channel) More.newChannel(name.trim(), about.trim()) else More.newGroup(name.trim(), picked.toList())) } catch (e: Exception) { Tg.toast.value = Tg.human(e) } finally { busy = false } } } } }
}
/** Round selection mark with its number. */
@Composable fun Tick(on: Boolean, n: Int = 0) { val l = LocalLook.current; val z by animateFloatAsState(if (on) 1f else 0f, bouncy(), label = "t")
    Box(Modifier.size(27.dp).border(1.6.dp, Color.White.copy(alpha = .8f), CircleShape), Alignment.Center) { Box(Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z }.background(if (l.ash) Color.White else l.accent, CircleShape), Alignment.Center) { if (n > 0) T("${n}", 13.5f, l.onAccent, weight = 600) else I(Ic.One, 17.dp, l.onAccent) } } }
