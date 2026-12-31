package app.customgram.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.customgram.R
import app.customgram.core.*
import coil3.compose.AsyncImage
import java.io.File

@Composable fun T(s: String, size: Float = 15f, color: Color = LocalLook.current.text, modifier: Modifier = Modifier, weight: Int = 400, font: FontFamily = Golos, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    Text(s, modifier, color = color, fontSize = size.sp, fontFamily = font, fontWeight = FontWeight(weight), maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = (size * 1.38f).sp)
@Composable fun Title(s: String, size: Float, modifier: Modifier = Modifier, color: Color = LocalLook.current.text, lines: Int = 1) { val l = LocalLook.current
    Text(s, modifier, color = color, fontSize = (size * l.titleScale).sp, fontFamily = l.title, fontWeight = FontWeight(if (l.ash) 500 else 600), maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = (size * l.titleScale * 1.18f).sp) }
@Composable fun I(v: ImageVector, size: Dp = 24.dp, tint: Color = LocalLook.current.text, label: String? = null, modifier: Modifier = Modifier) = Icon(v, label, modifier.size(size), tint = tint)
fun Modifier.tap(label: String? = null, onClick: () -> Unit) = clickable(onClickLabel = label, role = Role.Button, onClick = onClick)

@Composable fun Mini(bytes: ByteArray?, modifier: Modifier) { val b = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }; if (b != null) Image(b, null, modifier.blur(8.dp), contentScale = ContentScale.Crop) }
/** Picture that downloads itself when shown. */
@Composable fun Remote(pic: Pic, modifier: Modifier, scale: ContentScale = ContentScale.Crop, onPath: (String) -> Unit = {}) {
    val st by remember(pic.fileId) { Tg.file(pic.fileId, pic.path) }.collectAsState(); val path = st.path ?: pic.path
    LaunchedEffect(pic.fileId, path == null) { if (path == null) Tg.download(pic.fileId) }
    LaunchedEffect(path) { path?.let(onPath) }
    Box(modifier) { if (path == null) Mini(pic.mini, Modifier.matchParentSize()) else AsyncImage(File(path), null, Modifier.matchParentSize(), contentScale = scale) }
}

// ---------------------------------------------------------------- avatars and badges

@Composable fun Avatar(title: String, pic: Pic?, kind: Kind, size: Dp, online: Boolean = false, modifier: Modifier = Modifier) {
    val l = LocalLook.current; val letter = title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"
    val shape: Shape = when { !l.ash -> CircleShape; kind == Kind.Group -> RoundedCornerShape(size * .15f, size * .5f, size * .15f, size * .5f); kind == Kind.Channel -> RoundedCornerShape(size * .1f); kind == Kind.Saved -> RoundedCornerShape(50, 50, 50, 12); else -> CircleShape }
    val brush = when { l.ash && kind == Kind.Group -> Brush.linearGradient(listOf(Color(0xFFE9E9E9), Color(0xFF8B8B8B))); l.ash && kind == Kind.Channel -> SolidColor(Color(0xFFF0F0F0)); l.ash && kind == Kind.Saved -> SolidColor(Color(0xFF151515)); l.ash -> Brush.linearGradient(listOf(Color(0xFF8D8D8D), Color(0xFF2B2B2B)))
        l.pendant -> Brush.linearGradient(listOf(Color(0xFF3A465E), Color(0xFF0C111D))); else -> Brush.linearGradient(listOf(l.accent, Color.hsl((l.cfg.hue + 45) % 360, .5f, .28f))) }
    Box(modifier.size(size), Alignment.Center) {
        val inner = if (l.pendant) size * .8f else size
        Box((if (l.ash && kind == Kind.Channel) Modifier.size(inner * .78f, inner) else Modifier.size(inner)).clip(shape).background(brush).then(if (l.ash && kind == Kind.Saved) Modifier.border(1.5.dp, Color(0xFFBDBDBD), shape) else Modifier), Alignment.Center) {
            Title(letter, size.value * (if (l.pendant) .33f else .42f), color = if (l.ash && (kind == Kind.Channel || kind == Kind.Group)) Color(0xFF111111) else Color.White)
            if (pic != null) Remote(pic, Modifier.fillMaxSize())
        }
        if (l.pendant) Image(painterResource(R.drawable.ring), null, Modifier.fillMaxSize(), colorFilter = l.cfg.metal.filter())
        if (online) Box(Modifier.align(Alignment.BottomEnd).padding(end = size * .05f, bottom = size * .05f).size(size * .25f).background(l.bg, CircleShape).padding(2.5.dp).background(if (l.ash) Color.White else if (l.pendant) Color(0xFF8FD6A8) else l.accent, CircleShape).semantics { contentDescription = "в сети" })
    }
}

@Composable fun Unread(n: Int, muted: Boolean) {
    val l = LocalLook.current; val s = if (n > 999) "999+" else if (n > 0) "$n" else ""
    when { l.pendant -> Row(verticalAlignment = Alignment.CenterVertically) { T(s, 15f, if (muted) l.sub else Color.White, weight = 600); Spacer(Modifier.width(5.dp)); Gem(21.dp, Modifier.alpha(if (muted) .55f else 1f)) }
        else -> Box(Modifier.defaultMinSize(23.dp, 23.dp).then(if (muted) Modifier.border(1.3.dp, l.sub, CircleShape) else Modifier.background(l.accent, CircleShape)).padding(horizontal = 6.dp), Alignment.Center) { T(s, 13f, if (muted) l.sub else l.onAccent, weight = 600) } }
}

// ---------------------------------------------------------------- buttons

@Composable fun RoundBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val l = LocalLook.current
    if (l.pendant) Box(modifier.size(46.dp, 52.dp).clip(GemShape).background(Steel).tap(label, onClick).padding(1.6.dp).clip(GemShape).background(Brush.verticalGradient(listOf(Color(0xFF1D263A), Color(0xFF0D121F)))), Alignment.Center) { I(icon, 21.dp, label = label) }
    else Box(modifier.size(48.dp).clip(if (l.own) RoundedCornerShape(16.dp) else CircleShape).background(if (l.ash) Color(0xDD0F0F0F) else l.panel.copy(alpha = .88f)).tap(label, onClick), Alignment.Center) { I(icon, 22.dp, label = label) }
}

@Composable fun MainBtn(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val l = LocalLook.current; val a = if (enabled) 1f else .45f
    val shape = remember(l.cfg.theme) { when (l.cfg.theme) { Theme.Ash -> BurntShape(4, 28.dp); Theme.Pendant -> HexShape(20.dp); Theme.Own -> RoundedCornerShape(18.dp) } }
    Box(modifier.fillMaxWidth().height(58.dp).alpha(a).clip(shape).then(if (l.ash) Modifier.burnt() else Modifier.background(Brush.linearGradient(listOf(l.accent, lerp(l.accent, Color.Black, .5f))))).clickable(enabled, role = Role.Button, onClick = onClick), Alignment.Center) { Title(text, 19f, color = l.onAccent) }
}
fun Modifier.burnt() = drawBehind { drawRect(Color(0xFFF3F3F3)); val d = density; drawRect(Brush.radialGradient(0f to Color(0xFF0B0B0B), .36f to Color(0xFF141414), .5f to Color(0xFF5D5D5D), .72f to Color(0xFFC9C9C9), 1f to Color(0xFFF3F3F3), center = Offset(size.width, size.height), radius = 34f * d)) }

@Composable fun GhostBtn(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, color: Color = LocalLook.current.text, onClick: () -> Unit) = Row(modifier.clip(RoundedCornerShape(14.dp)).tap(null, onClick).padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
    if (icon != null) { I(icon, 21.dp, color); Spacer(Modifier.width(12.dp)) }; T(text, 16f, color) }

@Composable fun Switch(on: Boolean, label: String, sub: String? = null, onChange: (Boolean) -> Unit) {
    val l = LocalLook.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) { T(label, 16f); if (sub != null) T(sub, 13f, l.sub) }
        val x by androidx.compose.animation.core.animateDpAsState(if (on) (if (l.pendant) 30.dp else 28.dp) else (if (l.pendant) 9.dp else 4.dp), label = "sw")
        if (l.pendant) Box(Modifier.size(58.dp, 28.dp).clip(HexShape(10.dp)).background(if (on) Brush.verticalGradient(listOf(l.accent, lerp(l.accent, Color.Black, .5f))) else SolidColor(Color(0xFF2A3347)))) { Box(Modifier.offset(x, 4.dp).size(18.dp, 20.dp).clip(GemShape).background(if (on) Color.White else Color(0xFF8D98AB))) }
        else Box(Modifier.size(52.dp, 28.dp).background(if (on) l.accent else l.line.copy(alpha = .5f), CircleShape)) { Box(Modifier.offset(x, 4.dp).size(20.dp).background(if (on) l.onAccent else l.sub, CircleShape)) }
    }
}

@Composable fun Slide(value: Float, label: String, brush: Brush? = null, onChange: (Float) -> Unit) {
    val l = LocalLook.current; val now by rememberUpdatedState(onChange)
    Column(Modifier.fillMaxWidth()) { T(label, 15f, weight = 500)
        BoxWithConstraints(Modifier.fillMaxWidth().height(46.dp).semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f); setProgress { now(it); true } }
            .pointerInput(Unit) { detectTapGestures { now((it.x / size.width).coerceIn(0f, 1f)) } }.pointerInput(Unit) { detectHorizontalDragGestures { ch, _ -> ch.consume(); now((ch.position.x / size.width).coerceIn(0f, 1f)) } }, Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(if (brush != null) 12.dp else 3.dp).clip(CircleShape).background(brush ?: SolidColor(l.line))); if (brush == null) Box(Modifier.fillMaxWidth(value).height(3.dp).background(if (l.pendant) Color(0xFFD9E0EA) else l.accent))
            val x = (maxWidth - 28.dp) * value
            if (l.pendant) Gem(28.dp, Modifier.offset(x)) else Box(Modifier.offset(x).size(28.dp).background(l.accent, CircleShape).padding(6.dp).background(l.bg, CircleShape))
        } }
}

@Composable fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, secret: Boolean = false, icon: ImageVector? = null, ime: ImeAction = ImeAction.Done, onDone: () -> Unit = {}) {
    val l = LocalLook.current; val shape = remember(l.cfg.theme) { if (l.pendant) HexShape(16.dp) else RoundedCornerShape(if (l.ash) 26.dp else 16.dp) }
    BasicTextField(value, onChange, modifier.fillMaxWidth().height(56.dp), singleLine = true, textStyle = TextStyle(l.text, 17.sp, fontFamily = Golos), cursorBrush = SolidColor(l.text), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ime, autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None), keyboardActions = KeyboardActions(onAny = { onDone() })) { inner ->
        Row(Modifier.clip(shape).background(if (l.pendant) Steel else SolidColor(l.line)).padding(1.4.dp).clip(shape).background(l.panel).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { I(icon, 21.dp, l.sub); Spacer(Modifier.width(12.dp)) }
            Box(Modifier.weight(1f)) { if (value.isEmpty()) T(hint, 17f, l.sub, lines = 1); inner() }
            if (value.isNotEmpty() && icon != null) I(Ic.Close, 20.dp, l.sub, "Очистить", Modifier.tap { onChange("") }) } }
}

// ---------------------------------------------------------------- folders and dock

@Composable fun Folders(items: List<FolderUi>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    if (items.size < 2) return
    val l = LocalLook.current
    Box(modifier.fillMaxWidth().height(42.dp), Alignment.CenterStart) {
        if (l.pendant) Chain(Modifier.fillMaxWidth().height(chainWidth(l.cfg) * .85f), false)
        LazyRow(contentPadding = PaddingValues(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(if (l.pendant) 14.dp else if (l.ash) 0.dp else 8.dp)) { itemsIndexed(items, key = { _, f -> f.id }) { _, f ->
            val on = f.id == selected; val shape = remember(l.cfg.theme) { when (l.cfg.theme) { Theme.Ash -> SlantShape(9.dp); Theme.Pendant -> HexShape(12.dp); Theme.Own -> RoundedCornerShape(14.dp) } }
            Box(Modifier.height(40.dp).clip(shape).background(when { l.pendant -> Steel; l.ash -> SolidColor(if (on) l.accent else l.line); else -> SolidColor(Color.Transparent) }).selectable(on, role = Role.Tab) { onPick(f.id) }.padding(1.4.dp).clip(shape)
                .background(when { on && l.ash -> SolidColor(l.accent); on -> Brush.verticalGradient(listOf(l.accent, lerp(l.accent, Color.Black, .5f))); l.pendant -> Brush.verticalGradient(listOf(Color(0xFF1C2436), Color(0xFF0E1321))); else -> SolidColor(l.panel) }).padding(horizontal = 20.dp), Alignment.Center) {
                T(f.title, 14.5f, if (on) l.onAccent else l.sub, weight = if (on) 500 else 400, lines = 1) } } }
    }
}

enum class Tab(val title: String, val icon: ImageVector) { Chats("Чаты", Ic.Chat), People("Контакты", Ic.People), Search("Поиск", Ic.Search), Style("Стиль", Ic.Tune) }

@Composable private fun DockItem(t: Tab, on: Boolean, modifier: Modifier, pick: () -> Unit) { val l = LocalLook.current; val c = if (on) (if (l.own) lerp(l.accent, Color.White, .45f) else Color.White) else l.sub
    Column(modifier.fillMaxHeight().selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab, onClick = pick), Arrangement.Center, Alignment.CenterHorizontally) { I(t.icon, 25.dp, c); Spacer(Modifier.height(3.dp)); T(t.title, 11.5f, c, weight = if (on) 500 else 400, lines = 1) } }

@Composable fun Dock(tab: Tab, onTab: (Tab) -> Unit, onCompose: () -> Unit) {
    val l = LocalLook.current; val flash by rememberFlash(l.pendant && l.cfg.flash)
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    when (l.cfg.theme) {
        Theme.Pendant -> Box(Modifier.fillMaxWidth().height(104.dp + nav)) {
            Canvas(Modifier.fillMaxWidth().fillMaxHeight().padding(top = 18.dp)) { val d = density; val m = size.width / 2; drawPath(Path().apply { moveTo(0f, 0f); lineTo(m - 78 * d, 0f); lineTo(m - 56 * d, 16 * d); lineTo(m - 42 * d, 46 * d); lineTo(m, 66 * d); lineTo(m + 42 * d, 46 * d); lineTo(m + 56 * d, 16 * d); lineTo(m + 78 * d, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, Brush.verticalGradient(listOf(Color(0xFF1D263A), Color(0xFF090D17)))) }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { val h = chainWidth(l.cfg) * .75f; Chain(Modifier.weight(1f).height(h), false); Spacer(Modifier.width(150.dp)); Chain(Modifier.weight(1f).height(h), false) }
            Row(Modifier.fillMaxWidth().padding(top = 24.dp).height(80.dp)) { DockItem(Tab.Chats, tab == Tab.Chats, Modifier.weight(1f)) { onTab(Tab.Chats) }; DockItem(Tab.People, tab == Tab.People, Modifier.weight(1f)) { onTab(Tab.People) }; Spacer(Modifier.width(100.dp)); DockItem(Tab.Search, tab == Tab.Search, Modifier.weight(1f)) { onTab(Tab.Search) }; DockItem(Tab.Style, tab == Tab.Style, Modifier.weight(1f)) { onTab(Tab.Style) } }
            Gem(80.dp, Modifier.align(Alignment.TopCenter).offset(y = (-22).dp).drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .45f + .5f * flash), Color.Transparent), radius = size.width * .85f), radius = size.width) }.clip(CircleShape).tap("Новое сообщение", onCompose), flash = flash) { I(Ic.Pen, 26.dp, Color.White, "Новое сообщение") }
        }
        Theme.Ash -> Box(Modifier.fillMaxWidth().height(94.dp + nav)) {
            Canvas(Modifier.matchParentSize()) { val d = density; val w = size.width; drawPath(Path().apply { moveTo(0f, 24 * d); quadraticTo(0f, 10 * d, 16 * d, 10 * d); lineTo(w - 144 * d, 10 * d); cubicTo(w - 120 * d, 10 * d, w - 120 * d, 16 * d, w - 113 * d, 32 * d); cubicTo(w - 96 * d, 74 * d, w - 40 * d, 88 * d, w, 60 * d); lineTo(w, size.height); lineTo(0f, size.height); close() }, Color(0xFF171717)) }
            Row(Modifier.padding(top = 14.dp, end = 118.dp, start = 4.dp).fillMaxWidth().height(76.dp)) { Tab.entries.forEach { t -> DockItem(t, tab == t, Modifier.weight(1f)) { onTab(t) } } }
            Box(Modifier.align(Alignment.TopEnd).padding(end = 22.dp).offset(y = (-14).dp).size(68.dp).drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0x66FFFFFF), Color.Transparent), radius = size.width * .75f), radius = size.width * .75f) }
                .clip(CircleShape).background(Brush.sweepGradient(listOf(Color(0xFF3A3A3A), Color(0xFFD2D2D2), Color.White, Color(0xFF9A9A9A), Color(0xFF3A3A3A)))).tap("Новое сообщение", onCompose).padding(6.dp).background(Color(0xFF161616), CircleShape), Alignment.Center) { I(Ic.Pen, 26.dp, Color.White, "Новое сообщение") }
        }
        Theme.Own -> Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = nav + 10.dp).height(70.dp), Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(l.panel.copy(alpha = .94f))) { Tab.entries.forEach { t -> DockItem(t, tab == t, Modifier.weight(1f)) { onTab(t) } } }
            Box(Modifier.size(70.dp).clip(RoundedCornerShape(24.dp)).background(l.accent).tap("Новое сообщение", onCompose), Alignment.Center) { I(Ic.Pen, 26.dp, l.onAccent, "Новое сообщение") } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) { val l = LocalLook.current
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = l.panel, contentColor = l.text, scrimColor = Color(0xB0000000), dragHandle = { Box(Modifier.padding(12.dp).size(38.dp, 4.dp).background(l.line, CircleShape)) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 20.dp), content = content) } }
