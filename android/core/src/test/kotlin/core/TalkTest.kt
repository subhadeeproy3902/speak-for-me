package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays whole conversations through the engine with a made-up clock, translator and loudspeaker. */
@OptIn(ExperimentalCoroutinesApi::class)
class TalkTest {
    private val loudFrame = ShortArray(512) { if (it % 2 == 0) 4000 else -4000 }
    private val stillFrame = ShortArray(512)

    private inner class Stage(val scope: TestScope, var rules: Talk.Rules = Talk.Rules(), val done: Boolean = true, val lag: Long = 700, val sure: Boolean = true) {
        val said = ArrayList<Pair<Long, Long>>()        // which sentence was spoken, and when
        val fed = HashMap<Long, Int>()
        var speaking: Long? = null
        var who = Who.Them
        var fails = false
        lateinit var talk: Talk
        /** What they say, and whether it is heard once more when they pause. */ var theirs = "എവിടെ പോകുന്നു"; var again = false; var mine = "Where is the bus"; val woken = ArrayList<Long>()
        val whispered = ArrayList<Long>(); var buds = false; val finished = ArrayList<Long>()
        /** Google sends no voice. */ var dumb = false; /** The phone has no voice. */ var voiceless = false; /** Milliseconds the phone needs to make a voice. */ var slow = 0L; val whole = ArrayList<Int>(); val google = ArrayList<Int>(); val asked = ArrayList<Pair<String, Lang>>()
        val mouth = object : Mouth {
            override val ear get() = buds
            override fun expect() { woken += scope.currentTime }
            override fun whisper(pcm: ShortArray, rate: Int) { whispered += scope.currentTime }
            private val next = ArrayDeque<Long>()             // one voice after the other, like the real loudspeaker
            private fun start(turn: Long) { speaking = turn; said += turn to scope.currentTime; talk.voiceStarted(turn); scope.backgroundScope.launch { delay(1500); if (speaking == turn) { speaking = null; talk.voiceEnded(turn); next.removeFirstOrNull()?.let(::start) } } }
            override fun sayWhole(turn: Long, pcm: ShortArray, rate: Int) { whole += pcm.size; play(turn) }
            override fun say(turn: Long, pcm: ShortArray, rate: Int) { google += pcm.size; play(turn) }
            private fun play(turn: Long) { if (speaking == null) start(turn) else if (speaking != turn && turn !in next) next += turn }
            override fun finish(turn: Long) { finished += turn }
            override fun stop() { val w = next.toList(); next.clear(); speaking?.let { speaking = null; talk.voiceEnded(it) }; w.forEach { talk.voiceEnded(it) } }
        }
        inner class Fake(override val alone: Boolean = false) : Interpreter {
            val dropped = HashSet<Long>()
            override fun begin(turn: Long, only: Who?) {
                val me = only ?: who; fed[turn] = 0
                scope.backgroundScope.launch {
                    if (fails && !alone) { delay(300); talk.on(Interpreter.Out.Failed(turn, Trouble.NoInternet)); return@launch }
                    delay(lag)
                    if (turn in dropped) return@launch
                    talk.on(Interpreter.Out.Heard(turn, me, if (me == Who.Me) "Where is the bus" else theirs, if (me == Who.Me) Lang.En else Lang.Ml))
                    talk.on(Interpreter.Out.Turned(turn, me))
                    talk.on(Interpreter.Out.Said(turn, me, if (me == Who.Me) "ബസ് എവിടെ" else "Where are you going", sure))
                    if (!dumb) talk.on(Interpreter.Out.Voice(turn, me, ShortArray(2400), 24000))
                }
            }
            override fun audio(turn: Long, pcm: ShortArray) { fed[turn] = fed.getValue(turn) + pcm.size }
            override fun end(turn: Long) { scope.backgroundScope.launch { delay(maxOf(lag, 400)); talk.on(Interpreter.Out.Done(turn)) } }
            override fun pause(turn: Long) { if (again) scope.backgroundScope.launch { delay(300); talk.on(if (who == Who.Me) Interpreter.Out.Heard(turn, Who.Me, mine, Lang.Bn) else Interpreter.Out.Heard(turn, Who.Them, theirs, Lang.Ml)) } }
            override fun drop(turn: Long) { dropped += turn }
            override fun close() {}
        }
        val live = Fake(); val phone = Fake(alone = true)
        init { talk = Talk(scope.backgroundScope, { scope.currentTime }, mouth, { delay(40); done }, { rules }, { live }, { if (it === live) phone else null }, { "Where is the bus?" }, { t, l -> asked += t to l; delay(slow); if (voiceless) null else Sound(ShortArray(2400), 24000) }) ; talk.start(); talk.watch() }
        suspend fun speech(ms: Int) = play(ms, loudFrame, .95f)
        suspend fun silence(ms: Int) = play(ms, stillFrame, .02f)
        private suspend fun play(ms: Int, f: ShortArray, p: Float) = repeat(ms / 32) { talk.frame(f, p); delay(32) }
        val lines get() = talk.state.value.lines
    }

    /** A market: the detector hears speech all the time, and it is right. The app used to wait for a silence that never came. */
    @Test fun inACrowdItStillNoticesTheEndOfASentence() {
        val d = java.util.Random(5); fun noise(db: Double) = ShortArray(512) { (d.nextGaussian() * Math.pow(10.0, db / 20)).toInt().coerceIn(-32768, 32767).toShort() }
        val f = Front(); var begins = 0; repeat(400) { if (f.of(noise(52 + d.nextGaussian() * 1.5), .9f, false)) begins++ }; assertTrue("the crowd itself counted $begins times", begins < 12)
        f.begin(); var heard = 0; repeat(120) { i -> if (f.of(noise(if (i % 25 < 3) 53.0 else 67 + d.nextGaussian() * 3), .95f, true)) heard++ }; assertTrue("$heard of 105", heard > 95)
        var still = 0; repeat(40) { if (f.of(noise(52 + d.nextGaussian() * 1.5), .9f, true)) still++ }; assertTrue("the crowd was taken for the speaker $still times", still <= 3)
    }
    /** No filter makes up for a crowd that is as loud as the speaker, but holding the phone closer does. So the app has to notice it, and only then. */
    @Test fun itNoticesWhenThePlaceIsTooLoud() {
        for ((above, loud) in listOf(40.0 to false, 28.0 to false, 24.0 to false, 13.0 to true, 9.0 to true)) {
            val d = java.util.Random(8); fun noise(db: Double) = ShortArray(512) { (d.nextGaussian() * Math.pow(10.0, db / 20)).toInt().coerceIn(-32768, 32767).toShort() }
            val f = Front(); repeat(100) { f.of(noise(30.0), .8f, false) }; f.begin(); repeat(90) { i -> f.of(noise(if (i % 25 < 3) 30.0 else 30 + above + d.nextGaussian() * 2), .95f, true) }; repeat(20) { f.of(noise(30.0), .8f, true) }; assertEquals("$above dB above the place", loud, f.drowned)
        }
    }
    @Test fun inAQuietRoomASoftVoiceCountsToo() {
        val f = Front(); val d = java.util.Random(6); fun noise(db: Double) = ShortArray(512) { (d.nextGaussian() * Math.pow(10.0, db / 20)).toInt().toShort() }
        repeat(100) { f.of(noise(18.0), .02f, false) }; var ok = 0; repeat(60) { if (f.of(noise(38 + d.nextGaussian() * 4), .9f, true)) ok++ }; assertTrue("$ok of 60", ok >= 57)
    }

    /** Seen on 29 December 2026: Google sent the words and no voice at all. Then the phone says them itself. */
    @Test fun wordsWithoutAVoiceAreSaidByThePhone() = runTest {
        val s = Stage(this); s.who = Who.Me; s.dumb = true; s.silence(500); s.speech(1500); s.silence(3000); assertEquals(1, s.said.size); assertEquals(listOf("ബസ് എവിടെ" to Lang.Ml), s.asked); assertEquals(Voice.Said, s.talk.state.value.lines.single().voice)
    }
    /** Google's voice breaks, its words do not. So the phone says them itself, and nothing of Google's voice may reach the loudspeaker. */
    @Test fun thePhonesOwnVoiceSaysGooglesWords() = runTest {
        for (me in listOf(Who.Me, Who.Them)) {
            val s = Stage(this, Talk.Rules(aloud = true, own = true)); s.who = me; s.slow = 300; s.silence(500); s.speech(1500); s.silence(3500)
            assertEquals(listOf(if (me == Who.Me) "ബസ് എവിടെ" to Lang.Ml else "Where are you going" to Lang.En), s.asked); assertEquals(1, s.said.size); assertEquals(listOf(2400), s.whole); assertTrue(s.google.isEmpty())
            assertEquals(1, s.finished.size); assertEquals(Voice.Said, s.lines.single().voice); assertEquals(Phase.Listening, s.talk.state.value.phase)
        }
    }
    /** The first sentence is made while the rest is still coming in. Every word is said once, in the right order, and "that was all" comes once, after the last bit. */
    @Test fun aLongAnswerIsSaidBitByBit() = runTest {
        val s = Stage(this, Talk.Rules(own = true)); s.who = Who.Me; s.dumb = true; s.slow = 400; s.silence(500); s.speech(1500); s.silence(100); val id = s.lines.single().id
        // the made-up translator has said "ബസ് എവിടെ" by now. Google goes on with the same sentence, piece by piece
        for (x in listOf("ബസ് എവിടെ?", "ബസ് എവിടെ? ഇന്ന് വൈകും, ട്രെയിൻ", "ബസ് എവിടെ? ഇന്ന് വൈകും, ട്രെയിൻ 10.30ന് വരും. ഗേറ്റ്", "ബസ് എവിടെ? ഇന്ന് വൈകും, ട്രെയിൻ 10.30ന് വരും. ഗേറ്റ് തുറക്കുമോ")) { s.talk.on(Interpreter.Out.Said(id, Who.Me, x)); s.silence(160) }
        s.silence(4000); assertEquals(listOf("ബസ് എവിടെ?", "ഇന്ന് വൈകും, ട്രെയിൻ 10.30ന് വരും.", "ഗേറ്റ് തുറക്കുമോ"), s.asked.map { it.first }); assertEquals(3, s.whole.size); assertEquals(1, s.finished.size); assertEquals(1, s.said.size)
    }
    /** No voice for this language on the phone: then Google's is better than silence. */
    @Test fun withoutAPhoneVoiceGooglesIsUsed() = runTest {
        val s = Stage(this, Talk.Rules(own = true)); s.who = Who.Me; s.voiceless = true; s.silence(500); s.speech(1500); s.silence(3500)
        assertEquals(1, s.said.size); assertTrue(s.whole.isEmpty()); assertEquals(listOf(2400), s.google); assertEquals(Voice.Said, s.lines.single().voice)
    }
    /** What Google complains about is kept for the log, but never the key. */
    @Test fun theKeyIsNeverWrittenDown() {
        Live.complain(429, 0, "You exceeded your quota.\n  key=abc123&x=1 AIzaSyD-EXAMPLE_ONLY end"); assertEquals("429 0 You exceeded your quota. (key)&x=1 (key) end", Live.complaint)
    }
    @Test fun whereTheVoiceTakesABreath() {
        fun cut(s: String, from: Int = 0) = s.substring(from, Talk.Bits.end(s, from))
        assertEquals("I will be late today,", cut("I will be late today, the train")); assertEquals("", cut("Yes, I need")); assertEquals("", cut("It costs 3,500 rupees")); assertEquals("", cut("It costs 8.")); assertEquals("It costs 8.5 rupees.", cut("It costs 8.5 rupees. And"))
        assertEquals("", cut("Pay Rs. 500 to")); assertEquals("", cut("Room No. 5 is")); assertEquals("No.", cut("No. I need")); assertEquals("Yes.", cut("Yes. I need")); assertEquals("আজ আমার দেরি হবে।", cut("আজ আমার দেরি হবে। গেটটা")); assertEquals("One. Two.", cut("One. Two. Three")); assertEquals("", cut("One. Two, or three and four, and", 4)); assertEquals("OK.", cut("OK. So")); assertEquals("", cut(""))
    }
    /** Google had more to say after all, in many pieces. "That was all" may only be said once more, not after every piece: each time the loudspeaker was switched off and on. */
    @Test fun morePiecesAreOneVoice() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(500); s.speech(1500); s.silence(2500); val id = s.said.single().first; val before = s.finished.count { it == id }
        repeat(6) { s.talk.on(Interpreter.Out.Voice(id, Who.Me, ShortArray(6000), 24000)); s.silence(256) }; assertEquals(before, s.finished.count { it == id })
        s.talk.on(Interpreter.Out.Done(id)); s.silence(64); assertEquals(before + 1, s.finished.count { it == id })
    }
    @Test fun theirWordsAppearAndThePhoneStaysSilent() = runTest {
        val s = Stage(this); s.silence(500); s.speech(2000); s.silence(2000)
        val l = s.lines.single()
        assertEquals(Who.Them, l.who); assertEquals("Where are you going", l.said); assertEquals("എവിടെ പോകുന്നു", l.heard); assertFalse(l.live)
        assertTrue(s.said.isEmpty())
    }

    /** Two people, one phone between them. Nobody presses anything. */
    @Test fun thePhoneIsTheInterpreterBetweenTwoPeople() = runTest {
        val s = Stage(this, rules = Talk.Rules(aloud = true)); s.silence(500)
        for ((i, who) in listOf(Who.Them, Who.Me, Who.Them, Who.Me, Who.Them).withIndex()) {
            s.who = who; s.speech(2200); val stopped = currentTime; s.silence(1000)
            assertEquals(i + 1, s.said.size); val wait = s.said.last().second - stopped; println("$who: spoke $wait ms after the last word"); assertTrue("waited $wait", wait in 400..900)
            val l = s.lines.last(); assertEquals(who, l.who); assertEquals(Voice.Speaking, l.voice); assertEquals(who == Who.Them, s.talk.state.value.tellsMe); assertEquals(Phase.Speaking, s.talk.state.value.phase)
            s.silence(1900); assertEquals(Voice.Said, s.lines.last().voice); assertEquals(Phase.Listening, s.talk.state.value.phase)
        }
        assertEquals(5, s.lines.size); assertEquals(5, s.said.map { it.first }.toSet().size)
    }

    /** The model that hears the end of a sentence does not know Malayalam. On the phone, 29 December 2026: translated before the last word was over, and said 1.7 s after it. */
    @Test fun aFinishedVerbIsAnEnd() = runTest {
        for ((text, from) in listOf("അഞ്ചരയ്ക്ക് റെഡിയായി നിൽക്ക് ആ" to 850, "നാളെ പറ്റില്ല" to 850, "ഞാൻ നാളെ രാവിലെ" to 1350)) {
            val s = Stage(this, rules = Talk.Rules(aloud = true), done = false); s.theirs = text; s.again = true; s.silence(300); s.speech(2000); val stopped = currentTime; s.silence(2000)
            val wait = s.said.single().second - stopped; println("$text: $wait ms"); assertTrue("$text: $wait", wait in from..from + 120)
            assertEquals("the loudspeaker wakes up once", 1, s.woken.size); assertTrue("${s.said[0].second - s.woken[0]}", s.said[0].second - s.woken[0] in 230..330)
        }
        val s = Stage(this, rules = Talk.Rules(aloud = true), done = false); s.theirs = "നാളെ പറ്റില്ല"; s.again = true; s.silence(300); s.speech(1500); s.silence(700); s.speech(1500); assertTrue("they went on", s.said.isEmpty()); s.silence(1200); assertEquals(1, s.said.size); assertEquals(2, s.woken.size)
        // Bengali: a finished verb and a breath of 0.7 s, but the listening model says that more is coming
        val b = Stage(this, done = false); b.who = Who.Me; b.mine = "আমি মাছ খাই কিন্তু ডিম খাই না"; b.again = true; b.silence(300); b.speech(1500); b.silence(730); b.speech(1500); b.silence(2500); assertEquals("one sentence", 1, b.lines.size); assertEquals(1, b.said.size)
        val quiet = Stage(this, rules = Talk.Rules(aloud = false)); quiet.silence(300); quiet.speech(1500); quiet.silence(2000); assertTrue("only to read: no loudspeaker", quiet.woken.isEmpty())
    }

    @Test fun itLetsThemFinishBeforeItTellsMe() = runTest {     // they go on after a short pause: nothing is said over their words, and nothing is left out
        val s = Stage(this, rules = Talk.Rules(aloud = true), lag = 1800); s.silence(300); s.speech(1000); s.silence(640); s.speech(3000); assertTrue("${s.said}", s.said.isEmpty()); s.silence(1000); assertEquals(1, s.said.size)
        s.silence(1700); assertEquals(listOf(1L, 2L), s.said.map { it.first }); assertEquals(listOf(1L, 2L), s.lines.map { it.id }); assertTrue(s.lines.all { it.who == Who.Them }); assertEquals(Phase.Speaking, s.talk.state.value.phase)
        s.silence(1500); assertEquals(Phase.Listening, s.talk.state.value.phase); assertTrue(s.lines.all { it.voice == Voice.Said })
    }

    @Test fun withEarbudsOnlyIHearIt() = runTest {
        val s = Stage(this, rules = Talk.Rules(aloud = true)); s.buds = true; s.silence(300); s.speech(2500); assertEquals(1, s.whispered.size); val at = s.whispered[0]; assertTrue("while they are still talking", currentTime - at > 1000)
        s.silence(1500); assertTrue(s.said.isEmpty()); assertEquals(1, s.lines.size)
        s.who = Who.Me; s.speech(1500); s.silence(900); assertEquals(1, s.said.size); assertEquals(1, s.whispered.size)      // mine still comes out loud
        s.silence(1500); s.talk.again(s.lines[0].id); s.silence(64); assertEquals(2, s.whispered.size); assertEquals(1, s.said.size)
    }

    @Test fun afterPauseItTellsMeNothing() = runTest {
        val s = Stage(this, rules = Talk.Rules(aloud = true)); s.silence(300); s.speech(1500); s.talk.pause(); s.silence(1500); assertTrue(s.said.isEmpty()); assertEquals("Where are you going", s.lines.single().said)
    }

    @Test fun iCanHearTheirsAgain() = runTest {
        val s = Stage(this); s.silence(300); s.speech(1500); s.silence(1500); assertTrue(s.said.isEmpty()); s.talk.again(s.lines.single().id); s.silence(100); assertEquals(1, s.said.size); assertTrue(s.talk.state.value.tellsMe)
    }

    @Test fun thePhoneAnswersWithinASecondOfMyLastWord() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(500); s.speech(2500); val stopped = currentTime; s.silence(1200)
        val wait = s.said.single().second - stopped
        println("spoke $wait ms after the last word")
        assertTrue("waited $wait", wait in 400..650)
        assertEquals(Voice.Speaking, s.lines.single().voice)
        s.silence(2000)
        val l = s.lines.single(); assertEquals(Voice.Said, l.voice); assertEquals("Where is the bus?", l.means); assertTrue(l.waited!! in 400..700)
    }

    @Test fun aThinkingPauseIsNotTheEnd() = runTest {
        val s = Stage(this, done = false); s.who = Who.Me; s.silence(300); s.speech(1500); s.silence(600); s.speech(1500); val stopped = currentTime; s.silence(2500)
        assertEquals(1, s.said.size); assertEquals(1, s.lines.size)
        assertTrue("${s.said.single().second - stopped}", s.said.single().second - stopped in 850..1000)      // even then within a second
    }

    @Test fun lettingGoOfTheButtonIsFasterStill() = runTest {
        val s = Stage(this); s.silence(300); s.talk.hold(true); s.speech(1500); val stopped = currentTime; s.talk.hold(false); s.silence(1000)
        val wait = s.said.single().second - stopped; println("button: $wait ms"); assertTrue("waited $wait", wait in Talk.LAST..Talk.LAST + 64)
        assertEquals(Who.Me, s.lines.single().who)
    }

    @Test fun thePhoneNeverTranslatesItself() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(300); s.speech(2000); s.silence(600)
        val before = s.fed.keys.toSet(); s.speech(1200)          // this is the loudspeaker, heard by the microphone
        assertEquals(before, s.fed.keys.toSet())
        s.silence(900); s.who = Who.Them; s.speech(1500); s.silence(1500)
        assertEquals(listOf(Who.Me, Who.Them), s.lines.map { it.who })
    }

    @Test fun aSlowTranslationWaitsForAGapInTheTalk() = runTest {
        val s = Stage(this, lag = 3000); s.who = Who.Me; s.silence(300); s.speech(800); s.silence(700); s.who = Who.Them; s.speech(2800); assertTrue(s.said.isEmpty())
        s.silence(700); assertEquals(1, s.said.size)
    }

    @Test fun whenTheInternetFailsThePhoneTakesOver() = runTest {
        val s = Stage(this); s.fails = true; s.who = Who.Me; s.silence(300); s.speech(2000); s.silence(2000)
        assertEquals(1, s.said.size); assertEquals("ബസ് എവിടെ", s.lines.single().said)
    }

    /** An interpreter who is not sure still says it. Silence would leave both waiting. The screen says that it may be wrong. */
    @Test fun anUnsureTranslationIsSpokenAndMarked() = runTest {
        val s = Stage(this, sure = false); s.who = Who.Me; s.silence(300); s.speech(2000); s.silence(1500)
        assertEquals(1, s.said.size); assertFalse(s.lines.single().sure)
    }

    @Test fun onlyWhenIHoldTheButton() = runTest {
        val s = Stage(this, rules = Talk.Rules(auto = false)); s.who = Who.Me; s.silence(300); s.speech(1500); s.silence(2000)
        assertTrue(s.said.isEmpty()); assertEquals(Who.Them, s.lines.single().who)
        s.talk.myTurn(); s.silence(200); assertTrue(s.talk.state.value.myTurn); s.speech(1200); s.silence(1500); assertEquals(1, s.said.size); assertFalse(s.talk.state.value.myTurn)
    }

    /** Swap: only one side is speaking, whatever the languages sound like. */
    @Test fun iChooseWhoIsSpeaking() = runTest {
        val s = Stage(this, rules = Talk.Rules(aloud = true)); s.who = Who.Them; s.talk.side(Who.Me); s.silence(300); assertEquals(Who.Me, s.talk.state.value.only); s.speech(1500); s.silence(2600); assertEquals(Who.Me, s.lines.single().who); assertEquals("ബസ് എവിടെ", s.lines.single().said); assertEquals(1, s.said.size)
        s.who = Who.Me; s.talk.side(Who.Them); s.silence(200); s.speech(1500); s.silence(2600); assertEquals(Who.Them, s.lines.last().who); assertEquals(2, s.said.size)
        s.talk.side(null); s.silence(200); assertNull(s.talk.state.value.only); s.speech(1500); s.silence(2600); assertEquals(Who.Me, s.lines.last().who); assertEquals(3, s.said.size)
    }

    /** I take a breath and go on: the phone does not start in between, and nothing I say is lost. */
    @Test fun goingOnAfterABreath() = runTest {
        val s = Stage(this, lag = 1700); s.who = Who.Me; s.silence(300); s.speech(1000); s.silence(576); s.speech(1500); assertTrue("${s.said}", s.said.isEmpty()); s.silence(1300); assertEquals(1, s.said.size); s.silence(1600); assertEquals(listOf(1L, 2L), s.said.map { it.first })
    }

    @Test fun sayAgainWorksWhileItSpeaks() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(300); s.speech(1500); s.silence(1200); assertEquals(1, s.said.size); s.talk.again(s.lines.single().id); s.silence(100); assertEquals(2, s.said.size); assertEquals(Phase.Speaking, s.talk.state.value.phase)
        s.silence(1900); assertEquals(Phase.Listening, s.talk.state.value.phase); s.talk.again(s.lines.single().id); s.silence(300); s.talk.hush(); s.silence(300); assertEquals(3, s.said.size); assertEquals(Phase.Listening, s.talk.state.value.phase)
    }

    @Test fun aNoiseLeavesNothingBehind() = runTest {
        val s = Stage(this); s.silence(300); s.speech(64); s.silence(1000); assertTrue(s.fed.isEmpty()); assertTrue(s.lines.isEmpty())
    }

    @Test fun pauseStopsEverything() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(300); s.speech(2000); s.silence(700); assertEquals(1, s.said.size)
        s.talk.pause(); s.silence(300); assertNull(s.speaking); assertEquals(Phase.Off, s.talk.state.value.phase)
        val n = s.fed.size; s.speech(1000); s.silence(1000); assertEquals(n, s.fed.size)
    }

    @Test fun pausingFinishesTheSentenceFirst() = runTest {
        val s = Stage(this); s.who = Who.Them; s.silence(300); s.speech(1500); s.talk.pause(); s.silence(1500)
        val l = s.lines.single(); assertEquals("Where are you going", l.said); assertFalse(l.live); assertEquals(Phase.Off, s.talk.state.value.phase)
        s.who = Who.Me; s.talk.start(); s.silence(300); s.speech(1500); s.talk.pause(); s.silence(1000); assertEquals(1, s.said.size)      // tapping "done" after speaking
        s.silence(1500); assertEquals(Phase.Off, s.talk.state.value.phase)
    }

    @Test fun duringAPhoneCallItStaysSilent() = runTest {
        val s = Stage(this); s.who = Who.Me; s.silence(300); s.speech(1500); s.talk.pause(silent = true); s.silence(2000); assertTrue(s.said.isEmpty()); assertEquals("ബസ് എവിടെ", s.lines.single().said)
        s.talk.again(s.lines.single().id); s.silence(100); assertEquals(1, s.said.size)
    }

    @Test fun aVoiceThatGotLostDoesNotLeaveTheAppDeaf() = runTest {
        val s = Stage(this); s.silence(300); s.talk.outside(-1); s.silence(300); assertEquals(Phase.Speaking, s.talk.state.value.phase)
        s.silence(6000); assertEquals(Phase.Listening, s.talk.state.value.phase); s.speech(1500); s.silence(1500); assertEquals(1, s.lines.size)
    }

    @Test fun onlyTheEndOfTheVoiceThatSoundsOpensTheEars() = runTest {
        val s = Stage(this); s.silence(300); s.talk.outside(-1); s.silence(64); s.talk.outside(-2); s.silence(64); s.talk.voiceEnded(-1); s.silence(64); assertEquals(Phase.Speaking, s.talk.state.value.phase)
        s.talk.voiceEnded(-2); s.silence(64); assertEquals(Phase.Listening, s.talk.state.value.phase)
    }

    @Test fun aTappedAnswerIsPartOfTheConversation() = runTest {
        val s = Stage(this); s.silence(300); s.speech(1500); s.silence(1500); s.talk.tell("Yes", "അതെ", Lang.En); s.silence(64)
        assertEquals(listOf(Who.Them, Who.Me), s.lines.map { it.who }); assertEquals("അതെ", s.lines.last().said); s.who = Who.Them; s.speech(1500); s.silence(1500); assertEquals(3, s.lines.map { it.id }.toSet().size)
    }

    @Test fun longSpeechesAreCutAtABreath() = runTest {
        val s = Stage(this, done = false); s.silence(300); repeat(4) { s.speech(9000); s.silence(200) }; s.silence(1500)
        assertTrue("${s.fed}", s.fed.size >= 2)
    }
}
