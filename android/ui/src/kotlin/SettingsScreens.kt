package io.github.subhadeeproy3902.speakforme.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.subhadeeproy3902.speakforme.core.Lang

@Composable private fun Scroll(insets: PaddingValues, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 28.dp + insets.calculateBottomPadding()), content = content)
@Composable private fun Group(content: @Composable ColumnScope.() -> Unit) = Card(Modifier.fillMaxWidth(), content = content)
@Composable private fun Toggle(title: String, text: String?, on: Boolean, does: () -> Unit) = Item(title, text, does = does) { Switch(on) }

@Composable fun SettingsScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val p = ui.prefs; val phone = ui.phone
    Page("Settings", nav, insets) {
        Scroll(insets) {
            Head("You speak"); Languages(p.read) { l -> does.prefs { it.with(it.both.mine(l)) } }
            Head("They speak"); Languages(p.theirs) { l -> does.prefs { it.with(it.both.theirs(l)) } }
            Head("When you speak")
            Group {
                Toggle("Speak for me automatically", if (p.auto) "The phone talks when you stop. No button needed." else "The phone talks only when you hold the microphone.", p.auto) { does.prefs { it.copy(auto = !it.auto) } }
                Line(); Column(Modifier.padding(18.dp, 14.dp)) {
                    Txt("How fast it answers", Type.label.copy(fontSize = Type.body.fontSize)); Txt(p.pace.text, Type.small, Look.colors.soft)
                    Segments(Pace.entries.map { it.title }, p.pace.ordinal, Modifier.padding(top = 12.dp)) { i -> does.prefs { it.copy(pace = Pace.entries[i]) } }
                }
            }
            Head("When they speak")
            Group {
                Toggle("Tell me in ${p.read.english}", if (!p.aloud) "Off. You only read it." else phone.earbuds?.let { "Into your earbuds: $it" } ?: "Out loud, when they stop. With earbuds, only you hear it.", p.aloud) { does.prefs { it.copy(aloud = !it.aloud) } }
                Line(); Toggle("Show the ${p.theirs.english}", "Their own words, under the translation.", p.original) { does.prefs { it.copy(original = !it.original) } }
                if (Lang.Ml in p.both) { Line(); Toggle("Show it in English letters", "For example: evide pokunnu?", p.manglish) { does.prefs { it.copy(manglish = !it.manglish) } } }
            }
            Head("Always on")
            Group {
                Toggle("Keep running in the background", "Listens until you pause it, also with the screen off.", p.keep) { does.prefs { it.copy(keep = !it.keep) } }
                Line(); Toggle("Show translations over other apps", "A small strip at the bottom of the screen.", p.captions) { if (!p.captions && !phone.overlay) does.fix(Need.Overlay) else does.prefs { it.copy(captions = !it.captions) } }
            }
            Head("Translation")
            Group {
                Item("Translator", if (ui.knows) "On this phone, no limits" else ui.loading?.let { "Loading, ${(it * 100).toInt()}%" } ?: "Not downloaded yet", does = { nav.go(Place.Offline) }) { Next() }
                Line(); Item("Test the app", "Checks the microphone, translation and voice.", does = { nav.go(Place.Check) }) { Next() }
            }
            Head("App")
            Group {
                Column(Modifier.padding(18.dp, 14.dp)) { Txt("Colours", Type.label.copy(fontSize = Type.body.fontSize)); Segments(Shade.entries.map { it.title }, p.shade.ordinal, Modifier.padding(top = 12.dp)) { i -> does.prefs { it.copy(shade = Shade.entries[i]) } } }
                Line(); Toggle("Keep a history", "What was said, as text, only on this phone. Never sound.", p.log) { does.prefs { it.copy(log = !it.log) } }
                Line(); Item("Phone setup", if (phone.battery && phone.mic && phone.voice) "Everything is allowed" else "Something still needs your OK", does = { nav.go(Place.Setup) }) { Next() }
                Line(); Item("About and licences", "Version ${phone.version}", does = { nav.go(Place.About) }) { Next() }
            }
        }
    }
}

@Composable private fun Languages(on: Lang, take: (Lang) -> Unit) = Group { Lang.entries.forEachIndexed { i, l -> if (i > 0) Line(); Item(l.own, if (l == Lang.En) null else l.english, lang = l, does = { take(l) }) { Radio(l == on) } } }

@Composable private fun Segments(names: List<String>, on: Int, modifier: Modifier = Modifier, pick: (Int) -> Unit) {
    val c = Look.colors
    Row(modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(15.dp)).background(c.press).padding(4.dp)) {
        names.forEachIndexed { i, n -> Box(Modifier.weight(1f + n.length / 24f).fillMaxHeight().tap { pick(i) }.clip(RoundedCornerShape(12.dp)).background(if (i == on) c.you else Color.Transparent), Alignment.Center) { Txt(n, Type.label.copy(fontSize = Type.small.fontSize), if (i == on) c.onYou else c.ink, lines = 1) } }
    }
}

@Composable fun OfflineScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val packs = ui.phone.packs; val wifi = packs.any { it.wait == Wait.Wifi }; val low = !ui.knows && ui.loading == null && ui.phone.roomMb < ui.roomNeeded
    Page("Translator", nav, insets) {
        Scroll(insets) {
            Txt(if (ui.knows) "Everything happens on this phone. It is free, has no limits, and needs no internet." else "Download these once. Then the phone understands and translates by itself, free, without limits and without the internet.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            Group {
                packs.forEachIndexed { i, p ->
                    if (i > 0) Line()
                    PackRow(p) { when {
                        p.done -> IconBtn(Icons.trash, "Delete ${p.title}", c.soft, glyph = 20.dp) { does.pack(p.id, false) }
                        p.progress != null -> IconBtn(Icons.close, "Stop the download", back = c.press) { does.pack(p.id, false) }
                        else -> IconBtn(Icons.download, "Download ${p.title}", c.onYou, c.you) { does.pack(p.id, true) }
                    } }
                }
            }
            if (low) Txt("There is not enough free space: it needs ${size(ui.roomNeeded)}, and this phone has ${size(ui.phone.roomMb)}.", Type.small, c.ink, Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp))
            else if (packs.any { it.progress != null }) Txt("You can leave the app, it keeps loading. If it breaks off, it carries on where it was.", Type.small, c.soft, Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp))
            if (!ui.knows && ui.loading == null && !low) Btn("Download all, ${size(ui.missingMb)}", Icons.download, Modifier.fillMaxWidth().padding(top = 14.dp)) { does.load() }
            if (packs.any { !it.done }) { Spacer(Modifier.height(10.dp)); Group { Toggle("Use mobile data too", if (wifi) "It is waiting for Wi-Fi now." else "Off: it only loads on Wi-Fi.", ui.prefs.mobile) { does.prefs { it.copy(mobile = !it.mobile) } } } }
        }
    }
}

/** Everything the phone has to allow, in one list. */
@Composable fun SetupScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val p = ui.phone; val both = ui.prefs.both
    Page("Phone setup", nav, insets) {
        Scroll(insets) {
            Txt("The first two are needed. The rest makes it better.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            Group {
                Todo("Microphone", "So the app can hear.", p.mic, "Allow") { does.fix(Need.Mic) }
                Line(); Todo("Translator", if (ui.knows) "On this phone." else ui.loading?.let { "Loading, ${(it * 100).toInt()}%" } ?: "Download it once, ${size(ui.missingMb)}.", ui.knows, if (ui.loading != null) "See" else "Get") { nav.go(Place.Offline) }
            }
            Head("Voices on this phone"); Group { VoiceRow(both.theirs, p.voice, ui, does); Line(); VoiceRow(both.mine, p.mine, ui, does) }
            Head("Keep it running"); Group { Awake(ui, does) }
            Spacer(Modifier.height(18.dp))
            Group { Item("Show the introduction again", does = { nav.hello(0) }) { Next() } }
        }
    }
}

@Composable fun CheckScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val run = ui.steps.any { it.state == Step.State.Run }
    Page("Test the app", nav, insets) {
        Scroll(insets) {
            Txt("Plays a recorded sentence through the app and checks each part. Nobody needs to speak.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            if (ui.steps.isNotEmpty()) Group {
                ui.steps.forEachIndexed { i, s ->
                    if (i > 0) Line()
                    Item(s.title, s.text.ifBlank { null }) { when (s.state) {
                        Step.State.Good -> Done()
                        Step.State.Bad -> Glyph(Icons.warn, c.ink, 22.dp)
                        Step.State.Run -> Bars({ .7f }, c.ink)
                        Step.State.Wait -> Box(Modifier.size(28.dp).border(2.dp, c.line, CircleShape))
                    } }
                }
            }
            Btn(if (run) "Testing…" else if (ui.steps.isEmpty()) "Start the test" else "Test again", modifier = Modifier.fillMaxWidth().padding(top = 16.dp), enabled = !run) { does.check() }
        }
    }
}

@Composable fun AboutScreen(ui: Ui, nav: Nav, insets: PaddingValues) = Page("About", nav, insets) {
    Scroll(insets) {
        val c = Look.colors
        Txt("Speak for Me ${ui.phone.version}", Type.title, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
        Txt("Two-way speech between any two of English, Hindi, Bengali and Malayalam. No ads, no accounts and no limits. What is said never leaves this phone. The internet is only used to download the translator.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp))
        Head("Made with")
        Group {
            Credits.forEachIndexed { i, (what, who) -> if (i > 0) Line(); Item(what, who) }
        }
    }
}
private val Credits = listOf(
    "Firefox Translations models" to "Mozilla, MPL 2.0. Typing, before the download is there",
    "SraVaani 1.5" to "MIT. Understands speech in four languages",
    "IndicTrans2" to "AI4Bharat, MIT. Translates between them",
    "FLEURS" to "Google, CC BY 4.0. The recorded sentence in the test",
    "Silero VAD" to "Silero Team, MIT. Notices when somebody talks",
    "Smart Turn" to "Daily, BSD 2-Clause. Notices when a sentence is over",
    "ONNX Runtime" to "Microsoft, MIT",
    "FrequencyWords" to "Hermit Dave, CC BY-SA 4.0. Common Malayalam words, to read them in English letters",
    "OkHttp, Kotlin, Jetpack Compose" to "Apache 2.0",
    "Onest and Anek" to "The Onest and Anek Project Authors, SIL Open Font License",
    "Lucide icons" to "Lucide contributors, ISC",
)
