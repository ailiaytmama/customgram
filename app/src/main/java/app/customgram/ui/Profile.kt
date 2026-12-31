package app.customgram.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.launch

/** Card that groups rows. */
@Composable fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) { val l = LocalLook.current; val s = cardShape(); Column(modifier.fillMaxWidth().background(l.panel.copy(alpha = .72f), s).then(if (l.pendant) Modifier.border(1.2.dp, Steel, s) else Modifier).padding(vertical = 6.dp), content = content) }
@Composable fun Item(title: String, icon: ImageVector? = null, sub: String? = null, value: String? = null, color: Color = LocalLook.current.text, onClick: (() -> Unit)? = null) { val l = LocalLook.current
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.tap(title, depth = .98f, onClick = onClick) else Modifier).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) { if (icon != null) { I(icon, 23.dp, color); Spacer(Modifier.width(16.dp)) }; Column(Modifier.weight(1f)) { T(title, 16f, color); if (!sub.isNullOrBlank()) T(sub, 13.5f, l.sub) }; if (value != null) { Spacer(Modifier.width(10.dp)); T(value, 14.5f, l.sub, lines = 1) }; if (onClick != null && icon != null && color == l.text) { Spacer(Modifier.width(6.dp)); I(Ic.Next, 16.dp, l.sub.copy(alpha = .7f)) } } }

@Composable fun ProfilePage(chat: Long, back: (() -> Unit)?) {
    val l = LocalLook.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var tick by remember { mutableIntStateOf(0) }; val p by produceState<ProfileUi?>(null, chat, tick) { value = More.profile(chat) }; val people by produceState<List<MemberUi>>(emptyList(), p?.hasMembers) { if (p?.hasMembers == true) value = More.members(chat) }
    var tab by remember { mutableIntStateOf(0) }; val media = remember { mutableStateMapOf<Int, List<MsgUi>>() }; val next = remember { mutableStateMapOf<Int, Long>() }; var sure by remember { mutableStateOf(false) }
    suspend fun more(t: Int) { val from = next[t]; if (from == 0L) return; val (m, n) = More.shared(chat, t, from ?: 0); media[t] = (media[t].orEmpty() + m).distinctBy { it.id }; next[t] = if (m.isEmpty()) 0L else n }
    LaunchedEffect(tab) { if (media[tab] == null) more(tab) }; val grid = rememberLazyGridState(); LaunchedEffect(tab) { snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to grid.layoutInfo.totalItemsCount }.collect { (a, n) -> if (n > 6 && a > n - 9 && media[tab] != null) more(tab) } }
    PageFrame("Профиль", back) { pad -> LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), grid, PaddingValues(start = 14.dp, end = 14.dp, top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        fun wide(k: String, c: @Composable () -> Unit) = item(key = k, span = { GridItemSpan(3) }) { c() }
        val u = p ?: return@LazyVerticalGrid
        wide("head") { Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) { Avatar(u.title, u.big ?: u.pic, u.kind, 132.dp); Spacer(Modifier.height(12.dp)); Title(u.title, 28f, lines = 2); T(u.status, 15f, l.sub); Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { listOf(Triple(Ic.Chat, "Написать") { Nav.open(chat) }, Triple(if (u.muted) Ic.Bell else Ic.Mute, if (u.muted) "Включить" else "Без звука") { Tg.setMuted(chat, !u.muted); scope.launch { kotlinx.coroutines.delay(300); tick++ }; Unit }, Triple(Ic.Share, "Поделиться") { if (u.link.isBlank()) Tg.toast.value = "У этого чата нет ссылки" else runCatching { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, u.link), null)) }; Unit }).forEach { (i, t, f) -> Column(Modifier.width(96.dp).tap(t, onClick = f).background(l.panel.copy(alpha = .8f), cardShape()).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { I(i, 24.dp); Spacer(Modifier.height(5.dp)); T(t, 12.5f, l.sub, lines = 1) } } } } }
        if (u.phone.isNotBlank() || u.username.isNotBlank() || u.about.isNotBlank() || u.link.isNotBlank()) wide("info") { Card(Modifier.padding(bottom = 10.dp)) { if (u.about.isNotBlank()) Item(u.about, sub = if (u.kind == Kind.Person) "О себе" else "Описание"); if (u.phone.isNotBlank()) Item(u.phone, sub = "Телефон"); if (u.username.isNotBlank()) Item("@" + u.username, sub = "Имя пользователя") else if (u.link.isNotBlank()) Item(u.link, sub = "Ссылка") } }
        if (people.isNotEmpty()) wide("people") { var all by remember { mutableStateOf(false) }; Card(Modifier.padding(bottom = 10.dp).animateContentSize(soft())) { Item("Участники", Ic.People, value = "${people.size}"); (if (all) people else people.take(5)).forEach { m -> PersonRow(m.name, m.role?.let { "$it, ${m.status}" } ?: m.status, m.pic, m.online) { scope.launch { runCatching { Nav.push(Page.Profile(Tg.chatWith(m.id))) } } } }; if (people.size > 5) Item(if (all) "Свернуть" else "Показать всех", onClick = { all = !all }) } }
        wide("tabs") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { listOf("Медиа", "Файлы", "Ссылки", "Голосовые", "GIF").forEachIndexed { i, t -> Chip(t, tab == i) { tab = i } } } }
        val list = media[tab]; if (tab == 0 || tab == 4) items(list.orEmpty(), key = { it.id }) { m -> val at = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }; MediaTile(m, Modifier.animateItem().aspectRatio(1f), 8.dp) }
        else items(list.orEmpty(), key = { it.id }, span = { GridItemSpan(3) }) { m -> Box(Modifier.animateItem().fillMaxWidth().background(l.panel.copy(alpha = .6f), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) { Column { if (m.body is Body.None) m.spans.filter { it.kind == "a" }.forEach { s -> T(s.url.orEmpty(), 15f, modifier = Modifier.tap("Открыть ссылку", depth = .98f) { link(ctx, s.url!!) }.padding(vertical = 5.dp), lines = 2) } else BodyView(m, l.text, l.sub, 300.dp); T(TextOf.shortDate(m.date), 12f, l.sub) } } }
        if (list?.isEmpty() == true) wide("none") { T("Здесь пока пусто.", 15f, l.sub, Modifier.padding(14.dp)) }
        wide("end") { Card(Modifier.padding(top = 16.dp)) { val red = Color(0xFFFF7A7F); if (u.userId != 0L && u.kind != Kind.Saved) Item(if (u.blocked) "Разблокировать" else "Заблокировать", Ic.Block, color = if (u.blocked) l.text else red) { More.block(u.userId, !u.blocked); scope.launch { kotlinx.coroutines.delay(400); tick++ } }; if (u.canLeave) Item(if (u.kind == Kind.Channel) "Отписаться" else "Выйти из группы", Ic.Door, color = red) { sure = true } } }
    } }
    if (sure) Sheet({ sure = false }) { Title("Выйти из «${p?.title}»?", 23f, Modifier.padding(12.dp), lines = 2); GhostBtn("Выйти", Ic.Door, Modifier.fillMaxWidth(), Color(0xFFFF7A7F)) { sure = false; More.leave(chat); Nav.home() }; GhostBtn("Остаться", Ic.Back, Modifier.fillMaxWidth()) { sure = false } }
}
