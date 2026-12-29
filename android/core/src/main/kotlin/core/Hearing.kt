package io.github.subhadeeproy3902.speakforme.core

import kotlin.math.exp
import kotlin.math.ln

/** One piece of a word that the recogniser wrote, and when it was spoken (steps of 80 ms). */
data class Mark(val text: String, val step: Int)

/** The slow parts of the recogniser. The app runs them with ONNX Runtime, the tests make them up. */
interface Hearer {
    /** How many steps of 80 ms the sound has. */
    val steps: Int
    /** For this step and the pieces written so far: a number for every piece, for "nothing here", and for how far to go on (0, 1, 2 ... steps). */
    fun weigh(step: Int): FloatArray
    /** This piece was written. */
    fun wrote(piece: Int)
}

/**
 * Reads what was said out of the recogniser (SraVaani 1.5, a transducer that also says how far to jump). It knows Malayalam, Bengali, Hindi and English
 * at the same time and writes each in its own letters, so the letters tell who was talking.
 */
class Pieces(lines: List<String>) {
    private val all: Array<String>
    init { val l = lines.filter { it.isNotEmpty() }; all = Array(l.size) { l[it].substringBeforeLast(' ') } }
    /** "Nothing here" is the last one. */
    val blank = all.size - 1
    /** The language whose letters a piece has. Null for signs, and for English letters, because everybody uses English words. */
    private val script = arrayOfNulls<Lang>(all.size); private val foreign = BooleanArray(all.size)
    init { for (i in 0 until blank) { val c = all[i].firstOrNull { it.isLetter() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK } ?: continue; if (c.code < 0x250) continue; script[i] = when (c.code) { in 0x900..0x97F -> Lang.Hi; in 0x980..0x9FF -> Lang.Bn; in 0xD00..0xD7F -> Lang.Ml; else -> { foreign[i] = true; null } } } }

    /** `langs`: who can be talking here. The model knows 22 languages and would now and then write in the letters of a neighbour. */
    fun read(h: Hearer, langs: Set<Lang> = Lang.entries.toSet()): Said {
        val no = BooleanArray(all.size) { foreign[it] || script[it].let { l -> l != null && l !in langs } }
        val marks = ArrayList<Mark>(); var sure = 0.0; var t = 0; var here = 0
        while (t < h.steps) {
            val z = h.weigh(t); var most = 0; for (k in 1..blank) if (z[k] > z[most]) most = k
            var top = blank; for (k in 0 until blank) if (!no[k] && z[k] > (if (top == blank) z[blank] - SHY else z[top])) top = k
            var far = 0; for (k in 1 until z.size - blank - 1) if (z[blank + 1 + k] > z[blank + 1 + far]) far = k
            if (top != blank) {
                var s = 0.0; for (k in 0..blank) s += exp((z[k] - z[most]).toDouble()); sure += z[top] - z[most] - ln(s)
                marks += Mark(all[top], t); h.wrote(top); here++
            }
            if (far == 0 && (top == blank || here >= 10)) far = 1          // it must go on some time
            if (far > 0) { here = 0; t += far }
        }
        return Said(marks, h.steps, if (marks.isEmpty()) 0f else exp(sure / marks.size).toFloat())
    }

    /** `trust`: how certain it was of the letters, 0 to 1, see [GUESS]. */
    class Said(val marks: List<Mark>, val steps: Int, val trust: Float) {
        val text get() = write(marks)
        /**
         * It writes no full stops, but the translator needs them, and people pause where one belongs. `pauses`: where nobody spoke, in steps.
         * A long pause ends a sentence, a short one is a comma. The first and the last word never stand alone.
         */
        fun sentences(pauses: List<Pause>): String {
            val b = StringBuilder(); var since = 0
            for ((i, m) in marks.withIndex()) {
                if (i > 0 && m.text.startsWith(SPACE) && b.isNotEmpty() && b.last().isLetterOrMark()) {
                    val p = pauses.filter { it.from >= marks[i - 1].step - 1 && it.to <= m.step + 2 }.maxOfOrNull { it.long } ?: 0f; val left = marks.size - i
                    if (p >= STOP && since >= 6 && left >= 4) { b.append('.'); since = 0 } else if (p >= COMMA && since >= 3 && left >= 3) { b.append(','); since = 0 }
                }
                b.append(m.text); since++
            }
            return b.toString().replace(SPACE, " ").trim()
        }
        private fun Char.isLetterOrMark() = isLetterOrDigit() || category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK
        private fun write(l: List<Mark>) = l.joinToString("") { it.text }.replace(SPACE, " ").trim()
    }
    /** Nobody spoke from step `from` to step `to`, for so many seconds. */
    data class Pause(val from: Float, val to: Float, val long: Float)

    companion object {
        private const val SPACE = "\u2581"
        /**
         * In noise the model says "nothing here" too easily and leaves words out. Measured on 29 December 2026 with real people in four languages: taking 3 off its
         * "nothing" made 8.1 % wrong letters 6.2 % in a quiet room, 36 % 30 % with a crowd behind, and 72 % 58 % with a loud one. A noise filter before it made all of it worse.
         */
        const val SHY = 3f
        /** Below this it was guessing: sentences it had understood were never under 0.47, lost ones never over 0.34. */
        const val GUESS = .4f
        /** Seconds of silence that end a sentence, and that make a comma. */
        const val STOP = .42f; const val COMMA = .2f
        private const val STEP = 1280      // samples

        /** Where nobody spoke: 20 ms at a time, compared with the loudest and the quietest parts of the same sentence. In a crowd it is never quiet, and there are no pauses. */
        fun pauses(pcm: ShortArray): List<Pause> {
            val n = pcm.size / 320; if (n < 20) return emptyList()
            val db = FloatArray(n) { i -> var s = 1.0; for (k in i * 320 until i * 320 + 320) s += pcm[k] * pcm[k].toDouble(); (10 * kotlin.math.log10(s / 320)).toFloat() }
            val order = db.sorted(); val low = order[n / 20]; val high = order[n * 9 / 10]; if (high - low < 14) return emptyList(); val limit = low + (high - low) * .35f
            val out = ArrayList<Pause>(); var from = -1
            for (i in 0..n) { val quiet = i < n && db[i] < limit; if (quiet && from < 0) from = i; if (!quiet && from >= 0) { if (i - from >= 6) out += Pause(from * 320f / STEP, i * 320f / STEP, (i - from) * .02f); from = -1 } }
            return out
        }
        /** The quietest place between two samples, to cut speech that goes on without a pause. */
        fun quietest(pcm: ShortArray, from: Int, to: Int): Int {
            var best = from; var least = Double.MAX_VALUE; var at = from
            while (at + 1600 <= to) { var s = 0.0; for (k in at until at + 1600) s += pcm[k] * pcm[k].toDouble(); if (s < least) { least = s; best = at }; at += 160 }
            return best + 800
        }
    }
}
