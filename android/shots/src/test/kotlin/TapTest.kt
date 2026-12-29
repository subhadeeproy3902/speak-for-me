package io.github.subhadeeproy3902.speakforme.shots

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.subhadeeproy3902.speakforme.core.*
import io.github.subhadeeproy3902.speakforme.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Presses the buttons of the real screens and looks at what the app is asked to do. */
@OptIn(ExperimentalTestApi::class)
class TapTest {
    private class Log(start: Ui) : Does {
        var ui by mutableStateOf(start); val did = ArrayList<String>(); private fun note(s: String) { did += s }
        override fun side(who: Who?) { note("side $who"); ui = ui.copy(talk = ui.talk.copy(only = who)) }
        override fun mic() = note("mic"); override fun hold(down: Boolean) = note("hold $down"); override fun hush() = note("hush")
        override fun say(line: Line) = note("say ${line.id}"); override fun hear(line: Line) = note("hear ${line.id}"); override fun copy(text: String) = note("copy $text")
        override fun phrase(p: Phrase) = note("phrase ${p.en}"); override fun reply(p: Phrase) = note("reply ${p.en}"); override fun forget(p: Phrase) = note("forget ${p.en}")
        override fun type(text: String) { note("type $text"); ui = ui.copy(typed = ui.typed.copy(text = text)) }
        override fun turn() = note("turn"); override fun turnUp() = note("turnUp"); override fun sayTyped() = note("sayTyped"); override fun saveTyped() = note("saveTyped")
        override fun photo(gallery: Boolean) = note("photo $gallery"); override fun prefs(change: (Prefs) -> Prefs) { ui = ui.copy(prefs = change(ui.prefs)) }
        override fun key(text: String) = note("key $text"); override fun fix(need: Need) = note("fix $need"); override fun pack(id: String, get: Boolean) = note("pack $id $get")
        override fun sample(voice: String) = note("sample $voice"); override fun clearHistory() = note("clearHistory"); override fun check() = note("check"); override fun link(url: String) = note("link $url")
        override fun paste() = "AIzaSyA-pasted-from-the-clipboard"
    }
    private fun on(ui: Ui, place: Place = Place.Talk, w: Int = 412, h: Int = 892, text: Float = 1f, dark: Boolean = false, prepare: (Nav) -> Unit = {}, job: ComposeUiTest.(Log, Nav) -> Unit) = runDesktopComposeUiTest(w, h) {
        val log = Log(ui); val nav = Nav().also { it.go(place) }.also(prepare)
        setContent { CompositionLocalProvider(LocalDensity provides Density(1f, text)) { Look(dark, faces) { App(log.ui, { .5f }, nav, log, PaddingValues(top = 30.dp, bottom = 16.dp)) } } }
        waitForIdle(); job(log, nav)
    }
    private fun ComposeUiTest.text(t: String, part: Boolean = false) = onNodeWithText(t, substring = part)
    private fun ComposeUiTest.icon(t: String) = onNodeWithContentDescription(t)
    private val phone = Phone(packs = packs()); private val line3 = TalkState(Phase.Listening, talkEn)

    @Test fun theMainButton() = on(Ui(phone = phone)) { log, _ ->
        icon("Start listening").performClick(); assertEquals(listOf("mic"), log.did); log.did.clear()
        log.ui = log.ui.copy(talk = TalkState(Phase.Listening)); waitForIdle()
        icon("Listening. Tap to pause").performTouchInput { down(center) }; mainClock.advanceTimeBy(500); assertEquals(listOf("hold true"), log.did)
        icon("Listening. Tap to pause").performTouchInput { up() }; waitForIdle(); assertEquals(listOf("hold true", "hold false"), log.did); log.did.clear()
        icon("Listening. Tap to pause").performClick(); assertEquals(listOf("mic"), log.did); log.did.clear()
        log.ui = log.ui.copy(talk = TalkState(Phase.Speaking)); waitForIdle(); icon("Stop speaking").performClick(); assertEquals(listOf("hush"), log.did)
    }

    @Test fun readingAConversation() = on(Ui(line3, phone = phone)) { log, nav ->
        text("It will be 120 rupees. There is a lot of traffic now.").assertIsDisplayed(); text("₹120").assertIsDisplayed()
        text("നൂറ്റി ഇരുപത് രൂപ ആകും. ഇപ്പോൾ നല്ല ട്രാഫിക് ആണ്.").assertIsDisplayed(); onNodeWithText("noot", substring = true, ignoreCase = true).assertExists()
        text("Say again").performClick(); text("Their voice").performClick(); icon("Copy").performClick(); assertEquals(listOf("say 3", "hear 3", "copy It will be 120 rupees. There is a lot of traffic now."), log.did); log.did.clear()
        text("Infopark, please. How much will it be?").performClick(); waitForIdle(); text("They hear: To Infopark. How much will it be?").assertIsDisplayed()
        onAllNodesWithText("Say again").onFirst().performClick(); assertEquals(listOf("say 2"), log.did); text("Show").performClick(); waitForIdle(); assertEquals(Place.Show, nav.here)
        text("ഇൻഫോപാർക്കിലേക്ക്. എത്രയാകും?").assertIsDisplayed(); text("Turn around").performClick(); waitForIdle(); text("Turn back").assertExists(); icon("Close").performClick(); waitForIdle(); assertEquals(Place.Talk, nav.here)
    }

    @Test fun thePhoneTellsMe() = on(Ui(TalkState(Phase.Speaking, listOf(told(1, "മുറി ഉണ്ട്.", "ঘর আছে।"))), Prefs(read = Lang.Bn), phone)) { log, _ ->
        text("Telling you in Bengali").assertIsDisplayed(); text("Speaking Bengali").assertIsDisplayed(); icon("Stop speaking").performClick(); assertEquals(listOf("hush"), log.did)
        log.ui = log.ui.copy(talk = TalkState(Phase.Speaking, listOf(them(1, "മുറി ഉണ്ട്.", "ঘর আছে।"), me(2, "ভালো", "നല്ലത്", voice = Voice.Speaking)))); waitForIdle(); text("Speaking Malayalam").assertIsDisplayed()
        icon("Tell me in Bengali: on").performClick(); waitForIdle(); assertFalse(log.ui.prefs.aloud); text("Read only").assertIsDisplayed(); icon("Tell me in Bengali: off").performClick(); waitForIdle(); assertTrue(log.ui.prefs.aloud); text("Hear it").assertIsDisplayed()
    }

    /** Swap: who speaks stands on the left, who listens on the right. */
    @Test fun swap() = on(Ui(line3, Prefs(read = Lang.Bn), phone)) { log, _ ->
        fun left(t: String) = onAllNodesWithText(t).onFirst().fetchSemanticsNode().positionInRoot.x
        assertTrue(left("Malayalam") < left("বাংলা")); icon("Swap: I am speaking").performClick(); waitForIdle(); assertEquals(listOf("side Me"), log.did); assertTrue(left("বাংলা") < left("Malayalam")); text("Listening to you").assertIsDisplayed(); text("Only you are speaking now, in Bengali.").assertIsDisplayed()
        // Twice is back to normal. It used to lock the app to the other side, and then nothing I said was translated.
        icon("Swap back: listen to both").performClick(); waitForIdle(); assertTrue(left("Malayalam") < left("বাংলা")); assertEquals(listOf("side Me", "side null"), log.did); text("Listening").assertIsDisplayed(); text("Both").assertDoesNotExist()
        icon("Swap: I am speaking").performClick(); waitForIdle(); text("Both").performClick(); waitForIdle(); assertEquals("side null", log.did.last()); text("Listening").assertIsDisplayed()
    }

    @Test fun everyPriceIsShown() = on(Ui(TalkState(Phase.Listening, listOf(them(1, "മാസം എണ്ണായിരം രൂപ. അഡ്വാൻസ് ഇരുപതിനായിരം രൂപ.", "₹8,000 a month. The advance is ₹20,000."))), phone = phone)) { _, _ -> text("₹8,000").assertIsDisplayed(); text("₹20,000").assertIsDisplayed() }

    @Test fun anUnsureTranslationIsMarked() = on(Ui(TalkState(Phase.Listening, listOf(me(1, "The blue gate", "നീല ഗേറ്റ്", "Blue gate", Voice.Said, false))), phone = phone)) { log, _ -> text("I'm not sure this is right.").assertIsDisplayed(); text("Say again").performClick(); assertEquals(listOf("say 1"), log.did) }

    @Test fun quickAnswersAndLanguage() = on(Ui(line3, phone = phone)) { log, _ ->
        text(Phrases.quick[0].en).performClick(); assertEquals(listOf("reply ${Phrases.quick[0].en}"), log.did)
        for (l in listOf(Lang.Hi, Lang.Bn, Lang.En)) { icon("Your language: ${log.ui.prefs.read.english}").performClick(); waitForIdle(); text("You speak").assertIsDisplayed(); list(l).performClick(); waitForIdle(); assertEquals(Both(l, Lang.Ml), log.ui.prefs.both); text(Phrases.quick[0].text(l)).assertExists(); text("You speak").assertDoesNotExist() }
    }
    private fun ComposeUiTest.list(l: Lang) = onNode(hasText(l.english) and hasClickAction() and hasAnyAncestor(isPopup()))

    /** Both sides have a list, with all four languages. The same language on both sides is not possible: they swap. */
    @Test fun anyTwoLanguages() = on(Ui(phone = phone)) { log, _ ->
        icon("Their language: Malayalam").performClick(); waitForIdle(); text("They speak").assertIsDisplayed(); for (l in Lang.entries) list(l).assertIsDisplayed(); text("Swap").assertIsDisplayed()
        list(Lang.Bn).performClick(); waitForIdle(); assertEquals(Both(Lang.En, Lang.Bn), log.ui.prefs.both); text("Talk with anyone in Bengali").assertIsDisplayed(); text("They speak Bengali").assertIsDisplayed(); text("The phone says it in Bengali when you stop.").assertIsDisplayed()
        icon("Your language: English").performClick(); waitForIdle(); list(Lang.Hi).performClick(); waitForIdle(); assertEquals(Both(Lang.Hi, Lang.Bn), log.ui.prefs.both)
        icon("Your language: Hindi").performClick(); waitForIdle(); list(Lang.Bn).performClick(); waitForIdle(); assertEquals(Both(Lang.Bn, Lang.Hi), log.ui.prefs.both)
        icon("Their language: Hindi").performClick(); waitForIdle(); list(Lang.Bn).performClick(); waitForIdle(); assertEquals(Both(Lang.Hi, Lang.Bn), log.ui.prefs.both)
        // A conversation between Bengali and Hindi, without a word of Malayalam anywhere
        log.ui = Ui(TalkState(Phase.Speaking, listOf(them(1, "कमरा खाली है।", "ঘর খালি আছে।").copy(lang = Lang.Hi), me(2, "ভাড়া কত?", "किराया कितना है?", null, Voice.Speaking))), Prefs(read = Lang.Bn, theirs = Lang.Hi), phone); waitForIdle()
        text("Speaking Hindi").assertIsDisplayed(); text("Saying it in Hindi").assertIsDisplayed(); text("किराया कितना है?").assertIsDisplayed(); onAllNodesWithText("Malayalam", substring = true).assertCountEquals(0)
    }
    @Test fun pagesForAnotherLanguage() {
        val ui = Ui(prefs = Prefs(read = Lang.En, theirs = Lang.Bn), phone = phone, typed = Typed(to = Lang.Bn))
        on(ui, Place.Phrases) { log, nav -> val p = Phrases.to(Lang.Bn)[0]; text(p.bn).assertExists(); onAllNodesWithText(p.en).onFirst().performClick(); assertEquals("phrase ${p.en}", log.did.last()); onAllNodesWithContentDescription("Show it big").onFirst().performClick(); waitForIdle(); assertEquals(p.bn, nav.showing!!.first) }
        on(ui, Place.Type) { log, _ -> icon("Type in English").performTextInput("Where is the bus?"); log.ui = log.ui.copy(typed = Typed("Where is the bus?", to = Lang.Bn, out = "বাস কোথায়?")); waitForIdle(); text("বাস কোথায়?").assertIsDisplayed(); icon("Save to phrases").performClick(); assertEquals("saveTyped", log.did.last()); onAllNodesWithText("Malayalam", substring = true).assertCountEquals(0) }
        on(ui, Place.Face) { log, _ -> log.ui = log.ui.copy(talk = TalkState(Phase.Listening)); waitForIdle(); text("বাংলায় কথা বলুন").assertExists(); text("Talk in English").assertExists() }
        on(ui, Place.Settings) { _, _ -> text("Show the Bengali").assertExists(); text("Show it in English letters").assertDoesNotExist() }
    }

    @Test fun everyPageAndBack() = on(Ui(line3, phone = phone)) { _, nav ->
        for ((t, p) in listOf("Type" to Place.Type, "Photo" to Place.Photo, "Phrases" to Place.Phrases, "History" to Place.History)) { text(t).performClick(); waitForIdle(); assertEquals(p, nav.here); icon("Back").performClick(); waitForIdle(); assertEquals(Place.Talk, nav.here) }
        icon("Face to face").performClick(); waitForIdle(); assertEquals(Place.Face, nav.here); icon("Close face to face").performClick(); waitForIdle()
        icon("Settings").performClick(); waitForIdle(); assertEquals(Place.Settings, nav.here)
        for ((t, p) in listOf("Voice" to Place.Voice, "Google key" to Place.Key, "Translator" to Place.Offline, "Test the app" to Place.Check, "Phone setup" to Place.Setup, "About and licences" to Place.About)) { text(t).performScrollTo().performClick(); waitForIdle(); assertEquals(p, nav.here); icon("Back").performClick(); waitForIdle(); assertEquals(Place.Settings, nav.here) }
    }

    @Test fun everySwitch() = on(Ui(phone = phone), Place.Settings) { log, _ ->
        fun flip(t: String, get: (Prefs) -> Boolean) { val a = get(log.ui.prefs); text(t).performScrollTo().performClick(); waitForIdle(); assertEquals(t, !a, get(log.ui.prefs)) }
        flip("Speak for me automatically") { it.auto }; flip("Show the Malayalam") { it.original }; flip("Show it in English letters") { it.manglish }; flip("Tell me in English") { it.aloud }; flip("Keep running in the background") { it.keep }
        text("Show translations over other apps").performScrollTo().performClick(); assertEquals(listOf("fix Overlay"), log.did); assertFalse(log.ui.prefs.captions)
        log.ui = log.ui.copy(phone = phone.copy(overlay = true)); waitForIdle(); flip("Show translations over other apps") { it.captions }
        for (p in Pace.entries) { text(p.title).performScrollTo().performClick(); waitForIdle(); assertEquals(p, log.ui.prefs.pace) }
        for (p in Shade.entries) { text(p.title).performScrollTo().performClick(); waitForIdle(); assertEquals(p, log.ui.prefs.shade) }
        onAllNodesWithText("हिन्दी").onFirst().performScrollTo().performClick(); waitForIdle(); assertEquals(Both(Lang.Hi, Lang.Ml), log.ui.prefs.both); onAllNodesWithText("বাংলা").onLast().performScrollTo().performClick(); waitForIdle(); assertEquals(Both(Lang.Hi, Lang.Bn), log.ui.prefs.both)
    }

    @Test fun typing() = on(Ui(phone = phone), Place.Type) { log, nav ->
        icon("Type in English, Hindi or Bengali").performTextInput("Where is the bus?"); assertEquals("type Where is the bus?", log.did.last())
        log.ui = log.ui.copy(typed = Typed("Where is the bus?", out = "ബസ് എവിടെയാണ്?", means = "Where is the bus?", sure = false)); waitForIdle(); text("I'm not sure this is right. Try shorter, simpler words.").assertExists()
        text("Say it").performClick(); icon("Copy").performClick(); icon("Save to phrases").performClick(); assertEquals(listOf("sayTyped", "copy ബസ് എവിടെയാണ്?", "saveTyped"), log.did.takeLast(3))
        onNode(hasClickAction() and hasText("Malayalam") and hasText("English")).performClick(); assertEquals("turn", log.did.last())
        text("Show").performClick(); waitForIdle(); assertEquals(Place.Show, nav.here); icon("Close").performClick(); waitForIdle(); text("Clear").performClick(); assertEquals("type ", log.did.last())
        waitForIdle(); text("Paste").performClick(); assertTrue(log.did.last().startsWith("type AIza"))
    }

    @Test fun phrasesAndHelp() = on(Ui(phone = phone), Place.Phrases) { log, nav ->
        val p = Phrases.all.first { it.group == Phrase.Group.Talk }; onAllNodesWithText(p.en).onFirst().performClick(); assertEquals("phrase ${p.en}", log.did.last())
        text("Help").performScrollTo().performClick(); waitForIdle(); text("Emergency 112").performClick(); text("Ambulance 108").performClick(); assertEquals(listOf("link tel:112", "link tel:108"), log.did.takeLast(2))
        icon("Search").performTextInput("doctor"); waitForIdle(); assertTrue(onAllNodesWithText("doctor", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
        icon("Search").performTextReplacement("purple elephant"); waitForIdle(); text("Translate", true).performClick(); waitForIdle(); assertEquals("type purple elephant", log.did.last()); assertEquals(Place.Type, nav.here)
    }

    @Test fun historyIsOffUntilAsked() = on(Ui(phone = phone), Place.History) { log, _ ->
        text("History is off").assertIsDisplayed(); text("Turn it on").performClick(); waitForIdle(); assertTrue(log.ui.prefs.log); text("Nothing here yet").assertIsDisplayed(); onAllNodesWithText("Turn it on").assertCountEquals(0)
    }

    @Test fun deletingHistoryAsksFirst() = on(Ui(history = talkEn, phone = phone), Place.History) { log, _ ->
        icon("Delete all").performClick(); waitForIdle(); assertTrue(log.did.isEmpty()); text("Keep them").performClick(); waitForIdle(); assertTrue(log.did.isEmpty()); onAllNodesWithText("Delete all").assertCountEquals(0)
        icon("Delete all").performClick(); waitForIdle(); text("Delete all").performClick(); assertEquals(listOf("clearHistory"), log.did)
    }

    @Test fun addingTheKey() = on(Ui(phone = phone.copy(key = false)), Place.Key) { log, _ ->
        text("Open Google AI Studio").performClick(); assertEquals("link https://aistudio.google.com/apikey", log.did.last()); text("Save and test").performScrollTo().performClick(); assertEquals(1, log.did.size)      // nothing to save yet
        text("Paste").performClick(); waitForIdle(); text("Save and test").performClick(); assertEquals("key AIzaSyA-pasted-from-the-clipboard", log.did.last())
        log.ui = log.ui.copy(key = KeyTry(problem = "Google does not know this key. Copy all of it and paste again.")); waitForIdle(); text("Google does not know this key. Copy all of it and paste again.").assertExists()
    }

    @Test fun downloadsAndSetup() {
        on(Ui(phone = phone), Place.Offline) { log, _ -> icon("Download Hearing").performClick(); log.ui = log.ui.copy(phone = phone.copy(packs = packs(loading = true))); waitForIdle(); icon("Stop the download").performClick(); log.ui = log.ui.copy(phone = phone.copy(packs = packs(done = true))); waitForIdle(); icon("Delete Hearing").performClick(); assertEquals(listOf("pack hear true", "pack hear false", "pack hear false"), log.did); text("Never use the internet").performClick(); assertTrue(log.ui.prefs.offlineOnly) }
        on(Ui(phone = Phone(mic = false, key = false, voice = false, battery = false, notify = false, xiaomi = true, packs = packs())), Place.Setup) { log, nav ->
            text("Finish the two steps first").performScrollTo().performClick(); assertTrue(log.did.isEmpty()); for ((t, n) in listOf("Microphone" to Need.Mic, "Stay awake" to Need.Battery, "Pause button in notifications" to Need.Notify, "Malayalam voice for offline" to Need.Voice, "Autostart" to Need.Autostart)) { text(t).performScrollTo().performClick(); assertEquals("fix $n", log.did.last()) }
            log.ui = log.ui.copy(phone = phone); waitForIdle(); text("Start talking").performScrollTo().performClick(); waitForIdle(); assertEquals("mic", log.did.last()); assertEquals(Place.Talk, nav.here)
        }
        on(Ui(phone = phone), Place.Voice) { log, _ -> text("From Kerala for Malayalam, from Bengal for Bengali").assertIsDisplayed(); assertEquals("Phone", log.ui.prefs.voice); icon("Hear Leda").performClick(); assertEquals("sample Leda", log.did.last()); text("Leda").performClick(); assertEquals("Leda", log.ui.prefs.voice); for (man in listOf("Charon", "Puck", "Orus", "Achird", "My own voice")) text(man).assertDoesNotExist() }
        on(Ui(phone = phone), Place.Check) { log, _ -> text("Start the test").performClick(); assertEquals(listOf("check"), log.did) }
        on(Ui(phone = phone), Place.Photo) { log, _ -> text("Take a photo").performClick(); text("Gallery").performClick(); assertEquals(listOf("photo false", "photo true"), log.did) }
    }

    @Test fun whatIsWrongIsSaid() {
        fun says(ui: Ui, words: String, button: String?, then: (Log, Nav) -> Unit = { _, _ -> }) = on(ui) { log, nav -> text(words).assertIsDisplayed(); if (button != null) text(button).performClick(); waitForIdle(); then(log, nav) }
        says(Ui(phone = phone.copy(mic = false)), "The app needs the microphone to hear.", "Allow") { l, _ -> assertEquals(listOf("fix Mic"), l.did) }
        says(Ui(phone = phone.copy(key = false)), "One step left before it can translate.", "Set up") { _, n -> assertEquals(Place.Setup, n.here) }
        says(Ui(line3.copy(trouble = Trouble.BadKey), phone = phone), "Google did not accept your key.", "Check it") { _, n -> assertEquals(Place.Key, n.here) }
        says(Ui(line3.copy(trouble = Trouble.NoInternet), phone = phone), "No internet. Phrases and typing still work.", null); says(Ui(line3.copy(trouble = Trouble.NoInternet), phone = phone.copy(packs = packs(done = true))), "No internet. The phone translates on its own.", null)
        says(Ui(line3.copy(trouble = Trouble.NoInternet), Prefs(read = Lang.Hi), phone), "No internet. The phrases still work.", null)
        says(Ui(line3.copy(trouble = Trouble.Limit), phone = phone), "Google says: too many requests. Try again in a minute.", null); says(Ui(line3.copy(missed = true), phone = phone), "I didn't catch that. Please say it once more.", null); says(Ui(line3.copy(missed = true, drowned = true), phone = phone), "It is loud here. Hold the phone close to whoever is speaking.", null)
        says(Ui(line3.copy(phase = Phase.Off), phone = phone.copy(call = true)), "You are on a call. It listens again when the call ends.", null)
        says(Ui(line3, phone = phone.copy(blocked = true)), "Another app is using the microphone.", null); says(Ui(line3, phone = phone.copy(mute = true)), "The sound is low. They may not hear the phone.", "Turn up") { l, _ -> assertEquals(listOf("turnUp"), l.did) }
    }

    // ------------------------------------------------ every screen, also on a small phone with big letters

    private fun ComposeUiTest.look(name: String, wrong: ArrayList<String>) {
        fun name(n: SemanticsNode) = (n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").take(40)
        for (n in onAllNodes(hasClickAction()).fetchSemanticsNodes()) { if (n.size.width < 40 || n.size.height < 40) wrong += "$name: \"${name(n)}\" is only ${n.size.width}x${n.size.height}"; if (name(n).isBlank()) wrong += "$name: a button without a name at ${n.positionInRoot}" }
        for (n in onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) { val r = ArrayList<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(r); r.firstOrNull()?.let { if (it.didOverflowHeight || it.multiParagraph.didExceedMaxLines || it.isLineEllipsized(it.lineCount - 1)) wrong += "$name: \"${name(n)}\" is cut off" } }
    }
    private fun every(w: Int, h: Int, text: Float, dark: Boolean) { val wrong = ArrayList<String>(); for (s in shots) on(s.ui, s.place, w, h, text, dark, s.prepare) { _, _ -> look(s.name, wrong) }; assertTrue(wrong.joinToString("\n", "\n"), wrong.isEmpty()) }
    @Test fun everyScreen() = every(412, 892, 1f, false)
    @Test fun everyScreenOnASmallPhoneWithBigLetters() = every(360, 640, 1.3f, true)
}
