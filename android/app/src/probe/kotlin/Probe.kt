package io.github.subhadeeproy3902.speakforme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Near
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Phrases
import io.github.subhadeeproy3902.speakforme.core.Player
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.pitch
import io.github.subhadeeproy3902.speakforme.core.wav
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.Place
import io.github.subhadeeproy3902.speakforme.ui.Shade
import io.github.subhadeeproy3902.speakforme.ui.Step
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Checks over the cable, only in the test build: Xiaomi does not let a computer press buttons.
 *   adb shell am broadcast -n io.github.subhadeeproy3902.speakforme/io.github.subhadeeproy3902.speakforme.Probe --es do type --es a "Where\ is\ the\ bus"
 * The answers are in the log under "Probe".
 */
/** Every command is a new Probe, so what goes on between two of them is kept here. */
private var tape: java.io.OutputStream? = null; private var notes: java.io.Writer? = null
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
        "state" -> { val u = b.ui.value; val p = u.phone; say("key=${c.getSharedPreferences("app", 0).contains("key")} mic=${p.mic} voice=${p.voice} mine=${p.mine} broken=${p.broken} net=${p.net} room=${p.roomMb}MB met=${b.ui.value.prefs.met} loading=${b.ui.value.loading} battery=${p.battery} overlay=${p.overlay} notify=${p.notify} earbuds=${p.earbuds != null} mute=${p.mute} blocked=${p.blocked} listening=${b.listening} phase=${u.talk.phase} lines=${u.talk.lines.size} read=${u.prefs.read} theirs=${u.prefs.theirs} only=${u.talk.only} packs=${p.packs.map { "${it.id}:${it.done}" }} memory=${Debug.getPss() / 1024}MB"); say("${u.prefs.copy(saved = emptyList())} saved=${u.prefs.saved.size} history=${u.history.size}") }
        // "Settings", or "Hello 3" for the fourth page of the introduction
        "go" -> b.asks.tryEmit(a.split(' ').let { Ask.Open(Place.valueOf(it[0]), it.getOrNull(1)?.toInt() ?: 0) })
        "prefs" -> for (x in a.split(' ')) { val (k, v) = x.split('='); b.prefs { p -> when (k) { "read" -> p.with(p.both.mine(Lang.of(v)!!)); "theirs" -> p.with(p.both.theirs(Lang.of(v)!!)); "shade" -> p.copy(shade = Shade.valueOf(v)); "auto" -> p.copy(auto = v == "true"); "captions" -> p.copy(captions = v == "true"); "met" -> p.copy(met = v == "true"); "mobile" -> p.copy(mobile = v == "true"); "keep" -> p.copy(keep = v == "true"); "log" -> p.copy(log = v == "true"); "aloud" -> p.copy(aloud = v == "true"); else -> p } } }
        "listen" -> withContext(Dispatchers.Main) { b.listen(a == "on") }
        // What the microphone hears (air.pcm), and for every 32 ms how sure it is that somebody talks and what the app is doing (air.txt). Deleted with "clean"
        "tape" -> { b.tap = null; b.sure = null; tape?.close(); notes?.close(); tape = null; notes = null; if (a == "on") { val d = c.getExternalFilesDir(null); val s = File(d, "air.pcm").outputStream().buffered(); val n = File(d, "air.trace").bufferedWriter(); tape = s; notes = n
            b.tap = { f -> runCatching { for (v in f) { s.write(v.toInt() and 255); s.write(v.toInt() shr 8) } } }; b.sure = { p -> runCatching { n.write("$p ${b.talk.state.value.phase}\n") } } } }
        "type" -> say(type(b, a))
        "stress" -> stress(b, a.toIntOrNull() ?: 30)
        "tune" -> { for (x in a.split(' ')) { val v = x.substringAfter('=').toIntOrNull() ?: continue; when (x.substringBefore('=')) { "hiss" -> Player.hiss = v; "deep" -> Player.deep = v == 1; "ears" -> { Engines.ears = v; b.again() }; "movers" -> { Engines.movers = v; b.again() }; "mic" -> Mic.source = v } }; say("holes so far=${Player.holes}") }
        "again" -> b.again()
        "load" -> b.load()
        "pack" -> { val (id, on) = a.split(' '); b.pack(id, on == "get") }
        "check" -> { b.check(); delay(300); withTimeoutOrNull(60_000) { while (b.ui.value.steps.any { it.state == Step.State.Run || it.state == Step.State.Wait }) delay(200) }; b.ui.value.steps.forEach { say("${it.state} ${it.title}: ${it.text}") } }
        "say" -> { val p = Phrases.all.firstOrNull { it.en == a } ?: Phrases.all[0]; val t = now(); b.phrase(p); withTimeoutOrNull(500) { while (b.ui.value.playing == null) delay(5) }; val first = withTimeoutOrNull(6_000) { while (b.talk.state.value.phase != Phase.Speaking) delay(5); now() - t }; withTimeoutOrNull(15_000) { while (b.ui.value.playing != null) delay(20) }; say("“${p.en}” began after ${first ?: "never"} ms, over after ${now() - t} ms") }
        "side" -> b.side(when (a) { "me" -> Who.Me; "them" -> Who.Them; else -> null })
        "clear" -> b.clearTalk()
        "lines" -> for (l in b.talk.state.value.lines) say("${l.who}: “${l.heard}” => “${l.said}” waited=${l.waited} voice=${l.voice} live=${l.live}")
        "feed" -> feed(c, b, a)
        "engine" -> engine(c, a)
        "voices" -> { val v = PhoneVoice(c); for (l in Lang.entries) say("$l: ${v.all(l).joinToString { (x, hz) -> "${x.name} $hz Hz quality ${x.quality}" }.ifEmpty { "none" }}") }
        // How long the phone needs to make a voice, without a sound. "pace en,hi 3 20": these languages in turn, three times, then again after 20 s of rest
        "pace" -> { val (ls, n, rest) = a.split(' '); val v = PhoneVoice(c); val words = mapOf("en" to "The shop opens at nine and closes at", "hi" to "दुकान नौ बजे खुलती है और बंद होती है", "bn" to "দোকান নয়টায় খোলে আর বন্ধ হয়", "ml" to "കട ഒമ്പത് മണിക്ക് തുറക്കും അടയ്ക്കും"); var k = 0
            suspend fun round(what: String) { for (l in ls.split(',')) { val t = now(); val s = v.speak("${words[l]} ${++k}", io.github.subhadeeproy3902.speakforme.core.Lang.of(l)!!); say("$what $l: ${now() - t} ms for ${(s?.pcm?.size ?: 0) * 1000L / (s?.rate ?: 1)} ms of voice at ${s?.rate}") } }
            repeat(n.toInt()) { round("round ${it + 1}") }; delay(rest.toLong() * 1000); round("after $rest s") }
        "clean" -> say("deleted ${c.getExternalFilesDir(null)?.listFiles()?.count { (it.name.endsWith(".wav") || it.name.endsWith(".trace") || it.name.endsWith(".pcm")) && it.delete() }} recordings")
        else -> say("unknown: $what")
    } }

    private suspend fun type(b: Brain, a: String): String { val t = now(); b.type(a); val ok = withTimeoutOrNull(20_000) { while (b.ui.value.typed.let { it.text != a || it.busy }) delay(5); true }; val y = b.ui.value.typed; return "${if (ok == null) "TOO SLOW " else ""}${now() - t} ms, sure=${y.sure}: ${a.take(60)} => ${y.read?.let { "[$it] " } ?: ""}${y.out.take(200)}${y.means?.let { " => $it" } ?: ""}" }

    /** Cleans the memory hard between sentences. The version before 28 December 2026 crashed here. */
    private suspend fun stress(b: Brain, n: Int) {
        val texts = listOf("Where is the bus stop?", "How much is this?", "I live near the temple.", "The water is not coming.", "Please call the plumber tomorrow at 9.", "ബസ് എപ്പോൾ വരും?", "നാളെ രാവിലെ ഒൻപത് മണിക്ക് വരൂ", "ഇതിന് നൂറ്റമ്പത് രൂപ", "😀 ok?", "x".repeat(300), "നാളെ വരൂ ".repeat(60))
        val times = ArrayList<Long>(); var empty = 0; val t0 = now();
        repeat(n) { i -> val junk = ArrayList<ByteArray>(); repeat(40) { junk += ByteArray(500_000) }; junk.clear(); Runtime.getRuntime().gc(); System.runFinalization(); delay(40); val t = now(); type(b, texts[i % texts.size] + if (i >= texts.size) " " + i else ""); times += now() - t - 350; if (b.ui.value.typed.out.isBlank()) empty++ }
        times.sort(); say("stress: $n texts with a clean-up before each, no crash, $empty empty, middle ${times[times.size / 2]} ms, slowest ${times.last()} ms, all in ${(now() - t0) / 1000} s, memory ${Debug.getPss() / 1024} MB")
    }

    /** Plays recordings into the conversation instead of the microphone, one after the other, at normal speed. "near=1 rec=1 w1 wait=1500 w2": `rec` records the loudspeaker with the phone's own microphone. */
    private suspend fun feed(c: Context, b: Brain, names: String) {
        // With its note, as when it listens. Without it Android puts the app on the slow cores as soon as another one is in front, and gives it a silent microphone.
        withContext(Dispatchers.Main) { b.listen(true) }; delay(600); withContext(Dispatchers.Main) { b.listen(false) }; delay(400)
        val vad = SpeechDetector(c); val dice = java.util.Random(1); fun quiet() = ShortArray(512) { (dice.nextInt(17) - 8).toShort() }
        var slow = 0L; var sum = 0L; var count = 0; var next = now()
        suspend fun put(f: ShortArray): Float { val t = System.nanoTime(); val p = vad.of(f); val d = System.nanoTime() - t; slow = maxOf(slow, d); sum += d; count++; b.talk.frame(f, p); next += 32; delay(maxOf(0, next - now())); return p }
        val watch = Watch(::say, File(c.getExternalFilesDir(null), "feed.trace")); spy = watch::played; b.clock = { watch.note(it) }; var softer = 1f; var near: Near? = null; var ear: Ear? = null; val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
        b.talk.start(); repeat(30) { put(quiet()) }
        for (name in names.split(' ')) {
            if (name.startsWith("softer=")) { softer = Math.pow(10.0, -name.substringAfter('=').toInt() / 20.0).toFloat(); continue }       // dB: as if they stood further away
            if (name.startsWith("near=")) { near = if (name == "near=1") Near() else null; continue }
            if (name == "rec=1") { ear = Ear(File(c.getExternalFilesDir(null), "feed-mic.pcm")); continue }
            if (name.startsWith("wait=")) { repeat(name.substringAfter('=').toInt() / 32) { put(quiet()) }; continue }
            watch.start(name)
            val pcm = (File(c.getExternalFilesDir(null), "$name.wav").takeIf { it.exists() }?.readBytes() ?: c.assets.open(if (name == "sample") "sample.raw" else "$name.wav").use { it.readBytes() }).let { wav(it).pcm }.let { p -> ShortArray(p.size) { (p[it] * softer).toInt().toShort() } }
            val at = b.talk.state.value.lines.size; val began = now(); var last = began; var words = 0L; var spoke = 0L; var settled = 0L; var text = ""
            fun look() { val s = b.talk.state.value; val said = s.lines.getOrNull(at)?.said ?: ""; if (said.isNotBlank() && words == 0L) words = now() - began; if (said != text) { text = said; settled = now() }; if (s.phase == Phase.Speaking && spoke == 0L) spoke = now() - last }
            for (k in 0 until pcm.size / 512) { if (put(pcm.copyOfRange(k * 512, k * 512 + 512).let { near?.of(it) ?: it }) > .5f) last = now(); look() }
            watch.note("--- last word was at ${last - began}")
            val from = now(); while (now() - from < 12_000) { put(quiet()); look(); val s = b.talk.state.value; val l = s.lines.getOrNull(at); if (l != null && !l.live && s.phase == Phase.Listening && now() - from > 1_500 && (spoke > 0 || l.who != io.github.subhadeeproy3902.speakforme.core.Who.Me && !b.ui.value.prefs.aloud) && l.voice != io.github.subhadeeproy3902.speakforme.core.Voice.Waiting) break }
            for (l in b.talk.state.value.lines.drop(at)) say("$name ${l.who}: “${l.heard}” => “${l.said}” means=“${l.means}” waited=${l.waited} voice=${l.voice} live=${l.live}")
            say("$name (${pcm.size / 16} ms long): first translated words $words ms after the start, last change of the text ${if (settled > 0) settled - last else "never"} ms after the last word, voice ${if (spoke > 0) "$spoke ms after the last word" else "silent"}")
        }
        ear?.close(); spy = null; b.clock = null; watch.close(); say("really received ${(android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()) - rx) / 1000} kB, voices ran dry ${Player.holes} times, loudspeaker switched on ${Player.opened} times, the last time in $opening ms")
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
                val pcm = wav(File(c.getExternalFilesDir(null), "$f.wav").readBytes()).pcm; t = SystemClock.elapsedRealtime(); val h = ear.hear(pcm, all.toSet()); say("$f ${pcm.size / 16} ms of sound: heard after ${SystemClock.elapsedRealtime() - t} ms (${ear.took}), trust ${h.trust}: ${h.text}")
                val from = io.github.subhadeeproy3902.speakforme.core.Lang.ofScript(h.text) ?: continue
                for (to in all.filter { it != from }) { t = SystemClock.elapsedRealtime(); val o = b.inWords(h.text, from, to); say("   $to after ${SystemClock.elapsedRealtime() - t} ms: ${o?.text} ${if (o?.sure == true) "" else "(not sure)"}") }
            } }
            say(memory())
        } finally { ear.close() }
    }

    /** The phone's own unprocessed microphone hears what really comes out of the loudspeaker, while another one is open as in a conversation. */
    @android.annotation.SuppressLint("MissingPermission") private class Ear(file: File, source: Int = android.media.MediaRecorder.AudioSource.UNPROCESSED, alone: Boolean = false) {
        private fun mic(source: Int, rate: Int) = android.media.AudioRecord(source, rate, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, 65_536).apply { startRecording() }
        private val call = if (alone) null else mic(android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16_000); private val raw = mic(source, 48_000); @Volatile private var on = true; private val out = file.outputStream().buffered()
        private val a = Thread { val f = ShortArray(512); while (on) { if (call == null) Thread.sleep(50) else call.read(f, 0, 512) } }.apply { start() }
        private val b = Thread { val f = ShortArray(960); while (on) { val k = raw.read(f, 0, 960); if (k > 0) out.write(ByteArray(k * 2) { (f[it / 2].toInt() shr (it % 2 * 8)).toByte() }) } }.apply { priority = Thread.MAX_PRIORITY; start() }
        fun close() { on = false; a.join(1_000); b.join(1_000); for (r in listOfNotNull(call, raw)) { r.stop(); r.release() }; out.close() }
    }

    /** Writes down what happens and when. */
    private class Watch(private val show: (String) -> Unit, file: File? = null) {
        /** Everything with its time, the voices too, to look at them on the computer. */
        private val all = file?.bufferedWriter(); private val birth = SystemClock.elapsedRealtime()
        @Synchronized private fun keep(kind: String, what: String) { runCatching { all?.write("${SystemClock.elapsedRealtime() - birth}\t$kind\t$what\n") } }
        private fun say(s: String) { show(s); keep("NOTE", s) }
        fun tell(s: String) = say(s)
        fun played(pcm: ShortArray, rate: Int, dry: Int) { val b = java.nio.ByteBuffer.allocate(pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(pcm); keep("PLAY", "$rate $dry ${java.util.Base64.getEncoder().encodeToString(b.array())}") }
        fun close() { runCatching { synchronized(this) { all?.close() } } }
        private var zero = SystemClock.elapsedRealtime()
        fun start(name: String) { zero = SystemClock.elapsedRealtime(); say("--- $name") }
        fun note(s: String) = say("${SystemClock.elapsedRealtime() - zero} $s")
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
