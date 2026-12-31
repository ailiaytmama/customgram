package app.customgram.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun ic(vararg d: String, fill: Boolean = false) = ImageVector.Builder("i", 24.dp, 24.dp, 24f, 24f).apply {
    d.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, fill = if (fill) SolidColor(Color.Black) else null) }
}.build()

object Ic {
    val Chat = ic("M4 5h16v11H11l-5 4v-4H4z")
    val People = ic("M9 11a3.500 3.500 0 1 0 0-7 3.500 3.500 0 0 0 0 7z", "M2.500 20c0-4 3-6.500 6.500-6.500s6.500 2.500 6.500 6.500", "M16 4.500a3.500 3.500 0 0 1 0 6.300M18 14c2.200.8 3.500 3 3.500 6")
    val Search = ic("M10.500 17a6.500 6.500 0 1 0 0-13 6.500 6.500 0 0 0 0 13z", "M15.500 15.500L21 21")
    val Tune = ic("M4 8h9M17 8h3M4 16h3M11 16h9", "M15 10a2 2 0 1 0 0-4 2 2 0 0 0 0 4z", "M9 18a2 2 0 1 0 0-4 2 2 0 0 0 0 4z")
    val Back = ic("M15 4L7 12l8 8")
    val Clip = ic("M20 11l-8.500 8.500a5 5 0 0 1-7-7L13 4a3.300 3.300 0 0 1 4.700 4.700L9.500 17a1.700 1.700 0 0 1-2.400-2.400L14.500 7")
    val Mic = ic("M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3z", "M5 11a7 7 0 0 0 14 0M12 18v3")
    val Pen = ic("M4 20l1-5L16 4l4 4L9 19z")
    val Send = ic("M12 20V5M5.500 11L12 4.500 18.500 11")
    val Play = ic("M8 5l11 7-11 7z", fill = true)
    val Pause = ic("M8 5v14M16 5v14")
    val Plus = ic("M12 5v14M5 12h14")
    val Close = ic("M6 6l12 12M18 6L6 18")
    val One = ic("M5 12.500l4.500 4.500L19 7")
    val Two = ic("M3 12.500l4 4 7-9M12 16l.6.6L21 7.500")
    val Clock = ic("M12 20.500a8.500 8.500 0 1 0 0-17 8.500 8.500 0 0 0 0 17z", "M12 7.500V12l3 2")
    val Alert = ic("M12 4L2.500 20h19zM12 10v4.500M12 17v.3")
    val Bell = ic("M6 16V11a6 6 0 0 1 12 0v5l1.500 2h-15zM10 20.500h4")
    val Mute = ic("M6 16V11a6 6 0 0 1 9-5.200M18 10v6l1.500 2h-13M10 20.500h4M4 4l16 16")
    val Pin = ic("M9 4h6l-1 6 3 3H7l3-3zM12 13v7")
    val Down = ic("M5 9l7 7 7-7")
    val Reply = ic("M10 6L4 12l6 6M4 12h9c4 0 7 2 7 6")
    val Copy = ic("M8 8h11v12H8zM5 16V4h11")
    val Trash = ic("M5 7h14M9 7V4h6v3M7 7l1 13h8l1-13")
    val File = ic("M6 3h8l4 4v14H6zM14 3v4h4")
    val Image = ic("M4 5h16v14H4zM4 16l5-5 4 4 2-2 5 4")
    val Link = ic("M10 14a4 4 0 0 0 6 0l3-3a4 4 0 0 0-6-6l-1 1M14 10a4 4 0 0 0-6 0l-3 3a4 4 0 0 0 6 6l1-1")
}
