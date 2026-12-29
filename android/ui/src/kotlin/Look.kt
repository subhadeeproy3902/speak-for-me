package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.subhadeeproy3902.speakforme.core.Lang

/** White is them, yellow is you. Everything else stays quiet. */
@Immutable data class Colors(
    val page: Color, val card: Color, val ink: Color, val soft: Color, val line: Color, val press: Color,
    val you: Color = Color(0xFFFFE500), val onYou: Color = Color(0xFF252525), val onYouSoft: Color = Color(0xFF5E5400), val dark: Boolean = false,
)
val Light = Colors(page = Color(0xFFF5F5F7), card = Color.White, ink = Color(0xFF252525), soft = Color(0xFF63636B), line = Color(0xFFE3E3E8), press = Color(0xFFECECF0))
val Dark = Colors(page = Color(0xFF181818), card = Color(0xFF272727), ink = Color(0xFFF5F5F7), soft = Color(0xFFB4B4BC), line = Color(0xFF3A3A3C), press = Color(0xFF343436), dark = true)

/** The letters: Onest for the app, Anek for each Indian script, so all of them share one weight and feel. */
@Immutable class Faces(val text: FontFamily, val ml: FontFamily, val hi: FontFamily, val bn: FontFamily) {
    fun of(l: Lang) = when (l) { Lang.Ml -> ml; Lang.Hi -> hi; Lang.Bn -> bn; Lang.En -> text }
}
val LocalFaces = staticCompositionLocalOf<Faces> { error("no fonts") }
val LocalColors = staticCompositionLocalOf { Light }

object Look {
    val colors @Composable get() = LocalColors.current
    val faces @Composable get() = LocalFaces.current
}

@Composable fun Look(dark: Boolean, faces: Faces, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalColors provides if (dark) Dark else Light, LocalFaces provides faces, content = content)

object Type {
    private fun s(size: Double, line: Double, weight: Int, track: Double = 0.0) = TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), letterSpacing = track.em)
    val title = s(28.0, 34.0, 700, -.02)
    val head = s(20.0, 26.0, 600, -.01)
    val body = s(17.0, 25.0, 450)
    val label = s(15.5, 21.0, 550)
    val small = s(14.0, 20.0, 450)
    val tiny = s(12.5, 16.0, 550)
    /** A translation: the newest one is the biggest thing on the screen. Long ones get smaller so they still fit. */
    fun said(newest: Boolean, length: Int) = when { !newest -> s(19.0, 27.0, 500, -.005); length <= 70 -> s(29.0, 36.0, 600, -.015); length <= 150 -> s(25.0, 32.0, 600, -.01); else -> s(21.0, 29.0, 550) }.copy(lineBreak = LineBreak.Heading)
    fun big(length: Int) = when { length <= 22 -> s(60.0, 76.0, 600); length <= 45 -> s(48.0, 62.0, 600); length <= 90 -> s(38.0, 50.0, 600); else -> s(29.0, 40.0, 550) }
}
/** Indian scripts are taller than Latin and need more air between lines. */
fun TextStyle.forLang(l: Lang, faces: Faces) = copy(fontFamily = faces.of(l), lineHeight = if (l == Lang.En) lineHeight else (fontSize.value * if (l == Lang.Ml) 1.42f else 1.38f).sp, letterSpacing = if (l == Lang.En) letterSpacing else 0.em, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
