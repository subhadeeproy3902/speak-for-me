package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import io.github.subhadeeproy3902.speakforme.core.Lang
import kotlin.math.sin

@Composable fun Txt(text: String, style: TextStyle = Type.body, color: Color = Look.colors.ink, modifier: Modifier = Modifier, lang: Lang = Lang.En, align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE) =
    BasicText(text, modifier, style.forLang(lang, Look.faces).copy(color = color, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)
@Composable fun Txt(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier, lang: Lang = Lang.En) = BasicText(text, modifier, style.forLang(lang, Look.faces).copy(color = color))

@Composable fun Glyph(icon: ImageVector, color: Color = Look.colors.ink, size: Dp = 22.dp, modifier: Modifier = Modifier) =
    Box(modifier.size(size).paint(rememberVectorPainter(icon), colorFilter = ColorFilter.tint(color)))

/** Tappable, with a soft press instead of a ripple. */
@Composable fun Modifier.tap(label: String? = null, scale: Float = .97f, enabled: Boolean = true, does: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) scale else 1f, spring(stiffness = 900f, dampingRatio = .75f))
    return graphicsLayer { scaleX = s; scaleY = s; alpha = if (pressed) .85f else 1f }
        .clickable(source, null, enabled, label, Role.Button, onClick = does)
}

@Composable fun IconBtn(icon: ImageVector, label: String, color: Color = Look.colors.ink, back: Color = Color.Transparent, size: Dp = 48.dp, glyph: Dp = 22.dp, does: () -> Unit) =
    Box(Modifier.size(size).semantics { contentDescription = label }.tap(scale = .9f, does = does).clip(RoundedCornerShape(16.dp)).background(back), Alignment.Center) { Glyph(icon, color, glyph) }

@Composable fun Btn(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, main: Boolean = true, small: Boolean = false, enabled: Boolean = true, does: () -> Unit) {
    val c = Look.colors
    val fg = if (!enabled) c.soft else if (main) c.onYou else c.ink
    Row(modifier.heightIn(min = if (small) 44.dp else 54.dp).tap(enabled = enabled, does = does).clip(RoundedCornerShape(if (small) 14.dp else 18.dp)).background(if (!enabled) c.press else if (main) c.you else c.press).padding(horizontal = if (small) 16.dp else 22.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterVertically) {
        if (icon != null) { Glyph(icon, fg, if (small) 18.dp else 20.dp); Spacer(Modifier.width(9.dp)) }
        Txt(text, if (small) Type.label else Type.label.copy(fontSize = Type.body.fontSize), fg, align = TextAlign.Center)
    }
}

@Composable fun Chip(text: String, on: Boolean = false, lang: Lang = Lang.En, does: () -> Unit) {
    val c = Look.colors
    Box(Modifier.height(42.dp).tap(does = does).clip(CircleShape).background(if (on) c.ink else c.card).border(1.dp, if (on) c.ink else c.line, CircleShape).padding(horizontal = 16.dp), Alignment.Center) { Txt(text, Type.label, if (on) c.page else c.ink, lang = lang, lines = 1) }
}

@Composable fun Card(modifier: Modifier = Modifier, back: Color = Look.colors.card, pad: PaddingValues = PaddingValues(0.dp), shape: Shape = RoundedCornerShape(22.dp), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.clip(shape).background(back).padding(pad), content = content)

@Composable fun Line() = Box(Modifier.fillMaxWidth().padding(start = 18.dp).height(1.dp).background(Look.colors.line))

/** One line in a list of settings. */
@Composable fun Item(title: String, text: String? = null, icon: ImageVector? = null, lang: Lang = Lang.En, does: (() -> Unit)? = null, end: @Composable RowScope.() -> Unit = {}) {
    val c = Look.colors
    Row(Modifier.fillMaxWidth().then(if (does != null) Modifier.tap(scale = .985f, does = does) else Modifier).defaultMinSize(minHeight = 62.dp).padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Glyph(icon, c.ink, 22.dp); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) { Txt(title, Type.label.copy(fontSize = Type.body.fontSize), lang = lang); if (text != null) { Spacer(Modifier.height(1.dp)); Txt(text, Type.small, c.soft) } }
        Spacer(Modifier.width(12.dp)); end()
    }
}

@Composable fun Switch(on: Boolean) {
    val c = Look.colors
    val x by animateFloatAsState(if (on) 1f else 0f, spring(stiffness = 700f, dampingRatio = .8f))
    val back by animateColorAsState(if (on) c.you else c.line)
    Box(Modifier.size(52.dp, 32.dp).clip(CircleShape).background(back)) { Box(Modifier.offset { IntOffset((4.dp + 20.dp * x).roundToPx(), 4.dp.roundToPx()) }.size(24.dp).clip(CircleShape).background(if (on) Color(0xFF252525) else if (c.dark) c.soft else Color.White)) }
}
@Composable fun Radio(on: Boolean) {
    val c = Look.colors
    Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) c.you else Color.Transparent).border(if (on) 0.dp else 2.dp, if (on) c.you else c.line, CircleShape), Alignment.Center) { if (on) Glyph(Icons.check, c.onYou, 16.dp) }
}
@Composable fun Next() = Glyph(Icons.next, Look.colors.soft, 20.dp)

/** Labels that sit in a tight row do not grow without end with the phone's text size. */
@Composable fun TextStyle.tight(max: Float = 1.12f): TextStyle { val f = LocalDensity.current.fontScale; return if (f <= max) this else copy(fontSize = fontSize * (max / f), lineHeight = lineHeight * (max / f)) }

/** The biggest letters that still fit, without ever splitting a word. */
@Composable fun Fit(text: String, color: Color, lang: Lang, max: Int, modifier: Modifier = Modifier, min: Int = 20) = BoxWithConstraints(modifier, Alignment.Center) {
    val ruler = rememberTextMeasurer(); val faces = Look.faces; val w = constraints.maxWidth; val h = constraints.maxHeight
    fun style(s: Int) = TextStyle(fontSize = s.sp, lineHeight = (s * 1.22f).sp, fontWeight = FontWeight(600)).forLang(lang, faces)
    val size = remember(text, lang, w, h, max) {
        val words = text.split(' ', '\n').filter { it.isNotEmpty() }.sortedByDescending { it.length }.take(4)
        (max downTo min step 2).firstOrNull { s -> words.all { ruler.measure(it, style(s), softWrap = false).size.width <= w } && ruler.measure(text, style(s), constraints = Constraints(maxWidth = w)).size.height <= h }
    }
    if (size != null) Txt(text, style(size), color, lang = lang, align = TextAlign.Center)
    else Box(Modifier.verticalScroll(rememberScrollState())) { Txt(text, style(min), color, lang = lang, align = TextAlign.Center) }
}

/** Four small bars that move with the sound. */
@Composable fun Bars(level: () -> Float, color: Color, modifier: Modifier = Modifier.size(22.dp, 16.dp), calm: Boolean = false) {
    var time by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withInfiniteAnimationFrameMillis { time = it } }
    Canvas(modifier) {
        val n = 4; val w = size.width / (n * 2 - 1); val l = if (calm) .12f else level().coerceIn(0f, 1f)
        for (i in 0 until n) {
            val wave = .5f + .5f * sin(time / 130f + i * 1.7f)
            val h = size.height * (.22f + .78f * (l * 1.6f).coerceAtMost(1f) * wave).coerceIn(.2f, 1f)
            drawRoundRect(color, Offset(i * 2 * w, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** A plain page with a title and a way back. Lists run on to the edge of the screen, so they add the space for the phone's own bar themselves. */
@Composable fun Page(title: String, nav: Nav, insets: PaddingValues, end: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val way = LocalLayoutDirection.current; val sides = PaddingValues(insets.calculateStartPadding(way), insets.calculateTopPadding(), insets.calculateEndPadding(way), 0.dp)
    Column(Modifier.fillMaxSize().background(Look.colors.page).padding(sides).consumeWindowInsets(sides)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.back, "Back") { nav.back() }
            Spacer(Modifier.width(4.dp)); Txt(title, Type.head, modifier = Modifier.weight(1f)); end()
        }
        content()
    }
}
@Composable fun Head(text: String) = Txt(text, Type.label, Look.colors.soft, Modifier.padding(start = 18.dp, top = 22.dp, bottom = 8.dp))
