package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class Voice { None, Waiting, Speaking, Said }

/** One thing somebody said. */
data class Line(
    val id: Long, val who: Who, val at: Long,
    /** The words as they were spoken. */ val heard: String = "",
    /** The same in the other language. */ val said: String = "",
    val lang: Lang? = null,
    /** Still coming in. */ val live: Boolean = true,
    val voice: Voice = Voice.None,
    /** Milliseconds between your last word and the first sound of the phone. */ val waited: Int? = null,
    /** What they hear, translated back, so you can see what was said for you. */ val means: String? = null,
    val sure: Boolean = true,
)

enum class Phase { Off, Listening, Hearing, Speaking }

data class TalkState(
    val phase: Phase = Phase.Off,
    val lines: List<Line> = emptyList(),
    /** The next (or current) sentence is known to be yours: you hold or tapped the button. */ val myTurn: Boolean = false,
    /** The phone could not make out the last thing you said. */ val missed: Boolean = false,
    /** The place is so loud that the last sentence was hard to hear. */ val drowned: Boolean = false,
    /** Nothing can translate yet: the download is not there. */ val notReady: Boolean = false,
    /** You chose who is speaking: only that side is heard. Null: both, and the app finds out by itself who it is. */ val only: Who? = null,
) {
    /** The phone is telling you what they said. Otherwise, when it speaks, it speaks their language for you. */
    val tellsMe get() = phase == Phase.Speaking && lines.lastOrNull { it.voice == Voice.Speaking }?.who == Who.Them
}

/** The loudspeaker for everybody around, and the earbuds for you alone. */
interface Mouth {
    /** One sentence, complete. */
    fun say(turn: Long, pcm: ShortArray, rate: Int)
    /** Nothing more is coming for this one. */
    fun finish(turn: Long)
    fun stop()
    /** It will speak in a moment, as far as anybody can tell: time to wake the loudspeaker up. */
    fun expect() {}
    /** You wear earbuds. */
    val ear: Boolean get() = false
    /** Their words in your language, into your earbuds only. */
    fun whisper(pcm: ShortArray, rate: Int) {}
}

/**
 * The conversation itself, with the phone as the interpreter between two people. It gets sound from the microphone and decides
 * who is talking, when a sentence is over, what to show, and when the phone speaks: their words to you in your language, yours to
 * them in theirs. Everything happens in one lane, one event after the other.
 */
class Talk(
    private val scope: CoroutineScope, private val now: () -> Long, private val mouth: Mouth,
    /** Is this sentence finished, or is the speaker only thinking? */ private val finished: suspend (ShortArray) -> Boolean,
    private val rules: () -> Rules,
    private val pick: () -> Interpreter?,
    private val translateBack: suspend (String) -> String? = { null },
    /** Says words with the phone's own voice. */
    private val speakIt: suspend (String, Lang) -> Sound? = { _, _ -> null },
    private val save: (Line) -> Unit = {},
    /** Somebody may speak now: a good moment to get the translator ready, so that no time is lost when they do. */ private val expect: () -> Unit = {},
) {
    data class Rules(
        /** Speak whenever you talk. Off: only when you hold the button. */ val auto: Boolean = true,
        /** Silence after a finished sentence before the phone answers. */ val fast: Int = 500,
        /** Silence after an unfinished one. */ val slow: Int = 900,
        /** Say their words to you too. Off: you only read them. */ val aloud: Boolean = false,
        val both: Both = Both(),
    )
    private class Turn(val id: Long, val started: Long, val only: Who?, val by: Interpreter?, val both: Both) {
        val audio = ArrayList<ShortArray>(); var samples = 0
        var loudest = started; var ended = 0L; var who: Who? = only
        var done = false; var sure = true; var asked = false
        /** The phone began to say it. */ var released = false
        /** How many pieces of its voice went to the loudspeaker. */ var handed = 0; /** And how many of them were heard to the end. */ var over = 0
        /** It let somebody go on talking, once. In a crowd it would do that for ever. */ var gave = false
        /** You stopped the phone in the middle of it. */ var hushed = false
        /** It was said with the button held down. */ var held = false
        /** Cut only because it was so long: the speaker may go on at once. */ var notBefore = 0L
        /** Everything up to this pause has been understood. */ var fresh = false
        /** The loudspeaker was already woken up for it. */ var woken = false
        /** Since when it has been waiting for somebody else to finish. */ var waits = 0L
        private val voices = Array(2) { ArrayList<Interpreter.Out.Voice>() }
        fun voice(side: Who) = voices[side.ordinal]
        /** What the phone can say about it: their words in your language, or yours in theirs. */
        val voice get() = voice(who ?: Who.Me)
        val heard = arrayOf("", ""); val said = arrayOf("", ""); var lang: Lang? = null
        /** Judged by the language heard. */ val sounds get() = lang?.let { both.who(it) }
        fun guess() = who ?: sounds?.takeIf { Lang.Ml !in both } ?: if (said[0].isNotBlank() || sounds == Who.Them) Who.Them else if (said[1].isNotBlank()) Who.Me else Who.Them
        fun tail(max: Int): ShortArray { val all = ShortArray(samples); var i = 0; for (a in audio) { a.copyInto(all, i); i += a.size }; return if (samples <= max) all else all.copyOfRange(samples - max, samples) }
    }

    private val _state = MutableStateFlow(TalkState())
    val state: StateFlow<TalkState> = _state.asStateFlow()
    private val _level = MutableStateFlow(0f)
    /** How loud it is right now, 0 to 1: the microphone while listening, the voice while speaking. */
    val level: StateFlow<Float> = _level.asStateFlow()

    private val lane = Channel<() -> Unit>(Channel.UNLIMITED)
    init { scope.launch { for (job in lane) job() } }
    private fun post(job: () -> Unit) { lane.trySend(job) }

    private var on = false
    private var turn: Turn? = null
    private val turns = LinkedHashMap<Long, Turn>()
    private var nextId = 1L
    private val before = ArrayDeque<ShortArray>()        // the last half second, so first words are not cut off
    private val front = Front()
    private var hot = 0; private var quiet = 0; private var verdict: Boolean? = null
    private var holding = false; private var myTurnUntil = 0L
    private var loud = false; private var deafUntil = 0L  // the phone does not listen to itself
    private var sounding = false                           // off: the loudspeaker has the voice, but it is still waking up. Until then somebody may go on talking
    private var voice = 0L; @Volatile private var beat = 0L // whose voice is sounding, and its last sign of life
    private var mute = false
    private val waiting = ArrayList<Turn>()                // to be said, or said to the end, as soon as nobody talks
    private var floor: Turn? = null                        // whose words the phone is saying. Others wait until it has all of them
    private var only: Who? = null

    // ------------------------------------------------ what the app does

    fun start() = post { on = true; mute = false; reset(); show { it.copy(phase = Phase.Listening, missed = false, drowned = false, notReady = pick() == null) } }
    /** Stops listening. A sentence that was being said is still translated, and spoken if it was yours, unless `silent`. */
    fun pause(silent: Boolean = false) = post {
        silence(); on = false; mute = silent; turn?.let { cut(it) }
        holding = false; myTurnUntil = 0; reset()
        _level.value = 0f; show { it.copy(phase = Phase.Off, myTurn = false) }
    }
    /** Held down: everything you say is yours, and letting go sends it off at once. */
    fun hold(down: Boolean) = post {
        if (!on || holding == down) return@post
        holding = down
        if (down) {
            if (loud) { silence(); quietNow(); deafUntil = 0 }
            turn?.let { cut(it) }; while (before.size > 5) before.removeFirst(); begin(Who.Me)
        } else {
            myTurnUntil = 0; val t = turn; t?.loudest = now()
            if (t != null) scope.launch { delay(LAST); post { if (turn === t && !holding) end(t) } }      // the last sound is still on its way from the microphone
        }
        show { it.copy(myTurn = holding, missed = false) }
    }
    /** Only one side is speaking for now, or both again. */
    fun side(who: Who?) = post { if (only == who) return@post; only = who; turn?.let { cut(it) }; myTurnUntil = 0; show { it.copy(only = who, myTurn = false, missed = false) }; if (on) expect() }
    /** Tapped: the next sentence is yours. */
    fun myTurn() = post { if (on) { if (loud) { silence(); quietNow(); deafUntil = 0 }; myTurnUntil = if (myTurnUntil > now()) 0 else now() + 8_000; show { it.copy(myTurn = myTurnUntil > 0, missed = false) } } }
    /** Stops the voice. What still comes of it is not said either, but it can be heard with "Say again". */
    fun hush() = post { silence() }
    private fun silence() { mouth.stop(); for (t in turns.values) if (t.released && !t.done) t.hushed = true; for (t in waiting) t.hushed = true; waiting.clear(); floor = null }
    /** Says the translation of this line (again), also when the app was not sure of it. */
    fun again(id: Long) = post {
        val t = turns[id] ?: return@post
        if (t.voice.isEmpty()) return@post
        if (t.who == Who.Them && mouth.ear) { for (v in t.voice) mouth.whisper(v.pcm, v.rate); return@post }
        silence(); turn?.let { cut(it) }
        t.asked = true; t.hushed = false; t.handed = 0; t.over = 0; t.gave = false; take(t)
    }
    fun hasVoice(id: Long) = synchronized(turns) { turns[id]?.voice?.isNotEmpty() == true }
    /** The sound of something said in the last minutes, to hear it once more. */
    fun recording(id: Long): ShortArray? = synchronized(turns) { turns[id]?.takeIf { it.samples > 0 }?.tail(Int.MAX_VALUE) }
    fun clear() = post { turns.values.filter { it !== turn }.map { it.id }.forEach { forget(turns.getValue(it)) }; show { it.copy(lines = emptyList(), missed = false) } }
    fun restore(lines: List<Line>) = post { show { s -> s.copy(lines = lines.map { it.copy(live = false, voice = if (it.voice == Voice.None) Voice.None else Voice.Said) } + s.lines) }; nextId = max(nextId, (lines.maxOfOrNull { it.id } ?: 0) + 1) }
    /** The phone is about to speak for another reason, such as a phrase: close the ears. Use a negative number for the voice. */
    fun outside(id: Long) = post { for (t in turns.values) if (t.released && !t.done) t.hushed = true; floor = null; turn?.let { cut(it) }; hearNothing(id); show { it.copy(phase = Phase.Speaking) } }
    /** Something you chose to say with a tap. It belongs in the conversation too. */
    fun tell(heard: String, said: String, lang: Lang) = post { val l = Line(nextId++, Who.Me, now(), heard, said, lang, live = false, voice = Voice.Said); show { it.copy(lines = (it.lines + l).takeLast(200)) }; save(l) }

    // ------------------------------------------------ sound

    /** 32 ms from the microphone, with how sure the speech detector is that somebody talks. */
    fun frame(pcm: ShortArray, speech: Float) = post { hear(pcm, speech) }

    private fun hear(pcm: ShortArray, sure: Float) {
        if (!on || now() < deafUntil || loud && !canGiveWay()) return
        val speech = if (front.of(pcm, sure, turn != null) || holding) sure else 0f
        var sum = 0.0; for (v in pcm) sum += v * v.toDouble()
        val l = min(1f, (sqrt(sum / pcm.size) / 6000).toFloat()); _level.value += (l - _level.value) * if (l > _level.value) .5f else .18f
        val t = turn
        if (t == null) {
            before += pcm; while (before.size > 15) before.removeFirst()
            hot = if (speech > .5f) hot + 1 else if (speech < .35f) max(0, hot - 1) else hot
            if (hot >= 3) { if (loud) giveWay(); begin(if (myTurnUntil > now()) Who.Me else only ?: if (!rules().auto) Who.Them else null) }
            else if (myTurnUntil in 1 until now()) { myTurnUntil = 0; show { it.copy(myTurn = false) } }
            return
        }
        feed(t, pcm)
        // After a short pause the detector often needs half a second until it is sure again, and by then the phone had cut in. Whoever is talking already goes on talking as long as
        // something is clearly heard that may be a voice. In 12 sentences through the air, 5 had half a second of silence in them that was none. With this: 0 (31 December 2026).
        if (speech > .5f || speech > GOING && front.clear) { quiet = 0; verdict = null; t.loudest = now(); t.fresh = false; t.woken = false } else if (speech < .35f || quiet > 0) quiet += 32
        if (holding) { if (t.samples > 60 * RATE_IN) end(t); return }
        if (t.held) return                         // the button was let go, and the last sound is coming in
        if (quiet == 224) {
            t.by?.pause(t.id)
            val sound = t.tail(8 * RATE_IN)
            scope.launch { val yes = finished(sound); post { if (turn === t && quiet >= 224) { verdict = yes; close(t) } } }
        }
        close(t)
    }
    private fun close(t: Turn) {
        val long = t.samples / (RATE_IN / 1000); val r = rules()
        // Once the phone speaks, they have to stop. So it gives them a moment more to go on, as a polite interpreter does.
        val polite = r.aloud && !mouth.ear && (t.who == Who.Them || (t.who == null && t.sounds == Who.Them))
        // Only for Malayalam: in the other three the listening model knows better, and a breath in a long sentence is not its end.
        val whole = verdict != true && t.fresh && t.lang == Lang.Ml && t.heard.any { it.isNotBlank() && Clauses.complete(it, Lang.Ml) }
        // "Yes" is a whole sentence, but most people go on after it.
        val short = if (t.loudest - t.started < 700) 200 else 0
        val need = if (verdict == true) r.fast + maxOf(short, if (polite) 250 else 0) else if (whole) r.fast + 150 + (if (polite) 250 else 0) else r.slow + (if (polite) 500 else 0)
        if (quiet >= need - 288 && !t.woken && soon(t)) { t.woken = true; mouth.expect() }              // the loudspeaker needs a quarter of a second
        if (quiet >= need) end(t) else if ((long > 25_000 && quiet >= 96) || long > 40_000) { t.notBefore = now() + need; end(t) }
    }

    /** The phone is about to speak, as far as anybody can tell. */
    private fun soon(t: Turn) = on && !mute && !loud && floor == null && t.heard.any { it.isNotBlank() } && ((t.who ?: t.sounds) == Who.Me || rules().aloud && !mouth.ear)

    private fun begin(only: Who?) {
        front.begin()
        val by = pick()
        val t = Turn(nextId++, now(), only, by, rules().both); t.held = holding; turn = t; synchronized(turns) { turns[t.id] = t; while (turns.size > 8) turns.remove(turns.keys.first()) }
        quiet = 0; verdict = null; hot = 0
        by?.begin(t.id, only)
        for (a in before) feed(t, a)
        before.clear()
        show { it.copy(phase = Phase.Hearing, missed = false, notReady = by == null) }
    }
    private fun feed(t: Turn, pcm: ShortArray) { synchronized(turns) { t.audio += pcm; t.samples += pcm.size }; t.by?.audio(t.id, pcm) }

    private fun end(t: Turn) {
        // The next word may have begun in this very moment. The end of the pause goes to whoever speaks next, or "gate" arrives as "ate" (Redmi, 31 December 2026).
        val rest = min(quiet / 32, 10)
        t.ended = t.loudest; if (quiet < 224) t.by?.pause(t.id); t.by?.end(t.id); turn = null; quiet = 0; hot = 0; before.clear(); before += t.audio.takeLast(rest)
        if (myTurnUntil > 0) myTurnUntil = 0
        val drowned = front.drowned; show { it.copy(phase = if (loud) Phase.Speaking else Phase.Listening, myTurn = holding, drowned = drowned) }
        if (!t.woken && soon(t)) mouth.expect()
        pump(); release(t)
        if (t.by == null) forget(t)
        if (t.who == Who.Them && !(rules().aloud && !mouth.ear)) expect()             // nothing will be said aloud, so the next one may speak at once
    }
    /** Ends a sentence because something else takes over. Keeps what was understood so far. */
    private fun cut(t: Turn) { if (t.samples < RATE_IN / 2) { t.by?.drop(t.id); if (_state.value.lines.any { it.id == t.id && it.said.isNotBlank() }) line(t) { it.copy(live = false) } else drop(t); forget(t) } else end(t) }

    // ------------------------------------------------ what comes back

    fun on(e: Interpreter.Out) = post { receive(e) }

    private fun receive(e: Interpreter.Out) {
        val t = turns[e.turn] ?: return
        when (e) {
            is Interpreter.Out.Turned -> { t.who = e.who; words(t); release(t) }
            is Interpreter.Out.Heard -> { t.heard[e.side.ordinal] = e.text; if (e.lang != null) t.lang = e.lang; if (turn === t && quiet >= 224) t.fresh = true; words(t) }
            is Interpreter.Out.Said -> { t.said[e.side.ordinal] = e.text; t.sure = e.sure; words(t) }
            is Interpreter.Out.Voice -> if (t.who == null || t.who == e.side) voiced(t, e)
            is Interpreter.Out.Done -> done(t)
        }
    }
    private fun voiced(t: Turn, e: Interpreter.Out.Voice) {
        t.voice(e.side) += e; t.done = false                                       // more after all: it is over when the interpreter says so again
        when {
            e.side == Who.Them && mouth.ear -> if (on && rules().aloud) mouth.whisper(e.pcm, e.rate)      // into your earbuds, while they are still talking
            t.released -> more(t)
            else -> release(t)
        }
    }

    private fun words(t: Turn) {
        val who = t.guess(); val i = who.ordinal
        val heard = t.heard[i].ifBlank { t.heard[1 - i] }
        line(t, make = heard.isNotBlank() || t.said[i].isNotBlank()) { it.copy(who = who, heard = heard, said = t.said[i], lang = t.lang, sure = t.sure) }
    }

    /** Lets the phone speak, once it is certain who was talking and that they have stopped. */
    private fun release(t: Turn) {
        val who = t.who ?: return
        if (t.ended == 0L || t.released || t.hushed || t.voice.isEmpty() || (mute && !t.asked)) return
        if (who == Who.Them && (!on || !rules().aloud || mouth.ear)) return
        if (mustWait(t)) { if (t !in waiting) waiting += t; return }
        take(t)
    }
    /** The floor is free: this one is said now, and what still comes of it right after. */
    private fun take(t: Turn) {
        t.released = true; floor = t; waiting -= t
        turn?.let { if (it !== t) cut(it) }                 // only noise, or somebody who has talked for very long
        line(t) { it.copy(voice = Voice.Waiting) }; hand(t)
    }
    /** More of a voice that already began. If it had paused and somebody talks now, the rest waits for them. */
    private fun more(t: Turn) { if (t.hushed) return; if (!loud && mustWait(t)) { if (t !in waiting) waiting += t } else { if (floor == null) floor = t; hand(t) } }
    private fun hand(t: Turn) {
        if (t.hushed) { if (floor === t) floor = null; return }
        if (t.handed < t.voice.size) { hearNothing(t.id, sounds = loud && sounding); while (t.handed < t.voice.size) { val v = t.voice[t.handed++]; mouth.say(t.id, v.pcm, v.rate) } }
        if (t.done) { mouth.finish(t.id); if (floor === t) floor = null; pump() }
    }
    /** An interpreter does not talk over people, and says one thing after the other. But noise must not keep the phone silent for ever. */
    private fun mustWait(t: Turn): Boolean {
        val f = floor; if (f != null && f !== t && (loud || now() - beat < 6_000)) return true
        if (now() < t.notBefore) return true
        if (turn == null) { t.waits = 0; return false }
        // Counted from the moment it had something to say. Counted from the end of the sentence, a late piece was said right into the other person's words.
        if (t.waits == 0L) t.waits = now()
        return now() - t.waits <= if (t.who == Who.Me) 6_000 else 12_000
    }
    /** Whoever waited for a gap may be heard now, the oldest first. */
    private fun pump() { for (t in waiting.sortedBy { it.id }) { if (t !in waiting) continue; waiting -= t; if (t.released) more(t) else release(t) } }

    fun voiceStarted(id: Long) = post { if (turns[id]?.let { it.gave && it.handed <= it.over } == true) return@post; 
        if (hot > 0 && canGiveWay()) { giveWay(); begin(only ?: if (!rules().auto) Who.Them else null); return@post }        // they began again in the very same moment
        hearNothing(id); turns[id]?.let { t -> line(t) { it.copy(voice = Voice.Speaking, waited = it.waited ?: (now() - t.ended).toInt()) } }; show { it.copy(phase = Phase.Speaking) } }
    fun voiceEnded(id: Long) = post { turns[id]?.let { t -> if (t.gave && t.handed <= t.over) return@post; t.over = t.handed; line(t) { it.copy(voice = Voice.Said) } }; if (loud && id == voice) quietNow() }
    fun voiceLevel(v: Float) { beat = now(); if (loud) _level.value = v }

    private fun hearNothing(id: Long, sounds: Boolean = true) { loud = true; sounding = sounds; voice = id; beat = now(); if (sounds) { before.clear(); hot = 0 } }
    /** The phone was about to speak, and nobody has heard a sound of it yet. */
    private fun canGiveWay() = !sounding && turn == null && voice in turns && turns.values.none { it.released && it.handed > it.over && (it.gave || it.asked) }
    /** They go on talking after all. The voice is taken back, and said as soon as they are done. */
    private fun giveWay() {
        for (t in turns.values.toList()) if (t.released && t.handed > t.over) { t.handed = t.over; t.gave = true; if (t.over == 0) t.released = false; if (t !in waiting) waiting += t }
        loud = false; floor = null; mouth.stop()
    }
    private fun quietNow() { loud = false; deafUntil = now() + 220; _level.value = 0f; show { it.copy(phase = if (!on) Phase.Off else if (turn != null) Phase.Hearing else Phase.Listening) }; if (on) expect() }

    private fun done(t: Turn) {
        t.done = true
        if (!t.released) release(t) else if (t !in waiting) hand(t)
        val who = t.who; val words = who?.let { t.said[it.ordinal] } ?: ""
        if (who != null && t.voice.isEmpty() && !t.hushed && words.isNotBlank() && (who == Who.Me || (rules().aloud && !mouth.ear))) scope.launch {
            val s = runCatching { speakIt(words, Lang.ofScript(words) ?: t.both.into(who)) }.getOrNull()
            if (s != null) post { if (t.voice.isEmpty() && turns[t.id] === t) { t.voice += Interpreter.Out.Voice(t.id, who, s.pcm, s.rate); release(t) } }
        }
        val l = _state.value.lines.lastOrNull { it.id == t.id }
        if (l == null || (l.heard.isBlank() && l.said.isBlank())) {
            drop(t); if (t.only == Who.Me && t.samples > RATE_IN / 2) show { it.copy(missed = true) }
            return
        }
        line(t) { it.copy(live = false) }
        val last = _state.value.lines.first { it.id == t.id }
        if (last.who == Who.Me && last.said.isBlank()) show { it.copy(missed = true) }          // nobody has heard it
        scope.launch {
            val m = if (last.who == Who.Me && last.said.isNotBlank()) runCatching { translateBack(last.said) }.getOrNull() else null; if (m != null) post { line(t) { it.copy(means = m) } }
            post { _state.value.lines.lastOrNull { it.id == t.id }?.let(save) }
        }
    }

    // ------------------------------------------------ small things

    private fun line(t: Turn, make: Boolean = false, change: (Line) -> Line) = show { s ->
        val i = s.lines.indexOfLast { it.id == t.id }
        when {
            i >= 0 -> s.copy(lines = s.lines.toMutableList().also { it[i] = change(it[i]) })
            make -> s.copy(lines = (s.lines + change(Line(t.id, t.who ?: Who.Them, t.started))).takeLast(200))
            else -> s
        }
    }
    private fun drop(t: Turn) { forget(t); show { s -> s.copy(lines = s.lines.filter { it.id != t.id }) } }
    private fun forget(t: Turn) { synchronized(turns) { turns.remove(t.id) }; waiting -= t; if (turn === t) turn = null; if (floor === t) floor = null }
    private fun reset() { turn = null; before.clear(); hot = 0; quiet = 0; verdict = null; waiting.clear(); floor = null }
    private fun show(change: (TalkState) -> TalkState) { _state.value = change(_state.value) }

    /** Gives up waiting for a gap in the talk, and opens the ears again if a voice went missing. Call it once. */
    fun watch() = scope.launch { while (isActive) { delay(250); if (waiting.isNotEmpty() || loud) post { pump(); if (loud && now() - beat > 5_000) quietNow() } } }

    companion object { /** Milliseconds the microphone needs to hand over the last sound. */ const val LAST = 200L; /** How sure the detector has to be in the middle of a sentence. */ const val GOING = .1f }
}
