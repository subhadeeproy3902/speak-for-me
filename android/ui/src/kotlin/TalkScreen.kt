package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Manglish
import io.github.subhadeeproy3902.speakforme.core.Money
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Phrases
import io.github.subhadeeproy3902.speakforme.core.TalkState
import io.github.subhadeeproy3902.speakforme.core.Voice
import io.github.subhadeeproy3902.speakforme.core.Who

@Composable fun TalkScreen(ui: Ui, level: () -> Float, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val t = ui.talk
    Column(Modifier.fillMaxSize().background(c.page).padding(top = insets.calculateTopPadding())) {
        TopBar(ui, nav, does)
        Box(Modifier.weight(1f).fillMaxWidth()) { if (t.lines.isEmpty()) Welcome(ui, nav) else Bubbles(ui, level, nav, does) }
        Notice(ui, nav, does)
        if (t.phase != Phase.Off || t.lines.isNotEmpty()) Quick(ui, does)
        MicBar(ui, level, nav, does, insets.calculateBottomPadding())
    }
}

/** Who speaks what. Yellow is your side. */
@Composable private fun TopBar(ui: Ui, nav: Nav, does: Does) {
    val c = Look.colors; var pick by remember { mutableStateOf<Who?>(null) }; val only = ui.talk.only; val turned = only == Who.Me; val both = ui.prefs.both
    val angle by animateFloatAsState(if (turned) 180f else 0f, spring(stiffness = 500f, dampingRatio = .8f))
    /** The longest name gets a little more of the bar. */
    fun room(who: Who) = if (both.of(who) == Lang.Ml) 1.2f else 1f
    val side = @Composable { who: Who, m: Modifier ->
        val me = who == Who.Me; val l = both.of(who); val ink = if (me) c.onYou else c.ink
        Box(m) {
            Row(Modifier.fillMaxWidth().height(42.dp).semantics { contentDescription = if (me) "Your language: ${l.english}" else "Their language: ${l.english}" }.tap("Choose") { pick = who }.clip(RoundedCornerShape(13.dp)).background(if (me) c.you else Color.Transparent), Arrangement.Center, Alignment.CenterVertically) {
                Txt(if (me) l.own else l.english, Type.label.tight(1f), ink, Modifier.weight(1f, fill = false), if (me) l else Lang.En, lines = 1); Spacer(Modifier.width(3.dp)); Glyph(Icons.down, ink, 15.dp)
            }
            if (pick == who) Languages(who, both, (who == Who.Me) != turned, { pick = null }) { l -> pick = null; does.prefs { p -> p.with(if (me) p.both.mine(l) else p.both.theirs(l)) } }
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(17.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(17.dp)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                // On the left whoever speaks, on the right whoever listens.
                side(if (turned) Who.Me else Who.Them, Modifier.weight(room(if (turned) Who.Me else Who.Them)))
                val swap = if (turned) "Swap back: listen to both" else "Swap: I am speaking"
                Box(Modifier.padding(horizontal = 1.dp).width(42.dp).height(42.dp).semantics { contentDescription = swap }.tap(swap) { does.side(if (turned) null else Who.Me) }.clip(RoundedCornerShape(13.dp)).background(if (only != null) c.press else Color.Transparent), Alignment.Center) { Glyph(Icons.swap, c.ink, 20.dp, Modifier.graphicsLayer { rotationZ = angle }) }
                side(if (turned) Who.Them else Who.Me, Modifier.weight(room(if (turned) Who.Them else Who.Me)))
            }
            IconBtn(Icons.people, "Face to face") { nav.go(Place.Face) }
            IconBtn(Icons.settings, "Settings") { nav.go(Place.Settings) }
        }
    }
}
/** The list that drops down under one side. Taking the language of the other side swaps the two. */
@Composable private fun Languages(who: Who, both: Both, right: Boolean, close: () -> Unit, take: (Lang) -> Unit) {
    val c = Look.colors; val drop = with(LocalDensity.current) { 52.dp.roundToPx() }
    Popup(if (right) Alignment.TopEnd else Alignment.TopStart, IntOffset(0, drop), close, PopupProperties(focusable = true)) {
        Column(Modifier.width(236.dp).clip(RoundedCornerShape(20.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(20.dp)).padding(6.dp)) {
            Txt(if (who == Who.Me) "You speak" else "They speak", Type.tiny, c.soft, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 6.dp))
            for (l in Lang.entries) { val on = l == both.of(who)
                Row(Modifier.fillMaxWidth().tap("Choose ${l.english}", .985f) { take(l) }.clip(RoundedCornerShape(14.dp)).background(if (on) c.you else Color.Transparent).heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ink = if (on) c.onYou else c.ink; val soft = if (on) c.onYouSoft else c.soft
                    Column(Modifier.weight(1f)) { Txt(l.english, Type.label.copy(fontSize = Type.body.fontSize), ink, lines = 1); if (l != Lang.En) Txt(l.own, Type.small, soft, lang = l, lines = 1) }
                    if (on) Glyph(Icons.check, ink, 19.dp) else if (l in both) { Glyph(Icons.swap, soft, 16.dp); Spacer(Modifier.width(5.dp)); Txt("Swap", Type.tiny, soft) }
                }
            }
        }
    }
}

@Composable private fun Welcome(ui: Ui, nav: Nav) {
    val c = Look.colors; val on = ui.talk.phase != Phase.Off; val mine = ui.prefs.read.english; val theirs = ui.prefs.theirs.english
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.Center) {
        Txt(if (on) "Listening. Just talk." else "Talk with anyone in $theirs", Type.title)
        Spacer(Modifier.height(20.dp))
        How(if (ui.prefs.aloud) Icons.ear else Icons.phrases, c.card, "They speak $theirs", if (ui.prefs.aloud) "The phone tells you in $mine." else "You read it here in $mine.")
        Spacer(Modifier.height(14.dp))
        How(Icons.speaker, c.you, "You speak $mine", if (ui.prefs.auto) "The phone says it in $theirs when you stop." else "Hold the microphone. The phone says it in $theirs when you let go.")
        Spacer(Modifier.height(14.dp))
        if (on) How(Icons.mic, c.card, "Noisy place?", "Hold the yellow button while you speak. Let go, and the phone says it at once.")
        else Box(Modifier.tap("Open face to face") { nav.go(Place.Face) }) { How(Icons.people, c.card, "Sitting across from each other?", "Open Face to face. Each of you gets half the screen.") }
    }
}
@Composable private fun How(icon: ImageVector, back: Color, title: String, text: String) {
    val c = Look.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(back), Alignment.Center) { Glyph(icon, if (back == c.you) c.onYou else c.ink, 22.dp) }
        Spacer(Modifier.width(16.dp)); Column { Txt(title, Type.label.copy(fontSize = Type.body.fontSize)); Txt(text, Type.small, c.soft) }
    }
}

@Composable private fun Bubbles(ui: Ui, level: () -> Float, nav: Nav, does: Does) {
    val lines = ui.talk.lines; val last = lines.last(); val list = rememberLazyListState(); var open by remember { mutableStateOf<Long?>(null) }
    // The newest line stays in view. When it is taller than the screen, its first words win.
    LaunchedEffect(last.id) { open = null; list.animateScrollToItem(lines.lastIndex) }
    LaunchedEffect(last) { if (list.layoutInfo.visibleItemsInfo.any { it.key == last.id }) list.scrollToItem(lines.lastIndex) }
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
        items(lines, key = { it.id }) { l ->
            val newest = l.id == last.id
            Bubble(l, newest, newest || open == l.id, ui, level, nav, does, Modifier.animateItem()) { open = if (open == l.id) null else l.id }
        }
    }
}

@Composable private fun Bubble(l: Line, newest: Boolean, open: Boolean, ui: Ui, level: () -> Float, nav: Nav, does: Does, modifier: Modifier, tap: () -> Unit) {
    val c = Look.colors; val mine = ui.prefs.read; val theirs = ui.prefs.theirs
    if (l.who == Who.Them) Row(modifier.fillMaxWidth().padding(end = 26.dp)) {
        Column(Modifier.tap(scale = .99f, does = tap).clip(RoundedCornerShape(24.dp, 24.dp, 24.dp, 7.dp)).background(c.card).padding(horizontal = 18.dp, vertical = 14.dp)) {
            val text = l.said.ifBlank { if (l.lang != null && l.lang != theirs) l.heard else "" }
            if (text.isNotBlank()) Txt(text, Type.said(newest, text.length), c.ink, lang = Lang.ofScript(text) ?: mine)
            if (l.live && newest) Bars(level, c.soft, Modifier.padding(top = if (text.isBlank()) 6.dp else 12.dp, bottom = 4.dp).size(24.dp, 15.dp))
            val prices = if (newest) Money.find(text).distinctBy { it.rupees } else emptyList()
            if (prices.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (p in prices) Box(Modifier.clip(RoundedCornerShape(12.dp)).background(c.you).padding(horizontal = 14.dp, vertical = 3.dp)) { Txt(p.rupees, Type.big(30).copy(fontSize = Type.title.fontSize * if (prices.size > 1) 1f else 1.25f), c.onYou, lang = Lang.Ml) } }
            if (l.heard.isNotBlank() && l.heard != text && (ui.prefs.original || ui.prefs.manglish) && (newest || open)) Original(l.heard, ui, c.soft, Modifier.padding(top = 8.dp))
            if (open && l.voice == Voice.Speaking) Row(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Bars(level, c.ink); Spacer(Modifier.width(10.dp)); Txt("Telling you in ${mine.english}", Type.label, c.ink) }
            else if (open && !l.live) FlowRow(Modifier.padding(top = 6.dp).offsetStart(), Arrangement.spacedBy(2.dp)) { if (l.said.isNotBlank()) Small(Icons.speaker, "Say again", c.soft) { does.say(l) }; Small(Icons.people, "Their voice", c.soft) { does.hear(l) }; IconBtn(Icons.copy, "Copy", c.soft, size = 44.dp, glyph = 18.dp) { does.copy(text) } }
        }
    } else Row(modifier.fillMaxWidth().padding(start = 26.dp), Arrangement.End) {
        Column(Modifier.tap(scale = .99f, does = tap).clip(RoundedCornerShape(24.dp, 24.dp, 7.dp, 24.dp)).background(c.you).padding(horizontal = 18.dp, vertical = 14.dp)) {
            if (l.heard.isNotBlank()) Txt(l.heard, if (newest) Type.body.copy(fontSize = Type.said(false, 0).fontSize) else Type.body, c.onYou, lang = Lang.ofScript(l.heard) ?: mine)
            if (l.said.isNotBlank()) {
                val into = Lang.ofScript(l.said) ?: theirs; Txt(l.said, if (newest) Type.said(true, l.said.length + 60) else Type.body, c.onYou, Modifier.padding(top = 6.dp), into)
                if (ui.prefs.manglish && open && into == Lang.Ml) Txt(Manglish.of(l.said), Type.small, c.onYouSoft, Modifier.padding(top = 2.dp))
            }
            if (open && l.means != null) Txt("They hear: ${l.means}", Type.small, c.onYouSoft, Modifier.padding(top = 6.dp))
            if (!l.sure && l.said.isNotBlank() && !l.live && (newest || open)) Txt("I'm not sure this is right.", Type.label, c.onYou, Modifier.padding(top = 10.dp))
            if (open) when (l.voice) {
                Voice.Speaking -> Row(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Bars(level, c.onYou); Spacer(Modifier.width(10.dp)); Txt("Saying it in ${(Lang.ofScript(l.said) ?: theirs).english}", Type.label, c.onYou) }
                else -> if (l.said.isNotBlank()) Row(Modifier.padding(top = 6.dp).offsetStart(), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { Small(Icons.speaker, "Say again", c.onYou) { does.say(l) }; Small(Icons.large, "Show", c.onYou) { nav.show(l.said, l.heard) } }
                else Bars(level, c.onYou, Modifier.padding(top = 10.dp).size(26.dp, 16.dp))
            }
        }
    }
}
private fun Modifier.offsetStart() = this.graphicsLayer { translationX = -10.dp.toPx() }
@Composable private fun Small(icon: ImageVector, text: String, color: Color, does: () -> Unit) =
    Row(Modifier.height(44.dp).tap(does = does).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(icon, color, 18.dp); Spacer(Modifier.width(7.dp)); Txt(text, Type.label, color) }

@Composable fun Original(heard: String, ui: Ui, color: Color, modifier: Modifier = Modifier) = Column(modifier) {
    val l = Lang.ofScript(heard) ?: ui.prefs.theirs
    if (ui.prefs.original) Txt(heard, Type.body, color, lang = l)
    if (ui.prefs.manglish && l == Lang.Ml) Txt(Manglish.of(heard), Type.small, color)
}

/** Something is wrong, said plainly, with what to do about it. */
@Composable private fun Notice(ui: Ui, nav: Nav, does: Does) {
    val c = Look.colors; val t = ui.talk
    data class N(val icon: ImageVector, val text: String, val button: String? = null, val does: () -> Unit = {})
    val n = when {
        !ui.phone.mic -> N(Icons.mic, "The app needs the microphone to hear.", "Allow") { does.fix(Need.Mic) }
        ui.loading != null -> N(Icons.download, when { ui.needs.any { it.wait == Wait.Wifi } -> "The translator waits for Wi-Fi."; ui.needs.any { it.wait == Wait.Net } -> "The translator waits for the internet."; else -> "The translator is loading, ${(ui.loading!! * 100).toInt()}%." } + if (ui.typesAlone) " Typing already works." else " The phrases already work.", "See") { nav.go(Place.Offline) }
        !ui.knows -> N(Icons.download, "One step left: the translator has to come onto this phone.", "Get it") { nav.hello(3) }
        ui.phone.broken -> N(Icons.warn, "The translator could not start. Close other apps, then try again.", "Try again") { does.again() }
        ui.phone.waking -> N(Icons.mic, "Getting the translator ready, a few seconds. You can already talk.")
        ui.phone.call && t.phase == Phase.Off -> N(Icons.mic, "You are on a call. It listens again when the call ends.")
        ui.phone.blocked && t.phase != Phase.Off -> N(Icons.mic, "Another app is using the microphone.")
        ui.phone.mute && t.phase != Phase.Off -> N(Icons.speaker, "The sound is low. They may not hear the phone.", "Turn up") { does.turnUp() }
        !ui.phone.voice && t.phase != Phase.Off && t.lines.lastOrNull()?.let { it.who == Who.Me && it.said.isNotBlank() } == true -> N(Icons.speaker, "This phone has no ${ui.prefs.theirs.english} voice. Show them the screen, or get the voice.", "Get it") { does.fix(Need.Voice) }
        t.drowned && t.phase != Phase.Off -> N(Icons.warn, "It is loud here. Hold the phone close to whoever is speaking.")
        t.missed -> N(Icons.mic, "I didn't catch that. Please say it once more.")
        t.only != null -> N(Icons.swap, if (t.only == Who.Me) "Only you are speaking now, in ${ui.prefs.read.english}." else "Only they are speaking now, in ${ui.prefs.theirs.english}.", "Both") { does.side(null) }
        else -> return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(c.card).border(1.dp, c.line, RoundedCornerShape(18.dp)).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(n.icon, c.ink, 20.dp); Txt(n.text, Type.small.copy(fontSize = Type.label.fontSize), modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 5.dp))
        if (n.button != null) Btn(n.button, small = true, does = n.does)
    }
}

/** The answers people need most, one tap away. */
@Composable private fun Quick(ui: Ui, does: Does) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { for (p in Phrases.quick) Chip(p.text(ui.prefs.read), lang = ui.prefs.read) { does.reply(p) } }

@Composable private fun MicBar(ui: Ui, level: () -> Float, nav: Nav, does: Does, bottom: androidx.compose.ui.unit.Dp) {
    val c = Look.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(c.card).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = bottom + 4.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) { Listen(ui, level, does, Modifier.weight(1f).fillMaxHeight()); Hear(ui, does) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Tool(Icons.keyboard, "Type", Modifier.weight(1f)) { nav.go(Place.Type) }
            Tool(Icons.phrases, "Phrases", Modifier.weight(1f)) { nav.go(Place.Phrases) }
            Tool(Icons.history, "History", Modifier.weight(1f)) { nav.go(Place.History) }
        }
    }
}
@Composable private fun Tool(icon: ImageVector, text: String, modifier: Modifier, does: () -> Unit) =
    Column(modifier.height(62.dp).tap(scale = .94f, does = does), Arrangement.Center, Alignment.CenterHorizontally) { Glyph(icon, size = 23.dp); Spacer(Modifier.height(5.dp)); Txt(text, Type.tiny.tight(), align = TextAlign.Center, lines = 1) }

/** Does the phone tell you what they said, or do you only read it? */
@Composable private fun Hear(ui: Ui, does: Does) {
    val c = Look.colors; val on = ui.prefs.aloud
    Column(Modifier.widthIn(min = 82.dp).fillMaxHeight().semantics { contentDescription = "Tell me in ${ui.prefs.read.english}: ${if (on) "on" else "off"}" }.tap(scale = .95f) { does.prefs { it.copy(aloud = !it.aloud) } }
        .clip(RoundedCornerShape(22.dp)).background(if (on) c.press else Color.Transparent).border(1.dp, if (on) Color.Transparent else c.line, RoundedCornerShape(22.dp)).padding(horizontal = 10.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Glyph(if (on) Icons.speaker else Icons.silent, if (on) c.ink else c.soft, 23.dp); Spacer(Modifier.height(5.dp)); Txt(if (on) "Hear it" else "Read only", Type.tiny.tight(), if (on) c.ink else c.soft, lines = 1)
    }
}

/** What is going on right now, in words. */
fun status(t: TalkState, both: Both): String = when (t.phase) {
    Phase.Off -> "Start listening"
    Phase.Speaking -> "Speaking ${(if (t.tellsMe) both.mine else both.theirs).english}"
    Phase.Listening -> if (t.myTurn) "Your turn. Speak now." else when (t.only) { Who.Me -> "Listening to you"; Who.Them -> "Listening to them"; null -> "Listening" }
    Phase.Hearing -> if (t.myTurn) "Your turn. Speak now." else when (t.lines.lastOrNull()?.takeIf { it.live }?.who) { Who.Them -> "They are speaking"; Who.Me -> "You are speaking"; null -> "Hearing a voice" }
}

/** The main button. Tap: listen or pause. Hold: only you are speaking, and letting go sends it off at once. */
@Composable fun Listen(ui: Ui, level: () -> Float, does: Does, modifier: Modifier = Modifier) {
    val c = Look.colors; val t = ui.talk; val on = t.phase != Phase.Off; val talks = t.phase == Phase.Speaking
    val speaking by rememberUpdatedState(talks); val does1 by rememberUpdatedState(does); var down by remember { mutableStateOf(false) }; val buzz = LocalHapticFeedback.current
    val s by animateFloatAsState(if (down) .98f else 1f, spring(stiffness = 700f, dampingRatio = .75f))
    val back by animateColorAsState(if (talks) c.onYou else c.you); val ink = if (talks) Color.White else c.onYou; val now = status(t, ui.prefs.both)
    Row(modifier.fillMaxWidth().heightIn(min = 66.dp).semantics(mergeDescendants = true) { role = Role.Button; contentDescription = if (!on) "Start listening" else if (talks) "Stop speaking" else "$now. Tap to pause"; onClick { if (talks) does.hush() else does.mic(); true } }
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(); down = true; var gone = false
                val up = withTimeoutOrNull(260) { waitForUpOrCancellation().also { if (it == null) gone = true } }
                if (up != null) { if (speaking) does1.hush() else does1.mic() }
                else if (!gone) { buzz.performHapticFeedback(HapticFeedbackType.LongPress); does1.hold(true); do { val e = awaitPointerEvent(); e.changes.forEach { it.consume() } } while (e.changes.any { it.pressed }); does1.hold(false) }
                down = false
            }
        }.graphicsLayer { scaleX = s; scaleY = s }.clip(RoundedCornerShape(22.dp)).background(back).padding(horizontal = 20.dp, vertical = 10.dp), if (on) Arrangement.Start else Arrangement.Center, Alignment.CenterVertically) {
        if (!on) { Glyph(Icons.mic, ink, 23.dp); Spacer(Modifier.width(11.dp)); Txt(now, Type.head.copy(fontSize = Type.body.fontSize * 1.06f), ink) }
        else {
            Box(Modifier.size(30.dp), Alignment.Center) { Bars(level, if (talks) c.you else ink, Modifier.size(28.dp, 20.dp), t.phase == Phase.Listening && !t.myTurn) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Txt(now, Type.label.copy(fontSize = Type.body.fontSize), ink)
                Txt(when { talks -> "Tap to stop"; down -> "Let go when you finish"; ui.prefs.auto -> "Tap to pause. Noisy? Hold and speak."; else -> "Hold while you speak. Tap to pause." }, Type.tiny.copy(fontWeight = Type.small.fontWeight), if (talks) Color(0xFFC6C6CC) else c.onYouSoft)
            }
            Glyph(if (talks) Icons.stop else Icons.pause, if (talks) c.you else ink, 22.dp)
        }
    }
}
