package app.customgram.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.*
import kotlin.math.abs

fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
private enum class Rec { Idle, Held, Locked }

/** Message field. The round button records: a swipe over it (or a tap) switches between voice and round video. Voice: hold, slide left to cancel, up to lock. Round video: press and choose the camera. */
@Composable fun InputBar(chat: Long, reply: MsgUi?, edit: MsgUi?, cig: CigState, shot: MutableState<NoteCam?>, clear: () -> Unit) {
    val l = LocalLook.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current; val focus = remember { FocusRequester() }; val fm = LocalFocusManager.current; val kb = LocalSoftwareKeyboardController.current
    var field by remember(chat) { mutableStateOf(TextFieldValue(Tg.draft(chat)).let { it.copy(selection = TextRange(it.text.length)) }) }; var marks by remember(chat) { mutableStateOf(Tg.draftMarks(chat)) }; val text = field.text; var lines by remember { mutableIntStateOf(1) }; var attach by remember { mutableStateOf(false) }; var panel by remember { mutableStateOf(false) }; var url by remember { mutableStateOf(false) }
    val rec = remember { Recorder(ctx) }; var mode by remember { mutableStateOf(Rec.Idle) }; var sec by remember { mutableFloatStateOf(0f) }; var pull by remember { mutableStateOf(Offset.Zero) }; val video = l.cfg.noteFirst; var cam by shot; var choose by remember { mutableStateOf(false) }; var turn by remember { mutableStateOf(Offset(0f, -1f)) }; var hint by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(text); val spans by rememberUpdatedState(marks); val editing by rememberUpdatedState(edit); val live = l.cfg.motion; val on = mode != Rec.Idle; val ash = l.bar == Bar.Cigarette; val steel = l.bar == Bar.Steel
    fun put(v: TextFieldValue) { if (v.text != field.text) marks = shift(marks, field.text, v.text); field = v; if (v.text.isEmpty()) lines = 1 }
    fun insert(s: String, emoji: Long = 0) { val f = field; val a = f.selection.min; put(TextFieldValue(f.text.replaceRange(a, f.selection.max, s), TextRange(a + s.length))); if (emoji != 0L) marks = marks + Span(a, a + s.length, "e", "${emoji}") }
    LaunchedEffect(edit?.id) { if (edit != null) { field = TextFieldValue(edit.text, TextRange(edit.text.length)); marks = edit.spans.filter { it.kind in listOf("b", "i", "u", "s", "code", "spoiler", "quote", "e") || it.kind == "a" && it.url != edit.text.substring(it.start, it.end) }; runCatching { focus.requestFocus(); kb?.show() } } }; LaunchedEffect(reply?.id) { if (reply != null) runCatching { focus.requestFocus(); kb?.show() } }
    DisposableEffect(chat) { onDispose { rec.stop(false); if (editing == null) Tg.saveDraft(chat, latest, spans) } }
    LaunchedEffect(text.isNotEmpty(), chat) { if (text.isNotEmpty() && edit == null) while (true) { val was = latest; delay(4500); if (was != latest) Tg.action(chat, false) } }
    LaunchedEffect(hint) { if (hint) { delay(2600); hint = false } }

    fun finish(send: Boolean) { if (mode == Rec.Idle) return; val r = reply?.id ?: 0; mode = Rec.Idle; pull = Offset.Zero
        if (cam != null) cam?.stop(send) { f, side, s -> Tg.sendNote(chat, f, side, s, r); clear() } else rec.stop(send)?.let { (f, s, w) -> Tg.sendVoice(chat, f, s, w, r); clear() }
        if (ash && l.cfg.burn) scope.launch { cig.fresh() } }
    val camera = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO); var after by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { m -> if (m.values.any { !it }) Tg.toast.value = if (m.size > 1) tr("Для кружка нужны камера и микрофон") else tr("Для голосового нужен микрофон") else after?.invoke(); after = null }
    fun begin(): Boolean { if (!ctx.has(Manifest.permission.RECORD_AUDIO)) return false
        Play.stop(); sec = 0f; cig.flare = 1f; haptic.performHapticFeedback(HapticFeedbackType.LongPress); if (rec.start()) mode = Rec.Held else Tg.toast.value = tr("Микрофон сейчас недоступен"); return true }
    fun shoot(front: Boolean, dual: Boolean) { choose = false; if (camera.any { !ctx.has(it) }) { after = { shoot(front, dual) }; ask.launch(camera.toTypedArray()); return }; Play.stop(); fm.clearFocus(); kb?.hide(); sec = 0f; cig.flare = 1f; haptic.performHapticFeedback(HapticFeedbackType.LongPress); cam = NoteCam(front, dual); mode = Rec.Locked }
    fun swap(dir: Offset) { turn = dir; choose = false; Style.set { copy(noteFirst = !noteFirst) }; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); val p = ctx.getSharedPreferences("app", Context.MODE_PRIVATE); val n = p.getInt("hint", 0); if (n < 3) { p.edit().putInt("hint", n + 1).apply(); hint = true } }
    LaunchedEffect(on) { if (on) { var last = withFrameNanos { it }; var next = 0f; var act = 0f; val limit = 420f
        while (true) withFrameNanos { n -> val dt = ((n - last) / 1e9f).coerceAtMost(.1f); last = n; val c = cam; if (c == null) sec += dt else { sec = c.seconds; c.at = sec }
            if (sec >= next) { next = sec + .08f; val a = if (c == null) (rec.level() / 9000f).coerceIn(0f, 1f) else c.level; cig.level += (a - cig.level) * .45f }; if (sec >= act) { act = sec + 4.5f; Tg.action(chat, true, c != null) }
            if (ash && l.cfg.burn && c?.paused != true) cig.step(dt, 12.5f, limit); if (c != null && sec >= 59.6f && !c.paused) { c.pause(); Tg.toast.value = tr("Минута – максимум для кружка. Отправь его или удали") } } } else cig.level = 0f }
    fun main() { if (text.isNotBlank()) { if (edit != null) Tg.editText(chat, edit.id, text, edit.body !is Body.None, marks) else Tg.sendText(chat, text, reply?.id ?: 0, marks); marks = emptyList(); field = TextFieldValue(""); lines = 1; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); clear() } }
    BackHandler(on) { finish(false) }; BackHandler(panel) { panel = false }; BackHandler(choose) { choose = false }; BackHandler(edit != null) { field = TextFieldValue(""); marks = emptyList(); clear() }

    val ink = if (ash) Color(0xFF121212) else l.text; val dim = if (ash) Color(0xFF5A5A5A) else l.sub; val ts = l.cfg.textSize * l.bodyScale; val row = with(LocalDensity.current) { (ts * 1.32f).sp.toDp() }
    val top = if (ash) 3 else 6; val tube by animateDpAsState(52.dp + row * (lines.coerceIn(1, top) - 1), soft(), label = "tube")
    val side = @Composable { icon: ImageVector, label: String, c: Color, act: () -> Unit -> Box(Modifier.size(44.dp, 48.dp).tap(label, depth = .82f, onClick = act), Alignment.Center) { AnimatedContent(icon, transitionSpec = { scaleIn(bouncy(), .5f) + fadeIn() togetherWith fadeOut(tween(70)) }, label = "i") { I(it, 23.dp, c, label) } } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }; val scroll = rememberScrollState(); val look = remember(marks, ink) { VisualTransformation { s -> TransformedText(buildAnnotatedString { append(s.text); marks.forEach { m -> if (m.end <= s.length) addStyle(when (m.kind) { "b" -> SpanStyle(fontWeight = FontWeight(600)); "i" -> SpanStyle(fontStyle = FontStyle.Italic); "u", "a" -> SpanStyle(textDecoration = TextDecoration.Underline); "s" -> SpanStyle(textDecoration = TextDecoration.LineThrough); "code" -> SpanStyle(fontFamily = FontFamily.Monospace); "e" -> SpanStyle(color = Color.Transparent); else -> SpanStyle(background = ink.copy(alpha = .16f)) }, m.start, m.end) } }, OffsetMapping.Identity) } }
    // The line with the cursor stays in view while the text is longer than the field.
    val foot = with(LocalDensity.current) { 26.dp.toPx() }; LaunchedEffect(field.selection, layout, scroll.maxValue) { val t = layout ?: return@LaunchedEffect; if (scroll.maxValue > 0 && scroll.viewportSize > 0 && t.layoutInput.text.length == field.text.length) { val r = t.getCursorRect(field.selection.end.coerceIn(0, t.layoutInput.text.length)); val lo = (r.bottom + foot - scroll.viewportSize).toInt(); val hi = r.top.toInt(); if (scroll.value < lo) scroll.scrollTo(lo) else if (scroll.value > hi) scroll.scrollTo(hi) } }
    val entry = @Composable { m: Modifier -> Box(m, Alignment.CenterStart) {
        // The field stays in place while recording, so the keyboard does not move the button away from the finger.
        if (on) Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).graphicsLayer { alpha = if (cam?.paused == true) .3f else .35f + .65f * abs(kotlin.math.sin(sec * 3f)) }.background(Color(0xFFE5484D), CircleShape)); Spacer(Modifier.width(9.dp)); T(TextOf.duration(sec.toInt()), 17f, ink, weight = 500); Spacer(Modifier.width(14.dp))
            if (mode == Rec.Held) T(tr("‹ отмена"), 14.5f, dim, Modifier.graphicsLayer { translationX = pull.x.coerceAtMost(0f) * .35f; alpha = (1f + pull.x / 260f).coerceIn(0f, 1f) }, lines = 1) else if (cam?.paused == true) T(tr("пауза"), 14.5f, dim, lines = 1) }
        BasicTextField(field, { if (!on) put(it) }, Modifier.fillMaxWidth().heightIn(max = row * top + 26.dp).graphicsLayer { alpha = if (on) 0f else 1f }.focusRequester(focus).onFocusChanged { if (it.isFocused) { panel = false; choose = false } }.then(if (lines > top) Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val h = 13.dp.toPx(); if (scroll.value > 2) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, h), size = androidx.compose.ui.geometry.Size(size.width, h), blendMode = BlendMode.DstIn); if (scroll.value < scroll.maxValue - 2) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - h, size.height), Offset(0f, size.height - h), androidx.compose.ui.geometry.Size(size.width, h), blendMode = BlendMode.DstIn) } else Modifier).verticalScroll(scroll), textStyle = TextStyle(ink, ts.sp, fontFamily = l.body, lineHeight = (ts * 1.32f).sp), cursorBrush = SolidColor(if (ash) Color(0xFFB4491A) else l.text), visualTransformation = look, onTextLayout = { t: TextLayoutResult -> lines = t.lineCount; layout = t }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) { inner -> Box(Modifier.padding(vertical = 13.dp), Alignment.CenterStart) { if (text.isEmpty()) T(tr("Сообщение"), l.cfg.textSize, dim, lines = 1); inner()
            val t = layout; if (t != null && t.layoutInput.text.length == text.length) Box(Modifier.matchParentSize()) { marks.forEach { m -> if (m.kind == "e" && m.start < text.length) { val r = t.getBoundingBox(m.start); val z = with(LocalDensity.current) { (ts * 1.24f).sp.toDp() }; EmojiView(m.url!!.toLong(), z, ink, Modifier.offset { IntOffset((r.center.x - z.toPx() / 2).toInt(), (r.center.y - z.toPx() / 2).toInt()) }) } } } } } } }
    val send = text.isNotBlank() || mode == Rec.Locked; val goIcon = if (edit != null) Ic.One else if (send) Ic.Send else if (video) Ic.Front else Ic.Mic; val goLabel = if (send) tr("Отправить") else if (video) tr("Записать кружок. Смахни, чтобы переключить на голосовое") else tr("Удерживай, чтобы записать голосовое. Смахни, чтобы переключить на кружок")
    val at = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val hold = Modifier.onGloballyPositioned { at[0] = it }.semantics { contentDescription = goLabel; role = Role.Button; onClick { if (mode == Rec.Locked) finish(true) else if (text.isNotBlank()) main() else if (video) choose = !choose else if (begin()) mode = Rec.Locked; true } }.pointerInput(send, video, chat, edit?.id, reply?.id) { awaitEachGesture {
        val d = awaitFirstDown(); d.consume()
        if (mode == Rec.Locked) { if (waitForUpOrCancellation() != null) finish(true); return@awaitEachGesture }
        if (latest.isNotBlank()) { if (waitForUpOrCancellation() != null) main(); return@awaitEachGesture }
        fun where(p: Offset): Offset { return at[0]?.takeIf { it.isAttached }?.localToWindow(p) ?: p }
        val from = where(d.position); val far = 22 * density; var way = Offset.Zero
        /** 1 released, 2 swiped, null still pressed when the time is over. */
        suspend fun AwaitPointerEventScope.quick(): Int { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == d.id } ?: return 1; way = where(c.position) - from; c.consume(); if (way.getDistance() > far) return 2; if (!c.pressed) return if (way.getDistance() > 9 * density) 2 else 1 } }
        // A finger that is already moving is a swipe, so recording waits for it a little longer.
        var got = withTimeoutOrNull(230) { quick() }; if (got == null && way.getDistance() > 7 * density) got = withTimeoutOrNull(260) { quick() }
        if (got == 2 || got == 1 && !video) { swap(if (got == 1) Offset(0f, -1f) else way / way.getDistance()); while (awaitPointerEvent().changes.any { it.pressed }) {}; return@awaitEachGesture }
        if (video) { choose = !choose; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); if (got == null) while (true) { val e = awaitPointerEvent(); e.changes.forEach { it.consume() }; if (e.changes.none { it.pressed }) break }; return@awaitEachGesture }
        if (!begin()) { ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO)); return@awaitEachGesture }
        if (mode == Rec.Idle) return@awaitEachGesture; pull = Offset.Zero
        while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; pull = where(c.position) - from; c.consume()
            if (pull.x < -110 * density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); finish(false); break }; if (pull.y < -84 * density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); mode = Rec.Locked; pull = Offset.Zero; break }; if (!c.pressed) { finish(true); break } }
    } }
    val grow by animateFloatAsState(if (mode == Rec.Held) 1.45f + cig.level * .35f else 1f, bouncy(), label = "grow")
    /** The new icon arrives from where the finger is going. */
    val ico = @Composable { c: Color, z: Dp -> AnimatedContent(goIcon, transitionSpec = { val both = initialState in listOf(Ic.Mic, Ic.Front) && targetState in listOf(Ic.Mic, Ic.Front); if (both) (slideIn(bouncy()) { IntOffset((-turn.x * it.width * 1.4f).toInt(), (-turn.y * it.height * 1.4f).toInt()) } + fadeIn()) togetherWith (slideOut(tween(150)) { IntOffset((turn.x * it.width * 1.4f).toInt(), (turn.y * it.height * 1.4f).toInt()) } + fadeOut(tween(130))) using SizeTransform(false) else scaleIn(bouncy(), .4f) + fadeIn() togetherWith scaleOut(tween(90)) + fadeOut(tween(80)) }, label = "go") { I(it, z, c) } }
    val attachIt: () -> Unit = { if (on) finish(false) else attach = true }; val smile: () -> Unit = { panel = !panel; if (panel) { kb?.hide(); fm.clearFocus() } else focus.requestFocus() }

    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(edit != null || reply != null, enter = expandVertically(soft()) + fadeIn(), exit = shrinkVertically(soft()) + fadeOut()) { var kept by remember { mutableStateOf(edit ?: reply) }; (edit ?: reply)?.let { kept = it }; kept?.let { m ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).glass(cardShape(), 18.dp, l.smoky).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { I(if (edit != null) Ic.Pen else Ic.Reply, 20.dp, l.sub); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { T(if (edit != null) tr("Изменение") else m.sender ?: if (m.out) tr("Твоё сообщение") else tr("Ответ"), 13.5f, weight = 600, lines = 1); T(m.text.ifBlank { label(m) }.replace('\n', ' '), 14f, l.sub, lines = 1) }; side(Ic.Close, tr("Отменить"), l.sub) { if (edit != null) { field = TextFieldValue(""); marks = emptyList() }; clear() } } } }
        // Formatting appears once a part of the text is selected.
        AnimatedVisibility(!field.selection.collapsed && !on, enter = expandVertically(soft()) + fadeIn(), exit = shrinkVertically(tween(120)) + fadeOut()) { Row(Modifier.padding(horizontal = 12.dp, vertical = 5.dp).fillMaxWidth().glass(RoundedCornerShape(24.dp), 24.dp, l.smoky).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp)) { val a = field.selection.min; val b = field.selection.max
            listOf(Triple("b", Ic.Bold, tr("Жирный")), Triple("i", Ic.Italic, tr("Курсив")), Triple("u", Ic.Under, tr("Подчёркнутый")), Triple("s", Ic.Strike, tr("Зачёркнутый")), Triple("code", Ic.Code, tr("Моноширинный")), Triple("spoiler", Ic.Hide, tr("Скрытый")), Triple("quote", Ic.Quote, tr("Цитата"))).forEach { (k, i, t) -> val lit = marks.any { it.kind == k && it.start <= a && it.end >= b }; side(i, t, if (lit) l.text else l.sub) { marks = mark(marks, k, a, b) } }; side(Ic.Link, tr("Ссылка"), l.sub) { url = true } } }
        Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
            if (ash) {
                // The cigarette itself grows thicker with the text; nothing is laid on top of it.
                Cigarette(cig, live, Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp).fillMaxWidth().height(tube + 14.dp), tall = { tube }) {}
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(tube + 14.dp).padding(vertical = 5.dp), verticalAlignment = if (lines > 1) Alignment.Bottom else Alignment.CenterVertically) { Spacer(Modifier.width(12.dp)); side(if (on) Ic.Trash else Ic.Clip, if (on) tr("Отменить запись") else tr("Прикрепить"), Color.White, attachIt); Spacer(Modifier.width(34.dp))
                    entry(Modifier.weight(1f).align(Alignment.CenterVertically)); if (!on) side(if (panel) Ic.Keys else Ic.Smile, tr("Стикеры и эмодзи"), dim, smile)
                    Box(Modifier.size(48.dp).then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.background(if (on) Color(0xFF161616) else Color.Transparent, CircleShape), Alignment.Center) { ico(if (on) Color(0xFFFFB48A) else ink, 24.dp) }; Spacer(Modifier.width(if (on) 6.dp else 46.dp)) }
            } else Row(Modifier.padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) { val flat = l.bar == Bar.Flat; val shape = remember(l.bar, l.cfg.panel) { if (steel) HexShape(18.dp) else RoundedCornerShape(if (flat) 14.dp else l.cfg.panel.coerceAtLeast(12f).dp + 3.dp) }
                Row(Modifier.weight(1f).padding(bottom = if (steel) 7.dp else 0.dp).heightIn(min = 54.dp).then(if (flat) Modifier.background(l.panel, shape) else Modifier.glass(shape, if (steel) 16.dp else 27.dp, l.smoky)).padding(horizontal = if (steel) 12.dp else 5.dp), verticalAlignment = Alignment.Bottom) { side(if (on) Ic.Trash else Ic.Clip, if (on) tr("Отменить запись") else tr("Прикрепить"), l.text, attachIt); entry(Modifier.weight(1f)); if (!on) side(if (panel) Ic.Keys else Ic.Smile, tr("Стикеры и эмодзи"), l.sub, smile) }
                if (steel) Gem(62.dp, Modifier.then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .4f + .5f * cig.level), Color.Transparent), radius = size.width * .85f), radius = size.width) }, flash = if (on) .25f + cig.level else 0f) { ico(Color.White, 25.dp) }
                else Box(Modifier.size(54.dp).then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.background(l.accent, if (flat) RoundedCornerShape(14.dp) else CircleShape), Alignment.Center) { ico(l.onAccent, 25.dp) } }
            androidx.compose.animation.AnimatedVisibility(mode == Rec.Held, Modifier.align(Alignment.TopEnd).offset(y = (-76).dp).padding(end = if (ash) 12.dp else 18.dp), enter = scaleIn(bouncy()) + fadeIn(), exit = scaleOut(tween(110)) + fadeOut()) { Column(Modifier.graphicsLayer { translationY = pull.y.coerceIn(-220f, 0f) * .4f }.glass(CircleShape, 20.dp, l.smoky).padding(horizontal = 11.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { I(Ic.Lock, 20.dp, label = tr("Потяни вверх, чтобы не держать")); I(Ic.Up, 15.dp, l.sub) } }
            // Which camera to start with.
            androidx.compose.animation.AnimatedVisibility(choose && video && !on && text.isBlank(), Modifier.align(Alignment.TopEnd).offset(y = (-66).dp).padding(end = if (ash) 34.dp else 10.dp), enter = scaleIn(bouncy(), .3f, TransformOrigin(.9f, 1.3f)) + fadeIn(), exit = scaleOut(tween(130), .4f, TransformOrigin(.9f, 1.3f)) + fadeOut()) { Row(Modifier.glass(RoundedCornerShape(29.dp), 29.dp, l.smoky).padding(4.dp), Arrangement.spacedBy(2.dp)) {
                listOf(Triple(Ic.Photo, tr("Основная камера")) { shoot(false, false) }, Triple(Ic.Front, tr("Фронтальная камера")) { shoot(true, false) }, Triple(Ic.Duo, tr("Двойной кружок: обе камеры сразу")) { shoot(false, true) }).forEach { (i, t, f) -> Box(Modifier.size(50.dp).tap(t, depth = .82f, onClick = f).background(l.text.copy(alpha = .1f), CircleShape), Alignment.Center) { I(i, 24.dp, l.text, t) } } } }
            androidx.compose.animation.AnimatedVisibility(hint && !choose, Modifier.align(Alignment.TopEnd).offset(y = (-46).dp).padding(end = 16.dp), enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut()) { Box(Modifier.glass(RoundedCornerShape(16.dp), 16.dp, l.smoky).padding(horizontal = 13.dp, vertical = 8.dp)) { T(if (video) tr("Теперь кружок. Смахни кнопку, чтобы вернуть голосовое") else tr("Теперь голосовое. Смахни кнопку, чтобы вернуть кружок"), 13f) } }
        }
        AnimatedVisibility(panel, enter = expandVertically(soft(), Alignment.Top), exit = shrinkVertically(soft(), Alignment.Top)) { StickerPanel({ insert(it) }, { insert(it.emoji.ifBlank { "🙂" }, it.id) }, { Tg.sendSticker(chat, it, reply?.id ?: 0); clear() }) { Tg.sendGif(chat, it, reply?.id ?: 0); clear() } }
        Spacer(Modifier.navigationBarsPadding().height(8.dp))
    }
    // The camera screen itself lives in the chat, over everything but this bar. When it closes by itself, the bar returns to rest.
    val filmed = remember { booleanArrayOf(false) }; LaunchedEffect(cam) { if (cam != null) filmed[0] = true else if (filmed[0]) { filmed[0] = false; if (mode != Rec.Idle) { mode = Rec.Idle; cig.fresh() } } }
    if (attach) AttachSheet({ attach = false }) { uris, file, album, cap -> val r = reply?.id ?: 0; attach = false; clear(); Attach.scope.launch { Attach.sendAll(ctx.applicationContext, chat, uris, file, album, cap, r) } }
    if (url) { var u by remember { mutableStateOf("") }; Sheet({ url = false }) { Title(tr("Ссылка на выделенном"), 24f, Modifier.padding(12.dp)); Field(u, { u = it }, "https://", type = KeyboardType.Uri); Spacer(Modifier.height(12.dp)); MainBtn(tr("Поставить"), enabled = u.isNotBlank()) { val a = field.selection.min; val b = field.selection.max; marks = marks.filter { it.kind != "a" || it.end <= a || it.start >= b } + Span(a, b, "a", u.trim().let { if ("://" in it) it else "https://${it}" }); url = false } } }
}
