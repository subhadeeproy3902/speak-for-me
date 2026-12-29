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
                Item("Voice", Voices.name(p.voice), does = { nav.go(Place.Voice) }) { Next() }
                Line(); Toggle("Speak for me automatically", if (p.auto) "The phone talks when you stop. No button needed." else "The phone talks only when you hold the microphone.", p.auto) { does.prefs { it.copy(auto = !it.auto) } }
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
                Item("Translator", if (ui.hearsAlone) "On this phone, no limits" else if (phone.packs.any { it.progress != null }) "Downloading…" else "Not downloaded yet", does = { nav.go(Place.Offline) }) { Next() }
                Line(); Item("Google key", if (phone.key) "Saved. Only used for photos${if (ui.hearsAlone) "" else ", and until the download is done"}." else "Not needed. It can read photos.", does = { nav.go(Place.Key) }) { Next() }
                Line(); Item("Test the app", "Checks the microphone, translation and voice.", does = { nav.go(Place.Check) }) { Next() }
                if (phone.mbToday > 0) { Line(); Item("Mobile data today", "${phone.mbToday} MB") }
            }
            Head("App")
            Group {
                Column(Modifier.padding(18.dp, 14.dp)) { Txt("Colours", Type.label.copy(fontSize = Type.body.fontSize)); Segments(Shade.entries.map { it.title }, p.shade.ordinal, Modifier.padding(top = 12.dp)) { i -> does.prefs { it.copy(shade = Shade.entries[i]) } } }
                Line(); Toggle("Keep a history", "What was said, as text, only on this phone. Never sound.", p.log) { does.prefs { it.copy(log = !it.log) } }
                Line(); Item("Phone setup", if (phone.battery && phone.mic) "Everything is allowed" else "Something still needs your OK", does = { nav.go(Place.Setup) }) { Next() }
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

object Voices {
    /** The phone's own voice first: it is made here in one piece, so it cannot break on the way. Then Google's, by how they sound. Only women, so that the voice of the phone is always the same kind. */
    val all = listOf("Phone" to "Smoothest. The phone's own voice, no breaks", "Native" to "From Kerala for Malayalam, from Bengal for Bengali", "Kore" to "Firm and clear", "Aoede" to "Light", "Leda" to "Young", "Sulafat" to "Warm")
    fun name(v: String) = if (v == "Phone") "The phone's own, smoothest" else if (v == "Native") "Native, no foreign accent" else "$v. ${all.firstOrNull { it.first == v }?.second ?: ""}"
}
@Composable fun VoiceScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) = Page("Voice", nav, insets) {
    Scroll(insets) {
        Txt("She says your words in ${ui.prefs.theirs.english}, and tells you theirs in ${ui.prefs.read.english}.", Type.body, Look.colors.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
        Spacer(Modifier.height(10.dp))
        Group {
            Voices.all.forEachIndexed { i, (v, text) ->
                if (i > 0) Line()
                Item(v, text, does = { does.prefs { it.copy(voice = v) } }) { IconBtn(Icons.speaker, "Hear $v", if (ui.playing == v) Look.colors.onYou else Look.colors.soft, if (ui.playing == v) Look.colors.you else Color.Transparent, glyph = 20.dp) { does.sample(v) }; Spacer(Modifier.width(6.dp)); Radio(ui.prefs.voice == v) }
            }
        }
        Txt("Without the internet, and for the phrases, the phone uses its own built-in voice.", Type.small, Look.colors.soft, Modifier.padding(18.dp, 14.dp))
    }
}

@Composable fun KeyScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; var text by remember { mutableStateOf("") }
    LaunchedEffect(ui.key.ok) { if (ui.key.ok) text = "" }
    Page("Google key", nav, insets) {
        Scroll(insets) {
            Txt("The fast translation comes from Google. It needs a free key from your own Google account. You do this once.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Card(Modifier.fillMaxWidth().padding(top = 10.dp), pad = PaddingValues(18.dp)) {
                Num(1, "Open Google AI Studio and sign in with your personal Google account.")
                Num(2, "Tap “Create API key”, then copy it.")
                Num(3, "Come back and paste it here.")
                Btn("Open Google AI Studio", Icons.key, Modifier.fillMaxWidth().padding(top = 16.dp), main = !ui.phone.key && text.isBlank()) { does.link("https://aistudio.google.com/apikey") }
            }
            Card(Modifier.fillMaxWidth().padding(top = 10.dp), pad = PaddingValues(18.dp)) {
                Txt(if (ui.phone.key) "A key is saved. Paste a new one to replace it." else "Your key", Type.small, c.soft)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(54.dp).clip(RoundedCornerShape(16.dp)).background(c.press).padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field(text, "Paste the key", Modifier.weight(1f).fillMaxHeight(), single = true, options = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)) { text = it.trim() }
                    Btn("Paste", main = false, small = true) { does.paste()?.let { text = it.trim() } }
                }
                Btn(if (ui.key.busy) "Checking…" else "Save and test", modifier = Modifier.fillMaxWidth().padding(top = 12.dp), enabled = text.length > 20 && !ui.key.busy) { does.key(text) }
                (ui.key.problem ?: if (ui.key.ok) "It works. You can talk now." else null)?.let { Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) { Glyph(if (ui.key.ok) Icons.check else Icons.warn, size = 20.dp); Spacer(Modifier.width(10.dp)); Txt(it, Type.label) } }
            }
            Head("Good to know")
            Txt("The key stays on this phone, locked. What is said goes straight to Google, and on the free plan Google may use it to improve its products. For bank, hospital or private talks, use the offline mode.", Type.small, c.soft, Modifier.padding(horizontal = 18.dp))
        }
    }
}
@Composable private fun Num(n: Int, text: String) = Row(Modifier.padding(vertical = 7.dp)) {
    val c = Look.colors
    Box(Modifier.size(28.dp).clip(CircleShape).background(c.press), Alignment.Center) { Txt("$n", Type.label) }; Spacer(Modifier.width(14.dp)); Txt(text, Type.body, modifier = Modifier.weight(1f))
}

@Composable fun OfflineScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val packs = ui.phone.packs
    Page("Translator", nav, insets) {
        Scroll(insets) {
            Txt(if (ui.hearsAlone) "Everything happens on this phone. It is free, has no limits, and needs no internet." else "Download these once. Then the phone understands and translates by itself, free, without limits and without internet. Use Wi-Fi, they are big.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            Group {
                packs.forEachIndexed { i, p ->
                    if (i > 0) Line()
                    Item(p.title, when { p.failed -> "The download stopped. Tap to carry on."; p.progress != null -> "${(p.progress * p.mb).toInt()} of ${p.mb} MB"; else -> "${p.text} ${p.mb} MB." }) {
                        when {
                            p.done -> IconBtn(Icons.trash, "Delete ${p.title}", c.soft, glyph = 20.dp) { does.pack(p.id, false) }
                            p.progress != null -> IconBtn(Icons.close, "Stop the download", back = c.press) { does.pack(p.id, false) }
                            else -> IconBtn(Icons.download, "Download ${p.title}", c.onYou, c.you) { does.pack(p.id, true) }
                        }
                    }
                    if (p.progress != null) Box(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp).fillMaxWidth().height(6.dp).clip(CircleShape).background(c.press)) { Box(Modifier.fillMaxWidth(p.progress.coerceIn(.02f, 1f)).fillMaxHeight().clip(CircleShape).background(c.you)) }
                }
            }
            if (packs.any { it.progress != null }) Txt("Keep the app open while it loads. If it stops, it carries on where it was.", Type.small, c.soft, Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp))
            Spacer(Modifier.height(10.dp))
            Group { Toggle("Never use the internet", "Google is not asked for anything. Reading photos then does not work.", ui.prefs.offlineOnly) { does.prefs { it.copy(offlineOnly = !it.offlineOnly) } } }
        }
    }
}

/** Everything the phone has to allow, in one list. */
@Composable fun SetupScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val p = ui.phone
    Page("Get ready", nav, insets) {
        Scroll(insets) {
            Txt("Two things are needed. The rest makes it better.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            Group {
                Todo("Microphone", "So the app can hear.", p.mic, "Allow") { does.fix(Need.Mic) }
                Line(); Todo("Translation", if (ui.hearsAlone) "Ready, on this phone." else if (p.key) "Works with your Google key. Better: download the translator." else "Download the translator once. It is free.", p.key || ui.hearsAlone, "Get") { nav.go(Place.Offline) }
            }
            Head("Better with these")
            Group {
                Todo("Stay awake", if (p.xiaomi) "On the next page, choose “No restrictions”. Then the phone does not close the app." else "Stops the phone from closing the app while it listens.", p.battery, "Allow") { does.fix(Need.Battery) }
                Line(); Todo("Pause button in notifications", "Pause it from anywhere.", p.notify, "Allow") { does.fix(Need.Notify) }
                Line(); Todo("${ui.prefs.theirs.english} voice for offline", "Google's free voice. On the next page, choose ${ui.prefs.theirs.english}.", p.voice, "Get") { does.fix(Need.Voice) }
                if (p.xiaomi) { Line(); Item("Autostart", "On the next page, find Speak for Me and switch it on. Xiaomi phones close apps quickly.", does = { does.fix(Need.Autostart) }) { Next() } }
            }
            Spacer(Modifier.height(18.dp))
            Btn(if (ui.ready) "Start talking" else "Finish the two steps first", modifier = Modifier.fillMaxWidth(), enabled = ui.ready) { nav.home(); does.mic() }
        }
    }
}
@Composable private fun Todo(title: String, text: String, done: Boolean, button: String, does: () -> Unit) = Item(title, text, does = if (done) null else does) {
    if (done) Box(Modifier.size(30.dp).clip(CircleShape).background(Look.colors.you), Alignment.Center) { Glyph(Icons.check, Look.colors.onYou, 17.dp) } else Btn(button, small = true, does = does)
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
                        Step.State.Good -> Box(Modifier.size(28.dp).clip(CircleShape).background(c.you), Alignment.Center) { Glyph(Icons.check, c.onYou, 16.dp) }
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
        Txt("Two-way speech between any two of English, Hindi, Bengali and Malayalam. No ads and no accounts. The app has no server of its own.", Type.body, c.soft, Modifier.padding(horizontal = 6.dp))
        Head("Made with")
        Group {
            Credits.forEachIndexed { i, (what, who) -> if (i > 0) Line(); Item(what, who) }
        }
    }
}
private val Credits = listOf(
    "Google Gemini Live Translate" to "Reads photos, with your own key",
    "Firefox Translations models" to "Mozilla, MPL 2.0. Typing before the download",
    "SraVaani 1.5" to "MIT. Understands speech in four languages",
    "IndicTrans2" to "AI4Bharat, MIT. Translates between them",
    "FLEURS" to "Google, CC BY 4.0. The recorded sentence in the test",
    "Silero VAD" to "Silero Team, MIT. Notices when somebody talks",
    "Smart Turn" to "Daily, BSD 2-Clause. Notices when a sentence is over",
    "ONNX Runtime" to "Microsoft, MIT",
    "Live Translate" to "Copyright 2026 Live Translate contributors, Apache 2.0",
    "OkHttp, Kotlin, Jetpack Compose" to "Apache 2.0",
    "Onest and Anek" to "The Onest and Anek Project Authors, SIL Open Font License",
    "Lucide icons" to "Lucide contributors, ISC",
)
