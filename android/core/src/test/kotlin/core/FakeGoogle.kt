package io.github.subhadeeproy3902.speakforme.core

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import java.util.Base64
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Stands in for Google's service in tests. It speaks the same messages. "Speech" is a tone: loud means Malayalam, softer means English.
 * It answers `lag` ms late, needs `slow` ms to open a line, stays silent in its own language, and can be told to misbehave.
 * Like the real one (seen on a phone on 28 December 2026) it sends silence without end while a line is open,
 * and the last word of a sentence that was cut off comes out with the next one on the same line.
 */
class FakeGoogle(val lag: Long = 250, val slow: Long = 150) : AutoCloseable {
    val server = MockWebServer()
    val lines = Collections.synchronizedList(ArrayList<Line>())
    private val timer = Executors.newScheduledThreadPool(1)      // one, so words stay in order
    /** Instead of six quick words, a translation that takes its time, sent at the speed of speech: milliseconds of voice, a pause when negative, 0 for "that was all" (which is not always true). */
    @Volatile var speech: List<Int>? = null
    /** Softer speech is Bengali now, and Google does what it did on 29 December 2026: the line out of Malayalam takes it for Malayalam, the other one writes one Bengali word. */
    @Volatile var bengali = false
    /** Who speaks what: loud and softer speech. */ @Volatile var loud = "ml"; @Volatile var soft = "en"
    /** What Google does between English, Hindi and Bengali: the line that has nothing to do speaks as well, and English words get the wrong name. */ @Volatile var chatty = false
    /** Softer speech is Bengali, but the line into Malayalam takes it for Malayalam. Only the other line writes it in Bengali, and calls it Malayalam. */ @Volatile var turned = false
    /** ... and then the line into Malayalam says nothing at all. */ @Volatile var dumb = false
    /** How many words it hears at most in one sentence. */ @Volatile var words = 6
    /** ... and this many words at the beginning are Malayalam to both lines, the rest is Bengali to both. */ @Volatile var slip = 0
    @Volatile var refuse: Pair<Int, String>? = null      // an http answer instead of a connection
    @Volatile var knocks = 0                             // how often somebody asked for a line
    @Volatile var kick: Pair<Int, String>? = null        // hangs up right after the greeting
    /** A bad network: this many ms it works, this many it does not, again and again. */ @Volatile var bad: Pair<Long, Long>? = null
    private val born = System.nanoTime() / 1_000_000
    /** Google does not know this voice. */ @Volatile var unknown: String? = null
    @Volatile var kickOnly: String? = null               // ... but only the line into this language
    val url get() = server.url("/live?key=test").toString().replace("http", "ws")

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse { knocks++; return refuse?.let { MockResponse.Builder().code(it.first).body(it.second).build() } ?: MockResponse.Builder().webSocketUpgrade(Line().also { lines += it }).headersDelay(slow, TimeUnit.MILLISECONDS).build() }
        }
        server.start()
    }

    inner class Line : WebSocketListener() {
        var target = ""; var voice: String? = null; var setup = JSONObject(); var bytes = 0; var ends = 0
        private var speech = 0; private var word = 0; private var lang = ""; var socket: WebSocket? = null
        private val ml = listOf("ഞാൻ ", "നാളെ ", "രാവിലെ ", "കടയിൽ ", "വരാം ", "കേട്ടോ "); private val en = listOf("Where ", "is ", "the ", "bus ", "stop ", "please ")
        private val toEn = listOf("I ", "will ", "come ", "to the shop ", "tomorrow ", "morning "); private val toMl = listOf("ബസ് ", "സ്റ്റോപ്പ് ", "എവിടെ ", "ആണെന്ന് ", "പറയാമോ ", "ചേട്ടാ ")
        private val bn = listOf("আমি ", "কাল ", "সকালে ", "দোকানে ", "যাব ", "ভাই "); private val hi = listOf("मैं ", "कल ", "सुबह ", "दुकान ", "आऊँगा ", "भाई ")
        private fun spoken(l: String) = when (l) { "ml" -> ml; "bn" -> bn; "hi" -> hi; else -> en }
        private fun translated() = when (target) { "ml" -> toMl; "bn" -> bn; "hi" -> hi; else -> toEn }

        @Volatile var closed = false; @Volatile private var humming = false
        private var held: (() -> Unit)? = null; @Volatile private var talking = 0L
        private val silence = """{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"${Base64.getEncoder().encodeToString(ByteArray(4800))}"}}]}}}"""
        private fun hum() { if (!closed) { if (System.nanoTime() > talking) send(silence); later(100) { hum() } } }
        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { socket = webSocket }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closed = true; webSocket.close(1000, null) }
        override fun onMessage(webSocket: WebSocket, text: String) {
            val m = JSONObject(text); bytes += text.length
            m.optJSONObject("setup")?.let { s ->
                setup = s; val g = s.getJSONObject("generationConfig"); target = g.getJSONObject("translationConfig").getString("targetLanguageCode")
                voice = g.optJSONObject("speechConfig")?.getJSONObject("voiceConfig")?.getJSONObject("prebuiltVoiceConfig")?.getString("voiceName")
                if (unknown != null && voice == unknown) { webSocket.close(1007, "Request contains an invalid argument: voice not found"); return }
                webSocket.send("""{"setupComplete":{}}""".encodeUtf8()); kick?.takeIf { kickOnly == null || kickOnly == target }?.let { (code, why) -> later(60) { webSocket.close(code, why) } }
            }
            val input = m.optJSONObject("realtimeInput") ?: return
            input.optJSONObject("audio")?.let { a ->
                if (!humming) { humming = true; hum() }
                held?.let { later(lag, it); held = null }
                val b = Base64.getDecoder().decode(a.getString("data")); var top = 0
                for (i in 0 until b.size / 2) top = maxOf(top, abs((b[2 * i].toInt() and 255) or (b[2 * i + 1].toInt() shl 8)))
                if (top > 500) { lang = if (top > 3000) loud else soft; speech += b.size / 32; while (word < words && speech > (word + 1) * 330) { val w = word++; val l = lang; later(lag) { if (this@FakeGoogle.speech != null) hear(l, w) else say(l, w) } } }
            }
            val plan = this@FakeGoogle.speech
            if (plan != null) { if (input.optBoolean("audioStreamEnd")) { ends++; if (speech > 0) { speech = 0; word = 0; if (lang != target) recite(plan) } } }
            else if (input.optBoolean("audioStreamEnd")) { ends++; if (speech > 0) { val from = word; val l = lang; speech = 0; word = 0; val late = l == target && from in 1..5; if (late) held = { say(l, 5) }; later(lag) { for (w in from until if (late) 5 else 6) say(l, w); send("""{"serverContent":{"generationComplete":true}}"""); send("""{"serverContent":{"turnComplete":true}}""") } } }
        }
        private fun recite(plan: List<Int>) {
            var at = lag; val sound = Base64.getEncoder().encodeToString(ByteArray(4800) { if (it % 2 == 0) 0 else 8 }); val closing = Base64.getEncoder().encodeToString(ByteArray(4800) { if (it % 2 == 0) 0 else if (it > 3600) 1 else 8 }); val last = plan.indexOfLast { it > 0 }
            for ((i, p) in plan.withIndex()) {
                if (p == 0) later(at) { send("""{"serverContent":{"generationComplete":true}}"""); send("""{"serverContent":{"turnComplete":true}}""") }
                for (k in 0 until p / 100) later(at + k * 100) { talking = System.nanoTime() + 100_000_000; if (k % 5 == 0) send(JSONObject().put("serverContent", JSONObject().put("outputTranscription", JSONObject().put("text", if (i == last && k + 5 >= p / 100) "ശരി." else "വാക്ക് "))).toString()); send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"${if (k == p / 100 - 1) closing else sound}"}}]}}}""") }
                at += abs(p)
            }
        }
        private fun hear(l: String, w: Int) = send(JSONObject().put("serverContent", JSONObject().put("inputTranscription", JSONObject().put("text", spoken(l)[w % 6]).put("languageCode", if (chatty && l == "en") (if (loud == "en") soft else loud) else "$l-IN"))).toString())
        private fun say(l: String, w: Int) {
            if (turned && l == "bn") {
                val bengali = target != "ml" && w > 0
                send(JSONObject().put("serverContent", JSONObject().put("inputTranscription", JSONObject().put("text", if (bengali) bn[w] else ml[w]).put("languageCode", "ml"))).toString())
                if (target != "ml") { send(JSONObject().put("serverContent", JSONObject().put("outputTranscription", JSONObject().put("text", bn[w]))).toString()); return }
                if (dumb) return
            } else
            if (slip > 0 && l == "en") { if (w < slip) hear("ml", w) else send(JSONObject().put("serverContent", JSONObject().put("inputTranscription", JSONObject().put("text", "ট্রেন পৌঁছাবে ").put("languageCode", if (target == "ml") "bn" else "ml"))).toString()) }
            else if (bengali && l == "en") { if (target != "ml") hear("ml", w) else if (w == 0) send(JSONObject().put("serverContent", JSONObject().put("inputTranscription", JSONObject().put("text", "ভালো।").put("languageCode", "bn"))).toString()) } else hear(l, w)
            if (bengali && l == "en" && target != "ml") { send(JSONObject().put("serverContent", JSONObject().put("outputTranscription", JSONObject().put("text", toEn[w]))).toString()); return }
            if (l == target && !chatty) return
            if (l == target) { val other = if (loud == target) soft else loud; send(JSONObject().put("serverContent", JSONObject().put("outputTranscription", JSONObject().put("text", spoken(other)[w]))).toString()); send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"${Base64.getEncoder().encodeToString(ByteArray(9600) { if (it % 2 == 0) 0 else 8 })}"}}]}}}"""); return }
            send(JSONObject().put("serverContent", JSONObject().put("outputTranscription", JSONObject().put("text", translated()[w]))).toString())
            talking = maxOf(System.nanoTime(), talking) + 200_000_000
            val sound = ByteArray(9600) { if (it % 2 == 0) 0 else 8 }
            send("""{"serverContent":{"modelTurn":{"parts":[{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"${Base64.getEncoder().encodeToString(sound)}"}}]}}}""")
        }
        /** The network has swallowed this line: nothing comes any more, and nobody says so. */ @Volatile var swallowed = false
        private val stuck = ArrayDeque<String>()
        /** On a bad network everything stops for a while and then comes all at once. */
        fun send(s: String) { if (swallowed) return; val b = bad; synchronized(stuck) { if (b != null && (System.nanoTime() / 1_000_000 - born) % (b.first + b.second) >= b.first) { if (stuck.isEmpty()) later(b.second) { free() }; stuck += s } else { free(); socket?.send(s) } } }
        private fun free() { synchronized(stuck) { while (stuck.isNotEmpty()) socket?.send(stuck.removeFirst()) } }
    }
    fun later(ms: Long, job: () -> Unit) { runCatching { timer.schedule(job, ms, TimeUnit.MILLISECONDS) } }
    override fun close() { timer.shutdownNow(); lines.forEach { it.socket?.close(1001, null) }; server.close() }
}

/** A loudspeaker made of time: it takes 0.4 s ahead and plays at normal speed. Tells when the first real sound is heard. */
internal class Air(private val rate: Int, private val loud: (at: Long, ms: Int) -> Unit = { _, _ -> }, private val first: (Long) -> Unit = {}) : Track {
    private fun now() = System.nanoTime() / 1_000_000
    private var written = 0L; private var start = 0L; private var told = false
    private fun played() = if (start == 0L) 0 else minOf(written, (now() - start) * rate / 1000)
    override fun heard() = played()
    override fun write(pcm: ShortArray, from: Int, n: Int): Int {
        if (start == 0L || played() == written) start = now() - written * 1000 / rate
        while (written + n - played() > rate * 4 / 10) Thread.sleep(2)
        if (!told) for (i in 0 until n) if (abs(pcm[from + i].toInt()) > 150) { told = true; first(start + (written + i) * 1000 / rate); break }
        val real = (0 until n).count { abs(pcm[from + it].toInt()) > 150 }; if (real > 0) loud(start + written * 1000 / rate, real * 1000 / rate)
        written += n; return n
    }
    override val ahead = rate * 4 / 10
    override fun close() {}
}
