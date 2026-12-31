package app.customgram.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import app.customgram.core.*
import kotlinx.coroutines.*

fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
private enum class Rec { Idle, Held, Locked }

/** Message field. Hold the round button to record: slide left to cancel, up to lock. A tap on it switches between voice and round video. */
@Composable fun InputBar(chat: Long, reply: MsgUi?, edit: MsgUi?, cig: CigState, clear: () -> Unit) {
    val l = LocalLook.current; val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current; val focus = remember { FocusRequester() }; val fm = LocalFocusManager.current; val kb = LocalSoftwareKeyboardController.current
    var field by remember(chat) { mutableStateOf(TextFieldValue(Tg.draft(chat)).let { it.copy(selection = TextRange(it.text.length)) }) }; val text = field.text; var lines by remember { mutableIntStateOf(1) }; var attach by remember { mutableStateOf(false) }; var panel by remember { mutableStateOf(false) }
    val rec = remember { Recorder(ctx) }; var mode by remember { mutableStateOf(Rec.Idle) }; var sec by remember { mutableFloatStateOf(0f) }; var pull by remember { mutableStateOf(Offset.Zero) }; val video = l.cfg.noteFirst; var cam by remember { mutableStateOf<NoteCam?>(null) }
    val latest by rememberUpdatedState(text); val editing by rememberUpdatedState(edit); val live = l.cfg.motion; val on = mode != Rec.Idle
    LaunchedEffect(edit?.id) { if (edit != null) { field = TextFieldValue(edit.text, TextRange(edit.text.length)); runCatching { focus.requestFocus(); kb?.show() } } }; LaunchedEffect(reply?.id) { if (reply != null) runCatching { focus.requestFocus(); kb?.show() } }
    DisposableEffect(chat) { onDispose { rec.stop(false); if (editing == null) Tg.saveDraft(chat, latest) } }
    LaunchedEffect(text.isNotEmpty(), chat) { if (text.isNotEmpty() && edit == null) while (true) { val was = latest; delay(4500); if (was != latest) Tg.action(chat, false) } }

    fun finish(send: Boolean) { if (mode == Rec.Idle) return; val r = reply?.id ?: 0; mode = Rec.Idle; pull = Offset.Zero
        if (cam != null) cam?.stop(send) { f, side, s -> Tg.sendNote(chat, f, side, s, r); clear() } else rec.stop(send)?.let { (f, s, w) -> Tg.sendVoice(chat, f, s, w, r); clear() }
        if (l.ash && l.cfg.burn) scope.launch { cig.fresh() } }
    fun begin(): Boolean { val need = if (video) listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) else listOf(Manifest.permission.RECORD_AUDIO); if (need.any { !ctx.has(it) }) return false
        VoicePlayer.stop(); sec = 0f; cig.flare = 1f; haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (video) { cam = NoteCam(); mode = Rec.Held } else if (rec.start()) mode = Rec.Held else { Tg.toast.value = "Микрофон сейчас недоступен"; return true }; return true }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { m -> if (m.values.any { !it }) Tg.toast.value = if (video) "Для кружка нужны камера и микрофон" else "Для голосового нужен микрофон" }
    LaunchedEffect(on) { if (on) { var last = withFrameNanos { it }; var next = 0f; var act = 0f; val limit = 420f
        while (true) withFrameNanos { n -> val dt = ((n - last) / 1e9f).coerceAtMost(.1f); last = n; if (cam == null || cam?.rolling == true) sec += dt
            if (sec >= next) { next = sec + .08f; val a = if (cam == null) (rec.level() / 9000f).coerceIn(0f, 1f) else .25f; cig.level += (a - cig.level) * .45f }; if (sec >= act) { act = sec + 4.5f; Tg.action(chat, true, video) }
            if (l.ash && l.cfg.burn) cig.step(dt, 12.5f, limit); if (cam != null && sec >= 60f) scope.launch { finish(true) } } } else cig.level = 0f }
    fun main() { if (text.isNotBlank()) { if (edit != null) Tg.editText(chat, edit.id, text, edit.body !is Body.None) else Tg.sendText(chat, text, reply?.id ?: 0); field = TextFieldValue(""); lines = 1; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); clear() } }
    BackHandler(on) { finish(false) }; BackHandler(panel) { panel = false }; BackHandler(edit != null) { field = TextFieldValue(""); clear() }

    val ink = if (l.ash) Color(0xFF121212) else l.text; val hint = if (l.ash) Color(0xFF5A5A5A) else l.sub; val tall = l.ash && lines > 1
    val side = @Composable { icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, c: Color, act: () -> Unit -> Box(Modifier.size(44.dp, 48.dp).tap(label, depth = .82f, onClick = act), Alignment.Center) { AnimatedContent(icon, transitionSpec = { scaleIn(bouncy(), .5f) + fadeIn() togetherWith fadeOut(tween(70)) }, label = "i") { I(it, 23.dp, c, label) } } }
    val entry = @Composable { m: Modifier -> Box(m, Alignment.CenterStart) {
        // The field stays in place while recording, so the keyboard does not move the button away from the finger.
        if (on) Row(Modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).graphicsLayer { alpha = .35f + .65f * kotlin.math.abs(kotlin.math.sin(sec * 3f)) }.background(Color(0xFFE5484D), CircleShape)); Spacer(Modifier.width(9.dp)); T(TextOf.duration(sec.toInt()), 17f, ink, weight = 500); Spacer(Modifier.width(14.dp))
            if (mode == Rec.Held) T("‹ отмена", 14.5f, hint, Modifier.graphicsLayer { translationX = pull.x.coerceAtMost(0f) * .35f; alpha = (1f + pull.x / 260f).coerceIn(0f, 1f) }, lines = 1) }
        BasicTextField(field, { if (!on) { field = it; if (it.text.isEmpty()) lines = 1 } }, Modifier.fillMaxWidth().graphicsLayer { alpha = if (on) 0f else 1f }.focusRequester(focus).onFocusChanged { if (it.isFocused) panel = false }, textStyle = TextStyle(ink, l.cfg.textSize.sp, fontFamily = Golos, lineHeight = (l.cfg.textSize * 1.32f).sp), cursorBrush = SolidColor(if (l.ash) Color(0xFFB4491A) else l.text), maxLines = 6, onTextLayout = { t: TextLayoutResult -> lines = t.lineCount }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) { inner -> Box(Modifier.padding(vertical = 13.dp), Alignment.CenterStart) { if (text.isEmpty()) T("Сообщение", l.cfg.textSize, hint, lines = 1); inner() } } } }
    val send = text.isNotBlank() || mode == Rec.Locked; val goIcon = if (edit != null) Ic.One else if (send) Ic.Send else if (video) Ic.Cam else Ic.Mic; val goLabel = if (send) "Отправить" else if (video) "Удерживай, чтобы записать кружок" else "Удерживай, чтобы записать голосовое"
    val at = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val hold = Modifier.onGloballyPositioned { at[0] = it }.semantics { contentDescription = goLabel; role = Role.Button; onClick { if (mode == Rec.Locked) finish(true) else if (text.isNotBlank()) main() else if (begin()) mode = Rec.Locked; true } }.pointerInput(send, video, chat, edit?.id, reply?.id) { awaitEachGesture {
        val d = awaitFirstDown(); d.consume()
        if (mode == Rec.Locked) { if (waitForUpOrCancellation() != null) finish(true); return@awaitEachGesture }
        if (latest.isNotBlank()) { if (waitForUpOrCancellation() != null) main(); return@awaitEachGesture }
        val up = withTimeoutOrNull(210) { waitForUpOrCancellation() }
        if (up != null) { Style.set { copy(noteFirst = !noteFirst) }; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); return@awaitEachGesture }
        if (!begin()) { ask.launch(if (video) arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO) else arrayOf(Manifest.permission.RECORD_AUDIO)); return@awaitEachGesture }
        if (mode == Rec.Idle) return@awaitEachGesture; pull = Offset.Zero
        fun where(p: Offset): Offset { return at[0]?.takeIf { it.isAttached }?.localToWindow(p) ?: p }
        val from = where(d.position)
        while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id } ?: break; pull = where(c.position) - from; c.consume()
            if (pull.x < -110 * density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); finish(false); break }; if (pull.y < -84 * density) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); mode = Rec.Locked; pull = Offset.Zero; break }; if (!c.pressed) { finish(true); break } }
    } }
    val grow by animateFloatAsState(if (mode == Rec.Held) 1.45f + cig.level * .35f else 1f, bouncy(), label = "grow")

    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(edit != null || reply != null, enter = expandVertically(soft()) + fadeIn(), exit = shrinkVertically(soft()) + fadeOut()) { var kept by remember { mutableStateOf(edit ?: reply) }; (edit ?: reply)?.let { kept = it }; kept?.let { m ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp).glass(cardShape(), 18.dp, l.smoky).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) { I(if (edit != null) Ic.Pen else Ic.Reply, 20.dp, l.sub); Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { T(if (edit != null) "Изменение" else m.sender ?: if (m.out) "Твоё сообщение" else "Ответ", 13.5f, weight = 600, lines = 1); T(m.text.ifBlank { label(m) }.replace('\n', ' '), 14f, l.sub, lines = 1) }; side(Ic.Close, "Отменить", l.sub) { if (edit != null) field = TextFieldValue(""); clear() } } } }
        Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
            if (l.ash) {
                // Long text spreads onto a sheet of the same paper above the cigarette.
                if (tall) Box(Modifier.matchParentSize().padding(start = 84.dp, end = 74.dp, bottom = 9.dp)) { Box(Modifier.fillMaxSize().shadow(10.dp, RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(Color(0xFFEDEDEB), Color(0xFFDCDCDA))), RoundedCornerShape(12.dp))) }
                Box(Modifier.align(Alignment.BottomCenter)) { Cigarette(cig, live, Modifier.padding(horizontal = 6.dp).fillMaxWidth().height(66.dp)) {} }
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 66.dp).padding(vertical = 5.dp), verticalAlignment = if (tall) Alignment.Bottom else Alignment.CenterVertically) { Spacer(Modifier.width(12.dp)); side(if (on) Ic.Trash else Ic.Clip, if (on) "Отменить запись" else "Прикрепить", Color.White) { if (on) finish(false) else attach = true }; Spacer(Modifier.width(34.dp))
                    entry(Modifier.weight(1f)); if (!on) side(if (panel) Ic.Keys else Ic.Smile, "Стикеры и эмодзи", hint) { panel = !panel; if (panel) { kb?.hide(); fm.clearFocus() } else focus.requestFocus() }
                    Box(Modifier.size(48.dp).then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.background(if (on) Color(0xFF161616) else Color.Transparent, CircleShape), Alignment.Center) { AnimatedContent(goIcon, transitionSpec = { scaleIn(bouncy(), .4f) + fadeIn() togetherWith scaleOut(tween(90)) + fadeOut(tween(80)) }, label = "go") { I(it, 24.dp, if (on) Color(0xFFFFB48A) else ink) } }; Spacer(Modifier.width(if (on) 6.dp else 46.dp)) }
            } else Row(Modifier.padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) { val shape = remember(l.cfg.theme) { if (l.pendant) HexShape(18.dp) else RoundedCornerShape(27.dp) }
                Row(Modifier.weight(1f).padding(bottom = if (l.pendant) 7.dp else 0.dp).heightIn(min = 54.dp).glass(shape, if (l.pendant) 16.dp else 27.dp, l.smoky).padding(start = if (l.pendant) 12.dp else 5.dp, end = if (l.pendant) 12.dp else 5.dp), verticalAlignment = Alignment.Bottom) { side(if (on) Ic.Trash else Ic.Clip, if (on) "Отменить запись" else "Прикрепить", l.text) { if (on) finish(false) else attach = true }; entry(Modifier.weight(1f)); if (!on) side(if (panel) Ic.Keys else Ic.Smile, "Стикеры и эмодзи", l.sub) { panel = !panel; if (panel) { kb?.hide(); fm.clearFocus() } else focus.requestFocus() } }
                val ico = @Composable { AnimatedContent(goIcon, transitionSpec = { scaleIn(bouncy(), .4f) + fadeIn() togetherWith scaleOut(tween(90)) + fadeOut(tween(80)) }, label = "go") { I(it, 25.dp, if (l.pendant) Color.White else l.onAccent) } }
                if (l.pendant) Gem(62.dp, Modifier.then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.drawBehind { drawCircle(Brush.radialGradient(listOf(l.cfg.stone.color.copy(alpha = .4f + .5f * cig.level), Color.Transparent), radius = size.width * .85f), radius = size.width) }, flash = if (on) .25f + cig.level else 0f) { ico() }
                else Box(Modifier.size(54.dp).then(hold).graphicsLayer { scaleX = grow; scaleY = grow }.background(l.accent, RoundedCornerShape(27.dp)), Alignment.Center) { ico() } }
            androidx.compose.animation.AnimatedVisibility(mode == Rec.Held, Modifier.align(Alignment.TopEnd).offset(y = (-76).dp).padding(end = if (l.ash) 12.dp else 18.dp), enter = scaleIn(bouncy()) + fadeIn(), exit = scaleOut(tween(110)) + fadeOut()) { Column(Modifier.graphicsLayer { translationY = pull.y.coerceIn(-220f, 0f) * .4f }.glass(CircleShape, 20.dp, l.smoky).padding(horizontal = 11.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) { I(Ic.Lock, 20.dp, label = "Потяни вверх, чтобы не держать"); I(Ic.Up, 15.dp, l.sub) } }
        }
        AnimatedVisibility(panel, enter = expandVertically(soft(), Alignment.Top), exit = shrinkVertically(soft(), Alignment.Top)) { StickerPanel({ e -> field = field.let { f -> val a = f.selection.min; TextFieldValue(f.text.replaceRange(a, f.selection.max, e), TextRange(a + e.length)) } }, { Tg.sendSticker(chat, it, reply?.id ?: 0); clear() }) { Tg.sendGif(chat, it, reply?.id ?: 0); clear() } }
        Spacer(Modifier.navigationBarsPadding().height(8.dp))
    }
    cam?.let { c -> NoteOverlay(c, { sec / 60f }, l) { cam = null; if (mode != Rec.Idle) { mode = Rec.Idle; scope.launch { cig.fresh() } } } }
    if (attach) AttachSheet({ attach = false }) { uris, file, album, cap -> val r = reply?.id ?: 0; attach = false; clear(); Attach.scope.launch { Attach.sendAll(ctx.applicationContext, chat, uris, file, album, cap, r) } }
}
