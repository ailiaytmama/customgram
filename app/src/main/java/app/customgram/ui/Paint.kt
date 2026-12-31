package app.customgram.ui

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.customgram.R
import app.customgram.core.Tg
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.*

// ---------------------------------------------------------------- shapes

/** Torn paper with a burnt bottom corner. */
class BurntShape(private val seed: Int = 1, private val corner: Dp = 20.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = kotlin.random.Random(seed); val d = density.density; val w = size.width; val h = size.height
        val c = min(with(density) { corner.toPx() }, h / 2); val j = 1.5f * d; val step = 5f * d
        val pts = ArrayList<Offset>()
        fun line(a: Offset, b: Offset) { val n = max(1, ((b - a).getDistance() / step).toInt()); for (i in 0 until n) pts += a + (b - a) * (i / n.toFloat()) }
        fun arc(cx: Float, cy: Float, rad: Float, from: Float, to: Float) { val n = max(4, (rad * abs(to - from) / step).toInt()); for (i in 0 until n) { val t = from + (to - from) * i / n; pts += Offset(cx + rad * cos(t), cy + rad * sin(t)) } }
        val pi = PI.toFloat(); val bite = min(11f * d, h / 3)
        arc(c, c, c, pi, pi * 1.5f); line(Offset(c, 0f), Offset(w, 0f)); line(Offset(w, 0f), Offset(w, h - bite)); arc(w, h, bite, pi * 1.5f, pi); line(Offset(w - bite, h), Offset(c, h)); arc(c, h - c, c, pi * .5f, pi)
        val p = Path(); pts.forEachIndexed { i, o -> val x = (o.x + (r.nextFloat() - .5f) * 2 * j).coerceIn(0f, w); val y = (o.y + (r.nextFloat() - .5f) * 2 * j).coerceIn(0f, h); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close(); return Outline.Generic(p)
    }
}
/** Plate with concave corners. */
class NotchShape(private val n: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = min(with(density) { n.toPx() }, min(size.width, size.height) / 3); val w = size.width; val h = size.height
        fun box(x: Float, y: Float) = Rect(x - r, y - r, x + r, y + r)
        return Outline.Generic(Path().apply { moveTo(r, 0f); lineTo(w - r, 0f); arcTo(box(w, 0f), 180f, -90f, false); lineTo(w, h - r); arcTo(box(w, h), 270f, -90f, false); lineTo(r, h); arcTo(box(0f, h), 0f, -90f, false); lineTo(0f, r); arcTo(box(0f, 0f), 90f, -90f, false); close() })
    }
}
class HexShape(private val tip: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline { val t = min(with(density) { tip.toPx() }, size.width / 3); val w = size.width; val h = size.height
        return Outline.Generic(Path().apply { moveTo(t, 0f); lineTo(w - t, 0f); lineTo(w, h / 2); lineTo(w - t, h); lineTo(t, h); lineTo(0f, h / 2); close() }) }
}
val GemShape: Shape = GenericShape { s, _ -> moveTo(s.width / 2, 0f); lineTo(s.width, s.height * .26f); lineTo(s.width, s.height * .74f); lineTo(s.width / 2, s.height); lineTo(0f, s.height * .74f); lineTo(0f, s.height * .26f); close() }
class SlantShape(private val s: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline { val k = with(density) { s.toPx() }; val r = 3 * density.density
        val p = Path().apply { moveTo(k, 0f); lineTo(size.width, 0f); lineTo(size.width - k, size.height); lineTo(0f, size.height); close() }
        val pp = android.graphics.Path(); android.graphics.Paint().apply { pathEffect = android.graphics.CornerPathEffect(r * 2); style = android.graphics.Paint.Style.FILL }.getFillPath(p.asAndroidPath(), pp); return Outline.Generic(pp.asComposePath()) }
}

val Steel = Brush.linearGradient(listOf(Color(0xFFB5BFCF), Color(0xFF3E485C), Color(0xFF8590A5)))
fun Metal.filter(): ColorFilter? = when (this) { Metal.Silver -> null; Metal.Black -> scale(.42f, .42f, .46f); Metal.Gold -> scale(1.28f, .98f, .46f) }
private fun scale(r: Float, g: Float, b: Float) = ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(r, g, b, 1f) })
fun Stone.gem() = when (this) { Stone.Red -> R.drawable.gem_red; Stone.Blue -> R.drawable.gem_blue; Stone.Violet -> R.drawable.gem_violet; Stone.Green -> R.drawable.gem_green; Stone.Clear -> R.drawable.gem_clear }
private fun Stone.pend() = when (this) { Stone.Red -> R.drawable.pend_red; Stone.Blue -> R.drawable.pend_blue; Stone.Violet -> R.drawable.pend_violet; Stone.Green -> R.drawable.pend_green; Stone.Clear -> R.drawable.pend_clear }

// ---------------------------------------------------------------- motion

/** Seconds, in step with the display (at most 60 times a second to spare the battery), only while the screen is visible. Read it in draw code only. */
@Composable fun rememberClock(on: Boolean): State<Float> {
    val t = remember { mutableFloatStateOf(3f) }; val owner = LocalLifecycleOwner.current
    if (on) LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { var last = withFrameNanos { it }; while (true) withFrameNanos { n -> if (n - last > 14_000_000) { t.floatValue += ((n - last) / 1e9f).coerceAtMost(.05f); last = n } } } }
    return t
}
@Composable private fun rememberTilt(on: Boolean): State<Float> {
    val ctx = LocalContext.current; val tilt = remember { mutableFloatStateOf(0f) }; val owner = LocalLifecycleOwner.current
    if (on) LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        val sm = ctx.getSystemService(SensorManager::class.java); val s = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return@repeatOnLifecycle
        val l = object : SensorEventListener { override fun onAccuracyChanged(a: Sensor?, b: Int) {}
            override fun onSensorChanged(e: SensorEvent) { val v = (e.values[0] / 9.81f).coerceIn(-1f, 1f) * 16f; if (abs(v - tilt.floatValue) > .4f) tilt.floatValue = v } }
        sm.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME); try { kotlinx.coroutines.awaitCancellation() } finally { sm.unregisterListener(l) }
    } }
    return tilt
}
/** 1 right after a new message, fading to 0. */
@Composable fun rememberFlash(on: Boolean): State<Float> {
    val a = remember { Animatable(0f) }; val p by Tg.pulse.collectAsState(); val first = remember { p }
    LaunchedEffect(p) { if (on && p != first) { a.snapTo(1f); a.animateTo(0f, tween(1400)) } }
    return a.asState()
}

// ---------------------------------------------------------------- gem, chain, pendant

@Composable fun Gem(width: Dp, modifier: Modifier = Modifier, stone: Stone = LocalLook.current.cfg.stone, metal: Metal = LocalLook.current.cfg.metal, flash: Float = 0f, content: @Composable BoxScope.() -> Unit = {}) =
    Box(modifier.size(width, width * 1.238f), Alignment.Center) {
        Image(painterResource(R.drawable.gem_metal), null, Modifier.fillMaxSize(), colorFilter = metal.filter())
        Image(painterResource(stone.gem()), null, Modifier.fillMaxSize().drawWithContent { drawContent(); if (flash > 0) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .55f * flash), Color.Transparent), radius = size.width * .4f), blendMode = BlendMode.Plus) })
        content()
    }

/** Width of the chain in dp and length of one repeat. */
fun chainWidth(c: Cfg) = 11.dp + 10.dp * c.chain
fun chainPeriod(c: Cfg) = chainWidth(c) * (150f / 90f)

@Composable fun Chain(modifier: Modifier, vertical: Boolean, metal: Metal = LocalLook.current.cfg.metal) {
    val img = ImageBitmap.imageResource(R.drawable.chain); val brush = remember(img) { ShaderBrush(ImageShader(img, TileMode.Clamp, TileMode.Repeated)) }; val f = metal.filter()
    Canvas(modifier) {
        if (vertical) { val s = size.width / img.width; scale(s, s, Offset.Zero) { drawRect(brush, size = Size(img.width.toFloat(), size.height / s), colorFilter = f) } }
        else { val s = size.height / img.width; withTransform({ rotate(-90f, Offset.Zero); translate(-size.height, 0f); scale(s, s, Offset.Zero) }) { drawRect(brush, size = Size(img.width.toFloat(), size.width / s), colorFilter = f) } }
    }
}

@Composable fun Necklace(modifier: Modifier = Modifier, cfg: Cfg = LocalLook.current.cfg, live: Boolean = true) {
    val tilt by rememberTilt(live && cfg.motion && cfg.swing)
    val angle by animateFloatAsState(tilt, spring(dampingRatio = .22f, stiffness = 22f), label = "swing"); val flash by rememberFlash(live && cfg.flash)
    BoxWithConstraints(modifier) {
        val k = maxWidth / 1236f; val f = cfg.metal.filter(); val c = cfg.stone.color
        Image(painterResource(R.drawable.neck_chain), null, Modifier.size(k * 1236, k * 376), contentScale = ContentScale.FillBounds, colorFilter = f)
        Box(Modifier.offset(k * 436, k * 320).size(k * 380, k * 516).graphicsLayer { rotationZ = angle; transformOrigin = TransformOrigin(.48f, .02f) }
            .drawBehind { drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .16f + .6f * flash), Color.Transparent), radius = size.width * (.9f + .3f * flash)), radius = size.width * 1.2f) }) {
            Image(painterResource(R.drawable.pend_metal), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = f)
            Image(painterResource(cfg.stone.pend()), null, Modifier.fillMaxSize().drawWithContent { drawContent(); if (flash > 0) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .5f * flash), Color.Transparent), radius = size.width * .45f), blendMode = BlendMode.Plus) }, contentScale = ContentScale.FillBounds)
        }
    }
}

// ---------------------------------------------------------------- street, rain, smoke

@Composable fun Street(modifier: Modifier, cfg: Cfg, live: Boolean) {
    Box(modifier.clipToBounds()) {
        if (cfg.scene == 3 && cfg.photo != null) AsyncImage(File(cfg.photo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }))
        else { val (z, o) = when (cfg.scene) { 1 -> 2.1f to TransformOrigin(.05f, .36f); 2 -> 1.8f to TransformOrigin(.6f, 1f); else -> 1f to TransformOrigin.Center }
            Image(painterResource(R.drawable.street), null, Modifier.fillMaxSize().graphicsLayer { scaleX = z; scaleY = z; transformOrigin = o }, contentScale = ContentScale.Crop) }
        if (cfg.fog > 0) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xFFBDBDBD).copy(alpha = cfg.fog * .25f), .45f to Color(0xFFB4B4B4).copy(alpha = cfg.fog * .75f), .75f to Color(0xFF8A8A8A).copy(alpha = cfg.fog * .4f), 1f to Color.Transparent)))
        if (cfg.rain) Rain(live && cfg.motion)
    }
}
@Composable private fun Rain(live: Boolean) {
    val clock = rememberClock(live); val drops = remember { val r = kotlin.random.Random(5); List(4) { g -> List(26) { floatArrayOf(r.nextFloat(), r.nextFloat(), .55f + g * .28f + r.nextFloat() * .2f) } } }; val pts = remember { List(4) { ArrayList<Offset>(52) } }
    Canvas(Modifier.fillMaxSize()) { val d = density; val t = clock.value
        drops.forEachIndexed { g, list -> val o = pts[g]; o.clear()
            for (p in list) { val y = ((p[1] + t * p[2] * 1.05f) % 1.15f - .1f) * size.height; val x = p[0] * size.width * 1.1f - y * .07f; val l = 24f * d * p[2]; o += Offset(x, y); o += Offset(x - l * .07f, y + l) }
            drawPoints(o, PointMode.Lines, Color.White.copy(alpha = .05f + g * .035f), (.6f + g * .18f) * d, StrokeCap.Round) } }
}

@Composable fun OwnBack(modifier: Modifier, look: Look) {
    Box(modifier.background(Brush.linearGradient(listOf(Color.hsl(look.cfg.hue, .34f, .16f), look.bg, Color.hsl((look.cfg.hue + 40) % 360, .34f, .1f))))) {
        look.cfg.photo?.let { AsyncImage(File(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.fillMaxSize().background(look.bg.copy(alpha = look.cfg.dim))) }
    }
}

enum class Place { List, Chat, Plain }
/** Everything behind the content: scene of the theme or an own one, then weather, then wear. */
@Composable fun Backdrop(place: Place, modifier: Modifier = Modifier.fillMaxSize()) {
    val look = LocalLook.current; val c = look.cfg; val b = if (place == Place.Chat || c.sameBack && c.chat.kind != Back.THEME) c.chat else c.list; val worn = rememberWear(c.wear)
    Box(modifier.then(if (worn.isEmpty()) Modifier else Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.worn(worn)).background(look.bg)) {
        if (b.kind != Back.THEME) { OwnScene(b, look); if (place == Place.Plain) Box(Modifier.fillMaxSize().background(look.bg.copy(alpha = .55f))) }
        else when {
            look.ash && place == Place.Chat -> { Street(Modifier.fillMaxSize(), c, true); Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0xAA000000), .2f to Color.Transparent, .5f to Color(0x22000000), 1f to Color(0xB0000000)))) }
            look.ash && place == Place.List -> { Street(Modifier.fillMaxWidth().height(430.dp), c, true)
                Box(Modifier.fillMaxWidth().height(431.dp).background(Brush.verticalGradient(0f to Color(0x99000000), .2f to Color(0x22000000), .42f to look.bg.copy(alpha = .5f), .66f to look.bg.copy(alpha = .95f), 1f to look.bg))) }
            look.ash -> { Image(painterResource(R.drawable.street_blur), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.fillMaxSize().background(look.bg.copy(alpha = .84f))) }
            look.pendant -> { Box(Modifier.fillMaxSize().background(if ("bg" in c.colors) Brush.verticalGradient(listOf(lerp(look.bg, Color.White, .08f), look.bg)) else Brush.verticalGradient(0f to Color(0xFF151C2D), .4f to Color(0xFF0C111E), 1f to Color(0xFF05070D))))
                if (place == Place.Chat) Necklace(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 58.dp)) }
            else -> OwnBack(Modifier.fillMaxSize(), look)
        }
        if (c.fx.isNotEmpty() && !c.fxFront && place != Place.Plain) Effects(c.fx, c.fxSpeed, c.motion, look.accent)
    }
}
