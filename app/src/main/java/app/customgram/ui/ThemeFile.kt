package app.customgram.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import app.customgram.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.zip.*

/** Reads themes of Telegram for Android, Desktop, iOS and Telegram X, and reads and writes the app's own files. */
object ThemeFile {
    val ask = MutableStateFlow<Pair<File, String>?>(null)
    private val kinds = listOf("attheme", "tdesktop-theme", "tdesktop-palette", "tgios-theme", "tgx-theme", "cgtheme")
    fun fits(name: String) = name.substringAfterLast('.', "").lowercase() in kinds
    class Raw(val colors: Map<String, Long>, val picture: ByteArray? = null, val name: String? = null)
    private val ints = MapSerializer(String.serializer(), String.serializer())

    /** #RRGGBB, #AARRGGBB or a signed number, as Telegram for Android writes them. */
    private fun android(v: String): Long? = if (v.startsWith("#")) v.drop(1).toLongOrNull(16)?.let { if (v.length <= 7) it or 0xFF000000 else it } else v.toLongOrNull()?.and(0xFFFFFFFFL)
    fun attheme(b: ByteArray): Raw { val mark = "WPS\n".toByteArray(); val end = "\nWPE".toByteArray(); fun find(p: ByteArray, from: Int): Int { var i = from; while (i <= b.size - p.size) { var k = 0; while (k < p.size && b[i + k] == p[k]) k++; if (k == p.size) return i; i++ }; return -1 }
        val at = find(mark, 0); val text = String(b, 0, if (at < 0) b.size else at, Charsets.UTF_8); val stop = if (at < 0) -1 else find(end, at).let { if (it < 0) b.size else it }
        return Raw(text.lineSequence().mapNotNull { l -> val k = l.substringBefore("//").trim(); val e = k.indexOf('='); if (e <= 0) null else android(k.substring(e + 1).trim())?.let { k.substring(0, e).trim() to it } }.toMap(), if (at < 0) null else b.copyOfRange(at + mark.size, stop)) }
    /** key: value; where the value is #rrggbb, #rrggbbaa or the name of another key. */
    fun palette(text: String): Map<String, Long> { val raw = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL).replace(text, "").lineSequence().map { it.substringBefore("//") }.joinToString("\n").split(';').mapNotNull { val e = it.indexOf(':'); if (e <= 0) null else it.substring(0, e).trim() to it.substring(e + 1).trim() }.toMap()
        fun get(v: String?, n: Int): Long? = if (v == null || n > 12) null else if (v.startsWith("#")) v.drop(1).toLongOrNull(16)?.let { if (v.length > 7) (it shr 8) or ((it and 255) shl 24) else it or 0xFF000000 } else get(raw[v], n + 1)
        return raw.mapNotNull { (k, v) -> get(v, 0)?.let { k to it } }.toMap() }
    /** Indented lists of iOS turned into dotted paths. */
    fun tree(text: String): Map<String, String> { val path = ArrayList<Pair<Int, String>>(); val out = LinkedHashMap<String, String>(); text.lineSequence().forEach { l -> if (l.isBlank()) return@forEach; val pad = l.length - l.trimStart().length; val e = l.indexOf(':'); if (e < 0) return@forEach; while (path.isNotEmpty() && path.last().first >= pad) path.removeAt(path.lastIndex); val k = l.substring(0, e).trim(); val v = l.substring(e + 1).trim(); if (v.isEmpty()) path += pad to k else out[(path.map { it.second } + k).joinToString(".")] = v }; return out }
    private fun unzip(f: File): Map<String, ByteArray> { val out = HashMap<String, ByteArray>(); var total = 0L; ZipInputStream(f.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; if (e.isDirectory || out.size > 40) continue; val b = z.readNBytesCompat(24 * 1024 * 1024); total += b.size; check(total < 80L * 1024 * 1024); out[e.name.substringAfterLast('/')] = b } }; return out }
    private fun ZipInputStream.readNBytesCompat(max: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (true) { val n = read(b); if (n < 0) break; o.write(b, 0, n); check(o.size() <= max) { "too big" } }; return o.toByteArray() }

    /** Colours of any foreign theme laid out for this app. The first key that exists wins. */
    fun build(name: String, c: Map<String, Long>, keys: Map<String, List<String>>, photo: String?, back: List<Long>, angle: Float = 180f): Cfg { val out = LinkedHashMap<String, Long>(); keys.forEach { (k, l) -> l.firstNotNullOfOrNull { c[it] }?.let { out[k] = it } }
        // Transparent bubbles and unreadable pairs happen in real themes; text keeps enough contrast.
        fun lum(v: Long) = v.color().copy(alpha = 1f).luminance()
        fun fix(text: String, on: String) { val t = out[text]; val b = out[on] ?: return; val a = lum(b); val d = if (t == null) 0f else lum(t); val r = (maxOf(a, d) + .05f) / (minOf(a, d) + .05f); if (t == null || r < 1.9f) out[text] = if (a > .4f) 0xFF111111 else 0xFFF4F4F4 }
        fix("text", "bg"); fix("outText", "outA"); fix("inText", "inA"); fix("onAccent", "accent")
        return Cfg(theme = Theme.Own, name = name, colors = out, formOut = Form.Tail, formIn = Form.Tail, corner = 17f, wear = emptyMap(), chat = if (photo != null) Back(Back.PHOTO, photo = photo, dim = 0f) else if (back.isNotEmpty()) Back(Back.COLORS, colors = back, angle = angle) else Back(Back.COLORS, colors = listOf(out["bg"] ?: 0xFF111111)), list = Back(Back.COLORS, colors = listOf(out["bg"] ?: 0xFF111111)), sameBack = false) }
    val AndroidKeys = mapOf("bg" to listOf("windowBackgroundWhite"), "panel" to listOf("dialogBackground", "actionBarDefault", "windowBackgroundGray"), "line" to listOf("divider", "windowBackgroundWhiteInputField"), "text" to listOf("windowBackgroundWhiteBlackText", "chats_name"), "sub" to listOf("windowBackgroundWhiteGrayText", "windowBackgroundWhiteGrayText2", "chats_date"), "accent" to listOf("chats_actionBackground", "windowBackgroundWhiteBlueText", "featuredStickers_addButton"), "onAccent" to listOf("chats_actionIcon"),
        "outA" to listOf("chat_outBubble"), "outB" to listOf("chat_outBubbleGradient", "chat_outBubbleGradient1"), "outText" to listOf("chat_messageTextOut"), "outSub" to listOf("chat_outTimeText"), "inA" to listOf("chat_inBubble"), "inText" to listOf("chat_messageTextIn"), "inSub" to listOf("chat_inTimeText"), "icon" to listOf("actionBarDefaultIcon"))
    val DesktopKeys = mapOf("bg" to listOf("windowBg", "dialogsBg"), "panel" to listOf("boxBg", "menuBg", "windowBgOver"), "line" to listOf("shadowFg", "inputBorderFg"), "text" to listOf("windowFg", "dialogsNameFg"), "sub" to listOf("windowSubTextFg", "dialogsTextFg"), "accent" to listOf("activeButtonBg", "windowBgActive", "windowActiveTextFg"), "onAccent" to listOf("activeButtonFg", "windowFgActive"), "outA" to listOf("msgOutBg"), "outText" to listOf("historyTextOutFg"), "outSub" to listOf("msgOutDateFg"), "inA" to listOf("msgInBg"), "inText" to listOf("historyTextInFg"), "inSub" to listOf("msgInDateFg"), "icon" to listOf("menuIconFg"))
    private val AppleKeys = mapOf("bg" to listOf("list.plainBg", "chatList.bg"), "panel" to listOf("list.itemBlocksBg", "root.navBar.background"), "line" to listOf("list.plainSeparator", "chatList.itemSeparator"), "text" to listOf("list.primaryText", "chatList.title"), "sub" to listOf("list.secondaryText", "chatList.messageText"), "accent" to listOf("list.accent", "root.navBar.accentText"), "outA" to listOf("chat.message.outgoing.bubble.withWp.bg", "chat.message.outgoing.bubble.withWp.gradientBg"), "outB" to listOf("chat.message.outgoing.bubble.withWp.gradientBg"), "outText" to listOf("chat.message.outgoing.primaryText"), "outSub" to listOf("chat.message.outgoing.secondaryText"), "inA" to listOf("chat.message.incoming.bubble.withWp.bg"), "inText" to listOf("chat.message.incoming.primaryText"), "inSub" to listOf("chat.message.incoming.secondaryText"))
    private val XKeys = mapOf("bg" to listOf("filling", "background"), "panel" to listOf("headerBackground", "overlayFilling", "filling"), "line" to listOf("separator"), "text" to listOf("text"), "sub" to listOf("textLight"), "accent" to listOf("controlActive", "textNeutral", "circleButtonRegular"), "outA" to listOf("bubbleOut_background"), "outText" to listOf("bubbleOut_text"), "outSub" to listOf("bubbleOut_time"), "inA" to listOf("bubbleIn_background"), "inText" to listOf("bubbleIn_text"), "inSub" to listOf("bubbleIn_time"), "icon" to listOf("icon"))

    private fun picture(ctx: Context, b: ByteArray): String? { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o); if (o.outWidth <= 0) return null; val f = File(ctx.filesDir, "themes").apply { mkdirs() }.let { File(it, "bg-${System.nanoTime()}") }; f.writeBytes(b); return f.path }
    /** Settings from a file, and the captions that came with it. */
    fun read(ctx: Context, f: File, name: String): Pair<Cfg, Map<String, String>> { val title = name.substringBeforeLast('.').replace('_', ' ').take(40); return when (name.substringAfterLast('.', "").lowercase()) {
        "attheme" -> attheme(f.readBytes()).let { r -> val c = r.colors; val back = listOfNotNull(c["chat_wallpaper"], c["chat_wallpaper_gradient_to"] ?: c["chat_wallpaper_gradient_to1"], c["chat_wallpaper_gradient_to2"], c["chat_wallpaper_gradient_to3"]).filter { it ushr 24 != 0L }; check(c.size > 3) { "empty" }; build(title, c, AndroidKeys, r.picture?.let { picture(ctx, it) }, back, c["chat_wallpaper_gradient_rotation"]?.toFloat() ?: 180f) to emptyMap() }
        "tdesktop-palette" -> palette(f.readText()).let { check(it.size > 3) { "empty" }; build(title, it, DesktopKeys, null, emptyList()) to emptyMap() }
        "tdesktop-theme" -> { val head = f.inputStream().use { i -> ByteArray(2).also { i.read(it) } }; if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) { val z = unzip(f); val c = palette(String((z.entries.firstOrNull { it.key.startsWith("colors.") } ?: z.entries.first { it.key.endsWith("palette") || it.key.endsWith("theme") }).value)); build(title, c, DesktopKeys, z.entries.firstOrNull { it.key.startsWith("background.") }?.let { picture(ctx, it.value) }, emptyList()) to emptyMap() } else build(title, palette(f.readText()), DesktopKeys, null, emptyList()) to emptyMap() }
        "tgios-theme" -> { val t = tree(f.readText()); val c = t.mapNotNull { (k, v) -> v.trim('"').split(' ').first().takeIf { it.length in 6..8 }?.toLongOrNull(16)?.let { k to if (it > 0xFFFFFF) it else it or 0xFF000000 } }.toMap(); check(c.size > 3) { "empty" }; val back = t["chat.defaultWallpaper"]?.split(' ')?.mapNotNull { x -> x.takeIf { it.length == 6 }?.toLongOrNull(16)?.or(0xFF000000) }.orEmpty().take(4); build(t["name"]?.ifBlank { null } ?: title, c, AppleKeys, null, back) to emptyMap() }
        "tgx-theme" -> { val c = HashMap<String, Long>(); var nice: String? = null; f.readText().lineSequence().forEach { l -> val e = l.indexOf(':'); if (e > 0) { val v = l.substring(e + 1).trim(); if (l.startsWith("name")) nice = v.trim('"'); if (v.startsWith("#")) v.drop(1).toLongOrNull(16)?.let { x -> val w = if (v.length > 7) (x shr 8) or ((x and 255) shl 24) else if (v.length == 4) v.drop(1).map { "${it}${it}" }.joinToString("").toLong(16) or 0xFF000000 else x or 0xFF000000; l.substring(0, e).split(',').forEach { c[it.trim()] = w } } } }; check(c.size > 3) { "empty" }; build(nice ?: title, c, XKeys, null, emptyList()) to emptyMap() }
        "cgtheme" -> { val z = unzip(f); val dir = File(ctx.filesDir, "themes").apply { mkdirs() }; val c = with(Style) { json.decodeFromString<Cfg>(String(z["theme.json"]!!)).clean() }; fun place(n: String): String = if (n.isBlank()) "" else z[File(n).name]?.let { b -> File(dir, "${System.nanoTime()}-${File(n).name}").also { it.writeBytes(b) }.path } ?: ""
            c.copy(photo = c.photo?.let { place(it).ifBlank { null } }, chat = c.chat.copy(photo = place(c.chat.photo)), list = c.list.copy(photo = place(c.list.photo)), fontFile = place(c.fontFile)).let { x -> if (x.name.isBlank()) x.copy(name = title) else x } to (z["words.json"]?.let { Style.json.decodeFromString(ints, String(it)) } ?: emptyMap()) }
        else -> error("unknown") } }

    /** Packs the look with its pictures, font and, if asked, the captions. */
    fun write(ctx: Context, c: Cfg, words: Boolean): File { val out = File(ctx.cacheDir, "shot").apply { mkdirs() }.let { File(it, c.name.ifBlank { tr("Моя тема") }.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifBlank { "theme" } + ".cgtheme") }; val files = LinkedHashMap<String, String>(); fun short(p: String): String { if (p.isBlank() || !File(p).exists()) return ""; return files.getOrPut(p) { "f${files.size}-" + File(p).name.takeLast(40) } }
        val lite = c.copy(photo = c.photo?.let { short(it) }, chat = c.chat.copy(photo = short(c.chat.photo)), list = c.list.copy(photo = short(c.list.photo)), fontFile = short(c.fontFile))
        ZipOutputStream(out.outputStream()).use { z -> fun add(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }; add("theme.json", Style.json.encodeToString(lite).toByteArray()); files.forEach { (p, n) -> add(n, File(p).readBytes()) }; if (words && Words.map.isNotEmpty()) add("words.json", Style.json.encodeToString(ints, Words.map.toMap()).toByteArray()) }; return out }
    /** Colours that Telegram gives for cloud themes without a file. */
    fun simple(name: String, v: IntArray): Cfg { fun l(i: Int) = v[i].toLong() and 0xFFFFFFL or 0xFF000000
        val dark = v[0] == 1; val a = l(1); return build(name, mapOf("a" to a, "o" to l(2), "p" to l(3), "bg" to if (dark) 0xFF17212B else 0xFFFFFFFF, "panel" to if (dark) 0xFF202B36 else 0xFFF1F3F5, "in" to if (dark) 0xFF1D2A36 else 0xFFFFFFFF, "sub" to if (dark) 0xFF8A9AA9 else 0xFF7B868F), mapOf("accent" to listOf("a"), "outA" to listOf("o"), "outB" to listOf("p"), "bg" to listOf("bg"), "panel" to listOf("panel"), "inA" to listOf("in"), "sub" to listOf("sub")), null, v.drop(4).map { it.toLong() and 0xFFFFFFL or 0xFF000000 }) }
}

/** Shows a theme from a file or a chat before it is applied. */
@Composable fun ThemeAsk() { val a by ThemeFile.ask.collectAsState(); val (f, name) = a ?: return; val ctx = androidx.compose.ui.platform.LocalContext.current; val run = rememberDo(); var got by remember(f) { mutableStateOf<Pair<Cfg, Map<String, String>>?>(null) }; val close = { ThemeFile.ask.value = null }
    LaunchedEffect(f) { got = withContext(Dispatchers.IO) { runCatching { ThemeFile.read(ctx, f, name) }.onFailure { android.util.Log.w("Theme", name, it) }.getOrNull() }; if (got == null) { Tg.toast.value = tr("Этот файл темы прочитать не получилось"); close() } }
    val (c, w) = got ?: return; var words by remember { mutableStateOf(w.isNotEmpty()) }
    Sheet(close) { Title(c.name.ifBlank { tr("Тема") }, 26f, Modifier.padding(12.dp)); Sample(c, Modifier.fillMaxWidth().height(300.dp)); if (w.isNotEmpty()) Switch(words, tr("Взять и надписи"), tr("В теме заменено подписей: {0}", w.size)) { words = it }; Spacer(Modifier.height(12.dp))
        MainBtn(tr("Применить")) { Style.set { c }; if (words && w.isNotEmpty()) Words.putAll(w); close(); Tg.toast.value = tr("Тема включена") }; GhostBtn(tr("Сохранить в мои темы"), Ic.Save, Modifier.fillMaxWidth()) { Style.setMine(Style.mine.value + Preset(c.name.ifBlank { tr("Тема") }, c)); close(); Tg.toast.value = tr("Сохранено в «Мои темы»") } } }
