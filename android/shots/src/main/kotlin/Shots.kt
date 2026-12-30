package io.github.subhadeeproy3902.speakforme.shots

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.subhadeeproy3902.speakforme.core.*
import io.github.subhadeeproy3902.speakforme.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

private val dir = File("../design/fonts")
private val weights = listOf(400, 450, 500, 550, 600, 700)
fun family(file: String) = FontFamily(weights.map { Font(File(dir, file), FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
val faces = Faces(family("Onest.ttf"), family("AnekMalayalam.ttf"), family("AnekDevanagari.ttf"), family("AnekBangla.ttf"))

private const val T0 = 1_798_452_000_000L
fun them(id: Long, ml: String, mine: String, live: Boolean = false) = Line(id, Who.Them, T0 + id * 40_000, ml, mine, Lang.Ml, live)
fun told(id: Long, ml: String, mine: String) = them(id, ml, mine).copy(voice = Voice.Speaking, waited = 830)
fun me(id: Long, mine: String, ml: String, means: String? = mine, voice: Voice = Voice.Said, sure: Boolean = true) = Line(id, Who.Me, T0 + id * 40_000, mine, ml, Lang.ofScript(mine), false, voice, 610, means, sure)

val talkEn = listOf(
    them(1, "എവിടെ പോകണം?", "Where do you want to go?"),
    me(2, "Infopark, please. How much will it be?", "ഇൻഫോപാർക്കിലേക്ക്. എത്രയാകും?", "To Infopark. How much will it be?"),
    them(3, "നൂറ്റി ഇരുപത് രൂപ ആകും. ഇപ്പോൾ നല്ല ട്രാഫിക് ആണ്.", "It will be 120 rupees. There is a lot of traffic now."),
)
fun packs(done: Boolean = false, loading: Boolean = false, wait: Wait? = null, failed: Boolean = false) = listOf(
    Pack("hear", "Hearing", "Understands Malayalam, Bengali, Hindi and English.", 502, done, if (loading) .42f else null, failed, wait), Pack("indic", "Malayalam, Bengali, Hindi", "Translates between them.", 337, done), Pack("english", "English", "Translates to and from English.", 524, done, if (loading) 0f else null, false, wait),
)
private val phone = Phone(packs = packs(done = true)); private val new = Phone(mic = false, battery = false, notify = false, packs = packs())
private val on = TalkState(Phase.Listening, talkEn)

class Shot(val name: String, val place: Place, val ui: Ui, val dark: Boolean = false, val w: Int = 412, val h: Int = 892, val text: Float = 1f, val level: Float = .55f, /** Pressed before the picture is taken, in dp. */ val tap: Offset? = null, val prepare: (Nav) -> Unit = {})

val shots = listOf(
    Shot("01-start", Place.Talk, Ui(phone = phone)),
    Shot("02-they-speak", Place.Talk, Ui(on.copy(phase = Phase.Hearing, lines = listOf(them(1, "നിങ്ങൾ എവിടെ നിന്നാണ് വരുന്നത്", "Where are you coming from", live = true))), phone = phone)),
    Shot("03-conversation", Place.Talk, Ui(on, phone = phone)),
    Shot("04-phone-speaks", Place.Talk, Ui(on.copy(phase = Phase.Speaking, lines = talkEn + me(4, "That's okay. Please go by the meter.", "സാരമില്ല. മീറ്റർ ഇട്ട് പോകാമോ?", null, Voice.Speaking)), phone = phone)),
    Shot("05-hindi", Place.Talk, Ui(on.copy(lines = listOf(me(1, "यह कमरा कितने का है?", "ഈ മുറിക്ക് എത്രയാ വാടക?", "इस कमरे का किराया कितना है?"), them(2, "മാസം എണ്ണായിരം രൂപ. അഡ്വാൻസ് ഇരുപതിനായിരം.", "महीने के ₹8,000। एडवांस ₹20,000।"))), Prefs(read = Lang.Hi), phone)),
    Shot("06-bengali", Place.Talk, Ui(on.copy(lines = listOf(me(1, "এই বাস কি আলুভা যায়?", "ഈ ബസ് ആലുവയ്ക്ക് പോകുമോ?", "এই বাস কি আলুভা যাবে?"), them(2, "ഇല്ല, അടുത്ത ബസ് പോകും. അഞ്ച് മിനിറ്റ് കാത്തിരിക്കൂ.", "না, পরের বাসটা যাবে। পাঁচ মিনিট অপেক্ষা করুন।"))), Prefs(read = Lang.Bn), phone)),
    Shot("06b-tells-you", Place.Talk, Ui(on.copy(phase = Phase.Speaking, lines = listOf(me(1, "আমি একটা ঘর ভাড়া নিতে চাই।", "എനിക്ക് ഒരു മുറി വാടകയ്ക്ക് വേണം.", "আমি একটা ঘর ভাড়া নিতে চাই।"), told(2, "മുറി ഉണ്ട്. മാസം എണ്ണായിരം രൂപയാണ് വാടക.", "ঘর আছে। মাসে ভাড়া ₹8,000।"))), Prefs(read = Lang.Bn), phone)),
    Shot("06c-read-only", Place.Talk, Ui(on, Prefs(aloud = false), phone)),
    Shot("06d-swapped", Place.Talk, Ui(on.copy(only = Who.Me, lines = listOf(me(1, "আমি একটা ঘর ভাড়া নিতে চাই।", "എനിക്ക് ഒരു മുറി വാടകയ്ക്ക് വേണം.", "আমি একটা ঘর ভাড়া নিতে চাই।"))), Prefs(read = Lang.Bn), phone)),
    Shot("06e-bengali-hindi", Place.Talk, Ui(on.copy(lines = listOf(me(1, "এই ঘরের ভাড়া কত?", "इस कमरे का किराया कितना है?", null), them(2, "महीने के आठ हज़ार रुपये, बिजली अलग।", "মাসে ₹8,000, বিদ্যুৎ আলাদা।").copy(lang = Lang.Hi))), Prefs(read = Lang.Bn, theirs = Lang.Hi), phone)),
    Shot("06f-english-bengali", Place.Talk, Ui(prefs = Prefs(read = Lang.En, theirs = Lang.Bn), phone = phone)),
    Shot("06g-choose-theirs", Place.Talk, Ui(on, phone = phone), tap = Offset(78f, 67f)),
    Shot("06h-choose-yours", Place.Talk, Ui(on, phone = phone), tap = Offset(248f, 67f)),
    Shot("07-face-to-face", Place.Face, Ui(on.copy(phase = Phase.Speaking, lines = talkEn.take(2)), phone = phone)),
    Shot("08-show", Place.Show, Ui(on, phone = phone)) { it.showing = "ഇവിടെ നിർത്തിയാൽ മതി" to "Stop here, please" },
    Shot("09-type", Place.Type, Ui(typed = Typed("Can you send someone to fix the fan today?", out = "ഇന്ന് ഫാൻ ശരിയാക്കാൻ ആരെയെങ്കിലും അയയ്ക്കാമോ?", means = "Can you send someone to fix the fan today?"), phone = phone)),
    Shot("11-phrases", Place.Phrases, Ui(phone = phone, playing = "കുറച്ച് പതുക്കെ പറയാമോ?")),
    Shot("12-history", Place.History, Ui(prefs = Prefs(log = true), phone = phone, history = talkEn)),
    Shot("13-settings", Place.Settings, Ui(phone = phone)),
    Shot("14-welcome", Place.Hello, Ui(phone = new)),
    Shot("14b-languages", Place.Hello, Ui(prefs = Prefs(read = Lang.Bn), phone = new)) { it.hello = 1 },
    Shot("14c-microphone", Place.Hello, Ui(phone = new)) { it.hello = 2 },
    Shot("14d-download", Place.Hello, Ui(phone = new)) { it.hello = 3 },
    Shot("14e-downloading", Place.Hello, Ui(phone = new.copy(mic = true, packs = packs(loading = true)))) { it.hello = 3 },
    Shot("14f-mobile-data", Place.Hello, Ui(phone = new.copy(net = Net.Mobile))) { it.hello = 3 },
    Shot("14g-no-room", Place.Hello, Ui(phone = new.copy(roomMb = 900))) { it.hello = 3 },
    Shot("14h-voice", Place.Hello, Ui(phone = phone, playing = "ml")) { it.hello = 4 },
    Shot("14i-voice-missing", Place.Hello, Ui(phone = phone.copy(voice = false))) { it.hello = 4 },
    Shot("14j-keep-running", Place.Hello, Ui(phone = new.copy(xiaomi = true))) { it.hello = 5 },
    Shot("14k-ready", Place.Hello, Ui(phone = phone)) { it.hello = 6 },
    Shot("14l-almost-ready", Place.Hello, Ui(phone = new.copy(mic = true, packs = packs(loading = true)))) { it.hello = 6 },
    Shot("15-translator", Place.Offline, Ui(phone = phone)),
    Shot("16-offline", Place.Offline, Ui(phone = phone.copy(packs = packs(loading = true)))),
    Shot("17-get-ready", Place.Setup, Ui(phone = phone.copy(battery = false, packs = packs()))),
    Shot("18-test", Place.Check, Ui(phone = phone, steps = listOf(Step("Microphone", "Works", Step.State.Good), Step("Noticing speech", "It hears the voice, and notices the end of a sentence in 60 ms.", Step.State.Good), Step("Translating on the phone", "“Come at 9 am tomorrow” in 41 ms", Step.State.Good), Step("They speak, you read", "", Step.State.Run), Step("You speak, the phone answers", "", Step.State.Wait), Step("Malayalam voice on the phone", "", Step.State.Wait)))),
    Shot("19-dark", Place.Talk, Ui(on, phone = phone), dark = true),
    Shot("20-loading", Place.Talk, Ui(phone = phone.copy(packs = packs(loading = true)))),
    Shot("20b-no-voice", Place.Talk, Ui(on.copy(lines = talkEn.take(2)), phone = phone.copy(voice = false))),
    Shot("20c-english-letters", Place.Type, Ui(typed = Typed("nale rathri pathu manikku varumo", Lang.Ml, Lang.En, "Will you come tomorrow night at ten?", sure = false, read = "നാളെ രാത്രി പത്ത് മണിക്ക് വരുമോ"), phone = phone)),
    Shot("21-not-sure", Place.Talk, Ui(on.copy(lines = talkEn.take(1) + me(2, "The blue gate next to the temple", "അമ്പലത്തിനടുത്തുള്ള നീല ഗേറ്റ്", "The gate near the temple", Voice.Said, false)), phone = phone)),
    Shot("22-loud-place", Place.Talk, Ui(on.copy(drowned = true), phone = phone)),
    Shot("x-small-phone", Place.Talk, Ui(on, phone = phone), w = 360, h = 640, text = 1.3f),
    Shot("x-small-type", Place.Settings, Ui(phone = phone), w = 360, h = 640, text = 1.3f),
)

fun main(args: Array<String>) {
    val out = File("../design/snapshots").apply { mkdirs() }
    for (s in shots) if (args.isEmpty() || args.any { it in s.name }) {
        val nav = Nav(s.place).also(s.prepare); val scale = 2f
        val scene = ImageComposeScene((s.w * scale).toInt(), (s.h * scale).toInt(), Density(scale, s.text)) { Look(s.dark, faces) { App(s.ui, { s.level }, nav, object : Does {}, PaddingValues(top = 34.dp, bottom = 20.dp)) } }
        for (i in 0..40) scene.render(i * 33_000_000L).close()
        s.tap?.let { p -> scene.sendPointerEvent(PointerEventType.Press, p * scale); scene.render(1_350_000_000L).close(); scene.sendPointerEvent(PointerEventType.Release, p * scale); for (i in 1..12) scene.render(1_350_000_000L + i * 33_000_000L).close() }
        val img = scene.render(1_800_000_000L); File(out, "${s.name}.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes); img.close(); scene.close()
        println(s.name)
    }
}
