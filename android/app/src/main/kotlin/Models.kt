package io.github.subhadeeproy3902.speakforme

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import io.github.subhadeeproy3902.speakforme.core.TinyEngine
import io.github.subhadeeproy3902.speakforme.core.TurnPicture
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.channels.FileChannel

internal fun options(threads: Int, spin: Boolean = false) = OrtSession.SessionOptions().apply { setIntraOpNumThreads(threads); setInterOpNumThreads(1); setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT); addConfigEntry("session.intra_op.allow_spinning", if (spin) "1" else "0"); if (spin) addConfigEntry("session.force_spinning_stop", "1") }
internal val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment().also { runCatching { it.setTelemetry(false) } } }   // no reports to Microsoft; its sender is also taken out in the manifest

/**
 * Notices when somebody talks (Silero VAD). One call for every 512 samples, in order.
 * It remembers what it heard, and silence confuses that memory: many microphones give nothing but zeros between two sentences, and after a few seconds of them it
 * no longer noticed people who began to talk. So it starts afresh after every half second without a voice. On two recordings from a Redmi it then noticed 93 and 90 percent of
 * the speech instead of 83 and 52, and still took no noise for speech (31 December 2026).
 */
class SpeechDetector(model: ByteArray) {
    constructor(app: Context) : this(app.assets.open("vad.onnx").use { it.readBytes() })
    private val s = env.createSession(model, options(1))
    private val x = FloatArray(576); private val h = FloatArray(128); private val c = FloatArray(128); private val one = longArrayOf(1, 1, 128); private var still = 0
    fun of(pcm: ShortArray): Float {
        if (still >= 16) { still = 0; h.fill(0f); c.fill(0f) }
        return look(pcm).also { still = if (it < .3f) still + 1 else 0 }
    }
    private fun look(pcm: ShortArray): Float {
        x.copyInto(x, 0, 512, 576); for (i in 0 until 512) x[64 + i] = pcm[i] / 32768f
        OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 576)).use { a -> OnnxTensor.createTensor(env, FloatBuffer.wrap(h), one).use { b -> OnnxTensor.createTensor(env, FloatBuffer.wrap(c), one).use { d ->
            s.run(mapOf("input" to a, "h" to b, "c" to d)).use { r -> (r[1] as OnnxTensor).floatBuffer.get(h); (r[2] as OnnxTensor).floatBuffer.get(c); return (r[0] as OnnxTensor).floatBuffer.get(0) }
        } } }
    }
    fun reset() { still = 0; x.fill(0f); h.fill(0f); c.fill(0f) }
}

/** Tells a finished sentence from a thinking pause, by the melody of the voice (Smart Turn). */
class EndDetector(model: ByteArray) {
    constructor(app: Context) : this(app.assets.open("turn.onnx").use { it.readBytes() })
    private val s = env.createSession(model, options(2)); private val picture = TurnPicture()
    @Synchronized fun of(pcm: ShortArray): Float = OnnxTensor.createTensor(env, FloatBuffer.wrap(picture.of(pcm)), longArrayOf(1, 80, 800)).use { x -> s.run(mapOf("input_features" to x)).use { (it[0] as OnnxTensor).floatBuffer.get(0) } }
}

object Engines {
    init { System.loadLibrary("tiny") }
    /**
     * Threads for listening and for translating. Never all of the fast cores: the loudspeaker and the screen need one too, and a sound that comes 4 ms late is a crackle.
     * Measured on a Redmi with four fast cores: 3 are as fast as 4 for listening (438 and 437 ms), and 2 for translating (655 and 662 ms).
     */
    @Volatile var ears = 3; @Volatile var movers = 2
    /** Loads the library when nobody has done it yet. */
    fun ready() = Unit
    /** Maps a file that lies uncompressed inside the app. */
    private fun asset(app: Context, name: String): ByteBuffer = app.assets.openFd(name).use { d -> FileInputStream(d.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, d.startOffset, d.length) }
    fun inside(app: Context, pair: String) = TinyEngine.open(asset(app, "text/$pair.bin"), asset(app, "text/$pair.spm"))
}
