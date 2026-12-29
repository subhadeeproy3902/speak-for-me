package io.github.subhadeeproy3902.speakforme.core

import java.util.concurrent.LinkedBlockingDeque
import kotlin.math.min
import kotlin.math.sqrt

/** An open loudspeaker. */
interface Track {
    /** Waits until there is room. Returns how many samples it took. */
    fun write(pcm: ShortArray, from: Int, n: Int): Int
    /** How many samples have been heard so far. */
    fun heard(): Long
    /** How many samples it can hold that are not heard yet. */
    val ahead: Int
    /** Milliseconds of silence it needs before the first loud word. */
    val wait: Long get() = 100
    /** Milliseconds between the last sample it counts and the moment nothing sounds any more. */
    val late: Long get() = 60
    fun close()
}

/**
 * Plays voices one after the other, while they are still arriving.
 *
 * Google translates while somebody is still talking, so its voice comes in bits: a few words, a pause, the next words, and every bit
 * a little early or late. Played as it comes, it breaks off in the middle of words and crackles. So this waits until it has enough in hand,
 * and if it runs dry all the same, it fades out, gathers again, and fades in.
 *
 * One voice, one loudspeaker: it is switched on once and off once. It used to be switched off and on again for every quarter of a second that
 * arrived after "that was all" or in between the pieces of another voice, eight times in one sentence, and that was the worst crackling of all.
 *
 * The app is deaf while a voice sounds, so one promise matters most here: every voice that was handed over
 * gets its `ended`, whether it finished, was stopped, broke off, or never even started.
 */
class Player(
    name: String, private val open: (rate: Int) -> Track?,
    private val started: (Long) -> Unit = {}, private val ended: (Long) -> Unit = {}, private val level: (Float) -> Unit = {},
    /** Milliseconds of nothing new after which a voice counts as finished, even if nobody said so. */ private val gap: Long = 1_500,
    /** The most a quiet voice is turned up. */ private val louder: Float = 1f,
) {
    private class Piece(val voice: Long, /** null: that was all. */ val pcm: ShortArray?, val rate: Int, val age: Int, /** When it arrived. */ val at: Long = System.nanoTime() / 1_000_000, /** Not from Google: nothing to repair. */ val whole: Boolean = false, /** No voice yet, but there will be one. */ val soon: Boolean = false)
    private val pieces = LinkedBlockingDeque<Piece>()
    /** Goes up with every stop. Older pieces are not played any more. */
    @Volatile private var age = 0

    /** `whole`: made on this phone in one piece. The repair of Google's stuck bits must keep its hands off it: it could take a long, even vowel for one. */
    fun say(voice: Long, pcm: ShortArray, rate: Int, whole: Boolean = false) { if (pcm.isNotEmpty()) pieces += Piece(voice, pcm, rate, age, whole = whole) }
    fun finish(voice: Long) { pieces += Piece(voice, null, 0, age) }
    /** A voice will come soon. The loudspeaker needs a quarter of a second to wake up, and it does that now, with silence. */
    fun expect(rate: Int) { pieces += Piece(-1, null, rate, age, soon = true) }
    /** A loudspeaker that is awake already, for the next voice. Only the player's own thread touches it. */
    private class Awake(val track: Track, val rate: Int, val at: Long) { var written = 0L }
    private var ready: Awake? = null
    private fun sleep() { ready?.let { r -> ready = null; runCatching { r.track.close() } } }
    private fun wakeUp(p: Piece) {
        if (p.age != age || pieces.isNotEmpty()) return                        // the voice is here already, it opens the loudspeaker itself
        val r = ready ?: Awake(open(p.rate) ?: return, p.rate, clock()).let { Awake(it.track, it.rate, clock() + it.track.wait) }.also { ready = it; opened++ }; val t = r.track; val until = clock() + 2_500; val quiet = ShortArray(p.rate / 50)
        while (pieces.isEmpty() && age == p.age && clock() < until) {
            if ((r.written - t.heard()).coerceIn(0, minOf(r.written, t.ahead.toLong())) < p.rate * 60 / 1000) { val n = t.write(quiet, 0, quiet.size); if (n <= 0) break; r.written += n } else Thread.sleep(5)
        }
        if (pieces.isEmpty() || age != p.age) sleep()
    }
    @Synchronized fun stop() { age++ }
    /** Milliseconds of voice to have in hand before it begins. A voice that ran dry doubles it, also for the next ones: on a bad network it is better to begin later than to break off. */
    @Volatile private var need = cushion
    /** Milliseconds to wait after the first piece of a voice, because the last voices came late by about as much. On an internet that stumbles all the time every second voice broke off without it: two clean ones, and it was forgotten. */
    @Volatile private var hold = 0L
    /** The loudspeaker broke in the middle of this voice, which has already been reported as ended. The rest of it is thrown away, up to its last piece. */
    private var broken: Piece? = null
    private fun thrown(p: Piece): Boolean { val b = broken ?: return false; if (b.voice != p.voice || b.age != p.age) return false; if (p.pcm == null) broken = null; return true }

    init { Thread({ var over = 0L; while (true) { val p = pieces.takeFirst(); if (p.soon) { runCatching { wakeUp(p) }.onFailure { sleep() }; continue }; if (p.pcm == null && pieces.isEmpty()) sleep(); if (thrown(p)) continue; if (p.age == age && p.pcm != null) { pieces.putFirst(p); play(p.voice, p.age); sleep(); over = p.voice } else if (p.pcm != null && p.voice != over) { over = p.voice; ended(p.voice) } } }, name).apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() } }

    private fun play(voice: Long, mine: Int) {
        var track: Track? = null; var rate = 0; var written = 0L; var begun = false
        var all = false; var came = clock(); var news = came; var over = 0L       // came: the last piece. news: the last piece or the last sound handed to the loudspeaker. over: when the last sample will have been heard. 0 while more may come
        val hand = Hand(louder); var mend = Mender(24_000); var flowing = false; var awake = 0L; var dry = 0; var torn = false; var first = 0L; var got = 0L; var late = 0L; var calm = true      // awake: when the loudspeaker is ready for a loud word. torn: it broke off in a word, so it was the network. Google's own pauses begin softly
        fun on() = age == mine
        fun left(t: Track) = (written - t.heard()).coerceIn(0, minOf(written, t.ahead.toLong()))
        fun put(t: Track, pcm: ShortArray, voiced: Boolean = true): Boolean {
            var i = 0; while (i < pcm.size && on()) { val n = t.write(pcm, i, pcm.size - i); if (n <= 0) return false; written += n; i += n }; if (!voiced) return true; news = clock()
            var sum = 0.0; for (v in pcm) sum += v * v.toDouble(); level(min(1f, (sqrt(sum / pcm.size) / 6000 / louder).toFloat())); return true
        }
        /** Silence in front of the voice, never more than 60 ms of it waiting. A cold loudspeaker needs a moment to wake up: the first word used to hit it at full strength, and that cracked. */
        fun warm(t: Track): Boolean { while (on() && left(t) < rate * 60 / 1000) if (!put(t, ShortArray(rate / 50), voiced = false)) return false; return true }
        /** That was all, as far as anybody knows. A little silence behind it keeps the loudspeaker calm, and if more comes after all, it simply goes on. */
        fun rest(t: Track) { over = clock() + left(t) * 1000 / rate + t.late }
        try {
            while (on()) {
                var turn = false; var others = false                                                // turn: goes on at another rate. others: somebody else is waiting to be heard
                val i = pieces.iterator()
                while (i.hasNext()) {
                    val p = i.next(); if (p.soon) { i.remove(); continue }; if (p.voice != voice || p.age != mine) { if (p.age == mine && p.pcm != null) others = true; continue }
                    if (p.pcm != null && p.rate != rate) { if (track != null || hand.size > 0) { turn = true; break }; rate = p.rate; hand.at(rate); mend = Mender(rate) }
                    i.remove(); came = clock(); news = came; all = p.pcm == null; p.pcm?.let {
                        // How much later than it was needed did it come? A pause that Google makes between two phrases begins softly and does not count.
                        if (first == 0L) first = p.at; val behind = p.at - first - (got - mend.cut * 1000L / rate); if (behind > 0) { if (calm) first += behind else late = maxOf(late, behind) }
                        got += it.size * 1000L / p.rate; if (p.whole) { mend.rest().let { r -> if (r.isNotEmpty()) hand.add(r) }; hand.add(it) } else hand.add(mend.add(it)); calm = hand.soft
                    }
                }
                val last = all || turn || (others && clock() - came > still); val t = track; val step = rate / 50      // last: nothing more comes before this has to be out
                if (last || clock() - news > gap) mend.rest().let { if (it.isNotEmpty()) hand.add(it) }
                if (over > 0) {                                                                     // everything was said
                    if (hand.size > 0) { over = 0; continue }                                       // and there is more after all
                    if (clock() < over) { if (t != null && left(t) < rate * 40 / 1000) { if (!put(t, ShortArray(step), voiced = false)) break } else Thread.sleep(5); continue }
                    if (!turn) break
                    t?.close(); track = null; written = 0; over = 0; continue
                }
                if (!flowing) {
                    if (hand.size > 0 && t == null) {
                        val r = ready; if (r != null && r.rate == rate) { ready = null; track = r.track; written = r.written; awake = r.at; continue }
                        sleep(); val new = open(rate) ?: run { broken = Piece(voice, null, 0, mine); return }; track = new; written = 0; opened++; awake = clock() + new.wait
                        if (!warm(new)) { broken = Piece(voice, null, 0, mine); return }; continue
                    }
                    if (t != null && !warm(t)) { broken = Piece(voice, null, 0, mine); return }
                    val whole = last || clock() - news > gap; val lead = if (begun) 0 else hand.lead                   // what is in front of the first word does not count as voice in hand
                    if (hand.size > 0 && t != null && clock() >= awake && (whole || lead < hand.size && (hand.size - lead >= rate * need / 1000 || clock() - came > maxOf(still, need * still / cushion))) && (last || clock() - first >= hold)) {
                        flowing = true; if (lead < hand.size) hand.skip(lead); hand.fadeIn(); if (!begun) { begun = true; started(voice) } else if (torn) { holes++; dry++; need = min(need * 2, 2_500) }
                    } else if (hand.size == 0 && (last || clock() - news > gap)) { if (t == null || !begun) break; level(0f); rest(t) } else Thread.sleep(5)
                    continue
                }
                val to = t ?: break
                if (hand.size < step + hand.reserve && left(to) < rate * 60 / 1000) mend.rest().let { if (it.isNotEmpty()) hand.add(it) }
                val out = when {
                    hand.size >= step + hand.reserve -> hand.take(step)
                    last || left(to) < rate * 60 / 1000 -> { flowing = false; torn = !last && !hand.soft; hand.fadeOut() }       // the end, or nothing new came in time
                    else -> { Thread.sleep(4); continue }
                }
                if (!put(to, out)) { broken = Piece(voice, null, 0, mine); return }
            }
        } catch (_: Exception) { broken = Piece(voice, null, 0, mine) } finally {
            runCatching { track?.close() }
            if (begun) hold = if (late > 60) (late + 200).coerceAtMost(2_500) else hold / 2
            if (begun && dry == 0) need = maxOf(cushion, need * 2 / 3)                     // the network is better again
            level(0f); ended(voice)
        }
    }
    private fun clock() = System.nanoTime() / 1_000_000

    companion object {
        /** Milliseconds of voice to have in hand before it begins, and before it goes on after running dry. */ @Volatile var cushion = 700
        /** Too little in hand and nothing new for this long: then what is there is said. Shorter, and it begins with one word and stops. */ @Volatile var still = 550
        /** The loudest that s and ch may be, out of 32767. */ @Volatile var hiss = 5_500
        /** Send the deep sounds to the small loudspeaker too. Only the test build does, to compare. */ @Volatile var deep = false
        /** How often a voice ran dry since the app was started. */ @Volatile var holes = 0
        /** How often a loudspeaker was switched on. */ @Volatile var opened = 0
    }
}

/**
 * Google's general voices say s and ch as loud as the vowels: 90 to 100 percent of full loudness, in nearly every one of 14 recorded sentences on 29 December 2026.
 * In people, and in the voices made for one language, it is 10 to 25 percent. A small loudspeaker spits and crackles then, so only the part above 4.8 kHz is turned down, and only while it is too loud.
 */
internal class Calmer(rate: Int) {
    private val n = 63; private val mid = n / 2; private val low = FloatArray(n); private val old = FloatArray(n); private var at = 0
    private var top = 0f; private var g = 1f; private val fall = Math.exp(-1.0 / (rate * .008)).toFloat(); private val quick = 1 - Math.exp(-1.0 / (rate * .00005)).toFloat(); private val slow = 1 - Math.exp(-1.0 / (rate * .004)).toFloat()
    init {
        val f = minOf(.4, 4_800.0 / rate); var sum = 0.0; val w = DoubleArray(n) { val k = it - mid; val s = if (k == 0) 2 * f else Math.sin(2 * Math.PI * f * k) / (Math.PI * k); (s * (.42 - .5 * Math.cos(2 * Math.PI * it / (n - 1)) + .08 * Math.cos(4 * Math.PI * it / (n - 1)))).also { sum += it } }
        for (i in 0 until n) low[i] = (w[i] / sum).toFloat()
    }
    fun reset() { old.fill(0f); at = 0; top = 0f; g = 1f }
    /** Changes it in place. It comes out 1.3 ms later than it went in. */
    fun of(a: ShortArray) {
        for (i in a.indices) {
            old[at] = a[i].toFloat(); at = (at + 1) % n; var l = 0f; for (k in 0 until n) l += low[k] * old[(at + k) % n]
            val now = old[(at + mid) % n]; val high = now - l; top = maxOf(kotlin.math.abs(high), top * fall); val most = Player.hiss.toFloat(); val to = if (top > most) most / top else 1f
            g += (to - g) * (if (to < g) quick else slow); a[i] = (now - high * (1 - g)).toInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

/**
 * Takes out what lies below 200 Hz. The loudspeaker of a phone cannot play it, but it has to move for it all the same: 40 percent of the power of a woman's voice went there,
 * and that leaves less room for what people hear. Two filters of second order, one after the other (Butterworth, fourth order).
 */
internal class Lighter(rate: Int) {
    private class One(rate: Int, q: Double) {
        private val w = 2 * Math.PI * 200 / rate; private val c = Math.cos(w); private val al = Math.sin(w) / (2 * q); private val a0 = 1 + al
        private val b0 = (1 + c) / 2 / a0; private val b1 = -(1 + c) / a0; private val a1 = -2 * c / a0; private val a2 = (1 - al) / a0; private var z1 = 0.0; private var z2 = 0.0
        fun of(x: Double): Double { val y = b0 * x + z1; z1 = b1 * x - a1 * y + z2; z2 = b0 * x - a2 * y; return y }
    }
    private val one = One(rate, .5412); private val two = One(rate, 1.3066)
    fun of(a: ShortArray) { for (i in a.indices) a[i] = two.of(one.of(a[i].toDouble())).toInt().coerceIn(-32768, 32767).toShort() }
}

/** The sound that has arrived and is not played yet. Hands it out evenly loud, without ever clipping, and with soft edges. */
internal class Hand(private val louder: Float) {
    private val parts = ArrayDeque<ShortArray>(); private var from = 0; var size = 0; private set
    private var block = 120; var reserve = 240; private set                  // 5 ms, and 10 ms that are kept back to see what comes and to fade out with
    private var gain = 0f; private var rising = 0
    fun at(rate: Int) { block = rate / 200; reserve = block * 2; gain = 0f; known = -1; calmer = Calmer(rate); lighter = Lighter(rate) }
    private var calmer = Calmer(24_000); private var lighter = Lighter(24_000)
    fun add(pcm: ShortArray) { val a = pcm.copyOf(); soften(a); if (louder > 1 && !Player.deep) lighter.of(a); parts += a; size += a.size }
    private var lastLoud = false; private var zeros = 0
    /**
     * Google sometimes drops its voice in the middle of a sound: 4377, 4463, 4530, 0, 0, 0. That is a loud crack.
     * Where the voice falls to nothing at once, the last 4 ms before it are let down gently. Where it jumps up out of nothing, it is let in gently.
     */
    private fun soften(a: ShortArray) {
        val edge = block * 4 / 5
        fun before(i: Int, f: Int) { for (k in 1..f) { val j = i - k; if (j >= 0) a[j] = (a[j] * (k - 1) / f).toShort() else parts.lastOrNull()?.let { p -> val q = p.size + j; if (q >= (if (parts.size == 1) from else 0)) p[q] = (p[q] * (k - 1) / f).toShort() } } }
        for (i in a.indices) {
            if (a[i] in -2..2) { zeros++; if (zeros == 24 && lastLoud) { before(i - 23, edge); lastLoud = false } }
            else { val was = zeros; zeros = 0; if (was >= 24 && kotlin.math.abs(a[i].toInt()) > 300) for (k in 0 until minOf(edge, a.size - i)) a[i + k] = (a[i + k] * k / edge).toShort(); lastLoud = kotlin.math.abs(a[i].toInt()) > 300 }
        }
    }
    /** What is left ends quietly, as people do before a pause. */
    val soft: Boolean get() { val a = look(size); for (i in maxOf(0, a.size - block * 3) until a.size) if (kotlin.math.abs(a[i].toInt()) > 700) return false; return true }
    /**
     * How many samples there are in front of the first word. Google's voice opens its mouth first: one or two ticks of the lips, or a third of a second of breathing in, and then it speaks.
     * In a room nobody hears that, but out of a small loudspeaker, turned up, it is a crackle at the beginning (6 of 9 voices, 29 December 2026).
     * A word is what is loud, or not quite so loud for 30 ms. What hangs together with it belongs to it: the s, the k, the breath of a "kh". Everything, when there is no word yet.
     */
    val lead: Int get() {
        if (size == known) return front; known = size; val a = look(size); val e = IntArray(size / block) { var m = 0; for (i in it * block until it * block + block) m = maxOf(m, kotlin.math.abs(a[i].toInt())); m }
        val top = e.maxOrNull() ?: 0; if (top < 1_500) { front = size; return size }
        var on = e.indices.first { i -> e[i] * 100 >= top * 15 || i + 6 <= e.size && (i until i + 6).all { e[it] * 100 >= top * 4 } }
        while (true) { val before = (maxOf(0, on - 4) until on).firstOrNull { e[it] * 100 >= top * 2 } ?: break; on = before }
        front = maxOf(0, on * block - reserve); return front
    }
    private var known = -1; private var front = 0
    /** Leaves out the first `n` samples. */
    fun skip(n: Int) { drop(n); known = -1 }
    fun fadeIn() { rising = reserve; gain = 0f; calmer.reset() }
    /** The loudest sample of what comes in the next `ms`, as far as it is here. */
    private fun ahead(ms: Int): Int { var m = 1; var n = block * ms / 5; var skip = from; for (p in parts) { for (i in skip until minOf(p.size, skip + n)) m = maxOf(m, kotlin.math.abs(p[i].toInt())); n -= p.size - skip; skip = 0; if (n <= 0) break }; return m }
    /** `n` samples, a whole number of blocks. At least `reserve` more have to be there. */
    fun take(n: Int): ShortArray { calm = TOP / ahead(300); val a = look(n + reserve); drop(n); return loud(a, n) }
    /** All that is left, down to nothing. */
    fun fadeOut(): ShortArray { calm = TOP / ahead(300); val n = size; val a = loud(look(n), n); drop(n); val f = minOf(n, reserve); for (i in 0 until f) a[n - f + i] = (a[n - f + i] * (f - 1 - i) / f).toShort(); return a }

    private fun look(n: Int): ShortArray { val a = ShortArray(n); var at = 0; var skip = from; for (p in parts) { val k = minOf(n - at, p.size - skip); p.copyInto(a, at, skip, skip + k); at += k; skip = 0; if (at == n) break }; return a }
    private fun drop(n: Int) { size -= n; from += n; while (parts.isNotEmpty() && from >= parts.first().size) from -= parts.removeFirst().size }
    private var calm = 1f
    /**
     * Turns quiet voices up, but slowly and evenly. It looks 0.3 s ahead, so it is already turned down when a loud word begins, and it takes its time to come up again.
     * It used to start at the highest setting and drop to the lowest within 5 ms at the first loud sound: that cracked at the beginning of every sentence.
     */
    private fun loud(a: ShortArray, n: Int): ShortArray {
        fun top(at: Int): Int { var m = 1; for (i in at until minOf(a.size, at + block)) m = maxOf(m, kotlin.math.abs(a[i].toInt())); return m }
        fun most(at: Int) = minOf(louder, TOP / maxOf(top(at), top(at + block)))        // never above this, whatever happens
        val out = ShortArray(n); if (gain == 0f) gain = minOf(calm, most(0))
        for (at in 0 until n step block) {
            val to = minOf(most(at), if (calm < gain) maxOf(calm, gain * .97f) else minOf(calm, gain * 1.004f)); val end = minOf(n, at + block)
            for (i in at until end) { var v = a[i] * (gain + (to - gain) * (i - at) / block); if (rising > 0) { v = v * (reserve - rising) / reserve; rising-- }; out[i] = v.toInt().coerceIn(-32768, 32767).toShort() }
            gain = to
        }
        calmer.of(out)
        return out
    }
    /** A little below the highest there is: the phone's own sound effects need some room. */
    private companion object { const val TOP = 23_000f }
}
