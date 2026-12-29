package io.github.subhadeeproy3902.speakforme

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import io.github.subhadeeproy3902.speakforme.core.Ear
import io.github.subhadeeproy3902.speakforme.core.Letters
import io.github.subhadeeproy3902.speakforme.core.SpeechPicture
import io.github.subhadeeproy3902.speakforme.core.TinyEngine
import io.github.subhadeeproy3902.speakforme.core.TurnPicture
import io.github.subhadeeproy3902.speakforme.core.Understood
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.channels.FileChannel

private fun options(threads: Int) = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads); setInterOpNumThreads(1); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); addConfigEntry("session.intra_op.allow_spinning", "0") }
private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment().also { runCatching { it.setTelemetry(false) } } }   // no reports to Microsoft; its sender is also taken out in the manifest

/** Notices when somebody talks (Silero VAD). One call for every 512 samples, in order. */
class SpeechDetector(app: Context) {
    private val s = env.createSession(app.assets.open("vad.onnx").use { it.readBytes() }, options(1))
    private val x = FloatArray(576); private val h = FloatArray(128); private val c = FloatArray(128); private val one = longArrayOf(1, 1, 128)
    fun of(pcm: ShortArray): Float {
        x.copyInto(x, 0, 512, 576); for (i in 0 until 512) x[64 + i] = pcm[i] / 32768f
        OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 576)).use { a -> OnnxTensor.createTensor(env, FloatBuffer.wrap(h), one).use { b -> OnnxTensor.createTensor(env, FloatBuffer.wrap(c), one).use { d ->
            s.run(mapOf("input" to a, "h" to b, "c" to d)).use { r -> (r[1] as OnnxTensor).floatBuffer.get(h); (r[2] as OnnxTensor).floatBuffer.get(c); return (r[0] as OnnxTensor).floatBuffer.get(0) }
        } } }
    }
    fun reset() { x.fill(0f); h.fill(0f); c.fill(0f) }
}

/** Tells a finished sentence from a thinking pause, by the melody of the voice (Smart Turn). */
class EndDetector(app: Context) {
    private val s = env.createSession(app.assets.open("turn.onnx").use { it.readBytes() }, options(2)); private val picture = TurnPicture()
    @Synchronized fun of(pcm: ShortArray): Float = OnnxTensor.createTensor(env, FloatBuffer.wrap(picture.of(pcm)), longArrayOf(1, 80, 800)).use { x -> s.run(mapOf("input_features" to x)).use { (it[0] as OnnxTensor).floatBuffer.get(0) } }
}

/** Turns speech in one language into text without the internet (IndicConformer, Parakeet). */
class PhoneEar(model: File, letters: List<String>) : Ear, AutoCloseable {
    private val s = env.createSession(model.path, options(4)); private val picture = SpeechPicture(); private val read = Letters(letters)
    private val sound = s.inputNames.first { "len" !in it }; private val length = s.inputNames.first { "len" in it }
    @Synchronized override fun hear(pcm: ShortArray): Understood {
        if (pcm.size < 3200) return Understood("", 0f)
        val n = SpeechPicture.columns(pcm.size).toLong()
        OnnxTensor.createTensor(env, FloatBuffer.wrap(picture.of(pcm)), longArrayOf(1, 80, n)).use { x -> OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(n)), longArrayOf(1)).use { l ->
            s.run(mapOf(sound to x, length to l)).use { r -> val o = r[0] as OnnxTensor; val shape = o.info.shape; val b = o.floatBuffer; val f = FloatArray(b.remaining()); b.get(f); return read.read(f, shape[1].toInt(), shape[2].toInt()) }
        } }
    }
    @Synchronized override fun close() = s.close()
}

object Engines {
    init { System.loadLibrary("tiny") }
    /** Maps a file that lies uncompressed inside the app. */
    private fun asset(app: Context, name: String): ByteBuffer = app.assets.openFd(name).use { d -> FileInputStream(d.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, d.startOffset, d.length) }
    private fun file(f: File): ByteBuffer = FileInputStream(f).use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, f.length()) }
    fun inside(app: Context, pair: String) = TinyEngine.open(asset(app, "text/$pair.bin"), asset(app, "text/$pair.spm"))
    fun from(model: File, vocab: File) = TinyEngine.open(file(model), file(vocab))
}
