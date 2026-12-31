package app.customgram.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

sealed interface Page {
    data class Chat(val id: Long, val topic: Int = 0) : Page
    data class Topics(val chat: Long, val title: String) : Page
    data class Profile(val chat: Long) : Page
    data class Folder(val id: Int, val title: String) : Page
    data class Prefs(val what: String) : Page
    data class New(val channel: Boolean) : Page
    data object Search : Page
}

/** Screens above the tabs. Each entry carries its own slide progress, so a finger can hold it anywhere. */
object Nav {
    class Entry(val page: Page) { val p = Animatable(0f); var closing by mutableStateOf(false) }
    val tab = MutableStateFlow(Tab.Chats)
    val stack = mutableStateListOf<Entry>()
    val pendingChat = MutableStateFlow(0L)
    val pendingProxy = MutableStateFlow<String?>(null)
    /** Two columns on an unfolded screen: pages replace each other without sliding over the list. */
    var wide = false
    lateinit var scope: CoroutineScope
    val chatId: Long get() = (stack.lastOrNull { it.page is Page.Chat && !it.closing }?.page as? Page.Chat)?.id ?: 0L

    fun push(p: Page) { stack += Entry(p) }
    /** The conversation is loaded and laid out first and only then slides in, so the movement itself has nothing heavy to do. */
    fun open(id: Long, topic: Int = 0) {
        if (stack.lastOrNull()?.page == Page.Chat(id, topic)) return
        scope.launch {
            val old = stack.toList(); Tg.openChat(id, topic)
            withTimeoutOrNull(160) { Tg.open.first { it != null && it.id == id && it.ready } }
            val e = Entry(Page.Chat(id, topic)); if (wide) { stack.clear(); e.p.snapTo(1f); stack += e; return@launch }
            stack += e; snapshotFlowDone(e); stack.removeAll(old.filter { it.page !is Page.Topics }.toSet())
        }
    }
    private suspend fun snapshotFlowDone(e: Entry) { snapshotFlow { e.p.value }.first { it > .995f } }
    fun openRow(c: ChatUi) { if (c.forum) push(Page.Topics(c.id, c.title)) else open(c.id) }
    fun close(e: Entry, velocity: Float = 0f) { if (e.closing) return; e.closing = true
        scope.launch { if (!wide) e.p.animateTo(0f, slide(), -velocity / 1200f); stack.remove(e); if (e.page is Page.Chat && stack.none { it.page is Page.Chat }) Tg.closeChat() } }
    fun back() { stack.lastOrNull { !it.closing }?.let { close(it) } }
    /** Runs [f] now and each time the person returns from a page. */
    suspend fun stackChanges(f: suspend () -> Unit) { snapshotFlow { stack.isEmpty() }.collect { if (it) f() } }
    fun home() { stack.toList().forEach { close(it) } }
}

private var held: List<android.graphics.drawable.Drawable> = emptyList()
@Composable fun Root() {
    val cfg by Style.cfg.collectAsState(); val look = remember(cfg) { lookOf(cfg) }; val auth by Tg.auth.collectAsState(); val ctx = LocalContext.current; val toast by Tg.toast.collectAsState()
    Nav.scope = rememberCoroutineScope()
    LaunchedEffect(toast) { toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); Tg.toast.value = null } }
    LaunchedEffect(Unit) { if (Build.FINGERPRINT != "robolectric") { delay(4000); Updates.checkQuietly(ctx) } }
    // Pictures of the theme are decoded in advance and held, so rows never wait for them while scrolling.
    LaunchedEffect(cfg.theme, cfg.stone) { val ids = when (cfg.theme) { Theme.Pendant -> listOf(app.customgram.R.drawable.ring, app.customgram.R.drawable.gem_metal, cfg.stone.gem(), cfg.stone.pend(), app.customgram.R.drawable.chain, app.customgram.R.drawable.neck_chain, app.customgram.R.drawable.pend_metal, app.customgram.R.drawable.play_disc_s); Theme.Ash -> listOf(app.customgram.R.drawable.street, app.customgram.R.drawable.street_blur, app.customgram.R.drawable.cig_filter, app.customgram.R.drawable.cig_paper, app.customgram.R.drawable.ash_tip, app.customgram.R.drawable.play_vinyl_s, app.customgram.R.drawable.play_label_s); else -> emptyList() }
        held = withContext(Dispatchers.IO) { ids.mapNotNull { runCatching { ctx.resources.getDrawable(it, null) }.getOrNull() } } }
    LaunchedEffect(look.bg) { (ctx as? android.app.Activity)?.window?.let { w -> androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = look.light; isAppearanceLightNavigationBars = look.light } } }
    LaunchedEffect(cfg.theme, look.bar) { if (look.bar == Bar.Cigarette || cfg.theme == Theme.Ash) withContext(Dispatchers.Default) { loadArt(ctx) } }
    CompositionLocalProvider(LocalLook provides look, LocalContentColor provides look.text) { MaterialTheme(darkColorScheme(primary = look.accent, surface = look.panel, background = look.bg)) {
        Surface(color = look.bg, contentColor = look.text) { AnimatedContent(auth == Auth.Ready, transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(250)) }, label = "auth") { if (it) Main() else AuthScreen(auth) }; ViewerHost(); if (auth == Auth.Ready) { PlayerHost(); StoryHost(); StoryMakerHost() }; BeatHost(); ThemeAsk() }
        val link by Nav.pendingProxy.collectAsState(); link?.let { ProxyConfirm(it) { Nav.pendingProxy.value = null } }
    } }
}

@Composable fun Main() {
    val pending by Nav.pendingChat.collectAsState(); val tab by Nav.tab.collectAsState(); val look = LocalLook.current
    LaunchedEffect(pending) { if (pending != 0L) { Nav.open(pending); Nav.pendingChat.value = 0L } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) { delay(1500); runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) } } }
    BackHandler(Nav.stack.isEmpty() && tab != Tab.Chats) { Nav.tab.value = Tab.Chats }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp; Nav.wide = wide
        if (wide) Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(.44f).fillMaxHeight()) { Home() }
            Box(Modifier.width(1.dp).fillMaxHeight().background(look.line.copy(alpha = .6f)))
            Box(Modifier.weight(.56f).fillMaxHeight()) {
                AnimatedContent(Nav.stack.lastOrNull(), transitionSpec = { (fadeIn(tween(220)) + scaleIn(soft(), .97f)) togetherWith fadeOut(tween(120)) }, label = "pane") { e ->
                    if (e == null) { Backdrop(Place.Chat); Box(Modifier.fillMaxSize().padding(24.dp), Alignment.BottomCenter) { T(tr("Выбери чат слева"), 16f, look.sub, Modifier.navigationBarsPadding()) } }
                    else { BackHandler(!e.closing) { Nav.close(e) }; PageView(e.page, if (e.page is Page.Chat && Nav.stack.size < 2) null else ({ Nav.close(e) })) } } }
        } else {
            Box(Modifier.fillMaxSize().under { Nav.stack.firstOrNull()?.p?.value ?: 0f }) { Home() }
            Nav.stack.forEachIndexed { i, e -> key(e) { val next = Nav.stack.getOrNull(i + 1)
                Box(Modifier.fillMaxSize().under { next?.p?.value ?: 0f }) { SlidePage(e, next == null || next.closing) { PageView(e.page) { Nav.close(e) } } } } }
        }
    }
}

@Composable private fun PageView(p: Page, back: (() -> Unit)?) = when (p) {
    is Page.Chat -> ChatScreen(p.id, back)
    is Page.Topics -> TopicsPage(p, back)
    is Page.Profile -> ProfilePage(p.chat, back)
    is Page.Folder -> ArchivePage(p, back)
    is Page.Prefs -> PrefsPage(p.what, back)
    is Page.New -> NewChatPage(p.channel, back)
    is Page.Search -> SearchPage(back)
}

@Composable fun Home() {
    val tab by Nav.tab.collectAsState(); val l = LocalLook.current; val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding() > 0.dp; val glass = rememberGlass(); var compose by remember { mutableStateOf(false) }
    val pager = androidx.compose.foundation.pager.rememberPagerState { Tg.folders.value.size }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glassSource(glass, l.cfg.glass)) {
            val b by animateFloatAsStateSoft(if (tab == Tab.Chats) 1f else 0f); if (b < 1f) Backdrop(Place.Plain); if (b > 0f) Backdrop(Place.List, Modifier.fillMaxSize().graphicsLayer { alpha = b })
            AnimatedContent(tab, transitionSpec = { val d = if (targetState.ordinal > initialState.ordinal) 1 else -1; (slideInHorizontally(soft()) { it / 5 * d } + fadeIn(tween(180))) togetherWith (slideOutHorizontally(soft()) { -it / 5 * d } + fadeOut(tween(110))) }, label = "tab") { t ->
                when (t) { Tab.Chats -> ChatsTab(pager); Tab.People -> PeopleTab(); Tab.Prefs -> PrefsTab(); Tab.Me -> MyProfile() } }
            // Rows fade out under the dock instead of fighting with it.
            if (!ime) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(dockSpace()).background(Brush.verticalGradient(0f to Color.Transparent, .34f to l.bg.copy(alpha = .84f), .6f to l.bg.copy(alpha = .96f), 1f to l.bg)))
        }
        CompositionLocalProvider(LocalGlass provides glass) {
            AnimatedVisibility(!ime, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(soft()) { it }, exit = slideOutVertically(tween(140)) { it }) { Column {
                if (tab == Tab.Chats && l.ash) FolderBar(pager, Modifier.padding(bottom = 10.dp)); Dock(tab, onTab = { Nav.tab.value = it }) { compose = true } } }
        }
    }
    if (compose) Sheet({ compose = false }) { Title(tr("Новое сообщение"), 26f, Modifier.padding(12.dp))
        GhostBtn(tr("Написать контакту"), Ic.People, Modifier.fillMaxWidth()) { compose = false; Nav.tab.value = Tab.People }; GhostBtn(tr("Создать группу"), Ic.Chat, Modifier.fillMaxWidth()) { compose = false; Nav.push(Page.New(false)) }; GhostBtn(tr("Создать канал"), Ic.Megaphone, Modifier.fillMaxWidth()) { compose = false; Nav.push(Page.New(true)) } }
}
@Composable fun animateFloatAsStateSoft(v: Float) = androidx.compose.animation.core.animateFloatAsState(v, tween(260), label = "f")
