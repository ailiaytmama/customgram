package app.customgram.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

object Nav {
    val tab = MutableStateFlow(Tab.Chats)
    val chat = MutableStateFlow(0L)
    val pendingChat = MutableStateFlow(0L)
    val pendingProxy = MutableStateFlow<String?>(null)
    fun open(id: Long) { Tg.openChat(id); chat.value = id }
    fun close() { chat.value = 0L; VoicePlayer.stop(); Tg.closeChat() }
}

@Composable fun Root() {
    val cfg by Style.cfg.collectAsState(); val look = remember(cfg) { lookOf(cfg) }; val auth by Tg.auth.collectAsState(); val ctx = LocalContext.current
    val toast by Tg.toast.collectAsState()
    LaunchedEffect(toast) { toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); Tg.toast.value = null } }
    CompositionLocalProvider(LocalLook provides look, LocalContentColor provides look.text) { MaterialTheme(darkColorScheme(primary = look.accent, surface = look.panel, background = look.bg)) {
        Surface(color = look.bg, contentColor = look.text) { if (auth == Auth.Ready) Main() else AuthScreen(auth) }
        val link by Nav.pendingProxy.collectAsState()
        link?.let { ProxyConfirm(it) { Nav.pendingProxy.value = null } }
    } }
}

@Composable fun Main() {
    val chat by Nav.chat.collectAsState(); val pending by Nav.pendingChat.collectAsState(); val tab by Nav.tab.collectAsState()
    LaunchedEffect(pending) { if (pending != 0L) { Nav.open(pending); Nav.pendingChat.value = 0L } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) { delay(1200); runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
    val look = LocalLook.current
    BackHandler(chat != 0L) { Nav.close() }
    BackHandler(chat == 0L && tab != Tab.Chats) { Nav.tab.value = Tab.Chats }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(.44f).fillMaxHeight()) { Home() }
            Box(Modifier.width(1.dp).fillMaxHeight().background(look.line.copy(alpha = .6f)))
            Box(Modifier.weight(.56f).fillMaxHeight()) { if (chat != 0L) key(chat) { ChatScreen(false) } else { Backdrop(Place.Chat); Box(Modifier.fillMaxSize().padding(24.dp), Alignment.BottomCenter) { T("Выбери чат слева", 16f, look.sub, Modifier.navigationBarsPadding()) } } }
        } else { Box(Modifier.fillMaxSize()) { if (chat == 0L) Home() else key(chat) { ChatScreen(true) } } }
    }
}

@Composable fun Home() {
    val tab by Nav.tab.collectAsState(); val l = LocalLook.current; val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp
    Box(Modifier.fillMaxSize()) {
        Backdrop(if (tab == Tab.Chats) Place.List else Place.Plain)
        Column(Modifier.fillMaxSize()) {
            Crossfade(tab, Modifier.weight(1f), label = "tab") { t -> when (t) { Tab.Chats -> ChatsTab(); Tab.People -> PeopleTab(); Tab.Search -> SearchTab(); Tab.Style -> StyleTab() } }
            if (!ime) { if (tab == Tab.Chats && l.ash) FolderBar(Modifier.padding(bottom = 16.dp, end = 104.dp)); Dock(tab, { Nav.tab.value = it }) { Nav.tab.value = Tab.People } }
        }
    }
}

@Composable private fun FolderBar(modifier: Modifier) { val f by Tg.folders.collectAsState(); val s by Tg.folder.collectAsState(); Folders(f, s, modifier) { Tg.selectFolder(it) } }

@Composable fun Head(title: String) { val conn by Tg.conn.collectAsState(); val l = LocalLook.current
    Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 12.dp)) { Title(title, 42f); if (conn != Conn.Ready) T(conn.label, 14f, l.sub) } }

@Composable fun ChatsTab() {
    val chats by Tg.chats.collectAsState(); val conn by Tg.conn.collectAsState(); val l = LocalLook.current; val state = rememberLazyListState(); var menu by remember { mutableStateOf<ChatUi?>(null) }; val folder by Tg.folder.collectAsState(); val open by Nav.chat.collectAsState()
    LaunchedEffect(folder) { state.scrollToItem(0) }
    LaunchedEffect(state) { snapshotFlow { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount }.collect { (last, n) -> if (n > 0 && last >= n - 12) Tg.loadMore() } }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().padding(start = 24.dp, end = 24.dp, top = if (l.ash) 96.dp else 20.dp, bottom = if (l.ash) 8.dp else 14.dp)) { Title("Чаты", 46f); if (conn != Conn.Ready) T(conn.label, 14f, l.sub) }
        if (!l.ash) FolderBar(Modifier.padding(bottom = 4.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth().clipToBounds(), state, contentPadding = PaddingValues(bottom = if (l.pendant) 26.dp else 10.dp)) {
            items(chats, key = { it.id }) { c -> ChatRow(c, open == c.id, { menu = c }) { Nav.open(c.id) } }
            if (chats.isEmpty()) item { T(if (conn == Conn.Ready || conn == Conn.Updating) "Здесь пока нет чатов." else "Чаты появятся, когда будет связь. Если Telegram не открывается без прокси, добавь его: Стиль → Прокси.", 16f, l.sub, Modifier.padding(24.dp)) }
        }
    }
    menu?.let { c -> Sheet({ menu = null }) { Title(c.title, 22f, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
        GhostBtn(if (c.pinned) "Открепить" else "Закрепить", Ic.Pin, Modifier.fillMaxWidth()) { Tg.togglePin(c.id, !c.pinned); menu = null }
        GhostBtn(if (c.muted) "Включить звук" else "Выключить звук", if (c.muted) Ic.Bell else Ic.Mute, Modifier.fillMaxWidth()) { Tg.setMuted(c.id, !c.muted); menu = null }
        if (c.unread > 0 || c.markedUnread) GhostBtn("Отметить прочитанным", Ic.Two, Modifier.fillMaxWidth()) { Tg.markRead(c.id); menu = null } } }
}

@Composable fun rowHeight(): Dp { val l = LocalLook.current; if (!(l.pendant && l.cfg.onChain)) return 74.dp; val p = chainPeriod(l.cfg); return p * kotlin.math.ceil(76.dp / p).toFloat() }

@OptIn(ExperimentalFoundationApi::class)
@Composable fun ChatRow(c: ChatUi, selected: Boolean = false, onLong: () -> Unit = {}, onClick: () -> Unit) {
    val l = LocalLook.current; val h = rowHeight(); val ink = if (c.typing) (if (l.ash) Color.White else lerp(l.accent, Color.White, .5f)) else l.sub
    Box(Modifier.fillMaxWidth().height(h).then(if (selected) Modifier.background(l.text.copy(alpha = .07f)) else Modifier).combinedClickable(onLongClick = onLong, onLongClickLabel = "Действия с чатом", onClick = onClick)) {
        if (l.pendant && l.cfg.onChain) { val w = chainWidth(l.cfg); Chain(Modifier.padding(start = 16.dp + 33.dp - w / 2).width(w).fillMaxHeight(), true) }
        Row(Modifier.fillMaxSize().padding(start = if (l.pendant) 16.dp else 20.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(c.title, c.pic, c.kind, if (l.pendant) 66.dp else 54.dp, c.online); Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Title(c.title, 19f, Modifier.weight(1f, false)); if (c.muted) I(Ic.Mute, 15.dp, l.sub, "без звука", Modifier.padding(start = 0.dp).offset(x = 6.dp)) }
                Spacer(Modifier.height(2.dp)); T(c.preview, 14.5f, ink, lines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) { c.outRead?.let { I(if (it) Ic.Two else Ic.One, 15.dp, l.sub, if (it) "прочитано" else "отправлено"); Spacer(Modifier.width(4.dp)) }; T(c.time, 12.5f, l.sub) }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.height(26.dp), Alignment.CenterEnd) { if (c.unread > 0 || c.markedUnread) Unread(c.unread, c.muted) else if (c.pinned) I(Ic.Pin, 16.dp, l.sub, "закреплён") }
            }
        }
    }
}

@Composable fun PeopleTab() {
    val all by Tg.contacts.collectAsState(); val l = LocalLook.current; val scope = rememberCoroutineScope(); var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { Tg.loadContacts() }
    Column(Modifier.fillMaxSize()) { Head("Контакты"); Field(q, { q = it }, "Имя", Modifier.padding(horizontal = 18.dp), icon = Ic.Search)
        val list = all.filter { q.isBlank() || it.name.contains(q.trim(), true) }
        LazyColumn(Modifier.weight(1f).clipToBounds(), contentPadding = PaddingValues(top = 10.dp, bottom = 26.dp)) {
            items(list, key = { it.userId }) { p -> Row(Modifier.fillMaxWidth().tap { scope.launch { runCatching { Nav.open(Tg.chatWith(p.userId)) }.onFailure { Tg.toast.value = Tg.human(it) } } }.padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.name, p.pic, Kind.Person, 52.dp, p.online); Spacer(Modifier.width(14.dp)); Column { Title(p.name, 18f); T(p.status, 14f, l.sub, lines = 1) } } }
            if (list.isEmpty()) item { T(if (q.isBlank()) "Здесь появятся контакты из твоего аккаунта Telegram." else "Никого не нашлось.", 16f, l.sub, Modifier.padding(24.dp)) } } }
}

@Composable fun SearchTab() {
    var q by remember { mutableStateOf("") }; var res by remember { mutableStateOf<List<ChatUi>>(emptyList()) }; var busy by remember { mutableStateOf(false) }; val l = LocalLook.current
    LaunchedEffect(q) { if (q.isBlank()) { res = emptyList(); busy = false } else { busy = true; delay(300); res = Tg.search(q.trim()); busy = false } }
    Column(Modifier.fillMaxSize()) { Head("Поиск"); Field(q, { q = it }, "Чат, человек или @имя", Modifier.padding(horizontal = 18.dp), icon = Ic.Search, ime = androidx.compose.ui.text.input.ImeAction.Search)
        LazyColumn(Modifier.weight(1f).clipToBounds(), contentPadding = PaddingValues(top = 10.dp, bottom = 26.dp)) {
            items(res, key = { it.id }) { c -> ChatRow(c) { Nav.open(c.id) } }
            if (res.isEmpty()) item { T(if (q.isBlank()) "Ищет по твоим чатам, контактам и публичным каналам." else if (busy) "Ищу…" else "Ничего не нашлось.", 16f, l.sub, Modifier.padding(24.dp)) } } }
}
