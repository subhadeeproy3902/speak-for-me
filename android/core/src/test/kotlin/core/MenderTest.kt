package io.github.subhadeeproy3902.speakforme.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.abs
import kotlin.math.sin

class MenderTest {
    private val rate = 24_000
    /** A voice like a person's: the pitch glides and shakes a little, and there is breath in it. */
    private fun voice(ms: Int, seed: Long = 1, hz: Double = 230.0): ShortArray { val d = Random(seed); var p = 0.0; return ShortArray(rate * ms / 1000) { i -> p += (hz + 25 * sin(i / 5200.0) + 4 * sin(i / 400.0)) / rate; var v = 0.0; for (k in 1..7) v += sin(2 * Math.PI * k * p) / k; (v * 3500 + d.nextGaussian() * 260).toInt().toShort() } }
    /** What Google's servers do: the last swing again and again, quieter each time, and then the rest of the word. */
    private fun stuck(a: ShortArray, at: Int, ms: Int, silence: Int = 0): ShortArray {
        val t = 104; val hole = ShortArray(rate * ms / 1000) { (a[at - t + it % t] * Math.exp(-it / (rate * .09))).toInt().toShort() }
        return a.copyOf(at) + hole + ShortArray(rate * silence / 1000) + a.copyOfRange(at, a.size)
    }
    private fun mend(a: ShortArray, piece: Int): Pair<ShortArray, Mender> { val m = Mender(rate); var o = ShortArray(0); var i = 0; while (i < a.size) { val n = minOf(piece, a.size - i); o += m.add(a.copyOfRange(i, i + n)); i += n }; return (o + m.rest()) to m }

    @Test fun aVoiceThatIsNotStuckComesOutAsItWentIn() { for (piece in listOf(100, 960, 6000, 100_000)) { val a = voice(2500); val (o, m) = mend(a, piece); assertEquals(0, m.mended); assertArrayEquals(a, o) } }
    @Test fun silenceNoiseAndNothingAtAll() { val d = Random(3); val n = ShortArray(30_000) { (d.nextGaussian() * 2000).toInt().toShort() }; assertArrayEquals(n, mend(n, 960).first); assertArrayEquals(ShortArray(9000), mend(ShortArray(9000), 700).first); assertEquals(0, mend(ShortArray(0), 5).first.size); val s = voice(12); assertArrayEquals(s, mend(s, 50).first) }
    @Test fun aStuckWordIsJoinedAgain() {
        val a = voice(1500); for (ms in listOf(80, 150, 270, 400)) for (piece in listOf(480, 960, 6000, 100_000)) for (at in listOf(9000, 20_000)) {
            val s = stuck(a, at, ms); val (o, m) = mend(s, piece); assertEquals("$ms $piece", 1, m.mended); assertTrue("$ms ms in pieces of $piece: ${o.size - a.size} samples too many", abs(o.size - a.size) < rate * .03)
            fun hum(x: ShortArray) = (rate / 5 until x.size - 480 step 120).minOf { i -> (i until i + 480).maxOf { abs(x[it].toInt()) } }     // the quietest 20 ms in the middle of the word
            assertTrue("a hole is left: ${hum(o)} of ${hum(a)}", hum(o) > hum(a) * .6)
            val jump = (1 until a.size).maxOf { abs(a[it] - a[it - 1]) }; assertTrue("a crack", (1 until o.size).maxOf { abs(o[it] - o[it - 1]) } < jump * 1.35)
        }
    }
    /** How loud everything above 9.6 kHz is in 10 ms. A voice has next to nothing there, a crack fills it. */
    private fun treble(x: ShortArray, at: Int): Double { var s = 0.0; for (i in at until at + 240) { var v = 0.0; for (k in 0..8) v += x[i + k] * high[k]; s += v * v }; return kotlin.math.sqrt(s / 240) }
    private val high = DoubleArray(9) { k -> val m = k - 4; (if (m == 0) .2 else -sin(.8 * Math.PI * m) / (Math.PI * m)) * (.54 + .46 * kotlin.math.cos(Math.PI * m / 4)) }
    /** The seam itself used to buzz: one swing was repeated with a small jump every time. It was the scratch at the beginning of the voices, 10 to 35 dB above the voice around it. */
    @Test fun theSeamDoesNotScratch() {
        val d = Random(9); val a = voice(1500).map { it + d.nextGaussian() * 900 }.let { v -> ShortArray(v.size) { i -> var s = 0.0; for (k in -6..6) s += v[(i + k).coerceIn(0, v.size - 1)] * (1 + kotlin.math.cos(Math.PI * k / 7)) / 14; s.toInt().toShort() } }       // a little breath, but no treble that a scratch could hide in
        for (swing in listOf(104.4, 103.7)) for (keep in listOf(.85, .93, .97)) for (at in listOf(9000, 9037, 20_011)) for (ms in listOf(80, 150, 300)) {
            // As Google does it: a swing is not a whole number of samples, and every one is made from the one before, a little quieter.
            val h = DoubleArray(at + rate * ms / 1000) { if (it < at) a[it].toDouble() else 0.0 }; val q = kotlin.math.ceil(swing).toInt(); val f = q - swing
            for (i in at until h.size) { val on = (h[i - q] * (1 - f) + h[i - q + 1] * f) * keep; val w = minOf(1.0, (i - at) / 60.0); h[i] = a[i] * (1 - w) + on * w }
            val s = ShortArray(h.size) { h[it].toInt().toShort() }; val back = ShortArray(a.size - at) { (a[at + it] * minOf(1.0, it / 240.0)).toInt().toShort() }
            val (o, m) = mend(s + back, 960); if (m.mended == 0) { assertTrue("$swing $keep $ms was missed", ms < 90); continue }
            val worst = (2400 until a.size - 500 step 60).maxOf { treble(a, it) }; val here = (at - 600 until at + 2400 step 60).maxOf { treble(o, it) }
            assertTrue("swing $swing, $keep, $ms ms at $at: the seam is ${here.toInt()}, the voice at most ${worst.toInt()}", here < worst * 1.25)
        }
    }
    @Test fun aBeepIsLeftAlone() { val a = ShortArray(rate) { (9000 * sin(2 * Math.PI * 440 * it / rate)).toInt().toShort() }; val (o, m) = mend(a, 960); assertEquals(0, m.mended); assertArrayEquals(a, o); val n = Mender(rate); assertTrue(n.add(a).size > a.size - rate * .15) }
    @Test fun aLongPauseBehindItStays() { val a = voice(1500); val (o, m) = mend(stuck(a, 15_000, 200, 400), 960); assertEquals(1, m.mended); assertTrue("${o.size - a.size}", o.size - a.size > rate * .39) }
    @Test fun stuckAtTheVeryEndItFadesAway() { val a = voice(900); val s = stuck(a, a.size, 300); val (o, m) = mend(s, 960); assertEquals(1, m.mended); assertTrue(o.size < a.size + rate * .1); assertTrue(abs(o.last().toInt()) < 400) }
    @Test fun nothingIsHeldBackForLong() { val a = voice(3000); val m = Mender(rate); var i = 0; var o = 0; while (i < a.size) { o += m.add(a.copyOfRange(i, i + 480)).size; i += 480; assertTrue("${i - o}", i - o < rate * .15) } }
    @Test fun aVoiceOfTenMinutesDoesNotFillTheMemory() { val a = voice(20_000); val m = Mender(rate); var o = 0L; val t = System.nanoTime(); repeat(5) { for (i in a.indices step 4800) o += m.add(a.copyOfRange(i, i + 4800)).size }; val s = (System.nanoTime() - t) / 1e9; o += m.rest().size; assertTrue("$o", abs(o - 5L * a.size) < rate); assertTrue("$s s for 100 s of voice", s < 10); println("mending 100 s of voice took %.2f s".format(s)) }
    /** Real voices from Google, when they are on this computer (KT_LAB). */
    @Test fun realVoices() {
        val lab = File(System.getenv("KT_LAB") ?: return, "mend"); for (f in lab.listFiles { f -> f.name.endsWith(".pcm") && !f.name.startsWith("out-") }.orEmpty().sorted()) {
            val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); val a = ShortArray(b.remaining()).also { b.get(it) }; val (o, m) = mend(a, 960); val two = mend(a, 6000).first
            assertArrayEquals("the size of the pieces must not matter", o, two); val r = ByteBuffer.allocate(o.size * 2).order(ByteOrder.LITTLE_ENDIAN); r.asShortBuffer().put(o); File(lab, "out-" + f.name).writeBytes(r.array())
            println("MEND ${f.name}: ${a.size / 24} ms, mended ${m.mended}, cut ${m.cut / 24} ms, still stuck ${mend(o, 960).second.mended}")
        }
    }
}
