package app.customgram.ui

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.*
import app.customgram.R
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

enum class Theme(val title: String) { Ash("Пепел"), Pendant("Кулон"), Own("Своя") }
enum class Stone(val color: Color) { Red(Color(0xFFA52231)), Blue(Color(0xFF2456C9)), Violet(Color(0xFF7430B8)), Green(Color(0xFF14804A)), Clear(Color(0xFF7E8CA3)) }
enum class Metal(val title: String) { Silver("Серебро"), Black("Чернёный"), Gold("Золото") }

@Immutable data class Cfg(
    val theme: Theme = Theme.Pendant, val bubble: Int = 0, val textSize: Float = 16f, val motion: Boolean = true,
    val scene: Int = 0, val fog: Float = .35f, val smoke: Boolean = true, val rain: Boolean = true, val burn: Boolean = true,
    val stone: Stone = Stone.Red, val metal: Metal = Metal.Silver, val chain: Float = .45f, val swing: Boolean = true, val flash: Boolean = true, val onChain: Boolean = true,
    val hue: Float = 205f, val dim: Float = .45f, val photo: String? = null,
    val glass: Boolean = true, val swipe: Int = 0, val noteFirst: Boolean = false,
)

object Style {
    val cfg = MutableStateFlow(Cfg())
    private var ctx: Context? = null
    val app: Context? get() = ctx
    private fun sp() = ctx?.getSharedPreferences("style", Context.MODE_PRIVATE)
    fun load(c: Context) {
        ctx = c.applicationContext
        val j = sp()?.getString("cfg", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        val d = Cfg()
        fun <E : Enum<E>> en(k: String, all: List<E>, def: E) = all.firstOrNull { it.name == j.optString(k) } ?: def
        cfg.value = Cfg(en("theme", Theme.entries, d.theme), j.optInt("bubble", 0), j.optDouble("textSize", 16.0).toFloat(), j.optBoolean("motion", true), j.optInt("scene", 0), j.optDouble("fog", .35).toFloat(),
            j.optBoolean("smoke", true), j.optBoolean("rain", true), j.optBoolean("burn", true), en("stone", Stone.entries, d.stone), en("metal", Metal.entries, d.metal), j.optDouble("chain", .45).toFloat(),
            j.optBoolean("swing", true), j.optBoolean("flash", true), j.optBoolean("onChain", true), j.optDouble("hue", 205.0).toFloat(), j.optDouble("dim", .45).toFloat(), j.optString("photo").ifBlank { null },
            j.optBoolean("glass", true), j.optInt("swipe", 0), j.optBoolean("noteFirst", false))
    }
    fun set(f: Cfg.() -> Cfg) {
        val c = cfg.value.f(); cfg.value = c
        sp()?.edit()?.putString("cfg", JSONObject().apply {
            put("theme", c.theme.name); put("bubble", c.bubble); put("textSize", c.textSize.toDouble()); put("motion", c.motion); put("scene", c.scene); put("fog", c.fog.toDouble()); put("smoke", c.smoke); put("rain", c.rain); put("burn", c.burn)
            put("stone", c.stone.name); put("metal", c.metal.name); put("chain", c.chain.toDouble()); put("swing", c.swing); put("flash", c.flash); put("onChain", c.onChain); put("hue", c.hue.toDouble()); put("dim", c.dim.toDouble()); put("photo", c.photo ?: ""); put("glass", c.glass); put("swipe", c.swipe); put("noteFirst", c.noteFirst)
        }.toString())?.apply()
    }
}

@OptIn(ExperimentalTextApi::class)
private fun fam(res: Int) = FontFamily(listOf(400, 500, 600).map { Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
val Oswald = fam(R.font.oswald); val Cormorant = fam(R.font.cormorant); val Golos = fam(R.font.golos)

/** Colours and type of the current theme. */
@Immutable data class Look(
    val cfg: Cfg, val bg: Color, val panel: Color, val line: Color, val text: Color, val sub: Color, val accent: Color, val onAccent: Color,
    val inText: Color, val inSub: Color, val outText: Color, val outSub: Color, val title: FontFamily, val titleScale: Float,
) {
    val ash get() = cfg.theme == Theme.Ash
    val pendant get() = cfg.theme == Theme.Pendant
    val own get() = cfg.theme == Theme.Own
}
fun lookOf(c: Cfg): Look = when (c.theme) {
    Theme.Ash -> Look(c, Color(0xFF0D0D0D), Color(0xFF181818), Color(0xFF5A5A5A), Color(0xFFF3F3F3), Color(0xFFB0B0B0), Color(0xFFF2F2F2), Color(0xFF0D0D0D), Color(0xFFF3F3F3), Color(0xFFB0B0B0), Color(0xFF0E0E0E), Color(0xFF555555), Oswald, 1f)
    Theme.Pendant -> Look(c, Color(0xFF070B14), Color(0xFF141B2B), Color(0xFF39435A), Color(0xFFE9EDF4), Color(0xFFA3AEC0), c.stone.color, Color.White, Color(0xFFE9EDF4), Color(0xFFA3AEC0), Color.White, Color(0xFFEFD0D3).let { if (c.stone == Stone.Red) it else Color(0xFFD9DFEA) }, Cormorant, 1.16f)
    Theme.Own -> Color.hsl(c.hue, .62f, .42f).let { a -> Look(c, Color.hsl(c.hue, .28f, .07f), Color.hsl(c.hue, .22f, .14f), Color.hsl(c.hue, .2f, .3f), Color(0xFFF1F3F6), Color.hsl(c.hue, .14f, .72f), a, Color.White, Color(0xFFF1F3F6), Color.hsl(c.hue, .14f, .72f), Color.White, Color(0xFFE2E6EC), Golos, .9f) }
}
val LocalLook = staticCompositionLocalOf { lookOf(Cfg()) }
