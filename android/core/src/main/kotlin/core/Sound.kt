package io.github.subhadeeproy3902.speakforme.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Fourier transform for lengths made of 2s and 5s. Works on two windows of sound at a time. */
internal class Fft(private val n: Int) {
    private val c = DoubleArray(n) { cos(2 * PI * it / n) }
    private val s = DoubleArray(n) { -sin(2 * PI * it / n) }
    private val re = DoubleArray(n); private val im = DoubleArray(n)
    private val tr = DoubleArray(5); private val ti = DoubleArray(5)

    /** Energy per frequency (n/2 + 1 of them) of both windows. */
    fun power(a: DoubleArray, b: DoubleArray, outA: DoubleArray, outB: DoubleArray) {
        go(a, b, n, 1, 0, 0)
        for (k in 0..n / 2) {
            val j = (n - k) % n
            val ar = (re[k] + re[j]) / 2; val ai = (im[k] - im[j]) / 2; val br = (im[k] + im[j]) / 2; val bi = (re[j] - re[k]) / 2
            outA[k] = ar * ar + ai * ai; outB[k] = br * br + bi * bi
        }
    }
    private fun go(a: DoubleArray, b: DoubleArray, n: Int, stride: Int, from: Int, to: Int) {
        if (n == 1) { re[to] = a[from]; im[to] = b[from]; return }
        val p = if (n % 2 == 0) 2 else 5; val m = n / p
        for (r in 0 until p) go(a, b, m, stride * p, from + r * stride, to + r * m)
        for (k in 0 until m) {
            for (r in 0 until p) { val w = r * k * stride % this.n; val x = re[to + r * m + k]; val y = im[to + r * m + k]; tr[r] = x * c[w] - y * s[w]; ti[r] = x * s[w] + y * c[w] }
            if (p == 2) { re[to + k] = tr[0] + tr[1]; im[to + k] = ti[0] + ti[1]; re[to + m + k] = tr[0] - tr[1]; im[to + m + k] = ti[0] - ti[1] }
            else for (q in 0 until p) { var x = 0.0; var y = 0.0; for (r in 0 until p) { val w = q * r * (this.n / p) % this.n; x += tr[r] * c[w] - ti[r] * s[w]; y += tr[r] * s[w] + ti[r] * c[w] }; re[to + q * m + k] = x; im[to + q * m + k] = y }
        }
    }
}

/** Groups frequencies the way ears do ("mel" bands, Slaney style): what all the speech models here expect. */
internal class Mel(fft: Int, val bands: Int, rate: Int = 16_000) {
    private val from = IntArray(bands); private val weight: Array<DoubleArray>
    init {
        fun mel(f: Double) = if (f >= 1000) 15 + ln(f / 1000) * 27 / ln(6.4) else 3 * f / 200
        fun hz(m: Double) = if (m >= 15) 1000 * exp(ln(6.4) / 27 * (m - 15)) else 200 * m / 3
        val top = mel(rate / 2.0); val f = DoubleArray(bands + 2) { hz(top * it / (bands + 1)) }; val bins = fft / 2 + 1
        weight = Array(bands) { b ->
            val w = DoubleArray(bins) { val x = it * rate / 2.0 / (bins - 1); max(0.0, min((x - f[b]) / (f[b + 1] - f[b]), (f[b + 2] - x) / (f[b + 2] - f[b + 1]))) * 2 / (f[b + 2] - f[b]) }
            val a = w.indexOfFirst { it > 0 }.coerceAtLeast(0); val z = w.indexOfLast { it > 0 }.coerceAtLeast(a); from[b] = a; w.copyOfRange(a, z + 1)
        }
    }
    fun of(power: DoubleArray, band: Int): Double { var s = 0.0; val w = weight[band]; val f = from[band]; for (i in w.indices) s += w[i] * power[f + i]; return s }
}

/** Turns the last 8 seconds of sound into the picture that Smart Turn looks at. Same numbers as Pipecat's `_whisper_features.py`. */
class TurnPicture {
    private val fft = Fft(400); private val mel = Mel(400, 80); private val hann = DoubleArray(400) { .5 - .5 * cos(2 * PI * it / 400) }
    fun of(pcm: ShortArray): FloatArray {
        val n = 128_000; val x = DoubleArray(n); val used = min(pcm.size, n); val pad = n - used
        for (i in 0 until used) x[pad + i] = pcm[pcm.size - used + i] / 32768.0
        val mean = x.sum() / n; var v = 0.0; for (a in x) v += (a - mean) * (a - mean); val sd = sqrt(v / n + 1e-7)
        for (i in x.indices) x[i] = (x[i] - mean) / sd
        val frames = 800; val out = DoubleArray(80 * frames); var top = -99.0
        val a = DoubleArray(400); val b = DoubleArray(400); val pa = DoubleArray(201); val pb = DoubleArray(201)
        fun cut(t: Int, w: DoubleArray) { for (i in 0 until 400) { var j = t * 160 - 200 + i; if (j < 0) j = -j; if (j >= n) j = 2 * (n - 1) - j; w[i] = x[j] * hann[i] } }
        fun put(t: Int, p: DoubleArray) { for (m in 0 until 80) { val l = log10(max(1e-10, mel.of(p, m))); out[m * frames + t] = l; if (l > top) top = l } }
        val still = max(0, (pad - 200) / 160)                  // windows that hold only the padding are all alike
        if (still > 0) { cut(0, a); fft.power(a, a, pa, pb); put(0, pa); for (t in 1 until still) for (m in 0 until 80) out[m * frames + t] = out[m * frames] }
        var t = still; while (t < frames) { cut(t, a); if (t + 1 < frames) cut(t + 1, b); fft.power(a, b, pa, pb); put(t, pa); if (t + 1 < frames) put(t + 1, pb); t += 2 }
        return FloatArray(out.size) { ((max(out[it], top - 8) + 4) / 4).toFloat() }
    }
}

/** Turns a sentence into the picture the speech recognisers read (NVIDIA NeMo's recipe, one column every 10 ms). */
class SpeechPicture(val bands: Int = 80) {
    private val fft = Fft(512); private val mel = Mel(512, bands); private val hann = DoubleArray(512) { val i = it - 56; if (i in 0 until 400) .5 - .5 * cos(2 * PI * i / 399) else 0.0 }
    /** Bands one after the other, each with `columns(pcm.size)` numbers. */
    fun of(pcm: ShortArray): FloatArray {
        val n = pcm.size; val x = DoubleArray(n) { (pcm[it] - if (it > 0) .97 * pcm[it - 1] else 0.0) / 32768.0 }
        val frames = columns(n); val out = FloatArray(bands * frames)
        val a = DoubleArray(512); val b = DoubleArray(512); val pa = DoubleArray(257); val pb = DoubleArray(257); val guard = 1.0 / (1 shl 24)
        fun cut(t: Int, w: DoubleArray) { for (i in 0 until 512) { val j = t * 160 - 256 + i; w[i] = if (j in 0 until n) x[j] * hann[i] else 0.0 } }
        var t = 0; while (t < frames) { cut(t, a); if (t + 1 < frames) cut(t + 1, b); fft.power(a, b, pa, pb); for (m in 0 until bands) { out[m * frames + t] = ln(mel.of(pa, m) + guard).toFloat(); if (t + 1 < frames) out[m * frames + t + 1] = ln(mel.of(pb, m) + guard).toFloat() }; t += 2 }
        for (m in 0 until bands) { var s = 0.0; for (i in 0 until frames) s += out[m * frames + i]; val mean = s / frames; var v = 0.0; for (i in 0 until frames) v += (out[m * frames + i] - mean).let { it * it }; val sd = sqrt(v / max(1, frames - 1)) + 1e-5; for (i in 0 until frames) out[m * frames + i] = ((out[m * frames + i] - mean) / sd).toFloat() }
        return out
    }
    companion object { fun columns(samples: Int) = max(1, samples / 160) }
}

/** Changes the speed of sound data, for example 24000 to 16000 samples a second. */
fun resample(pcm: ShortArray, from: Int, to: Int): ShortArray {
    if (from == to || pcm.isEmpty()) return pcm
    val out = ShortArray((pcm.size.toLong() * to / from).toInt()); val step = from.toDouble() / to; val wide = max(1.0, step)
    for (i in out.indices) { val at = i * step; var s = 0.0; var w = 0.0; var j = (at - wide).toInt().coerceAtLeast(0); while (j <= min(pcm.size - 1.0, at + wide)) { val k = 1 - kotlin.math.abs(j - at) / wide; if (k > 0) { s += pcm[j] * k; w += k }; j++ }; out[i] = if (w > 0) (s / w).toInt().toShort() else 0 }
    return out
}

/** How high somebody speaks, in Hz. Men are mostly below 155, women above 165. 0 when there is no voice in the sound. */
fun pitch(sound: Sound): Int {
    val rate = 8000; val x = resample(sound.pcm, sound.rate, rate); val n = rate * 4 / 100; val all = ArrayList<Pair<Double, Int>>()      // loudness and pitch of every 20 ms
    for (at in 0..x.size - n - rate / 70 step n / 2) {
        var e = 0.0; for (i in 0 until n) e += x[at + i] * x[at + i].toDouble()
        val like = DoubleArray(rate / 70 + 1)
        for (lag in rate / 380..rate / 70) { var s = 0.0; var f = 0.0; for (i in 0 until n) { val b = x[at + i + lag].toDouble(); s += x[at + i] * b; f += b * b }; like[lag] = if (e > 0 && f > 0) s / sqrt(e * f) else 0.0 }
        val tops = (rate / 380 + 1 until rate / 70).filter { like[it] >= like[it - 1] && like[it] > like[it + 1] }; val best = tops.maxOfOrNull { like[it] } ?: continue
        if (best > .6) all += sqrt(e / n) to rate / tops.first { like[it] > best * .87 }        // the first good match: later ones are an octave too low
    }
    val loud = (all.maxOfOrNull { it.first } ?: return 0) * .25
    return all.filter { it.first > loud }.map { it.second }.sorted().let { if (it.size < 5) 0 else it[it.size / 2] }
}

/** The same words without the silence around them. */
fun Sound.tight() = Sound(Tight(rate).of(pcm), rate)

/**
 * Some voices have seconds of silence before, between and after the words. Played as it comes, the answer
 * starts late and the app stays deaf long after the last word. This lets the words through and keeps only short pauses.
 */
class Tight(rate: Int) {
    private val step = rate / 100                        // 10 ms
    private val held = ArrayDeque<ShortArray>()          // silence that is only played if more words follow
    private var still = 0; private var begun = false
    fun of(pcm: ShortArray): ShortArray {
        val out = ArrayList<ShortArray>(); var n = 0
        fun put(a: ShortArray) { out += a; n += a.size }
        for (i in pcm.indices step step) {
            val a = pcm.copyOfRange(i, minOf(pcm.size, i + step))
            if (!silent(a)) { while (held.isNotEmpty()) put(held.removeFirst()); put(a); still = 0; begun = true }
            else if (begun && ++still <= 6) put(a)                                                       // the voice fades out
            else { held += a; while (held.size > if (begun) 24 else 4) held.removeFirst() }              // at most 0.3 s between words, 0.04 s before the first
        }
        val all = ShortArray(n); var at = 0; for (a in out) { a.copyInto(all, at); at += a.size }
        return all
    }
    companion object {
        /** Quieter than any sound of speech. */
        fun silent(pcm: ShortArray): Boolean { for (v in pcm) if (v > 150 || v < -150) return false; return true }
    }
}

/**
 * Turns the microphone up for people who stand a step or two away or speak softly. Quiet speech is taken for background and left out.
 * Loud speech stays as it is, and in a noisy place nothing is turned up, because the noise would come along.
 */
class Near {
    private var level = 38.0; private var gain = 1f
    private var calm = 99.0; private var calmBefore = 99.0; private var n = 0          // the quietest moment of the last seconds: the room itself, because everybody stops between words
    /** 32 ms of sound, and the same again, louder where it helps. */
    fun of(f: ShortArray): ShortArray {
        var sum = 0.0; var top = 1; for (v in f) { sum += v * v.toDouble(); top = max(top, kotlin.math.abs(v.toInt())) }
        val db = 10 * log10(sum / f.size + 1)
        calm = min(calm, db); if (++n % 80 == 0) { calmBefore = calm; calm = db }; val floor = min(calm, calmBefore)
        if (db > floor + 12) level += (db - level) * if (db > level) .5 else .03
        val up = min(most, min(talk - level, quiet - floor)).coerceAtLeast(0.0)
        val limit = 26_000f / top; val to = min(10.0.pow(up / 20).toFloat(), limit); var g = min(gain, limit); val step = (to - g) / f.size; gain = to
        return ShortArray(f.size) { g += step; (f[it] * g).toInt().toShort() }
    }
    companion object { /** How loud speech should be, in dB. */ @Volatile var talk = 58.0; /** The hum of the room may become this loud, not more. */ @Volatile var quiet = 36.0; @Volatile var most = 30.0 }
}

/**
 * Tells the voice in front of the phone from all the others. In a bus, a market or a hostel canteen somebody is always talking, and the speech detector is right about that:
 * the app waited for a silence that never came, and never answered (8 people talking, 20 dB quieter than the speaker, 29 December 2026).
 * Two rules: what is hardly louder than the place itself is not the speaker, and what is much quieter than the speaker was a moment ago is somebody else.
 */
class Front {
    private val last = DoubleArray(3); private var n = 0; private var place = 60.0; private var top = 0.0; private var now = 0.0
    private var peak = 0.0
    fun begin() { top = now; peak = now }
    /** The people around are nearly as loud as the speaker. Half of the letters are then wrong, and no filter helps (measured with four), only holding the phone closer.
     *  In a quiet room the speaker is 40 dB above the place, in a canteen 22 to 28, in a market where only the speaker next to you can be understood 9 to 19. */
    val drowned get() = peak - place < CLOSE
    /** What sounds right now stands out clearly from the place. */
    val clear get() = now - place >= CLEAR
    /** 32 ms of sound, how sure the detector is that it is speech, and whether somebody is in the middle of a sentence. */
    fun of(f: ShortArray, sure: Float, talking: Boolean): Boolean {
        var sum = 0.0; for (v in f) sum += v * v.toDouble(); last[n % 3] = 10 * log10(sum / max(1, f.size) + 1); n++
        now = last.take(min(n, 3)).average(); place = min(now, place + .08)                  // everybody stops between words, and then the place itself can be heard. It rises by 2.5 dB a second
        // In a crowd only what is nearly as loud as the speaker is the speaker. In a quiet place soft words count too: some microphones make the first word loud and the next ones
        // 20 dB softer. They were taken for silence then, and the sentence was cut in the middle (Redmi, 31 December 2026).
        val yes = now >= place + ABOVE && (!talking || now >= top - ((top - place) / 2).coerceIn(BELOW, SOFT))
        top -= .064; if (sure > .5f) top = max(top, now); if (yes && talking) peak = max(peak, now)
        return yes
    }
    companion object { const val ABOVE = 7.0; const val BELOW = 14.0; const val SOFT = 22.0; const val CLEAR = 12.0; const val CLOSE = 20.0 }
}

/** The sound in a WAV file with 16 bits and one channel. Android's voices do not always write down how long it is, then it goes to the end of the file. */
fun wav(b: ByteArray): Sound {
    fun int(i: Int) = (b[i].toInt() and 255) or (b[i + 1].toInt() and 255 shl 8) or (b[i + 2].toInt() and 255 shl 16) or (b[i + 3].toInt() shl 24)
    var from = 0; var to = b.size; var rate = 24_000
    if (b.size > 44 && b.decodeToString(0, 4) == "RIFF") { var i = 12; while (i + 8 <= b.size) { val id = b.decodeToString(i, i + 4); val n = int(i + 4); if (id == "fmt ") rate = int(i + 12); if (id == "data") { from = i + 8; to = if (n <= 0) b.size else minOf(b.size, from + n); break }; i += 8 + n + (n and 1) } }
    return Sound(ShortArray((to - from) / 2) { ((b[from + 2 * it].toInt() and 255) or (b[from + 2 * it + 1].toInt() shl 8)).toShort() }, rate)
}
