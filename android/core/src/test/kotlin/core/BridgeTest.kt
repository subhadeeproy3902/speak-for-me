package io.github.subhadeeproy3902.speakforme.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** The engine without the internet: how it cuts text into pieces, moves scripts, and reads the recogniser. */
class BridgeTest {
    private fun data(name: String) = javaClass.getResource("/$name")!!.readText().trim().lines().map { it.split('\t') }

    /** The same numbers as SentencePiece itself gives. The models are too big for the repository: without them this test is skipped. */
    @Test fun cutsLikeTheOriginal() {
        val home = File(System.getenv("SPEAK_MODELS") ?: "../../models-new"); assumeTrue(File(home, "indic-en/model.SRC").exists())
        for ((model, all) in data("pieces.tsv").groupBy { it[0] }) {
            val c = Cutter(File(home, "$model/model.SRC").readBytes(), File(home, "$model/dict.SRC.json").readBytes())
            for ((_, a, b, text, want) in all) assertEquals("$model $a $b $text", want, c.ask(text, Lang.of(a)!!, Lang.of(b)!!).joinToString(" "))
        }
    }
    private fun nfc(t: String) = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFC)      // Bengali letters with a dot may be written in two ways
    @Test fun scriptsGoThereAndBack() {
        for ((l, from, want) in data("back.tsv")) assertEquals(nfc(want), nfc(Script.back(from, Lang.of(l)!!)))
        assertEquals("गेट्ट् 10 .", Script.into("ഗേട്ട് ൧൦.", Lang.Ml)); assertEquals("1,500.75 .", Script.into("১,৫০০.৭৫.", Lang.Bn)); assertEquals("", Script.into("  ", Lang.Hi))
        for ((l, t) in listOf(Lang.Ml to "ഞാൻ നാളെ വരും, ശരി.", Lang.Hi to "मैं कल आऊँगा।", Lang.Bn to "আমি কাল আসব।")) assertEquals(nfc(t), nfc(Script.back(Script.into(t, l), l)))
    }

    private fun text(vararg p: String): ByteArray { val b = java.io.ByteArrayOutputStream(); for (s in p) { val u = s.toByteArray(); b.write(10); b.write(u.size + 2); b.write(10); b.write(u.size); b.write(u) }; return b.toByteArray() }
    @Test fun joinsTheOldestPairFirst() {
        val c = Cutter(text("<unk>", "bc", "ab", "\u2581ab", "c"), """{"<s>": 0, "</s>": 2, "<unk>": 3, "bc": 7, "\u2581a": 9, "a\"b": 11, "eng_Latn": 5, "hin_Deva": 6}""".toByteArray())
        assertEquals(listOf("\u2581", "a", "bc"), c.cut("abc")); assertEquals(listOf("\u2581ab"), c.cut("ab")); assertEquals(emptyList<String>(), c.cut("")); assertEquals(11, c.number("a\"b")); assertEquals(3, c.number("zzz"))
        assertArrayEquals(intArrayOf(5, 6, 3, 3, 7, 2), c.ask("abc", Lang.En, Lang.Hi))
        assertEquals(listOf("\u2581", "😀"), c.cut("😀"))
    }

    /** A made-up recogniser: at each step the pieces it hears one after the other, how sure it is, and how far it goes on. Anywhere else it hears nothing. */
    private class Fake(override val steps: Int, vararg say: Say) : Hearer {
        private val left = say.toMutableList(); private var asked = 0; val wrote = ArrayList<Int>()
        override fun weigh(step: Int): FloatArray {
            check(asked++ < 5000) { "it never ends" }; val s = left.firstOrNull { it.step == step }; if (s != null && !s.always) left -= s
            return FloatArray(10) { if (it < 5) -20f else -5f }.also { z -> z[4] = 0f; if (s != null) z[s.piece] = s.sure; z[5 + (s?.far ?: 1)] = 5f }
        }
        override fun wrote(piece: Int) { wrote += piece }
    }
    private class Say(val step: Int, val piece: Int, val far: Int = 1, val sure: Float = 9f, val always: Boolean = false)
    private val pieces = Pieces(listOf("\u2581I 0", "\u2581go 1", "ing 2", "\u2581home 3", "<blk> 4"))
    @Test fun readsWhatWasSaid() {
        val f = Fake(12, Say(0, 0), Say(1, 1, 0), Say(1, 2, 2), Say(2, 3), Say(5, 3)); val s = pieces.read(f)
        assertEquals("what it jumps over is not read", "I going home", s.text); assertTrue(s.trust > .9f); assertEquals(listOf(0, 1, 2, 3), f.wrote); assertEquals(listOf(0, 1, 1, 5), s.marks.map { it.step })
        assertEquals("it may stay on a step, but not for good", 10, pieces.read(Fake(3, Say(1, 1, 0, always = true))).marks.size)
        assertEquals("", pieces.read(Fake(0)).text); assertEquals(0f, pieces.read(Fake(9)).trust)
    }
    @Test fun aQuietWordIsHeardButAGuessIsKnown() {
        // One a little less likely than "nothing": it is written, and the certainty says how doubtful it was.
        val quiet = pieces.read(Fake(2, Say(0, 0, sure = -2f))); assertEquals("I", quiet.text); assertTrue("${quiet.trust}", quiet.trust < Pieces.GUESS)
        assertEquals("", pieces.read(Fake(2, Say(0, 0, sure = -4f))).text); assertTrue(pieces.read(Fake(2, Say(0, 0, sure = 3f))).trust > Pieces.GUESS)
    }
    @Test fun onlyTheLettersOfTheTwoLanguages() {
        val p = Pieces(listOf("\u2581আমি 0", "\u2581मैं 1", "\u2581நான் 2", "\u2581app 3", ". 4", "<blk> 5"))
        class Two(val a: Int, val b: Int) : Hearer { override val steps = 1; override fun weigh(step: Int) = FloatArray(11) { -20f }.also { it[5] = 0f; it[a] = 9f; it[b] = 8f; it[7] = 5f }; override fun wrote(piece: Int) {} }
        assertEquals("मैं", p.read(Two(1, 0)).text); val s = p.read(Two(1, 0), setOf(Lang.Bn, Lang.Ml)); assertEquals("আমি", s.text); assertTrue("and it says that this was not the likeliest", s.trust < Pieces.GUESS)
        assertEquals("a language the app does not know", "আমি", p.read(Two(2, 0)).text); assertEquals("English words are everybody's", "app", p.read(Two(3, 0), setOf(Lang.Bn)).text)
    }
    @Test fun pausesBecomeSentences() {
        fun said(p: List<Pieces.Pause>, vararg m: Pair<String, Int>) = Pieces.Said(m.map { Mark(it.first, it.second) }, 100, 1f).sentences(p)
        fun pause(a: Int, b: Int) = Pieces.Pause(a.toFloat(), b.toFloat(), (b - a) * .08f)
        val w = arrayOf("\u2581I" to 1, "\u2581am" to 3, "\u2581going" to 5, "\u2581home" to 8, "\u2581right" to 10, "\u2581now" to 12, "\u2581please" to 20, "\u2581come" to 22, "\u2581there" to 24, "\u2581tomorrow" to 26)
        assertEquals("I am going home right now. please come there tomorrow", said(listOf(pause(13, 19)), *w)); assertEquals("I am going home right now, please come there tomorrow", said(listOf(pause(15, 18)), *w))
        assertEquals("I am going home right now please come there tomorrow", said(emptyList(), *w)); assertEquals("a long word is no pause", "I am going home right now please come there tomorrow", said(listOf(pause(40, 60)), *w))
        assertEquals("not after the first word", "I am going home", said(listOf(pause(1, 9)), *w.copyOf(4).requireNoNulls().let { arrayOf(it[0], it[1].first to 10, it[2].first to 12, it[3].first to 14) })); assertEquals("", said(listOf(pause(1, 9))))
        assertEquals("never inside a word", "tomorrow evening", said(listOf(pause(5, 19)), "\u2581tomorrow" to 1, "\u2581even" to 4, "ing" to 20))
    }
    @Test fun findsWhereNobodySpoke() {
        fun tone(ms: Int, loud: Int) = ShortArray(ms * 16) { (loud * kotlin.math.sin(it * .3)).toInt().toShort() }
        val x = tone(1000, 8000) + tone(500, 20) + tone(800, 6000); val p = Pieces.pauses(x); assertEquals(1, p.size); assertEquals(.5f, p[0].long, .05f); assertEquals(12.5f, p[0].from, .6f)
        assertEquals("a crowd is never quiet", 0, Pieces.pauses(tone(1000, 8000) + tone(500, 3000) + tone(800, 6000)).size); assertEquals(0, Pieces.pauses(ShortArray(0)).size); assertEquals(0, Pieces.pauses(ShortArray(32000)).size)
        assertTrue(Pieces.quietest(x, 0, x.size) in 16000..24000)
    }

    @Test fun aTranslatorTakesOnlyWhatFits() {
        val c = Cutter(text("<unk>"), """{"<s>": 0, "</s>": 2, "<unk>": 3, "\u2581हाँ": 4, "\u2581।": 5, "eng_Latn": 7, "hin_Deva": 6, "\u2581": 9, "a": 8}""".toByteArray()); var asked = 0
        val b = Bridge(c, c, object : Mover {
            override fun ask(source: IntArray, beam: Int, most: Int): List<Pair<Float, IntArray>> { asked++; assertTrue(most in 13..250); return listOf(-0.1f to intArrayOf(4, 5), -0.2f to intArrayOf(4, 5), -0.3f to intArrayOf(3)) }
            override fun rate(source: IntArray, target: IntArray) = -0.5f
        })
        assertEquals(listOf(-0.1f to "हाँ।"), b.translate("a", Lang.En, Lang.Hi)); assertEquals(1, asked)
        assertEquals(0, b.translate("", Lang.En, Lang.Hi).size); assertEquals(0, b.translate("a".repeat(400), Lang.En, Lang.Hi).size); assertEquals("nothing and too much never reach the engine", 1, asked)
        assertEquals(-99f, b.rate("a".repeat(400), Lang.En, "हाँ", Lang.Hi)); assertEquals(-99f, b.rate("a", Lang.En, "", Lang.Hi)); assertEquals(-0.5f, b.rate("a", Lang.En, "हाँ", Lang.Hi)); assertTrue(b.fits("a", Lang.En, Lang.Hi)); assertTrue(!b.fits("a".repeat(200), Lang.En, Lang.Hi))
    }

    /** One finished translator, made on this computer out of the downloaded files (`models-new`, or SPEAK_MODELS) by the same code as on the phone. Takes some seconds the first time. */
    private fun made(m: String): String { val bin = File(System.getenv("KT_LAB"), "bin/$m.bin"); if (!bin.exists()) assertEquals("", Native.build(File("../app/src/main/assets/bridge/$m.txt").readBytes(), File(models, m).path.toByteArray(), bin.path.toByteArray()).decodeToString()); return bin.path }
    private val models = File(System.getenv("SPEAK_MODELS") ?: "../../models-new")
    private fun needs() { val lab = System.getenv("KT_LAB"); assumeTrue(lab != null && File("$lab/bin/libtiny.so").exists() && File(models, "indic-indic").exists()); System.load("$lab/bin/libtiny.so") }
    /** The real thing, with the real files. */
    @Test fun translatesForReal() {
        val lab = System.getenv("KT_LAB"); val home = File(System.getenv("SPEAK_MODELS") ?: "../../models-new"); assumeTrue(lab != null && File("$lab/bin/libtiny.so").exists() && File(home, "indic-indic").exists()); System.load("$lab/bin/libtiny.so")
        fun model(m: String): Bridge {
            val bin = File("$lab/bin/$m.bin"); if (!bin.exists()) assertEquals("", Native.build(File("../app/src/main/assets/bridge/$m.txt").readBytes(), File(home, m).path.toByteArray(), bin.path.toByteArray()).decodeToString())
            fun cut(x: String) = Cutter(File(home, "$m/model.$x").readBytes(), File(home, "$m/dict.$x.json").readBytes())
            return Bridge(cut("SRC"), cut("TGT"), NativeMover.open(bin.path)!!)
        }
        val b = model("indic-indic"); val t = b.translate("ഗേറ്റ് രാത്രി പത്ത് മണിക്ക് അടയ്ക്കും.", Lang.Ml, Lang.Bn, 4); println("REAL $t"); assertTrue("$t", t[0].second.startsWith("গেট") && "10" in t[0].second || "দশ" in t[0].second); assertEquals(t.map { it.first }.sortedDescending(), t.map { it.first })
        val good = b.rate(t[0].second, Lang.Bn, "ഗേറ്റ് രാത്രി പത്ത് മണിക്ക് അടയ്ക്കും.", Lang.Ml); val wrong = b.rate(t[0].second, Lang.Bn, "എനിക്ക് വിശക്കുന്നു.", Lang.Ml); println("REAL back $good, wrong $wrong"); assertTrue(good > wrong + 1)
        assertEquals("missing: encoder_model.onnx.data", Native.build(File("../app/src/main/assets/bridge/indic-indic.txt").readBytes(), "/nowhere".toByteArray(), "$lab/bin/none.bin".toByteArray()).decodeToString()); assertTrue(!File("$lab/bin/none.bin").exists() && !File("$lab/bin/none.bin.part").exists())
        assertEquals(null, NativeMover.open("/nowhere/x.bin")); File("$lab/bin/broken.bin").let { f -> f.writeBytes(ByteArray(2_000_000) { 7 }); assertEquals(null, NativeMover.open(f.path)); f.writeBytes(File("$lab/bin/indic-indic.bin").inputStream().use { it.readNBytes(90_000_000) }); assertEquals("cut off in the middle", null, NativeMover.open(f.path)); f.delete() }
    }
    @Test fun findsNumbersInFourLanguages() {
        for ((l, t, want) in listOf(
            Triple(Lang.En, "Pick me up at five thirty", "5.50"), Triple(Lang.En, "half past five", "5.50"), Triple(Lang.En, "a quarter to six", "5.75"), Triple(Lang.En, "one thousand five hundred rupees", "1500"), Triple(Lang.En, "one hundred and twenty five", "125"), Triple(Lang.En, "twenty five percent", "25"),
            Triple(Lang.En, "It is 5:30 or 5.30 now", "5.50"), Triple(Lang.En, "3,500 rupees and one or two", "3500"), Triple(Lang.En, "nine eight four seven zero one two three four five", "9847012345"), Triple(Lang.En, "on the 5th", "5"), Triple(Lang.En, "three hundred and I come", "300"), Triple(Lang.En, "ten thousand", "10000"),
            Triple(Lang.Bn, "সাড়ে পাঁচটায় আসব", "5.50"), Triple(Lang.Bn, "ট্রেন এগারোটায় পৌঁছবে", "11"), Triple(Lang.Bn, "দেড়শো টাকা", "150"), Triple(Lang.Bn, "সাড়ে তিনশো টাকা", "350"), Triple(Lang.Bn, "তিন হাজার পাঁচশো টাকা", "3500"), Triple(Lang.Bn, "এটা সম্ভব নয়", ""), Triple(Lang.Bn, "নয় টাকা", "9"), Triple(Lang.Bn, "৩,৫০০ টাকা", "3500"), Triple(Lang.Bn, "নয় আট চার সাত শূন্য এক", "984701"), Triple(Lang.Bn, "তিনি আটকে আছেন", ""), Triple(Lang.Bn, "দুশো কুড়ি", "220"), Triple(Lang.Bn, "পঞ্চম তারিখ", "5"), Triple(Lang.Bn, "10টায়", "10"), Triple(Lang.Bn, "দিনে তিনবার", "3"),
            Triple(Lang.Hi, "साढ़े पाँच बजे", "5.50"), Triple(Lang.Hi, "ढाई सौ रुपये", "250"), Triple(Lang.Hi, "एक हज़ार दो सौ पचास", "1250"), Triple(Lang.Hi, "पाँचवें दिन", "5"), Triple(Lang.Hi, "मुझे दो", ""), Triple(Lang.Hi, "आठ प्रतिशत", "8"), Triple(Lang.Hi, "रात 10 बजे", "10"),
            Triple(Lang.Ml, "മാസം മൂവായിരത്തി അഞ്ഞൂറ് രൂപ", "3500"), Triple(Lang.Ml, "രാത്രി പത്ത് മണിക്ക്", "10"), Triple(Lang.Ml, "അഞ്ചരയ്ക്ക് വാ", "5.50"), Triple(Lang.Ml, "അഞ്ചാം തീയതിക്ക് മുമ്പ്", "5"), Triple(Lang.Ml, "പതിനൊന്ന് മണിക്ക്", "11"), Triple(Lang.Ml, "എട്ട് ശതമാനം", "8"), Triple(Lang.Ml, "ഒമ്പത് എട്ട് നാല് ഏഴ് പൂജ്യം ഒന്ന്", "984701"), Triple(Lang.Ml, "ഞാൻ നാളെ വരാം", ""), Triple(Lang.Ml, "ആറര മണി", "6.50"), Triple(Lang.Ml, "3 മണി", "3"),
        )) assertEquals(t, want, Numbers.of(t, l).joinToString(" "))
        assertEquals("Pick me up at 5:30 please", Numbers.digits("Pick me up at five thirty please", Lang.En)); assertEquals("5:30টায় আসব", Numbers.digits("সাড়ে পাঁচটায় আসব", Lang.Bn)); assertEquals("350 টাকা", Numbers.digits("সাড়ে তিনশো টাকা", Lang.Bn)); assertEquals("one or two", Numbers.digits("one or two", Lang.En)); assertEquals("25 percent", Numbers.digits("twenty five percent", Lang.En))
    }
    /** Everyday sentences through the real translators: from, to, what is said, and what must be in the answer. Needs KT_LAB with the engine for this computer (native/build.sh). */
    @Test fun everydayTalk() {
        needs(); val lab = System.getenv("KT_LAB"); val home = File(System.getenv("SPEAK_MODELS") ?: "../../models-new"); val open = HashMap<String, Bridge>()
        fun cutter(n: String, s: String) = Cutter(File(home, "$n/model.$s").readBytes(), File(home, "$n/dict.$s.json").readBytes())
        fun bridge(f: Lang, t: Lang): Bridge { val n = if (t == Lang.En) "indic-en" else if (f == Lang.En) "en-indic" else "indic-indic"; return open.getOrPut(n) { Bridge(cutter(n, "SRC"), cutter(n, "TGT"), NativeMover.open(made(n))!!) } }
        val w = Words(::bridge) { _, _ -> null }; val out = StringBuilder(); var wrong = 0; val all = (File("$lab/say.tsv").takeIf { it.exists() }?.readText() ?: javaClass.getResource("/everyday.tsv")!!.readText()).trim().lines().map { it.split('\t') }
        for (x in all) { val o = w.translate(x[2], Lang.of(x[0])!!, Lang.of(x[1])!!)!!; val must = x.getOrElse(3) { "" }; val ok = must.isEmpty() || Regex(must).containsMatchIn(nfc(o.text)) || Regex(nfc(must)).containsMatchIn(nfc(o.text)); if (!ok) wrong++; out.append("${if (ok) " " else "X"}${if (o.sure) " " else "?"} ${x[0]}-${x[1]} ${x[2]}  =>  ${o.text}\n") }
        File("$lab/say.out").writeText(out.toString() + "$wrong of ${all.size} wrong\n"); assertTrue("$wrong of ${all.size} wrong, see say.out", wrong * 50 <= all.size)
    }

    /** Hundreds of sentences, sensible ones and rubbish, from two threads at once, as it happens in a long conversation. Needs KT_LAB. */
    @Test fun neverTires() {
        needs(); val lab = System.getenv("KT_LAB"); val home = File(System.getenv("SPEAK_MODELS") ?: "../../models-new")
        fun cutter(s: String) = Cutter(File(home, "indic-indic/model.$s").readBytes(), File(home, "indic-indic/dict.$s.json").readBytes())
        val b = Bridge(cutter("SRC"), cutter("TGT"), NativeMover.open(made("indic-indic"))!!); val w = Words({ _, _ -> b }) { _, _ -> null }
        val lines = javaClass.getResource("/everyday.tsv")!!.readText().trim().lines().map { it.split('\t') }.filter { it[0] != "en" && it[1] != "en" }.map { Triple(it[2], Lang.of(it[0])!!, Lang.of(it[1])!!) }
        val odd = listOf("", " ", ".", "???", "😀😀", "\u200d\u200c", "া", "്", "a", "1", "9".repeat(60), "আ".repeat(400), "কি ".repeat(150), "ഗഗഗഗഗഗഗഗ", "<script>", "\n\n", "বাস কখন আসবে? ".repeat(12), "¿¡§±", "ക്ഷ്ര".repeat(80), "null", "%s%n", "\uD83D")
        fun memory() = File("/proc/self/status").readLines().first { it.startsWith("RssAnon") }.filter { it.isDigit() }.toLong() / 1024
        for (l in lines.take(20)) w.translate(l.first, l.second, l.third); val first = lines.take(20).map { w.translate(it.first, it.second, it.third)!!.text }; System.gc(); val before = memory(); val slow = ArrayList<Pair<Long, String>>(); val faults = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val threads = (0..1).map { n -> kotlin.concurrent.thread { runCatching { for (l in lines.filterIndexed { i, _ -> i % 2 == n }) assertTrue(l.first, w.translate(l.first, l.second, l.third)!!.text.isNotBlank()); if (n == 0) for (o in odd) { val t = System.nanoTime(); val x = w.translate(o, Lang.Bn, Lang.Ml); slow += (System.nanoTime() - t) / 1_000_000 to o.take(12) + " (${o.length}) => " + x?.text?.take(50) } }.onFailure { faults += it } } }
        threads.forEach { it.join() }; faults.firstOrNull()?.let { throw it }
        assertEquals("the same as before", first, lines.take(20).map { w.translate(it.first, it.second, it.third)!!.text }); System.gc(); println(slow.sortedByDescending { it.first }.take(9).joinToString("\n", "slowest:\n")); println("memory $before MB, afterwards ${memory()} MB"); assertTrue(slow.toString(), slow.all { it.first < 2500 })
        val full = memory(); repeat(2) { for (o in odd) w.translate(o, Lang.Bn, Lang.Ml) }; for (l in lines.take(30)) w.translate(l.first, l.second, l.third); System.gc(); println("and later ${memory()} MB"); assertTrue("$full -> ${memory()} MB", memory() < full + 60)
    }
}
