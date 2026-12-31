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
import androidx.compose.foundation.shape.GenericShape
import app.customgram.R
import app.customgram.core.*
import coil3.compose.AsyncImage
import java.io.File

@Composable fun T(s: String, size: Float = 15f, color: Color = LocalLook.current.text, modifier: Modifier = Modifier, weight: Int = 400, font: FontFamily = LocalLook.current.body, lines: Int = Int.MAX_VALUE, align: TextAlign? = null) =
    (size * LocalLook.current.bodyScale).let { z -> Text(s, modifier, color = color, fontSize = z.sp, fontFamily = font, fontWeight = FontWeight(weight), maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = (z * 1.38f).sp) }
@Composable fun Title(s: String, size: Float, modifier: Modifier = Modifier, color: Color = LocalLook.current.text, lines: Int = 1) { val l = LocalLook.current
    Text(s, modifier, color = color, fontSize = (size * l.titleScale).sp, fontFamily = l.title, fontWeight = FontWeight(if (l.ash) 500 else 600), maxLines = lines, overflow = TextOverflow.Ellipsis, lineHeight = (size * l.titleScale * 1.18f).sp) }
@Composable fun I(v: ImageVector, size: Dp = 24.dp, tint: Color = LocalLook.current.text, label: String? = null, modifier: Modifier = Modifier) = Icon(v.weight(LocalLook.current.cfg.stroke), label, modifier.size(size), tint = tint)

@Composable fun Mini(bytes: ByteArray?, modifier: Modifier) { val b = remember(bytes) { bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }; if (b != null) Image(b, null, modifier.blur(8.dp), contentScale = ContentScale.Crop) }
/** Picture that downloads itself when shown. */
@Composable fun Remote(pic: Pic, modifier: Modifier, scale: ContentScale = ContentScale.Crop, filter: ColorFilter? = null, onPath: (String) -> Unit = {}) {
    val st by remember(pic.fileId) { Tg.file(pic.fileId, pic.path) }.collectAsState(); val path = st.path ?: pic.path
    LaunchedEffect(pic.fileId, path == null) { if (path == null) Tg.download(pic.fileId) }
    LaunchedEffect(path) { path?.let(onPath) }
    Box(modifier) { if (path == null) Mini(pic.mini, Modifier.matchParentSize()) else AsyncImage(File(path), null, Modifier.matchParentSize(), contentScale = scale, colorFilter = filter) }
}

// ---------------------------------------------------------------- avatars and badges

/** Round by default everywhere, as in Telegram; another outline can be chosen in the constructor. [ring] marks stories: 1 seen, 2 new. */
@Composable fun Avatar(title: String, pic: Pic?, kind: Kind, size: Dp, online: Boolean = false, modifier: Modifier = Modifier, icon: ImageVector? = null, ring: Int = 0) {
    val l = LocalLook.current; val letter = title.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "·"; val shape = remember(l.cfg.face) { faceShape(l.cfg.face) }; val steel = l.rim == Rim.Silver; val hot = if (l.ash) Color(0xFFFF8A4A) else lerp(l.accent, Color.White, .35f)
    val brush = when { l.ash && kind == Kind.Saved -> SolidColor(Color(0xFF151515)); l.ash -> Brush.linearGradient(listOf(Color(0xFF8D8D8D), Color(0xFF2B2B2B))); l.pendant -> Brush.linearGradient(listOf(Color(0xFF3A465E), Color(0xFF0C111D))); else -> Brush.linearGradient(listOf(l.accent, lerp(l.accent, Color.Black, .55f))) }
    Box(modifier.size(size), Alignment.Center) {
        val inner = if (steel) size * .8f else if (ring > 0 || l.rim != Rim.None) size * .88f else size
        Box(Modifier.size(inner).clip(shape).background(brush).then(if (l.ash && kind == Kind.Saved) Modifier.border(1.5.dp, Color(0xFFBDBDBD), shape) else Modifier), Alignment.Center) {
            if (icon != null) I(icon, size * .42f, Color.White) else if (kind == Kind.Saved && pic == null) I(Ic.Save, size * .42f, Color.White) else Title(letter, size.value * (if (l.pendant) .33f else .42f) / l.cfg.titleScale, color = Color.White)
            if (pic != null) Remote(pic, Modifier.fillMaxSize())
        }
        if (steel) Image(painterResource(R.drawable.ring), null, Modifier.fillMaxSize(), colorFilter = l.cfg.metal.filter())
        if (ring > 0 || l.rim == Rim.Ember || l.rim == Rim.Line || l.rim == Rim.Double) Box(Modifier.matchParentSize().drawWithCache { val w = (if (ring == 2) 2.4f else 1.5f) * density; val o = shape.createOutline(Size(this.size.width - w, this.size.height - w), layoutDirection, this); val b: Brush = if (ring == 2) Brush.sweepGradient(listOf(hot, Color.White, hot, lerp(hot, Color.Black, .3f), hot)) else if (l.rim == Rim.Ember) Brush.sweepGradient(listOf(Color(0xFF3A3A3A), Color(0xFFB9B9B9), Color(0xFFFF9A5C), Color(0xFFB4491A), Color(0xFF3A3A3A))) else SolidColor(if (ring == 1) l.sub.copy(alpha = .6f) else l.accent)
            onDrawBehind { drawContext.transform.translate(w / 2, w / 2); drawOutline(o, b, style = androidx.compose.ui.graphics.drawscope.Stroke(w)); if (l.rim == Rim.Double) { val k = 3.2f * density; drawContext.transform.translate(k, k); drawOutline(shape.createOutline(Size(this.size.width - w - 2 * k, this.size.height - w - 2 * k), layoutDirection, this), b, .5f, style = androidx.compose.ui.graphics.drawscope.Stroke(w * .6f)); drawContext.transform.translate(-k, -k) }; drawContext.transform.translate(-w / 2, -w / 2) } })
        if (online) Box(Modifier.align(Alignment.BottomEnd).padding(end = size * .05f, bottom = size * .05f).size(size * .25f).background(l.bg, CircleShape).padding(2.5.dp).background(if (l.ash) Color.White else if (l.pendant) Color(0xFF8FD6A8) else l.accent, CircleShape).semantics { contentDescription = tr("в сети") })
    }
}

@Composable fun Unread(n: Int, muted: Boolean) {
    val l = LocalLook.current; val s = if (n > 999) "999+" else if (n > 0) "${n}" else ""
    when { l.pendant -> Row(verticalAlignment = Alignment.CenterVertically) { T(s, 15f, if (muted) l.sub else Color.White, weight = 600); Spacer(Modifier.width(5.dp)); Gem(21.dp, Modifier.alpha(if (muted) .55f else 1f)) }
        else -> Box(Modifier.defaultMinSize(23.dp, 23.dp).then(if (muted) Modifier.border(1.3.dp, l.sub, CircleShape) else Modifier.background(l.accent, CircleShape)).padding(horizontal = 6.dp), Alignment.Center) { T(s, 13f, if (muted) l.sub else l.onAccent, weight = 600) } }
}

// ---------------------------------------------------------------- buttons

/** Tint that keeps text readable on glass in every theme. */
val Look.light get() = bg.luminance() > .5f
val Look.smoky get() = if ("bg" in cfg.colors || own) bg.copy(alpha = if (bg.luminance() > .5f || cfg.chat.kind != Back.THEME) .64f else .46f) else if (ash) Color(0x9E0B0B0B) else Color(0x8C0C1220)
@Composable fun RoundBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = LocalLook.current.text, onClick: () -> Unit) {
    val l = LocalLook.current
    if (l.pendant) Box(modifier.size(46.dp, 52.dp).tap(label, onClick = onClick).drawBehind { drawOutline(GemShape.createOutline(size, layoutDirection, this), Steel) }.padding(1.6.dp).glass(GemShape, 14.dp, l.smoky), Alignment.Center) { I(icon, 21.dp, tint, label) }
    else Box(modifier.size(48.dp).tap(label, onClick = onClick).glass(if (l.own) RoundedCornerShape(17.dp) else CircleShape, if (l.own) 17.dp else 24.dp, l.smoky), Alignment.Center) { I(icon, 22.dp, tint, label) }
}

@Composable fun MainBtn(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val l = LocalLook.current; val a = if (enabled) 1f else .45f
    val shape = remember(l.cfg.theme) { when (l.cfg.theme) { Theme.Ash -> BurntShape(4, 28.dp); Theme.Pendant -> HexShape(20.dp); Theme.Own -> RoundedCornerShape(18.dp) } }
    Box(modifier.fillMaxWidth().height(58.dp).alpha(a).tap(enabled = enabled, depth = .97f, onClick = onClick).clip(shape).then(if (l.ash) Modifier.burnt() else Modifier.background(Brush.linearGradient(listOf(l.accent, lerp(l.accent, Color.Black, .5f))))), Alignment.Center) { Title(text, 19f, color = l.onAccent) }
}
fun Modifier.burnt() = drawBehind { drawRect(Color(0xFFF3F3F3)); val d = density; drawRect(Brush.radialGradient(0f to Color(0xFF0B0B0B), .36f to Color(0xFF141414), .5f to Color(0xFF5D5D5D), .72f to Color(0xFFC9C9C9), 1f to Color(0xFFF3F3F3), center = Offset(size.width, size.height), radius = 34f * d)) }

@Composable fun GhostBtn(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, color: Color = LocalLook.current.text, onClick: () -> Unit) = Row(modifier.tap(depth = .97f, onClick = onClick).padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
    if (icon != null) { I(icon, 21.dp, color); Spacer(Modifier.width(12.dp)) }; T(text, 16f, color) }

@Composable fun Switch(on: Boolean, label: String, sub: String? = null, onChange: (Boolean) -> Unit) {
    val l = LocalLook.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) { T(label, 16f); if (sub != null) T(sub, 13f, l.sub) }
        val x by androidx.compose.animation.core.animateDpAsState(if (on) (if (l.pendant) 30.dp else 28.dp) else (if (l.pendant) 9.dp else 4.dp), bouncy(), label = "sw")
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
    BasicTextField(value, onChange, modifier.fillMaxWidth().height(56.dp), singleLine = true, textStyle = TextStyle(l.text, 17.sp, fontFamily = l.body), cursorBrush = SolidColor(l.text), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ime, autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None), keyboardActions = KeyboardActions(onAny = { onDone() })) { inner ->
        Row(Modifier.clip(shape).background(if (l.pendant) Steel else SolidColor(l.line)).padding(1.4.dp).clip(shape).background(l.panel).padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { I(icon, 21.dp, l.sub); Spacer(Modifier.width(12.dp)) }
            Box(Modifier.weight(1f)) { if (value.isEmpty()) T(hint, 17f, l.sub, lines = 1); inner() }
            if (value.isNotEmpty() && icon != null) I(Ic.Close, 20.dp, l.sub, tr("Очистить"), Modifier.tap { onChange("") }) } }
}

// ---------------------------------------------------------------- folders and dock

/** Folder tabs. The highlight glides with the finger: [at] is a fractional position from the pager. */
@Composable fun Folders(items: List<FolderUi>, at: () -> Float, modifier: Modifier = Modifier, counts: Map<Int, Int> = emptyMap(), onPick: (Int) -> Unit) {
    if (items.size < 2) return
    val l = LocalLook.current; val state = androidx.compose.foundation.lazy.rememberLazyListState(); val near by remember { derivedStateOf { at().let { kotlin.math.round(it).toInt() } } }
    LaunchedEffect(near) { if (near in items.indices) state.animateScrollToItem(maxOf(0, near - 1)) }
    Box(modifier.fillMaxWidth().height(44.dp), Alignment.CenterStart) {
        if (l.pendant) Chain(Modifier.fillMaxWidth().height(chainWidth(l.cfg) * .85f), false)
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(if (l.pendant) 14.dp else if (l.ash) 2.dp else 8.dp)) { itemsIndexed(items, key = { _, f -> f.id }) { i, f ->
            val shape = remember(l.cfg.theme) { when (l.cfg.theme) { Theme.Ash -> SlantShape(9.dp); Theme.Pendant -> HexShape(12.dp); Theme.Own -> RoundedCornerShape(15.dp) } }
            Box(Modifier.height(40.dp).tap(f.title) { onPick(i) }.drawWithCache { val o = shape.createOutline(size, layoutDirection, this); val lit = Brush.verticalGradient(listOf(l.accent, if (l.ash) l.accent else lerp(l.accent, Color.Black, .45f)))
                onDrawBehind { val on = (1f - kotlin.math.abs(at() - i)).coerceIn(0f, 1f); drawOutline(o, if (l.pendant) Color(0xF0101626) else l.panel.copy(alpha = .97f)); if (on > 0f) drawOutline(o, lit, on); if (l.pendant) drawOutline(o, Steel, style = androidx.compose.ui.graphics.drawscope.Stroke(1.4.dp.toPx())) else drawOutline(o, l.line.copy(alpha = .7f * (1 - on)), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())) } }.padding(horizontal = 19.dp), Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) { T(f.title, 14.5f, if (near == i) l.onAccent else l.sub, weight = 500, lines = 1); counts[f.id]?.takeIf { it > 0 }?.let { T(" ${it}", 12.5f, if (near == i) l.onAccent.copy(alpha = .75f) else l.sub, weight = 600) } } } } }
    }
}

enum class Tab(val raw: String, val icon: ImageVector) { Chats("Чаты", Ic.Chat), People("Контакты", Ic.People), Prefs("Настройки", Ic.Tune), Me("Профиль", Ic.User); val title get() = tr(raw) }

@Composable private fun DockItem(t: Tab, on: Boolean, modifier: Modifier, pick: () -> Unit) { val l = LocalLook.current
    val c by androidx.compose.animation.animateColorAsState(if (on) (if (l.light) l.accent else if (l.own) lerp(l.accent, Color.White, .55f) else Color.White) else l.sub, label = "c"); val lift by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, bouncy(), label = "lift")
    Column(modifier.fillMaxHeight().tap(t.title, onClick = pick), Arrangement.Center, Alignment.CenterHorizontally) { val m = Modifier.graphicsLayer { translationY = -2.5f * lift * density; val z = 1f + .1f * lift; scaleX = z; scaleY = z }; val face = if (t == Tab.Me) rememberFace() else null; if (face != null) Remote(face, m.size(27.dp).clip(CircleShape).border(1.4.dp, c.copy(alpha = lift.coerceIn(0f, 1f)), CircleShape)) else I(t.icon, 25.dp, c, modifier = m)
        if (l.dock != DockKind.Tiny) { Spacer(Modifier.height(3.dp)); T(t.title, 10.8f, c, weight = if (on) 500 else 400, lines = 1) } } }
/** Own photo for the profile tab. */
@Composable fun rememberFace(): Pic? { val me by Tg.me.collectAsState(); return produceState<Pic?>(null, me) { value = More.me()?.pic }.value }

/** Liquid drop behind the selected tab: it stretches on the way and settles with a small bounce. */
@Composable private fun Modifier.drop(slot: Int, slots: Int, gap: Dp = 0.dp, gapAfter: Int = 99): Modifier {
    val l = LocalLook.current; val a by androidx.compose.animation.core.animateFloatAsState(slot.toFloat(), androidx.compose.animation.core.spring(.72f, 260f), label = "a"); val b by androidx.compose.animation.core.animateFloatAsState(slot.toFloat(), androidx.compose.animation.core.spring(.8f, 620f), label = "b")
    return drawBehind { val g = gap.toPx(); val w = (size.width - g) / slots; fun x(s: Float) = s * w + if (s > gapAfter - 1) g * (s - (gapAfter - 1)).coerceIn(0f, 1f) else 0f
        val lo = x(minOf(a, b)) + 7 * density; val hi = x(maxOf(a, b)) + w - 7 * density; val thin = ((hi - lo) / w - 1f).coerceIn(0f, 1f) * 9 * density; val top = 7 * density + thin; val h = size.height - 14 * density - thin * 2
        val c = if (l.pendant) l.accent else Color.White
        drawRoundRect(Brush.verticalGradient(listOf(c.copy(alpha = .26f), c.copy(alpha = .1f))), Offset(lo, top), Size(hi - lo, h), CornerRadius(h * .42f)); drawRoundRect(Brush.linearGradient(listOf(Color.White.copy(alpha = .4f), Color.White.copy(alpha = .03f), Color.White.copy(alpha = .16f))), Offset(lo, top), Size(hi - lo, h), CornerRadius(h * .42f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density)) }
}
private val PendantDock: Shape = GenericShape { s, _ -> val d = s.height / 104f; val m = s.width / 2; moveTo(0f, 0f); lineTo(m - 78 * d, 0f); lineTo(m - 56 * d, 16 * d); lineTo(m - 42 * d, 46 * d); lineTo(m, 66 * d); lineTo(m + 42 * d, 46 * d); lineTo(m + 56 * d, 16 * d); lineTo(m + 78 * d, 0f); lineTo(s.width, 0f); lineTo(s.width, s.height); lineTo(0f, s.height); close() }

val DockHeight = 92.dp
@Composable fun Dock(tab: Tab, modifier: Modifier = Modifier, onTab: (Tab) -> Unit, onCompose: () -> Unit) {
    val l = LocalLook.current; val flash by rememberFlash(l.pendant && l.cfg.flash); val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(); val i = tab.ordinal
    when (l.dock) {
        DockKind.Forged -> Box(modifier.fillMaxWidth().height(DockHeight + nav)) {
            Box(Modifier.fillMaxSize().padding(top = 10.dp).glass(remember { GenericShape { s, d -> addPath(Path().apply { addOutline(PendantDock.createOutline(Size(s.width, s.height), d, Density(1f))) }) } }, 2.dp, Color(0xA60B101D), 7f))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { val h = chainWidth(l.cfg) * .75f; Chain(Modifier.weight(1f).height(h), false); Spacer(Modifier.width(150.dp)); Chain(Modifier.weight(1f).height(h), false) }
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(76.dp).drop(i, 4, 100.dp, 2)) { DockItem(Tab.Chats, i == 0, Modifier.weight(1f)) { onTab(Tab.Chats) }; DockItem(Tab.People, i == 1, Modifier.weight(1f)) { onTab(Tab.People) }; Spacer(Modifier.width(100.dp)); DockItem(Tab.Prefs, i == 2, Modifier.weight(1f)) { onTab(Tab.Prefs) }; DockItem(Tab.Me, i == 3, Modifier.weight(1f)) { onTab(Tab.Me) } }
            Gem(80.dp, Modifier.align(Alignment.TopCenter).offset(y = (-32).dp).drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .4f + .5f * flash), Color.Transparent), radius = size.width * .85f), radius = size.width) }.tap(tr("Новое сообщение"), onClick = onCompose), flash = flash) { I(Ic.Pen, 26.dp, Color.White, tr("Новое сообщение")) }
        }
        DockKind.Full -> Column(modifier.fillMaxWidth()) { Box(Modifier.align(Alignment.End).padding(end = 16.dp, bottom = 12.dp).size(60.dp).tap(tr("Новое сообщение"), onClick = onCompose).background(l.accent, RoundedCornerShape(22.dp)), Alignment.Center) { I(Ic.Pen, 25.dp, l.onAccent, tr("Новое сообщение")) }
            Row(Modifier.fillMaxWidth().glass(androidx.compose.ui.graphics.RectangleShape, 0.dp, l.smoky).padding(bottom = nav).height(66.dp).drop(i, 4)) { Tab.entries.forEach { t -> DockItem(t, tab == t, Modifier.weight(1f)) { onTab(t) } } } }
        else -> Row(modifier.fillMaxWidth().padding(start = if (l.dock == DockKind.Tiny) 44.dp else 14.dp, end = if (l.dock == DockKind.Tiny) 44.dp else 14.dp, bottom = nav + 10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(if (l.dock == DockKind.Tiny) 58.dp else 72.dp).glass(RoundedCornerShape(if (l.ash) 36.dp else 26.dp), if (l.ash) 36.dp else 26.dp, l.smoky).padding(horizontal = 5.dp).drop(i, 4)) { Tab.entries.forEach { t -> DockItem(t, tab == t, Modifier.weight(1f)) { onTab(t) } } }
            if (l.ash) Box(Modifier.size(if (l.dock == DockKind.Tiny) 58.dp else 70.dp).tap(tr("Новое сообщение"), onClick = onCompose).drawBehind { drawCircle(Brush.radialGradient(listOf(Color(0x59FF6A22), Color.Transparent), radius = size.width * .72f), radius = size.width * .72f); drawCircle(Brush.sweepGradient(listOf(Color(0xFF3A3A3A), Color(0xFFB9B9B9), Color(0xFFFF9A5C), Color(0xFFB4491A), Color(0xFF3A3A3A)))) }.padding(5.dp).background(Color(0xFF141414), CircleShape), Alignment.Center) { I(Ic.Pen, 26.dp, Color.White, tr("Новое сообщение")) }
            else Box(Modifier.size(if (l.dock == DockKind.Tiny) 58.dp else 70.dp).tap(tr("Новое сообщение"), onClick = onCompose).clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(lerp(l.accent, Color.White, .16f), l.accent))), Alignment.Center) { I(Ic.Pen, 26.dp, l.onAccent, tr("Новое сообщение")) } }
    }
}

/** Panel shape of the theme, for cards and menus. */
@Composable fun cardShape(): Shape { val l = LocalLook.current; val r = l.cfg.panel.dp; return remember(l.cfg.theme, r) { when (l.cfg.theme) { Theme.Ash -> RoundedCornerShape(r / 3, r, r / 3, r); Theme.Pendant -> NotchShape(r * .42f); Theme.Own -> RoundedCornerShape(r) } } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) { val l = LocalLook.current
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = l.panel, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), contentColor = l.text, scrimColor = Color(0xB0000000), dragHandle = { Box(Modifier.padding(12.dp).size(38.dp, 4.dp).background(l.line, CircleShape)) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 20.dp), content = content) } }
