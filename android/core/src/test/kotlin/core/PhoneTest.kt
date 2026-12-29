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
    @Test fun letters() {
        val l = Letters(listOf("<unk> 0", "▁നാ 1", "ളെ 2", "▁വരാം 3", "<blk> 4")); val steps = listOf(4, 1, 1, 4, 2, 2, 3, 4)
        val x = FloatArray(steps.size * 5) { if (it % 5 == steps[it / 5]) -.1f else -5f }; val u = l.read(x, steps.size, 5); assertEquals("നാളെ വരാം", u.text); assertEquals(.905f, u.trust, .01f)
    }
    @Test fun resampling() { val s = ShortArray(24000) { (8000 * kotlin.math.sin(2 * Math.PI * 440 * it / 24000)).toInt().toShort() }; val o = resample(s, 24000, 16000); assertEquals(16000, o.size); for (i in 100 until 15900) assertEquals(8000 * kotlin.math.sin(2 * Math.PI * 440 * i / 16000), o[i].toDouble(), 260.0) }
}

/** Offline text, with the real engine and the real language files when they are on this computer (KT_LAB). */
class WordsTest {
    private fun words(): Words {
        val lab = System.getenv("KT_LAB"); assumeTrue("no language files here", lab != null && File("$lab/bin/libtiny.so").exists()); System.load("$lab/bin/libtiny.so")
        fun map(f: String) = RandomAccessFile("$lab/mt/$f", "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        val a = TinyEngine.open(map("ml-en/model.mlen.intgemm.alphas.bin"), map("ml-en/vocab.mlen.spm"))!!; val b = TinyEngine.open(map("en-ml/model.enml.intgemm.alphas.bin"), map("en-ml/vocab.enml.spm"))!!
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
        words(); val lab = System.getenv("KT_LAB")
        fun map(f: String) = RandomAccessFile("$lab/mt/$f", "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()) }
        fun open(): Pair<Long, List<WeakReference<Any>>> { val m = map("ml-en/model.mlen.intgemm.alphas.bin"); val v = map("ml-en/vocab.mlen.spm"); return Native.open(m, m.capacity().toLong(), v, v.capacity().toLong()) to listOf(WeakReference(m), WeakReference(v)) }
        fun tidy() = repeat(10) { System.gc(); Thread.sleep(30) }
        val (engine, files) = open(); tidy()
        assertTrue("the files were let go while the engine still reads them", files.all { it.get() != null })
        assertTrue(Native.translate(engine, "നന്ദി".toByteArray(), 1, 1).isNotEmpty())
        Native.close(engine); tidy(); assertTrue("the files stay open for ever", files.all { it.get() == null })
        val e = TinyEngine.open(map("ml-en/model.mlen.intgemm.alphas.bin"), map("ml-en/vocab.mlen.spm"))!!
        assertTrue(e.translate("നന്ദി", 1, 1).isNotEmpty()); e.close(); e.close(); assertTrue(e.translate("നന്ദി", 1, 1).isEmpty()); assertEquals(-99f, e.score("a", "b"))
    }
    @Test fun everydaySentences() {
        val w = words(); val lab = System.getenv("KT_LAB")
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

class PhoneTest {
    private class Desk(ml: Understood?, en: Understood?, slow: Long = 40, both: Both = Both()) {
        val got = java.util.Collections.synchronizedList(ArrayList<Interpreter.Out>()); val scope = CoroutineScope(Job() + Dispatchers.Default); @Volatile var runs = 0; @Volatile var longest = 0
        val p = PhoneInterpreter(both, { l -> when (l) { both.theirs -> ml; both.mine -> en; else -> null }?.let { u -> Ear { runs++; longest = maxOf(longest, it.size); Thread.sleep(slow); u } } }, Words { _, _ -> null }, { it, _ -> Sound(ShortArray(it.length), 16000) }, scope, Dispatchers.Default) { got += it }
        inline fun <reified T> all() = got.toList().filterIsInstance<T>()
    }
    @Test fun believesTheEarThatIsMoreCertain() = runBlocking {
        val d = Desk(Understood("തൂ മച്ച", .41f), Understood("how much is this", .93f)); d.p.begin(1, null); d.p.audio(1, ShortArray(16000)); d.p.pause(1); delay(120); assertTrue(d.all<Interpreter.Out.Turned>().isEmpty()); d.p.end(1); delay(120)
        assertEquals(Who.Me, d.all<Interpreter.Out.Turned>().single().who); assertEquals("ഇതിന് എത്രയാ?", d.all<Interpreter.Out.Said>().last().text); assertEquals(1, d.all<Interpreter.Out.Voice>().size); assertEquals(1, d.all<Interpreter.Out.Done>().size); assertEquals(2, d.runs)
    }
    @Test fun anyTwoLanguagesWithoutInternet() = runBlocking {
        val d = Desk(Understood("धन्यवाद", .9f), Understood("ধন্যবাদ", .5f), both = Both(Lang.Bn, Lang.Hi)); d.p.begin(1, null); d.p.audio(1, ShortArray(16000)); d.p.pause(1); d.p.end(1); delay(200); assertEquals("ধন্যবাদ", d.all<Interpreter.Out.Said>().last().text); assertEquals(Lang.Hi, d.all<Interpreter.Out.Heard>().last().lang)
        val e = Desk(Understood("thank you", .3f), Understood("ধন্যবাদ", .9f), both = Both(Lang.Bn, Lang.En)); e.p.begin(1, null); e.p.audio(1, ShortArray(16000)); e.p.pause(1); e.p.end(1); delay(200); assertEquals("Thank you", e.all<Interpreter.Out.Said>().last().text); assertEquals(Who.Me, e.all<Interpreter.Out.Voice>().single().side)
    }
    @Test fun theirWordsAreSpokenInMyLanguage() = runBlocking { val d = Desk(Understood("നന്ദി", .9f), Understood("nun the", .5f)); d.p.begin(1, null); d.p.audio(1, ShortArray(16000)); d.p.pause(1); d.p.end(1); delay(200); assertEquals("Thank you", d.all<Interpreter.Out.Said>().last().text); assertEquals(Who.Them, d.all<Interpreter.Out.Voice>().single().side) }
    @Test fun aSecondPauseStartsOver() = runBlocking { val d = Desk(null, Understood("yes", .9f), 80); d.p.begin(1, Who.Me); d.p.audio(1, ShortArray(8000)); d.p.pause(1); delay(20); d.p.audio(1, ShortArray(8000)); d.p.pause(1); d.p.end(1); delay(300); assertEquals(16000, d.longest); assertEquals(1, d.all<Interpreter.Out.Done>().size); assertEquals("അതെ", d.all<Interpreter.Out.Said>().last().text) }
    @Test fun silenceEndsQuietly() = runBlocking { val d = Desk(Understood("", 0f), Understood("", 0f)); d.p.begin(1, null); d.p.audio(1, ShortArray(8000)); d.p.pause(1); d.p.end(1); delay(200); assertEquals(1, d.got.size); assertTrue(d.got[0] is Interpreter.Out.Done) }
    @Test fun droppedMeansSilent() = runBlocking { val d = Desk(Understood("നന്ദി", .9f), null); d.p.begin(1, null); d.p.audio(1, ShortArray(8000)); d.p.pause(1); d.p.drop(1); d.p.end(1); delay(200); assertTrue(d.got.none { it is Interpreter.Out.Done }) }
}
