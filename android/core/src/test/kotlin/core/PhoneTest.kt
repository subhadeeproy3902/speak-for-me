package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.lang.ref.WeakReference
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.abs

/** The numbers handed to the speech models must be the same as in the original Python code. */
class SoundTest {
    /** On a real phone people a step away came in 15 dB too quiet, and Google left their words out. */
    @Test fun quietPeopleAreTurnedUp() {
        val dice = java.util.Random(5)
        fun db(a: ShortArray) = 10 * kotlin.math.log10(a.sumOf { it * it.toDouble() } / a.size + 1)
        fun run(voice: Double, hum: Double, seconds: Int = 8): Pair<Double, Double> {
            val n = Near(); val loud = ArrayList<Double>(); val calm = ArrayList<Double>()
            for (k in 0 until seconds * 31) {
                val talks = k % 62 in 20..60; val f = ShortArray(512) { (dice.nextGaussian() * hum + if (talks) voice * kotlin.math.sqrt(2.0) * kotlin.math.sin(it * .2) else 0.0).toInt().coerceIn(-32768, 32767).toShort() }; val o = n.of(f); if (k > 70) { if (talks) loud.add(db(o)) else calm.add(db(o)) }
            }
            return loud.average() to calm.average()
        }
        run(90.0, 3.0).let { (talk, hum) -> println("quiet voice: 39 dB -> $talk dB, the room $hum dB"); assertTrue("$talk", talk in 50.0..58.0); assertTrue("$hum", hum < 36) }
        run(2000.0, 3.0).let { (talk, _) -> assertTrue("loud stays: $talk", talk in 64.0..69.0) }
        run(400.0, 100.0).let { (_, hum) -> assertTrue("noise stays: $hum", hum < 42) }
        run(9000.0, 3.0).let { (talk, _) -> assertTrue("$talk", talk < 80) }
    }
    @Test fun googlesSilenceIsNotPlayed() {
        fun quiet(ms: Int) = ShortArray(24 * ms) { (it % 7).toShort() }
        fun loud(ms: Int) = ShortArray(24 * ms) { (if (it / 40 % 2 == 0) 4000 else -4000).toShort() }
        fun play(vararg parts: ShortArray): Int { val all = parts.reduce { a, b -> a + b }; val t = Tight(24_000); var i = 0; var n = 0; val dice = java.util.Random(7); while (i < all.size) { val k = minOf(all.size - i, 1 + dice.nextInt(3000)); n += t.of(all.copyOfRange(i, i + k)).size; i += k }; return n / 24 }
        assertEquals(0, play(quiet(5000)))
        assertTrue(play(quiet(1200), loud(1000), quiet(7000)) in 1040..1160)          // seconds of silence around the words are gone
        assertTrue(play(loud(500), quiet(200), loud(500)) in 1190..1230)              // a natural pause stays as it is
        assertTrue(play(loud(500), quiet(3000), loud(500)) in 1250..1340)             // a long one gets short
        val s = Sound(quiet(300) + loud(400) + quiet(900), 24_000).tight(); assertTrue(s.pcm.size / 24 in 440..520)
    }
    /** The phone should always speak with a woman's voice, and Android does not say which voice that is. */
    @Test fun aWomansVoiceIsHigher() {
        fun voice(hz: Int, rate: Int = 24_000) = Sound(ShortArray(rate) { i -> var s = 0.0; for (k in 1..8) s += kotlin.math.sin(2 * Math.PI * hz * k * i / rate) / k; (s * 5000 * (if (i / (rate / 5) % 2 == 0) 1.0 else .05)).toInt().toShort() }, rate)
        for (hz in listOf(95, 120, 150, 180, 210, 250, 300)) assertTrue("$hz: ${pitch(voice(hz))}", pitch(voice(hz)) in hz * 95 / 100..hz * 105 / 100)
        assertEquals(0, pitch(Sound(ShortArray(24_000), 24_000))); assertEquals(0, pitch(Sound(ShortArray(100), 24_000)))
        val people = System.getenv("KT_LAB")?.let { File("$it/flr/genders.txt") }?.takeIf { it.exists() } ?: return            // recordings of real people, when they are on this computer
        val found = people.readLines().map { it.split('\t') }.map { (f, g) -> g to pitch(Google.wav(File(f).readBytes())) }
        println("pitch of real people: " + found.groupBy({ it.first }, { it.second }).map { "${it.key} ${it.value.sorted()}" })
        assertTrue(found.count { (g, hz) -> (hz >= 165) == (g == "FEMALE") } >= found.size * 85 / 100)
    }
    private fun raw(n: String) = ByteBuffer.wrap(javaClass.getResourceAsStream("/$n")!!.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private val pcm = raw("malayalam.raw").asShortBuffer().let { b -> ShortArray(b.remaining()) { b[it] } }
    private fun compare(mine: FloatArray, ref: String, columns: Int, step: Int, allowed: Float) {
        val r = raw(ref).asFloatBuffer(); val n = (columns + step - 1) / step; assertEquals(80 * n, r.remaining()); var worst = 0f
        for (m in 0 until 80) for (t in 0 until n) worst = maxOf(worst, abs(mine[m * columns + t * step] - r[m * n + t])); println("$ref: biggest difference $worst"); assertTrue("$worst", worst < allowed)
    }
    @Test fun turnPicture() { val p = TurnPicture(); p.of(pcm); val t = System.nanoTime(); val x = p.of(pcm); println("turn picture: ${(System.nanoTime() - t) / 1_000_000} ms"); compare(x, "turn.ref", 800, 10, .002f) }
    @Test fun speechPicture() = compare(SpeechPicture().of(pcm), "speech.ref", pcm.size / 160, 5, .01f)
    @Test fun resampling() { val s = ShortArray(24000) { (8000 * kotlin.math.sin(2 * Math.PI * 440 * it / 24000)).toInt().toShort() }; val o = resample(s, 24000, 16000); assertEquals(16000, o.size); for (i in 100 until 15900) assertEquals(8000 * kotlin.math.sin(2 * Math.PI * 440 * i / 16000), o[i].toDouble(), 260.0) }
}

/** Offline text, with the real engine and the real language files when they are on this computer (KT_LAB). */
class WordsTest {
    private fun words(): Words {
        val lab = System.getenv("KT_LAB"); assumeTrue("no language files here", lab != null && File("$lab/bin/libtiny.so").exists()); System.load("$lab/bin/libtiny.so")
        fun map(f: String) = RandomAccessFile("../app/src/main/assets/text/$f", "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        val a = TinyEngine.open(map("mlen.bin"), map("mlen.spm"))!!; val b = TinyEngine.open(map("enml.bin"), map("enml.spm"))!!
        return Words { f, t -> if (f == Lang.Ml && t == Lang.En) a else if (f == Lang.En && t == Lang.Ml) b else null }
    }
    @Test fun englishOrMalayalamInEnglishLetters() {
        val en = Both(Lang.En, Lang.Ml); val bn = Both(Lang.Bn, Lang.Ml)
        for (t in listOf("I live near the temple. 24", "How much is this?", "water", "Please call the plumber tomorrow at 9", "Where is the bus stop", "I'm new here", "my room has no water", "Can you come on Monday", "don’t cut the hair")) assertTrue(t, Words.english(t))
        // Swap: the direction I choose stays, and the translation becomes the text
        Way().run { assertEquals(Lang.Ml, of("Where is the bus?", en)); assertEquals("ബസ് എവിടെയാണ്?", turn("Where is the bus?", "ബസ് എവിടെയാണ്?", Lang.Ml, en)); assertEquals(Lang.En, of("ബസ് എവിടെയാണ്?", en)) }
        Way().run { turn("", "", Lang.Ml, en); for (t in listOf("e", "evide", "evide pokunnu", "bus", "hello")) assertEquals(t, Lang.En, of(t, en)); turn("", "", Lang.En, en); for (t in listOf("evide", "hello")) assertEquals(t, Lang.Ml, of(t, en)) }
        Way().run { assertEquals(Lang.Ml, of("evide pokunnu", bn)); assertEquals("evide pokunnu", turn("evide pokunnu", "എവിടെ പോകുന്നു", Lang.Ml, bn)); assertEquals(Lang.Bn, of("evide pokunnu", bn)); assertEquals(Lang.Ml, of("বাস কোথায়?", bn)); assertEquals(Lang.Bn, of("ബസ് എവിടെ", bn)); assertEquals(Lang.Bn, of("evide", bn)); assertEquals(Lang.Ml, of("where is the bus", bn)) }
        // The other pairs. When they speak English, English letters are theirs, unless you swap: then they are your language in English letters.
        Both(Lang.En, Lang.Bn).let { b -> Way().run { assertEquals(Lang.Bn, of("Where is the bus?", b)); assertEquals(Lang.En, of("বাস কোথায়?", b)); assertEquals(Lang.Bn, of("I will come", b)) } }
        Both(Lang.Bn, Lang.En).let { b -> Way().run { assertEquals(Lang.Bn, of("Where is the bus?", b)); assertEquals(Lang.En, of("বাস কোথায়?", b)); assertEquals(Lang.Bn, of("ami jabo", b)); assertEquals("ami jabo", turn("ami jabo", "x", Lang.Bn, b)); assertEquals(Lang.En, of("ami jabo", b)) } }
        Both(Lang.Bn, Lang.Hi).let { b -> Way().run { assertEquals(Lang.Hi, of("বাস কোথায়?", b)); assertEquals(Lang.Bn, of("बस कहाँ है?", b)); assertEquals(Lang.Hi, of("where is the bus", b)); turn("", "", Lang.Hi, b); assertEquals(Lang.Bn, of("bas kahan hai", b)) } }
        Both(Lang.Ml, Lang.Hi).let { b -> Way().run { assertEquals(Lang.Hi, of("ബസ് എവിടെ", b)); assertEquals(Lang.Ml, of("बस कहाँ है?", b)) } }
        for (t in listOf("evide pokunnu", "bus eppo varum", "enikku oru room venam", "njan naale varam", "ithinu ethra roopa", "auto stand evide", "nale ravile 9 manikku varu", "chetta oru chaya", "sugamano", "", "24", "ബസ് എപ്പോൾ വരും?")) assertFalse(t, Words.english(t))
    }
    /** The release build drops Kotlin fields that nobody reads, so the engine has to hold on to its files by itself. Without that the app crashed on a real phone. */
    @Test fun theEngineHoldsOnToItsFiles() {
        words()
        fun map(f: String) = RandomAccessFile("../app/src/main/assets/text/$f", "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        fun open(): Pair<Long, List<WeakReference<Any>>> { val m = map("mlen.bin"); val v = map("mlen.spm"); return Native.open(m, m.capacity().toLong(), v, v.capacity().toLong()) to listOf(WeakReference(m), WeakReference(v)) }
        fun tidy() = repeat(10) { System.gc(); Thread.sleep(30) }
        val (engine, files) = open(); tidy()
        assertTrue("the files were let go while the engine still reads them", files.all { it.get() != null })
        assertTrue(Native.translate(engine, "നന്ദി".toByteArray(), 1, 1).isNotEmpty())
        Native.close(engine); tidy(); assertTrue("the files stay open for ever", files.all { it.get() == null })
        val e = TinyEngine.open(map("mlen.bin"), map("mlen.spm"))!!
        assertTrue(e.translate("നന്ദി", 1, 1).isNotEmpty()); e.close(); e.close(); assertTrue(e.translate("നന്ദി", 1, 1).isEmpty()); assertEquals(-99f, e.score("a", "b"))
    }
    @Test fun everydaySentences() {
        val w = words(); val lab = System.getenv("KT_LAB"); assumeTrue(File("$lab/mt/ml.txt").exists())
        for ((file, from, to) in listOf(Triple("ml.txt", Lang.Ml, Lang.En), Triple("en.txt", Lang.En, Lang.Ml))) for (l in File("$lab/mt/$file").readLines().filter { it.isNotBlank() }) { val o = w.translate(l, from, to)!!; println("${if (o.sure) "  " else "? "}$l  =>  ${o.text}${if (to == Lang.Ml) "  =>  " + w.translate(o.text, Lang.Ml, Lang.En)!!.text else ""}") }
    }
    @Test fun rules() {
        val w = words()
        assertEquals("ഇവിടെ നിർത്തിയാൽ മതി", w.translate("stop here please", Lang.En, Lang.Ml)!!.text); assertEquals("Do you have change?", w.translate("ചില്ലറ ഉണ്ടോ", Lang.Ml, Lang.En)!!.text)
        assertTrue("350" in w.translate("മുന്നൂറ്റി അമ്പത് രൂപ", Lang.Ml, Lang.En)!!.text); assertTrue("1500" in w.translate("I paid 1500 rupees yesterday.", Lang.En, Lang.Ml)!!.text.replace(",", ""))
        assertEquals("ഇവിടെ നിർത്തിയാൽ മതി", w.translate("यहाँ रोक दीजिए", Lang.Hi, Lang.Ml)!!.text); assertNull(w.translate("मैं कल आऊँगा", Lang.Hi, Lang.Ml)); println("gate: " + w.translate("The blue gate next to the temple", Lang.En, Lang.Ml))
        assertTrue("tomorrow" in w.translate("നാളെ രാവിലെ വരൂ", Lang.Ml, Lang.En)!!.text)
    }
    @Test fun dangerousMistakesAreNoticed() {
        assertTrue(Words.kept("I don't want a bag.", "എനിക്ക് ഒരു ബാഗ് വേണ്ട.")); assertFalse(Words.kept("I don't want a bag.", "എനിക്ക് ഒരു ബാഗ് വേണം.")); assertTrue(Words.kept("It is good.", "അത് നല്ലതാണ്."))
        assertTrue(Words.kept("ഇന്ന് കട ഇല്ല.", "There is no shop today.")); assertFalse(Words.kept("നാളെ വരില്ല.", "I will come tomorrow.")); assertFalse(Words.kept("നാളെ വരും.", "I will come.")); assertTrue(Words.kept("നല്ല ചായ എല്ലാവർക്കും.", "Good tea for everyone.")); assertTrue(Words.kept("വരുന്നില്ലേ?", "Are you coming?"))
        assertFalse(Words.kept("It costs 1500 rupees.", "അതിന് 500 രൂപ വിലവരും.")); assertTrue(Words.kept("₹8,000", "8000 രൂപ")); assertTrue(Words.kept("Wait 5 minutes.", "അഞ്ച് മിനിറ്റ് കാത്തിരിക്കുക."))
    }
    @Test fun withoutAnEngine() {
        val w = Words { _, _ -> null }; assertEquals("Thank you", w.translate("നന്ദി.", Lang.Ml, Lang.En)!!.text); assertNull(w.translate("something else", Lang.En, Lang.Ml))
        assertEquals("നിങ്ങൾ എവിടെ നിന്ന് വരുന്നു?", Words.polite("നീ എവിടെ നിന്ന് വരുന്നു?")); assertTrue(Words.rude("പൂറ്റിലേക്ക് പോകുക")); assertFalse(Words.rude("പുറത്തേക്ക് പോകുക"))
        assertEquals("Where is the bus?", Words.prepare("where is the bus", Lang.En)); assertEquals("ബസ് വരുമോ?", Words.prepare("ബസ് വരുമോ", Lang.Ml)); assertEquals("Fix the ceiling fan.", Words.prepare("fix the fan", Lang.En))
    }
}

/** The phone as interpreter, with made-up ears: every sample says which word is spoken, so nothing can get lost unnoticed. */
class PhoneTest {
    private class Desk(both: Both = Both(), slow: Long = 40, trust: Float = .9f, val words: List<String>, voice: suspend (String, Lang) -> Sound? = { t, _ -> Sound(ShortArray(t.length + 1000), 16000) }, stop: () -> Unit = {}, translate: (String, Lang, Lang) -> Words.Out? = { t, _, to -> Words.Out("[$t]", true) }) {
        val got = java.util.Collections.synchronizedList(ArrayList<Interpreter.Out>()); val scope = CoroutineScope(Job() + Dispatchers.Default); @Volatile var runs = 0; @Volatile var longest = 0; val asked = java.util.Collections.synchronizedList(ArrayList<Set<Lang>>()); val wrong = java.util.Collections.synchronizedList(ArrayList<Throwable>())
        val p = PhoneInterpreter(both, { pcm, langs -> runs++; longest = maxOf(longest, pcm.size); asked += langs; Thread.sleep(slow); val w = pcm.toList().filter { it > 0 }.let { l -> l.filterIndexed { i, v -> i == 0 || l[i - 1] != v } }; if (w.contains(99.toShort())) error("no memory"); Heard(w.joinToString(" ") { words[it - 1] }, trust, 0f, .5f) }, translate, voice, scope, Dispatchers.Default, { wrong += it }, stop) { got += it }
        inline fun <reified T> all() = got.toList().filterIsInstance<T>()
        /** Says word number k for so many milliseconds. */
        fun say(k: Int, ms: Int, id: Long = 1) { repeat(ms / 32) { p.audio(id, ShortArray(512) { k.toShort() }) } }
        suspend fun over() { val until = System.nanoTime() + 5_000_000_000; while (all<Interpreter.Out.Done>().isEmpty() && System.nanoTime() < until) delay(5); delay(30) }
        val said get() = all<Interpreter.Out.Said>().last().text
    }
    @Test fun theLettersTellWhoTalks() = runBlocking {
        for ((text, who, lang) in listOf(Triple("ഗേറ്റ് എപ്പോൾ അടയ്ക്കും", Who.Them, Lang.Ml), Triple("when do you close the gate", Who.Me, Lang.En), Triple("bus stop next junction ആണ്", Who.Them, Lang.Ml))) {
            val d = Desk(words = listOf(text)); d.p.begin(1, null); d.say(1, 1000); d.p.pause(1); delay(120); assertTrue("not before the end", d.all<Interpreter.Out.Turned>().isEmpty() && d.all<Interpreter.Out.Voice>().isEmpty()); d.p.end(1); d.over()
            assertEquals(who, d.all<Interpreter.Out.Turned>().single().who); assertEquals("[$text]", d.said); assertEquals(lang, d.all<Interpreter.Out.Heard>().last().lang); assertEquals(1, d.all<Interpreter.Out.Voice>().size); assertEquals(1, d.all<Interpreter.Out.Done>().size); assertEquals(1, d.runs); assertEquals(setOf(Lang.En, Lang.Ml), d.asked.single())
        }
    }
    @Test fun aChosenSideIsHeardInItsLanguageOnly() = runBlocking { val d = Desk(Both(Lang.Bn, Lang.Hi), words = listOf("hello")); d.p.begin(1, Who.Me); d.say(1, 800); d.p.pause(1); d.p.end(1); d.over(); assertEquals(setOf(Lang.Bn), d.asked.single()); assertEquals(Who.Me, d.all<Interpreter.Out.Turned>().single().who); assertEquals(Lang.Bn, d.all<Interpreter.Out.Heard>().last().lang) }
    @Test fun aSecondPauseHearsTheWholeSentence() = runBlocking {
        val d = Desk(slow = 80, words = listOf("one", "two")); d.p.begin(1, Who.Me); d.say(1, 1000); d.p.pause(1); delay(20); d.say(2, 1000); d.p.pause(1); d.p.end(1); d.over(); assertEquals("[one two]", d.said); assertEquals(1, d.all<Interpreter.Out.Voice>().size); assertEquals(1, d.all<Interpreter.Out.Done>().size)
    }
    @Test fun whatLiesBeforeAPauseIsKeptAndSaidOnce() = runBlocking {
        val voiced = java.util.Collections.synchronizedList(ArrayList<String>()); val d = Desk(words = listOf("one", "two", "three"), voice = { t, _ -> voiced += t; Sound(ShortArray(2000), 16000) }); d.p.begin(1, Who.Me)
        for (k in 1..3) { d.say(k, 3150); d.p.pause(1); delay(120) }; d.p.end(1); d.over()
        assertTrue("it never hears the same thing twice: ${d.longest}", d.longest <= 4000 * 16); assertEquals(3, d.runs); assertEquals(listOf("[one]", "[one.]", "[two]", "[two.]", "[three]").filter { it in voiced }, voiced.toList()); assertEquals("[one.] [two.] [three]", d.said); assertEquals(3, d.all<Interpreter.Out.Voice>().size)
    }
    @Test fun aLongSpeechWithoutAPauseLosesNothing() = runBlocking {
        val d = Desk(slow = 5, words = (1..60).map { "w$it" }); d.p.begin(1, Who.Them); for (k in 1..60) { d.say(k, 640); delay(3) }; d.p.pause(1); d.p.end(1); d.over()
        val heard = d.all<Interpreter.Out.Heard>().last().text.split(Regex("[ .,]+")); assertEquals("every word is there", (1..60).map { "w$it" }, heard.fold(ArrayList<String>()) { l, w -> if (l.lastOrNull() != w) l += w; l }); assertTrue("${d.longest}", d.longest <= 10 * 16000); assertEquals(1, d.all<Interpreter.Out.Done>().size); assertTrue(d.wrong.isEmpty())
    }
    @Test fun hearingThatTakesLongerThanTalkingLosesNothing() = runBlocking {
        val d = Desk(slow = 400, words = (1..12).map { "w$it" }); d.p.begin(1, Who.Them); for (k in 1..12) { d.say(k, 3500); d.p.pause(1); delay(60) }; d.p.end(1); d.over(); assertEquals((1..12).map { "w$it" }, d.all<Interpreter.Out.Heard>().last().text.split(Regex("[ .,]+")).fold(ArrayList<String>()) { l, w -> if (l.lastOrNull() != w) l += w; l })
    }
    @Test fun theFirstSentenceDoesNotWaitForTheOthers() = runBlocking {
        val d = Desk(words = listOf("one. two. three"), voice = { t, _ -> delay(if ("one" in t) 20 else 300); Sound(ShortArray(900), 16000) }); d.p.begin(1, Who.Me); d.say(1, 1000); d.p.pause(1); d.p.end(1); delay(200); assertEquals(1, d.all<Interpreter.Out.Voice>().size); assertTrue(d.all<Interpreter.Out.Done>().isEmpty())
        d.over(); val v = d.all<Interpreter.Out.Voice>(); assertEquals(3, v.size); assertEquals(listOf(900, 900 + 2560, 900 + 2560), v.map { it.pcm.size }); assertTrue(v.all { it.whole }); assertTrue(d.got.last() is Interpreter.Out.Done); assertEquals("[one.] [two.] [three]", d.said)
    }
    @Test fun noiseIsNotTranslated() = runBlocking {
        for ((trust, word) in listOf(.3f to "guess", .9f to "")) { val d = Desk(words = listOf(word), trust = trust); d.p.begin(1, null); d.say(1, 4000); d.p.pause(1); d.p.end(1); d.over(); assertEquals(1, d.got.size); assertTrue(d.got[0] is Interpreter.Out.Done) }
    }
    @Test fun aFaultEndsTheSentenceAndNotTheApp() = runBlocking {
        val d = Desk(words = List(99) { "one" }); d.p.begin(1, Who.Me); d.say(99, 500); d.p.pause(1); d.p.end(1); d.over(); assertEquals("no memory", d.wrong.single().message); assertEquals(1, d.got.size)
        val e = Desk(words = listOf("one. two"), translate = { t, _, _ -> if ("two" in t) error("broken") else Words.Out(t, true) }); e.p.begin(1, Who.Me); e.say(1, 500); e.p.pause(1); e.p.end(1); e.over(); assertEquals("what worked is still said", 1, e.all<Interpreter.Out.Voice>().size); assertEquals(1, e.all<Interpreter.Out.Done>().size)
        val f = Desk(words = listOf("one"), voice = { _, _ -> null }); f.p.begin(1, Who.Me); f.say(1, 500); f.p.pause(1); f.p.end(1); f.over(); assertEquals("[one]", f.said); assertEquals(1, f.all<Interpreter.Out.Done>().size)
        val g = Desk(words = listOf("one"), translate = { _, _, _ -> null }); g.p.begin(1, Who.Me); g.say(1, 500); g.p.pause(1); g.p.end(1); g.over(); assertEquals(1, g.all<Interpreter.Out.Done>().size); assertEquals("one", g.all<Interpreter.Out.Heard>().last().text)
    }
    /** While somebody goes on talking, the translation of the unfinished sentence only takes the processor away from listening. */
    @Test fun whatIsNoLongerWantedIsStopped() = runBlocking {
        val stopped = java.util.concurrent.atomic.AtomicInteger(); val d = Desk(slow = 10, words = listOf("one", "two"), stop = { stopped.incrementAndGet() }, translate = { t, _, _ -> val before = stopped.get(); val until = System.nanoTime() + (if ("two" in t) 20_000_000L else 3_000_000_000L); while (System.nanoTime() < until && stopped.get() == before) Thread.sleep(2); if (stopped.get() != before) null else Words.Out("[$t]", true) })
        val began = System.nanoTime(); d.p.begin(1, Who.Me); d.say(1, 1000); d.p.pause(1); delay(100); d.say(2, 1000); d.p.pause(1); d.p.end(1); d.over(); assertEquals("[one two]", d.said); assertEquals(1, stopped.get()); assertTrue(System.nanoTime() - began < 1_500_000_000)
    }
    @Test fun aStopThatWasMeantForSomebodyElseLosesNothing() = runBlocking { var n = 0; val d = Desk(words = listOf("one"), translate = { t, _, _ -> if (n++ == 0) Words.Out("", false) else Words.Out("[$t]", true) }); d.p.begin(1, Who.Me); d.say(1, 1000); d.p.pause(1); d.p.end(1); d.over(); assertEquals("[one]", d.said); assertEquals(1, d.all<Interpreter.Out.Voice>().size) }
    @Test fun aFinishedSentenceIsTranslatedOnce() = runBlocking {
        val asked = java.util.Collections.synchronizedList(ArrayList<String>()); val d = Desk(slow = 5, words = listOf("one. two. three", "four"), translate = { t, _, _ -> asked += t; Thread.sleep(60); Words.Out("[$t]", true) }); d.p.begin(1, Who.Me); d.say(1, 1000); d.p.pause(1); delay(100); d.say(2, 1000); d.p.pause(1); d.p.end(1); d.over()
        assertEquals("[one.] [two.] [three four]", d.said); assertEquals(1, asked.count { it == "one." }); assertEquals(1, asked.count { it == "two." })
    }
    /** On the phone, 29 December 2026: the second listening took two sentences for one. The first was said twice, and the second would never have been said. */
    @Test fun whatIsHeardDifferentlyTheSecondTimeIsSaidOnce() = runBlocking {
        for (wait in listOf(0L, 60, 150, 400)) {
            var n = 0; val d = Desk(slow = 100, words = List(9) { "x" }); val got = java.util.Collections.synchronizedList(ArrayList<Interpreter.Out>())
            val p = PhoneInterpreter(Both(), { _, _ -> Thread.sleep(120); Heard(if (n++ == 0) "we take eight." else "we take eight percent, you can stop", .9f) }, { t, _, _ -> Words.Out("[$t]", true) }, { _, _ -> Sound(ShortArray(900), 16000) }, d.scope, Dispatchers.Default) { got += it }
            p.begin(1, Who.Me); repeat(30) { p.audio(1, ShortArray(512) { 1 }) }; p.pause(1); delay(250); repeat(30) { p.audio(1, ShortArray(512) { 1 }) }; p.pause(1); delay(wait); p.end(1); while (got.none { it is Interpreter.Out.Done }) delay(5)
            assertEquals("[we take eight percent, you can stop]", got.filterIsInstance<Interpreter.Out.Said>().last().text); assertEquals(1, got.count { it is Interpreter.Out.Voice })
        }
    }
    /** In a loud market, 29 December 2026: "what is the commission?" was understood and shown, but with more of the crowd in it the second listening gave nothing, and the phone said nothing. */
    @Test fun whatWasUnderstoodOnceIsNotLost() = runBlocking {
        for ((later, rest, said) in listOf(Triple("", "", "[what is the commission]"), Triple("what", "tell me", "[what is the commission tell me]"), Triple("what is the commission please", "", "[what is the commission please]"))) {
            val got = java.util.Collections.synchronizedList(ArrayList<Interpreter.Out>()); val scope = CoroutineScope(Job() + Dispatchers.Default); var n = 0
            val p = PhoneInterpreter(Both(), { _, _ -> Thread.sleep(20); when (n++) { 0 -> Heard("what is the commission", .8f); 1 -> Heard(later, if (later.isEmpty()) .1f else .6f); else -> Heard(rest, .8f) } }, { t, _, _ -> Words.Out("[$t]", true) }, { _, _ -> Sound(ShortArray(900), 16000) }, scope, Dispatchers.Default) { got += it }
            p.begin(1, Who.Me); repeat(55) { p.audio(1, ShortArray(512) { 1 }) }; p.pause(1); delay(120); repeat(30) { p.audio(1, ShortArray(512) { 1 }) }; p.pause(1); p.end(1); while (got.none { it is Interpreter.Out.Done }) delay(5)
            assertEquals(said, got.filterIsInstance<Interpreter.Out.Said>().last().text); assertEquals(1, got.count { it is Interpreter.Out.Voice })
        }
    }
    /** On the phone, 29 December 2026: three sentences without a breath, and the answer began 3.3 seconds after the last word. */
    @Test fun whoeverTalksWithoutAPauseIsUnderstoodMeanwhile() = runBlocking {
        val got = java.util.Collections.synchronizedList(ArrayList<Interpreter.Out>()); val scope = CoroutineScope(Job() + Dispatchers.Default); val asked = java.util.Collections.synchronizedList(ArrayList<String>()); var end = 0L; var first = 0L
        val p = PhoneInterpreter(Both(), { pcm, _ -> Thread.sleep(15); Heard("one. two. three. four. five".take(pcm.size * 27 / 79_872), .9f) }, { t, _, _ -> asked += t; Thread.sleep(150); Words.Out("[$t]", true) }, { _, _ -> Sound(ShortArray(900), 16000) }, scope, Dispatchers.Default) { if (it is Interpreter.Out.Voice && first == 0L) first = System.nanoTime(); got += it }
        p.begin(1, Who.Me); repeat(156) { p.audio(1, ShortArray(512) { 1 }); delay(5) }; end = System.nanoTime(); p.pause(1); p.end(1); while (got.none { it is Interpreter.Out.Done }) delay(5)
        assertEquals("[one.] [two.] [three.] [four.] [five]", got.filterIsInstance<Interpreter.Out.Said>().last().text); assertEquals(5, got.count { it is Interpreter.Out.Voice }); assertEquals("nothing is translated twice", 1, asked.count { it == "one." })
        assertTrue("the first sentence was ready before the last word, it came ${(first - end) / 1_000_000} ms after it", (first - end) / 1_000_000 < 120)
    }
    /** Whole sentences before the last pause do not wait until the end is understood, and still nothing is said twice or left out. */
    @Test fun longAnswersBeginEarly() = runBlocking {
        val d = Desk(slow = 20, words = listOf("one. two. three", "four. five", "six")); d.p.begin(1, Who.Me); d.say(1, 4000); d.p.pause(1); delay(150); d.say(2, 4000); d.p.pause(1); delay(150); d.say(3, 900); d.p.pause(1); d.p.end(1); delay(8)
        assertTrue("begins before the last word is understood", d.all<Interpreter.Out.Voice>().isNotEmpty()); d.over(); assertEquals("[one.] [two.] [three.] [four.] [five. six]".replace("five. six", "five.") + " [six]", d.said); assertEquals(6, d.all<Interpreter.Out.Voice>().size)
        assertEquals("c d", PhoneInterpreter.rest("a, b. c d", listOf("a b"))); assertEquals("", PhoneInterpreter.rest("a", listOf("a"))); assertEquals("a", PhoneInterpreter.rest("a", emptyList()))
    }
    /** Nobody speaks full stops. Glued together, "not from tomorrow. Do you want food?" became "do not want food from tomorrow". */
    @Test fun finishedVerbsEndASentence() {
        fun cut(l: Lang, vararg parts: String) { val whole = parts.joinToString(" "); assertEquals(parts.map { it.trimEnd(',') }, Clauses.cut(whole, l)) }
        cut(Lang.Ml, "ശരി ഇന്നത്തേക്ക് മാത്രം,", "നാളെ മുതൽ പറ്റില്ല", "മെസ്സിലെ ഭക്ഷണം വേണോ,", "മാസം മൂവായിരത്തഞ്ഞൂറ് രൂപ"); cut(Lang.Ml, "എനിക്ക് അറിയില്ല", "ചേട്ടനോട് ചോദിക്കണം"); cut(Lang.Ml, "അവൻ വരില്ല എന്ന് പറഞ്ഞു"); cut(Lang.Ml, "എനിക്ക് ഭക്ഷണം വേണം"); cut(Lang.Ml, "എനിക്ക് വരാൻ പറ്റില്ല എന്ന് തോന്നുന്നു"); cut(Lang.Ml, "വേണ്ട")
        cut(Lang.Bn, "আজ আমার ফিরতে দেরি হবে,", "ট্রেন এগারোটায় পৌঁছবে,", "গেটটা কি একটু খোলা রাখবেন"); cut(Lang.Bn, "যদি বৃষ্টি হবে, তাহলে আমি যাব না"); cut(Lang.Bn, "আজ আমার ফিরতে দেরী হবে", "ট্রেন এগারোটায় পৌঁছবে", "গেটটা কি একটু খোলা রাখবেন"); cut(Lang.Bn, "আমি শুনেছি কাল বৃষ্টি হবে"); cut(Lang.Bn, "আর শোন", "আমার পেট খারাপ", "বাইরের ঝাল খাবার খাব না"); cut(Lang.Bn, "আমার laptopটা on হচ্ছে না", "repair করাতে কত লাগবে আর কবে ফেরত পাব"); cut(Lang.Bn, "আপনি টাকা দেবেন না হলে আমি চলে যাব"); cut(Lang.Bn, "আমার মনে হচ্ছে না সে কাল আসবে"); cut(Lang.Bn, "সে আসবে না বলে মনে হয়"); cut(Lang.Bn, "আমার কাছে টাকা নেই আর সময়ও নেই"); cut(Lang.Ml, "എടാ നാളെ വൈകീട്ട് ബീച്ചിൽ പോയാലോ", "എല്ലാവരും ഉണ്ടാകും", "നീയും വാ"); cut(Lang.Ml, "അതൊക്കെ ഞാൻ നോക്കിക്കോളാം", "അഞ്ചരക്ക് റെഡിയായിൽക്ക് ആ"); cut(Lang.Bn, "আমার মনে হচ্ছে সে আসবে না"); cut(Lang.Bn, "আপনি কাল আসবেন কি না বলুন"); cut(Lang.Bn, "সে বলেছে কাল সকালে আসবে"); cut(Lang.Bn, "আমি যাব, দোকানে কিছু কিনতে"); cut(Lang.Bn, "আমার কাছে, আপনার কাছে আছে"); cut(Lang.Hi, "मैं आज देर से आऊँगा,", "ट्रेन ग्यारह बजे पहुँचेगी"); cut(Lang.Hi, "अगर बारिश होगी, तो मैं नहीं आऊँगा"); cut(Lang.En, "I will be late, please wait")
    }
    @Test fun droppedMeansSilent() = runBlocking { val d = Desk(words = listOf("one")); d.p.begin(1, null); d.say(1, 500); d.p.pause(1); d.p.drop(1); d.p.end(1); delay(200); assertTrue(d.got.none { it is Interpreter.Out.Done || it is Interpreter.Out.Voice }); d.p.audio(9, ShortArray(5)); d.p.pause(9); d.p.end(9) }
    @Test fun twoPeopleOneAfterTheOther() = runBlocking {
        val d = Desk(words = listOf("one", "രണ്ട്")); d.p.begin(1, null); d.say(1, 900, 1); d.p.pause(1); d.p.end(1); d.p.begin(2, null); d.say(2, 900, 2); d.p.pause(2); d.p.end(2); while (d.all<Interpreter.Out.Done>().size < 2) delay(5)
        assertEquals(mapOf(1L to Who.Me, 2L to Who.Them), d.all<Interpreter.Out.Turned>().associate { it.turn to it.who }); assertEquals("[one]", d.all<Interpreter.Out.Said>().last { it.turn == 1L }.text)
    }
    @Test fun piecesAreJoinedAsTheyWereSpoken() {
        fun h(t: String, a: Float = 0f, b: Float = 0f) = Heard(t, .9f, a, b)
        assertEquals("I go. You stay, ok fine", PhoneInterpreter.join(listOf(h("I go", 0f, .3f), h("You stay", .2f, .2f), h("", 1f, 1f), h("ok", .1f, 0f), h("fine", .1f)))); assertEquals("", PhoneInterpreter.join(emptyList())); assertEquals("a. b", PhoneInterpreter.join(listOf(h("a.", 0f, 1f), h("b"))))
        assertEquals(Lang.Ml, PhoneInterpreter.speaks("bus stop ആണ്")); assertEquals(Lang.En, PhoneInterpreter.speaks("bus stop")); assertEquals(Lang.Bn, PhoneInterpreter.speaks("app ta ভালো")); assertEquals(Lang.En, PhoneInterpreter.speaks("24")); assertEquals(Lang.En, PhoneInterpreter.speaks("I am going to തൃശ്ശൂർ")); assertEquals(Lang.Bn, PhoneInterpreter.speaks("ok no problem আচ্ছা")); assertEquals(Lang.En, PhoneInterpreter.speaks(""))
    }
    @Test fun longSentencesAreCutWhereItHurtsLeast() {
        val s = "one two three four five, six seven eight nine ten eleven"; assertEquals(listOf("one two three four five,", "six seven eight nine ten eleven"), Words.halves(s) { it.length < 40 }); assertEquals(s.filter { it != ' ' }, Words.halves(s) { it.length < 20 }.joinToString("").filter { it != ' ' }); assertEquals(listOf("short"), Words.halves("short") { false })
        assertEquals(listOf("I go.", "Do you?", "8.5 is ok।", "end"), Words.sentences("I go. Do you? 8.5 is ok। end"))
    }
}
