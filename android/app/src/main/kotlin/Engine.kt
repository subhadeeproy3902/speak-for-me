package io.github.subhadeeproy3902.speakforme

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtSession
import io.github.subhadeeproy3902.speakforme.core.Bridge
import io.github.subhadeeproy3902.speakforme.core.Cutter
import io.github.subhadeeproy3902.speakforme.core.Ear
import io.github.subhadeeproy3902.speakforme.core.Heard
import io.github.subhadeeproy3902.speakforme.core.Hearer
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Native
import io.github.subhadeeproy3902.speakforme.core.NativeMover
import io.github.subhadeeproy3902.speakforme.core.Pieces
import io.github.subhadeeproy3902.speakforme.core.SpeechPicture
import java.io.File
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer

private fun floats(v: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(v), shape)
private fun longs(v: LongArray, vararg shape: Long) = OnnxTensor.createTensor(env, LongBuffer.wrap(v), shape)
private fun ints(v: IntArray, vararg shape: Long) = OnnxTensor.createTensor(env, IntBuffer.wrap(v), shape)

/** Understands Malayalam, Bengali, Hindi and English without the internet, all with one model (SraVaani 1.5). */
class AllEar(dir: File, threads: Int = Engines.ears, plan: ByteArray?, spin: Boolean = true) : Ear, AutoCloseable {
    private val encoder: OrtSession; private val guesser: OrtSession; private val joiner: OrtSession; private val pieces: Pieces; private val picture = SpeechPicture(128)
    @Volatile var took = ""; private set
    init {
        // The app brings its own, faster plan for the same numbers. It points into the downloaded file, so it has to lie beside it.
        val own = File(dir, "plan.onnx"); if (plan != null && (own.length() != plan.size.toLong() || !own.readBytes().contentEquals(plan))) { val half = File(dir, "plan.part"); half.writeBytes(plan); half.renameTo(own) }
        Engines.ready(); encoder = Native.quickly { env.createSession(if (plan != null) own.path else File(dir, "encoder.int8.onnx").path, options(threads, spin)) }      // its helpers stay on the fast cores
        try { guesser = env.createSession(File(dir, "decoder.int8.onnx").path, options(1)); joiner = env.createSession(File(dir, "joiner.int8.onnx").path, options(1)); pieces = Pieces(File(dir, "tokens.txt").readLines()) } catch (e: Exception) { encoder.close(); throw e }
    }

    @Synchronized override fun hear(pcm: ShortArray, langs: Set<Lang>): Heard {
        if (pcm.size < 3200) return Heard("", 0f)
        val s = Native.quickly { read(pcm, langs) }; val p = Pieces.pauses(pcm); return Heard(s.sentences(p), s.trust, p.firstOrNull { it.from < 1 }?.long ?: 0f, p.lastOrNull { it.to > s.steps - 2 }?.long ?: 0f)
    }
    private fun read(pcm: ShortArray, langs: Set<Lang>): Pieces.Said {
        val t0 = System.nanoTime(); val n = SpeechPicture.columns(pcm.size).toLong(); val p = picture.of(pcm); val t1 = System.nanoTime()
        floats(p, 1, 128, n).use { x -> longs(longArrayOf(n), 1).use { l -> encoder.run(mapOf("audio_signal" to x, "length" to l)).use { r ->
            val o = r[0] as OnnxTensor; val wide = o.info.shape[1].toInt(); val steps = o.info.shape[2].toInt(); val all = FloatArray(wide * steps); o.floatBuffer.get(all); val real = (r[1] as OnnxTensor).longBuffer.get(0).toInt(); val t2 = System.nanoTime()
            Loop(all, wide, steps, minOf(real, steps)).use { h -> return pieces.read(h, langs).also { took = "picture ${(t1 - t0) / 1_000_000} encoder ${(t2 - t1) / 1_000_000} writing ${(System.nanoTime() - t2) / 1_000_000} ms" } }
        } } }
    }

    private inner class Loop(private val all: FloatArray, private val wide: Int, private val row: Int, override val steps: Int) : Hearer, AutoCloseable {
        private val column = FloatArray(wide); private var out: OrtSession.Result
        init { val zero = FloatArray(640); out = floats(zero, 1, 1, 640).use { a -> floats(zero, 1, 1, 640).use { b -> guess(pieces.blank, a, b) } } }
        private fun guess(piece: Int, a: OnnxTensor, b: OnnxTensor) = ints(intArrayOf(piece), 1, 1).use { t -> ints(intArrayOf(1), 1).use { l -> guesser.run(mapOf("targets" to t, "target_length" to l, "states.1" to a, "states_c_in" to b)) } }
        override fun weigh(step: Int): FloatArray {
            for (i in 0 until wide) column[i] = all[i * row + step]
            floats(column, 1, wide.toLong(), 1).use { x -> joiner.run(mapOf("encoder_outputs" to x, "decoder_outputs" to out[0] as OnnxTensor)).use { r -> val b = (r[0] as OnnxTensor).floatBuffer; return FloatArray(b.remaining()).also(b::get) } }
        }
        override fun wrote(piece: Int) { val old = out; out = guess(piece, old[2] as OnnxTensor, old[3] as OnnxTensor); old.close() }
        override fun close() = out.close()
    }
    @Synchronized override fun close() { encoder.close(); guesser.close(); joiner.close() }
}

/** The app's own plan for the hearing part, see [AllEar]. */
fun plan(app: android.content.Context): ByteArray = app.assets.open("hear/plan.onnx").use { it.readBytes() }

/** The translators, loaded when they are first needed. There are three models, but only four ways to cut text: Indian or English, going in or coming out. */
class Bridges(private val packs: Packs) : AutoCloseable {
    private class One(val mover: NativeMover, val bridge: Bridge)
    private val open = HashMap<String, One>(); private val cutters = HashMap<String, Cutter>()
    @Synchronized fun of(from: Lang, to: Lang): Bridge? {
        val name = packs.name(from, to); open[name]?.let { return it.bridge }; val dir = packs.bridge(from, to) ?: return null; Engines.ready()
        fun cutter(side: String, l: Lang) = cutters.getOrPut(side + (l == Lang.En)) { Cutter(File(dir, "model.$side").readBytes(), File(dir, "dict.$side.json").readBytes()) }
        val m = NativeMover.open(File(dir, Packs.BRIDGE).path, Engines.movers) ?: return null
        return try { Bridge(cutter("SRC", from), cutter("TGT", to), m).also { open[name] = One(m, it) } } catch (e: Exception) { m.close(); throw e }
    }
    /** Closes the translators that none of these ways needs. Whoever asks one of them later gets it opened again. */
    @Synchronized fun keep(ways: List<Pair<Lang, Lang>>) { val names = ways.map { (f, t) -> packs.name(f, t) }; open.keys.filter { it !in names }.forEach { open.remove(it)?.mover?.close() } }
    /** See [NativeMover.touch]. */
    fun touch() { val all = synchronized(this) { open.values.toList() }; for (o in all) o.mover.touch() }
    @Synchronized override fun close() { open.values.forEach { it.mover.close() }; open.clear(); cutters.clear() }
}
