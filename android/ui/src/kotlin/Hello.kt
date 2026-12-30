package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Who

/** The first start, one thing at a time. It can be opened again from the settings, and nothing in it is lost when it is left early. */
const val HELLO_PAGES = 7

/** "1.0 GB" or "340 MB". */
fun size(mb: Int) = if (mb >= 1000) "${mb / 1000}.${mb % 1000 / 100} GB" else "$mb MB"

@Composable fun HelloScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val at = nav.hello.coerceIn(0, HELLO_PAGES - 1)
    fun next() { nav.hello = at + 1 }
    Column(Modifier.fillMaxSize().background(c.page).padding(top = insets.calculateTopPadding())) {
        Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            if (at > 0) IconBtn(Icons.back, "Back") { nav.hello = at - 1 } else Spacer(Modifier.width(8.dp))
            Row(Modifier.weight(1f).padding(start = 8.dp).semantics { contentDescription = "Page ${at + 1} of $HELLO_PAGES" }, Arrangement.spacedBy(5.dp)) {
                for (i in 0 until HELLO_PAGES) { val on by animateFloatAsState(if (i <= at) 1f else 0f, tween(260)); Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(c.line)) { Box(Modifier.fillMaxWidth(on).fillMaxHeight().clip(CircleShape).background(c.ink)) } }
            }
        }
        AnimatedContent(at, Modifier.weight(1f).fillMaxWidth(), { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) }) { page ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 14.dp)) {
                when (page) { 0 -> Welcome(ui); 1 -> Choose(ui, does); 2 -> Hear(ui); 3 -> Load(ui); 4 -> Speak(ui, does); 5 -> Stay(ui, does); else -> Ready(ui) }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = insets.calculateBottomPadding() + 14.dp), Arrangement.spacedBy(8.dp)) {
            val wide = Modifier.fillMaxWidth(); val phone = ui.phone
            when (at) {
                0 -> Btn("Get started", modifier = wide) { next() }
                1 -> Btn("Next", modifier = wide) { next() }
                2 -> if (phone.mic) Btn("Next", modifier = wide) { next() } else { Btn("Allow the microphone", Icons.mic, wide) { does.fix(Need.Mic) }; Btn("Later", modifier = wide, main = false) { next() } }
                3 -> when {
                    ui.knows -> Btn("Next", modifier = wide) { next() }
                    ui.loading != null -> {
                        if (ui.needs.any { it.wait == Wait.Wifi }) Btn("Use mobile data now", Icons.download, wide, main = false) { does.prefs { it.copy(mobile = true) } }
                        Btn("Next, it keeps loading", modifier = wide) { next() }
                    }
                    phone.roomMb < ui.roomNeeded -> Btn("Later", modifier = wide) { next() }
                    phone.net == Net.Mobile && !ui.prefs.mobile -> {
                        Btn("Load it when there is Wi-Fi", Icons.download, wide) { does.load(); next() }
                        Btn("Use mobile data, ${size(ui.missingMb)}", modifier = wide, main = false) { does.prefs { it.copy(mobile = true) }; does.load() }
                    }
                    else -> { Btn(if (ui.needs.any { it.failed }) "Carry on" else "Download ${size(ui.missingMb)}", Icons.download, wide) { does.load() }; Btn("Later", modifier = wide, main = false) { next() } }
                }
                4 -> Btn("Next", modifier = wide) { next() }
                5 -> Btn(if (phone.battery && phone.notify) "Next" else "Later", modifier = wide, main = phone.battery && phone.notify) { next() }
                else -> Btn(if (ui.ready) "Start talking" else "Look around", if (ui.ready) Icons.mic else null, wide) { does.prefs { it.copy(met = true) }; nav.home(); if (ui.ready) does.mic() }
            }
        }
    }
}

@Composable private fun Title(text: String, more: String) { Txt(text, Type.title); Txt(more, Type.body, Look.colors.soft, Modifier.padding(top = 8.dp)); Spacer(Modifier.height(24.dp)) }
@Composable private fun Note(icon: ImageVector, text: String) = Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(icon, Look.colors.soft, 19.dp); Spacer(Modifier.width(12.dp)); Txt(text, Type.small, Look.colors.soft) }
@Composable private fun Rows(content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth(), content = content)

/** What the app does, shown and not explained. */
@Composable private fun Welcome(ui: Ui) {
    val c = Look.colors
    Title("Speak for Me", "They talk in their language, you talk in yours. The phone says it to each of you.")
    Column(Modifier.fillMaxWidth().padding(end = 34.dp)) {
        Column(Modifier.clip(RoundedCornerShape(24.dp, 24.dp, 24.dp, 7.dp)).background(c.card).padding(18.dp, 14.dp)) { Txt("എവിടെ പോകണം?", Type.body, c.soft, lang = Lang.Ml); Txt("Where do you want to go?", Type.head, modifier = Modifier.padding(top = 4.dp)) }
    }
    Row(Modifier.fillMaxWidth().padding(start = 34.dp, top = 10.dp), Arrangement.End) {
        Column(Modifier.clip(RoundedCornerShape(24.dp, 24.dp, 7.dp, 24.dp)).background(c.you).padding(18.dp, 14.dp)) { Txt("I want to go to the railway station.", Type.body, c.onYou); Txt("എനിക്ക് റെയിൽവേ സ്റ്റേഷനിൽ പോകണം.", Type.head, c.onYou, Modifier.padding(top = 4.dp), Lang.Ml) }
    }
    Spacer(Modifier.height(14.dp))
    Note(Icons.offline, "Works without the internet after one download."); Note(Icons.check, "Free. No account, no ads, no limits."); Note(Icons.silent, "Nothing you say leaves this phone.")
    if (ui.phone.small) Note(Icons.warn, "This phone has little memory. It works best when other apps are closed.")
}

@Composable private fun Choose(ui: Ui, does: Does) {
    Title("Which languages?", "You can change them at any time, at the top of the screen.")
    Pick("You speak", Who.Me, ui, does); Spacer(Modifier.height(22.dp)); Pick("The people around you speak", Who.Them, ui, does)
}
@Composable private fun Pick(title: String, who: Who, ui: Ui, does: Does) {
    val c = Look.colors; val both = ui.prefs.both
    Txt(title, Type.label, c.soft, Modifier.padding(bottom = 8.dp))
    for (two in Lang.entries.chunked(2)) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        for (l in two) { val on = both.of(who) == l
            Column(Modifier.weight(1f).heightIn(min = 68.dp).semantics { selected = on; contentDescription = "$title: ${l.english}" }.tap { does.prefs { p -> p.with(if (who == Who.Me) p.both.mine(l) else p.both.theirs(l)) } }.clip(RoundedCornerShape(20.dp)).background(if (on) c.you else c.card).border(1.dp, if (on) Color.Transparent else c.line, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.Center) {
                Txt(l.own, Type.label.copy(fontSize = Type.body.fontSize).tight(), if (on) c.onYou else c.ink, lang = l, lines = 1); if (l != Lang.En) Txt(l.english, Type.small.tight(), if (on) c.onYouSoft else c.soft, lines = 1)
            }
        }
    }
}

@Composable private fun Big(icon: ImageVector, done: Boolean) { val c = Look.colors; Box(Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(if (done) c.you else c.card), Alignment.Center) { Glyph(if (done) Icons.check else icon, if (done) c.onYou else c.ink, 36.dp) } }

@Composable private fun Hear(ui: Ui) {
    Big(Icons.mic, ui.phone.mic); Spacer(Modifier.height(22.dp))
    Title(if (ui.phone.mic) "It can hear you" else "Let it hear", "The app listens only while the yellow button says “Listening”, and you can pause it at any time.")
    Note(Icons.silent, "Sound is never saved and never sent anywhere."); Note(Icons.mic, "Your phone shows a small green dot whenever the microphone is on.")
}

@Composable private fun Load(ui: Ui) {
    val c = Look.colors; val phone = ui.phone; val wait = ui.needs.firstNotNullOfOrNull { it.wait }
    Title(if (ui.knows) "The translator is here" else "Get the translator", if (ui.knows) "It works on this phone, without the internet and without limits." else "It comes onto this phone once. After that you need no internet, and there are no limits.")
    Rows { ui.needs.forEachIndexed { i, p -> if (i > 0) Line(); PackRow(p) } }
    val (icon, text) = when {
        ui.knows -> Icons.check to "Everything is ready."
        wait == Wait.Net -> Icons.offline to "There is no internet right now. It carries on by itself."
        wait == Wait.Wifi -> Icons.offline to "Waiting for Wi-Fi. It carries on by itself."
        ui.loading != null -> Icons.download to "Go on, or use other apps. It keeps loading, and if it breaks off it carries on where it was."
        phone.roomMb < ui.roomNeeded -> Icons.warn to "There is not enough free space: it needs ${size(ui.roomNeeded)}, and this phone has ${size(phone.roomMb)}. Delete something big, then come back."
        ui.needs.any { it.failed } -> Icons.warn to "The download stopped. What is there already is kept."
        phone.net == Net.None -> Icons.offline to "There is no internet right now. You can start it all the same, it begins as soon as there is."
        phone.net == Net.Mobile -> Icons.warn to "You are on mobile data. Wi-Fi is better for this much."
        else -> Icons.download to "This takes a few minutes on Wi-Fi."
    }
    Note(icon, text)
    if (!ui.knows) Note(Icons.phrases, if (ui.typesAlone) "Phrases and typing work already." else "The phrases work already.")
}
/** One part of the download: how big it is, or how far. */
@Composable internal fun PackRow(p: Pack, end: @Composable () -> Unit = { if (p.done) Done() }) {
    val c = Look.colors
    Item(p.title, when { p.failed -> "It stopped. Tap to carry on."; p.wait == Wait.Net -> "Waiting for the internet"; p.wait == Wait.Wifi -> "Waiting for Wi-Fi"; p.progress != null -> if (p.progress >= .995f) "Putting it together" else "${(p.progress * p.mb).toInt()} of ${p.mb} MB"; p.done -> p.text; else -> "${p.text} ${p.mb} MB." }) { end() }
    if (p.progress != null) Box(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(c.press)) { Box(Modifier.fillMaxWidth(p.progress.coerceIn(.02f, 1f)).fillMaxHeight().clip(CircleShape).background(c.you)) }
}
@Composable internal fun Done() = Box(Modifier.size(30.dp).clip(CircleShape).background(Look.colors.you), Alignment.Center) { Glyph(Icons.check, Look.colors.onYou, 17.dp) }

@Composable private fun Speak(ui: Ui, does: Does) {
    val both = ui.prefs.both
    Title("Listen to the voice", "She says your words in ${both.theirs.english}, and tells you theirs in ${both.mine.english}.")
    Rows { VoiceRow(both.theirs, ui.phone.voice, ui, does); Line(); VoiceRow(both.mine, ui.phone.mine, ui, does) }
    if (!ui.phone.voice || !ui.phone.mine) Note(Icons.warn, "A voice is missing. On the next page choose the language, and download it. Without it you can still read everything.")
    else if (ui.phone.mute) Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) { Txt("The sound of your phone is almost off.", Type.small, Look.colors.soft, Modifier.weight(1f)); Btn("Turn up", small = true) { does.turnUp() } }
    else Note(Icons.speaker, "Too quiet? Use the volume keys of the phone.")
}
@Composable internal fun VoiceRow(l: Lang, there: Boolean, ui: Ui, does: Does) = Item(l.english, if (there) "Tap to hear her" else "Not on this phone yet", does = { if (there) does.sample(l) else does.fix(Need.Voice) }) {
    val c = Look.colors; val on = ui.playing == l.code
    if (there) Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(if (on) c.you else c.press), Alignment.Center) { if (on) Bars({ .6f }, c.onYou) else Glyph(Icons.speaker, c.ink, 20.dp) } else Btn("Get", small = true) { does.fix(Need.Voice) }
}

@Composable private fun Stay(ui: Ui, does: Does) {
    Title("Keep it running", "So it goes on listening when the screen is dark or you use another app.")
    Rows { Awake(ui, does) }
}
/** What keeps the phone from closing the app. */
@Composable internal fun Awake(ui: Ui, does: Does) {
    val p = ui.phone
    Todo("Stay awake", if (p.xiaomi) "On the next page, choose “No restrictions”." else "The phone does not close the app while it listens.", p.battery, "Allow") { does.fix(Need.Battery) }
    Line(); Todo("Pause button in notifications", "Pause it from anywhere, and see how the download is going.", p.notify, "Allow") { does.fix(Need.Notify) }
    if (p.xiaomi) { Line(); Item("Autostart", "Find Speak for Me on the next page and switch it on. Xiaomi phones close apps quickly.", does = { does.fix(Need.Autostart) }) { Next() } }
}
@Composable internal fun Todo(title: String, text: String, done: Boolean, button: String, does: () -> Unit) = Item(title, text, does = if (done) null else does) { if (done) Done() else Btn(button, small = true, does = does) }

@Composable private fun Ready(ui: Ui) {
    val theirs = ui.prefs.theirs.english; val l = ui.loading
    Title(if (ui.ready) "Ready" else "Almost ready", when { ui.ready -> "Three things worth knowing."; !ui.phone.mic -> "The microphone is not allowed yet. Until then you can type, and use the phrases."; l != null -> "The translator is still loading, ${(l * 100).toInt()}%. Until then you can type, and use the phrases."; else -> "The translator is not downloaded yet. Until then you can type, and use the phrases." })
    Tip(Icons.people, "Just talk", if (ui.prefs.auto) "It hears who is speaking. When you stop, it says it in $theirs." else "Hold the yellow button while you speak.")
    Tip(Icons.mic, "Noisy place?", "Hold the yellow button while you speak, and keep the phone close.")
    Tip(Icons.swap, "Only you are talking?", "Tap the two arrows at the top. Tap them again to hear both.")
}
@Composable private fun Tip(icon: ImageVector, title: String, text: String) = Row(Modifier.padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
    val c = Look.colors
    Box(Modifier.size(50.dp).clip(RoundedCornerShape(16.dp)).background(c.card), Alignment.Center) { Glyph(icon, c.ink, 22.dp) }
    Spacer(Modifier.width(16.dp)); Column { Txt(title, Type.label.copy(fontSize = Type.body.fontSize)); Txt(text, Type.small, c.soft) }
}
