package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** What was said in a piece of sound, with full stops and commas where the speaker paused. */
data class Heard(val text: String, /** How certain it is of the letters, 0 to 1. */ val trust: Float, /** Seconds of silence before the first and after the last word. */ val before: Float = 0f, val after: Float = 0f)
/** Turns speech into text, whichever of these languages it is. */
fun interface Ear { fun hear(pcm: ShortArray, langs: Set<Lang>): Heard }
class Sound(val pcm: ShortArray, val rate: Int)

/**
 * The phone on its own, no internet and no limits. It listens along while somebody talks: what lies before a pause is understood and kept,
 * so when the sentence is over only the last bit of the work is left. Nobody has to say whose turn it is, the letters tell it.
 */
class PhoneInterpreter(
    private val both: Both, private val ear: Ear, private val words: (String, Lang, Lang) -> Words.Out?, private val voice: suspend (String, Lang) -> Sound?,
    private val scope: CoroutineScope, private val work: CoroutineDispatcher, private val wrong: (Throwable) -> Unit = {},
    /** The translator may drop what it is doing: more was said, and it has to start again anyway. */ private val stop: () -> Unit = {},
    /** Somebody began to speak: soon the translator will be needed. */ private val soon: () -> Unit = {},
    private val out: (Interpreter.Out) -> Unit,
) : Interpreter {
    private class Bit(val said: Words.Out, val sound: Sound?)
    private class Turn(val id: Long, val only: Who?) {
        val audio = ArrayList<ShortArray>(); var n = 0
        /** Understood for good, up to this sample. */ val kept = ArrayList<Heard>(); var from = 0
        /** What came after that, and up to which sample it was heard. It is heard again when more is said. */ var tail: Heard? = null; var tailTo = 0; var cutAt = 0
        /** Up to here it was listened to last, and whether that was only to be early, in the middle of the talking. */ var seen = 0; var ahead = false
        var job: Job? = null; var ended = false; var gone = false
        /** Ready to be said, in order. `given`: how many of them are out already. */ val ready = ArrayList<Bit>(); /** What those sentences were in the speaker's words, if they were handed over before the last sound was understood. */ val early = ArrayList<String>(); var given = 0; var complete = false; var who: Who? = null; var heard = ""; var lang: Lang? = null; var turned = false
        /** A sentence is translated and voiced only once, however often the rest changes. */ val known = HashMap<String, Bit>()
        /** The same without the voice, which takes a moment longer. */ val told = HashMap<String, Words.Out>()
        fun sound(a: Int, z: Int): ShortArray { val o = ShortArray(z - a); var at = 0; for (p in audio) { val s = maxOf(a, at); val e = minOf(z, at + p.size); if (s < e) p.copyInto(o, s - a, s - at, e - at); at += p.size; if (at >= z) break }; return o }
    }
    private val turns = LinkedHashMap<Long, Turn>()
    private val listening = Any(); private val translating = Any()      // one piece of sound after the other, and one sentence after the other: whoever waits may find it done

    /** Whose last sentence is being translated right now. */ private var busy: Job? = null

    @Synchronized override fun begin(turn: Long, only: Who?) { turns[turn] = Turn(turn, only); soon() }
    @Synchronized override fun audio(turn: Long, pcm: ShortArray) {
        val t = turns[turn] ?: return; t.audio += pcm; t.n += pcm.size
        if (t.n - maxOf(t.from, t.cutAt) > LONG) { val a = maxOf(t.from, t.cutAt); t.cutAt = a + Pieces.quietest(t.sound(a, t.n), LONG * 4 / 9, t.n - a - 3200); start(t, t.cutAt, keep = true) }      // no pause for nine seconds
        else if (ahead > 0 && t.job?.isActive != true && t.n - maxOf(t.from, t.seen) > ahead * (RATE_IN / 1000)) start(t, t.n, keep = false, ahead = true)      // whoever talks without a pause has finished a sentence by now
    }
    @Synchronized override fun pause(turn: Long) { turns[turn]?.let { start(it, it.n, keep = it.n - it.from > KEEP) } }
    @Synchronized override fun end(turn: Long) { val t = turns[turn] ?: return; t.ended = true; if (t.job == null || t.ahead) start(t, t.n, false) else give(t) }
    @Synchronized override fun drop(turn: Long) { turns.remove(turn)?.let { it.gone = true; it.job?.cancel() } }
    @Synchronized override fun close() { turns.values.forEach { it.gone = true; it.job?.cancel() }; turns.clear() }

    private fun start(t: Turn, to: Int, keep: Boolean, ahead: Boolean = false) {
        t.job?.let { it.cancel(); if (it === busy) stop() }; t.complete = false; t.seen = to; t.ahead = ahead
        while (t.ready.size > t.given) t.ready.removeLast()      // made from what was heard so far. The next listening may hear it differently, and then it would be said twice or not at all
        t.job = scope.launch(work) {
            try { run(t, to, keep, ahead) } catch (e: CancellationException) { throw e } catch (e: Throwable) { wrong(e) }
            synchronized(this@PhoneInterpreter) { if (t.job === coroutineContext[Job] && !ahead) { t.complete = true; give(t) } }
        }
    }

    private suspend fun run(t: Turn, to: Int, keep: Boolean, ahead: Boolean) {
        val job = kotlin.coroutines.coroutineContext; val langs = t.only?.let { setOf(both.of(it)) } ?: setOf(both.mine, both.theirs)
        // Hearing cannot be stopped in the middle, so what it found is kept even when the speaker has gone on meanwhile.
        synchronized(listening) {
            job.ensureActive(); val from = synchronized(this) { t.from }
            if (to > from) {
                fun hear(a: Int) = ear.hear(synchronized(this) { t.sound(a, to) }, langs).let { if (it.trust < Pieces.GUESS) Heard("", 0f, it.before, it.after) else it }
                var h = hear(from); val before = synchronized(this) { t.tail }; val at = t.tailTo
                // With more of the crowd in it, the same sentence may be understood worse than before. What was understood once is kept then, and only the rest is heard again.
                if (before != null && at in from + 1..to && letters(h.text) < letters(before.text) * .7f) { synchronized(this) { t.kept += before; t.from = at; t.tail = null }; h = if (to - at > RATE_IN / 3) hear(at) else Heard("", 0f) }
                synchronized(this) { if (keep) { if (h.text.isNotBlank()) t.kept += h; t.from = maxOf(t.from, to); t.tail = null } else { t.tail = h; t.tailTo = to } }
            }
        }
        job.ensureActive()
        val text = synchronized(this) { join(t.kept + listOfNotNull(t.tail)) }
        if (text.isBlank()) { synchronized(this) { if (t.job === job[Job]) { t.ready.clear(); t.heard = "" } }; return }
        val lang = t.only?.let { both.of(it) } ?: speaks(text); val who = t.only ?: both.who(lang) ?: Who.Them; val into = both.into(who)
        synchronized(this) { if (t.job !== job[Job]) return; t.who = who; t.lang = lang; t.heard = text }
        out(Interpreter.Out.Heard(t.id, who, text, lang))
        val all = Words.sentences(synchronized(this) { rest(text, t.early) }, lang).let { if (ahead) it.dropLast(1) else it }      // the last one is not over yet
        for ((i, s) in all.withIndex()) {
            val key = "$into $s"; val bit = synchronized(this) { t.known[key] } ?: run {
                val o = synchronized(translating) { job.takeIf { i == all.size - 1 }?.ensureActive(); synchronized(this) { t.told[key] } ?: translate(s, lang, into, job[Job].takeIf { i == all.size - 1 }).also { o -> if (o.text.isNotBlank()) synchronized(this) { t.told[key] = o } } }
                job.ensureActive()
                if (o.text.isNotBlank()) synchronized(this) { if (t.job === job[Job]) out(Interpreter.Out.Said(t.id, who, (t.ready.map { it.said.text } + o.text).joinToString(" "), o.sure && t.ready.all { it.said.sure })) }
                Bit(o, if (o.text.isBlank()) null else voice(o.text, into)).also { b -> synchronized(this) { t.known[key] = b } }
            }
            job.ensureActive(); synchronized(this) { if (t.job !== job[Job]) return; t.ready += bit; give(t) }
        }
    }

    /** `last`: the job, if more may still be said of this sentence. Then it can be stopped. If somebody else was meant by that, it is done again: nothing may get lost. */
    private fun translate(s: String, from: Lang, to: Lang, last: Job?): Words.Out {
        synchronized(this) { busy = last }
        try { var o = words(s, from, to); if (o?.text.isNullOrBlank() && last?.isActive != false && !s.isBlank()) o = words(s, from, to); return o ?: Words.Out("", false) } finally { synchronized(this) { if (busy === last) busy = null } }
    }

    /** Hands over what is ready, once the speaker has stopped. The first sentence does not wait for the others. */
    private fun give(t: Turn) {
        if (!t.ended || t.gone) return
        val who = t.who
        // The end is still being listened to, but whole sentences lie before it that no longer change.
        if (!t.complete && t.given == t.ready.size && t.early.isEmpty() && who != null && t.kept.isNotEmpty()) for (s in Words.sentences(join(t.kept), both.of(who)).dropLast(1)) { t.ready += t.known["${both.into(who)} $s"] ?: break; t.early += s }
        if (t.heard.isNotBlank() && who != null && (t.ready.isNotEmpty() || t.complete)) {
            if (!t.turned) { t.turned = true; out(Interpreter.Out.Turned(t.id, who)); out(Interpreter.Out.Heard(t.id, who, t.heard, t.lang)) }
            if (t.given < t.ready.size) out(Interpreter.Out.Said(t.id, who, t.ready.joinToString(" ") { it.said.text }.trim(), t.ready.all { it.said.sure }))
            while (t.given < t.ready.size) { val b = t.ready[t.given++]; b.sound?.let { s -> out(Interpreter.Out.Voice(t.id, who, if (t.given == 1) s.pcm else ShortArray(s.rate * BREATH / 1000) + s.pcm, s.rate)) } }
        }
        if (t.complete) { turns.remove(t.id); t.gone = true; out(Interpreter.Out.Done(t.id)) }
    }

    companion object {
        /** Milliseconds between two sentences of one answer. */ const val BREATH = 160
        /** Samples: so much speech before a pause is worth keeping, and so much without a pause is cut. */
        const val KEEP = 3 * RATE_IN; const val LONG = 9 * RATE_IN

        /** Milliseconds of talking without a pause after which it listens to what was said so far. 0: it waits for a pause. */ @Volatile var ahead = 3_200
        private fun letters(t: String) = t.count { it.isLetterOrDigit() }
        /** What is left of a text without its first sentences. Only letters count: commas and full stops may have changed. */
        internal fun rest(text: String, first: List<String>): String {
            var n = first.sumOf { s -> s.count { it.isLetterOrDigit() } }; if (n == 0) return text
            var i = 0; while (i < text.length && n > 0) if (text[i++].isLetterOrDigit()) n--
            while (i < text.length && !text[i].isLetterOrDigit()) i++; return text.substring(i)
        }
        internal fun join(all: List<Heard>): String {
            val b = StringBuilder(); var last: Heard? = null
            for (h in all) { if (h.text.isBlank()) continue; last?.let { l -> if (b.last() !in ".,?!।") { val gap = l.after + h.before; b.append(if (gap >= Pieces.STOP) "." else if (gap >= Pieces.COMMA) "," else "") }; b.append(' ') }; b.append(h.text); last = h }
            return b.toString()
        }
        /**
         * Everybody uses English words, "bus stop next junction ആണ്" is Malayalam all the same, and "I am going to തൃശ്ശൂർ" is English. So an Indian script wins,
         * unless it is only a small part and the rest is held together by English grammar.
         */
        internal fun speaks(text: String): Lang {
            val n = Lang.entries.associateWith { l -> text.count { it.isLetter() && Lang.ofScript("$it$it") == l } }; val own = n.filterKeys { it != Lang.En }.maxBy { it.value }
            return if (own.value < 2) Lang.En else if (own.value * 3 >= n.values.sum() || Words.grammar(text) < 2) own.key else Lang.En
        }
    }
}
