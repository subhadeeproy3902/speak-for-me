package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit

/** The rules of Google's live translation service (gemini-4-live-translate), from ai.google.dev/gemini-api/docs/live-api/live-translate. */
object Live {
    const val MODEL = "models/gemini-4-live-translate"
    const val URL = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    const val RATE_IN = 16_000
    const val RATE_OUT = 24_000
    /** How long an open line waits for the next sentence. Google sends sound without a break, silence too, 64 kB a second on every line, so waiting costs mobile data. */
    @Volatile var linger = 4_000L
    /** After that a used line is swapped for a fresh one, which costs nothing until somebody speaks. This long a fresh line stays ready, so the first words never wait for a connection. */
    @Volatile var ready = 45_000L
    /** How a sentence ends. 0: only say that it is over. 1: only go on with silence. 2: both. */
    @Volatile var ending = 2
    /** Shows everything that goes over the lines. Only the test build uses it. */
    @Volatile var trace: ((line: String, what: String) -> Unit)? = null

    fun client(): OkHttpClient = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).writeTimeout(10, TimeUnit.SECONDS).pingInterval(15, TimeUnit.SECONDS).build()

    /** The name of the choice "whoever is at home in the language". */
    const val NATIVE = "Native"
    /** The name of the choice "the phone says it itself". Google's voice is only kept in reserve then. */
    const val PHONE = "Phone"
    /**
     * Women who grew up with the language, from Google's voice library (GET /v1beta/voices?type=prebuilt&search=Malayalam, read on 29 December 2026):
     * a podcast host from Kozhikode, smooth and clear, a mother from West Bengal, casual, a friend from Uttar Pradesh and a mother from India who speaks Indian English. The general voices speak every language with one and the same accent.
     */
    @Volatile var native: Map<String, String> = mapOf("ml" to "ml-in-podcaster-1", "bn" to "bn-in-assistant-1", "hi" to "hi-in-assistant-5", "en" to "en-in-assistant-3")
    /** Google's name for the voice that speaks this language. */
    fun voice(choice: String, l: Lang) = if (choice != NATIVE && choice != PHONE) choice else native[l.code]?.takeIf { !plain } ?: "Kore"
    /** Google did not accept such a voice, so the general one speaks. */
    @Volatile var plain = false
    /** Other words for the translator, by target language. Only the test build uses it. */
    @Volatile var words: Map<String, String> = emptyMap()

    /** Google also takes inputAudioTranscription.languageCodes. Tried on 29 December 2026: it hears exactly as well without. */
    fun setup(target: Lang, voice: String, guide: String): String {
        val gen = JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
            .put("translationConfig", JSONObject().put("targetLanguageCode", target.code).put("echoTargetLanguage", false))
            .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice(voice, target)))))
        return JSONObject().put("setup", JSONObject()
            .put("model", MODEL)
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", guide))))
            .put("generationConfig", gen)
            .put("inputAudioTranscription", JSONObject()).put("outputAudioTranscription", JSONObject())).toString()
    }

    /** Says which two languages to expect. Told only about Malayalam, it hears everything as Malayalam, Bengali too. Only the test build leaves it out. */
    @Volatile var naming = true
    /** Never add what was said before: on 29 December 2026 Google then "heard" an old sentence again, and once it sent words without a voice. */
    fun guide(target: Lang, both: Both): String = words[target.code] ?: ((if (naming) "Two people are talking face to face, one after the other. ${people(both)} Listen closely to which language each sentence really is in, and write it down in that language. " else "") + rules(target, if (target == both.mine) both.theirs else both.mine))
    private fun people(b: Both): String {
        if (Lang.Ml !in b) return "One speaks ${b.theirs.english}, the other speaks ${b.mine.english}."
        return "One speaks Malayalam, the other speaks ${if (Lang.Hi in b) "Hindi, Bengali or English" else "Bengali, Hindi or English"}, whatever language they read."
    }
    private fun rules(target: Lang, from: Lang): String =
        if (target == Lang.Ml) "Two people are talking face to face in Kerala. Translate the newcomer into natural spoken Malayalam, the way people in Kerala really talk: short, polite, everyday words, with the English words Malayalis use themselves (bus, bill, phone, room). Not book Malayalam. The Bengali word কাল and the Hindi word कल mean tomorrow or yesterday: wait for the verb, it tells which one. Keep names, places and numbers exactly."
        else if (from == Lang.Ml) "Two people are talking face to face in Kerala. Translate the everyday spoken Malayalam, any local accent, into simple, clear ${target.english}. Write numbers and prices as digits, with rupees. Keep names and places."
        else "Two people are talking face to face in India. Translate the everyday spoken ${from.english}, any local accent, into natural spoken ${target.english}: short, everyday words${polite[target]?.let { ", polite (say $it)" } ?: ""}, with the English words people use themselves (bus, bill, phone, room). Write numbers and prices as digits, with rupees. Keep names and places.${day(target, from)}"
    /** One word for two days: told on 29 December 2026 as "come yesterday". */
    private fun day(target: Lang, from: Lang): String { val w = kal[from] ?: return ""; return kal[target]?.let { " The ${from.english} word $w means tomorrow or yesterday. Never decide which: always say just $it, which means both as well." } ?: " The ${from.english} word $w means tomorrow or yesterday: wait for the verb, it tells which one." }
    private val kal = mapOf(Lang.Hi to "कल", Lang.Bn to "কাল")
    /** "You", the polite one. */
    internal val polite = mapOf(Lang.Hi to "आप", Lang.Bn to "আপনি", Lang.Ml to "നിങ്ങൾ")

    fun audio(pcm: ShortArray, n: Int = pcm.size): String {
        val b = ByteArray(n * 2)
        for (i in 0 until n) { b[2 * i] = pcm[i].toByte(); b[2 * i + 1] = (pcm[i].toInt() shr 8).toByte() }
        return """{"realtimeInput":{"audio":{"data":"${Base64.getEncoder().encodeToString(b)}","mimeType":"audio/pcm;rate=16000"}}}"""
    }
    const val END = """{"realtimeInput":{"audioStreamEnd":true}}"""

    /** What Google said, word for word, the last time it refused or hung up. "Quota" can also mean that its servers are full, so the screen must not claim more than this says. */
    @Volatile var complaint = ""; private set
    private val opened = ArrayDeque<Long>()
    /** Connections asked for in the last minute, by both lines together. */
    @Synchronized internal fun opens(at: Long, one: Boolean = false): Int { if (one) opened += at; while (opened.isNotEmpty() && at - opened.first() > 60_000) opened.removeFirst(); return opened.size }
    internal fun complain(code: Int, http: Int, reason: String) { complaint = "$code $http " + reason.replace(Regex("AIza[\\w-]+|key=[^&\\s\"]+"), "(key)").replace(Regex("\\s+"), " ").take(300) }
    fun trouble(text: String, http: Int = 0): Trouble? {
        val t = text.lowercase()
        return when {
            "api key" in t || "api_key" in t || "unauthenticated" in t || "permission_denied" in t || "permission denied" in t || http == 401 || http == 403 -> Trouble.BadKey
            "resource_exhausted" in t || "quota" in t || "rate limit" in t || "too many" in t || http == 429 -> Trouble.Limit
            http == 400 -> Trouble.BadKey
            http >= 500 || "unavailable" in t || "overloaded" in t || "internal error" in t -> Trouble.Busy
            else -> null
        }
    }
}

/** One open line to the service, translating into one language. It connects by itself when there is something to send. */
class LiveSession(
    private val http: OkHttpClient, private val url: String, /** Asked for again at every connection. */ private val setup: () -> String,
    private val scope: CoroutineScope, private val now: () -> Long, /** An answer is still expected. */ private val wanted: () -> Boolean, /** Only for the trace. */ private val name: String = "Them", private val out: (Out) -> Unit,
) {
    sealed interface Out {
        data class Heard(val text: String, val lang: Lang?) : Out
        data class Said(val text: String) : Out
        class Voice(val pcm: ShortArray) : Out
        /** The service has finished what it was saying. */
        data object Rest : Out
        /** The line broke while in use and is up again: what was sent before is lost. */
        data object Lost : Out
        data class Failed(val why: Trouble) : Out
    }

    private var socket: WebSocket? = null
    private var ready = false
    val up get() = ready
    private var line = 0                         // counts connections, so late news from an old one is ignored
    private var tries = 0
    private var notBefore = 0L                   // after a failure it does not try again at once: that only costs battery
    private var lost = false
    private var greeted = false                  // Google accepted this connection
    private var last = 0L
    private var used = 0L                        // the last time somebody needed this line
    private var fed = false                      // sound went over this connection, so Google sends sound back without a break
    private var alive = 0L                       // when Google last sent anything over this connection, or when it first got sound
    private var answered = false                 // Google has begun to answer on this connection. Before that a long silence is only slow: on 29 December 2026 it needed 3 seconds, was hung up on, and needed 7 more on the new line
    private var dead = 0                         // lines given up one after the other, without an answer in between
    private var pause = 1_000L; private var refused = -60_000L      // after "quota": longer every time within a minute, also when a line in between was accepted for a moment. Knocking again at once only gets the next refusal
    private val queue = ArrayDeque<String>()
    private val chunk = ShortArray(1536)         // 96 ms, close to the 100 ms Google asks for
    private var filled = 0
    private var idle: Job? = null; private var later: Job? = null
    @Volatile var sent = 0L; private set          // bytes, for the data counter
    @Volatile var received = 0L; private set

    @Synchronized fun open() { last = now(); used = last; connect(); watch() }
    /** Hangs up and is ready again at once, without anything left of the sentence before. */
    @Synchronized fun renew() { tail?.cancel(); hangUp(1000); queue.clear(); filled = 0; used = now(); connect(); watch() }

    @Synchronized fun send(pcm: ShortArray) {
        tail?.cancel(); tail = null
        var i = 0
        while (i < pcm.size) {
            val n = minOf(pcm.size - i, chunk.size - filled)
            pcm.copyInto(chunk, filled, i, i + n); filled += n; i += n
            if (filled == chunk.size) { put(Live.audio(chunk)); filled = 0 }
        }
    }

    /**
     * The speaker stopped. Google translates only as long as sound comes in: without any it freezes in the middle of its own sentence, and the
     * rest comes out when the next person talks. So it gets silence until the translation is finished.
     */
    @Synchronized fun end() {
        if (filled > 0) { put(Live.audio(chunk, filled)); filled = 0 }
        if (Live.ending != 1) put(Live.END)
        if (Live.ending != 0) keepGoing()
    }
    private var tail: Job? = null
    private fun keepGoing() {
        tail?.cancel()
        tail = scope.launch {
            val from = now(); var n = 0
            while (isActive && now() - from < 15_000 && wanted()) {
                synchronized(this@LiveSession) { if (isActive && ready) socket?.let { if (it.send(SILENCE)) sent += SILENCE.length } }
                n++; delay((from + n * 96L - now()).coerceIn(10, 96))
            }
        }
    }

    @Synchronized fun close() { tail?.cancel(); hangUp(1000); queue.clear(); filled = 0; idle?.cancel(); idle = null }

    private fun put(message: String) {
        last = now(); used = last
        if (ready && socket?.send(message) == true) { sent += message.length; if (!fed) { fed = true; alive = last }; return }
        queue += message
        while (queue.size > 400) queue.removeFirst()   // about 40 s
        connect(); watch()
    }

    private fun watch() {
        if (idle?.isActive == true) return
        idle = scope.launch {
            while (isActive) {
                delay(200)
                // While it gets sound, Google sends some back several times a second, silence too. None for this long: the network has swallowed the line, although nobody says so.
                // `wanted` is asked outside of the lock: it waits for the interpreter, and the interpreter may be waiting for this line.
                val gone = if (!wanted()) 0 else synchronized(this@LiveSession) { if (ready && fed && now() - alive > (if (answered) 3_000L else 6_000L shl minOf(dead, 1))) { last = now(); dead++; socket?.cancel(); line } else 0 }
                if (gone > 0) dropped(gone, -1, "", 0)
                if (!wanted()) synchronized(this@LiveSession) {
                    if (ready || queue.isEmpty()) {
                        if (now() - used > Live.ready) { hangUp(1000); idle = null; return@launch }
                        if (fed && now() - last > Live.linger) { hangUp(1000); connect() }
                    }
                }
            }
        }
    }

    private fun hangUp(code: Int) { if (socket != null) Live.trace?.invoke(name, "hang up"); line++; socket?.let { old -> old.close(code, null); scope.launch { delay(1_000); old.cancel() } }; socket = null; ready = false; lost = false; tries = 0 }

    private fun connect() {
        if (socket != null) return
        val wait = notBefore - now()
        if (wait > 0) { if (later?.isActive != true) later = scope.launch { delay(wait); synchronized(this@LiveSession) { later = null; if (queue.isNotEmpty() || wanted()) connect() } }; return }
        val me = ++line; fed = false; greeted = false; answered = false
        Live.trace?.invoke(name, "connect"); Live.opens(now(), true)
        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { webSocket.send(setup()) }
            override fun onMessage(webSocket: WebSocket, text: String) = read(me, text)
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = read(me, bytes.utf8())
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); dropped(me, code, reason, 0) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(me, code, reason, 0)
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = dropped(me, -1, response?.let { runCatching { it.body.string() }.getOrNull() } ?: "", response?.code ?: 0)
        })
    }

    private fun dropped(me: Int, code: Int, reason: String, httpCode: Int) {
        Live.trace?.invoke(name, "closed $code $httpCode $reason")
        val news = synchronized(this) {
            if (me != line) return
            if (!greeted && code > 0 && "api key" !in reason.lowercase() && ("voice" in reason.lowercase() || "invalid argument" in reason.lowercase())) Live.plain = true
            val busy = queue.isNotEmpty() || now() - last < 4_000
            if (ready && busy) lost = true
            socket = null; ready = false; line++
            val why = Live.trouble(reason, if (httpCode == 101) 0 else httpCode); if (why != null || busy) Live.complain(code, httpCode, "(${Live.opens(now())} connections in a minute) $reason")
            when {
                why == Trouble.BadKey || why == Trouble.Limit -> { queue.clear(); tries = 0; pause = if (now() - refused > 60_000) 1_000 else minOf(pause * 2, 16_000); refused = now(); notBefore = refused + pause; Out.Failed(why) }
                !busy -> { tries = 0; null }
                tries >= 2 -> { queue.clear(); tries = 0; lost = false; notBefore = now() + 1_000; Out.Failed(why ?: if (code > 0 || httpCode > 0) Trouble.Busy else Trouble.NoInternet) }
                else -> { notBefore = now() + if (tries++ == 0) 250 else 1_000; connect(); null }
            }
        }
        news?.let(out)
    }

    private fun read(me: Int, text: String) {
        received += text.length; Live.trace?.invoke(name, text)
        val m = runCatching { JSONObject(text) }.getOrNull() ?: return
        val news = ArrayList<Out>()
        synchronized(this) {
            if (me != line) return
            alive = now()
            if (m.has("setupComplete")) {
                ready = true; greeted = true; tries = 0; notBefore = 0; last = now()
                if (lost) { lost = false; queue.clear(); news += Out.Lost }
                while (queue.isNotEmpty()) { fed = true; val q = queue.removeFirst(); sent += q.length; socket?.send(q) }
            }
            m.optJSONObject("error")?.let { e -> Live.complain(e.optInt("code"), 0, e.toString()); news += Out.Failed(Live.trouble(e.toString(), e.optInt("code")) ?: Trouble.Busy) }
            m.optJSONObject("serverContent")?.let { c ->
                answered = true; dead = 0
                c.optJSONObject("inputTranscription")?.let { t -> t.optString("text").takeIf { it.isNotEmpty() }?.let { news += Out.Heard(it, Lang.of(t.optString("languageCode"))) } }
                c.optJSONObject("outputTranscription")?.let { t -> t.optString("text").takeIf { it.isNotEmpty() }?.let { news += Out.Said(it) } }
                val parts = c.optJSONObject("modelTurn")?.optJSONArray("parts")
                if (parts != null) for (i in 0 until parts.length()) parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data")?.takeIf { it.isNotEmpty() }?.let { news += Out.Voice(shorts(Base64.getDecoder().decode(it))) }
                if (news.any { it !is Out.Voice || !Tight.silent(it.pcm) }) last = now()
                if (c.optBoolean("generationComplete") || c.optBoolean("turnComplete")) news += Out.Rest
            }
        }
        news.forEach(out)
    }

    private companion object { val SILENCE = Live.audio(ShortArray(1536)) }
    private fun shorts(b: ByteArray) = ShortArray(b.size / 2) { ((b[2 * it].toInt() and 255) or (b[2 * it + 1].toInt() shl 8)).toShort() }
}

/**
 * Both directions at once: every voice goes to two translators, one into your language and one into theirs.
 * Each stays silent when it hears its own language, so nobody has to press a button to say who is talking.
 * As soon as the language is clear, the one that is not needed stops being fed, which saves mobile data.
 */
class LiveInterpreter(
    http: OkHttpClient, url: String, private val both: Both, voice: String,
    private val scope: CoroutineScope, private val now: () -> Long, private val out: (Interpreter.Out) -> Unit,
) : Interpreter {
    private class Turn(val id: Long, val only: Who?, val started: Long) {
        val audio = ArrayList<ShortArray>(); var samples = 0
        var ended = 0L; var who: Who? = only; var done = false
        var broken: Trouble? = null                   // one of the two lines failed, the other one carries on
        val letters = IntArray(2)                     // theirs, yours
        /** What each line wrote down when one language is Malayalam: in Malayalam letters, and in those of the other language. */ val strange = IntArray(2); val own = IntArray(2)
        val feed = booleanArrayOf(only != Who.Me, only != Who.Them)
        val heard = Array(2) { StringBuilder() }; val said = Array(2) { StringBuilder() }
        val lang = arrayOfNulls<Lang>(2); val lastOut = LongArray(2); val rested = BooleanArray(2)
        val voice = Array(2) { Tight(Live.RATE_OUT) }
        /** What each line said while nobody knew yet who is talking. */ val early = Array(2) { ArrayList<ShortArray>() }
        /** The translation has come to a full stop. */
        fun complete(i: Int) = said[i].trimEnd().lastOrNull()?.let { it in ".?!।…" } == true
    }
    private inner class Side(val who: Who, setup: () -> String) {
        val i = who.ordinal
        val turns = ArrayDeque<Turn>()
        /** The last sentence it translated. If more of it comes after all, it still belongs there. */
        var before: Turn? = null
        /** It heard part of a sentence that it does not have to finish. The last words of that would come out in the next sentence, so it starts afresh. */
        var stale = false
        val session: LiveSession = LiveSession(http0, url0, setup, scope, now, { synchronized(this@LiveInterpreter) { turns.isNotEmpty() } }, who.name) { on(this, it) }
        fun leave(t: Turn) { if (turns.remove(t) && t.feed[i]) { t.feed[i] = false; stale = true }; tidy() }
        /** But not while the sentence before may still have something to say, and never when somebody has just begun to speak: their first words would be lost. */
        fun tidy() { if (stale && turns.isEmpty() && before.let { it == null || now() - maxOf(it.lastOut[i], it.ended) > 5_000 }) { stale = false; before = null; if (retired) session.close() else session.renew() } }
    }
    private val http0 = http
    private val url0 = url
    private val sides = arrayOf(
        Side(Who.Them) { Live.setup(both.mine, voice, Live.guide(both.mine, both)) },
        Side(Who.Me) { Live.setup(both.theirs, voice, Live.guide(both.theirs, both)) },
    )
    private val all = ArrayDeque<Turn>()
    private var tick: Job? = null; @Volatile private var retired = false
    private val pending = ArrayList<Interpreter.Out>()
    val bytes get() = sides.sumOf { it.session.sent + it.session.received }

    /** Connects ahead of the first word. */
    fun warmUp(them: Boolean = true, me: Boolean = true) { if (retired) return; if (them) sides[0].session.open(); if (me) sides[1].session.open() }

    private inline fun work(block: () -> Unit) {
        val news = synchronized(this) { block(); ArrayList(pending).also { pending.clear() } }
        news.forEach(out)
    }
    private fun find(id: Long) = all.lastOrNull { it.id == id }

    override fun begin(turn: Long, only: Who?) = work {
        val t = Turn(turn, only, now()); all += t
        for (s in sides) if (t.feed[s.i]) { s.stale = false; s.turns += t }
        watch()
    }
    private fun watch() {
        if (tick?.isActive != true) tick = scope.launch { while (isActive) { delay(150); work { check() }; if (synchronized(this@LiveInterpreter) { all.isEmpty() && (retired || sides.none { it.stale }) }) { if (retired) close(); break } } }
    }
    override fun audio(turn: Long, pcm: ShortArray) = work {
        val t = find(turn) ?: return@work
        t.audio += pcm; t.samples += pcm.size
        for (s in sides) if (t.feed[s.i]) s.session.send(pcm)
    }
    override fun end(turn: Long) = work {
        val t = find(turn) ?: return@work
        t.ended = now()
        for (s in sides) if (t.feed[s.i]) s.session.end()
        settle(t, last = true)
    }
    override fun drop(turn: Long) = work { find(turn)?.let { t -> all.remove(t); for (s in sides) s.leave(t) } }
    /** A setting was changed, so a new one takes over: finish what is being said, then hang up. */
    fun retire() { retired = true; if (synchronized(this) { all.isEmpty() }) close() }
    override fun close() = work { tick?.cancel(); all.clear(); for (s in sides) { s.turns.clear(); s.session.close() } }

    private fun on(s: Side, e: LiveSession.Out) = work {
        when (e) {
            is LiveSession.Out.Failed -> for (t in s.turns.toList()) {
                val other = sides[1 - s.i]
                if (t.who == null && t.broken == null && t.feed[other.i]) { t.broken = e.why; t.feed[s.i] = false; s.turns.remove(t) }   // the other line still works and may be the one that is needed
                else { pending += Interpreter.Out.Failed(t.id, e.why); forget(t) }
            }
            is LiveSession.Out.Lost -> s.turns.lastOrNull()?.let { t ->      // send the whole sentence again
                if (t.feed[s.i]) { t.heard[s.i].clear(); t.said[s.i].clear(); for (a in t.audio) s.session.send(a); if (t.ended > 0) s.session.end() }
            }
            else -> {
                val silence = e is LiveSession.Out.Voice && Tight.silent(e.pcm)       // it never stops, so it says nothing about how far the service is
                val t = (if (silence) s.turns.firstOrNull() else turnFor(s, e) ?: late(s, e)) ?: return@work
                if (!silence) { t.lastOut[s.i] = now(); if (e !is LiveSession.Out.Rest) t.rested[s.i] = false }
                when (e) {
                    is LiveSession.Out.Heard -> {
                        t.heard[s.i].append(e.text); t.lang[s.i] = both.lang(e.text, e.lang) ?: t.lang[s.i]
                        count(t, e); if (Lang.Ml in both) when (val l = Lang.ofScript(e.text)) { Lang.Ml -> t.strange[s.i] += e.text.length; Lang.En, null -> {}; else -> if (both.into(s.who) == Lang.Ml || l in both) t.own[s.i] += e.text.length }; settle(t)
                        pending += Interpreter.Out.Heard(t.id, s.who, t.heard[s.i].toString().trim(), t.lang[s.i])
                    }
                    is LiveSession.Out.Said -> { t.said[s.i].append(e.text); settle(t); pending += Interpreter.Out.Said(t.id, s.who, t.said[s.i].toString().trim()) }
                    is LiveSession.Out.Voice -> t.voice[s.i].of(e.pcm).let { if (it.isNotEmpty()) { pending += Interpreter.Out.Voice(t.id, s.who, it, Live.RATE_OUT); if (t.who == null) t.early[s.i] += it } }
                    is LiveSession.Out.Rest -> if (t.ended > 0) t.rested[s.i] = true
                    else -> {}
                }
            }
        }
    }

    /** The service sends one endless stream, so the app works out which sentence each piece belongs to. */
    private fun turnFor(s: Side, e: LiveSession.Out): Turn? {
        val t = s.turns.firstOrNull() ?: return null
        val next = s.turns.getOrNull(1) ?: return t
        if (t.ended == 0L) return t
        val over = when (e) {
            is LiveSession.Out.Heard -> t.rested[s.i] || (now() - next.started > 300 && (now() - t.ended > 900 || both.lang(e.text, e.lang)?.let { both.who(it) }.let { it != null && t.lang[s.i] != null && it != t.lang[s.i]?.let { l -> both.who(l) } }))
            // A pause in the translation does not mean that it is over. As long as the next sentence may belong to the other translator, all of this is still the first one.
            else -> (next.who == s.who || t.who != s.who) && (t.rested[s.i] || now() - maxOf(t.lastOut[s.i], t.ended) > 900)
        }
        if (!over) return t
        if (e is LiveSession.Out.Heard) return next              // the ears are ahead of the mouth: the translation of the first one may still be coming
        s.turns.removeFirst(); s.before = t
        return next
    }
    /** More words, although the sentence seemed to be over: Google made a long pause. They are not thrown away. */
    private fun late(s: Side, e: LiveSession.Out): Turn? {
        // While this line is only waiting for a fresh start, what it says is what is left of a sentence that belongs to the other line.
        val t = s.before?.takeIf { (e is LiveSession.Out.Said || e is LiveSession.Out.Voice) && now() - maxOf(it.lastOut[s.i], it.ended) < (if (s.stale && it.complete(s.i)) 1_500 else 10_000) } ?: return null
        if (t !in all) all += t
        s.turns += t; watch(); return t
    }

    private fun count(t: Turn, e: LiveSession.Out.Heard) {
        val who = both.lang(e.text, e.lang)?.let { both.who(it) } ?: return            // letters of a language nobody here speaks, such as Tamil: misheard, so it says nothing about who it was
        t.letters[who.ordinal] += e.text.count { it.isLetter() || Syllables.isLetter(it) }
    }

    /** Who spoke last. */
    private var previous: Who? = null
    /** Decides who is talking from the language heard. Both translators hear the same words, so both count. */
    private fun settle(t: Turn, last: Boolean = false) {
        if (t.who != null) return
        val (theirs, yours) = t.letters; val sum = theirs + yours
        // Before the sentence is over only when there is no doubt at all. The first words of a Bengali sentence were taken for Malayalam by both lines, and it could not be undone.
        // The line that is not needed costs 64 kB a second, so a long sentence is decided in the middle all the same.
        val long = (t.samples > Live.RATE_IN * 7 / 2 && sum >= 40 && t.heard.all { it.isNotBlank() }) || t.samples > Live.RATE_IN * 8 || t.feed.any { !it }
        // Bengali letters from the line into Malayalam are proof. In every recording of 29 December 2026 it wrote Malayalam as Malayalam, while the other line
        // wrote Bengali as Malayalam in 5 of 12 sentences, and wrote more of it. A word or two is not enough before the sentence is over.
        // The other line counts as well when it is clear: no line has written Malayalam in Bengali letters so far, and of 14 Bengali sentences the line into Malayalam took 2 for Malayalam.
        val into = if (both.theirs == Lang.Ml) 1 else 0; val own = maxOf(t.own[into], if (t.own[1 - into] >= 8) t.own[1 - into] else 0)
        val proof = (0..1).any { t.own[it] >= (if (it == into) 3 else 8) && t.own[it] > t.strange[it] }; val notMl = if (both.theirs == Lang.Ml) Who.Me else Who.Them
        t.who = when {
            proof -> if (own >= 12 && long || last || t.ended > 0) notMl else null
            sum >= 14 && long && theirs >= sum * .92 -> Who.Them
            sum >= 14 && long && yours >= sum * .92 -> Who.Me
            // Each of the two leans towards the language it expects. When they contradict each other, it is most likely the other person's turn: people take turns.
            (last || t.ended > 0) && sum >= 2 -> if (theirs >= sum * .7) Who.Them else if (theirs <= sum * .3) Who.Me else if (previous == Who.Them) Who.Me else Who.Them
            // No words, or in letters of another language. But each translator is silent when it hears its own language, so the one that speaks tells who it was.
            t.ended > 0 && t.said[0].isNotEmpty() != t.said[1].isNotEmpty() -> if (t.said[0].isNotEmpty()) Who.Them else Who.Me
            else -> null
        }
        val who = t.who ?: return
        previous = who
        pending += Interpreter.Out.Turned(t.id, who)
        val loser = sides[1 - who.ordinal]; val i = loser.i; val b = loser.before
        // A line is silent when it hears its own language. So what it said meanwhile was the rest of the sentence before, if that one was not finished.
        // Between English, Hindi and Bengali that is not so (seen on 29 December 2026): there it repeats or translates this very sentence, which nobody needs.
        val rest = t.early[i].toList(); t.early.forEach { it.clear() }
        val back = Lang.Ml in both && b != null && b !== t && rest.isNotEmpty() && !b.complete(i) && now() - maxOf(b.lastOut[i], b.ended) < 10_000
        if (back && b != null) {
            b.said[i].append(t.said[i]); b.lastOut[i] = now(); pending += Interpreter.Out.Said(b.id, loser.who, b.said[i].toString().trim())
            for (p in rest) pending += Interpreter.Out.Voice(b.id, loser.who, p, Live.RATE_OUT)
        }
        val broken = t.broken
        loser.leave(t)
        if (back && b != null) { if (b !in all) all += b; if (b !in loser.turns) loser.turns += b; watch() }
        if (broken != null && !t.feed[who.ordinal]) { pending += Interpreter.Out.Failed(t.id, broken); forget(t) }
    }

    private fun check() {
        val at = now(); for (s in sides) s.tidy()
        for (t in all.toList()) {
            if (t.ended == 0L) continue
            val since = at - t.ended
            if (t.who == null && since > 1_500) {          // no words came back, but a translation did
                val side = sides.firstOrNull { t.said[it.i].isNotEmpty() }
                if (side != null) { t.who = side.who; pending += Interpreter.Out.Turned(t.id, side.who) }
            }
            val i = t.who?.ordinal
            // Over when nothing new came for a while, however long the translation is. If it goes on after all, `late` picks it up.
            val over = if (i == null) since > (if (sides.all { it.session.up }) 4_000 else 9_000) else if (t.lastOut[i] == 0L) since > 9_000
                else at - maxOf(t.lastOut[i], t.ended) > (if (t.rested[i] && t.said[i].isNotEmpty()) 400 else if (t.complete(i)) 1_000 else 2_500)
            if (over) { val broken = t.broken; pending += if (t.who == null && broken != null) Interpreter.Out.Failed(t.id, broken) else Interpreter.Out.Done(t.id); forget(t) }
        }
    }
    private fun forget(t: Turn) {
        all.remove(t); t.who?.let { sides[it.ordinal].before = t }; for (s in sides) { s.turns.remove(t); s.tidy() }
    }
}
