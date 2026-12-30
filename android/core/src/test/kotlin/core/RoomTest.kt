package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min

/**
 * Two people and a phone, in real time: the conversation, the interpreter, the player and a made-up loudspeaker, all together as in the app.
 * Only the models are made up, and they take as long as on a phone. "It stops midway", "it does not say the full thing": here every sentence is counted to its last sample.
 */
class RoomTest {
    private class Room(both: Both = Both(Lang.Bn, Lang.Ml), hear: Int = 9, translate: Long = 250, voice: Long = 150, voiceless: Set<Lang> = emptySet()) : AutoCloseable {
        val scope = CoroutineScope(Job() + Dispatchers.Default); private val work = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        private fun now() = System.nanoTime() / 1_000_000
        /** What came out of the loudspeaker, and what was handed to it. */ val out = java.util.Collections.synchronizedList(ArrayList<Short>()); val made = java.util.Collections.synchronizedList(ArrayList<String>()); var opened = 0; val wrong = java.util.Collections.synchronizedList(ArrayList<Throwable>())
        /** Every word is a tone of 0.2 s with soft ends, so a sentence can be counted. */
        private fun tone(t: String) = ShortArray(t.split(' ').size * 4800) { i -> val e = minOf(1.0, i % 4800 / 400.0, (4800 - i % 4800) / 400.0); (6000 * e * kotlin.math.sin(i * .15)).toInt().toShort() }
        private inner class Box(val rate: Int) : Track {
            private var written = 0L; private var start = 0L; private fun played() = if (start == 0L) 0 else min(written, (now() - start) * rate / 1000)
            override fun write(pcm: ShortArray, from: Int, n: Int): Int { if (start == 0L || played() == written) start = now() - written * 1000 / rate; while (written + n - played() > rate * 4 / 10) Thread.sleep(2); written += n; for (i in from until from + n) out += pcm[i]; return n }
            override fun heard() = played(); override val ahead = rate * 4 / 10; override fun close() {}
        }
        private lateinit var talk1: Talk
        private val player = Player("room", { opened++; Box(it) }, { talk1.voiceStarted(it) }, { talk1.voiceEnded(it) }, { talk1.voiceLevel(it) })
        private val mouth = object : Mouth { override fun say(turn: Long, pcm: ShortArray, rate: Int) = player.say(turn, pcm, rate); override fun finish(turn: Long) = player.finish(turn); override fun stop() = player.stop(); override fun expect() = player.expect(24_000) }
        /** What is said: each sentence is a number in the sound, and the made-up ear reads it. */ val script = ArrayList<String>()
        private val ear = Ear { pcm, _ -> Thread.sleep((pcm.size / 16 / hear).toLong().coerceAtLeast(60)); val n = pcm.filter { it > 100 }.map { it / 100 }; val words = ArrayList<String>(); var at = 0
            for (k in n.distinct()) { val all = script[k - 1].split(' '); val part = n.count { it == k } / 3200; words += all.take(part.coerceAtMost(all.size)); at++ }; Heard(words.joinToString(" "), if (words.isEmpty()) 0f else .95f) }
        private val phone = PhoneInterpreter(both, ear, { t, _, to -> Thread.sleep(translate); Words.Out(t.map { if (it.isLetterOrDigit()) (if (to == Lang.Ml) '\u0D05' else '\u0985') else it }.joinToString(""), true) }, { t, l -> if (l in voiceless) null else { delay(voice); made += t; Sound(tone(t), 24_000) } }, scope, work, { wrong += it }) { talk1.on(it) }
        val talk = Talk(scope, ::now, mouth, { true }, { Talk.Rules(aloud = true, both = both) }, { phone }, { null }, { t, l -> if (l in voiceless) null else Sound(tone(t), 24_000) }).also { talk1 = it; it.start(); it.watch() }
        private var next = 0L
        private suspend fun play(ms: Int, f: ShortArray, p: Float) { if (next == 0L) next = now(); repeat(ms / 32) { talk.frame(f, p); next += 32; delay(maxOf(0, next - now())) } }
        suspend fun silence(ms: Int) = play(ms, ShortArray(512), .02f)
        /** 0.2 s for every word. */ suspend fun say(text: String) { script += text; val k = script.size; play(text.split(' ').size * 200 + 40, ShortArray(512) { (k * 100 + 50).toShort() }, .95f) }
        suspend fun over(ms: Int = 9_000) { silence(1_000); val until = now() + ms; while (now() < until && (talk.state.value.phase in setOf(Phase.Speaking, Phase.Hearing) || talk.state.value.lines.any { it.live || it.voice == Voice.Waiting || it.voice == Voice.Speaking })) silence(64); silence(200) }
        fun spoken() = out.count { abs(it.toInt()) > 60 }; fun handed() = made.sumOf { t -> tone(t).count { v -> abs(v.toInt()) > 60 } }
        override fun close() { talk.pause(true); scope.cancel(); work.close() }
    }
    private val ml = "\u0D15\u0D16 \u0D17\u0D18 \u0D19\u0D1A \u0D1B\u0D1C \u0D1D\u0D1E"; private val bn = "\u0995\u0996 \u0997\u0998 \u0999\u099A \u099B\u099C"

    /** They, you, they, you: everything is said once, in the right order, to the last sample. */
    @Test fun everySentenceIsSaidToTheEnd() = runBlocking { Room().use { r ->
        r.silence(500); for (t in listOf(ml, bn, "$ml $ml", "$bn $bn")) { r.say(t); r.over() }
        val l = r.talk.state.value.lines; assertEquals(listOf(Who.Them, Who.Me, Who.Them, Who.Me), l.map { it.who }); assertTrue("$l", l.all { it.voice == Voice.Said && it.said.isNotBlank() }); println("waited ${l.map { it.waited }} ms, ${r.spoken()} of ${r.handed()} loud samples")
        assertEquals(l.map { it.said }, r.made.toList()); assertTrue("${r.spoken()} of ${r.handed()}", r.spoken() > r.handed() * .97); assertTrue("${l.map { it.waited }}", l.all { it.waited!! < 1_500 }); assertTrue("${r.wrong}", r.wrong.isEmpty())
    } }
    /** The other one begins before the phone is done. The phone finishes first, then it listens, and nothing it was saying gets lost. */
    @Test fun nobodyIsCutOffWhenTheyTalkTooEarly() = runBlocking { Room().use { r ->
        r.silence(500); r.say("$ml $ml"); r.silence(900); r.say(bn); r.over(); val first = r.talk.state.value.lines.first(); assertEquals(Voice.Said, first.voice); assertTrue(r.made.any { first.said in it }); assertTrue("${r.spoken()} of ${r.handed()}", r.spoken() > r.handed() * .95)
        r.say(bn); r.over(); assertEquals(Voice.Said, r.talk.state.value.lines.last().voice); assertEquals(Who.Me, r.talk.state.value.lines.last().who); assertEquals(Phase.Listening, r.talk.state.value.phase)
    } }
    /** A slow phone: everything takes three times as long, and still nothing is lost. */
    @Test fun aSlowPhoneLosesNothing() = runBlocking { Room(hear = 3, translate = 800, voice = 500).use { r ->
        r.silence(500); for (t in listOf("$ml $ml $ml", bn, ml)) { r.say(t); r.over(15_000) }; val l = r.talk.state.value.lines; assertEquals(3, l.size); assertTrue("$l", l.all { it.voice == Voice.Said }); assertTrue("${r.spoken()} of ${r.handed()}", r.spoken() > r.handed() * .97); println("slow phone: waited ${l.map { it.waited }} ms")
    } }
    /** There is no voice for their language: the words are there to read, and the app is not deaf afterwards. */
    @Test fun withoutAVoiceTheWordsAreThere() = runBlocking { Room(voiceless = setOf(Lang.Ml)).use { r ->
        r.silence(500); r.say(bn); r.silence(1_800); val l = r.talk.state.value.lines.single(); assertTrue(l.said.isNotBlank()); assertEquals(Voice.None, l.voice); assertEquals(Phase.Listening, r.talk.state.value.phase); r.say(ml); r.over(); assertEquals(Voice.Said, r.talk.state.value.lines.last().voice)
    } }
}
