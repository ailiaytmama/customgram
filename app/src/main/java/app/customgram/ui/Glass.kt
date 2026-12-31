package app.customgram.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** What lies behind the glass: the conversation or the chat list, recorded once per frame. */
class GlassSource(val layer: GraphicsLayer) { var coords: LayoutCoordinates? = null; val tick = mutableIntStateOf(0) }
val LocalGlass = staticCompositionLocalOf<GlassSource?> { null }
@Composable fun rememberGlass(): GlassSource { val g = rememberGraphicsLayer(); return remember(g) { GlassSource(g) } }

fun Modifier.glassSource(g: GlassSource, on: Boolean) = if (!on) this else onPlaced { g.coords = it }.drawWithContent {
    g.layer.record { this@drawWithContent.drawContent() }; drawLayer(g.layer); Snapshot.withoutReadObservation { g.tick.intValue++ }
}

/** Lens: samples are pulled inward near the rim, red and blue part slightly, and light catches the edge. */
private const val LENS = """
uniform shader img; uniform float2 size; uniform float r; uniform float rim; uniform float pull;
float sd(float2 p, float2 b) { float2 q = abs(p) - b + r; return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r; }
half4 main(float2 xy) {
  float2 b = size * 0.5; float2 p = xy - b; float d = sd(p, b);
  float t = clamp(1.0 + d / rim, 0.0, 1.0);
  float2 n = float2(sd(p + float2(1.0, 0.0), b) - sd(p - float2(1.0, 0.0), b), sd(p + float2(0.0, 1.0), b) - sd(p - float2(0.0, 1.0), b)) + 0.0001;
  n = normalize(n); float k = (1.0 - sqrt(max(0.0, 1.0 - t * t))) * pull;
  half4 g = img.eval(xy - n * k);
  half3 c = half3(img.eval(xy - n * k * 1.14).r, g.g, img.eval(xy - n * k * 0.86).b);
  float l = pow(max(0.0, dot(n, normalize(float2(-0.55, -0.85)))), 2.0) + 0.45 * pow(max(0.0, dot(n, normalize(float2(0.55, 0.85)))), 3.0);
  return half4(c * 1.06 + half3(l * smoothstep(0.55, 1.0, t) * 0.34), 1.0);
}"""

@RequiresApi(33) private fun lens(w: Float, h: Float, corner: Float, density: Float, blur: Float, bend: Float): androidx.compose.ui.graphics.RenderEffect {
    val s = RuntimeShader(LENS); val r = minOf(corner, w / 2, h / 2); s.setFloatUniform("size", w, h); s.setFloatUniform("r", r); s.setFloatUniform("rim", minOf(20f * density, minOf(w, h) / 2)); s.setFloatUniform("pull", 47f * bend * density)
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "img"), RenderEffect.createBlurEffect(blur * density, blur * density, Shader.TileMode.CLAMP)).asComposeRenderEffect()
}

/** Liquid glass on Android 13+, frosted glass on 12, a plain tinted panel below that or when switched off. */
@Composable fun Modifier.glass(shape: Shape, corner: Dp, tint: Color, blur: Float = 5f): Modifier {
    val cfg = LocalLook.current.cfg; val worn = rememberWear(cfg.wear, cfg.wearPanels); val soft = blur * (.2f + cfg.glassBlur * 2.3f); val bend = cfg.glassBend; val tint = tint.copy(alpha = (tint.alpha * (.3f + 1.4f * cfg.glassTint)).coerceIn(0f, 1f))
    val src = LocalGlass.current; val on = cfg.glass && Build.VERSION.SDK_INT >= 31 && src != null
    if (!on) return clip(shape).background(tint.copy(alpha = maxOf(tint.alpha, .93f))).worn(worn)
    val layer = rememberGraphicsLayer(); var at by remember { mutableStateOf(Offset.Zero) }; val made = remember { arrayOfNulls<Any>(2) }
    return onGloballyPositioned { c -> src!!.coords?.takeIf { it.isAttached }?.let { at = it.localPositionOf(c, Offset.Zero) } }.clip(shape).drawBehind {
        src!!.tick.intValue
        if (size.minDimension < 1f) return@drawBehind
        layer.record(size = IntSize(size.width.toInt(), size.height.toInt())) { translate(-at.x, -at.y) { drawLayer(src.layer) } }
        val key = listOf(size, corner, soft, bend)
        if (made[0] != key) { made[0] = key; made[1] = if (Build.VERSION.SDK_INT >= 33) lens(size.width, size.height, corner.toPx(), density, soft, bend) else BlurEffect((4 + 34 * cfg.glassBlur) * density, (4 + 34 * cfg.glassBlur) * density, TileMode.Clamp) }
        layer.renderEffect = made[1] as androidx.compose.ui.graphics.RenderEffect; drawLayer(layer); drawRect(tint)
        drawOutline(shape.createOutline(size, layoutDirection, this), Brush.linearGradient(listOf(Color.White.copy(alpha = .42f), Color.White.copy(alpha = .06f), Color.White.copy(alpha = .2f))), style = Stroke(1.6.dp.toPx()))
    }.worn(worn)
}
