package io.github.subhadeeproy3902.speakforme

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.edit
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Mouth
import io.github.subhadeeproy3902.speakforme.core.Player
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.Track
import io.github.subhadeeproy3902.speakforme.core.pitch
import io.github.subhadeeproy3902.speakforme.core.tight
import io.github.subhadeeproy3902.speakforme.core.wav
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val earbuds = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
fun AudioManager.buds(): AudioDeviceInfo? = getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in earbuds }

/** The phone's own microphone, 32 ms at a time. */
class Mic(private val audio: AudioManager, private val blocked: (Boolean) -> Unit, private val frame: (ShortArray) -> Unit) {
    @Volatile private var run: Thread? = null
    val on get() = run != null
    companion object {
        /**
         * The setting for speech recognition gives the sound as it is. It is quiet, but [Near] turns it up. The one for phone calls is loud, and seemed better at first (29 December 2026,
         * when there was no [Near]). But its noise filter cuts soft words out and leaves zeros behind. Six sentences out of a loudspeaker on a Redmi, 31 December 2026:
         * as it is, all six were heard and answered after 0.8 to 1.05 s. For phone calls: five, most of them with words missing, answered after 0.8 to 4 s.
         */
        @Volatile var source = MediaRecorder.AudioSource.VOICE_RECOGNITION
    }
    @SuppressLint("MissingPermission") fun open() {
        if (run != null) return
        lateinit var me: Thread
        me = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            while (run === me) {
                var r: AudioRecord? = null; var watch: AudioManager.AudioRecordingCallback? = null
                try {
                    val size = maxOf(AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 16_384)
                    r = AudioRecord(source, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                    audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }?.let { r.preferredDevice = it }   // earbud microphones would only hear you
                    watch = object : AudioManager.AudioRecordingCallback() { override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) { configs.firstOrNull { it.clientAudioSessionId == r.audioSessionId }?.let { blocked(it.isClientSilenced) } } }
                    r.registerAudioRecordingCallback({ it.run() }, watch); r.startRecording()
                    if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { blocked(true); Thread.sleep(1500); continue }
                    blocked(false)
                    while (run === me) { val b = ShortArray(512); var n = 0; while (n < 512) { val k = r.read(b, n, 512 - n); if (k <= 0) break; n += k }; if (n < 512) break; frame(b) }
                    if (run === me) Thread.sleep(200)                 // the microphone went away: try again
                } catch (_: InterruptedException) { } catch (e: Exception) { blocked(true); runCatching { Thread.sleep(1500) } }
                finally { watch?.let { w -> runCatching { r?.unregisterAudioRecordingCallback(w) } }; runCatching { r?.stop() }; r?.release() }
            }
        }, "mic")
        run = me; me.start()
    }
    fun close() { run?.let { run = null; it.interrupt(); if (it !== Thread.currentThread()) it.join(400) } }
}

/**
 * A voice that tells you something, like the one that says "turn left". It obeys the normal volume slider.
 *
 * It was an "assistant" for a day, and that was the crackling: a Xiaomi with HyperOS 3 has a slider of its own for assistants. It stood at 15 of 15, whatever the volume keys said,
 * and at full power the small loudspeaker broke up in the first quarter of a second of a loud sentence (2 of 2 recordings; at 8 of 15 none of 4; 29 December 2026).
 * "Media" is not it either: there the phone's own microphone heard a burst of noise at the beginning and the end, 4 times out of 4.
 */
internal fun speech(): AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

/** One way for sound to leave the phone. */
private class Out(private val rate: Int, to: AudioDeviceInfo?) : Track {
    private val began = System.nanoTime()
    private val t: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(way ?: speech()).apply { if (mode != 0) setPerformanceMode(mode) }
        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), rate * 2 * 4 / 10)).build()
    init {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        if (to != null) t.preferredDevice = to                                            // makes Android build the player a second time, so only when it is needed
        if (Build.VERSION.SDK_INT >= 31) t.startThresholdInFrames = rate * 60 / 1000      // begin after 60 ms of sound instead of a full buffer
        t.play(); opening = (System.nanoTime() - began) / 1_000_000
    }
    override fun write(pcm: ShortArray, from: Int, n: Int) = t.write(pcm, from, n).also { spy?.invoke(pcm, rate, t.underrunCount) }
    override fun heard() = t.playbackHeadPosition.toLong() and 0xffffffffL
    override val ahead get() = t.bufferSizeInFrames
    /** A Redmi Note 17 Pro needs 215 ms to open the loudspeaker. The first word comes after that. */
    override val wait get() = 260L
    /** The calm way holds more than the player can see. */
    override val late get() = if (t.audioAttributes.usage == AudioAttributes.USAGE_ASSISTANT) 60L else 140L
    override fun close() { runCatching { t.pause(); t.flush() }; t.release() }
}

/** Android's quick way to the loudspeaker, and another kind of sound. Only the test build tries them. */
@Volatile internal var mode = AudioTrack.PERFORMANCE_MODE_NONE
@Volatile internal var way: AudioAttributes? = null
/** How long Android took to hand out the loudspeaker the last time, in milliseconds. */
@Volatile internal var opening = 0L

/** The phone's loudspeaker as the app uses it. */
internal fun loudspeaker(rate: Int): Track = Out(rate, null)
/** Gets everything that is played, and how often the loudspeaker ran dry. Only the test build uses it. */
@Volatile internal var spy: ((ShortArray, Int, Int) -> Unit)? = null

/** The loudspeaker for the people around you, and your earbuds for you alone. */
private val inside = setOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_REMOTE_SUBMIX)
class Speaker(private val audio: AudioManager, started: (Long) -> Unit, ended: (Long) -> Unit, level: (Float) -> Unit) : Mouth {
    /** The phone's own loudspeaker has to be named only when something else is connected that would get the sound. */
    private fun own(): AudioDeviceInfo? { val all = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS); return if (all.all { it.type in inside }) null else all.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER } }
    private val loud = Player("speaker", { Out(it, own()) }, started, ended, level, louder = 1.8f)
    private val quiet = Player("earbuds", { rate -> audio.buds()?.let { Out(rate, it) } }, gap = 1500)
    override fun say(turn: Long, pcm: ShortArray, rate: Int) = loud.say(turn, pcm, rate)
    override fun finish(turn: Long) = loud.finish(turn)
    override fun expect() = loud.expect(24_000)
    override fun stop() { loud.stop(); quiet.stop() }
    @Volatile override var ear = false
    override fun whisper(pcm: ShortArray, rate: Int) = quiet.say(0, pcm, rate)
}

/** The voices that live on the phone: free, instant and without the internet. It always takes a woman's voice when there is one. */
class PhoneVoice(private val app: Context) {
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>(); private val ready = CompletableDeferred<Boolean>(); private var n = 0
    private val done = object : LinkedHashMap<String, Sound>(16, .75f, true) { override fun removeEldestEntry(e: Map.Entry<String, Sound>) = size > 24 }
    private val tts: TextToSpeech = TextToSpeech(app, { ready.complete(it == TextToSpeech.SUCCESS) }, "com.google.android.tts".takeIf { p -> runCatching { app.packageManager.getPackageInfo(p, 0) }.isSuccess })
    init { tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
        override fun onStart(id: String?) {}
        override fun onDone(id: String?) { waiting.remove(id)?.complete(true) }
        @Deprecated("old") override fun onError(id: String?) { waiting.remove(id)?.complete(false) }
        override fun onError(id: String?, code: Int) { waiting.remove(id)?.complete(false) }
    }) }

    private val picked = ConcurrentHashMap<Lang, Voice>(); private val one = Mutex(); private val broken = HashSet<String>()
    /** Android does not say which voice is a woman's. So the app listens to each voice once and remembers how high it is. */
    private val height = app.getSharedPreferences("voices", Context.MODE_PRIVATE)
    /** The voices for this language that are really on the phone, with their pitch in Hz. */
    suspend fun all(l: Lang): List<Pair<Voice, Int>> = one.withLock {
        if (withTimeoutOrNull(4_000) { ready.await() } != true || runCatching { tts.isLanguageAvailable(Locale.forLanguageTag("${l.code}-IN")) }.getOrDefault(-2) < TextToSpeech.LANG_AVAILABLE) return@withLock emptyList()
        val here = runCatching { tts.voices }.getOrNull().orEmpty().filter { it.locale.language == l.code && !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
        here.filter { it.locale.country == "IN" }.ifEmpty { here }.map { v ->
            v to (height.getInt(v.name, 0).takeIf { it > 0 || v.name in broken } ?: (make(hello.getValue(l), v)?.let { pitch(it) } ?: 0).also { hz -> if (hz > 0) height.edit { putInt(v.name, hz) } else broken += v.name })
        }
    }
    internal val hello = mapOf(Lang.Ml to "നമസ്കാരം, സുഖമാണോ? നാളെ കാണാം.", Lang.En to "Hello, how are you today? See you tomorrow.", Lang.Hi to "नमस्ते, आप कैसे हैं? कल मिलते हैं।", Lang.Bn to "নমস্কার, আপনি কেমন আছেন? কাল দেখা হবে।")
    private suspend fun pick(l: Lang, fresh: Boolean = false): Voice? = (if (fresh) null else picked[l]) ?: all(l).let { v -> v.filter { it.second >= 165 }.maxByOrNull { it.first.quality } ?: v.maxByOrNull { it.second } }?.first?.also { picked[l] = it }
    /** Looks again: a voice may have been added. */
    suspend fun has(l: Lang) = pick(l, fresh = true).also { if (it == null) picked.remove(l) } != null

    /** When each voice was last used. */ private val used = ConcurrentHashMap<Lang, Long>()
    /**
     * Android puts a voice to sleep when it was not needed for a while, and then its next sentence takes 1.1 to 1.3 seconds instead of 0.2 (Hindi and English on a Redmi, 29 December 2026).
     * So it says something for nobody to hear while the other person is still talking. It must not come out of [done]: that wakes nobody up.
     */
    suspend fun wake(l: Lang) { if (android.os.SystemClock.elapsedRealtime() - (used[l] ?: -100_000L) < 40_000) return; pick(l)?.let { used[l] = android.os.SystemClock.elapsedRealtime(); make(hello.getValue(l), it) } }

    suspend fun speak(text: String, l: Lang): Sound? {
        val id = "${l.code}:$text"; synchronized(done) { done[id] }?.let { return it }
        return make(text, pick(l) ?: return null)?.tight()?.also { used[l] = android.os.SystemClock.elapsedRealtime(); synchronized(done) { done[id] = it } }
    }
    private suspend fun make(text: String, v: Voice): Sound? {
        val f = File(app.cacheDir, "voice-${synchronized(this) { n++ }}.wav"); val w = CompletableDeferred<Boolean>()
        try {
            synchronized(this) { waiting[f.name] = w; if (runCatching { tts.voice = v; tts.synthesizeToFile(text, Bundle(), f, f.name) }.getOrNull() != TextToSpeech.SUCCESS) return null }
            if (withTimeoutOrNull(8_000) { w.await() } != true || f.length() < 100) return null
            return wav(f.readBytes())
        } finally { waiting.remove(f.name); f.delete() }
    }
}
