package io.github.subhadeeproy3902.speakforme

import androidx.annotation.Keep
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Ear
import io.github.subhadeeproy3902.speakforme.core.Mouth
import io.github.subhadeeproy3902.speakforme.core.Near
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.PhoneInterpreter
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.Talk
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import io.github.subhadeeproy3902.speakforme.core.Bridge
import io.github.subhadeeproy3902.speakforme.core.Cutter
import io.github.subhadeeproy3902.speakforme.core.Google
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Native
import io.github.subhadeeproy3902.speakforme.core.NativeMover
import io.github.subhadeeproy3902.speakforme.core.Words
import java.io.File

/**
 * The engine without the app around it, started over the cable with `phone-test/bench.sh`: nothing to install and nothing on the screen, and it may use the same processor cores
 * as an app that is being used. "ear=4 bridge=4 beam=4 plan=1 times=2 w1 m2 ..."
 */
@Keep object Bench {
    @JvmStatic fun main(a: Array<String>) {
        val home = File(a[0]); val w = a.drop(1)
        fun n(k: String, d: Int) = w.firstOrNull { it.startsWith("$k=") }?.substringAfter('=')?.toInt() ?: d
        fun ms(t: Long) = (System.nanoTime() - t) / 1_000_000
        fun memory() = File("/proc/self/status").readLines().filter { it.startsWith("VmRSS") || it.startsWith("RssAnon") }.joinToString { it.replace(Regex("\\s+"), " ") }
        System.loadLibrary("tiny"); println("fast cores ${Native.cores()}, allowed ${File("/proc/self/status").readLines().first { it.startsWith("Cpus_allowed_list") }.substringAfter(':').trim()}")
        if (n("usage", 0) > 0) way = android.media.AudioAttributes.Builder().setUsage(n("usage", 0)).setContentType(n("content", 1)).build()
        mode = n("mode", 0); if (n("path", 0) == 1) { val o = loudspeaker(24_000); val s = ShortArray(480); println("PATH"); repeat(150) { o.write(s, 0, 480) }; o.close(); Runtime.getRuntime().halt(0) }
        var t = System.nanoTime(); val ear = AllEar(File(home, "hear"), n("ear", 4), if (n("plan", 1) == 1) File(home, "plan.onnx").readBytes() else null, n("spin", 1) == 1); println("hearing ready after ${ms(t)} ms, ${memory()}")
        t = System.nanoTime(); val dir = File(home, "indic-indic"); val m = NativeMover.open(File(home, "indic-indic.bin").path, n("bridge", 4)) ?: error("no translator")
        val b = Bridge(Cutter(File(dir, "model.SRC").readBytes(), File(dir, "dict.SRC.json").readBytes()), Cutter(File(dir, "model.TGT").readBytes(), File(dir, "dict.TGT.json").readBytes()), m); println("translator ready after ${ms(t)} ms, ${memory()}")
        val words = Words({ f, to -> if (f == Lang.En || to == Lang.En) null else b }) { _, _ -> null }; val all = Lang.entries.toSet()
        w.firstOrNull { it.startsWith("talk=") }?.let { talk(home, ear, words, it.substringAfter('=')) }
        if (n("quiet", 0) > 0) { quiet(home, ear, words, n("quiet", 0), n("work", 1) == 1); println(memory()); Runtime.getRuntime().halt(0) }
        repeat(n("times", 1)) { for (f in w.filter { '=' !in it }) {
            val pcm = Google.wav(File(home, "$f.wav").readBytes()).pcm; t = System.nanoTime(); val h = ear.hear(pcm, all); println("$f ${pcm.size / 16} ms of sound: heard after ${ms(t)} ms (${ear.took}), trust ${"%.2f".format(h.trust)}: ${h.text}")
            val from = Lang.ofScript(h.text) ?: continue; val to = if (from == Lang.Ml) Lang.Bn else Lang.Ml
            t = System.nanoTime(); val o = words.translate(h.text, from, to); println("   $to after ${ms(t)} ms: ${o?.text}${if (o?.sure == true) "" else " (not sure)"}")
            for (s in Words.sentences(h.text).take(1)) for (beam in listOf(1, 4)) { t = System.nanoTime(); val r = b.translate(s, from, to, beam); val x = ms(t); t = System.nanoTime(); b.rate(r.first().second, to, s, from); println("   first sentence, beam $beam: $x ms, reading it back ${ms(t)} ms") }
        } }
        println(memory()); Runtime.getRuntime().halt(0)
    }

    /** Plays silence the way the app plays a voice, while the engine works as hard as it can. Whoever starts it counts in Android's sound system how often the loudspeaker got nothing. */
    private fun quiet(home: File, ear: Ear, words: Words, seconds: Int, work: Boolean) {
        val pcm = Google.wav(File(home, "w2.wav").readBytes()).pcm; val both = setOf(Lang.Bn, Lang.Ml); val text = ear.hear(pcm, both).text; words.translate(text, Lang.Bn, Lang.Ml)
        var on = true; var dry = 0; var worst = 0L; val until = System.nanoTime() + seconds * 1_000_000_000L
        val player = Thread {
            val o = loudspeaker(24_000); val s = ShortArray(480); var last = System.nanoTime(); println("PLAYING"); while (on) { o.write(s, 0, 480); val z = System.nanoTime(); worst = maxOf(worst, z - last); last = z }; o.close()
        }.apply { start() }
        spy = { _, _, d -> dry = d }; Thread.sleep(1_500); println("COUNT"); Thread.sleep(400); var n = 0; val from = System.nanoTime()
        while (System.nanoTime() < until) if (work) { ear.hear(pcm, both); words.translate(text, Lang.Bn, Lang.Ml); n++ } else Thread.sleep(50)
        println("COUNT"); Thread.sleep(600); on = false; player.join(); println("worked $n times, ${if (n > 0) (System.nanoTime() - from) / 1_000_000 / n else 0} ms each, the app's own player ran dry $dry times, longest wait of the player ${worst / 1_000_000} ms")
    }

    /** A whole conversation out of a file, as fast as in life. The sound takes the same way as in the app, only the phone's own voice is silent. */
    private fun talk(home: File, ear: Ear, words: Words, file: String) = runBlocking {
        val apk = ZipFile(File(home, "bench.apk")); fun model(n: String) = apk.getInputStream(apk.getEntry("assets/$n")).use { it.readBytes() }
        val vad = SpeechDetector(model("vad.onnx")); val ends = EndDetector(model("turn.onnx")); val near = Near(); val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default); val zero = System.nanoTime(); fun now() = (System.nanoTime() - zero) / 1_000_000
        val both = Both(Lang.Bn, Lang.Ml); lateinit var talk: Talk
        val mouth = object : Mouth {
            val lane = Channel<suspend () -> Unit>(Channel.UNLIMITED); var speaking = 0L; init { scope.launch { for (j in lane) j() } }
            override fun say(turn: Long, pcm: ShortArray, rate: Int) { lane.trySend { if (speaking != turn) { speaking = turn; delay(60); talk.voiceStarted(turn); println("${now()} SPEAKS $turn") }; var left = pcm.size * 1000L / rate; while (left > 0) { talk.voiceLevel(.5f); delay(minOf(left, 50)); left -= 50 } } }
            override fun finish(turn: Long) { lane.trySend { talk.voiceEnded(turn); println("${now()} DONE $turn"); speaking = 0 } }
            override fun stop() {}
        }
        val phone = PhoneInterpreter(both, { p, l -> val a = now(); ear.hear(p, l).also { println("$a HEARD ${p.size / 16} ms of sound in ${now() - a} ms") } }, { s, f, t -> val a = now(); words.translate(s, f, t).also { println("$a TRANSLATED in ${now() - a} ms: $s => ${it?.text}") } }, { t, _ -> delay(150); Sound(ShortArray(16 * t.length.coerceAtMost(60) * 60) { 500 }, 16_000) }, scope, Dispatchers.Default, { println("${now()} FAULT $it") }, stop = { println("${now()} STOP"); Native.stop() }) { talk.on(it) }
        talk = Talk(scope, ::now, mouth, { ends.of(it) > .5f }, { Talk.Rules(aloud = true, both = both) }, { phone }, { null }, translateBack = { words.translate(it, Lang.Ml, Lang.Bn)?.text })
        val x = Google.wav(File(home, "$file.wav").readBytes()).pcm; ear.hear(ShortArray(16_000), setOf(both.mine, both.theirs)); words.translate("ഞാൻ നാളെ രാവിലെ വരാം", Lang.Ml, Lang.Bn); val off = now(); talk.start(); val told = HashMap<Long, String>(); var late = 0L; var phase: Phase? = null
        for (k in 0 until x.size / 512) {
            val raw = x.copyOfRange(k * 512, k * 512 + 512); val f = if (talk.state.value.phase == Phase.Speaking) raw else near.of(raw); talk.frame(f, vad.of(f)); val s = talk.state.value
            if (s.phase != phase) { phase = s.phase; println("${now()} $phase${if (s.drowned) " (loud here)" else ""}") }
            for (l in s.lines) { val y = "${l.who} ${if (l.live) "live" else "over"} ${l.voice} waited=${l.waited}${if (l.sure) "" else " NOT SURE"} | ${l.heard} | ${l.said}"; if (told.put(l.id, y) != y) println("${now()} LINE ${l.id} $y") }
            val due = off + (k + 1) * 32L - now(); if (due > 0) delay(due) else late = maxOf(late, -due)
        }
        talk.pause(); delay(3_000); for (l in talk.state.value.lines) println("END ${l.id} at ${l.at} ${l.who} waited=${l.waited} ${l.voice}${if (l.sure) "" else " not sure"} | ${l.heard} | ${l.said}"); println("the sound was never more than $late ms late")
    }
}
