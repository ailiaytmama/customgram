package app.customgram.ui

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import app.customgram.core.*
import kotlinx.coroutines.launch

@Composable fun AuthScreen(a: Auth) {
    val l = LocalLook.current; val scope = rememberCoroutineScope(); val conn by Tg.conn.collectAsState(); val proxies by Tg.proxies.collectAsState(); val ctx = LocalContext.current
    var busy by remember(a) { mutableStateOf(false) }; var err by remember(a) { mutableStateOf<String?>(null) }; var proxy by remember { mutableStateOf(false) }
    fun run(f: suspend () -> Unit) { if (busy) return; busy = true; err = null; scope.launch { try { f() } catch (e: Exception) { err = Tg.human(e) } finally { busy = false } } }
    Box(Modifier.fillMaxSize()) { Backdrop(Place.Chat)
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState(), reverseScrolling = true).systemBarsPadding().padding(horizontal = 24.dp).padding(top = 40.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp, Alignment.Bottom), Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(l.bg.copy(alpha = .8f)).padding(20.dp), Arrangement.spacedBy(12.dp)) {
                when (a) {
                    Auth.Loading -> { Title("Customgram", 34f); T(tr("Запускаюсь…"), 16f, l.sub) }
                    Auth.Phone -> { var p by remember { mutableStateOf("+") }; Title(tr("Вход"), 34f); T(tr("Номер телефона с кодом страны."), 15f, l.sub); Field(p, { p = it }, "+", type = KeyboardType.Phone) { run { Tg.phone(p) } }; err?.let { Err(it) }
                        if (conn != Conn.Ready) T(conn.label + if (proxies.none { it.enabled }) tr(" Если Telegram у тебя заблокирован, добавь прокси.") else "", 14f, l.sub)
                        MainBtn(if (busy) tr("Отправляю…") else tr("Получить код"), enabled = !busy && p.count(Char::isDigit) >= 7) { run { Tg.phone(p) } } }
                    is Auth.Code -> { var c by remember { mutableStateOf("") }; Title(tr("Код"), 34f); T(if (a.viaApp) tr("Он пришёл сообщением в Telegram на другом устройстве, номер +{0}.", a.phone.removePrefix("+")) else tr("Он придёт на номер +{0}.", a.phone.removePrefix("+")), 15f, l.sub)
                        Field(c, { c = it.filter(Char::isLetterOrDigit); if (a.viaApp && c.length == a.length) run { Tg.code(c) } }, tr("Код"), type = KeyboardType.Number) { run { Tg.code(c) } }; err?.let { Err(it) }; MainBtn(if (busy) tr("Проверяю…") else tr("Войти"), enabled = !busy && c.length >= 3) { run { Tg.code(c) } }; GhostBtn(tr("Отправить код другим способом")) { run { Tg.resendCode() } } }
                    is Auth.Password -> { var p by remember { mutableStateOf("") }; Title(tr("Облачный пароль"), 30f); T(if (a.hint.isBlank()) tr("Пароль двухэтапной проверки.") else tr("Подсказка: {0}", a.hint), 15f, l.sub); Field(p, { p = it }, tr("Пароль"), type = KeyboardType.Password, secret = true) { run { Tg.password(p) } }; err?.let { Err(it) }; MainBtn(if (busy) tr("Проверяю…") else tr("Войти"), enabled = !busy && p.isNotEmpty()) { run { Tg.password(p) } } }
                    Auth.Email -> { var p by remember { mutableStateOf("") }; Title(tr("Почта для входа"), 30f); T(tr("Telegram просит почту, чтобы присылать на неё коды."), 15f, l.sub); Field(p, { p = it }, tr("Почта"), type = KeyboardType.Email); err?.let { Err(it) }; MainBtn(tr("Дальше"), enabled = !busy && '@' in p) { run { Tg.email(p) } } }
                    is Auth.EmailCode -> { var p by remember { mutableStateOf("") }; Title(tr("Код с почты"), 30f); T(tr("Отправлен на {0}.", a.pattern), 15f, l.sub); Field(p, { p = it }, tr("Код"), type = KeyboardType.Number); err?.let { Err(it) }; MainBtn(tr("Дальше"), enabled = !busy && p.length >= 4) { run { Tg.emailCode(p) } } }
                    is Auth.Other -> { Title(tr("Вход остановлен"), 30f); T(a.text, 16f) }
                    Auth.Ready -> {}
                }
                if (a != Auth.Loading) Row(Modifier.fillMaxWidth()) { GhostBtn(proxies.firstOrNull { it.enabled }?.let { tr("Прокси: ") + (it.ping ?: tr("проверяю…")) } ?: tr("Прокси"), Ic.Link) { proxy = true } }
            } } }
    if (proxy) ProxySheet { proxy = false }
}
@Composable private fun Err(s: String) = T(s, 15f, Color(0xFFFF8A8E))

@Composable fun ProxyConfirm(link: String, close: () -> Unit) { val scope = rememberCoroutineScope(); val l = LocalLook.current; val auth by Tg.auth.collectAsState(); val u = remember(link) { runCatching { link.toUri() }.getOrNull() }; val ok = auth != Auth.Loading
    Sheet(close) { Title(tr("Подключить прокси?"), 24f, Modifier.padding(12.dp)); T(tr("{0}:{1}\nЧерез него пойдёт весь трафик Customgram.", u?.getQueryParameter("server") ?: link, u?.getQueryParameter("port").orEmpty()), 15f, l.sub, Modifier.padding(horizontal = 12.dp))
        if (!ok) T(tr("Приложение ещё запускается."), 15f, Color(0xFFFF8A8E), Modifier.padding(12.dp)); Spacer(Modifier.height(12.dp)); MainBtn(tr("Подключить"), enabled = ok) { scope.launch { runCatching { Tg.addProxyLink(link) }.onFailure { Tg.toast.value = Tg.human(it) }; close() } }; GhostBtn(tr("Не подключать"), Ic.Close) { close() } } }

@Composable fun ProxySheet(close: () -> Unit) {
    val l = LocalLook.current; val list by Tg.proxies.collectAsState(); val scope = rememberCoroutineScope(); val ctx = LocalContext.current; var err by remember { mutableStateOf<String?>(null) }; var manual by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Tg.loadProxies() }
    fun add(f: suspend () -> Unit) { err = null; scope.launch { try { f(); manual = false } catch (e: Exception) { err = Tg.human(e) } } }
    Sheet(close) { Title(tr("Прокси"), 28f, Modifier.padding(12.dp))
        GhostBtn(tr("Без прокси"), if (list.none { it.enabled }) Ic.One else null, Modifier.fillMaxWidth()) { Tg.useProxy(null) }
        list.forEach { p -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).tap(tr("Включить"), depth = .97f) { Tg.useProxy(p.id) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) { if (p.enabled) { I(Ic.One, 21.dp, label = tr("включён")); Spacer(Modifier.width(12.dp)) }; Column(Modifier.weight(1f).padding(vertical = 9.dp)) { T("${p.host}:${p.port}", 16f, lines = 1); T("${p.type}, ${p.ping ?: tr("проверяю…")}", 13.5f, l.sub) }; Box(Modifier.size(48.dp).tap { Tg.removeProxy(p.id) }, Alignment.Center) { I(Ic.Trash, 21.dp, l.sub, tr("Удалить прокси")) } } }
        err?.let { Box(Modifier.padding(12.dp)) { Err(it) } }
        if (!manual) { T(tr("Evermore Proxy: включи его, скопируй ссылку вида t.me/proxy и вставь здесь."), 14f, l.sub, Modifier.padding(12.dp))
            MainBtn(tr("Вставить ссылку")) { val t = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty(); if (t.isBlank()) err = tr("В буфере обмена пусто.") else add { Tg.addProxyLink(t) } }
            GhostBtn(tr("Ввести вручную"), Ic.Pen) { manual = true } }
        else { var h by remember { mutableStateOf("127.0.0.1") }; var p by remember { mutableStateOf("1443") }; var s by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var mt by remember { mutableStateOf(true) }
            Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp)) { Folders(listOf(FolderUi(0, "MTProto"), FolderUi(1, "SOCKS5")), { if (mt) 0f else 1f }) { mt = it == 0 }; Field(h, { h = it }, tr("Адрес")); Field(p, { p = it.filter(Char::isDigit) }, tr("Порт"), type = KeyboardType.Number); Field(s, { s = it }, if (mt) tr("Секрет") else tr("Логин, если есть")); if (!mt) Field(pw, { pw = it }, tr("Пароль, если есть"), type = KeyboardType.Password, secret = true)
                MainBtn(tr("Подключить"), enabled = h.isNotBlank() && (p.toIntOrNull() ?: 0) in 1..65535 && (!mt || s.isNotBlank())) { add { Tg.addProxy(h, p.toInt(), mt, s, pw) } } } } }
}
