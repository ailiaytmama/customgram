package app.customgram.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.customgram.App
import app.customgram.core.*
import kotlinx.coroutines.*
import java.io.File

private val red = Color(0xFFFF7A7F)
@Composable private fun rememberDo(): (suspend () -> Unit) -> Unit { val s = rememberCoroutineScope(); return { f -> s.launch { try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { Tg.toast.value = Tg.human(e) } } } }
private fun go(p: String): () -> Unit = { Nav.push(Page.Prefs(p)) }

@Composable fun PrefsTab() { val me by produceState<MeUi?>(null) { Nav.stackChanges { value = More.me() } }; val l = LocalLook.current; var proxy by remember { mutableStateOf(false) }; var out by remember { mutableStateOf(false) }; val px by Tg.proxies.collectAsState(); LaunchedEffect(Unit) { Tg.loadProxies() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { Head("Настройки")
        Column(Modifier.padding(horizontal = 14.dp).padding(bottom = dockSpace()), Arrangement.spacedBy(12.dp)) {
            Card { Row(Modifier.fillMaxWidth().tap("Изменить профиль", depth = .98f, onClick = go("me")).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { val name = me?.let { "${it.first} ${it.last}".trim() } ?: Tg.me.collectAsState().value; Avatar(name, me?.pic, Kind.Person, 68.dp); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Title(name, 23f); T(me?.phone.orEmpty() + if (me?.username.isNullOrBlank()) "" else ", @" + me?.username, 14f, l.sub, lines = 1) }; I(Ic.Pen, 21.dp, l.sub) } }
            Card { Item("Стиль", Ic.Brush, "Темы, стекло, эффекты", l.cfg.theme.title, onClick = go("style")); Item("Чаты", Ic.Chat, "Свайпы, папки, размер текста", onClick = go("chats")) }
            Card { Item("Уведомления", Ic.Bell, onClick = go("notify")); Item("Конфиденциальность", Ic.Lock, "Кто видит номер, фото и время захода", onClick = go("privacy")); Item("Устройства", Ic.Phone2, onClick = go("devices")); Item("Данные и память", Ic.Data, onClick = go("data")); Item("Прокси", Ic.Link, value = px.firstOrNull { it.enabled }?.let { it.ping ?: "проверяю" } ?: "выключен") { proxy = true } }
            Card { val up by Updates.state.collectAsState(); Item("Обновления", Ic.Flip, value = when (val x = up) { is Up.Found -> "есть ${x.r.version}"; is Up.Loading -> "${(x.done * 100).toInt()}%"; is Up.Ready -> "готово"; else -> App.VERSION }, onClick = go("update")); Item("Избранное", Ic.Save) { val id = Tg.meId(); if (id != 0L) Nav.scope.launch { runCatching { Nav.open(Tg.chatWith(id)) } } }; Item("Выйти из аккаунта", Ic.Door, color = red) { out = true } }
            T("Customgram ${App.VERSION}. Неофициальный клиент: работает через Telegram API и входит в экосистему Telegram.", 13f, l.sub, Modifier.padding(horizontal = 14.dp)) } }
    if (proxy) ProxySheet { proxy = false }
    if (out) Sheet({ out = false }) { Title("Выйти из аккаунта?", 23f, Modifier.padding(12.dp)); T("Переписка останется в Telegram, а с этого телефона удалится.", 15f, l.sub, Modifier.padding(horizontal = 12.dp)); GhostBtn("Выйти", Ic.Door, Modifier.fillMaxWidth(), red) { out = false; Nav.home(); Nav.tab.value = Tab.Chats; Tg.logOut() }; GhostBtn("Остаться", Ic.One, Modifier.fillMaxWidth()) { out = false } } }

@Composable fun PrefsPage(what: String, back: (() -> Unit)?) = when { what == "style" -> StylePage(back); what == "me" -> MePage(back); what == "chats" -> ChatsPrefs(back); what == "notify" -> NotifyPrefs(back); what == "privacy" -> PrivacyPrefs(back); what == "blocked" -> BlockedPrefs(back); what == "devices" -> DevicePrefs(back); what == "data" -> DataPrefs(back); what == "folders" -> FolderPrefs(back); what == "update" -> UpdatePage(back); what.startsWith("folder:") -> FolderEditor(what.removePrefix("folder:").toInt(), back); else -> {} }
@Composable private fun Page1(title: String, back: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = PageFrame(title, back) { pad -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp), content = content) }
@Composable private fun Note(s: String) = T(s, 13.5f, LocalLook.current.sub, Modifier.padding(horizontal = 14.dp))
@Composable private fun Pad(content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(horizontal = 18.dp), content = content)

@Composable private fun MePage(back: (() -> Unit)?) { val run = rememberDo(); val ctx = LocalContext.current; var me by remember { mutableStateOf<MeUi?>(null) }; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var bio by remember { mutableStateOf("") }; var nick by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    fun load(m: MeUi?) { me = m; m?.let { a = it.first; b = it.last; bio = it.bio; nick = it.username } }; LaunchedEffect(Unit) { load(More.me()) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) run { val f = withContext(Dispatchers.IO) { val f = File(ctx.filesDir, "out/${System.nanoTime()}.jpg").apply { parentFile?.mkdirs() }; Attach.avatar(ctx.contentResolver, u, f); f }; More.setPhoto(f); delay(900); load(More.me()); Tg.toast.value = "Фото обновлено" } }
    Page1("Профиль", back) { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Avatar("$a $b", me?.pic, Kind.Person, 128.dp, modifier = Modifier.tap("Сменить фото") { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }); GhostBtn("Сменить фото", Ic.Photo) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
        Field(a, { a = it }, "Имя"); Field(b, { b = it }, "Фамилия"); Field(bio, { if (it.length <= 70) bio = it }, "О себе"); Field(nick, { nick = it.trim() }, "Имя пользователя"); Note("По имени пользователя тебя найдут без номера телефона. Латинские буквы, цифры и подчёркивания, от 5 символов.")
        MainBtn(if (busy) "Сохраняю…" else "Сохранить", enabled = !busy && me != null && a.isNotBlank()) { busy = true; run { try { More.saveMe(me!!, a, b, bio, nick); load(More.me()); Tg.toast.value = "Сохранено" } finally { busy = false } } } } }

@Composable private fun ChatsPrefs(back: (() -> Unit)?) { val c = LocalLook.current.cfg; Page1("Чаты", back) {
    Card { Item("Папки", Ic.Folder, "Создать, изменить, удалить", onClick = go("folders")) }
    Card { Pad { T("Свайп влево по чату", 15f, weight = 500, modifier = Modifier.padding(top = 8.dp)) }; SwipeActions.forEachIndexed { i, t -> Item(t, value = if (c.swipe == i) "✓" else null) { Style.set { copy(swipe = i) } } } }; Note("Если папок нет, свайп в первом режиме убирает чат в архив.")
    Card { Pad { Spacer(Modifier.height(8.dp)); Slide((c.textSize - 13) / 9f, "Размер текста") { v -> Style.set { copy(textSize = 13 + v * 9) } }; MessageRow(Cell(listOf(MsgUi(1, 0, false, "Так будут выглядеть сообщения в чатах", "21:47", 0))), null, null, Kind.Person); Spacer(Modifier.height(8.dp)) } } } }

@Composable private fun NotifyPrefs(back: (() -> Unit)?) { val run = rememberDo(); val ctx = LocalContext.current; var bg by remember { mutableStateOf(App.background(ctx)) }; val on = remember { mutableStateMapOf<Kind, Boolean>().apply { listOf(Kind.Person, Kind.Group, Kind.Channel).forEach { put(it, !Tg.scopeMuted(it)) } } }
    Page1("Уведомления", back) { Card { Pad { listOf(Kind.Person to "Личные чаты", Kind.Group to "Группы", Kind.Channel to "Каналы").forEach { (k, t) -> Switch(on[k] == true, t) { v -> on[k] = v; run { try { More.setScope(k, v) } catch (e: Exception) { on[k] = !v; throw e } } } } } }; Note("Эти настройки общие для всех твоих устройств. Отдельный чат можно заглушить через его меню.")
        Card { Pad { Switch(bg, "Получать сообщения в фоне", "Держит связь с Telegram, пока приложение закрыто") { bg = it; App.setBackground(ctx, it) } }; Item("Звук и вибрация", Ic.Bell) { runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } } } } }

@Composable private fun PrivacyPrefs(back: (() -> Unit)?) { val run = rememberDo(); val now = remember { mutableStateMapOf<Int, Pair<Int, Int>?>() }; var edit by remember { mutableStateOf<Int?>(null) }; LaunchedEffect(Unit) { More.privacy.indices.forEach { i -> launch { now[i] = More.privacyOf(i) } } }
    Page1("Конфиденциальность", back) { Card { More.privacy.forEachIndexed { i, (t, s, _) -> val v = now[i]; Item(t, sub = s, value = v?.let { More.levels[it.first] + if (it.second > 0) " (${it.second})" else "" } ?: "…") { edit = i } } }; Note("Число в скобках показывает исключения. Они сохраняются при смене уровня, а менять их пока можно в официальном Telegram.")
        Card { Item("Заблокированные", Ic.Block, onClick = go("blocked")) } }
    edit?.let { i -> Sheet({ edit = null }) { Title(More.privacy[i].first, 24f, Modifier.padding(12.dp)); T(More.privacy[i].second, 15f, LocalLook.current.sub, Modifier.padding(horizontal = 12.dp)); More.levels.forEachIndexed { k, t -> if (k < 2 || More.canHide(i)) GhostBtn(t, if (now[i]?.first == k) Ic.One else null, Modifier.fillMaxWidth()) { edit = null; run { More.setPrivacy(i, k); now[i] = More.privacyOf(i) } } } } } }

@Composable private fun BlockedPrefs(back: (() -> Unit)?) { var list by remember { mutableStateOf<List<MemberUi>?>(null) }; LaunchedEffect(Unit) { list = More.blocked() }; Page1("Заблокированные", back) { Card { list.orEmpty().forEach { m -> PersonRow(m.name, "", m.pic, false, side = { Chip("Вернуть", false) { More.block(m.id, false); list = list?.filter { it.id != m.id } } }) {} }; if (list?.isEmpty() == true) Item("Никого нет") } } }

@Composable private fun DevicePrefs(back: (() -> Unit)?) { val run = rememberDo(); var list by remember { mutableStateOf<List<SessionUi>?>(null) }; LaunchedEffect(Unit) { list = More.sessions() }; var end by remember { mutableStateOf<SessionUi?>(null) }; var all by remember { mutableStateOf(false) }
    Page1("Устройства", back) { list.orEmpty().sortedByDescending { it.current }.forEach { s -> Card { Item(s.app, Ic.Phone2, s.device + "\n" + s.where + ", " + s.seen, color = if (s.current) LocalLook.current.text else LocalLook.current.text, onClick = if (s.current) null else ({ end = s })) } }; if (list == null) Note("Загружаю…"); if ((list?.size ?: 0) > 1) Card { Item("Завершить все, кроме этого", Ic.Door, color = red) { all = true } } }
    end?.let { s -> Sheet({ end = null }) { Title("Завершить сеанс?", 24f, Modifier.padding(12.dp)); T(s.app + ", " + s.device, 15f, LocalLook.current.sub, Modifier.padding(horizontal = 12.dp)); GhostBtn("Завершить", Ic.Door, Modifier.fillMaxWidth(), red) { end = null; run { More.endSession(s.id); list = More.sessions() } }; GhostBtn("Оставить", Ic.Back, Modifier.fillMaxWidth()) { end = null } } }
    if (all) Sheet({ all = false }) { Title("Завершить все остальные сеансы?", 23f, Modifier.padding(12.dp), lines = 2); T("На других телефонах и компьютерах придётся войти заново.", 15f, LocalLook.current.sub, Modifier.padding(horizontal = 12.dp)); GhostBtn("Завершить", Ic.Door, Modifier.fillMaxWidth(), red) { all = false; run { More.endOthers(); list = More.sessions() } }; GhostBtn("Оставить", Ic.Back, Modifier.fillMaxWidth()) { all = false } } }

@Composable private fun DataPrefs(back: (() -> Unit)?) { val run = rememberDo(); var s by remember { mutableStateOf<Pair<Long, Long>?>(null) }; var busy by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { s = More.storage() }
    Page1("Данные и память", back) { Card { Item("Загруженные файлы", value = s?.let { TextOf.size(it.first) } ?: "…"); Item("База сообщений", value = s?.let { TextOf.size(it.second) } ?: "…") }; MainBtn(if (busy) "Очищаю…" else "Очистить файлы", enabled = !busy && (s?.first ?: 0) > 0) { busy = true; run { try { More.clearFiles(); s = More.storage() } finally { busy = false } } }; Note("Фото, видео и документы останутся в Telegram и скачаются снова, когда понадобятся.") } }

@Composable private fun FolderPrefs(back: (() -> Unit)?) { val f by Tg.folders.collectAsState(); val ideas by produceState<List<Pair<More.FolderEdit, String>>>(emptyList(), f.size) { value = More.ideas() }; val run = rememberDo()
    Page1("Папки", back) { if (f.size > 1) Card(Modifier.animateContentSize(soft())) { f.filter { it.id > 0 }.forEach { x -> Item(x.title, Ic.Folder, onClick = go("folder:${x.id}")) } }; MainBtn("Создать папку", onClick = go("folder:0")); if (ideas.isNotEmpty()) Card { Pad { T("Готовые варианты", 15f, weight = 500, modifier = Modifier.padding(top = 8.dp)) }; ideas.forEach { (e, d) -> Item(e.name, Ic.Plus, d) { run { More.saveFolder(e); Tg.toast.value = "Папка «${e.name}» добавлена" } } } } } }

@Composable private fun FolderEditor(id: Int, back: (() -> Unit)?) { val run = rememberDo(); var e by remember { mutableStateOf(More.FolderEdit(id)) }; var pick by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }; LaunchedEffect(id) { if (id != 0) More.folder(id)?.let { e = it } }; val lists by Tg.lists.collectAsState(); val all = lists[0].orEmpty()
    Page1(if (id == 0) "Новая папка" else "Папка", back) { Field(e.name, { if (it.length <= 12) e = e.copy(name = it) }, "Название")
        Card { Pad { Switch(e.contacts, "Контакты") { e = e.copy(contacts = it) }; Switch(e.others, "Не контакты") { e = e.copy(others = it) }; Switch(e.groups, "Группы") { e = e.copy(groups = it) }; Switch(e.channels, "Каналы") { e = e.copy(channels = it) }; Switch(e.bots, "Боты") { e = e.copy(bots = it) } } }
        Card { Item("Отдельные чаты", Ic.Chat, value = "${e.chats.size}") { pick = !pick }; if (pick) all.take(80).forEach { c -> val on = c.id in e.chats; PersonRow(c.title, "", c.pic, false, side = { Tick(on) }) { e = e.copy(chats = if (on) e.chats - c.id else e.chats + c.id) } } }
        Card { Pad { Switch(e.noMuted, "Скрывать чаты без звука") { e = e.copy(noMuted = it) }; Switch(e.noRead, "Скрывать прочитанные") { e = e.copy(noRead = it) } } }
        MainBtn(if (busy) "Сохраняю…" else "Сохранить", enabled = !busy && e.name.isNotBlank() && (e.contacts || e.others || e.groups || e.channels || e.bots || e.chats.isNotEmpty())) { busy = true; run { try { More.saveFolder(e); Nav.back() } finally { busy = false } } }
        if (id != 0) Card { Item("Удалить папку", Ic.Trash, "Чаты останутся в общем списке", color = red) { More.deleteFolder(id); Nav.back() } } } }
