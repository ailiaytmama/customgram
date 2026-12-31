package app.customgram.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.*
import app.customgram.R
import kotlinx.coroutines.*
import java.nio.ByteBuffer
import kotlin.math.*

/** Frames baked in Blender: burning end (32 steps of burn distance), ember light, falling ash; and simulated smoke. */
class CigArt(val base: ImageBitmap, val glow: ImageBitmap, val fall: ImageBitmap, val smoke: ImageBitmap)
private var art: CigArt? = null
@Composable fun rememberArt(): CigArt? { val ctx = LocalContext.current; var a by remember { mutableStateOf(art) }
    LaunchedEffect(Unit) { if (a == null) a = withContext(Dispatchers.Default) { loadArt(ctx) } }; return a }
fun loadArt(ctx: Context): CigArt = art ?: run {
    val o = BitmapFactory.Options().apply { inScaled = false }
    fun img(id: Int) = BitmapFactory.decodeResource(ctx.resources, id, o)
    /** Smoke is brightness only, so it is kept as an alpha mask, a quarter of the memory. */
    fun mask(b: Bitmap): Bitmap { val w = b.width; val h = b.height; val px = IntArray(w); val m = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8); val buf = ByteArray(m.rowBytes * h)
        for (y in 0 until h) { b.getPixels(px, 0, w, 0, y, w, 1); val r = y * m.rowBytes; for (x in 0 until w) buf[r + x] = AColor.green(px[x]).toByte() }; m.copyPixelsFromBuffer(ByteBuffer.wrap(buf)); b.recycle(); return m }
    CigArt(img(R.drawable.burn_base).asImageBitmap(), img(R.drawable.burn_glow).asImageBitmap(), img(R.drawable.ash_fall).asImageBitmap(), mask(img(R.drawable.smoke)).asImageBitmap()).also { art = it }
}

/** State of one cigarette. Distances are in source pixels: the tube is 180 thick, the burn front moves 9 per baked frame. */
@Stable class CigState {
    var burned by mutableFloatStateOf(0f)
    var ash by mutableFloatStateOf(REST)
    var level by mutableFloatStateOf(0f)
    /** Seconds since the ash broke off, negative when nothing is falling. */
    var fall by mutableFloatStateOf(-1f)
    var flare by mutableFloatStateOf(0f)
    val enter = Animatable(1f)
    var width by mutableIntStateOf(0)
    var scale by mutableFloatStateOf(1f)
    /** Where the paper burns now, in px from the left of the bar. The smoke starts there. */
    val tip get() = width - (REST + 14 + burned) * scale
    /** Advances the burn. [speed] in source px per second. */
    fun step(dt: Float, speed: Float, limit: Float) {
        val left = (1f - burned / max(1f, limit)).coerceIn(0f, 1f); val d = speed * dt * (.25f + .75f * left) * (if (left <= 0f) 0f else 1f) * (.75f + .7f * level)
        burned = min(limit, burned + d); ash += d; flare *= exp(-dt * 1.6f); if (fall >= 0f) { fall += dt; if (fall > 1f) fall = -1f }
        if (ash > DROP) { ash = 30f; fall = 0f; flare = 1f }
    }
    suspend fun fresh() { enter.snapTo(0f); burned = 0f; ash = REST; level = 0f; fall = -1f; flare = .5f; enter.animateTo(1f, soft()) }
    companion object { const val REST = 124f; const val DROP = 206f }
}

/** The input field is the cigarette itself: filter, paper that burns away, ember and ash. */
@Composable fun Cigarette(s: CigState, live: Boolean, modifier: Modifier, tube: Dp = 52.dp, tall: () -> Dp = { tube }, content: @Composable RowScope.() -> Unit) {
    val a = rememberArt(); val filter = ImageBitmap.imageResource(R.drawable.cig_filter); val paper = ImageBitmap.imageResource(R.drawable.cig_paper); val tip = ImageBitmap.imageResource(R.drawable.ash_tip); val clock = rememberClock(live)
    val k0 = with(androidx.compose.ui.platform.LocalDensity.current) { tube.toPx() / 180f }
    Row(modifier.onSizeChanged { s.width = it.width; s.scale = k0 }.drawBehind {
        val t = clock.value; val k = tube.toPx() / 180f; val h = 228 * tall().toPx() / 180f; val top = (size.height - h) / 2; val e = s.enter.value
        val full = size.width - (CigState.REST + 14) * k; val front = full - s.burned * k
        translate(-size.width * (1f - e) * .55f, 0f) {
            fun img(i: ImageBitmap, sx: Int, sy: Int, sw: Int, sh: Int, x: Float, y: Float, w: Float, hh: Float, al: Float = 1f, m: BlendMode = BlendMode.SrcOver) = drawImage(i, IntOffset(sx, sy), IntSize(sw, sh), IntOffset(x.roundToInt(), y.roundToInt()), IntSize(w.roundToInt(), hh.roundToInt()), al * e, blendMode = m, filterQuality = FilterQuality.Medium)
            val fw = 330 * k; val seam = front - 60 * k
            // Paper runs under both neighbours; their edges fade into it, so no joint is visible.
            if (seam > fw) { var x = fw - 24 * k; while (x < seam) { val part = min(1300 * k, seam - x); img(paper, 60, 0, (part / k).toInt().coerceIn(1, 1300), 228, x, top, part + 1, h); x += part } }
            drawIntoCanvas { c -> c.saveLayer(Rect(0f, top - 4, fw + 2, top + h + 4), Paint()) }; img(filter, 0, 0, 330, 228, 0f, top, fw, h); drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), fw - 26 * k, fw - 6 * k), Offset(0f, top - 4), Size(fw + 2, h + 8), blendMode = BlendMode.DstIn); drawIntoCanvas { it.restore() }
            if (a == null) return@translate
            val pos = s.burned / 9f; val i = floor(pos).toInt(); val f = pos - i; val x0 = full - 146 * k; val end = front + s.ash * k
            // Relief is fixed to the cigarette, so neighbouring frames line up and only the burn front moves between them.
            fun head(n: Int, al: Float) { val q = ((n % 32) + 32) % 32; img(a.base, (q % 4) * 414, (q / 4) * 228, 414, 228, x0 - n * 9 * k, top, 414 * k, h, al) }
            drawIntoCanvas { c -> c.saveLayer(Rect(front - 150 * k, top - 4, end + 2, top + h + 4), Paint()) }
            clipRect(front - 128 * k, top - 4, floor(end) - 1f, top + h + 4) { head(i, 1f); if (f > .01f) head(i + 1, f) }
            img(tip, 0, 0, 96, 228, end - 96 * k, top, 96 * k, h, 1f, BlendMode.Modulate)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), front - 124 * k, front - 70 * k), Offset(front - 150 * k, top - 4), Size(end - front + 156 * k, h + 8), blendMode = BlendMode.DstIn)
            drawIntoCanvas { it.restore() }
            val breath = .60f + .10f * sin(t * 1.7f) + .06f * sin(t * 4.3f + 1f) + .04f * sin(t * 11f); val heat = (breath + .55f * s.level + .5f * s.flare).coerceIn(0f, 1.15f)
            fun glow(n: Int, al: Float) { val q = ((n % 32) + 32) % 32; img(a.glow, (q % 8) * 200, (q / 8) * 152, 200, 152, x0 - n * 9 * k + 40 * k, top, 300 * k, h, min(1f, al * heat), BlendMode.Plus) }
            glow(i, 1f - f); if (f > .01f) glow(i + 1, f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFF6A22).copy(alpha = (.13f * heat).coerceIn(0f, 1f)), Color.Transparent), Offset(front, top + h / 2), 120 * k), 120 * k, Offset(front, top + h / 2), blendMode = BlendMode.Plus)
            val fr = (s.fall * 28f).toInt(); if (s.fall >= 0f && fr in 0..25) img(a.fall, (fr % 7) * 300, (fr / 7) * 300, 300, 300, front + (18 - 70.5f) * k, top + h / 2 - 103.8f * k, 420 * k, 420 * k)
        }
    }, verticalAlignment = Alignment.CenterVertically, content = content)
}

/** Two sheets of the simulated smoke, one mirrored and slower, rising from [x] px. */
@Composable fun Smoke(x: () -> Float, strength: () -> Float, live: Boolean, modifier: Modifier) {
    val a = rememberArt() ?: return; val clock = rememberClock(live); val tint = remember { ColorFilter.tint(Color(0xFFEDEDED)) }
    Canvas(modifier) { val t = clock.value
        fun sheet(phase: Float, fps: Float, h: Float, al: Float, flip: Boolean) { val p = (t * fps + phase) % 72f; val i = p.toInt(); val f = p - i; val w = h * 192 / 448
            fun one(n: Int, o: Float) { val q = n % 72; if (o > .01f) drawImage(a.smoke, IntOffset((q % 18) * 192, (q / 18) * 448), IntSize(192, 448), IntOffset((x() - w / 2).toInt(), (size.height - h).toInt()), IntSize(w.toInt(), h.toInt()), min(1f, o * al * strength()), colorFilter = tint) }
            if (flip) scale(-1f, 1f, Offset(x(), 0f)) { one(i, 1 - f); one(i + 1, f) } else { one(i, 1 - f); one(i + 1, f) } }
        sheet(0f, 21f, size.height * .82f, .62f, false); sheet(31f, 16f, size.height, .34f, true)
    }
}
