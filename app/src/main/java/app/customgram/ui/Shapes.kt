package app.customgram.ui

import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.unit.*
import kotlin.math.*

/** Every message outline of the constructor. [corners] are shares of [corner] for the four corners of an outgoing message; incoming ones are mirrored. */
class FormShape(private val form: Form, private val out: Boolean, private val corner: Float, private val corners: List<Float>, private val seed: Int = 1) : Shape {
    override fun equals(other: Any?) = other is FormShape && other.form == form && other.out == out && other.corner == corner && other.corners == corners && other.seed == seed
    override fun hashCode() = form.hashCode() * 31 + seed + corner.hashCode()
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val d = density.density; val w = size.width; val h = size.height; val m = min(w, h) / 2; val r = min(corner * d, m); val rnd = kotlin.random.Random(seed)
        val c = (if (out) corners else listOf(corners[1], corners[0], corners[3], corners[2])).map { min(corner * d * it, m) }
        fun flip(p: Path): Outline { if (!out) p.transform(Matrix().apply { translate(w, 0f); scale(-1f, 1f) }); return Outline.Generic(p) }
        fun round(a: List<Float>) = Outline.Rounded(RoundRect(0f, 0f, w, h, CornerRadius(a[0]), CornerRadius(a[1]), CornerRadius(a[2]), CornerRadius(a[3])))
        /** Walks around a rounded rectangle and moves each point by [f] along the outer normal. */
        fun around(step: Float, rad: Float, f: (Float, Float) -> Float): Outline { val p = Path(); val s = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(rad))) }; val pm = PathMeasure(); pm.setPath(s, true); val len = pm.length; val n = max(12, (len / step).toInt())
            for (i in 0 until n) { val at = len * i / n; val o = pm.getPosition(at); val t = pm.getTangent(at); val k = f(at, len); val x = o.x + t.y * k; val y = o.y - t.x * k; if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }; p.close(); return Outline.Generic(p) }
        return when (form) {
            Form.Auto, Form.Round -> round(List(4) { r })
            Form.Soft -> round(c)
            Form.Square -> round(List(4) { min(3 * d, m) })
            Form.Drop -> round(if (out) listOf(m, m, 2 * d, m) else listOf(m, m, m, 2 * d))
            Form.Tail -> { val t = min(7 * d, h / 3); flip(Path().apply { moveTo(r, 0f); lineTo(w - r, 0f); cubicTo(w - r * .45f, 0f, w, r * .45f, w, r); lineTo(w, h - max(t * 1.5f, 1f)); cubicTo(w, h - t * .7f, w + t * .35f, h - t * .2f, w + t * .9f, h); cubicTo(w + t * .1f, h + t * .1f, w - t * .6f, h - t * .15f, w - t * 1.1f, h - t * .5f); cubicTo(w - t * 1.7f, h - t * .1f, w - t * 2.2f, h, w - max(r, t * 2.4f).coerceAtMost(w / 2), h); lineTo(r, h); cubicTo(r * .45f, h, 0f, h - r * .45f, 0f, h - r); lineTo(0f, r); cubicTo(0f, r * .45f, r * .45f, 0f, r, 0f); close() }) }
            Form.Cut -> { val k = c.map { it * .8f }; Outline.Generic(Path().apply { moveTo(k[0], 0f); lineTo(w - k[1], 0f); lineTo(w, k[1]); lineTo(w, h - k[2]); lineTo(w - k[2], h); lineTo(k[3], h); lineTo(0f, h - k[3]); lineTo(0f, k[0]); close() }) }
            Form.Notch -> NotchShape((corner * .5f).dp).createOutline(size, layoutDirection, density)
            Form.Burnt -> BurntShape(seed, corner.dp).createOutline(size, layoutDirection, density).let { o -> if (out) o else flip((o as Outline.Generic).path) }
            Form.Slant -> { val k = min(12 * d, w / 4); flip(Path().apply { moveTo(k + 3 * d, 0f); lineTo(w, 0f); quadraticTo(w + 1.5f * d, 0f, w, 4 * d); lineTo(w - k, h - 3 * d); quadraticTo(w - k - d, h, w - k - 4 * d, h); lineTo(0f, h); quadraticTo(-1.5f * d, h, 0f, h - 4 * d); lineTo(k - d, 3 * d); quadraticTo(k, 0f, k + 3 * d, 0f); close() }) }
            Form.Hex -> { val k = min(min(corner * .7f * d, h / 2), w / 4); Outline.Generic(Path().apply { moveTo(k, 0f); lineTo(w - k, 0f); lineTo(w, k); lineTo(w, h - k); lineTo(w - k, h); lineTo(k, h); lineTo(0f, h - k); lineTo(0f, k); close() }) }
            Form.Torn -> { val a = 3.2f * d; fun line(n: Int) = FloatArray(n + 1) { rnd.nextFloat() }
        val nx = max(6, (w / (6 * d)).toInt()); val ny = max(3, (h / (14 * d)).toInt()); val t = line(nx); val b = line(nx); val l = line(ny); val rr = line(ny)
                Outline.Generic(Path().apply { moveTo(0f, t[0] * a); for (i in 1..nx) lineTo(w * i / nx, t[i] * a); for (i in 1..ny) lineTo(w - rr[i] * a * .4f, h * i / ny); for (i in nx downTo 0) lineTo(w * i / nx, h - b[i] * a); for (i in ny - 1 downTo 1) lineTo(l[i] * a * .4f, h * i / ny); close() }) }
            Form.Stamp -> { val u = 4.2f * d; fun n(x: Float) = max(2, (x / (u * 2.1f)).roundToInt())
        val nx = n(w); val ny = n(h); val sx = w / nx; val sy = h / ny; val q = u * .62f
                Outline.Generic(Path().apply { moveTo(0f, 0f); for (i in 0 until nx) { val x = sx * (i + .5f); lineTo(x - q, 0f); arcTo(Rect(x - q, -q, x + q, q), 180f, -180f, false) }; lineTo(w, 0f); for (i in 0 until ny) { val y = sy * (i + .5f); lineTo(w, y - q); arcTo(Rect(w - q, y - q, w + q, y + q), 270f, -180f, false) }; lineTo(w, h); for (i in nx - 1 downTo 0) { val x = sx * (i + .5f); lineTo(x + q, h); arcTo(Rect(x - q, h - q, x + q, h + q), 0f, -180f, false) }; lineTo(0f, h); for (i in ny - 1 downTo 0) { val y = sy * (i + .5f); lineTo(0f, y + q); arcTo(Rect(-q, y - q, q, y + q), 90f, -180f, false) }; close() }) }
            Form.Wave -> around(2.5f * d, r) { a, len -> val n = (len / (17 * d)).roundToInt(); sin(a / len * 2 * PI.toFloat() * n) * 1.7f * d - 1.2f * d }
            Form.Cloud -> around(1.6f * d, min(r, 18 * d)) { a, len -> val n = max(6, (len / (22 * d)).roundToInt()); abs(sin(a / len * PI.toFloat() * n)) * 5f * d - 2.5f * d }
            Form.Spike -> { val pts = ArrayList<Offset>(); val s = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(min(r, 10 * d)))) }; val pm = PathMeasure(); pm.setPath(s, true); val n = max(8, (pm.length / (15 * d)).toInt()); for (i in 0 until n * 2) { val at = pm.length * i / (n * 2); val o = pm.getPosition(at); val t = pm.getTangent(at); val k = if (i % 2 == 0) -1f * d else (3f + 5f * rnd.nextFloat()) * d; pts += Offset(o.x + t.y * k, o.y - t.x * k) }; Outline.Generic(Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }) }
            Form.Pixel -> { val s = min(3.4f * d, m / 4); Outline.Generic(Path().apply { val st = listOf(3 to 0, 2 to 1, 1 to 2, 0 to 3); moveTo(3 * s, 0f); lineTo(w - 3 * s, 0f); for (i in 1..3) { lineTo(w - st[i - 1].first * s, i * s); lineTo(w - st[i].first * s, i * s) }; lineTo(w, h - 3 * s); for (i in 1..3) { lineTo(w - i * s, h - (4 - i) * s); lineTo(w - i * s, h - (3 - i) * s) }; lineTo(3 * s, h); for (i in 1..3) { lineTo((4 - i) * s, h - i * s); lineTo((3 - i) * s, h - i * s) }; lineTo(0f, 3 * s); for (i in 1..3) { lineTo(i * s, (4 - i) * s); lineTo(i * s, (3 - i) * s) }; close() }) }
            Form.Brush -> { val n = max(5, (h / (4.5f * d)).toInt()); val l = FloatArray(n + 1) { rnd.nextFloat().pow(1.8f) * 13 * d }; val rr = FloatArray(n + 1) { rnd.nextFloat().pow(1.8f) * 13 * d }; Outline.Generic(Path().apply { moveTo(l[0] - 6 * d, 0f); cubicTo(w * .3f, 1.4f * d, w * .7f, -1.4f * d, w + 6 * d - rr[0], .6f * d); for (i in 0 until n) { val y = h * (i + 1) / n; lineTo(w + 6 * d - rr[i], y - .9f * d); lineTo(w + 6 * d - rr[i + 1], y) }; cubicTo(w * .7f, h + 1.4f * d, w * .3f, h - 1.4f * d, l[n] - 6 * d, h); for (i in n downTo 1) { val y = h * (i - 1) / n; lineTo(l[i] - 6 * d, y + .9f * d); lineTo(l[i - 1] - 6 * d, y) }; close() }) }
            Form.Ticket -> { val q = min(7 * d, h / 5); val y = h / 2; val e = min(r, 8 * d); Outline.Generic(Path().apply { moveTo(e, 0f); lineTo(w - e, 0f); quadraticTo(w, 0f, w, e); lineTo(w, y - q); arcTo(Rect(w - q, y - q, w + q, y + q), 270f, -180f, false); lineTo(w, h - e); quadraticTo(w, h, w - e, h); lineTo(e, h); quadraticTo(0f, h, 0f, h - e); lineTo(0f, y + q); arcTo(Rect(-q, y - q, q, y + q), 90f, -180f, false); lineTo(0f, e); quadraticTo(0f, 0f, e, 0f); close() }) }
            Form.Scroll -> { val q = min(6 * d, h / 6); Outline.Generic(Path().apply { moveTo(-q * .6f, 0f); lineTo(w + q * .6f, 0f); cubicTo(w + q * 1.5f, q * .4f, w + q * 1.5f, q * 1.6f, w + q * .5f, q * 2); lineTo(w - q * .3f, q * 2); cubicTo(w - q * .8f, h * .4f, w - q * .1f, h * .6f, w - q * .4f, h - q * 2); lineTo(w + q * .5f, h - q * 2); cubicTo(w + q * 1.5f, h - q * 1.6f, w + q * 1.5f, h - q * .4f, w + q * .6f, h); lineTo(-q * .6f, h); cubicTo(-q * 1.5f, h - q * .4f, -q * 1.5f, h - q * 1.6f, -q * .5f, h - q * 2); lineTo(q * .4f, h - q * 2); cubicTo(q * .9f, h * .6f, q * .1f, h * .4f, q * .3f, q * 2); lineTo(-q * .5f, q * 2); cubicTo(-q * 1.5f, q * 1.6f, -q * 1.5f, q * .4f, -q * .6f, 0f); close() }) }
            Form.Bare -> Outline.Rectangle(Rect(0f, 0f, 0f, 0f))
        }
    }
}
/** Extra room the text needs so that it never touches a ragged edge. */
fun Form.inset() = when (this) { Form.Hex, Form.Slant -> 6.dp; Form.Brush, Form.Scroll, Form.Ticket -> 5.dp; Form.Torn, Form.Stamp, Form.Spike, Form.Wave -> 3.dp; else -> 0.dp }

@Composable fun bubbleShape(l: Look, out: Boolean, seed: Int): Shape { val c = l.cfg; val f = l.form(out)
    return remember(c.theme, f, c.corner, c.corners, out, seed) { if (l.ash && (if (out) c.formOut else c.formIn) == Form.Auto && c.bubble == 0 && !out) RoundedCornerShape(6.dp, 22.dp, 22.dp, 22.dp) else FormShape(f, out, c.corner, c.corners, seed) } }

/** Bubble painted as filled paths. No clipping and no extra layers, so long lists scroll at full speed. */
fun Modifier.bubble(l: Look, out: Boolean, shape: Shape, wear: List<Pair<ImageBitmap, Float>> = emptyList(), seed: Int = 0): Modifier = drawWithCache {
    val o = shape.createOutline(size, layoutDirection, this); val d = density; val c = l.cfg; val f = l.form(out); val bare = f == Form.Bare; val a = l.own(if (out) "outA" else "inA"); val b = l.own(if (out) "outB" else "inB") ?: a
    val fill: Brush = when { a != null -> if (a == b) SolidColor(a) else Brush.verticalGradient(listOf(a, b!!)); l.ash && out -> SolidColor(Color(0xFFF0F0EE)); l.ash -> SolidColor(Color(0xE8121212)); l.pendant && out -> Brush.verticalGradient(listOf(lerp(l.accent, Color.Black, .14f), lerp(l.accent, Color.Black, .56f))); l.pendant -> Brush.verticalGradient(listOf(Color(0xF51D263A), Color(0xF5111726))); out -> Brush.linearGradient(listOf(lerp(l.accent, Color.White, .12f), l.accent)); else -> SolidColor(lerp(l.panel, Color.White, .07f)) }
    val corner = if (out) Offset(size.width, size.height) else Offset(0f, size.height); val paper = a ?: if (l.ash && out) Color(0xFFF0F0EE) else null
    val burn = if (f == Form.Burnt) Brush.radialGradient(0f to Color(0xFF0B0B0B), .34f to Color(0xFF141210), .44f to Color(0xFF3A2C24), .56f to Color(0xFF75706C).copy(alpha = .9f), .76f to Color(0xFFC9C9C9).copy(alpha = if (paper != null) .4f else .12f), 1f to Color.Transparent, center = corner, radius = 34f * d) else null
    val edge = l.own("edge"); val rim: Brush? = if (edge != null) SolidColor(edge) else if (!l.pendant) (if (c.edge > 0) SolidColor(l.line) else null) else if (out) Brush.linearGradient(listOf(lerp(l.accent, Color.White, .55f), lerp(l.accent, Color.Black, .2f), lerp(l.accent, Color.White, .25f))) else Steel
    val line = if (c.edge > 0) c.edge * d else if (l.pendant || edge != null) 1.3f * d else 0f; val al = if (out) c.alphaOut else if (c.alphaIn == .92f) 1f else c.alphaIn
    val dark = if (c.shade > 0) Brush.radialGradient(listOf(Color.Black.copy(alpha = .55f * c.shade), Color.Transparent), Offset(size.width / 2, size.height * .62f), max(size.width, size.height) * .72f) else null
    val marks = wear.map { (img, p) -> ShaderBrush(ImageShader(img, TileMode.Mirror, TileMode.Mirror).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(-(seed * 97 % 400).toFloat(), -(seed * 151 % 800).toFloat()) }) }) to p }
    onDrawBehind { if (bare) return@onDrawBehind; dark?.let { drawRect(it, Offset(-14 * d, -4 * d), Size(size.width + 28 * d, size.height + 22 * d)) }; drawOutline(o, fill, al); burn?.let { drawOutline(o, it, al) }; marks.forEach { (m, p) -> drawOutline(o, m, p, blendMode = BlendMode.Overlay) }; if (rim != null && line > 0) drawOutline(o, rim, al, style = Stroke(line)) }
}

fun faceShape(f: Face): Shape = when (f) { Face.Auto, Face.Circle -> CircleShape; Face.Squircle -> Squircle; Face.Square -> RoundedCornerShape(12); Face.Hex -> HexFace; Face.Gem -> GemShape; Face.Rhomb -> RhombFace; Face.Leaf -> RoundedCornerShape(50, 14, 50, 14); Face.Star -> StarFace; Face.Heart -> HeartFace; Face.Shield -> ShieldFace; Face.Flower -> FlowerFace }
private fun polar(n: Int, f: (Float) -> Float): Shape = GenericShape { s, _ -> for (i in 0 until n) { val a = 2 * PI.toFloat() * i / n - PI.toFloat() / 2; val r = f(a) * s.minDimension / 2; val x = s.width / 2 + r * cos(a); val y = s.height / 2 + r * sin(a); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
private val Squircle = polar(120) { a -> 1f / (abs(cos(a)).pow(4f) + abs(sin(a)).pow(4f)).pow(.25f) }
private val FlowerFace = polar(160) { a -> .92f + .08f * cos((a + PI.toFloat() / 2) * 8) }
private val StarFace = polar(200) { a -> .86f + .14f * cos((a + PI.toFloat() / 2) * 5) }
private val HexFace: Shape = GenericShape { s, _ -> moveTo(s.width * .5f, 0f); lineTo(s.width * .95f, s.height * .25f); lineTo(s.width * .95f, s.height * .75f); lineTo(s.width * .5f, s.height); lineTo(s.width * .05f, s.height * .75f); lineTo(s.width * .05f, s.height * .25f); close() }
private val RhombFace: Shape = GenericShape { s, _ -> val w = s.width; val h = s.height; moveTo(w * .42f, h * .04f); quadraticTo(w / 2, -h * .02f, w * .58f, h * .04f); lineTo(w * .96f, h * .42f); quadraticTo(w * 1.02f, h / 2, w * .96f, h * .58f); lineTo(w * .58f, h * .96f); quadraticTo(w / 2, h * 1.02f, w * .42f, h * .96f); lineTo(w * .04f, h * .58f); quadraticTo(-w * .02f, h / 2, w * .04f, h * .42f); close() }
private val HeartFace: Shape = GenericShape { s, _ -> val w = s.width; val h = s.height; moveTo(w / 2, h * .97f); cubicTo(w * .1f, h * .72f, 0f, h * .5f, 0f, h * .32f); cubicTo(0f, h * .02f, w * .36f, -h * .06f, w / 2, h * .2f); cubicTo(w * .64f, -h * .06f, w, h * .02f, w, h * .32f); cubicTo(w, h * .5f, w * .9f, h * .72f, w / 2, h * .97f); close() }
private val ShieldFace: Shape = GenericShape { s, _ -> val w = s.width; val h = s.height; moveTo(w / 2, 0f); cubicTo(w * .66f, h * .1f, w * .82f, h * .12f, w * .97f, h * .12f); cubicTo(w, h * .6f, w * .84f, h * .86f, w / 2, h); cubicTo(w * .16f, h * .86f, 0f, h * .6f, w * .03f, h * .12f); cubicTo(w * .18f, h * .12f, w * .34f, h * .1f, w / 2, 0f); close() }

private val thick = HashMap<Pair<ImageVector, Float>, ImageVector>()
/** The same icon with thinner or bolder lines. */
fun ImageVector.weight(k: Float): ImageVector = if (k == 1f) this else thick.getOrPut(this to k) { ImageVector.Builder("i", defaultWidth, defaultHeight, viewportWidth, viewportHeight).apply { for (n in root) if (n is VectorPath) addPath(n.pathData, stroke = n.stroke, strokeLineWidth = n.strokeLineWidth * k, strokeLineCap = n.strokeLineCap, strokeLineJoin = n.strokeLineJoin, fill = n.fill) }.build() }
