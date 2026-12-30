package io.github.subhadeeproy3902.speakforme.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.TalkState

enum class Pace(val title: String, val text: String, val fast: Int, val slow: Int) {
    Quick("Quick", "Answers almost at once. May cut in if you pause.", 350, 600),
    Normal("Normal", "Half a second after your last word. A little longer when you stop to think.", 500, 900),
    Patient("Patient", "Waits longer. Good if you stop to think.", 900, 1600),
}
enum class Shade(val title: String) { Phone("Automatic"), Light("Light"), Dark("Dark") }

/** What the person chose. Saved on the phone. */
@Immutable data class Prefs(
    /** What you speak and read. */ val read: Lang = Lang.En, /** What the people around you speak. */ val theirs: Lang = Lang.Ml,
    val auto: Boolean = true, val pace: Pace = Pace.Normal, /** Their words are said to you, not only shown. */ val aloud: Boolean = true,
    val original: Boolean = true, val manglish: Boolean = true, val captions: Boolean = false,
    val keep: Boolean = true, val shade: Shade = Shade.Phone, val saved: List<Phrase> = emptyList(),
    /** Keep what was said, as text. Off until somebody asks for it. */ val log: Boolean = false,
    /** The introduction was seen to the end. */ val met: Boolean = false, /** The big download may use mobile data too. */ val mobile: Boolean = false,
) {
    val both get() = Both(read, theirs)
    fun with(b: Both) = copy(read = b.mine, theirs = b.theirs)
}

/** What a download is waiting for. It goes on by itself. */
enum class Wait { Net, Wifi }
enum class Net { None, Mobile, Wifi }
/** A part of the translator that is downloaded once. */
@Immutable data class Pack(val id: String, val title: String, val text: String, val mb: Int, val done: Boolean = false, /** 0 to 1 while loading. */ val progress: Float? = null, val failed: Boolean = false, val wait: Wait? = null)

/** What this phone can do right now. */
@Immutable data class Phone(
    val mic: Boolean = true, /** There is a voice for their language, and one for yours. */ val voice: Boolean = true, val mine: Boolean = true, val battery: Boolean = true, val overlay: Boolean = false, val notify: Boolean = true,
    val earbuds: String? = null, val xiaomi: Boolean = false, val packs: List<Pack> = emptyList(), val version: String = "1.0",
    /** Another app has the microphone. */ val blocked: Boolean = false, /** The loudspeaker is almost off. */ val mute: Boolean = false, /** It waits until a phone call is over. */ val call: Boolean = false, /** The translator is being loaded into memory. */ val waking: Boolean = false, /** It could not be loaded. */ val broken: Boolean = false,
    val net: Net = Net.Wifi, /** Free space. */ val roomMb: Int = 100_000, /** So little memory that other apps have to make room. */ val small: Boolean = false,
) {
    fun has(pack: String) = packs.any { it.id == pack && it.done }
}
enum class Need { Mic, Voice, Battery, Autostart, Overlay, Notify }

@Immutable data class Typed(val text: String = "", val from: Lang = Lang.En, val to: Lang = Lang.Ml, val out: String = "", val busy: Boolean = false, val sure: Boolean = true, val means: String? = null, val speaking: Boolean = false, /** Malayalam in English letters: how the app read it. */ val read: String? = null, /** `out` is not a translation but tells why there is none. */ val failed: Boolean = false)
@Immutable data class Step(val title: String, val text: String, val state: State) { enum class State { Wait, Run, Good, Bad } }

@Immutable data class Ui(
    val talk: TalkState = TalkState(), val prefs: Prefs = Prefs(), val phone: Phone = Phone(), val typed: Typed = Typed(),
    val history: List<Line> = emptyList(), val steps: List<Step> = emptyList(), /** The phrase or voice being played. */ val playing: String? = null,
) {
    private val pair get() = if (Lang.En in prefs.both) "english" else "indic"
    /** What these two languages need. */ val needs get() = phone.packs.filter { it.id == "hear" || it.id == pair }
    /** The translator is on the phone. */
    val knows get() = phone.has("hear") && phone.has(pair)
    val ready get() = phone.mic && knows
    /** 0 to 1 while the translator is being downloaded. */
    val loading get() = needs.takeIf { l -> l.any { it.progress != null } }?.let { l -> (l.sumOf { p -> (if (p.done) 1.0 else p.progress?.toDouble() ?: 0.0) * p.mb } / l.sumOf { it.mb }).toFloat() }
    /** Megabytes that are still missing, and how much free space that takes: a translator is put together on the phone, and then it is there twice for a moment. */
    val missingMb get() = needs.filter { !it.done }.sumOf { it.mb * (1 - (it.progress ?: 0f)).toDouble() }.toInt()
    val roomNeeded get() = missingMb + 550
    /** English and Malayalam are built in, the rest comes with the download. */
    val typesAlone get() = phone.has(pair) || listOf(prefs.read, prefs.theirs).all { it == Lang.En || it == Lang.Ml }
}

enum class Place { Talk, Hello, Face, Show, Type, Phrases, History, Settings, Offline, Setup, Check, About }

/** Where the person is, and how to get back. */
class Nav(start: Place = Place.Talk) {
    private val stack = mutableStateListOf(start)
    val here get() = stack.last()
    var showing by mutableStateOf<Pair<String, String>?>(null)      // words to hold up, and what they mean
    /** The page of the introduction. */ var hello by mutableIntStateOf(0)
    fun hello(page: Int) { hello = page; go(Place.Hello) }
    fun go(p: Place) { if (here != p) stack += p }
    fun back(): Boolean { if (stack.size < 2) return false; stack.removeAt(stack.lastIndex); return true }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun show(words: String, means: String) { showing = words to means; go(Place.Show) }
}

/** Everything a screen can ask the app to do. */
interface Does {
    fun mic() {}
    fun hold(down: Boolean) {}
    fun hush() {}
    /** Only one side is speaking for now. Null: both, and the app finds out who. */
    fun side(who: io.github.subhadeeproy3902.speakforme.core.Who?) {}
    fun say(line: Line) {}
    fun hear(line: Line) {}
    fun copy(text: String) {}
    fun phrase(p: Phrase) {}
    /** A ready answer, said now and shown in the conversation. */
    fun reply(p: Phrase) {}
    fun type(text: String) {}
    /** Swaps the direction on the typing page. */
    fun turn() {}
    fun turnUp() {}
    fun sayTyped() {}
    fun saveTyped() {}
    fun forget(p: Phrase) {}
    fun prefs(change: (Prefs) -> Prefs) {}
    fun fix(need: Need) {}
    fun pack(id: String, get: Boolean) {}
    /** Downloads whatever the two languages need. */
    fun load() {}
    /** Loads the translator into memory once more. */
    fun again() {}
    /** Says hello in this language, to hear the voice. */
    fun sample(l: Lang) {}
    fun clearTalk() {}
    fun clearHistory() {}
    fun check() {}
    fun link(url: String) {}
    fun paste(): String? = null
}
