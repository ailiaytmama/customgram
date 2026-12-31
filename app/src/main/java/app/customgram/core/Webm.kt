package app.customgram.core

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.File

/** Video stickers and emoji. Android's own decoder drops the transparency of WebM, so the colour and alpha streams are read and decoded separately. */
object Webm {
    class Clip(val w: Int, val h: Int, val color: List<ByteArray>, val alpha: List<ByteArray>, val ms: List<Int>)

    fun parse(b: ByteArray): Clip {
        var w = 0; var h = 0; val color = ArrayList<ByteArray>(); val alpha = ArrayList<ByteArray>(); val ms = ArrayList<Int>(); var base = 0
        fun num(at: Int, n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (b[at + i].toLong() and 255); return v }
        fun width(at: Int): Int { val x = b[at].toInt() and 255; var n = 1; var m = 0x80; while (n <= 8 && x and m == 0) { m = m shr 1; n++ }; return n }
        fun block(at: Int, end: Int) { val n = width(at); val t = num(at + n, 2).toShort().toInt(); color += b.copyOfRange(at + n + 3, end); ms += base + t }
        fun walk(from: Int, to: Int) { var p = from; while (p < to - 1) { val idn = width(p); if (idn > 4 || p + idn >= to) return; val id = num(p, idn); p += idn; val sn = width(p); if (sn > 8 || p + sn > to) return; val raw = num(p, sn); val mask = (1L shl (7 * sn)) - 1; val size = raw and mask; p += sn; val end = if (size == mask) to else minOf(to.toLong(), p + size).toInt()
            when (id) { 0x18538067L, 0x1654AE6BL, 0xAEL, 0xE0L, 0x1F43B675L, 0x75A1L, 0xA6L -> walk(p, end); 0xA0L -> { val had = alpha.size; walk(p, end); if (alpha.size == had) alpha += ByteArray(0) }; 0xB0L -> w = num(p, end - p).toInt(); 0xBAL -> h = num(p, end - p).toInt(); 0xE7L -> base = num(p, end - p).toInt(); 0xA3L -> { block(p, end); alpha += ByteArray(0) }; 0xA1L -> block(p, end); 0xA5L -> alpha += b.copyOfRange(p, end) }
            p = end } }
        walk(0, b.size); return Clip(w, h, color, if (alpha.all { it.isEmpty() }) emptyList() else alpha, ms)
    }

    private val soft by lazy { runCatching { android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { c -> !c.isEncoder && c.isSoftwareOnly && c.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_VP9, true) } }?.name }.getOrNull() }
    /** Decodes every frame and hands its planes to [f]. */
    private fun decode(frames: List<ByteArray>, w: Int, h: Int, f: (Int, android.media.Image) -> Unit) {
        // Stickers are tiny and many, which hardware decoders refuse, so the software one goes first.
        val c = soft?.let { runCatching { MediaCodec.createByCodecName(it) }.getOrNull() } ?: MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_VP9); try { c.configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_VP9, w, h).apply { setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) }, null, null, 0); c.start(); var i = 0; val info = MediaCodec.BufferInfo(); val t0 = System.currentTimeMillis()
            while (System.currentTimeMillis() - t0 < 20000) { if (i <= frames.size) { val n = c.dequeueInputBuffer(2000); if (n >= 0) { if (i == frames.size) c.queueInputBuffer(n, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM) else { val x = frames[i]; c.getInputBuffer(n)!!.apply { clear(); put(x) }; c.queueInputBuffer(n, 0, x.size, i * 1000L, 0) }; i++ } }
                val o = c.dequeueOutputBuffer(info, 2000); if (o >= 0) { if (info.size > 0 || c.getOutputImage(o) != null) c.getOutputImage(o)?.use { f((info.presentationTimeUs / 1000).toInt(), it) }; c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return } } } finally { runCatching { c.stop() }; c.release() } }

    /** Frames of size [px] (longer side), at most [fps] a second. */
    fun frames(file: File, px: Int, fps: Int): Pair<List<Bitmap>, Int> { var tries = 0; while (true) try { return once(file, px, fps) } catch (e: IllegalStateException) { if (++tries > 3) throw e; Thread.sleep(400L * tries) } }
    private fun once(file: File, px: Int, fps: Int): Pair<List<Bitmap>, Int> { val c = parse(file.readBytes()); check(c.w > 0 && c.color.isNotEmpty()); val k = px.toFloat() / maxOf(c.w, c.h); val w = maxOf(1, (c.w * k).toInt()); val h = maxOf(1, (c.h * k).toInt()); val step = 1000 / fps; val keep = HashMap<Int, Int>(); var last = -9999; c.ms.forEachIndexed { i, t -> if (t - last >= step - 3) { keep[i] = keep.size; last = t } }
        val pix = Array(keep.size) { IntArray(w * h) }
        decode(c.color, c.w, c.h) { i, im -> val o = keep[i] ?: return@decode; val (y, u, v) = im.planes; val yb = y.buffer; val ub = u.buffer; val vb = v.buffer; val out = pix[o]; val cr = im.cropRect
            for (r in 0 until h) { val sy = cr.top + minOf(c.h - 1, ((r + .5f) / k).toInt()); val sy2 = minOf(c.h - 1, sy + (if (k < .7f) 1 else 0)); for (q in 0 until w) { val sx = cr.left + minOf(c.w - 1, ((q + .5f) / k).toInt()); val sx2 = minOf(c.w - 1, sx + (if (k < .7f) 1 else 0))
                val yy = ((yb[sy * y.rowStride + sx * y.pixelStride].toInt() and 255) + (yb[sy2 * y.rowStride + sx2 * y.pixelStride].toInt() and 255)) / 2 - 16; val uu = (ub[sy / 2 * u.rowStride + sx / 2 * u.pixelStride].toInt() and 255) - 128; val vv = (vb[sy / 2 * v.rowStride + sx / 2 * v.pixelStride].toInt() and 255) - 128
                val a = 1192 * maxOf(0, yy); val rr = ((a + 1634 * vv) shr 10).coerceIn(0, 255); val gg = ((a - 833 * vv - 400 * uu) shr 10).coerceIn(0, 255); val bb = ((a + 2066 * uu) shr 10).coerceIn(0, 255); out[r * w + q] = (255 shl 24) or (rr shl 16) or (gg shl 8) or bb } } }
        if (c.alpha.isNotEmpty()) { val full = c.alpha.indices.filter { c.alpha[it].isNotEmpty() }; decode(full.map { c.alpha[it] }, c.w, c.h) { j, im -> val o = keep[full.getOrElse(j) { -1 }] ?: return@decode; val y = im.planes[0]; val yb = y.buffer; val out = pix[o]; val cr = im.cropRect
            for (r in 0 until h) { val sy = cr.top + minOf(c.h - 1, ((r + .5f) / k).toInt()); for (q in 0 until w) { val sx = cr.left + minOf(c.w - 1, ((q + .5f) / k).toInt()); val al = (((yb[sy * y.rowStride + sx * y.pixelStride].toInt() and 255) - 16) * 298 shr 8).coerceIn(0, 255); val p = out[r * w + q]; out[r * w + q] = (al shl 24) or (p and 0xFFFFFF) } } } }
        return pix.map { Bitmap.createBitmap(it, w, h, Bitmap.Config.ARGB_8888) } to (if (keep.size > 1) ((c.ms.last() - c.ms.first()).toFloat() / (keep.size - 1)).toInt().coerceAtLeast(16) else 1000) }
}
