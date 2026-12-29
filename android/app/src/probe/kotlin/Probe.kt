package io.github.subhadeeproy3902.speakforme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import io.github.subhadeeproy3902.speakforme.core.Google
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Live
import io.github.subhadeeproy3902.speakforme.core.LiveSession
import io.github.subhadeeproy3902.speakforme.core.Near
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Phrases
import io.github.subhadeeproy3902.speakforme.core.Player
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.pitch
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.Place
import io.github.subhadeeproy3902.speakforme.ui.Shade
import io.github.subhadeeproy3902.speakforme.ui.Step
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Checks over the cable, only in the test build: Xiaomi does not let a computer press buttons.
 *   adb shell am broadcast -n io.github.subhadeeproy3902.speakforme/io.github.subhadeeproy3902.speakforme.Probe --es do type --es a "Where\ is\ the\ bus"
 * The answers are in the log under "Probe".
 */
class Probe : BroadcastReceiver() {
    private fun say(s: String) { for (part in s.chunked(900)) Log.i("Probe", part) }
    private fun now() = SystemClock.elapsedRealtime()

    override fun onReceive(c: Context, i: Intent) {
        val b = c.brain; val what = i.getStringExtra("do") ?: "state"; val a = i.getStringExtra("a") ?: ""
        // The screen stays on meanwhile: Android takes the internet away from an app that is out of sight and does not listen.
        @Suppress("DEPRECATION") val lamp = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "speakforme:probe").apply { acquire(45_000) }
        b.scope.launch(Dispatchers.Default) { try { run(c.applicationContext, b, what, a) } catch (e: Throwable) { say("FAILED $what: $e") }; say("END $what"); if (what !in setOf("make", "voices", "state", "prefs", "go", "clear", "clean") && lamp.isHeld) lamp.release() }
    }

    private suspend fun run(c: Context, b: Brain, what: String, a: String) { when (what) {
        "state" -> { val u = b.ui.value; val p = u.phone; say("mic=${p.mic} key=${p.key} voice=${p.voice} battery=${p.battery} overlay=${p.overlay} notify=${p.notify} earbuds=${p.earbuds != null} mute=${p.mute} blocked=${p.blocked} listening=${b.listening} phase=${u.talk.phase} lines=${u.talk.lines.size} read=${u.prefs.read} theirs=${u.prefs.theirs} only=${u.talk.only} packs=${p.packs.map { "${it.id}:${it.done}" }} data=${p.mbToday}MB memory=${Debug.getPss() / 1024}MB"); say("${u.prefs.copy(saved = emptyList())} saved=${u.prefs.saved.size} history=${u.history.size}") }
        "go" -> b.asks.tryEmit(Ask.Open(Place.valueOf(a)))
        "prefs" -> for (x in a.split(' ')) { val (k, v) = x.split('='); b.prefs { p -> when (k) { "read" -> p.with(p.both.mine(Lang.of(v)!!)); "theirs" -> p.with(p.both.theirs(Lang.of(v)!!)); "shade" -> p.copy(shade = Shade.valueOf(v)); "auto" -> p.copy(auto = v == "true"); "captions" -> p.copy(captions = v == "true"); "offline" -> p.copy(offlineOnly = v == "true"); "keep" -> p.copy(keep = v == "true"); "log" -> p.copy(log = v == "true"); "voice" -> p.copy(voice = v); "aloud" -> p.copy(aloud = v == "true"); else -> p } } }
        "listen" -> withContext(Dispatchers.Main) { b.listen(a == "on") }
        "type" -> say(type(b, a))
        "stress" -> stress(b, a.toIntOrNull() ?: 30)
        // sound settings: cushion=900 still=380 (milliseconds, see Player)
        "tune" -> { for (x in a.split(' ')) { val v = x.substringAfter('=').toIntOrNull() ?: continue; when (x.substringBefore('=')) { "cushion" -> Player.cushion = v; "still" -> Player.still = v; "hiss" -> Player.hiss = v; "talk" -> Near.talk = v.toDouble(); "quiet" -> Near.quiet = v.toDouble(); "most" -> Near.most = v.toDouble(); "source" -> Mic.source = v; "ending" -> Live.ending = v; "both" -> Live.naming = v == 1; "ahead" -> io.github.subhadeeproy3902.speakforme.core.PhoneInterpreter.ahead = v
            "path" -> way = if (v == 1) android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build() else null; "deep" -> Player.deep = v == 1
            "ears" -> { Engines.ears = v; b.again() }; "movers" -> { Engines.movers = v; b.again() } } }; say("cushion=${Player.cushion} still=${Player.still} holes so far=${Player.holes} near: talk=${Near.talk} quiet=${Near.quiet} most=${Near.most} source=${Mic.source}") }
        "mics" -> mics(c, a.toIntOrNull() ?: 5)
        "ab" -> ab(c, a)
        "ways" -> ways(c, b, a)
        "loud" -> loud(c, a)
        "library" -> library(c, a)
        // other words for the translator: "ml|text". Nothing after the bar: the usual ones.
        "guide" -> { val (l, w) = a.split('|', limit = 2); Live.words = if (w.isBlank()) Live.words - l else Live.words + (l to w); b.fresh(); say("guide for $l: ${Live.words[l] ?: "as usual"}") }
        "native" -> { Live.plain = false; Live.native = a.split(' ').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }; b.fresh(); say("voices ${Live.native}") }
        "try" -> hear(c, a)
        "check" -> { val w = Watch(::say, File(c.getExternalFilesDir(null), "check.trace")); w.start("the test page"); Live.trace = w; b.check(); delay(300); withTimeoutOrNull(60_000) { while (b.ui.value.steps.any { it.state == Step.State.Run } || b.ui.value.steps.any { it.state == Step.State.Wait }) delay(200) }; b.ui.value.steps.forEach { say("${it.state}: ${it.title}: ${it.text}") } ; Live.trace = null; w.sum() }
        "say" -> { val p = Phrases.all.firstOrNull { it.en == a } ?: Phrases.all[0]; val t = now(); b.phrase(p); withTimeoutOrNull(500) { while (b.ui.value.playing == null) delay(5) }; val first = withTimeoutOrNull(6_000) { while (b.talk.state.value.phase != Phase.Speaking) delay(5); now() - t }; withTimeoutOrNull(15_000) { while (b.ui.value.playing != null) delay(20) }; say("“${p.en}” began after ${first ?: "never"} ms, over after ${now() - t} ms") }
        "side" -> b.side(when (a) { "me" -> Who.Me; "them" -> Who.Them; else -> null })
        "echo" -> echo(c)
        "lanes" -> lanes(c, a)
        "clear" -> b.clearTalk()
        "feed" -> feed(c, b, a)
        "photo" -> photo(b)
        "engine" -> engine(c, a)
        "voices" -> { val v = PhoneVoice(c); for (l in Lang.entries) say("$l: ${v.all(l).joinToString { (x, hz) -> "${x.name} $hz Hz quality ${x.quality}" }.ifEmpty { "none" }}, takes ${pitch(v.speak(hello.getValue(l), l) ?: Sound(ShortArray(0), 16000))} Hz") }
        "make" -> make(c, a)
        // How long the phone needs to make a voice, without a sound. "pace en,hi 3 20": these languages in turn, three times, then again after 20 s of rest
        "pace" -> { val (ls, n, rest) = a.split(' '); val v = PhoneVoice(c); val words = mapOf("en" to "The shop opens at nine and closes at", "hi" to "दुकान नौ बजे खुलती है और बंद होती है", "bn" to "দোকান নয়টায় খোলে আর বন্ধ হয়", "ml" to "കട ഒമ്പത് മണിക്ക് തുറക്കും അടയ്ക്കും"); var k = 0
            suspend fun round(what: String) { for (l in ls.split(',')) { val t = now(); val s = v.speak("${words[l]} ${++k}", io.github.subhadeeproy3902.speakforme.core.Lang.of(l)!!); say("$what $l: ${now() - t} ms for ${(s?.pcm?.size ?: 0) * 1000L / (s?.rate ?: 1)} ms of voice at ${s?.rate}") } }
            repeat(n.toInt()) { round("round ${it + 1}") }; delay(rest.toLong() * 1000); round("after $rest s") }
        "talk" -> talk(b, a.substringBefore(' ').toIntOrNull() ?: 120, a.substringAfter(' ', "").ifBlank { null })
        "clean" -> say("deleted ${c.getExternalFilesDir(null)?.listFiles()?.count { (it.name.endsWith(".wav") || it.name.endsWith(".trace") || it.name.endsWith(".pcm")) && it.delete() }} recordings")
        "modes" -> modes(c)
        "level" -> { var top = 0f; repeat(30) { top = maxOf(top, b.talk.level.value); delay(100) }; say("loudest in 3 s: $top, phase ${b.talk.state.value.phase}") }
        else -> say("unknown: $what")
    } }

    private suspend fun type(b: Brain, a: String): String { val t = now(); b.type(a); val ok = withTimeoutOrNull(20_000) { while (b.ui.value.typed.let { it.text != a || it.busy }) delay(5); true }; val y = b.ui.value.typed; return "${if (ok == null) "TOO SLOW " else ""}${now() - t} ms, on the phone alone=${y.alone} sure=${y.sure}: ${a.take(60)} => ${y.out.take(200)}${y.means?.let { " => $it" } ?: ""}" }

    /** Cleans the memory hard between sentences. The version before 28 December 2026 crashed here. */
    private suspend fun stress(b: Brain, n: Int) {
        val texts = listOf("Where is the bus stop?", "How much is this?", "I live near the temple.", "The water is not coming.", "Please call the plumber tomorrow at 9.", "ബസ് എപ്പോൾ വരും?", "നാളെ രാവിലെ ഒൻപത് മണിക്ക് വരൂ", "ഇതിന് നൂറ്റമ്പത് രൂപ", "😀 ok?", "x".repeat(300), "നാളെ വരൂ ".repeat(60))
        val times = ArrayList<Long>(); var empty = 0; val t0 = now(); val was = b.ui.value.prefs.offlineOnly; b.prefs { it.copy(offlineOnly = true) }   // Google is not asked 30 times
        repeat(n) { i -> val junk = ArrayList<ByteArray>(); repeat(40) { junk += ByteArray(500_000) }; junk.clear(); Runtime.getRuntime().gc(); System.runFinalization(); delay(40); val t = now(); type(b, texts[i % texts.size] + if (i >= texts.size) " " + i else ""); times += now() - t - 350; if (b.ui.value.typed.out.isBlank()) empty++ }
        b.prefs { it.copy(offlineOnly = was) }; times.sort(); say("stress: $n texts with a clean-up before each, no crash, $empty empty, middle ${times[times.size / 2]} ms, slowest ${times.last()} ms, all in ${(now() - t0) / 1000} s, memory ${Debug.getPss() / 1024} MB")
    }

    /** Plays recordings of real people into the conversation instead of the microphone, one after the other, at normal speed. Pauses the real microphone first. */
    /**
     * Several lines to Google at once, without the rest of the app and without a sound, to compare ways of using them. Everything that comes back is kept in lane-<name>.jsonl.
     * "name|model|target|voice|steps name|..." Steps: q5000 silence for 5 s, i5000 nothing at all for 5 s, end, g1 the recording g1.wav, b1000:g1 the same with its first second at once.
     */
    private suspend fun lanes(c: Context, a: String) = kotlinx.coroutines.coroutineScope {
        val key = Store(c).key ?: return@coroutineScope say("no key"); val dir = c.getExternalFilesDir(null); val http = Live.client(); val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()); val tx = android.net.TrafficStats.getUidTxBytes(android.os.Process.myUid())
        for (spec in a.split(' ').filter { it.isNotBlank() }) launch(Dispatchers.IO) {
            val (name, model, target, voice, steps) = spec.split('|', limit = 5); val file = File(dir, "lane-$name.jsonl").bufferedWriter(); val begin = now(); val ready = kotlinx.coroutines.CompletableDeferred<Boolean>(); var open = true
            fun keep(kind: String, what: String) = synchronized(file) { if (open) file.write("{\"t\":${now() - begin},\"k\":\"$kind\",\"m\":$what}\n") }
            val to = Lang.of(target)!!; val setup = Live.setup(to, voice, Live.guide(to, if (to == Lang.En) Both(Lang.En, Lang.Hi) else Both(if (to == Lang.Bn) Lang.En else Lang.Bn, to))).replace(Live.MODEL.replace("/", "\\/"), "models/$model").replace(Live.MODEL, "models/$model")
            val s = http.newWebSocket(okhttp3.Request.Builder().url("${Live.URL}?key=$key").build(), object : okhttp3.WebSocketListener() {
                override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) { keep("open", JSONObject.quote("extensions=${response.header("Sec-WebSocket-Extensions")}")); webSocket.send(setup) }
                fun got(x: String) { keep("in", x.replace('\n', ' ')); if ("setupComplete" in x) ready.complete(true) }
                override fun onMessage(webSocket: okhttp3.WebSocket, text: String) = got(text)
                override fun onMessage(webSocket: okhttp3.WebSocket, bytes: okio.ByteString) = got(bytes.utf8())
                override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) { keep("closed", JSONObject.quote("$code $reason")); ready.complete(false); webSocket.close(1000, null) }
                override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: okhttp3.Response?) { keep("failed", JSONObject.quote("${t.javaClass.simpleName} ${response?.code}")); ready.complete(false) }
            })
            if (withTimeoutOrNull(10_000) { ready.await() } == true) {
                var next = now(); val quiet = Live.audio(ShortArray(1536)); var late = 0L
                suspend fun pace() { next += 96; val d = next - now(); if (d > 0) delay(d) else late = maxOf(late, -d) }
                for (step in steps.split(',')) {
                    keep("step", JSONObject.quote(step))
                    if (step == "end") s.send(Live.END)
                    else if (step.matches(Regex("i\\d+"))) { delay(step.drop(1).toLong()); next = now() }
                    else if (step.matches(Regex("q\\d+"))) repeat(step.drop(1).toInt() / 96) { s.send(quiet); pace() }
                    else {
                        val at = if (step.startsWith("b") && ':' in step) step.drop(1).substringBefore(':').toInt() * 16 else 0; val pcm = Google.wav(File(dir, "${step.substringAfter(':')}.wav").readBytes()).pcm
                        for (k in 0 until pcm.size step 1536) { s.send(Live.audio(pcm.copyOfRange(k, minOf(pcm.size, k + 1536)))); if (k >= at) pace() }
                    }
                }
                keep("step", JSONObject.quote("over, at most $late ms late"))
            }
            s.close(1000, null); delay(300); synchronized(file) { open = false; file.close() }; s.cancel()
        }
    }.also { say("lanes done") }

    private suspend fun feed(c: Context, b: Brain, names: String) {
        // With its note, as when it listens. Without it Android puts the app on the slow cores as soon as another one is in front, and gives it a silent microphone.
        withContext(Dispatchers.Main) { b.listen(true) }; delay(600); withContext(Dispatchers.Main) { b.listen(false) }; delay(400)
        val vad = SpeechDetector(c); val dice = java.util.Random(1); fun quiet() = ShortArray(512) { (dice.nextInt(17) - 8).toShort() }
        var slow = 0L; var sum = 0L; var count = 0; var next = now()
        suspend fun put(f: ShortArray): Float { val t = System.nanoTime(); val p = vad.of(f); val d = System.nanoTime() - t; slow = maxOf(slow, d); sum += d; count++; b.talk.frame(f, p); next += 32; delay(maxOf(0, next - now())); return p }
        val watch = Watch(::say, File(c.getExternalFilesDir(null), "feed.trace")); Live.trace = watch; val usual = Live.linger; spy = watch::played; b.clock = { watch.note(it) }; var softer = 1f; var near: Near? = null; var ear: Ear? = null; val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
        b.talk.start(); repeat(30) { put(quiet()) }
        for (name in names.split(' ')) {
            if (name.startsWith("linger=")) { Live.linger = name.substringAfter('=').toLong(); continue }
            if (name.startsWith("softer=")) { softer = Math.pow(10.0, -name.substringAfter('=').toInt() / 20.0).toFloat(); continue }       // dB: as if they stood further away
            if (name.startsWith("near=")) { near = if (name == "near=1") Near() else null; continue }
            if (name == "rec=1") { ear = Ear(File(c.getExternalFilesDir(null), "feed-mic.pcm")); continue }
            if (name.startsWith("wait=")) { repeat(name.substringAfter('=').toInt() / 32) { put(quiet()) }; continue }
            watch.start(name)
            val pcm = (File(c.getExternalFilesDir(null), "$name.wav").takeIf { it.exists() }?.readBytes() ?: c.assets.open(if (name == "sample") "sample.raw" else "$name.wav").use { it.readBytes() }).let { Google.wav(it).pcm }.let { p -> ShortArray(p.size) { (p[it] * softer).toInt().toShort() } }
            val at = b.talk.state.value.lines.size; val began = now(); var last = began; var words = 0L; var spoke = 0L; var settled = 0L; var text = ""
            fun look() { val s = b.talk.state.value; val said = s.lines.getOrNull(at)?.said ?: ""; if (said.isNotBlank() && words == 0L) words = now() - began; if (said != text) { text = said; settled = now() }; if (s.phase == Phase.Speaking && spoke == 0L) spoke = now() - last }
            for (k in 0 until pcm.size / 512) { if (put(pcm.copyOfRange(k * 512, k * 512 + 512).let { near?.of(it) ?: it }) > .5f) last = now(); look() }
            watch.note("--- last word was at ${last - began}")
            val from = now(); while (now() - from < 12_000) { put(quiet()); look(); val s = b.talk.state.value; val l = s.lines.getOrNull(at); if (l != null && !l.live && s.phase == Phase.Listening && now() - from > 1_500 && (spoke > 0 || l.who != io.github.subhadeeproy3902.speakforme.core.Who.Me && !b.ui.value.prefs.aloud) && l.voice != io.github.subhadeeproy3902.speakforme.core.Voice.Waiting) break }
            for (l in b.talk.state.value.lines.drop(at)) say("$name ${l.who}: “${l.heard}” => “${l.said}” means=“${l.means}” waited=${l.waited} voice=${l.voice} live=${l.live}")
            say("$name (${pcm.size / 16} ms long): first translated words $words ms after the start, last change of the text ${if (settled > 0) settled - last else "never"} ms after the last word, voice ${if (spoke > 0) "$spoke ms after the last word" else "silent"}, trouble=${b.talk.state.value.trouble}")
        }
        ear?.close(); Live.trace = null; Live.linger = usual; spy = null; b.clock = null; watch.sum(); say("really received ${(android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()) - rx) / 1000} kB, voices ran dry ${Player.holes} times, loudspeaker switched on ${Player.opened} times, the last time in $opening ms")
        say("listening for speech takes ${sum / count / 1000} µs of every 32 ms, at most ${slow / 1000} µs"); if (!b.listening) b.talk.pause()
    }

    /** The engine without the internet, on this phone: how long it takes, how much memory. "ear=4 plan=1 w1 m2 ..." with the models in the app's own folder `packs`, sounds in `feed`. */
    private fun engine(c: Context, a: String) {
        val home = File(c.filesDir, "packs"); val w = a.split(' ').filter { it.isNotEmpty() }; fun n(k: String, d: Int) = w.firstOrNull { it.startsWith("$k=") }?.substringAfter('=')?.toInt() ?: d
        fun memory(): String { val m = android.os.Debug.MemoryInfo(); android.os.Debug.getMemoryInfo(m); val r = Runtime.getRuntime(); return "memory ${m.totalPss / 1024} MB (its own ${m.totalPrivateDirty / 1024}, Java ${(r.totalMemory() - r.freeMemory()) shr 20} of ${r.maxMemory() shr 20})" }
        say("before: ${memory()}"); var t = SystemClock.elapsedRealtime(); val ear = AllEar(File(home, "hear"), n("ear", 4), if (n("plan", 1) == 1) plan(c) else null); say("ear ready after ${SystemClock.elapsedRealtime() - t} ms, ${memory()}")
        val b = c.brain; val all = io.github.subhadeeproy3902.speakforme.core.Lang.entries
        try {
            repeat(n("times", 1)) { for (f in w.filter { '=' !in it }) {
                val pcm = Google.wav(File(c.getExternalFilesDir(null), "$f.wav").readBytes()).pcm; t = SystemClock.elapsedRealtime(); val h = ear.hear(pcm, all.toSet()); say("$f ${pcm.size / 16} ms of sound: heard after ${SystemClock.elapsedRealtime() - t} ms (${ear.took}), trust ${h.trust}: ${h.text}")
                val from = io.github.subhadeeproy3902.speakforme.core.Lang.ofScript(h.text) ?: continue
                for (to in all.filter { it != from }) { t = SystemClock.elapsedRealtime(); val o = b.inWords(h.text, from, to); say("   $to after ${SystemClock.elapsedRealtime() - t} ms: ${o?.text} ${if (o?.sure == true) "" else "(not sure)"}") }
            } }
            say(memory())
        } finally { ear.close() }
    }

    /** The app really listens, as in a conversation, and says the same words in different ways. The phone's microphone, turned up, and the laptop's hear what comes out. "ways <voice>.pcm-name,... <way>,..." */
    private suspend fun ways(c: Context, b: Brain, a: String) {
        val dir = c.getExternalFilesDir(null); val voices = a.substringBefore(' ').split(',').map { n -> File(dir, "$n.pcm").readBytes().let { r -> ShortArray(r.size / 2) { ((r[2 * it].toInt() and 255) or (r[2 * it + 1].toInt() shl 8)).toShort() } } }
        fun kind(usage: Int, content: Int): android.media.AudioAttributes {
            val k = android.media.AudioAttributes.Builder(); k.setUsage(usage); k.setContentType(content); return k.build()
        }
        val m = c.getSystemService(android.media.AudioManager::class.java)
        withContext(Dispatchers.Main) { b.listen(true) }; delay(1_500); val ear = Ear(File(dir, "ways-mic.pcm"), android.media.MediaRecorder.AudioSource.MIC, alone = true); val zero = now(); delay(1_500)
        for (w in a.substringAfter(' ').split(',')) for ((i, v) in voices.withIndex()) {
            way = when (w) { "media" -> kind(android.media.AudioAttributes.USAGE_MEDIA, android.media.AudioAttributes.CONTENT_TYPE_SPEECH); "music" -> kind(android.media.AudioAttributes.USAGE_MEDIA, android.media.AudioAttributes.CONTENT_TYPE_MUSIC); "helper" -> kind(android.media.AudioAttributes.USAGE_ASSISTANT, android.media.AudioAttributes.CONTENT_TYPE_SPEECH); "guide" -> kind(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, android.media.AudioAttributes.CONTENT_TYPE_SPEECH); "game" -> kind(android.media.AudioAttributes.USAGE_GAME, android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION); else -> null }
            mode = if (w == "game" || w == "fast") android.media.AudioTrack.PERFORMANCE_MODE_LOW_LATENCY else 0; val x = if (w == "soft") ShortArray(v.size) { (v[it] * .35f).toInt().toShort() } else v
            delay(3_600); say("WAY $w voice $i at ${now() - zero}"); b.play(Sound(x, 24_000)); delay(v.size / 24L + 900)
        }
        way = null; mode = 0; delay(500); ear.close(); withContext(Dispatchers.Main) { b.listen(false) }; say("volume ${m.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)} of ${m.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)}")
    }

    /** The phone's own unprocessed microphone hears what really comes out of the loudspeaker, while another one is open as in a conversation. */
    @android.annotation.SuppressLint("MissingPermission") private class Ear(file: File, source: Int = android.media.MediaRecorder.AudioSource.UNPROCESSED, alone: Boolean = false) {
        private fun mic(source: Int, rate: Int) = android.media.AudioRecord(source, rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 65_536).apply { startRecording() }
        private val call = if (alone) null else mic(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16_000); private val raw = mic(source, 48_000); @Volatile private var on = true; private val out = file.outputStream().buffered()
        private val a = Thread { val f = ShortArray(512); while (on) { if (call == null) Thread.sleep(50) else call.read(f, 0, 512) } }.apply { start() }
        private val b = Thread { val f = ShortArray(960); while (on) { val k = raw.read(f, 0, 960); if (k > 0) out.write(ByteArray(k * 2) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }) } }.apply { priority = Thread.MAX_PRIORITY; start() }
        fun close() { on = false; a.join(1_000); b.join(1_000); for (r in listOfNotNull(call, raw)) { r.stop(); r.release() }; out.close() }
    }

    /** Writes down what comes over the lines to Google and when, but sound only as "begins" and "pauses". */
    private class Watch(private val show: (String) -> Unit, file: File? = null) : (String, String) -> Unit {
        /** Everything with its time, the voices too, to look at them on the computer. */
        private val all = file?.bufferedWriter(); private val birth = SystemClock.elapsedRealtime()
        @Synchronized private fun keep(kind: String, what: String) { runCatching { all?.write("${SystemClock.elapsedRealtime() - birth}\t$kind\t$what\n") } }
        private fun say(s: String) { show(s); keep("NOTE", s) }
        fun tell(s: String) = say(s)
        fun played(pcm: ShortArray, rate: Int, dry: Int) { val b = java.nio.ByteBuffer.allocate(pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(pcm); keep("PLAY", "$rate $dry ${java.util.Base64.getEncoder().encodeToString(b.array())}") }
        fun close() { runCatching { synchronized(this) { all?.close() } } }
        private var zero = SystemClock.elapsedRealtime(); private val loud = HashMap<String, Boolean>(); private val sums = HashMap<String, LongArray>()   // sound ms, silence ms, bytes
        fun start(name: String) { zero = SystemClock.elapsedRealtime(); say("--- $name") }
        fun note(s: String) = say("${SystemClock.elapsedRealtime() - zero} $s")
        fun sum() { close(); for ((l, s) in sums) say("line $l: ${s[0]} ms of sound, ${s[1]} ms of silence, ${s[2] / 1000} kB received") }
        @Synchronized override fun invoke(line: String, what: String) {
            keep(line, what)
            if (!what.startsWith("{")) { note("$line $what"); return }
            val n = sums.getOrPut(line) { LongArray(3) }; n[2] += what.length.toLong(); val m = runCatching { JSONObject(what) }.getOrNull() ?: return note("$line ? ${what.take(200)}")
            val c = m.optJSONObject("serverContent"); val parts = c?.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) { for (i in 0 until parts.length()) { val d = parts.optJSONObject(i)?.optJSONObject("inlineData")?.optString("data") ?: continue; val b = java.util.Base64.getDecoder().decode(d); var top = 0; for (k in 0 until b.size / 2) top = maxOf(top, kotlin.math.abs((b[2 * k].toInt() and 255) or (b[2 * k + 1].toInt() shl 8))); val on = top > 150; n[if (on) 0 else 1] += b.size / 48L; if (loud.put(line, on) != on) note("$line voice ${if (on) "begins" else "pauses"} (piece of ${b.size / 48} ms, loudest $top)"); parts.optJSONObject(i)?.remove("inlineData") }
                if ((0 until parts.length()).all { parts.optJSONObject(it)?.length() == 0 }) c.remove("modelTurn") }
            if (c != null && c.length() == 0) m.remove("serverContent"); if (m.length() > 0) note("$line $m".take(420))
        }
    }

    /** The phone speaks and listens at the same time: how much of its own voice does it hear, with and without Android's echo canceller? No sound is kept. */
    @android.annotation.SuppressLint("MissingPermission") private suspend fun echo(c: Context) {
        val s = PhoneVoice(c).speak("നമസ്കാരം. എനിക്ക് ഒരു മുറി വാടകയ്ക്ക് വേണം. നിങ്ങളുടെ കൈയിൽ മുറി ഉണ്ടോ?", Lang.Ml) ?: return say("no voice")
        for ((name, source) in listOf("plain" to android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, "echo cancelled" to android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION)) {
            val r = android.media.AudioRecord(source, 16_000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16_384)
            val fx = if (name != "plain") runCatching { android.media.audiofx.AcousticEchoCanceler.create(r.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
            val vad = SpeechDetector(c); val before = ArrayList<Double>(); val during = ArrayList<Double>(); var speech = 0; var on = false; val done = kotlinx.coroutines.CompletableDeferred<Unit>()
            val p = io.github.subhadeeproy3902.speakforme.core.Player("echo", { rate -> ProbeTrack(rate) }, { on = true }, { on = false; done.complete(Unit) })
            r.startRecording(); val from = now(); var said = false; val f = ShortArray(512)
            while (now() - from < 12_000 && !done.isCompleted) { var n = 0; while (n < 512) { val k = r.read(f, n, 512 - n); if (k <= 0) break; n += k }; if (n < 512) break; val v = vad.of(f); var e = 0.0; for (x in f) e += x * x.toDouble(); val db = 10 * kotlin.math.log10(e / 512 + 1); if (on) { during += db; if (v > .5f) speech++ } else if (!said) before += db; if (!said && now() - from > 1200) { said = true; p.say(1, s.pcm, s.rate); p.finish(1) } }
            r.stop(); r.release(); say("$name: canceller ${fx != null && fx.enabled}, room ${before.sorted().getOrNull(before.size / 2)?.toInt()} dB, while it speaks ${during.sorted().getOrNull(during.size / 2)?.toInt()} dB, loudest ${during.maxOrNull()?.toInt()} dB, taken for speech ${speech * 100 / maxOf(1, during.size)}%"); fx?.release(); delay(400)
        }
    }

    /** Can Google leave out the sound when only text is wanted? */
    private suspend fun modes(c: Context) {
        val key = Store(c).key ?: return say("no key"); val pcm = c.assets.open("them1.wav").use { it.readBytes() }.let { Google.wav(it).pcm }
        val watch = Watch(::say); Live.trace = watch; val usual = Live.linger; Live.linger = 60_000
        val s = LiveSession(Live.client(), "${Live.URL}?key=$key", { Live.setup(Lang.En, "Kore", Live.guide(Lang.En, Both())).replace("\"AUDIO\"", "\"TEXT\"") }, c.brain.scope, ::now, { true }) { e -> if (e is LiveSession.Out.Failed) say("failed: ${e.why}") }
        watch.start("text only"); s.open(); for (k in 0 until pcm.size / 512) { s.send(pcm.copyOfRange(k * 512, k * 512 + 512)); delay(30) }; s.end(); delay(2_500); s.close(); delay(300); Live.trace = null; Live.linger = usual; watch.sum()
    }

    /** Google's list of voices that fits a word, such as Malayalam. The key stays on the phone. */
    private suspend fun library(c: Context, a: String) = withContext(Dispatchers.IO) {
        val key = Store(c).key ?: return@withContext say("no key"); var page = ""; var n = 0; var all = 0
        do {
            val u = "https://generativelanguage.googleapis.com/v1beta/voices?type=prebuilt&pageSize=50" + (if (a.isBlank()) "" else "&search=" + java.net.URLEncoder.encode(a, "UTF-8")) + (if (page.isEmpty()) "" else "&pageToken=" + java.net.URLEncoder.encode(page, "UTF-8"))
            val r = Live.client().newCall(okhttp3.Request.Builder().url(u).header("x-goog-api-key", key).build()).execute(); val text = r.use { it.body.string() }; if (!r.isSuccessful) return@withContext say("${r.code} ${text.take(600)}")
            val m = JSONObject(text); val v = m.optJSONArray("voices") ?: org.json.JSONArray(); if (n == 0 && v.length() > 0) say("the first one, whole: ${v.getJSONObject(0).toString().take(800)}")
            for (i in 0 until v.length()) { val x = v.getJSONObject(i); all++; say("VOICE " + listOf("id", "name", "displayName", "languageCode", "language_code", "accent", "gender", "pitch", "persona", "description").mapNotNull { k -> x.opt(k)?.toString()?.takeIf { it.isNotBlank() }?.let { "$k=${it.take(110)}" } }.joinToString(" | ")) }
            page = m.optString("nextPageToken", m.optString("next_page_token", "")); n++
        } while (page.isNotEmpty() && n < 6)
        say("$all voices in $n pages")
    }

    /** One recording into one line, with one voice: "ml|voice|recording|name of the result". What it says is saved, to compare voices. */
    private suspend fun hear(c: Context, a: String) {
        val (to, voice, file, name) = a.split('|'); val key = Store(c).key ?: return say("no key"); val lang = Lang.of(to)!!; val pcm = Google.wav(File(c.getExternalFilesDir(null), "$file.wav").readBytes()).pcm
        val sound = ArrayList<ShortArray>(); val heard = StringBuilder(); val said = StringBuilder(); var on = true; var last = now(); var first = 0L; var why: Any? = null; val was = Live.native; Live.native = emptyMap(); val set = Live.setup(lang, voice, Live.guide(lang, c.brain.ui.value.prefs.both)); Live.native = was
        val s = LiveSession(Live.client(), "${Live.URL}?key=$key", { set }, c.brain.scope, ::now, { on }) { e -> when (e) { is LiveSession.Out.Voice -> if (e.pcm.any { it > 150 || it < -150 } || sound.isNotEmpty()) { synchronized(sound) { sound += e.pcm }; if (e.pcm.any { it > 150 || it < -150 }) { last = now(); if (first == 0L) first = last } }; is LiveSession.Out.Heard -> heard.append(e.text); is LiveSession.Out.Said -> { said.append(e.text); last = now() }; is LiveSession.Out.Failed -> why = e.why; else -> {} } }
        s.open(); for (k in 0 until pcm.size / 512) { s.send(pcm.copyOfRange(k * 512, k * 512 + 512)); delay(31) }; s.end(); val end = now(); last = end; while (now() - last < 2_500 && now() - end < 15_000 && why == null) delay(50); on = false; s.close()
        val all = synchronized(sound) { sound.sumOf { it.size }.let { n -> ShortArray(n).also { o -> var at = 0; for (x in sound) { x.copyInto(o, at); at += x.size } } } }
        val d = java.nio.ByteBuffer.allocate(all.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); for (v in all) d.putShort(v); File(c.getExternalFilesDir(null), "$name.pcm").writeBytes(d.array())
        say("$name $voice: ${all.size / 24} ms, ${pitch(Sound(all, 24_000))} Hz, began ${first - end} ms after the end, failed=$why plain=${Live.plain} | $heard | $said")
    }

    private val hello = mapOf(Lang.Ml to "നമസ്കാരം, സുഖമാണോ?", Lang.En to "Hello, how are you?", Lang.Hi to "नमस्ते, आप कैसे हैं?", Lang.Bn to "নমস্কার, কেমন আছেন?")

    /** Makes the voice of a pretend person for the test through the air: "file|voice|words". The computer fetches the file and plays it to the phone. */
    private suspend fun make(c: Context, a: String) {
        val (file, who, words) = a.split('|'); val http = Live.client(); val l = Lang.ofScript(words) ?: Lang.Ml; val t = now()
        var s: Sound? = null
        for (n in 1..3) { try { s = Google(http, { Store(c).key }).speak(words, who); say("$file is Google's voice $who"); break } catch (e: Google.Problem) { say("$file try $n: Google said ${e.why}"); if (e.why == io.github.subhadeeproy3902.speakforme.core.Trouble.Limit) delay(12_000) else delay(1_000) } }
        s = s ?: PhoneVoice(c).speak(words, l) ?: return say("$file: no voice")
        val d = java.nio.ByteBuffer.allocate(44 + s.pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        d.put("RIFF".toByteArray()).putInt(36 + s.pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(s.rate).putInt(s.rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(s.pcm.size * 2); for (v in s.pcm) d.putShort(v)
        java.io.File(c.getExternalFilesDir(null), "$file.wav").writeBytes(d.array()); say("$file: ${s.pcm.size * 1000L / s.rate} ms of sound, ${pitch(s)} Hz, made in ${now() - t} ms")
    }

    /** A real conversation through the air. The microphone is on, and everything that happens is written down with its time, also how loud it is at the phone (a letter for every 32 ms, 3 dB each). No sound is kept. */
    /** Is it the app that crackles, or the phone? The same tone and the same voice, once the way the app plays them and once the way a music player would, recorded by the phone's own microphone. */
    @android.annotation.SuppressLint("MissingPermission") private suspend fun ab(c: Context, a: String) {
        val dir = c.getExternalFilesDir(null); val voice = Google.wav(File(dir, a).readBytes()); val rate = 24_000
        val tone = ShortArray(rate * 3) { (9000 * minOf(1.0, it / 1200.0, (rate * 3 - it) / 1200.0) * kotlin.math.sin(2 * Math.PI * 600 * it / rate)).toInt().toShort() }
        suspend fun app(x: ShortArray, louder: Float) {
            val done = kotlinx.coroutines.CompletableDeferred<Unit>(); val p = Player("ab", { loudspeaker(it) }, ended = { done.complete(Unit) }, louder = louder); val from = now(); var at = 0; var k = 0
            while (at < x.size) { p.say(1, x.copyOfRange(at, minOf(x.size, at + 6000)), rate); at += 6000; k++; delay(maxOf(0, from + k * 250L + (if (k % 4 == 0) 120 else 0) - now())) }; p.finish(1); withTimeoutOrNull(15_000) { done.await() }
        }
        suspend fun plain(x: ShortArray) {
            val y = ShortArray(x.size * 4) { val i = it / 4; val h = it / 2 % 2; if (h == 0) x[i] else ((x[i] + x[minOf(x.size - 1, i + 1)]) / 2).toShort() }          // 48 kHz, two channels, everything in memory before it starts
            val t = android.media.AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAudioFormat(android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48_000).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build()).setTransferMode(android.media.AudioTrack.MODE_STATIC).setBufferSizeInBytes(y.size * 2).build()
            t.write(y, 0, y.size); t.play(); delay(x.size * 1000L / rate + 300); t.stop(); t.release()
        }
        val ways = listOf<Pair<String, suspend () -> Unit>>("1-tone-app" to { app(tone, 1f) }, "2-tone-plain" to { plain(tone) }, "3-voice-app" to { app(voice.pcm, 2.4f) }, "4-voice-not-louder" to { app(voice.pcm, 1f) }, "5-voice-plain" to { plain(voice.pcm) }, "6-laptop" to { say("LAPTOP NOW"); delay(9_000) })
        for ((name, way) in ways) {
            val r = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, 16_000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 32_768); var on = true; r.startRecording()
            val t = Thread { File(dir, "ab-$name.pcm").outputStream().buffered().use { o -> val f = ShortArray(512); while (on) { val n = r.read(f, 0, 512); if (n > 0) o.write(ByteArray(n * 2) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }) } } }.apply { priority = Thread.MAX_PRIORITY; start() }
            delay(300); say(name); way(); delay(300); on = false; t.join(1_000); r.stop(); r.release(); delay(500)
        }
        say("holes ${Player.holes}")
    }

    /**
     * Plays sounds from the app's folder (24 kHz, raw) out of the loudspeaker and records each with the phone's own microphone: "old-1 new-1 @raw-1".
     * As they are, or with an @ the way the app plays what Google sends: in pieces, through everything that mends and evens it out.
     */
    @android.annotation.SuppressLint("MissingPermission") private suspend fun loud(c: Context, a: String) {
        val dir = c.getExternalFilesDir(null); val rate = 24_000
        for (name in a.split(' ')) {
            val b = java.nio.ByteBuffer.wrap(File(dir, name.removePrefix("@") + ".pcm").readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(); val x = ShortArray(b.remaining()).also { b.get(it) }
            val r = android.media.AudioRecord(android.media.MediaRecorder.AudioSource.UNPROCESSED, 48_000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 96_000); var on = true; r.startRecording()
            val t = Thread { File(dir, "mic-${name.replace('@', 'a')}.pcm").outputStream().buffered().use { o -> val f = ShortArray(1024); while (on) { val n = r.read(f, 0, 1024); if (n > 0) o.write(ByteArray(n * 2) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }) } } }.apply { priority = Thread.MAX_PRIORITY; start() }
            delay(300)
            if (name.startsWith("@")) {
                val done = kotlinx.coroutines.CompletableDeferred<Unit>(); val p = Player("loud", { loudspeaker(it) }, ended = { done.complete(Unit) }, louder = 1.8f); val tight = io.github.subhadeeproy3902.speakforme.core.Tight(rate); val from = now(); var k = 0
                for (i in x.indices step 6000) { p.say(1, tight.of(x.copyOfRange(i, minOf(x.size, i + 6000))), rate); k++; delay(maxOf(0, from + k * 250L - now())) }; p.finish(1); withTimeoutOrNull(15_000) { done.await() }
            } else withContext(Dispatchers.IO) {
                val s = loudspeaker(rate); var i = 0; s.write(ShortArray(rate * 3 / 10), 0, rate * 3 / 10); while (i < x.size) { val n = s.write(x, i, minOf(960, x.size - i)); if (n <= 0) break; i += n }; s.write(ShortArray(rate / 10), 0, rate / 10); delay(500); s.close()
            }
            delay(250); on = false; t.join(1_000); r.stop(); r.release(); say("$name played")
        }
    }

    /** Which of the phone's microphone settings hears people best? Records each one, while the laptop plays the same sentence again and again. */
    @android.annotation.SuppressLint("MissingPermission") private suspend fun mics(c: Context, seconds: Int) {
        val s = android.media.MediaRecorder.AudioSource::class.java
        for (name in listOf("VOICE_RECOGNITION", "MIC", "CAMCORDER", "UNPROCESSED", "VOICE_COMMUNICATION", "VOICE_PERFORMANCE")) {
            val id = s.getField(name).getInt(null); val r = android.media.AudioRecord(id, 16_000, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 16_384); val vad = SpeechDetector(c); val vad2 = SpeechDetector(c); val near = Near(); val f = ShortArray(512); val db = ArrayList<Double>(); var raw = 0; var up = 0
            if (r.state != android.media.AudioRecord.STATE_INITIALIZED) { say("$name: not there"); r.release(); continue }
            File(c.getExternalFilesDir(null), "mic-$name.pcm").outputStream().buffered().use { o -> r.startRecording(); repeat(seconds * 1000 / 32) { var n = 0; while (n < 512) { val k = r.read(f, n, 512 - n); if (k <= 0) break; n += k }; var e = 0.0; for (v in f) e += v * v.toDouble(); db += 10 * kotlin.math.log10(e / 512 + 1); if (vad.of(f) > .5f) raw++; if (vad2.of(near.of(f)) > .5f) up++; o.write(ByteArray(1024) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }) } }
            r.stop(); r.release(); db.sort(); say("$name ($id): room ${db[db.size / 12].toInt()} dB, speech ${db[db.size * 7 / 10].toInt()} dB, loudest ${db.last().toInt()} dB, noticed as speech ${raw * 100 / db.size}%, with the boost ${up * 100 / db.size}%"); delay(150)
        }
    }

    private suspend fun talk(b: Brain, seconds: Int, file: String?) {
        val dir = b.app.getExternalFilesDir(null); val watch = Watch(::say, File(dir, "talk.trace")); val zero = now(); watch.start("a talk through the air"); Live.trace = watch; spy = watch::played; val sound = File(dir, "talk.pcm").outputStream().buffered(); val loud = StringBuffer(); var first = 0L; var last = 0L; val bytes = b.bytes
        b.tap = { f -> last = now() - zero; if (first == 0L) first = last; var s = 0.0; for (v in f) s += v * v.toDouble(); val raw = ByteArray(f.size * 2) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }; synchronized(sound) { runCatching { sound.write(raw) } }; loud.append('A' + (10 * kotlin.math.log10(s / f.size + 1) / 3).toInt().coerceIn(0, 25)) }
        val sure = StringBuffer(); b.sure = { sure.append('0' + (it * 9.99f).toInt()) }
        // From a file: a recording of an earlier talk takes the place of the microphone, at the same speed.
        val play = file?.let { n -> val x = File(dir, n).readBytes(); b.scope.launch(Dispatchers.Default) { b.talk.start(); var at = 0; val from = now(); var k = 0; while (at + 1024 <= x.size) { val o = at; b.sound(ShortArray(512) { ((x[o + 2 * it].toInt() and 255) or (x[o + 2 * it + 1].toInt() shl 8)).toShort() }); at += 1024; k++; delay(maxOf(0, from + k * 32L - now())) } } }
        if (file == null) withContext(Dispatchers.Main) { b.listen(true) }
        var phase: Phase? = null; val told = HashMap<Long, String>(); val began = HashSet<Long>(); var trouble: Any? = null
        while (now() - zero < seconds * 1000L && (b.listening || play?.isActive == true || now() - zero < 3_000)) {
            val s = b.talk.state.value; val at = now() - zero
            if (s.phase != phase) { phase = s.phase; watch.tell("$at PHASE $phase${if (phase == Phase.Speaking) (if (s.tellsMe) " to me" else " to them") else ""}") }
            for (l in s.lines) { if (l.said.isNotBlank() && began.add(l.id)) watch.tell("$at WORDS ${l.id} ${l.who}"); val x = "${l.who} voice=${l.voice} live=${l.live} waited=${l.waited}"; if (told.put(l.id, x) != x) watch.tell("$at LINE ${l.id} $x | ${l.heard} | ${l.said} | ${l.means ?: ""}") }
            if (s.trouble != trouble) { trouble = s.trouble; watch.tell("$at TROUBLE $trouble") }
            delay(15)
        }
        play?.cancel(); if (file != null) b.talk.pause(); b.sure = null; sure.toString().chunked(800).forEach { say("SURE $it") }
        b.tap = null; synchronized(sound) { sound.close() }; withContext(Dispatchers.Main) { b.listen(false) }; delay(300); Live.trace = null; spy = null; watch.sum(); say("voices ran dry ${Player.holes} times, loudspeaker switched on ${Player.opened} times, the last time in $opening ms"); say("DATA ${(b.bytes - bytes) / 1000} kB in ${(now() - zero) / 1000} s"); say("LOUD $first $last ${loud.length}"); loud.toString().chunked(800).forEach { say("LOUD $it") }
    }

    /** Draws a small Malayalam notice and lets the app read it like a photo. */
    private suspend fun photo(b: Brain) {
        val m = Bitmap.createBitmap(900, 500, Bitmap.Config.ARGB_8888); val k = Canvas(m); k.drawColor(Color.WHITE); val p = Paint().apply { color = Color.BLACK; textSize = 64f; isAntiAlias = true }
        listOf("ഇന്ന് അവധി", "ചായ ₹12", "ഊണ് ₹80", "പുകവലി പാടില്ല").forEachIndexed { i, s -> k.drawText(s, 60f, 110f + i * 105, p) }
        val t = now(); b.read(ByteArrayOutputStream().also { m.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()); withTimeoutOrNull(30_000) { while (b.ui.value.photo.busy) delay(20) }; val r = b.ui.value.photo
        say("photo in ${now() - t} ms: ${r.problem ?: r.pairs.joinToString { "${it.first} = ${it.second}" }}")
    }
}

/** The app's own loudspeaker, for the echo test. */
private fun ProbeTrack(rate: Int): io.github.subhadeeproy3902.speakforme.core.Track = loudspeaker(rate)

/** Keeps the internet for the test while the owner uses another app: Android cuts it off for an app that is out of sight and runs no service. */
class Stay : android.app.Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(android.app.NotificationChannel("test", "Test", android.app.NotificationManager.IMPORTANCE_LOW))
        startForeground(77, android.app.Notification.Builder(this, "test").setSmallIcon(R.drawable.ic_note).setContentTitle("Test is running").build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        android.os.Handler(mainLooper).postDelayed({ stopSelf() }, 420_000); return START_NOT_STICKY
    }
}
