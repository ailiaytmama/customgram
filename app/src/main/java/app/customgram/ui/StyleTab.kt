package app.customgram.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import app.customgram.App
import app.customgram.R
import app.customgram.core.*
import kotlinx.coroutines.*
import java.io.File

@Composable private fun Part(t: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 22.dp)) { T(t, 15f, weight = 500); Spacer(Modifier.height(10.dp)); content() }

@Composable fun StyleTab() {
    val l = LocalLook.current; val c = l.cfg; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val me by Tg.me.collectAsState(); var proxy by remember { mutableStateOf(false) }; var out by remember { mutableStateOf(false) }; var bg by remember { mutableStateOf(App.background(ctx)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { val f = withContext(Dispatchers.IO) { runCatching { val f = File(ctx.filesDir, "bg-${System.currentTimeMillis()}"); ctx.contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { i.copyTo(it) } }; f.path }.getOrNull() }; if (f != null) { c.photo?.let { File(it).delete() }; Style.set { copy(photo = f, scene = if (theme == Theme.Ash) 3 else scene) } } else Tg.toast.value = "Не удалось прочитать картинку" } }
    fun choose() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { Head("Стиль")
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 40.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(11.dp)) { Theme.entries.forEach { t -> val on = t == c.theme; val s = RoundedCornerShape(18.dp)
                Box(Modifier.weight(1f).height(172.dp).then(if (on) Modifier.border(2.dp, l.text, s) else Modifier).clip(s).tap("Включить тему ${t.title}") { Style.set { copy(theme = t, bubble = 0) } }) { Preview(t, c)
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(top = 22.dp, bottom = 9.dp), Alignment.Center) { T(t.title, 14f, Color.White, weight = 500) } } } }
            Part("Сообщения") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { (0..2).forEach { i -> val ll = remember(l, i) { l.copy(cfg = c.copy(bubble = i)) }
                Box(Modifier.weight(1f).height(66.dp).then(if (i == c.bubble) Modifier.border(1.5.dp, l.text, RoundedCornerShape(16.dp)) else Modifier).clip(RoundedCornerShape(16.dp)).tap("Форма ${i + 1}") { Style.set { copy(bubble = i) } }, Alignment.Center) { Box(Modifier.size(80.dp, 38.dp).bubble(ll, true, bubbleShape(ll, true, 3)), Alignment.Center) { T("Да", 15f, l.outText) } } } } }
            Spacer(Modifier.height(18.dp)); Slide((c.textSize - 13) / 9f, "Размер текста") { v -> Style.set { copy(textSize = 13 + v * 9) } }
            when (c.theme) {
                Theme.Ash -> { Part("Фон") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { (0..3).forEach { i -> val s: Shape = when (i) { 0 -> CircleShape; 1 -> RoundedCornerShape(28.dp, 10.dp, 28.dp, 10.dp); 2 -> RoundedCornerShape(10.dp, 28.dp, 10.dp, 28.dp); else -> CircleShape }
                        Box(Modifier.weight(1f).aspectRatio(1f).then(if (i == c.scene) Modifier.border(2.dp, Color.White, s) else Modifier).clip(s).tap(listOf("Улица", "Вывески", "Мокрый асфальт", "Своё фото")[i]) { if (i < 3) Style.set { copy(scene = i) } else choose() }, Alignment.Center) { if (i < 3 || (c.photo != null && c.scene == 3)) Street(Modifier.fillMaxSize(), c.copy(scene = i, rain = false, fog = .1f), false) else Box(Modifier.fillMaxSize().border(1.4.dp, l.sub, s), Alignment.Center) { I(Ic.Plus, 26.dp, l.sub, "Своё фото") } } } } }
                    Spacer(Modifier.height(18.dp)); Slide(c.fog, "Туман") { v -> Style.set { copy(fog = v) } }
                    Switch(c.smoke, "Дым от сигареты") { v -> Style.set { copy(smoke = v) } }; Switch(c.rain, "Дождь") { v -> Style.set { copy(rain = v) } }; Switch(c.burn, "Сигарета тлеет при записи голосового") { v -> Style.set { copy(burn = v) } } }
                Theme.Pendant -> { Part("Камень") { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Stone.entries.forEach { s -> Column(Modifier.clip(RoundedCornerShape(12.dp)).tap("Камень") { Style.set { copy(stone = s) } }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Gem(54.dp, stone = s); Box(Modifier.padding(top = 6.dp).size(20.dp, 3.dp).background(if (s == c.stone) Color.White else Color.Transparent, CircleShape)) } } } }
                    Part("Металл") { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp)) { Metal.entries.forEach { m -> Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).tap { Style.set { copy(metal = m) } }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Chain(Modifier.fillMaxWidth().height(17.dp), false, m); Spacer(Modifier.height(8.dp)); T(m.title, 14f, if (m == c.metal) Color.White else l.sub, weight = if (m == c.metal) 600 else 400) } } } }
                    Spacer(Modifier.height(16.dp)); Slide(c.chain, "Толщина цепи") { v -> Style.set { copy(chain = v) } }
                    Switch(c.swing, "Кулон качается при наклоне") { v -> Style.set { copy(swing = v) } }; Switch(c.flash, "Камень вспыхивает от сообщений") { v -> Style.set { copy(flash = v) } }; Switch(c.onChain, "Аватарки на цепи") { v -> Style.set { copy(onChain = v) } } }
                Theme.Own -> { Spacer(Modifier.height(18.dp)); Slide(c.hue / 360f, "Цвет", Brush.horizontalGradient((0..12).map { Color.hsl(it * 30f % 360, .62f, .46f) })) { v -> Style.set { copy(hue = (v * 359f)) } }
                    GhostBtn(if (c.photo == null) "Поставить своё фото на фон" else "Заменить фото на фоне", Ic.Image) { choose() }
                    if (c.photo != null) { Slide(c.dim, "Затемнение фото") { v -> Style.set { copy(dim = v) } }; GhostBtn("Убрать фото", Ic.Trash) { Style.set { copy(photo = null) } } } }
            }
            if (c.theme != Theme.Own) Switch(c.motion, "Живые эффекты", "Выключи, если хочешь сберечь батарею") { v -> Style.set { copy(motion = v) } }
            Box(Modifier.padding(top = 26.dp, bottom = 6.dp).fillMaxWidth().height(1.dp).background(l.line))
            Title(me.ifBlank { "Аккаунт" }, 24f, Modifier.padding(vertical = 10.dp))
            Switch(bg, "Получать сообщения в фоне", "Держит связь с Telegram, пока приложение закрыто") { bg = it; App.setBackground(ctx, it) }
            GhostBtn("Прокси", Ic.Link, Modifier.fillMaxWidth()) { proxy = true }
            GhostBtn("Выйти из аккаунта", Ic.Back, Modifier.fillMaxWidth(), Color(0xFFFF7A7F)) { out = true }
            T("Customgram ${App.VERSION}. Неофициальный клиент, работает через Telegram API и входит в экосистему Telegram.", 13f, l.sub, Modifier.padding(12.dp))
        } }
    if (proxy) ProxySheet { proxy = false }
    if (out) Sheet({ out = false }) { Title("Выйти из аккаунта?", 23f, Modifier.padding(12.dp)); T("Переписка останется в Telegram, а с этого телефона удалится.", 15f, l.sub, Modifier.padding(horizontal = 12.dp)); GhostBtn("Выйти", Ic.Back, Modifier.fillMaxWidth(), Color(0xFFFF7A7F)) { out = false; Nav.close(); Tg.logOut() }; GhostBtn("Остаться", Ic.One, Modifier.fillMaxWidth()) { out = false } }
}

@Composable private fun Preview(t: Theme, c: Cfg) = when (t) {
    Theme.Ash -> Box(Modifier.fillMaxSize()) { Street(Modifier.fillMaxSize(), c.copy(scene = 0, rain = false, fog = 0f), false); Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp).height(19.dp)) { Image(painterResource(R.drawable.cig_filter), null, Modifier.fillMaxHeight(), contentScale = ContentScale.FillHeight); Image(painterResource(R.drawable.cig_paper), null, Modifier.width(46.dp).fillMaxHeight(), contentScale = ContentScale.FillBounds); Image(painterResource(R.drawable.cig_ash), null, Modifier.fillMaxHeight(), contentScale = ContentScale.FillHeight) } }
    Theme.Pendant -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A2236), Color(0xFF070A12))))) { Necklace(Modifier.fillMaxWidth().padding(top = 18.dp).scale(1.25f), c, false) }
    Theme.Own -> lookOf(c.copy(theme = Theme.Own)).let { o -> Box(Modifier.fillMaxSize()) { OwnBack(Modifier.fillMaxSize(), o)
        Column(Modifier.fillMaxWidth().padding(12.dp).padding(top = 20.dp), Arrangement.spacedBy(8.dp)) { Box(Modifier.size(58.dp, 22.dp).background(o.line, RoundedCornerShape(11.dp))); Box(Modifier.align(Alignment.End).size(64.dp, 22.dp).background(o.accent, RoundedCornerShape(11.dp))); Box(Modifier.size(42.dp, 22.dp).background(o.line, RoundedCornerShape(11.dp))) } } }
}
