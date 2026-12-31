package app.customgram.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.*
import app.customgram.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

enum class Theme(val raw: String) { Ash("Пепел"), Pendant("Кулон"), Own("Своя"); val title get() = tr(raw) }
enum class Stone(val color: Color) { Red(Color(0xFFA52231)), Blue(Color(0xFF2456C9)), Violet(Color(0xFF7430B8)), Green(Color(0xFF14804A)), Clear(Color(0xFF7E8CA3)) }
enum class Metal(val raw: String) { Silver("Серебро"), Black("Чернёный"), Gold("Золото"); val title get() = tr(raw) }
/** Bubble outlines. Auto takes the shape of the base theme. */
enum class Form(val raw: String) { Auto("Как в теме"), Round("Круглые"), Tail("С хвостиком"), Soft("Мягкие"), Square("Прямые"), Cut("Срезанные"), Notch("Вырезанные"), Torn("Рваные"), Burnt("Прожжённые"), Slant("Наклон"), Hex("Соты"), Stamp("Марка"), Wave("Волна"), Cloud("Облако"), Pixel("Пиксели"), Brush("Мазок"), Spike("Комикс"), Ticket("Билет"), Scroll("Свиток"), Drop("Капля"), Bare("Без фона"); val title get() = tr(raw) }
enum class Face(val raw: String) { Auto("Как в теме"), Circle("Круг"), Squircle("Подушка"), Square("Квадрат"), Hex("Соты"), Gem("Камень"), Rhomb("Ромб"), Leaf("Лист"), Star("Звезда"), Heart("Сердце"), Shield("Щит"), Flower("Цветок"); val title get() = tr(raw) }
enum class Rim(val raw: String) { Auto("Как в теме"), None("Нет"), Silver("Цепное кольцо"), Ember("Уголёк"), Line("Тонкая линия"), Double("Двойная"); val title get() = tr(raw) }
enum class Bar(val raw: String) { Auto("Как в теме"), Cigarette("Сигарета"), Steel("Сталь и камень"), Glass("Стекло"), Flat("Простое"); val title get() = tr(raw) }
enum class DockKind(val raw: String) { Auto("Как в теме"), Pill("Остров"), Forged("Кованый"), Full("Во всю ширину"), Tiny("Только значки"); val title get() = tr(raw) }
enum class Fx(val raw: String) { Rain("Дождь"), Snow("Снег"), Embers("Искры"), Ash("Пепел"), Petals("Лепестки"), Stars("Звёзды"), Fireflies("Светлячки"), Bubbles("Пузыри"), Smoke("Дым"); val title get() = tr(raw) }
enum class Wear(val raw: String, val res: Int) { Scratch("Царапины", R.drawable.wear_scratch), Worn("Стёртые края", R.drawable.wear_worn), Dust("Пыль", R.drawable.wear_dust), Crumple("Мятая бумага", R.drawable.wear_crumple), Fold("Сгибы", R.drawable.wear_fold), Crack("Трещины", R.drawable.wear_crack), Stain("Следы от кружки", R.drawable.wear_stain), Film("Старая плёнка", R.drawable.wear_film), Dots("Печать", R.drawable.wear_dots), Prints("Отпечатки", R.drawable.wear_prints), Burns("Прожоги", R.drawable.wear_burns); val title get() = tr(raw) }
enum class Letter(val raw: String, val res: Int) { Auto("Как в теме", 0), Golos("Голос", R.font.golos), Oswald("Освальд", R.font.oswald), Cormorant("Корморант", R.font.cormorant), Unbounded("Анбаундед", R.font.unbounded), Playfair("Плейфер", R.font.playfair), PtSerif("PT Serif", R.font.ptserif), Comfortaa("Комфорта", R.font.comfortaa), Mono("Моноширинный", R.font.jbmono), Caveat("От руки", R.font.caveat), Marck("Чернила", R.font.marck), Neucha("Маркер", R.font.neucha), Lobster("Лобстер", R.font.lobster), Russo("Руссо", R.font.russo), Ruslan("Славянский", R.font.ruslan), Underdog("Андердог", R.font.underdog), Pixel("Пиксельный", R.font.pressstart), Wet("Мокрая краска", R.font.wetpaint), Glitch("Глитч", R.font.glitch), Mine("Свой файл", 0); val title get() = tr(raw) }
enum class Enter(val raw: String) { Slide("Сдвиг"), Zoom("Приближение"), Rise("Снизу"), Fade("Проявление"), Turn("Поворот"); val title get() = tr(raw) }
enum class Pop(val raw: String) { Soft("Мягко"), Jump("Прыжок"), Side("Сбоку"), Unfold("Раскрытие"), None("Без анимации"); val title get() = tr(raw) }

/** One background: theme picture, colours or an own photo with its crop. */
@Serializable data class Back(val kind: Int = 0, val colors: List<Long> = listOf(0xFF1B2338, 0xFF090D17), val angle: Float = 160f, val photo: String = "", val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f, val turn: Float = 0f,
    val blur: Float = 0f, val dim: Float = .3f, val gray: Float = 0f, val bright: Float = 0f, val contrast: Float = 0f, val tint: Long = 0, val vignette: Float = 0f, val pattern: Int = 0, val patternPower: Float = .12f, val patternSize: Float = .5f) { companion object { const val THEME = 0; const val COLORS = 1; const val PHOTO = 2 } }

@Serializable @Immutable data class Cfg(
    val theme: Theme = Theme.Pendant, val bubble: Int = 0, val textSize: Float = 16f, val motion: Boolean = true,
    val scene: Int = 0, val fog: Float = .35f, val smoke: Boolean = true, val rain: Boolean = true, val burn: Boolean = true,
    val stone: Stone = Stone.Red, val metal: Metal = Metal.Silver, val chain: Float = .45f, val swing: Boolean = true, val flash: Boolean = true, val onChain: Boolean = true,
    val hue: Float = 205f, val dim: Float = .45f, val photo: String? = null, val glass: Boolean = true, val swipe: Int = 0, val noteFirst: Boolean = false,
    // constructor
    val name: String = "", val formOut: Form = Form.Auto, val formIn: Form = Form.Auto, val corner: Float = 20f, val corners: List<Float> = listOf(1f, 1f, .3f, 1f), val edge: Float = 0f, val alphaOut: Float = 1f, val alphaIn: Float = .92f, val shade: Float = 0f, val gap: Float = 1f, val wide: Float = .84f, val pad: Float = 1f,
    val colors: Map<String, Long> = emptyMap(), val chat: Back = Back(), val list: Back = Back(), val sameBack: Boolean = true,
    val fx: Map<Fx, Float> = emptyMap(), val fxSpeed: Float = .5f, val fxFront: Boolean = false, val wear: Map<Wear, Float> = emptyMap(), val wearBubbles: Boolean = true, val wearPanels: Boolean = false,
    val fontTitle: Letter = Letter.Auto, val fontText: Letter = Letter.Auto, val fontFile: String = "", val spacing: Float = 0f, val leading: Float = 1.36f, val titleScale: Float = 1f, val stroke: Float = 1f,
    val face: Face = Face.Auto, val rim: Rim = Rim.Auto, val faceSize: Float = 1f, val row: Float = 1f, val rowLines: Int = 1, val dividers: Boolean = false, val bar: Bar = Bar.Auto, val dock: DockKind = DockKind.Auto, val panel: Float = 24f,
    val glassBlur: Float = .35f, val glassBend: Float = .55f, val glassTint: Float = .5f, val tempo: Float = 1f, val bounce: Float = .5f, val enter: Enter = Enter.Slide, val pop: Pop = Pop.Soft,
)
@Serializable data class Preset(val name: String, val cfg: Cfg)

object Style {
    val cfg = MutableStateFlow(Cfg())
    val mine = MutableStateFlow<List<Preset>>(emptyList())
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = false; allowSpecialFloatingPointValues = true }
    private var ctx: Context? = null
    val app: Context? get() = ctx
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var job: Job? = null
    private fun sp() = ctx?.getSharedPreferences("style", Context.MODE_PRIVATE)
    fun load(c: Context) { ctx = c.applicationContext
        sp()?.getString("cfg", null)?.let { runCatching { json.decodeFromString<Cfg>(it) }.getOrNull() }?.let { cfg.value = it.clean().moved() }
        sp()?.getString("mine", null)?.let { runCatching { json.decodeFromString<List<Preset>>(it) }.getOrNull() }?.let { mine.value = it } }
    /** Backgrounds chosen in 0.2 move to the new constructor. */
    private fun Cfg.moved(): Cfg { val p = photo ?: return this; return if (chat.kind == Back.THEME && (theme == Theme.Own || theme == Theme.Ash && scene == 3)) copy(photo = null, scene = if (scene == 3) 0 else scene, chat = Back(Back.PHOTO, photo = p, dim = if (theme == Theme.Own) dim else .2f, gray = if (theme == Theme.Ash) 1f else 0f)) else copy(photo = null, scene = if (scene == 3) 0 else scene) }
    /** Sliders call this many times a second, so the write to disk waits until they rest. */
    fun set(f: Cfg.() -> Cfg) { val c = cfg.value.f(); cfg.value = c; job?.cancel(); job = scope.launch { delay(250); sp()?.edit()?.putString("cfg", json.encodeToString(c))?.apply() } }
    fun setMine(l: List<Preset>) { mine.value = l; sp()?.edit()?.putString("mine", json.encodeToString(l))?.apply() }
    /** Values from imported files are kept inside sane limits. */
    fun Cfg.clean(): Cfg { fun Float.lim(a: Float, b: Float) = if (isNaN()) a else coerceIn(a, b)
        return copy(photo = photo?.ifBlank { null }, bubble = bubble.coerceIn(0, 2), textSize = textSize.lim(11f, 30f), corner = corner.lim(0f, 40f), corners = List(4) { corners.getOrElse(it) { 1f }.lim(0f, 1f) }, edge = edge.lim(0f, 6f), alphaOut = alphaOut.lim(0f, 1f), alphaIn = alphaIn.lim(0f, 1f), shade = shade.lim(0f, 1f), gap = gap.lim(.2f, 3f), wide = wide.lim(.5f, 1f), pad = pad.lim(.5f, 2f), chat = chat.clean(), list = list.clean(), fxSpeed = fxSpeed.lim(0f, 1f), spacing = spacing.lim(-1f, 4f), leading = leading.lim(1f, 2f), titleScale = titleScale.lim(.6f, 1.6f), stroke = stroke.lim(.4f, 2.2f), faceSize = faceSize.lim(.7f, 1.3f), row = row.lim(.75f, 1.5f), rowLines = rowLines.coerceIn(1, 3), panel = panel.lim(0f, 40f), glassBlur = glassBlur.lim(0f, 1f), glassBend = glassBend.lim(0f, 1f), glassTint = glassTint.lim(0f, 1f), tempo = tempo.lim(.4f, 2.5f), bounce = bounce.lim(0f, 1f), fog = fog.lim(0f, 1f), chain = chain.lim(0f, 1f), hue = hue.lim(0f, 360f)) }
    private fun Back.clean(): Back { fun Float.lim(a: Float, b: Float) = if (isNaN()) a else coerceIn(a, b)
        return copy(kind = kind.coerceIn(0, 2), colors = colors.take(5).ifEmpty { listOf(0xFF111111) }, zoom = zoom.lim(1f, 8f), blur = blur.lim(0f, 1f), dim = dim.lim(0f, 1f), gray = gray.lim(0f, 1f), bright = bright.lim(-1f, 1f), contrast = contrast.lim(-1f, 1f), vignette = vignette.lim(0f, 1f), pattern = pattern.coerceIn(0, 11), patternPower = patternPower.lim(0f, 1f), patternSize = patternSize.lim(0f, 1f)) }
}

@OptIn(ExperimentalTextApi::class)
private fun fam(res: Int) = FontFamily(listOf(400, 500, 600).map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
val Oswald = fam(R.font.oswald); val Cormorant = fam(R.font.cormorant); val Golos = fam(R.font.golos)
private val faces = HashMap<String, FontFamily>()
fun familyOf(l: Letter, file: String, def: FontFamily): FontFamily = when (l) { Letter.Auto -> def; Letter.Oswald -> Oswald; Letter.Cormorant -> Cormorant; Letter.Golos -> Golos
    Letter.Mine -> faces.getOrPut(file) { runCatching { FontFamily(Typeface.createFromFile(File(file).takeIf { it.exists() }!!)) }.getOrDefault(def) }
    else -> faces.getOrPut(l.name) { if (l in listOf(Letter.Unbounded, Letter.Playfair, Letter.Comfortaa, Letter.Mono, Letter.Caveat)) fam(l.res) else FontFamily(Font(l.res)) } }
/** Some faces are drawn larger or smaller than the rest; this evens them out. */
val Letter.fit get() = when (this) { Letter.Pixel -> .68f; Letter.Unbounded -> .84f; Letter.Caveat -> 1.24f; Letter.Marck, Letter.Cormorant -> 1.16f; Letter.Russo, Letter.Comfortaa, Letter.Wet, Letter.Glitch -> .94f; else -> 1f }

fun Long.color() = Color(this.toInt())
fun Color.long() = (this.value shr 32).toLong() and 0xFFFFFFFFL
/** Every colour the constructor can change. */
val ColorKeys: List<Pair<String, String>> get() = listOf("accent" to tr("Акцент"), "onAccent" to tr("Текст на акценте"), "bg" to tr("Основа"), "panel" to tr("Панели"), "line" to tr("Линии"), "text" to tr("Текст"), "sub" to tr("Второстепенный текст"),
    "outA" to tr("Мои сообщения"), "outB" to tr("Мои сообщения, второй цвет"), "outText" to tr("Текст моих сообщений"), "outSub" to tr("Время в моих"), "inA" to tr("Чужие сообщения"), "inB" to tr("Чужие, второй цвет"), "inText" to tr("Текст чужих сообщений"), "inSub" to tr("Время в чужих"), "edge" to tr("Обводка сообщений"), "icon" to tr("Значки"))

/** Colours, type and shapes of the current look. */
@Immutable data class Look(
    val cfg: Cfg, val bg: Color, val panel: Color, val line: Color, val text: Color, val sub: Color, val accent: Color, val onAccent: Color,
    val inText: Color, val inSub: Color, val outText: Color, val outSub: Color, val title: FontFamily, val titleScale: Float, val body: FontFamily = Golos, val bodyScale: Float = 1f, val icon: Color = text,
) {
    val ash get() = cfg.theme == Theme.Ash
    val pendant get() = cfg.theme == Theme.Pendant
    val own get() = cfg.theme == Theme.Own
    fun own(key: String): Color? = cfg.colors[key]?.color()
    val bar get() = if (cfg.bar != Bar.Auto) cfg.bar else if (ash) Bar.Cigarette else if (pendant) Bar.Steel else Bar.Glass
    val dock get() = if (cfg.dock != DockKind.Auto) cfg.dock else if (pendant) DockKind.Forged else DockKind.Pill
    val rim get() = if (cfg.rim != Rim.Auto) cfg.rim else if (pendant) Rim.Silver else Rim.None
    fun form(out: Boolean): Form { val f = if (out) cfg.formOut else cfg.formIn; if (f != Form.Auto) return f
        return when (cfg.theme) { Theme.Ash -> if (cfg.bubble == 0 && out) Form.Burnt else if (cfg.bubble == 2) Form.Cut else Form.Tail; Theme.Pendant -> listOf(Form.Notch, Form.Tail, Form.Cut)[cfg.bubble]; Theme.Own -> listOf(Form.Tail, Form.Soft, Form.Cut)[cfg.bubble] } }
}
fun lookOf(c: Cfg): Look {
    val b = when (c.theme) {
        Theme.Ash -> Look(c, Color(0xFF0D0D0D), Color(0xFF181818), Color(0xFF5A5A5A), Color(0xFFF3F3F3), Color(0xFFB0B0B0), Color(0xFFF2F2F2), Color(0xFF0D0D0D), Color(0xFFF3F3F3), Color(0xFFB0B0B0), Color(0xFF0E0E0E), Color(0xFF555555), Oswald, 1f)
        Theme.Pendant -> Look(c, Color(0xFF070B14), Color(0xFF141B2B), Color(0xFF39435A), Color(0xFFE9EDF4), Color(0xFFA3AEC0), c.stone.color, Color.White, Color(0xFFE9EDF4), Color(0xFFA3AEC0), Color.White, if (c.stone == Stone.Red) Color(0xFFEFD0D3) else Color(0xFFD9DFEA), Cormorant, 1.16f)
        Theme.Own -> Color.hsl(c.hue.coerceIn(0f, 360f), .62f, .42f).let { a -> Look(c, Color.hsl(c.hue, .28f, .07f), Color.hsl(c.hue, .22f, .14f), Color.hsl(c.hue, .2f, .3f), Color(0xFFF1F3F6), Color.hsl(c.hue, .14f, .72f), a, Color.White, Color(0xFFF1F3F6), Color.hsl(c.hue, .14f, .72f), Color.White, Color(0xFFE2E6EC), Golos, .9f) }
    }
    fun o(k: String, d: Color) = c.colors[k]?.color() ?: d
    val accent = o("accent", b.accent); val outText = o("outText", b.outText); val inText = o("inText", b.inText); val text = o("text", b.text)
    return b.copy(bg = o("bg", b.bg), panel = o("panel", b.panel), line = o("line", b.line), text = text, sub = o("sub", b.sub), accent = accent, onAccent = o("onAccent", if ("accent" in c.colors) (if (accent.luminance() > .45f) Color(0xFF101010) else Color.White) else b.onAccent),
        outText = outText, outSub = o("outSub", if ("outText" in c.colors) outText.copy(alpha = .7f) else b.outSub), inText = inText, inSub = o("inSub", if ("inText" in c.colors) inText.copy(alpha = .7f) else b.inSub), icon = o("icon", text),
        title = familyOf(c.fontTitle, c.fontFile, b.title), titleScale = (if (c.fontTitle == Letter.Auto) b.titleScale else c.fontTitle.fit) * c.titleScale, body = familyOf(c.fontText, c.fontFile, Golos), bodyScale = c.fontText.fit)
}
val LocalLook = staticCompositionLocalOf { lookOf(Cfg()) }
