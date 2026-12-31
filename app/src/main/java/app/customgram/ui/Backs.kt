package app.customgram.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*

private val wears = HashMap<Wear, ImageBitmap>()
/** Chosen wear textures with their strength, decoded once. */
@Composable fun rememberWear(map: Map<Wear, Float>, on: Boolean = true): List<Pair<ImageBitmap, Float>> { val ctx = LocalContext.current; val want = if (on) map.filter { it.value > .01f } else emptyMap(); var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(want.keys) { val miss = want.keys.filter { it !in wears }; if (miss.isNotEmpty()) { withContext(Dispatchers.IO) { miss.map { it to BitmapFactory.decodeResource(ctx.resources, it.res, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap() } }.forEach { (k, b) -> wears[k] = b }; tick++ } }
    return remember(want, tick) { want.mapNotNull { (k, v) -> wears[k]?.let { it to v } } } }
fun Modifier.worn(w: List<Pair<ImageBitmap, Float>>): Modifier = if (w.isEmpty()) this else drawWithContent { drawContent(); w.forEach { (img, p) -> val k = max(size.width / img.width, size.height / img.height); val sw = (size.width / k).toInt(); val sh = (size.height / k).toInt(); drawImage(img, IntOffset((img.width - sw) / 2, (img.height - sh) / 2), IntSize(sw, sh), IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()), p, blendMode = BlendMode.Overlay) } }

fun filterOf(gray: Float, bright: Float, contrast: Float): ColorFilter? { if (gray == 0f && bright == 0f && contrast == 0f) return null; val k = 1f + contrast * (if (contrast > 0) 1.2f else .8f); val o = 127.5f * (1 - k) + bright * 140f
    val m = ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, o, 0f, k, 0f, 0f, o, 0f, 0f, k, 0f, o, 0f, 0f, 0f, 1f, 0f)); m.timesAssign(ColorMatrix().apply { setToSaturation(1f - gray) }); return ColorFilter.colorMatrix(m) }

private val photos = HashMap<String, ImageBitmap>()
/** Background photo at screen size, kept while it is in use. */
@Composable fun rememberPhoto(path: String): ImageBitmap? { var b by remember(path) { mutableStateOf(photos[path]) }
    LaunchedEffect(path) { if (b == null && path.isNotBlank()) b = withContext(Dispatchers.IO) { runCatching { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(path, o); var s = 1; while (max(o.outWidth, o.outHeight) / (s * 2) >= 2200) s *= 2; BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })!!.asImageBitmap() }.getOrNull() }?.also { if (photos.size > 3) photos.clear(); photos[path] = it } }
    return b }

/** Where the photo lies: always covers the frame, then zoomed, turned and moved by the person. */
fun DrawScope.photoAt(img: ImageBitmap, b: Back, filter: ColorFilter? = null) { val rad = b.turn * PI.toFloat() / 180; val cw = abs(size.width * cos(rad)) + abs(size.height * sin(rad)); val ch = abs(size.width * sin(rad)) + abs(size.height * cos(rad)); val k = max(cw / img.width, ch / img.height) * b.zoom
    withTransform({ translate(size.width / 2 + b.x * size.width, size.height / 2 + b.y * size.height); rotate(b.turn, Offset.Zero); scale(k, k, Offset.Zero) }) { drawImage(img, Offset(-img.width / 2f, -img.height / 2f), colorFilter = filter) } }
/** Keeps the frame covered after a move. */
fun Back.fitted(img: ImageBitmap, w: Float, h: Float): Back { val rad = turn * PI.toFloat() / 180; val cw = abs(w * cos(rad)) + abs(h * sin(rad)); val ch = abs(w * sin(rad)) + abs(h * cos(rad)); val z = zoom.coerceIn(1f, 8f); val k = max(cw / img.width, ch / img.height) * z; val mx = max(0f, (img.width * k - cw) / 2); val my = max(0f, (img.height * k - ch) / 2)
    val px = x * w; val py = y * h; val lx = (px * cos(rad) + py * sin(rad)).coerceIn(-mx, mx); val ly = (-px * sin(rad) + py * cos(rad)).coerceIn(-my, my); return copy(zoom = z, x = (lx * cos(rad) - ly * sin(rad)) / w, y = (lx * sin(rad) + ly * cos(rad)) / h) }

val Patterns get() = listOf(tr("Нет"), tr("Точки"), tr("Сетка"), tr("Полосы"), tr("Соты"), tr("Кресты"), tr("Волны"), tr("Чешуя"), tr("Треугольники"), tr("Кирпич"), tr("Звёзды"), tr("Горох"))
private fun DrawScope.pattern(kind: Int, c: Color, s: Float) { val w = max(.8f * density, s * .035f); val st = Stroke(w); val p = Path(); fun grid(dx: Float, dy: Float, shift: Float = 0f, f: (Float, Float) -> Unit) { var y = 0f; var i = 0; while (y < size.height + dy) { var x = if (i % 2 == 1) shift else 0f; while (x < size.width + dx) { f(x, y); x += dx }; y += dy; i++ } }
    when (kind) {
        1 -> { val pts = ArrayList<Offset>(); grid(s * .5f, s * .5f, s * .25f) { x, y -> pts += Offset(x, y) }; drawPoints(pts, PointMode.Points, c, s * .09f, StrokeCap.Round); return }
        2 -> { var x = 0f; while (x < size.width) { p.moveTo(x, 0f); p.lineTo(x, size.height); x += s }; var y = 0f; while (y < size.height) { p.moveTo(0f, y); p.lineTo(size.width, y); y += s } }
        3 -> { var x = -size.height; while (x < size.width) { p.moveTo(x, size.height); p.lineTo(x + size.height, 0f); x += s * .6f } }
        4 -> { val r = s * .5f; grid(r * 1.732f, r * 1.5f, r * .866f) { x, y -> for (i in 0..3) { val a = PI.toFloat() / 180 * (60 * i - 90); val q = Offset(x + r * cos(a), y + r * sin(a)); if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) } } }
        5 -> grid(s * .8f, s * .8f, s * .4f) { x, y -> val r = s * .11f; p.moveTo(x - r, y); p.lineTo(x + r, y); p.moveTo(x, y - r); p.lineTo(x, y + r) }
        6 -> { var y = 0f; while (y < size.height + s) { p.moveTo(0f, y); var x = 0f; while (x < size.width) { p.quadraticTo(x + s * .25f, y - s * .25f, x + s * .5f, y); p.quadraticTo(x + s * .75f, y + s * .25f, x + s, y); x += s }; y += s * .45f } }
        7 -> grid(s * .8f, s * .4f, s * .4f) { x, y -> p.addArc(Rect(x - s * .4f, y - s * .4f, x + s * .4f, y + s * .4f), 0f, 180f) }
        8 -> grid(s, s * .866f, s * .5f) { x, y -> p.moveTo(x, y); p.lineTo(x + s, y); p.lineTo(x + s / 2, y + s * .866f); p.close() }
        9 -> grid(s, s * .45f, s * .5f) { x, y -> p.addRect(Rect(x, y, x + s, y + s * .45f)) }
        10 -> grid(s, s, s * .5f) { x, y -> for (i in 0..9) { val a = PI.toFloat() * i / 5 - PI.toFloat() / 2; val r = s * (if (i % 2 == 0) .16f else .06f); if (i == 0) p.moveTo(x + r * cos(a), y + r * sin(a)) else p.lineTo(x + r * cos(a), y + r * sin(a)) }; p.close() }
        11 -> { grid(s, s, s * .5f) { x, y -> p.addOval(Rect(Offset(x, y), s * .2f)) }; drawPath(p, c); return }
        else -> return }
    drawPath(p, c, style = st) }

/** Background made by the person: colours or an own photo, with every adjustment. */
@Composable fun OwnScene(b: Back, l: Look, modifier: Modifier = Modifier.fillMaxSize()) {
    val img = if (b.kind == Back.PHOTO) rememberPhoto(b.photo) else null; val f = remember(b.gray, b.bright, b.contrast) { filterOf(b.gray, b.bright, b.contrast) }
    Box(modifier.clipToBounds()) {
        Box(Modifier.fillMaxSize().then(if (b.blur > .01f && Build.VERSION.SDK_INT >= 31 && b.kind == Back.PHOTO) Modifier.blur((b.blur * 40).dp, BlurredEdgeTreatment.Rectangle) else Modifier).drawWithCache {
            val rad = b.angle * PI.toFloat() / 180; val dx = sin(rad); val dy = -cos(rad); val len = (abs(size.width * dx) + abs(size.height * dy)) / 2; val c0 = Offset(size.width / 2, size.height / 2); val cs = b.colors.map { it.color() }.let { if (it.size == 1) it + it else it }
            val g = Brush.linearGradient(cs, c0 - Offset(dx, dy) * len, c0 + Offset(dx, dy) * len)
            onDrawBehind { if (img != null) photoAt(img, b, f) else if (b.kind == Back.COLORS) drawRect(g) else drawRect(l.bg) } })
        if (b.tint ushr 24 != 0L) Box(Modifier.fillMaxSize().background(b.tint.color())); if (b.kind == Back.PHOTO && b.dim > 0) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = b.dim * .9f)))
        if (b.pattern > 0) Spacer(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind { pattern(b.pattern, Color.White.copy(alpha = b.patternPower), (14 + 60 * b.patternSize) * density) })
        if (b.vignette > 0) Spacer(Modifier.fillMaxSize().drawBehind { drawRect(Brush.radialGradient(.45f to Color.Transparent, 1f to Color.Black.copy(alpha = b.vignette), center = center, radius = size.maxDimension * .62f)) }) }
}

private class Bit(val x: Float, val y: Float, val z: Float, val p: Float, val s: Float)
/** Weather and particles, several kinds at once. Positions depend only on time, so nothing is allocated per frame. */
@Composable fun Effects(fx: Map<Fx, Float>, speed: Float, live: Boolean, accent: Color, modifier: Modifier = Modifier.fillMaxSize()) {
    if (fx.isEmpty()) return; val clock = rememberClock(live); val bits = remember { val r = kotlin.random.Random(9); List(120) { Bit(r.nextFloat(), r.nextFloat(), .35f + .65f * r.nextFloat(), r.nextFloat() * 6.28f, r.nextFloat()) } }; val petal = remember { Path() }
    Canvas(modifier) { val t = clock.value * (.35f + speed * 1.3f); val d = density; val w = size.width; val h = size.height; fun f(v: Float) = v - floor(v)
        fx.forEach { (k, a) -> val n = (12 + a * 108).toInt(); for (i in 0 until n) { val b = bits[i]; when (k) {
            Fx.Rain -> { val y = f(b.y + t * (.9f + b.z * .7f)) * h * 1.1f; val x = b.x * w * 1.1f - y * .06f; val l = 26 * d * b.z; drawLine(Color.White.copy(alpha = .07f + .15f * b.z * b.s), Offset(x, y - l), Offset(x - l * .06f, y), (.6f + .7f * b.z) * d, StrokeCap.Round) }
            Fx.Snow -> { val y = f(b.y + t * .05f * (.6f + b.z)) * h * 1.05f; drawCircle(Color.White.copy(alpha = .25f + .6f * b.z * b.s), (1f + 2.6f * b.z * b.z) * d, Offset(b.x * w + sin(t * .8f + b.p) * 14 * d * b.z, y)) }
            Fx.Embers -> { val u = f(b.y + t * .09f * (.5f + b.z)); val y = h * (1.02f - u); val x = b.x * w + sin(t * 1.3f + b.p + u * 5) * 20 * d; val al = (1 - u) * (.55f + .45f * sin(t * 7 + b.p)); val r = (.8f + 1.5f * b.z) * d; drawCircle(Color(0xFFFF6A1E).copy(alpha = (al * .22f).coerceIn(0f, 1f)), r * 4, Offset(x, y), blendMode = BlendMode.Plus); drawCircle(Color(0xFFFFB067).copy(alpha = al.coerceIn(0f, 1f)), r, Offset(x, y), blendMode = BlendMode.Plus) }
            Fx.Ash -> { val y = f(b.y + t * .035f * (.6f + b.z)) * h * 1.05f; val x = b.x * w + sin(t * .6f + b.p) * 26 * d; val s = (1.5f + 3 * b.z) * d; rotate((t * 40 + b.p * 60) % 360, Offset(x, y)) { drawOval(Color(0xFFB9B5AF).copy(alpha = .25f + .4f * b.s), Offset(x - s, y - s * .4f * abs(cos(t + b.p))), Size(s * 2, s * .8f * abs(cos(t + b.p)) + d * .5f)) } }
            Fx.Petals -> if (i < n / 2) { val y = f(b.y + t * .055f * (.6f + b.z)) * h * 1.08f - 10 * d; val x = b.x * w + sin(t * .7f + b.p) * 34 * d; val s = (5 + 6 * b.z) * d; petal.rewind(); petal.moveTo(0f, -s); petal.cubicTo(s * .9f, -s * .5f, s * .6f, s * .7f, 0f, s); petal.cubicTo(-s * .6f, s * .7f, -s * .9f, -s * .5f, 0f, -s); withTransform({ translate(x, y); rotate((t * 35 + b.p * 57) % 360, Offset.Zero); scale(1f, .35f + .65f * abs(cos(t * 1.1f + b.p)), Offset.Zero) }) { drawPath(petal, lerp(accent, Color.White, .3f + .4f * b.s), .75f) } }
            Fx.Stars -> { val tw = .5f + .5f * sin(t * (1 + b.z * 2) + b.p); drawCircle(Color.White.copy(alpha = .15f + .75f * tw * b.s), (.5f + 1.2f * b.z) * d, Offset(b.x * w, b.y * h)) }
            Fx.Fireflies -> if (i < n / 2) { val x = (b.x + .06f * sin(t * .5f * b.z + b.p)) * w; val y = (b.y + .05f * cos(t * .43f * b.z + b.p * 2)) * h; val al = max(0f, sin(t * .9f + b.p * 3)); drawCircle(Brush.radialGradient(listOf(Color(0xFFD9FF7A).copy(alpha = .5f * al), Color.Transparent), Offset(x, y), 16 * d), 16 * d, Offset(x, y), blendMode = BlendMode.Plus); drawCircle(Color(0xFFF4FFC8).copy(alpha = al), 1.7f * d, Offset(x, y)) }
            Fx.Bubbles -> if (i < n / 2) { val u = f(b.y + t * .05f * (.5f + b.z)); val c = Offset(b.x * w + sin(t + b.p) * 12 * d, h * (1.05f - 1.1f * u)); val r = (4 + 13 * b.z) * d; drawCircle(Color.White.copy(alpha = .22f), r, c, style = Stroke(d)); drawCircle(Color.White.copy(alpha = .4f), r * .16f, c + Offset(-r * .4f, -r * .4f)) }
            Fx.Smoke -> if (i < n / 9) { val u = f(b.y + t * .03f * (.6f + b.z)); val c = Offset(b.x * w + sin(t * .3f + b.p) * 60 * d, h * (1.15f - 1.3f * u)); val r = (70 + 130 * b.z) * d * (.6f + u); drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .10f * sin(u * 3.14f)), Color.Transparent), c, r), r, c) }
        } } } }
}
