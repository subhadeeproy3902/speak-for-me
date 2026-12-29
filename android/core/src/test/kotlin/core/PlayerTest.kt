package io.github.subhadeeproy3902.speakforme.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.max
import kotlin.math.min

/** The part that plays voices, with a loudspeaker made of nothing but a clock. */
class PlayerTest {
    private fun now() = System.nanoTime() / 1_000_000
    private val log = CopyOnWriteArrayList<Pair<String, Long>>(); private val from = now()
    private fun note(s: String) { log += s to now() - from }
    private val words get() = log.map { it.first }
    private fun at(s: String) = log.last { it.first == s }.second

    /** Plays in real time and holds 400 ms, like the one on the phone. `broken` never moves at all. */
    private inner class Fake(val rate: Int, val broken: Boolean = false, val fails: Boolean = false) : Track {
        private var written = 0L; private var start = 0L; @Volatile var closed = false
        private fun played() = if (start == 0L) 0 else min(written, (now() - start) * rate / 1000)
        override fun write(pcm: ShortArray, from: Int, n: Int): Int {
            if (fails && written > rate / 10) return -6
            if (start == 0L || played() == written) start = now() - written * 1000 / rate
            while (written + n - played() > rate * 4 / 10) Thread.sleep(2)
            written += n; return n
        }
        override fun heard() = if (broken) 0 else played()
        override val ahead = rate * 4 / 10
        override fun close() { closed = true; note("closed") }
    }
    private fun player(gap: Long = 300, open: (Int) -> Track? = { Fake(it) }) = Player("test", open, { note("start $it") }, { note("end $it") }, gap = gap)
    private fun sound(ms: Int, rate: Int = 24000) = ShortArray(rate * ms / 1000) { 3000 }
    private fun wait(ms: Long = 3000, until: () -> Boolean) { val end = now() + ms; while (!until() && now() < end) Thread.sleep(5) }

    /** A voice made on the phone goes out as it is. The repair looks for a swing that repeats and fades, and a long "aaah" does just that. */
    @Test fun aWholeVoiceIsNotRepaired() {
        fun played(whole: Boolean): Int { val n = java.util.concurrent.atomic.AtomicInteger(); val done = java.util.concurrent.CountDownLatch(1)
            val p = Player("w", { r -> object : Track { val t = Fake(r); override val ahead get() = t.ahead; override fun heard() = t.heard(); override fun close() = t.close(); override fun write(pcm: ShortArray, from: Int, n0: Int) = t.write(pcm, from, n0).also { k -> n.addAndGet((from until from + k).count { pcm[it].toInt() !in -2..2 }) } } }, ended = { done.countDown() })
            val a = ShortArray(30_000) { i -> val fade = if (i < 9000) 1.0 else if (i < 15_000) Math.pow(.9, (i - 9000) / 120.0) else 1.0; val k = i % 120; ((9000 * kotlin.math.sin(2 * Math.PI * k / 120) + 4000 * kotlin.math.sin(6 * Math.PI * k / 120)) * fade).toInt().toShort() }
            p.say(1, a, 24_000, whole); p.finish(1); done.await(6, java.util.concurrent.TimeUnit.SECONDS); return n.get() }
        val whole = played(true); val mended = played(false); println("whole ${whole / 24} ms, repaired ${mended / 24} ms"); assertTrue("$whole", whole > 28_000); assertTrue("$mended", mended < whole - 1_200)
    }
    @Test fun startsAtOnceAndEndsWhenTheLastSoundWasHeard() {
        val p = player(); val t = now() - from; p.say(1, sound(200), 24000); p.say(1, sound(300), 24000); p.finish(1); wait { "end 1" in words }
        assertEquals(listOf("start 1", "closed", "end 1"), words); assertTrue(at("start 1") - t < 260); assertTrue("${at("end 1") - t}", at("end 1") - t in 660..950)
    }
    @Test fun endsWithoutBeingTold() { val p = player(); p.say(1, sound(200), 24000); wait { "end 1" in words }; assertTrue("$log", at("end 1") in 300..1200) }
    /** Stop while the loudspeaker is still waking up. */
    @Test fun stoppedBeforeTheFirstWord() { for (ms in listOf(0L, 5L, 40L, 90L, 130L)) { val v = 100 + ms; val p = player(); p.say(v, sound(2000), 24000); Thread.sleep(ms); p.stop(); p.say(v + 1, sound(100), 24000); p.finish(v + 1); wait { "end ${v + 1}" in words } } }
    /** 29 December 2026, "cracks always on the starting": the loudspeaker was still asleep, and the first loud sound was turned down from the highest setting to the lowest within 5 ms. */
    @Test fun theFirstWordDoesNotCrack() {
        val out = java.util.Collections.synchronizedList(ArrayList<Short>())
        val p = Player("t", { r -> object : Track { val t = Fake(r); override val ahead get() = t.ahead; override fun heard() = t.heard(); override fun close() = t.close(); override fun write(pcm: ShortArray, from: Int, n: Int) = t.write(pcm, from, n).also { k -> for (i in from until from + k) out += pcm[i] } } }, { note("start $it") }, { note("end $it") }, louder = 1.8f)
        val voice = ShortArray(48_000) { ((if (it < 2400) 1_100 else 22_000) * kotlin.math.sin(it * .25)).toInt().toShort() }      // a soft beginning, and then it is loud at once
        for (k in 0 until 8) { p.say(1, voice.copyOfRange(k * 6000, k * 6000 + 6000), 24_000); Thread.sleep(100) }; p.finish(1); wait(6000) { "end 1" in words }
        val a = out.toShortArray(); val first = a.indexOfFirst { it != 0.toShort() }; println("silence before the first word: ${first / 24} ms"); assertTrue("$first", first / 24 >= 140)
        fun top(x: ShortArray, at: Int) = (at until at + 120).maxOf { kotlin.math.abs(x.getOrElse(it) { 0 }.toInt()) }
        val from = first - 1; val gains = (0 until 48_000 - 480 step 120).mapNotNull { k -> if (top(voice, k) < 150 || k < 480 || k in 2_280..2_400) null else top(a, from + k) / top(voice, k).toFloat() }      // the blocks where the soft and the loud part meet cannot be measured
        val worst = gains.zipWithNext { x, y -> kotlin.math.abs(y / x - 1) }.max(); println("the loudness changes by at most ${(worst * 100).toInt()}% in 5 ms"); assertTrue("$worst", worst < .06); assertTrue(a.maxOf { kotlin.math.abs(it.toInt()) } <= 23_100)
    }
    /** "too bad to hear if the network is glitching": pieces that come late, again and again. It breaks off once at most, then it waits until it has more, and the next voice is careful from the start. */
    @Test fun onABadNetworkItWaitsLonger() {
        val dice = java.util.Random(5); val before = Player.holes; val p = player(gap = 5000)
        fun bad(v: Long, from: Long) { var late = 0L; for (i in 0 until 24) { late = maxOf(0, late - 60); if (i % 6 == 5) late = 1300L + dice.nextInt(300); val due = from + i * 250 + late; Thread.sleep(maxOf(0, due - now())); p.say(v, sound(250), 24_000) }; p.finish(v); wait(12_000) { "end $v" in words } }
        bad(1, now()); val one = Player.holes - before; bad(2, now()); val two = Player.holes - before - one; println("bad network: the first voice broke off $one times, the second $two times")
        assertTrue("$one", one <= 2); assertEquals(0, two); assertEquals(1, words.count { it == "start 1" }); assertEquals(1, words.count { it == "start 2" })
    }
    /** A voice on a network that stumbles all the time. Every sentence stands still for 1.4 s in the middle of a word. Only the first one may break off. */
    @Test fun onAnInternetThatAlwaysStumblesOnlyTheFirstVoiceBreaks() {
        val before = Player.holes; val p = player(gap = 5000); val breaks = ArrayList<Int>()
        for (v in 1L..5L) { val was = Player.holes; repeat(4) { p.say(v, sound(250), 24_000) }; Thread.sleep(1_400); repeat(4) { p.say(v, sound(250), 24_000) }; p.finish(v); wait(6000) { "end $v" in words }; breaks += Player.holes - was }
        println("an internet that always stumbles: breaks per voice $breaks"); assertTrue("$breaks", breaks[0] <= 1 && breaks.drop(1).all { it == 0 }); assertEquals(breaks.sum(), Player.holes - before)
        // and when it is good again, the wait goes away
        var t = 0L; for (v in 6L..9L) { t = now() - from; p.say(v, sound(1000), 24_000); p.finish(v); wait(6000) { "end $v" in words } }; assertTrue("$log", at("start 9") - t < 260)
    }
    @Test fun soundThatArrivesInPiecesIsOneVoice() { val p = player(); repeat(6) { p.say(1, sound(60), 24000); Thread.sleep(110) }; p.finish(1); wait { "end 1" in words }; Thread.sleep(100); assertEquals(1, words.count { it == "start 1" }); assertEquals(1, words.count { it == "end 1" }) }
    /** 29 December 2026: after every sentence the phone was deaf for as long as it had just spoken, and a pause in the middle became that long too. */
    @Test fun afterALongVoiceItIsDoneAtOnce() { val p = player(); val t = now() - from; p.say(1, sound(2500), 24000); p.finish(1); wait(8000) { "end 1" in words }; assertTrue("$log", at("end 1") - t in 2450..2850) }
    @Test fun afterAPauseTheVoiceGoesOnAtOnce() {
        val p = player(); p.say(1, sound(2000), 24000); wait(5000) { "end 1" in words }; val ended = at("end 1"); p.say(1, sound(300), 24000); wait { words.count { it == "start 1" } == 2 }; assertTrue("$log", at("start 1") - ended < 650 && ended < 3000)
        val q = player(gap = 800); q.say(2, sound(2000), 24000); Thread.sleep(2500); q.say(2, sound(300), 24000); q.finish(2); wait(6000) { "end 2" in words }; assertTrue("$log", at("end 2") - at("start 2") in 2750..3250)
    }
    @Test fun stopIsImmediate() { val p = player(); p.say(1, sound(3000), 24000); wait { "start 1" in words }; Thread.sleep(150); val t = now() - from; p.stop(); wait { "end 1" in words }; assertTrue("${at("end 1") - t}", at("end 1") - t < 80); p.finish(1); Thread.sleep(60); assertEquals(1, words.count { it == "end 1" }) }
    @Test fun aVoiceStoppedBeforeItBeganStillEnds() { val p = player(); p.say(1, sound(1000), 24000); p.say(2, sound(1000), 24000); wait { "start 1" in words }; p.stop(); wait { "end 2" in words }; assertFalse("start 2" in words); assertTrue("end 1" in words); p.say(3, sound(50), 24000); p.finish(3); wait { "end 3" in words }; assertTrue("start 3" in words) }
    @Test fun oneAfterTheOther() { val p = player(); p.say(1, sound(200), 24000); p.finish(1); p.say(2, sound(100, 16000), 16000); p.finish(2); wait { "end 2" in words }; assertEquals(listOf("start 1", "closed", "end 1", "start 2", "closed", "end 2"), words); assertTrue("$log", at("end 1") in 360..700) }
    @Test fun aLoudspeakerThatDoesNotCountStillEnds() { val p = player { Fake(it, broken = true) }; p.say(1, sound(300), 24000); p.finish(1); wait { "end 1" in words }; assertTrue("$log", at("end 1") in 290..900) }
    @Test fun noLoudspeakerOrABrokenOne() { var p = player { null }; p.say(1, sound(300), 24000); wait { "end 1" in words }; assertTrue("end 1" in words); p = player { Fake(it, fails = true) }; repeat(5) { p.say(2, sound(300), 24000); Thread.sleep(15) }; wait { "end 2" in words }; Thread.sleep(80); assertEquals(1, words.count { it == "end 2" })
        p.finish(2); p.say(2, sound(300), 24000); p.finish(2); wait { words.count { it == "end 2" } == 2 }; assertEquals("asking again is a new try", 2, words.count { it == "end 2" }) }
    /** What the real Google does: words, a pause, words, and every piece early or late. Nobody may hear a piece break off. */
    @Test fun aVoiceThatComesInBitsNeverBreaksOff() {
        val heard = ArrayList<Short>(); var dry = 0
        val p = player(gap = 3000) { r -> object : Track { val t = Fake(r); private var n = 0L; override val ahead get() = t.ahead; override fun heard() = t.heard(); override fun close() = t.close()
            override fun write(pcm: ShortArray, from: Int, n: Int): Int {
                if (this.n > 0 && t.heard() >= this.n) { dry++; repeat(2400) { heard.add(0) } }
                val k = t.write(pcm, from, n); this.n += k; for (i in from until from + k) heard.add(pcm[i]); return k
            }
        } }
        val dice = java.util.Random(3); var wave = 0
        fun piece() = ShortArray(6000) { (6000 * kotlin.math.sin(wave++ * .05)).toInt().toShort() }
        val t = now()
        fun pause(ms: Int) { Thread.sleep(max(0, t + ms - now())) }
        for (i in 0 until 8) { pause(i * 250 + dice.nextInt(230)); p.say(1, piece(), 24000) }                              // each up to 0.23 s late
        for (i in 0 until 4) { pause(3800 + i * 250); p.say(1, piece(), 24000) }; p.finish(1); wait(9000) { "end 1" in words }     // and a pause of nearly two seconds in the middle
        val a = heard.toShortArray(); var jump = 0; for (i in 1 until a.size) jump = max(jump, kotlin.math.abs(a[i] - a[i - 1])); println("in bits: ran dry $dry times, biggest jump $jump, began after ${at("start 1")} ms")
        assertTrue("jump of $jump", jump < 400); assertTrue("${a.size}", a.count { it != 0.toShort() } > 12 * 6000 * .98)          // all of it. In between there is silence, which keeps the loudspeaker awake
       ; assertTrue("ran dry $dry times", dry <= 1); assertEquals(1, words.count { it == "start 1" })
    }
    /** Louder, but never cut off at the top: that is what crackles. */
    /** Seen in the phone's log on 29 December 2026: start, stop, start, stop, eight times in one sentence, 6000 samples each time. That was the crackling. */
    @Test fun oneVoiceOneLoudspeaker() {
        var opened = 0; val p = player(gap = 3000) { opened++; Fake(it) }
        repeat(8) { p.say(1, sound(250), 24000); p.finish(1); Thread.sleep(250) }; wait(5000) { "end 1" in words }; assertEquals("$log", listOf("start 1", "closed", "end 1"), words); assertEquals(1, opened)
        // What is left of another voice comes in between the pieces: first the one, then the other.
        log.clear(); opened = 0
        for (v in listOf(2, 2, 2, 3, 2, 3, 2, 2, 3, 2)) { p.say(v.toLong(), sound(250), 24000); Thread.sleep(200) }; p.finish(2); p.finish(3); wait(8000) { "end 3" in words }
        assertEquals("$log", listOf("start 2", "closed", "end 2", "start 3", "closed", "end 3"), words); assertEquals(2, opened); assertTrue("$log", at("end 2") - at("start 2") in 1700..2100)
    }
    /** Seen on the phone: 4268, 4377, 4463, 4530, 0, 0, 0. Google dropped its voice in the middle of a word, and it cracked. */
    @Test fun aWordThatBreaksOffIsLetDownGently() {
        fun tone(n: Int) = ShortArray(n) { (9000 * kotlin.math.sin(2 * Math.PI * 200 * (it + 30) / 24000)).toInt().toShort() }
        for (cut in listOf(6000, 5000, 6005, 11900)) {                        // exactly where two pieces meet, inside a piece, just after a joint
            val all = tone(cut) + ShortArray(4800) + tone(12_000); val h = Hand(1f); h.at(24_000); h.fadeIn()
            for (i in all.indices step 6000) h.add(all.copyOfRange(i, minOf(all.size, i + 6000)))
            var out = ShortArray(0); while (h.size >= 480 + h.reserve) out += h.take(480); out += h.fadeOut()
            assertEquals(all.size, out.size)
            var jump = 0; for (i in 1 until out.size) jump = maxOf(jump, kotlin.math.abs(out[i] - out[i - 1])); var before = 0; for (i in 1 until all.size) before = maxOf(before, kotlin.math.abs(all[i] - all[i - 1]))
            println("    a word broken off at sample $cut: biggest jump $before -> $jump"); assertTrue("cut at $cut: $jump", jump < 620)      // the tone itself moves 471 a sample
            for (i in 1000 until cut - 200) assertTrue("the rest stays as it was, $i", kotlin.math.abs(out[i + 31] - all[i]) <= 2)              // 31 samples: 1.3 ms, the time the filter for s and ch needs
        }
    }

    @Test fun louderWithoutCrackling() {
        val h = Hand(2.4f); h.at(24000); h.add(ShortArray(24000) { ((if (it < 9000) 5000 else minOf(26000, 5000 + (it - 9000) * 50)) * kotlin.math.sin(it * .15)).toInt().toShort() }); h.fadeIn(); val out = ArrayList<Short>(); while (h.size >= 480 + h.reserve) { out.addAll(h.take(480).toList()) }; out.addAll(h.fadeOut().toList())
        assertEquals(24000, out.size); val top = out.maxOf { kotlin.math.abs(it.toInt()) }; assertTrue("$top", top in 22_000..23_100); assertTrue("${out.subList(400, 1700).max()}", out.subList(400, 1700).max() in 11_000..12_100); assertEquals(0, out.last().toInt()); assertEquals(0, out.first().toInt())
        var jump = 0; for (i in 1 until out.size) jump = max(jump, kotlin.math.abs(out[i] - out[i - 1])); assertTrue("jump of $jump", jump < 3_600)                                   // the tone itself moves 3450 a sample
    }
    /** Woken up in time, the loudspeaker says the first word at once, it is opened once, and it does not stay open when no voice comes. */
    @Test fun awakeBeforeTheVoiceComes() {
        class T : Track { val f = Fake(24_000); @Volatile var closed = 0; override val wait get() = 260L; override val ahead get() = f.ahead; override fun heard() = f.heard(); override fun write(pcm: ShortArray, from: Int, n: Int) = f.write(pcm, from, n); override fun close() { closed++; f.close() } }
        val all = java.util.concurrent.CopyOnWriteArrayList<T>(); val at = java.util.concurrent.ConcurrentHashMap<Long, Long>(); val over = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val p = Player("awake", { T().also { t -> all += t } }, { at[it] = System.nanoTime() }, { over += it }, louder = 1.8f)
        fun late(v: Long): Long { val t = System.nanoTime(); p.say(v, sound(300), 24_000, whole = true); p.finish(v); wait(3_000) { v in over }; return (at.getValue(v) - t) / 1_000_000 }
        val cold = late(1); p.expect(24_000); Thread.sleep(400); val warm = late(2); println("first word after $cold ms, awake after $warm ms"); assertTrue("$cold", cold >= 255); assertTrue("$warm", warm < 80); assertEquals("one loudspeaker for each voice", 2, all.size); wait(1_000) { all.all { it.closed == 1 } }
        p.expect(24_000); p.expect(24_000); wait(5_000) { all.size == 3 && all[2].closed == 1 }; assertEquals(3, all.size)                      // nobody spoke after all
        p.expect(24_000); Thread.sleep(100); p.stop(); wait(1_000) { all.size == 4 && all[3].closed == 1 }                                      // stopped
        p.expect(24_000); Thread.sleep(100); p.finish(9); wait(1_000) { all.size == 5 && all[4].closed == 1 }; assertTrue("${late(10)}", at.containsKey(10L)); assertTrue(all.all { it.closed == 1 })      // a voice without a sound
    }
    /** Only what a small loudspeaker cannot play is taken out, and where two pieces meet nothing jumps. */
    @Test fun theDeepestSoundsStayAway() {
        fun level(hz: Int): Double { val l = Lighter(24_000); val a = ShortArray(24_000) { (10_000 * kotlin.math.sin(2 * Math.PI * hz * it / 24_000)).toInt().toShort() }; val out = a.toList().chunked(777).flatMap { c -> c.toShortArray().also(l::of).toList() }.drop(6_000); var j = 0; for (i in 1 until out.size) j = max(j, kotlin.math.abs(out[i] - out[i - 1])); assertTrue("$hz Hz jumps $j", j <= 10_000 * 2 * Math.PI * hz / 24_000 + 3); return 20 * kotlin.math.log10(out.maxOf { kotlin.math.abs(it.toInt()) } / 10_000.0) }
        assertTrue("${level(60)}", level(60) < -38); assertTrue("${level(100)}", level(100) < -22); assertTrue("${level(200)}", level(200) in -3.4..-2.6); for (hz in listOf(300, 400, 1_000, 5_000)) assertTrue("$hz: ${level(hz)}", level(hz) in -.4..0.1)
    }
    @Test fun loudnessFollowsTheSound() { var top = 0f; var last = 1f; val p = Player("l", { Fake(it) }, level = { top = max(top, it); last = it }); p.say(1, sound(100), 24000); p.finish(1); wait { last == 0f && top > 0 }; assertTrue(top in .4f..(.6f)); assertEquals(0f, last) }

    /** Google's s and ch at full loudness spat out of a phone's small loudspeaker. The vowels stay as they are. */
    /** Google's voice ticks with its lips and breathes in before it speaks. Out of a small loudspeaker that is a crackle at the beginning. */
    @Test fun theVoiceBeginsWithItsFirstWord() {
        val d = java.util.Random(4); fun ms(n: Int) = n * 24
        fun hiss(n: Int, loud: Int) = ShortArray(ms(n)) { (d.nextDouble() * 2 * loud - loud).toInt().toShort() }
        fun word(n: Int) = ShortArray(ms(n)) { (minOf(1.0, it / 200.0) * 14_000 * kotlin.math.sin(2 * Math.PI * 210 * it / 24_000)).toInt().toShort() }
        fun lead(vararg a: ShortArray): Int { val h = Hand(1.8f); h.at(24_000); for (x in a) h.add(x); return h.lead / 24 }
        val quiet = ShortArray(ms(40))
        assertTrue("two ticks", lead(quiet, hiss(5, 900), quiet, hiss(4, 1_200), quiet, word(400)).let { it in 115..129 })
        assertTrue("breathing in", lead(hiss(5, 1_100), quiet, hiss(250, 250), quiet, word(400)).let { it in 320..335 })
        assertTrue("an s belongs to the word", lead(quiet, hiss(150, 2_500), word(400)) in 25..40)
        assertTrue("a soft h, too", lead(quiet, hiss(60, 600), word(400)) in 25..40)
        assertTrue("and a t with a gap behind it", lead(quiet, hiss(20, 5_000), quiet, quiet, word(400)) in 25..40)
        assertEquals("nothing in front of it", 0, lead(word(400))); assertEquals("no word yet", 300, lead(hiss(300, 300)))
        // Nothing of the word itself is lost, and a voice that is only quiet is said all the same.
        for ((front, least) in listOf(hiss(300, 250) to 390, ShortArray(0) to 390)) { val heard = java.io.ByteArrayOutputStream(); var n = 0; val p = player { r -> object : Track { val t = Fake(r); override val ahead get() = t.ahead; override fun heard() = t.heard(); override fun close() = t.close(); override fun write(pcm: ShortArray, from: Int, k: Int): Int { val w = t.write(pcm, from, k); for (i in from until from + w) if (kotlin.math.abs(pcm[i].toInt()) > 20) n++; return w } } }
            log.clear(); p.say(7, front + word(400), 24_000); p.finish(7); wait { "end 7" in words }; assertTrue("${n / 24} ms were heard", n / 24 in least..440) }
        log.clear(); val p = player(); p.say(8, hiss(300, 300), 24_000); p.finish(8); wait { "end 8" in words }; assertTrue("$log", "start 8" in words && at("end 8") - at("start 8") > 250)
    }
    @Test fun hissIsTurnedDownAndVowelsAreNot() {
        fun tone(hz: Double, loud: Double) = ShortArray(24_000) { (loud * Math.sin(2 * Math.PI * hz * it / 24_000)).toInt().toShort() }
        fun top(a: ShortArray) = a.drop(2_400).maxOf { kotlin.math.abs(it.toInt()) }
        for (hz in listOf(200.0, 900.0, 2_500.0)) { val a = tone(hz, 24_000.0); Calmer(24_000).of(a); assertTrue("$hz Hz: ${top(a)}", top(a) in 23_500..24_500) }
        for (hz in listOf(6_000.0, 8_000.0, 10_000.0)) { val a = tone(hz, 24_000.0); Calmer(24_000).of(a); assertTrue("$hz Hz: ${top(a)}", top(a) in 4_700..6_300) }
        val quiet = tone(7_000.0, 4_000.0); val same = quiet.copyOf(); Calmer(24_000).of(quiet); for (i in 2_400 until 24_000) assertTrue(kotlin.math.abs(quiet[i] - same[i - 31]) <= 2)
    }
}
