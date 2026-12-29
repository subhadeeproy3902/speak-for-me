package io.github.subhadeeproy3902.speakforme.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Mends words that got stuck.
 *
 * When Google's voice is not ready in time, Google's own servers fill the hole: they repeat the last few thousandths of a second over and over, quieter each time,
 * and then go on with the rest of the word. "ghor" becomes "gho-o-o...or". It is already in the sound that arrives, about once in every two to five seconds of voice
 * (222 s of recorded voice, 29 December 2026), up to 0.4 s long.
 *
 * No person ever repeats the same few thousandths of a second exactly, so it can be recognised for certain. The repeats are cut out,
 * and what comes after them is joined on to what was before, in step with the voice.
 *
 * It gives everything back as soon as it knows that it is not stuck: 20 ms later than it came.
 */
internal class Mender(private val rate: Int) {
    private val w = rate / 50; private val h = rate / 200                       // looks at 20 ms, every 5 ms
    private val near = rate / 410; private val far = rate / 66                  // how long one swing of a voice is: from a child's to a deep man's
    private val least = rate * 55 / 1000; private val most = rate * 450 / 1000; private val pause = rate * 150 / 1000; private val seam = rate * 45 / 1000
    private var x = FloatArray(rate); private var len = 0                       // what has arrived, with enough of the past
    private var out = 0                                                         // up to here it was handed out or thrown away
    private var at = far + 2                                                    // looks here next
    private var sharp = -1; private var loose = -1; private var swing = 0       // since here it only repeats itself: exactly, or nearly
    private var begin = 0; private var end = -1                                 // it was stuck from here to there, and now it waits for what comes next
    private val from get() = min(if (sharp >= 0) sharp else Int.MAX_VALUE, if (loose >= 0) loose else Int.MAX_VALUE)
    private var ready = ShortArray(rate); private var n = 0
    /** How many samples were cut out so far. */ var cut = 0; private set
    /** How often it mended something. */ var mended = 0; private set

    fun add(pcm: ShortArray): ShortArray {
        trim(); if (len + pcm.size > x.size) x = x.copyOf(max(x.size * 2, len + pcm.size)); for (v in pcm) x[len++] = v.toFloat()
        look(false); return give()
    }
    /** Nothing more is coming, or not in time: gives back what it held. */
    fun rest(): ShortArray { look(true); hand(len); sharp = -1; loose = -1; end = -1; at = max(at, len); return give() }

    private fun look(last: Boolean) {
        while (true) {
            if (end >= 0) {                                                     // it was stuck. Where does the voice go on?
                var c = end; while (c + h <= len && c - end < most && loud(c) < 250) c += h
                val on = c + h <= len && c - end < most
                if (on && c - end < pause) { if (c + seam > len && !last) return; if (c + seam <= len) join(c) else fade(); continue }
                if (on || c - end >= most || last) { fade(); continue }
                return
            }
            if (at + w > len) { if (last && close(at - h + w)) continue; if (last) { sharp = -1; loose = -1 }; hand(min(from, min(at, len))); return }
            val same = repeats(at); val on = same && gain < 1.02f; val b = at - h + w
            if (sharp >= 0 && !(on && miss < .012f && abs(lag - swing) <= 2) || loose >= 0 && !(on && miss < .018f && abs(lag - swing) <= 2)) { if (close(b)) continue; sharp = -1; loose = -1 }
            // It repeats itself and does not get quieter: a beep or a steady vowel. It is not held back any longer.
            if (sharp >= 0 && at - sharp >= least && power(at) >= power(sharp) * .95f) sharp = -1
            if (loose >= 0 && at - loose >= least * 2 && power(at) >= power(loose) * .6f) loose = -1
            if (on && miss < .014f && loose < 0) { loose = at; swing = lag }
            if (on && miss < .004f && sharp < 0) sharp = at
            at += h
        }
    }
    /**
     * Three ways to be certain: an exact copy for 55 ms that gets quieter, or nearly exact for twice as long while it dies away, or for 80 ms while it dies away very quickly.
     * A beep repeats itself too, but it does not fade.
     */
    private fun close(b: Int): Boolean {
        val left = if (loose >= 0) power(b - w) / power(loose) else 1f
        val a = when { sharp >= 0 && b - sharp >= least && power(b - w) < power(sharp) * .95f -> sharp; loose >= 0 && (b - loose >= least * 2 && left < .25f || b - loose >= least * 3 / 2 && left < .15f) -> loose; else -> return false }
        begin = a; end = b; sharp = -1; loose = -1; return true
    }
    private fun power(i: Int): Float { var e = 1f; for (k in i until i + w) e += x[k] * x[k]; return e }
    private val rough = FloatArray(far + 3); private var miss = 1f; private var lag = 0; private var gain = 0f
    /** Is this the same as one swing before, only quieter? The swing need not be a whole number of samples, so the best mix of three neighbours counts. */
    private fun repeats(i: Int): Boolean {
        var e = 0f; for (k in i until i + w) e += x[k] * x[k]; if (e < w * 625f || i < far + 1) return false
        // Quickly first: every second swing length on every third sample, and then exactly around the best ones.
        var best = -1f
        fun match(t: Int, step: Int): Float { var c = 0f; var p = 1f; var q = 1f; var k = i; while (k < i + w) { val o = x[k - t]; c += o * x[k]; p += o * o; q += x[k] * x[k]; k += step }; return c / sqrt(p * q) }
        var t = near; while (t <= far) { val m = match(t, 3); rough[t] = m; best = max(best, m); t += 2 }
        if (best < .9f) return false
        // Google repeats one, two, three or four swings of the voice, and each of them fits nearly as well as the others. So every good one is tried exactly, and the best counts.
        miss = 1f; t = near
        while (t <= far) {
            val m = rough[t]; if (m > best - .04f && (t - 2 < near || rough[t - 2] <= m) && (t + 2 > far || rough[t + 2] < m)) {
                var t0 = t; var top = -1f; for (d in max(near, t - 2)..min(far, t + 2)) { val q = match(d, 1); if (q > top) { top = q; t0 = d } }
                val q = exact(i, t0, e); val stay = (sharp >= 0 || loose >= 0) && abs(t0 - swing) <= 2
                if (q < miss * (if (stay) 1.5f else .8f) || stay && q < .012f) { miss = q; lag = t0; if (stay && q < .012f) break }
            }
            t += 2
        }
        var p = 1f; for (k in i until i + w) p += x[k - lag] * x[k - lag]; gain = sqrt(e / p); return miss < 1f
    }
    /** How much of it is left when the best mix of the swing before is taken away. */
    private fun exact(i: Int, t0: Int, e: Float): Float {
        val a = Array(3) { DoubleArray(4) }
        for (k in i until i + w) for (r in 0..2) { val u = x[k - t0 - 1 + r].toDouble(); for (s in r..2) a[r][s] += u * x[k - t0 - 1 + s]; a[r][3] += u * x[k] }
        val soft = e / 3000.0; for (r in 0..2) { a[r][r] += soft; for (s in 0 until r) a[r][s] = a[s][r] }
        for (r in 0..2) { val d = a[r][r]; for (s in r..3) a[r][s] /= d; for (o in 0..2) if (o != r) { val f = a[o][r]; for (s in r..3) a[o][s] -= f * a[r][s] } }
        var wrong = 0.0; for (k in i until i + w) { val y = x[k] - a[0][3] * x[k - t0 - 1] - a[1][3] * x[k - t0] - a[2][3] * x[k - t0 + 1]; wrong += y * y }
        return (wrong / e).toFloat()
    }
    private fun loud(i: Int): Float { var m = 0f; for (k in i until min(len, i + h)) m = max(m, abs(x[k])); return m }

    /**
     * Goes on with the voice as it was, for as long as it takes to slide over into what comes at `c`, in step with it.
     *
     * What goes on is the stuck sound itself, brought back to the loudness it had. It used to be one swing, cut out and repeated: each time it began again there was
     * a small jump, eight to fifteen of them in a row, and that scratched, 10 to 35 dB louder than the voice around it. Google is late most often at the beginning, so that is where it was heard.
     */
    private fun join(c: Int) {
        val a = max(begin, out); hand(a); val t = swing; val n = min(end - a, t + seam); val y = FloatArray(n)
        fun size(i: Int): Float { var e = 1f; for (k in i until i + t) e += x[k] * x[k]; return sqrt(e / t) }
        val was = size(a - t); var g = 1f; var next = 0f; for (k in 0 until n) { if (k % t == 0) { if (k > 0) g = next; next = if (a + k + t <= end) min(was / size(a + k), 6f) else g }; y[k] = x[a + k] * (g + (next - g) * (k % t) / t) }
        // In step: where the two are most alike.
        val over = min(seam, n - n / 3); var best = -2f; var s = 0
        for (d in 0 until min(t, n - over + 1)) { var m = 0f; var p = 1f; var q = 1f; for (k in over / 4 until over) { val u = y[d + k]; val v = x[c + k]; m += u * v; p += u * u; q += v * v }; val r = m / sqrt(p * q); if (r > best) { best = r; s = d } }
        for (k in 0 until s) put(y[k])
        val like = best.coerceIn(0f, 1f)                                        // two sounds that are not quite alike get quieter where they meet. This much is added again
        for (k in 0 until over) { val w = (.5 - .5 * cos(PI * k / over)).toFloat(); put((y[s + k] * (1 - w) + x[c + k] * w) / sqrt((1 - w) * (1 - w) + w * w + 2 * w * (1 - w) * like)) }
        cut += c - a - s; mended++; out = c + over; at = out; end = -1
    }
    /** After it comes a pause: lets the sound die away quickly instead of humming on. */
    private fun fade() {
        val a = max(begin, out); hand(a); val m = min(rate * 70 / 1000, max(0, end - a)); for (k in 0 until m) put((x[a + k] * cos(PI / 2 * k / m)).toFloat())
        val b = max(a + m, end); cut += b - a - m; mended++; out = b; at = max(b, far + 2); end = -1
    }
    private fun hand(to: Int) { while (out < to) put(x[out++]) }
    private fun put(v: Float) { if (n == ready.size) ready = ready.copyOf(n * 2); ready[n++] = v.toInt().coerceIn(-32768, 32767).toShort() }
    private fun give() = ready.copyOf(n).also { n = 0 }
    /** Forgets what is long gone. */
    private fun trim() {
        val old = min(out, min(from, at)) - far * 2 - w; if (old < rate) return
        x.copyInto(x, 0, old, len); len -= old; out -= old; at -= old; if (sharp >= 0) sharp -= old; if (loose >= 0) loose -= old; begin -= old; if (end >= 0) end -= old
    }
}
