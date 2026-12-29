package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Turns speech in one language into text. */
fun interface Ear { fun hear(pcm: ShortArray): Understood }
class Sound(val pcm: ShortArray, val rate: Int)

/**
 * The phone on its own, no internet. It listens with one recogniser per language and believes the one that is more certain.
 * It starts working as soon as somebody pauses, so most of the work is done when the sentence is really over.
 */
class PhoneInterpreter(
    private val both: Both, private val ear: (Lang) -> Ear?, private val words: Words, private val voice: suspend (String, Lang) -> Sound?,
    private val scope: CoroutineScope, private val work: CoroutineDispatcher, private val out: (Interpreter.Out) -> Unit,
) : Interpreter {
    override val alone = true
    private class Turn(val id: Long, val only: Who?) { val audio = ArrayList<ShortArray>(); var n = 0; var job: Job? = null; var result: Result? = null; var ended = false }
    private class Result(val who: Who, val heard: String, val said: Words.Out?, val sound: Sound?)
    private val turns = LinkedHashMap<Long, Turn>()

    @Synchronized override fun begin(turn: Long, only: Who?) { turns[turn] = Turn(turn, only) }
    @Synchronized override fun audio(turn: Long, pcm: ShortArray) { turns[turn]?.let { it.audio += pcm; it.n += pcm.size } }
    @Synchronized override fun pause(turn: Long) { turns[turn]?.let { start(it) } }
    @Synchronized override fun end(turn: Long) { val t = turns[turn] ?: return; t.ended = true; if (t.result != null) finish(t) else if (t.job?.isActive != true) start(t) }
    @Synchronized override fun drop(turn: Long) { turns.remove(turn)?.job?.cancel() }
    @Synchronized override fun close() { turns.values.forEach { it.job?.cancel() }; turns.clear() }

    private fun start(t: Turn) {
        t.job?.cancel(); t.result = null
        val pcm = ShortArray(t.n); var i = 0; for (a in t.audio) { a.copyInto(pcm, i); i += a.size }
        t.job = scope.launch(work) {
            val r = try { run(t, pcm) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
            synchronized(this@PhoneInterpreter) { if (turns[t.id] === t && t.job === coroutineContext[Job]) { t.result = r ?: Result(t.only ?: Who.Them, "", null, null); if (t.ended) finish(t) } }
        }
    }

    private suspend fun run(t: Turn, pcm: ShortArray): Result = coroutineScope {
        val them = if (t.only != Who.Me) ear(both.theirs)?.let { e -> async { e.hear(pcm) } } else null
        val me = if (t.only != Who.Them) ear(both.mine)?.let { e -> async { e.hear(pcm) } } else null
        val a = them?.await(); val b = me?.await(); ensureActive()
        val who = t.only ?: if (b == null || b.text.isBlank() || (a != null && a.text.isNotBlank() && a.trust >= b.trust)) Who.Them else Who.Me
        val heard = (if (who == Who.Them) a else b)?.text.orEmpty(); val from = both.of(who)
        if (heard.isBlank()) return@coroutineScope Result(who, "", null, null)
        out(Interpreter.Out.Heard(t.id, who, heard, from))
        val to = both.into(who); val own = words.translate(heard, from, to); val said = own ?: words.translate(heard, from, Lang.En)
        ensureActive()
        if (said != null) out(Interpreter.Out.Said(t.id, who, said.text, said.sure))
        Result(who, heard, said, if (said != null && said.text.isNotBlank()) voice(said.text, if (own != null) to else Lang.En) else null)
    }

    private fun finish(t: Turn) {
        val r = t.result ?: return; turns.remove(t.id)
        if (r.heard.isNotBlank()) {
            out(Interpreter.Out.Turned(t.id, r.who)); out(Interpreter.Out.Heard(t.id, r.who, r.heard, both.of(r.who)))
            r.said?.let { out(Interpreter.Out.Said(t.id, r.who, it.text, it.sure)) }
            r.sound?.let { out(Interpreter.Out.Voice(t.id, r.who, it.pcm, it.rate, whole = true)) }
        }
        out(Interpreter.Out.Done(t.id))
    }
}
