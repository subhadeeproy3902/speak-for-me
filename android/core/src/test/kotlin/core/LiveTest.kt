package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The whole way from microphone to loudspeaker, in real time, against a stand-in for Google's service. */
internal class Room(val google: FakeGoogle, rules: Talk.Rules = Talk.Rules(), voice: String = "Kore", phoneCanHelp: Boolean = false) : AutoCloseable {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private fun now() = System.nanoTime() / 1_000_000
        /** Which sentence was spoken aloud, and when the first real sound was heard. */
        val said: MutableList<Pair<Long, Long>> = java.util.Collections.synchronizedList(ArrayList()); @Volatile private var speaking = 0L; var lastLoud = 0L
        /** When the phone listened again after speaking. */ @Volatile var ears = 0L
        lateinit var talk: Talk
        /** Every piece of real sound that came out of the loudspeaker: which sentence, when, how many ms. */ val sounds: MutableList<Triple<Long, Long, Int>> = java.util.Collections.synchronizedList(ArrayList())
        fun heardOf(id: Long) = synchronized(sounds) { sounds.filter { it.first == id }.sumOf { it.third } }
        private val player = Player("test", { rate -> Air(rate, { at, ms -> sounds += Triple(speaking, at, ms) }) { at -> if (said.none { it.first == speaking }) said += speaking to at } }, { speaking = it; talk.voiceStarted(it) }, { talk.voiceEnded(it); ears = now() }, { talk.voiceLevel(it) })
        private val mouth = object : Mouth {
            override fun say(turn: Long, pcm: ShortArray, rate: Int) = player.say(turn, pcm, rate)
            override fun finish(turn: Long) = player.finish(turn)
            override fun stop() = player.stop()
        }
        val live = LiveInterpreter(Live.client(), google.url, rules.both, voice, scope, ::now) { talk.on(it) }
        private val phone = object : Interpreter {
            override val alone = true
            override fun begin(turn: Long, only: Who?) { scope.launch { delay(200); talk.on(Interpreter.Out.Turned(turn, Who.Me)); talk.on(Interpreter.Out.Heard(turn, Who.Me, "from the phone", Lang.En)); talk.on(Interpreter.Out.Said(turn, Who.Me, "ഫോൺ")); talk.on(Interpreter.Out.Voice(turn, Who.Me, ShortArray(1600) { 2000 }, 16000)) } }
            override fun audio(turn: Long, pcm: ShortArray) {}
            override fun end(turn: Long) { scope.launch { delay(300); talk.on(Interpreter.Out.Done(turn)) } }
            override fun drop(turn: Long) {}
            override fun close() {}
        }
        init { talk = Talk(scope, ::now, mouth, { true }, { rules }, { live }, { if (phoneCanHelp && it === live) phone else null }, expect = { live.warmUp(me = rules.auto) }); talk.watch(); talk.start(); live.warmUp(me = rules.auto) }
        private suspend fun play(ms: Int, amp: Int) { val f = ShortArray(512) { (if (it / 8 % 2 == 0) amp else -amp).toShort() }; repeat(ms / 32) { val at = now(); if (amp > 500) lastLoud = at; talk.frame(f, if (amp > 500) .95f else .02f); delay(maxOf(0, 32 - (now() - at))) } }
        suspend fun malayalam(ms: Int) = play(ms, 6000)
        suspend fun english(ms: Int) = play(ms, 2000)
        suspend fun silence(ms: Int) = play(ms, 60)
        val lines get() = talk.state.value.lines
        override fun close() { live.close(); scope.cancel(); google.close() }
    }
/** Real time is slow, so all conversations of a test run side by side. */
private fun together(vararg jobs: suspend () -> Unit) = runBlocking(Dispatchers.Default) { jobs.map { async { it() } }.awaitAll(); Unit }

class LiveTest {
    @Test(timeout = 40_000) fun conversations() = together(
        {   // both people talk, nobody presses anything
            Room(FakeGoogle()).use { r ->
                r.silence(500); r.malayalam(2100); r.silence(1300)
                assertEquals("I will come to the shop tomorrow morning", r.lines[0].said); assertEquals(Who.Them, r.lines[0].who); assertEquals("ഞാൻ നാളെ രാവിലെ കടയിൽ വരാം കേട്ടോ", r.lines[0].heard); assertTrue(r.said.isEmpty())
                r.english(2100); val stopped = r.lastLoud; r.silence(1800)
                assertEquals(1, r.said.size); val wait = r.said[0].second - stopped; println("two-way: spoke $wait ms after the last word"); assertTrue("waited $wait", wait <= 1000)
                assertEquals(Who.Me, r.lines[1].who); assertEquals("Where is the bus stop please", r.lines[1].heard); assertEquals("ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", r.lines[1].said)
                r.silence(500); r.malayalam(1500); r.silence(1400); assertEquals(listOf(Who.Them, Who.Me, Who.Them), r.lines.map { it.who }); assertEquals(1, r.said.size)
                assertEquals(setOf("en", "ml"), r.google.lines.map { it.target }.toSet()); assertEquals("Kore", r.google.lines.first { it.target == "ml" }.voice)
            }
        },
        {   // a slow line: Google answers 700 ms late
            Room(FakeGoogle(lag = 700)).use { r -> r.silence(300); r.english(2400); val stopped = r.lastLoud; r.silence(2200); val wait = r.said.single().second - stopped; println("slow line: $wait ms"); assertTrue("waited $wait", wait <= 1000) }
        },
        {   // the phone is the interpreter between two people: each hears the other in their own language, soon after the last word
            Room(FakeGoogle(), Talk.Rules(aloud = true), voice = "Leda").use { r ->
                r.silence(400)
                for ((i, them) in listOf(true, false, true, false).withIndex()) {
                    r.ears = 0; if (them) r.malayalam(2100) else r.english(2100); val stopped = r.lastLoud; while (r.said.size <= i || r.ears == 0L) { r.silence(32); assertTrue("it said nothing", System.nanoTime() / 1_000_000 - stopped < 6000) }
                    val wait = r.said[i].second - stopped; println("interpreter, ${if (them) "they" else "I"} spoke: $wait ms"); assertTrue("waited $wait", wait <= 1100); r.silence(500)
                }
                assertEquals(listOf(Who.Them, Who.Me, Who.Them, Who.Me), r.lines.map { it.who }); assertEquals(4, r.said.size); assertTrue(r.lines.all { it.voice == Voice.Said })
                for (l in r.lines) assertEquals(if (l.who == Who.Them) "I will come to the shop tomorrow morning" else "ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", l.said)
                assertEquals(setOf("Leda"), r.google.lines.map { it.voice }.toSet())
            }
        },
        {   // the button: only one translator is used
            Room(FakeGoogle()).use { r ->
                r.silence(400); r.talk.hold(true); r.english(1800); val stopped = r.lastLoud; r.talk.hold(false); r.silence(1200)
                val wait = r.said.single().second - stopped; println("button: $wait ms"); assertTrue("waited $wait", wait <= 500)
                val them = r.google.lines.first { it.target == "en" }; assertTrue("${them.bytes}", them.bytes < 5_000)
            }
        },
        {   // people answer each other quickly, without a gap
            Room(FakeGoogle()).use { r -> r.silence(300); r.malayalam(1600); r.silence(560); r.english(1600); r.silence(1700); assertEquals(listOf(Who.Them, Who.Me), r.lines.map { it.who }); assertTrue(r.lines[0].said.startsWith("I will")); assertTrue(r.lines[1].said.startsWith("ബസ്")) }
        },
        {   // the other one answers as soon as the phone has finished: not a word is lost, although Google sends silence after the voice
            Room(FakeGoogle()).use { r ->
                r.silence(400); r.english(2100); while (r.ears == 0L) r.silence(32); val deaf = r.ears - r.said.single().second - 1200; println("deaf for $deaf ms after the last word of the phone"); assertTrue("deaf $deaf", deaf in -100..900)
                r.silence(250); r.malayalam(1800); r.silence(1600); assertEquals(listOf(Who.Me, Who.Them), r.lines.map { it.who }); assertEquals("ഞാൻ നാളെ രാവിലെ കടയിൽ വരാം കേട്ടോ", r.lines[1].heard); assertEquals(1, r.said.size)
            }
        },
        {   // nobody talks after a sentence: the used lines are swapped for fresh ones, which cost nothing, and the next sentence does not wait for a connection
            Room(FakeGoogle(slow = 600)).use { r ->
                r.silence(900); r.english(1500); r.silence(8000); assertTrue("${r.google.lines.size}", r.google.lines.size >= 4 && r.google.lines.count { !it.closed } == 2); val before = r.live.bytes; r.silence(2000); println("fresh lines cost ${r.live.bytes - before} bytes in 2 s"); assertTrue(r.live.bytes - before < 2_000)
                val open = r.google.lines.size; r.malayalam(1500); val stopped = r.lastLoud; r.silence(900); assertTrue("only the line that is not needed is swapped", r.google.lines.size <= open + 1); assertEquals(Who.Them, r.lines.last().who); assertTrue(r.lines.last().heard.startsWith("ഞാൻ നാളെ")); assertTrue(stopped > 0)
            }
        },
        {   // nobody talks for long: the lines are closed. The next sentence opens them again, on a slow network too
            Room(FakeGoogle(slow = 600)).use { r ->
                Live.ready = 5_000; r.silence(6500); Live.ready = 45_000; assertTrue(r.google.lines.size == 2 && r.google.lines.all { it.closed }); println("received ${r.live.bytes / 1000} kB in 6.5 s of silence")
                r.english(1500); val stopped = r.lastLoud; r.silence(1800); val wait = r.said.single().second - stopped; println("from closed lines: $wait ms"); assertTrue("waited $wait", wait <= 1000); assertEquals("Where is the bus stop please", r.lines.single().heard)
            }
        },
        {   // Bengali that one line takes for Malayalam, right after the user spoke, so "people take turns" would be wrong as well
            Room(FakeGoogle().also { it.bengali = true }).use { r ->
                r.silence(300); r.malayalam(2100); r.silence(1300); r.english(2100); r.silence(2600); r.english(2100); r.silence(2600); r.malayalam(2100); r.silence(1300)
                assertEquals(listOf(Who.Them, Who.Me, Who.Me, Who.Them), r.lines.map { it.who }); assertEquals("ভালো।", r.lines[1].heard); assertEquals(2, r.said.size)
            }
        },
        {   // both lines take the first words for Malayalam, and then it turns out to be Bengali
            Room(FakeGoogle().also { it.bengali = true; it.slip = 2 }).use { r -> r.silence(300); r.english(2300); r.silence(2600); assertEquals(Who.Me, r.lines.single().who); assertEquals(1, r.said.size) }
        },
        {   // the translator that is not needed stops being fed
            Room(FakeGoogle().also { it.words = 18 }).use { r -> r.silence(300); r.malayalam(7500); r.silence(900); val en = r.google.lines.first { it.target == "en" }.bytes; val ml = r.google.lines.first { it.target == "ml" }.bytes; println("sent $en and $ml bytes"); assertTrue("sent $en and $ml bytes", ml < en * .75) }
        },
    )
}

class PairTest {
    /** Any two of the languages, both people, both directions, nobody presses anything. Loud is the other person. */
    @Test(timeout = 40_000) fun anyTwoLanguages() = together(*listOf(Both(Lang.En, Lang.Bn), Both(Lang.Bn, Lang.En), Both(Lang.Bn, Lang.Hi), Both(Lang.Hi, Lang.Bn), Both(Lang.En, Lang.Hi), Both(Lang.Ml, Lang.Bn), Both(Lang.Ml, Lang.En)).map { b -> suspend {
        Room(FakeGoogle().apply { loud = b.theirs.code; soft = b.mine.code; chatty = Lang.Ml !in b }, Talk.Rules(aloud = true, both = b), voice = Live.NATIVE).use { r ->
            r.silence(400)
            for ((i, them) in listOf(true, false, true, false).withIndex()) {
                r.ears = 0; if (them) r.malayalam(2100) else r.english(2100); val stopped = r.lastLoud; while (r.said.size <= i || r.ears == 0L) { r.silence(32); assertTrue("$b: it said nothing", System.nanoTime() / 1_000_000 - stopped < 6000) }
                val who = if (them) Who.Them else Who.Me; val l = r.lines[i]; val wait = r.said[i].second - stopped; println("$b, $who spoke: $wait ms")
                assertEquals("$b", who, l.who); assertEquals("$b", b.of(who), Lang.ofScript(l.heard)); assertEquals("$b", b.into(who), Lang.ofScript(l.said)); assertTrue("$b waited $wait", wait <= 2000); r.silence(400)
            }
            assertEquals(4, r.lines.size); assertEquals("$b spoke too often", 4, r.said.size); for (l in setOf(b.mine, b.theirs)) assertEquals(Live.native[l.code], r.google.lines.first { it.target == l.code }.voice); assertEquals(setOf(b.mine.code, b.theirs.code), r.google.lines.map { it.target }.filter { it.isNotEmpty() }.toSet())
        }
    } }.toTypedArray())
}

/** 29 December 2026, read from the phone: the line into Malayalam wrote "কাল আমি আসতে পারিনি" as Malayalam, the other line wrote it in Bengali, and the app told it to the wrong person. */
class MisheardTest {
    private val rules = Talk.Rules(aloud = true, both = Both(Lang.Bn, Lang.Ml))
    @Test(timeout = 40_000) fun bengaliThatOnlyOneLineRecognises() = together(
        { Room(FakeGoogle().also { it.soft = "bn"; it.turned = true }, rules).use { r ->
            r.silence(300); r.english(2300); r.silence(2600); assertEquals(Who.Me, r.lines.single().who); assertEquals(1, r.said.size); assertFalse(r.talk.state.value.missed)
            r.malayalam(2100); r.silence(2600); assertEquals(listOf(Who.Me, Who.Them), r.lines.map { it.who })
        } },
        // no translation comes: the app says so, until somebody speaks again
        { Room(FakeGoogle().also { it.soft = "bn"; it.turned = true; it.dumb = true }, rules).use { r ->
            r.silence(300); r.english(2300); r.silence(5000); assertEquals(Who.Me, r.lines.single().who); assertEquals(0, r.said.size); assertTrue(r.talk.state.value.missed)
            r.malayalam(2100); r.silence(2600); assertFalse(r.talk.state.value.missed); assertEquals(1, r.said.size)
        } })
}

/** Alone, because it changes the voice for everybody. */
class NativeVoiceTest {
    @Test(timeout = 20_000) fun aVoiceGoogleDoesNotKnowIsReplaced() = runBlocking(Dispatchers.Default) {
        val real = Live.native
        try {
            Live.native = mapOf("ml" to "ml-nobody"); Room(FakeGoogle().also { it.unknown = "ml-nobody" }, voice = Live.NATIVE).use { r -> r.silence(1500); r.english(2100); r.silence(1500); assertEquals(1, r.said.size); assertEquals("Kore", r.google.lines.last { it.target == "ml" }.voice); assertTrue(Live.plain) }
            Live.plain = false; Room(FakeGoogle(), voice = Live.NATIVE).use { r -> r.silence(600); assertEquals("ml-nobody", r.google.lines.last { it.target == "ml" }.voice); assertEquals("Kore", r.google.lines.last { it.target == "en" }.voice) }
        } finally { Live.native = real; Live.plain = false }
    }
}

/** 29 December 2026: "it stops speaking midway". Every word Google sends has to come out of the loudspeaker. */
class LongVoiceTest {
    private fun Room.pauses(id: Long): List<Long> { val s = synchronized(sounds) { sounds.filter { it.first == id } }; return s.zipWithNext { a, b -> b.second - (a.second + a.third) }.filter { it > 400 } }
    @Test(timeout = 60_000) fun nothingIsCutOff() = together(
        {   // a translation of 14 seconds
            Room(FakeGoogle(lag = 400).also { it.speech = listOf(14_000, 0) }).use { r ->
                r.silence(300); r.english(3000); val stopped = r.lastLoud; r.silence(17_000); assertEquals(1, r.lines.size); val id = r.lines[0].id; println("long voice: ${r.heardOf(id)} of 14000 ms, it began ${r.said[0].second - stopped} ms after the last word, listening again ${r.ears - r.said[0].second - 14_000} ms after its end")
                assertTrue("${r.heardOf(id)}", r.heardOf(id) >= 13_900); assertTrue("${r.pauses(id)}", r.pauses(id).isEmpty()); assertTrue(r.ears - r.said[0].second - 14_000 in 0..900); assertEquals(Phase.Listening, r.talk.state.value.phase)
            }
        },
        {   // Google pauses in the middle, says "that was all" too early, and goes on
            Room(FakeGoogle(lag = 400).also { it.speech = listOf(2000, -1300, 1500, 0, -800, 1500, -3200, 1000, 0) }).use { r ->
                r.silence(300); r.english(3000); r.silence(13_500); val id = r.lines.single().id; println("with pauses: ${r.heardOf(id)} of 6000 ms, pauses ${r.pauses(id)}"); assertTrue("${r.heardOf(id)}", r.heardOf(id) >= 5_900); assertTrue("${r.pauses(id)}", r.pauses(id).let { it.size == 3 && it[0] < 1700 && it[1] < 1200 && it[2] < 3600 })
                assertEquals(Phase.Listening, r.talk.state.value.phase); assertEquals(Voice.Said, r.lines.single().voice)
            }
        },
        {   // the same, but somebody talks in the longest pause: they finish first, then the rest is said
            Room(FakeGoogle(lag = 400).also { it.speech = listOf(2000, -3500, 1500, 0) }).use { r ->
                r.silence(300); r.english(3000); while (r.ears == 0L) r.silence(32); r.malayalam(2500); val until = r.lastLoud; r.silence(3900); val id = r.lines[0].id; println("rest after they spoke: ${r.heardOf(id)} of 3500 ms"); assertTrue("${r.heardOf(id)}", r.heardOf(id) >= 3_400)
                assertTrue("not over their words", synchronized(r.sounds) { r.sounds.filter { it.first == id }.none { it.second in until - 2300..until } }); assertEquals(listOf(Who.Me, Who.Them), r.lines.map { it.who })
            }
        },
        {   // I stop it: silence at once, also when more of it still comes in. "Say again" says all of it
            Room(FakeGoogle(lag = 300).also { it.speech = listOf(5000, 0) }).use { r ->
                r.silence(300); r.english(2000); while (r.said.isEmpty()) r.silence(32); r.silence(1200); r.talk.hush(); r.silence(500); val id = r.lines.single().id; val n = r.heardOf(id); r.silence(4000); assertTrue("$n", n in 1000..2300); assertEquals(n, r.heardOf(id)); assertEquals(Phase.Listening, r.talk.state.value.phase)
                r.talk.again(id); r.silence(6200); assertTrue("${r.heardOf(id) - n}", r.heardOf(id) - n >= 4_900); assertEquals(Phase.Listening, r.talk.state.value.phase)
            }
        },
        {   // I take a breath and go on: both halves are translated and said, one after the other
            Room(FakeGoogle(lag = 2500)).use { r ->
                r.silence(300); r.english(2100); r.silence(600); r.english(2100); val stopped = r.lastLoud; r.silence(8000); println("two halves: ${r.lines.map { it.said }}"); assertEquals(2, r.lines.size); assertTrue(r.lines.all { it.said == "ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ" && it.voice == Voice.Said })
                for (l in r.lines) assertTrue("${r.heardOf(l.id)}", r.heardOf(l.id) >= 1_150); assertTrue("it spoke over me", r.said[0].second > stopped)
            }
        },
        {   // a network that freezes for 1.2 seconds again and again: every word is said, and it breaks off in a word hardly ever
            Room(FakeGoogle(lag = 400).also { it.speech = listOf(8_000, 0); it.bad = 1_800L to 1_200L }).use { r ->
                r.silence(300); r.english(2500); r.silence(13_500); val a = r.lines[0].id; val one = r.pauses(a); r.english(2500); r.silence(14_000); val b = r.lines[1].id; println("frozen network: ${r.heardOf(a)} and ${r.heardOf(b)} of 8000 ms, breaks $one and then ${r.pauses(b)}")
                assertTrue("${r.heardOf(a)}", r.heardOf(a) >= 7_850); assertTrue("${r.heardOf(b)}", r.heardOf(b) >= 7_850); assertTrue("$one", one.size <= 2); assertTrue("${r.pauses(b)}", r.pauses(b).size <= 1); assertEquals(listOf(Who.Me, Who.Me), r.lines.map { it.who })
            }
        },
        {   // swap: only I am speaking, so only one line to Google is used
            Room(FakeGoogle()).use { r ->
                r.talk.side(Who.Me); r.silence(300); val before = r.google.lines.first { it.target == "en" }.bytes; r.english(2000); r.silence(2500); assertEquals(Who.Me, r.lines.single().who); assertEquals(1, r.said.size); assertEquals(before, r.google.lines.first { it.target == "en" }.bytes)
            }
        },
    )
}

class LiveTroubleTest {
    @Test(timeout = 40_000) fun trouble() = together(
        {   // the line breaks in the middle of a sentence: it is sent again, nothing is lost
            Room(FakeGoogle()).use { r -> r.silence(500); r.english(1000); r.google.lines.toList().forEach { it.socket?.close(1011, "Internal error encountered.") }; r.english(1000); r.silence(3000); assertEquals("Where is the bus stop please", r.lines.single().heard); assertEquals(1, r.said.size); assertNull(r.talk.state.value.trouble) }
        },
        {   // a wrong key
            Room(FakeGoogle().also { it.kick = 1008 to "API key not valid. Please pass a valid API key." }).use { r -> r.silence(400); r.english(1000); r.silence(1500); assertEquals(Trouble.BadKey, r.talk.state.value.trouble); assertTrue(r.said.isEmpty()) }
        },
        {   // the free limit is used up: the phone takes over
            Room(FakeGoogle().also { it.refuse = 429 to "RESOURCE_EXHAUSTED: quota" }, phoneCanHelp = true).use { r -> r.silence(400); r.english(1200); r.silence(1500); assertEquals(Trouble.Limit.takeIf { r.talk.state.value.trouble != null }, r.talk.state.value.trouble); assertEquals("ഫോൺ", r.lines.single().said); assertEquals(1, r.said.size) }
        },
        {   // Google allows only the line into English: they are still translated at once, and the phone helps with what I say
            Room(FakeGoogle().also { it.kick = 1011 to "RESOURCE_EXHAUSTED: too many sessions"; it.kickOnly = "ml" }, phoneCanHelp = true).use { r ->
                r.silence(400); r.malayalam(2100); r.silence(1500); val l = r.lines.single(); assertEquals(Who.Them, l.who); assertEquals("I will come to the shop tomorrow morning", l.said); assertNull(r.talk.state.value.trouble); assertTrue(r.said.isEmpty())
                r.english(1800); r.silence(1800); assertEquals(listOf(Who.Them, Who.Me), r.lines.map { it.who }); assertEquals("ഫോൺ", r.lines[1].said); assertEquals(1, r.said.size)
            }
        },
        {   // Google allows only the line into Malayalam: the phone still speaks for me within a second
            Room(FakeGoogle().also { it.kick = 1011 to "The model is overloaded."; it.kickOnly = "en" }).use { r ->
                r.silence(400); r.english(2100); val stopped = r.lastLoud; r.silence(1800)
                val wait = r.said.single().second - stopped; println("one line only: $wait ms"); assertTrue("waited $wait", wait <= 1000); assertEquals("ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", r.lines.single().said)
            }
        },
        {   // the internet is gone for a while: it does not hammer on the door, and works again by itself afterwards
            Room(FakeGoogle().also { it.refuse = 503 to "unavailable" }).use { r ->
                r.silence(300); repeat(3) { r.english(1200); r.silence(800) }; val n = r.google.knocks; println("knocked $n times in 6 s"); assertTrue("$n", n in 4..26); assertTrue(r.said.isEmpty()); assertEquals(Trouble.Busy, r.talk.state.value.trouble)
                r.google.refuse = null; r.silence(1200); r.english(2100); r.silence(2000); assertEquals(1, r.said.size); assertEquals("ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", r.lines.last().said); assertNull(r.talk.state.value.trouble)
            }
        },
        {   // Google says "quota" again and again: every pause is longer than the one before. Somebody whose app knocked thousands of times was locked out for days
            Room(FakeGoogle().also { it.kick = 1011 to "You exceeded your current quota, please check your plan" }).use { r ->
                r.silence(300); repeat(6) { r.english(1200); r.silence(800) }; val n = r.google.knocks; println("quota: knocked $n times in 12 s"); assertTrue("$n", n in 4..12); assertEquals(Trouble.Limit, r.talk.state.value.trouble); assertTrue(r.said.isEmpty())
            }
        },
        {   // Google is slow, but the line is alive: it is not hung up on
            Room(FakeGoogle()).use { r -> r.silence(500); val n = r.google.knocks; r.google.lines.toList().forEach { it.swallowed = true }; r.english(2100); r.silence(2200); r.google.lines.toList().forEach { it.swallowed = false }; r.silence(700); assertEquals(n, r.google.knocks) }
        },
        {   // no internet at all: said within a few seconds
            val g = FakeGoogle(); val r = Room(g, phoneCanHelp = false); g.server.close(); r.silence(300); r.english(1200); r.silence(3500); assertEquals(Trouble.NoInternet, r.talk.state.value.trouble); r.live.close(); r.scope.cancel()
        },
        {   // a setting is changed in the middle of a sentence: it is still finished, then the line is closed
            Room(FakeGoogle()).use { r -> r.silence(300); r.english(1000); r.live.retire(); r.english(800); r.silence(3200); assertEquals("ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", r.lines.single().said); assertEquals(1, r.said.size); assertTrue(r.google.lines.all { it.closed }) }
        },
        {   // the network swallows the line in the middle of a sentence and nobody says so: after three silent seconds it is noticed, and the sentence is sent again
            Room(FakeGoogle()).use { r -> r.silence(500); r.english(1000); r.google.lines.toList().forEach { it.swallowed = true }; r.english(1000); r.silence(6500); assertEquals("ബസ് സ്റ്റോപ്പ് എവിടെ ആണെന്ന് പറയാമോ ചേട്ടാ", r.lines.single().said); assertEquals(1, r.said.size) }
        },
        {   // Bengali is always expected, also from somebody who reads English. And nothing of the talk is told to the translator: it said it again
            Room(FakeGoogle()).use { r -> r.silence(300); r.malayalam(2100); r.silence(6500); for (l in r.google.lines) { val s = l.setup.getJSONObject("systemInstruction").toString(); assertTrue(s, "Bengali" in s); assertFalse(s, "ഞാൻ" in s) } }
        },
        {   // changed while nobody talks: closed at once
            Room(FakeGoogle()).use { r -> r.silence(500); r.live.retire(); r.silence(300); assertTrue(r.google.lines.size == 2 && r.google.lines.all { it.closed }) }
        },
        {   // Google asks for a new connection: the next sentence uses it
            Room(FakeGoogle()).use { r -> r.silence(300); r.google.lines.toList().forEach { it.send("""{"goAway":{"timeLeft":"5s"}}""") }; r.silence(8500); r.english(1500); r.silence(1500); assertEquals(1, r.said.size); assertTrue("${r.google.lines.size}", r.google.lines.size > 2) }
        },
    )
}
