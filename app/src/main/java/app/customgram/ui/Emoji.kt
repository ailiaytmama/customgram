package app.customgram.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import app.customgram.core.*
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import kotlinx.coroutines.*
import java.io.File
import java.util.zip.GZIPInputStream
import kotlin.math.*

/** One shared animation clock for all small moving pictures; it runs only while something needs it. */
object Beat { val t = mutableFloatStateOf(0f); var users by mutableIntStateOf(0) }
@Composable fun BeatHost() { val on = Beat.users > 0; val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current; if (on) LaunchedEffect(owner) { owner.lifecycle.let { lc -> var last = 0L; while (true) { if (!lc.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) { delay(300); last = 0L; continue }; withFrameNanos { n -> if (last == 0L) last = n else if (n - last > 38_000_000) { Beat.t.floatValue += ((n - last) / 1e9f).coerceAtMost(.1f); last = n } } } } } }
@Composable private fun useBeat(on: Boolean) = DisposableEffect(on) { if (on) Beat.users++; onDispose { if (on) Beat.users-- } }

/** Animation unrolled into ready bitmaps: drawing a frame costs no more than drawing a picture. */
class Strip(val frames: List<Bitmap>, val seconds: Float) { val bytes = frames.sumOf { it.allocationByteCount } }
object Strips {
    private val cache = object : LruCache<String, Strip>(56 * 1024 * 1024) { override fun sizeOf(k: String, v: Strip) = maxOf(1, v.bytes) }
    @OptIn(ExperimentalCoroutinesApi::class) private val work = Dispatchers.Default.limitedParallelism(2)
    fun ready(path: String, px: Int, fps: Int): Strip? = cache.get("${path}:${px}:${fps}")
    suspend fun load(path: String, kind: String, px: Int, fps: Int): Strip? = ready(path, px, fps) ?: withContext(work) { ready(path, px, fps) ?: runCatching { if (kind == "tgs") tgs(path, px, fps) else Webm.frames(File(path), px, fps).let { (l, ms) -> Strip(l, l.size * ms / 1000f) } }.onFailure { android.util.Log.w("Strips", "${kind} ${path}", it) }.getOrNull()?.also { cache.put("${path}:${px}:${fps}", it) } }
    private suspend fun tgs(path: String, px: Int, fps: Int): Strip? { val c = GZIPInputStream(File(path).inputStream()).use { LottieCompositionFactory.fromJsonInputStreamSync(it, null).value } ?: return null; val sec = c.duration / 1000f; val n = (sec * fps).toInt().coerceIn(1, 90); val d = LottieDrawable(); d.setComposition(c); d.setBounds(0, 0, px, px); val out = ArrayList<Bitmap>(n)
        for (i in 0 until n) { currentCoroutineContext().ensureActive(); val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(b); d.progress = i / n.toFloat(); d.setBounds(0, 0, px, px); d.draw(cv); out += b }; return Strip(out, sec) }
}

/** Animated picture of any format, drawn from a strip. */
@Composable fun Moving(fileId: Int, path: String?, kind: String, thumb: Pic?, modifier: Modifier, tint: Color? = null, live: Boolean = true, px: Int = 72, fps: Int = 24) {
    val st by remember(fileId) { Tg.file(fileId, path) }.collectAsState(); val p = st.path; LaunchedEffect(fileId) { if (st.path == null) Tg.download(fileId, 5) }
    val go = live && LocalLook.current.cfg.motion; val s by produceState(p?.let { Strips.ready(it, px, fps) }, p, px) { if (value == null && p != null) value = Strips.load(p, kind, px, fps) }; val strip = s; useBeat(go && strip != null && strip.frames.size > 1); val f = remember(tint) { tint?.let { ColorFilter.tint(it) } }; val shift = remember { kotlin.random.Random.nextFloat() }
    if (strip == null) { if (thumb != null) Remote(thumb, modifier, ContentScale.Fit, filter = f) else Box(modifier); return }
    val paint = remember(f) { Paint().apply { colorFilter = f; filterQuality = FilterQuality.Medium } }
    Spacer(modifier.drawBehind { val n = strip.frames.size; val i = if (go && n > 1) ((Beat.t.floatValue / strip.seconds + shift) * n).toInt() % n else 0; val b = strip.frames[i]; val k = min(size.width / b.width, size.height / b.height); drawIntoCanvas { c -> c.save(); c.translate((size.width - b.width * k) / 2, (size.height - b.height * k) / 2); c.scale(k, k); c.drawImage(b.asImageBitmap(), androidx.compose.ui.geometry.Offset.Zero, paint); c.restore() } })
}
@Composable fun EmojiIcon(s: StickerUi, size: Dp, tint: Color, modifier: Modifier = Modifier, live: Boolean = true, small: Boolean = false) { val c = if (s.tint) tint else null; val m = modifier.size(size)
    if (s.anim == null) Remote(Pic(s.fileId, s.path, null, s.w, s.h), m, ContentScale.Fit, filter = c?.let { ColorFilter.tint(it) }) else if (size > 56.dp && s.anim == "tgs" && c == null) StickerView(s.fileId, s.path, s.anim, s.thumb, m, live) else Moving(s.fileId, s.path, s.anim, s.thumb, m, c, live, if (small) 54 else if (size > 40.dp) 128 else 72, if (small) 15 else 24) }
/** Custom emoji by its id. */
@Composable fun EmojiView(id: Long, size: Dp, tint: Color = LocalLook.current.accent, modifier: Modifier = Modifier, live: Boolean = true) { val s by remember(id) { Tg.emoji(id) }.collectAsState(); s?.let { EmojiIcon(it, size, tint, modifier, live) } ?: Box(modifier.size(size)) }

/** Emoji status, Premium star or the mark of a verified chat. */
@Composable fun Badge(badge: Long, mark: Int, size: Dp, modifier: Modifier = Modifier) { val l = LocalLook.current; val c = if (l.ash) Color.White else lerp(l.accent, Color.White, .35f)
    if (mark == 2) I(Ic.Verified, size, c, tr("подтверждён"), modifier); if (badge != 0L) EmojiView(badge, size, c, modifier) else if (mark == 1) I(Ic.Star, size * .92f, c, "Premium", modifier) }
@Composable fun Name(s: String, size: Float, badge: Long, mark: Int, modifier: Modifier = Modifier, color: Color = LocalLook.current.text, lines: Int = 1) = Row(modifier, verticalAlignment = Alignment.CenterVertically) { Title(s, size, Modifier.weight(1f, false), color, lines); if (badge != 0L || mark != 0) { Spacer(Modifier.width((size * .28f).dp)); Badge(badge, mark, (size * 1.16f).dp) } }

/** Message text with formatting, links and custom emoji. */
@Composable fun RichText(m: MsgUi, ink: Color, l: Look, ctx: Context, media: Boolean, stamp: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }; val es = remember(m.spans) { m.spans.filter { it.kind == "e" }.sortedBy { it.start } }; val only = remember(m.text, m.spans) { es.size in 1..6 && m.text.filterIndexed { i, c -> !c.isWhitespace() && es.none { i in it.start until it.end } }.isEmpty() }
    val size = l.cfg.textSize * l.bodyScale; val big = if (only) (if (es.size <= 2) 3.6f else 2.4f) else 1.32f
    val a = remember(m.text, m.spans, ink, shown) { buildAnnotatedString {
        var p = 0; es.forEach { e -> if (e.start >= p) { append(m.text.substring(p, e.start)); appendInlineContent("e" + e.url, m.text.substring(e.start, e.end)); p = e.end } }; append(m.text.substring(p))
        m.spans.forEach { s -> when (s.kind) {
            "b" -> addStyle(SpanStyle(fontWeight = FontWeight(600)), s.start, s.end); "i" -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), s.start, s.end); "u" -> addStyle(SpanStyle(textDecoration = TextDecoration.Underline), s.start, s.end); "s" -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s.start, s.end)
            "code" -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = ink.copy(alpha = .1f)), s.start, s.end); "quote" -> addStyle(SpanStyle(fontStyle = FontStyle.Italic, background = ink.copy(alpha = .08f)), s.start, s.end); "spoiler" -> if (!shown) addStyle(SpanStyle(color = Color.Transparent, background = ink.copy(alpha = .55f)), s.start, s.end); "e" -> {}
            "a" -> addLink(LinkAnnotation.Url(s.url!!, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) { link(ctx, s.url) }, s.start, s.end); else -> addStyle(SpanStyle(fontWeight = FontWeight(500)), s.start, s.end) } } } }
    val inl = remember(es, size, ink) { es.mapNotNull { it.url?.toLongOrNull() }.distinct().associate { id -> "e${id}" to InlineTextContent(Placeholder((size * big).sp, (size * big).sp, PlaceholderVerticalAlign.TextCenter)) { EmojiView(id, with(androidx.compose.ui.platform.LocalDensity.current) { (size * big).sp.toDp() }, ink) } } }
    val mod = if (m.spans.any { it.kind == "spoiler" } && !shown) Modifier.tap(tr("Показать скрытый текст")) { shown = true } else Modifier; val lead = if (only) (size * big * 1.15f).sp else (size * l.cfg.leading).sp; val gap = l.cfg.spacing.sp * .1f
    if (inline(m) && !media) Row(verticalAlignment = Alignment.Bottom) { Text(a, mod.weight(1f, false), ink, fontSize = size.sp, fontFamily = l.body, lineHeight = lead, letterSpacing = gap, inlineContent = inl); Spacer(Modifier.width(9.dp)); Row(Modifier.padding(bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) { stamp() } }
    else Text(a, mod, ink, fontSize = size.sp, fontFamily = l.body, lineHeight = lead, letterSpacing = gap, inlineContent = inl)
}
fun inline(m: MsgUi) = m.text.length in 1..25 && m.reactions.isEmpty() && '\n' !in m.text && m.body is Body.None

/** Moves formatting along with the text while it is edited. A touched custom emoji loses its mark, everything else stretches or shrinks. */
fun shift(marks: List<Span>, old: String, new: String): List<Span> { if (old == new || marks.isEmpty()) return marks; val top = min(old.length, new.length); var a = 0; while (a < top && old[a] == new[a]) a++; var q = 0; while (q < top - a && old[old.length - 1 - q] == new[new.length - 1 - q]) q++; val b = old.length - q; val d = new.length - old.length
    return marks.mapNotNull { m -> if (m.end <= a) m else if (m.start >= b) m.copy(start = m.start + d, end = m.end + d) else if (m.kind == "e") null else { val s = if (m.start < a) m.start else a; val e = if (m.end >= b) m.end + d else a; if (e <= s) null else m.copy(start = s, end = e) } } }
/** Switches a format on or off for the selected part. */
fun mark(marks: List<Span>, kind: String, a: Int, b: Int, url: String? = null): List<Span> { val whole = marks.any { it.kind == kind && it.start <= a && it.end >= b }; val rest = marks.flatMap { m -> if (m.kind != kind || m.end <= a || m.start >= b) listOf(m) else listOfNotNull(if (m.start < a) m.copy(end = a) else null, if (m.end > b) m.copy(start = b) else null) }; return if (whole) rest else rest + Span(a, b, kind, url) }

/** Custom emoji picked lately, newest first. Telegram keeps no such list for messages, so it lives on the phone. */
object LastEmoji { private const val MAX = 64; private fun p() = Style.app?.getSharedPreferences("app", Context.MODE_PRIVATE)
    fun all(): List<Long> = p()?.getString("lastEmoji", null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
    fun add(id: Long) { if (id == 0L) return; val l = (listOf(id) + all().filter { it != id }).take(MAX); p()?.edit()?.putString("lastEmoji", l.joinToString(","))?.apply() } }

/** Sets of custom emoji, for messages, reactions and the status. */
@Composable fun CustomEmoji(modifier: Modifier = Modifier, status: Boolean = false, onPick: (StickerUi) -> Unit) { val pick = { s: StickerUi -> if (!status) LastEmoji.add(s.id); onPick(s) }; val l = LocalLook.current; val premium by Tg.premium.collectAsState(); val run = rememberDo(); var tick by remember { mutableIntStateOf(0) }
    val sets by produceState<List<SetUi>?>(null, tick) { value = More.emojiSets() }; val ideas by produceState<List<SetUi>>(emptyList(), sets?.size) { val own = sets.orEmpty().map { it.id }.toSet(); value = More.emojiIdeas().filter { it.id !in own } }; var at by remember { mutableLongStateOf(0L) }; val first by produceState(if (status) emptyList() else LastEmoji.all(), at) { if (status) { if (value.isEmpty()) value = More.statuses() } else if (at == 0L) value = LastEmoji.all() }
    // With nothing picked yet the first set opens instead of an empty page.
    LaunchedEffect(sets, status) { if (at == 0L && !status && first.isEmpty()) sets?.firstOrNull()?.let { at = it.id } }; val list by produceState<List<StickerUi>?>(null, at) { value = null; if (at != 0L) value = More.set(at) }
    Column(modifier) {
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { item { SetTab(at == 0L, tr("Недавние"), { at = 0L }) { I(Ic.Clock, 23.dp) } }; items(sets.orEmpty() + ideas, key = { it.id }) { s -> SetTab(at == s.id, s.title, { at = s.id }) { s.cover?.let { EmojiIcon(it, 29.dp, l.text, live = false, small = true) } ?: T(s.title.take(1), 17f) } } }
        if (!premium) T(if (status) tr("Статус из эмодзи Telegram разрешает только с Premium.") else tr("Без Premium такие эмодзи отправляются только в Избранное."), 13f, l.sub, Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
        LazyVerticalGrid(GridCells.Adaptive(44.dp), contentPadding = PaddingValues(8.dp)) {
            if (at == 0L) items(first, key = { it }) { id -> Box(Modifier.size(44.dp).tap(tr("Эмодзи"), depth = .75f) { Tg.emoji(id).value?.let(pick) }, Alignment.Center) { EmojiView(id, 32.dp, l.text) } }
            if (at == 0L && first.isEmpty() && !status && sets?.isEmpty() != true) item(span = { GridItemSpan(maxLineSpan) }) { T(tr("Здесь будут эмодзи, которые ты выбирал недавно."), 15f, l.sub, Modifier.padding(14.dp)) }
            if (at != 0L) { ideas.firstOrNull { it.id == at }?.let { s -> item(span = { GridItemSpan(maxLineSpan) }) { Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) { T(s.title, 15f, weight = 500, modifier = Modifier.weight(1f)); Chip(tr("Добавить"), false, Ic.Plus) { run { More.addSet(s.id); tick++ } } } } }
                items(list.orEmpty(), key = { it.id }) { s -> Box(Modifier.size(44.dp).tap(tr("Эмодзи ") + s.emoji, depth = .75f) { pick(s) }, Alignment.Center) { EmojiIcon(s, 32.dp, l.text, small = true) } } }
            if (sets?.isEmpty() == true && ideas.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { T(tr("Здесь появятся наборы эмодзи из твоего аккаунта."), 15f, l.sub, Modifier.padding(14.dp)) } } }
}
