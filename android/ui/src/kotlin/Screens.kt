package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Manglish
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.Phrases
import io.github.subhadeeproy3902.speakforme.core.Who
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One screen for two people: the far half is upside down, so the other person can read it from their side. */
@Composable fun FaceScreen(ui: Ui, level: () -> Float, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val t = ui.talk; val last = t.lines.lastOrNull(); val read = ui.prefs.read; val theirs = ui.prefs.theirs
    Column(Modifier.fillMaxSize()) {
        Half(Modifier.weight(1f).rotate(180f).background(c.card).padding(bottom = 0.dp, top = insets.calculateTopPadding()),
            last?.let { if (it.who == Who.Me) it.said else it.heard } ?: "", theirs, if (t.phase == Phase.Off) "" else talkIn.getValue(theirs), c.ink, c.soft, last?.who == Who.Me, null)
        Row(Modifier.fillMaxWidth().background(c.onYou).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.close, "Close face to face", Color.White) { nav.back() }
            Row(Modifier.weight(1f), Arrangement.Center, Alignment.CenterVertically) {
                if (t.phase == Phase.Hearing || t.phase == Phase.Speaking) { Bars(level, c.you); Spacer(Modifier.width(10.dp)) }
                Txt(if (t.phase == Phase.Off) "Paused" else status(t, ui.prefs.both), Type.label.tight(), Color.White, align = TextAlign.Center, lines = 2)
            }
            val go = { if (t.phase == Phase.Speaking) does.hush() else does.mic() }
            Row(Modifier.height(48.dp).tap(does = go).clip(RoundedCornerShape(16.dp)).background(c.you).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(when (t.phase) { Phase.Off -> Icons.mic; Phase.Speaking -> Icons.stop; else -> Icons.pause }, c.onYou, 18.dp); Spacer(Modifier.width(8.dp)); Txt(when (t.phase) { Phase.Off -> "Start"; Phase.Speaking -> "Stop"; else -> "Pause" }, Type.label.tight(), c.onYou)
            }
        }
        Half(Modifier.weight(1f).background(c.you).padding(bottom = insets.calculateBottomPadding()),
            last?.let { if (it.who == Who.Me) it.heard else it.said.ifBlank { if (it.lang != theirs) it.heard else "" } } ?: "", read, if (t.phase == Phase.Off) "Tap the microphone to start" else "Talk in ${read.english}", c.onYou, c.onYouSoft, last?.who == Who.Them, last?.takeIf { it.who == Who.Me }?.said)
    }
}
/** "Talk in ...", for the person across the table. */
private val talkIn = mapOf(Lang.En to "Talk in English", Lang.Hi to "हिन्दी में बोलिए", Lang.Bn to "বাংলায় কথা বলুন", Lang.Ml to "മലയാളത്തിൽ സംസാരിച്ചോളൂ")
@Composable private fun Half(modifier: Modifier, text: String, lang: Lang, hint: String, ink: Color, soft: Color, main: Boolean, other: String?) =
    Box(modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 22.dp), Alignment.Center) {
        if (text.isBlank()) Txt(hint, Type.head, soft, lang = lang, align = TextAlign.Center)
        else Fit(text, if (main) ink else soft, Lang.ofScript(text) ?: lang, if (main) 52 else 24)
    }

/** Words as big as they go, to hold up for somebody. */
@Composable fun ShowScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val (words, means) = nav.showing ?: ("" to ""); var flip by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(c.you).padding(insets)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Icons.close, "Close", c.onYou) { nav.back() } }
        Box(Modifier.weight(1f).fillMaxWidth().rotate(if (flip) 180f else 0f).padding(horizontal = 24.dp), Alignment.Center) { Fit(words, c.onYou, Lang.ofScript(words) ?: ui.prefs.theirs, 80) }
        if (means.isNotBlank()) Txt(means, Type.body, c.onYouSoft, Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 16.dp), Lang.ofScript(means) ?: Lang.En, TextAlign.Center)
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Dark(if (flip) "Turn back" else "Turn around", Icons.flip, Modifier.weight(1f)) { flip = !flip }
            Dark("Say it", Icons.speaker, Modifier.weight(1f)) { does.phrase(Phrase(Phrase.Group.Mine, means, means, means, words, own = true)) }
        }
    }
}
@Composable private fun Dark(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, does: () -> Unit) {
    val c = Look.colors
    Row(modifier.heightIn(min = 56.dp).tap(does = does).clip(RoundedCornerShape(18.dp)).background(c.onYou).padding(horizontal = 14.dp), Arrangement.Center, Alignment.CenterVertically) { Glyph(icon, c.you, 20.dp); Spacer(Modifier.width(10.dp)); Txt(text, Type.label.copy(fontSize = Type.body.fontSize), Color.White) }
}

@Composable fun Field(text: String, hint: String, modifier: Modifier = Modifier, style: TextStyle = Type.body, lang: Lang = Lang.En, single: Boolean = false, options: KeyboardOptions = KeyboardOptions.Default, change: (String) -> Unit) {
    val c = Look.colors; val s = style.forLang(Lang.ofScript(text) ?: lang, Look.faces).copy(color = c.ink)
    var v by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (v.text != text) v = TextFieldValue(text, TextRange(text.length))
    BasicTextField(v, { v = it; if (it.text != text) change(it.text) }, modifier.semantics { contentDescription = hint }, textStyle = s, singleLine = single, keyboardOptions = options, cursorBrush = SolidColor(c.ink), decorationBox = { box -> Box(contentAlignment = if (single) Alignment.CenterStart else Alignment.TopStart) { if (text.isEmpty()) Txt(hint, style, c.soft, lines = if (single) 1 else 3); box() } })
}

/** For when talking is not possible, or to read a message somebody sent. */
@Composable fun TypeScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val t = ui.typed; val theirs = ui.prefs.theirs; val mine = ui.prefs.read; val out = t.to == theirs; val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Page("Type", nav, insets, end = {
        Row(Modifier.height(44.dp).tap("Swap the direction") { does.turn() }.clip(RoundedCornerShape(15.dp)).background(c.press).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { val a = (if (out) mine else theirs).english; val b = (if (out) theirs else mine).english
            Txt(a, Type.small.tight(), lines = 1); Spacer(Modifier.width(7.dp)); Glyph(Icons.swap, size = 16.dp); Spacer(Modifier.width(7.dp)); Txt(b, Type.small.tight(), lines = 1) }
        Spacer(Modifier.width(6.dp))
    }) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Card(Modifier.fillMaxWidth(), pad = PaddingValues(18.dp)) {
                Txt(if (out) "Your words" else "${theirs.english}, typed or pasted", Type.small, c.soft)
                Field(t.text, if (out) (if (theirs == Lang.Ml) "Type in English, Hindi or Bengali" else "Type in ${mine.english}") else if (theirs == Lang.En) "Type or paste a message" else "Paste a message, or type the way it sounds", Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 96.dp).focusRequester(focus), Type.head, t.from) { does.type(it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.text.isEmpty()) Btn("Paste", Icons.copy, small = true, main = false) { does.paste()?.let { does.type(it) } } else Btn("Clear", Icons.close, small = true, main = false) { does.type("") }
                }
            }
            if (t.out.isNotBlank() || t.busy) Card(Modifier.fillMaxWidth().padding(top = 10.dp), if (out) c.you else c.card, PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp)) {
                val ink = if (out) c.onYou else c.ink; val soft = if (out) c.onYouSoft else c.soft
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(t.to.english, Type.small, soft, Modifier.weight(1f))
                    if (t.out.isNotBlank()) {
                        IconBtn(Icons.copy, "Copy", ink, glyph = 19.dp) { does.copy(t.out) }
                        if (out) { val kept = ui.prefs.saved.any { it.ml == t.out }; IconBtn(if (kept) Icons.saved else Icons.save, if (kept) "Saved" else "Save to phrases", ink, glyph = 19.dp) { does.saveTyped() } }
                    }
                }
                Txt(t.out.ifBlank { "…" }, Type.said(true, t.out.length), ink, lang = t.to)
                if (out && t.out.isNotBlank()) {
                    if (t.to == Lang.Ml) Txt(Manglish.of(t.out), Type.body, soft, Modifier.padding(top = 4.dp))
                    if (t.means != null) Txt("They read: ${t.means}", Type.small, soft, Modifier.padding(top = 8.dp))
                }
                if (!t.sure) Txt("I'm not sure this is right. Try shorter, simpler words.", Type.label, ink, Modifier.padding(top = 10.dp))
                if (t.out.isNotBlank()) Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) {
                    Pill(if (t.speaking) "Speaking" else "Say it", Icons.speaker, true, Modifier.weight(1f)) { does.sayTyped() }
                    if (out) Pill("Show", Icons.large, false, Modifier.weight(1f)) { nav.show(t.out, t.text) }
                }
            }
            if (t.alone && t.out.isNotBlank()) Txt("Translated on the phone, without the internet.", Type.small, c.soft, Modifier.padding(start = 6.dp, top = 10.dp))
            Spacer(Modifier.height(20.dp + insets.calculateBottomPadding()))
        }
    }
}
@Composable private fun Pill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, main: Boolean, modifier: Modifier, does: () -> Unit) {
    val c = Look.colors
    Row(modifier.height(48.dp).tap(does = does).clip(RoundedCornerShape(16.dp)).background(if (main) c.onYou else Color.Black.copy(alpha = .07f)).padding(horizontal = 10.dp), Arrangement.Center, Alignment.CenterVertically) { Glyph(icon, if (main) c.you else c.onYou, 18.dp); Spacer(Modifier.width(8.dp)); Txt(text, Type.label.tight(), if (main) Color.White else c.onYou, lines = 1) }
}

/** Signs, menus, bills and letters. */
@Composable fun PhotoScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val p = ui.photo
    Page("Photo", nav, insets) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (p.pairs.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 28.dp)) {
                    Txt(if (p.busy) "Reading the photo…" else "Read signs, menus and bills", Type.title)
                    Txt(p.problem ?: if (p.busy) "This takes a few seconds." else "Take a photo of anything written in ${ui.prefs.theirs.english}. You get it in ${ui.prefs.read.english}.", Type.body, c.soft, Modifier.padding(top = 8.dp))
                }
            }
            items(p.pairs) { (written, mine) -> Card(Modifier.fillMaxWidth(), pad = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) { Txt(mine, Type.head, lang = Lang.ofScript(mine) ?: ui.prefs.read); Txt(written, Type.body, c.soft, Modifier.padding(top = 4.dp), Lang.ofScript(written) ?: ui.prefs.theirs) } }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp + insets.calculateBottomPadding()), Arrangement.spacedBy(10.dp)) {
            Btn("Take a photo", Icons.camera, Modifier.weight(1.3f), enabled = !p.busy) { does.photo(false) }
            Btn("Gallery", Icons.image, Modifier.weight(1f), main = false, enabled = !p.busy) { does.photo(true) }
        }
    }
}

@Composable fun PhrasesScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; val read = ui.prefs.read; val theirs = ui.prefs.theirs; var find by rememberSaveable { mutableStateOf("") }; var group by rememberSaveable { mutableStateOf(Phrase.Group.Talk) }
    val all = remember(ui.prefs.saved, theirs) { ui.prefs.saved.filter { (Lang.ofScript(it.ml) ?: theirs) == theirs } + Phrases.to(theirs) }
    val list = remember(find, group, all) { if (find.isBlank()) all.filter { it.group == group } else { val q = find.trim().lowercase(); all.filter { p -> Lang.entries.any { q in p.text(it).lowercase() } || (theirs == Lang.Ml && q in Manglish.of(p.ml).lowercase()) } } }
    Page("Phrases", nav, insets) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(52.dp).clip(RoundedCornerShape(17.dp)).background(c.card).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(Icons.search, c.soft, 20.dp); Spacer(Modifier.width(12.dp)); Field(find, "Search", Modifier.weight(1f).fillMaxHeight(), single = true) { find = it }
            if (find.isNotEmpty()) IconBtn(Icons.close, "Clear search", c.soft, size = 40.dp, glyph = 18.dp) { find = "" }
        }
        if (find.isBlank()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { for (g in Phrase.Group.entries) if (g != Phrase.Group.Mine || ui.prefs.saved.isNotEmpty()) Chip(g.title, g == group) { group = g } } else Spacer(Modifier.height(12.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp + insets.calculateBottomPadding()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (group == Phrase.Group.Help && find.isBlank()) item { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Btn("Emergency 112", modifier = Modifier.weight(1f)) { does.link("tel:112") }; Btn("Ambulance 108", modifier = Modifier.weight(1f)) { does.link("tel:108") } } }
            items(list, key = { it.ml + it.en }) { p ->
                val said = p.said(theirs); val on = ui.playing == said
                Row(Modifier.fillMaxWidth().tap("Say it in ${theirs.english}", .985f) { does.phrase(p) }.clip(RoundedCornerShape(20.dp)).background(if (on) c.you else c.card).padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Txt(p.text(read), Type.label.copy(fontSize = Type.body.fontSize), if (on) c.onYou else c.ink, lang = Lang.ofScript(p.text(read)) ?: read)
                        Txt(said, Type.body, if (on) c.onYouSoft else c.soft, lang = theirs)
                        if (ui.prefs.manglish && theirs == Lang.Ml) Txt(Manglish.of(said), Type.small, if (on) c.onYouSoft else c.soft)
                    }
                    if (p.own) IconBtn(Icons.trash, "Remove", if (on) c.onYou else c.soft, glyph = 20.dp) { does.forget(p) }
                    IconBtn(Icons.large, "Show it big", if (on) c.onYou else c.soft, glyph = 20.dp) { nav.show(said, p.text(read)) }
                    if (on) Box(Modifier.size(48.dp), Alignment.Center) { Bars({ .6f }, c.onYou) } else Box(Modifier.size(48.dp), Alignment.Center) { Glyph(Icons.speaker, c.ink, 22.dp) }
                }
            }
            if (list.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 6.dp)) { Txt("No ready phrase for that.", Type.body, c.soft); Spacer(Modifier.height(14.dp)); Btn("Translate “${find.trim().take(24)}”", Icons.keyboard, small = true) { does.type(find.trim()); nav.go(Place.Type) } } }
        }
    }
}

private val clock = DateTimeFormatter.ofPattern("h:mm a"); private val day = DateTimeFormatter.ofPattern("EEEE, d MMMM")
@Composable fun HistoryScreen(ui: Ui, nav: Nav, does: Does, insets: PaddingValues) {
    val c = Look.colors; var sure by remember { mutableStateOf(false) }; val zone = ZoneId.systemDefault()
    val days = remember(ui.history) { ui.history.sortedByDescending { it.at }.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() } }
    Page("History", nav, insets, end = { if (ui.history.isNotEmpty()) IconBtn(Icons.trash, "Delete all") { sure = !sure } }) {
        if (sure) Card(Modifier.fillMaxWidth().padding(horizontal = 14.dp), pad = PaddingValues(18.dp)) {
            Txt("Delete every past conversation?", Type.head); Txt("This cannot be undone.", Type.body, c.soft, Modifier.padding(top = 2.dp, bottom = 14.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Btn("Keep them", modifier = Modifier.weight(1f), main = false, small = true) { sure = false }; Btn("Delete all", modifier = Modifier.weight(1f), small = true) { does.clearHistory(); sure = false } }
        }
        if (ui.history.isEmpty()) Column(Modifier.fillMaxWidth().padding(24.dp)) {
            Txt(if (ui.prefs.log) "Nothing here yet" else "History is off", Type.title); Txt((if (ui.prefs.log) "What is said from now on" else "Turn it on, and what is said from then on") + " is kept here as text, only on this phone. Sound is never saved.", Type.body, c.soft, Modifier.padding(top = 8.dp, bottom = 18.dp))
            if (!ui.prefs.log) Btn("Turn it on") { does.prefs { it.copy(log = true) } }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 24.dp + insets.calculateBottomPadding())) {
            for ((d, lines) in days) {
                item(key = "$d") { val today = LocalDate.now(zone); Txt(when (d) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> d.format(day) }, Type.label, c.soft, Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp)) }
                items(lines, key = { "${it.at}-${it.id}" }) { l ->
                    val me = l.who == Who.Me
                    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(20.dp)).background(if (me) c.you else c.card).padding(horizontal = 18.dp, vertical = 12.dp)) {
                        val mine = if (me) l.heard else l.said; val theirs = if (me) l.said else l.heard
                        Row { Txt(if (me) "You" else "Them", Type.tiny, if (me) c.onYouSoft else c.soft, Modifier.weight(1f)); Txt(Instant.ofEpochMilli(l.at).atZone(zone).format(clock).lowercase(), Type.tiny, if (me) c.onYouSoft else c.soft) }
                        Txt(mine, Type.body.copy(fontWeight = Type.label.fontWeight), if (me) c.onYou else c.ink, Modifier.padding(top = 3.dp), Lang.ofScript(mine) ?: ui.prefs.read)
                        if (theirs.isNotBlank()) Txt(theirs, Type.body, if (me) c.onYouSoft else c.soft, Modifier.padding(top = 1.dp), Lang.ofScript(theirs) ?: ui.prefs.theirs)
                    }
                }
            }
        }
    }
}
