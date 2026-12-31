package app.customgram.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import app.customgram.App
import app.customgram.core.*

@Composable fun UpdatePage(back: (() -> Unit)?) { val s by Updates.state.collectAsState(); val ctx = LocalContext.current; val l = LocalLook.current; var auto by remember { mutableStateOf(Updates.auto(ctx)) }
    LaunchedEffect(Unit) { if (s is Up.Idle || s is Up.Failed && (s as Up.Failed).r == null) Updates.check() }
    PageFrame(tr("Обновления"), back) { pad -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(horizontal = 14.dp), Arrangement.spacedBy(12.dp)) {
        Card(Modifier.animateContentSize(soft())) { Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) { val r = when (val x = s) { is Up.Found -> x.r; is Up.Loading -> x.r; is Up.Ready -> x.r; is Up.Failed -> x.r; else -> null }
            Title(when (s) { Up.Checking, Up.Idle -> tr("Проверяю…"); Up.Latest -> tr("Установлена последняя версия"); else -> if (r != null) "Customgram ${r.version}" else tr("Не получилось проверить") }, 24f, lines = 2); T(tr("Сейчас стоит {0}", App.VERSION) + if (r != null && r.size > 0) tr(". Размер обновления {0}", TextOf.size(r.size)) else "", 14f, l.sub)
            if (r != null && r.notes.isNotBlank()) { Spacer(Modifier.height(12.dp)); T(r.notes.replace("**", "").replace(Regex("(?m)^#+\\s*"), ""), 15.5f) }; (s as? Up.Failed)?.let { Spacer(Modifier.height(12.dp)); T(it.text, 15f, Color(0xFFFF8A8E)) }
            (s as? Up.Loading)?.let { Spacer(Modifier.height(14.dp)); val p by androidx.compose.animation.core.animateFloatAsState(it.done, soft(), label = "p"); Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(l.line)) { Box(Modifier.fillMaxWidth(p.coerceIn(0f, 1f)).fillMaxHeight().background(if (l.ash) Brush.horizontalGradient(listOf(Color(0xFFEDEDED), Color(0xFFEDEDED), Color(0xFFFF7A33))) else SolidColor(l.accent), CircleShape)) }; Spacer(Modifier.height(6.dp)); T(tr("Скачано {0}%", (it.done * 100).toInt()), 14f, l.sub) } } }
        when (val x = s) { is Up.Found -> MainBtn(tr("Скачать")) { Updates.download(ctx, x.r) }; is Up.Loading -> GhostBtn(tr("Отменить загрузку"), Ic.Close, Modifier.fillMaxWidth()) { Updates.cancel() }; is Up.Ready -> MainBtn(tr("Установить")) { Updates.install(ctx, x.file) }; is Up.Failed -> MainBtn(if (x.r != null) tr("Продолжить") else tr("Проверить ещё раз")) { x.r?.let { Updates.download(ctx, it) } ?: Updates.check() }; Up.Latest -> GhostBtn(tr("Проверить ещё раз"), Ic.Flip, Modifier.fillMaxWidth()) { Updates.check() }; else -> {} }
        Card { Column(Modifier.padding(horizontal = 18.dp)) { Switch(auto, tr("Проверять автоматически"), tr("Скачивание начнётся только после твоего нажатия")) { auto = it; Updates.setAuto(ctx, it) } } }
        T(tr("Обновление ставится поверх, переписка и вход сохраняются. При первом разе Android попросит разрешить установку из Customgram."), 13.5f, l.sub, Modifier.padding(horizontal = 14.dp)) } } }

/** Reminder above the chats, shown only while a newer version is waiting. */
@Composable fun UpdateBar(modifier: Modifier = Modifier) { val s by Updates.state.collectAsState(); val l = LocalLook.current; val text = when (val x = s) { is Up.Found -> tr("Вышла версия {0}", x.r.version); is Up.Loading -> tr("Обновление скачивается, {0}%", (x.done * 100).toInt()); is Up.Ready -> tr("Обновление готово к установке"); else -> null }
    AnimatedVisibility(text != null, modifier, enter = expandVertically(soft()) + fadeIn(), exit = shrinkVertically(soft()) + fadeOut()) { var kept by remember { mutableStateOf(text) }; if (text != null) kept = text; Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().tap(tr("Обновление"), depth = .98f) { Nav.push(Page.Prefs("update")) }.background(l.panel.copy(alpha = .92f), cardShape()).padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) { I(Ic.Save, 22.dp); Spacer(Modifier.width(13.dp)); T(kept.orEmpty(), 15.5f, modifier = Modifier.weight(1f), weight = 500, lines = 1); I(Ic.Next, 16.dp, l.sub) } } }
