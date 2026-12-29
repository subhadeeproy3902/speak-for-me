package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Line icons from Lucide (lucide.dev, ISC licence), kept as plain path data. */
object Icons {
    private fun of(vararg d: String, fill: Boolean = false, width: Float = 2f): ImageVector = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        for (p in d) addPath(PathParser().parsePathString(p).toNodes(), fill = if (fill) SolidColor(Color.Black) else null, stroke = if (fill) null else SolidColor(Color.Black), strokeLineWidth = width, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
    private fun circle(x: Double, y: Double, r: Double) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"
    private fun box(x: Int, y: Int, w: Int, h: Int, r: Int) = "M${x + r} ${y}h${w - 2 * r}a$r $r 0 0 1 $r ${r}v${h - 2 * r}a$r $r 0 0 1 -$r ${r}h-${w - 2 * r}a$r $r 0 0 1 -$r -${r}v-${h - 2 * r}a$r $r 0 0 1 $r -${r}z"

    val mic by lazy { of("M12 19v3", "M19 10v2a7 7 0 0 1-14 0v-2", box(9, 2, 6, 13, 3)) }
    val keyboard by lazy { of(box(2, 4, 20, 16, 2), "M10 8h.01", "M14 8h.01", "M18 8h.01", "M6 8h.01", "M8 12h.01", "M12 12h.01", "M16 12h.01", "M7 16h10") }
    val camera by lazy { of("M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.500-3z", circle(12.0, 13.0, 3.0)) }
    val phrases by lazy { of("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z", "M13 8H7", "M17 12H7") }
    val people by lazy { of("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", circle(9.0, 7.0, 4.0), "M22 21v-2a4 4 0 0 0-3-3.870", "M16 3.130a4 4 0 0 1 0 7.750") }
    val settings by lazy { of("M21 4h-7", "M10 4H3", "M21 12h-9", "M8 12H3", "M21 20h-5", "M12 20H3", "M14 2v4", "M8 10v4", "M16 18v4") }
    val history by lazy { of("M3 12a9 9 0 1 0 9-9 9.750 9.750 0 0 0-6.740 2.740L3 8", "M3 3v5h5", "M12 7v5l4 2") }
    val speaker by lazy { of("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.400 1.400 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.400 1.400 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z", "M16 9a5 5 0 0 1 0 6", "M19.364 18.364a9 9 0 0 0 0-12.728") }
    val silent by lazy { of("M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.400 1.400 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.400 1.400 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z", "M22 9l-6 6", "M16 9l6 6") }
    val ear by lazy { of("M6 8.500a6.500 6.500 0 1 1 13 0c0 6-6 6-6 10a3.500 3.500 0 1 1-7 0", "M15 8.500a2.500 2.500 0 0 0-5 0v1a2 2 0 1 1 0 4") }
    val copy by lazy { of(box(8, 8, 14, 14, 2), "M4 16c-1.100 0-2-.900-2-2V4c0-1.100.900-2 2-2h10c1.100 0 2 .900 2 2") }
    val close by lazy { of("M18 6 6 18", "M6 6l12 12") }
    val check by lazy { of("M20 6 9 17l-5-5", width = 2.4f) }
    val down by lazy { of("M6 9l6 6 6-6") }
    val next by lazy { of("M9 18l6-6-6-6") }
    val back by lazy { of("M12 19l-7-7 7-7", "M19 12H5") }
    val stop by lazy { of(box(6, 6, 12, 12, 3), fill = true) }
    val pause by lazy { of(box(6, 4, 4, 16, 1), box(14, 4, 4, 16, 1), fill = true) }
    val again by lazy { of("M3 12a9 9 0 1 0 9-9 9.750 9.750 0 0 0-6.740 2.740L3 8", "M3 3v5h5") }
    val flip by lazy { of("M21 16l-4 4-4-4", "M17 20V4", "M3 8l4-4 4 4", "M7 4v16") }
    val swap by lazy { of("M8 3 4 7l4 4", "M4 7h16", "M16 21l4-4-4-4", "M20 17H4") }
    val large by lazy { of("M15 3h6v6", "M9 21H3v-6", "M21 3l-7 7", "M3 21l7-7") }
    val download by lazy { of("M12 15V3", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M7 10l5 5 5-5") }
    val key by lazy { of("M15.500 7.500l2.300 2.300a1 1 0 0 0 1.400 0l2.100-2.100a1 1 0 0 0 0-1.400L19 4", "M21 2l-9.600 9.600", circle(7.5, 15.5, 5.5)) }
    val offline by lazy { of("M12 20h.01", "M8.500 16.429a5 5 0 0 1 7 0", "M5 12.859a10 10 0 0 1 5.170-2.690", "M19 12.859a10 10 0 0 0-2.007-1.523", "M2 8.820a15 15 0 0 1 4.177-2.643", "M22 8.820a15 15 0 0 0-11.288-3.764", "M2 2l20 20") }
    val trash by lazy { of("M3 6h18", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2", "M10 11v6", "M14 11v6") }
    val search by lazy { of("M21 21l-4.340-4.340", circle(11.0, 11.0, 8.0)) }
    val warn by lazy { of("M21.730 18l-8-14a2 2 0 0 0-3.480 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.730-3", "M12 9v4", "M12 17h.01") }
    val save by lazy { of("M19 21l-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z") }
    val saved by lazy { of("M19 21l-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z", fill = true) }
    val image by lazy { of(box(3, 3, 18, 18, 2), circle(9.0, 9.0, 2.0), "M21 15l-3.086-3.086a2 2 0 0 0-2.828 0L6 21") }
}
