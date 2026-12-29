package io.github.subhadeeproy3902.speakforme.core

import java.text.Normalizer
import java.util.PriorityQueue

/**
 * How IndicTrans2 wants its text, and how it gives it back. Inside it writes every Indian language in Devanagari letters: the scripts are laid out
 * alike in Unicode, so moving a letter by a fixed distance changes the script and nothing else.
 */
object Script {
    private val base = mapOf(Lang.Hi to 0x900, Lang.Bn to 0x980, Lang.Ml to 0xD00)
    val tag = mapOf(Lang.Hi to "hin_Deva", Lang.Bn to "ben_Beng", Lang.Ml to "mal_Mlym", Lang.En to "eng_Latn")
    private fun move(t: String, from: Int, to: Int) = if (from == to) t else String(CharArray(t.length) { i -> val c = t[i]; val o = c.code - from; if (o in 0..0x6f && c != '।' && c != '॥') (to + o).toChar() else c })

    fun digits(t: String) = String(CharArray(t.length) { i -> val c = t[i]; when (c) { in '०'..'९' -> '0' + (c - '०'); in '০'..'৯' -> '0' + (c - '০'); in '൦'..'൯' -> '0' + (c - '൦'); else -> c } })
    private val marks = Regex("""([!"#$%&()*+,\-./:;<=>?@\[\]^_`{|}~।॥’‘“”])"""); private val spaces = Regex("""\s+"""); private val number = Regex("""(\d) ([.,:]) (?=\d)""")
    private val before = Regex(""" ([.,!?।:;%)])"""); private val after = Regex("""([(]) """); private val short = Regex(""" (['’]) ?(s|t|re|ve|ll|d|m)\b""")

    fun into(text: String, from: Lang): String {
        var t = digits(text).replace("\u200B", "").replace("\uFEFF", "")
        if (from == Lang.Ml) t = Words.tidy(t)
        t = number.replace(marks.replace(t, " $1 ").replace(spaces, " "), "$1$2").trim()
        base[from]?.let { t = move(t, it, 0x900) }
        return Normalizer.normalize(t, Normalizer.Form.NFKC).replace(spaces, " ").trim()
    }
    fun back(text: String, to: Lang): String {
        var t = text; base[to]?.let { t = move(t, 0x900, it) }
        if (to == Lang.Bn) t = t.replace("\u09A1\u09BC", "\u09DC").replace("\u09A2\u09BC", "\u09DD").replace("\u09AF\u09BC", "\u09DF")
        return short.replace(after.replace(before.replace(t, "$1"), "$1"), "$1$2").trim()
    }
}

/** Cuts text into the pieces a translator knows (byte pair encoding, as SentencePiece does it): the pair that was learned first is joined first. */
class Cutter(model: ByteArray, /** Every piece with its number, as JSON. */ numbers: ByteArray) {
    private val rank = HashMap<String, Int>(300_000); private val id = numbers(numbers)
    init {
        // The file is a protocol buffer: field 1 holds the pieces, each with its text (field 1), and they lie in the order in which they were learned.
        var i = 0; var n = 0
        fun size(): Int { var r = 0; var s = 0; while (true) { val b = model[i++].toInt(); r = r or ((b and 127) shl s); if (b >= 0) return r; s += 7 } }
        while (i < model.size) {
            val key = size()
            when (key and 7) {
                2 -> { val len = size(); val end = i + len; if (key == 10) { if (model[i].toInt() == 10) { i++; val l = size(); rank[String(model, i, l, Charsets.UTF_8)] = n }; n++ }; i = end }
                0 -> size(); 5 -> i += 4; 1 -> i += 8
                else -> error("not a SentencePiece file")
            }
        }
    }
    fun number(piece: String): Int = id[piece] ?: UNKNOWN

    fun cut(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val t = "\u2581" + text.replace(' ', '\u2581')
        // a chain of characters; neighbours are joined again and again
        val part = ArrayList<String>(); var i = 0; while (i < t.length) { val n = Character.charCount(t.codePointAt(i)); part += t.substring(i, i + n); i += n }
        val p = part.toTypedArray<String?>(); val prev = IntArray(p.size) { it - 1 }; val next = IntArray(p.size) { if (it + 1 < p.size) it + 1 else -1 }
        class Pair(val rank: Int, val at: Int, val with: Int, val text: String)
        val q = PriorityQueue<Pair>(compareBy({ it.rank }, { it.at }))
        fun look(a: Int, b: Int) { if (a < 0 || b < 0) return; val s = p[a]!! + p[b]!!; rank[s]?.let { q += Pair(it, a, b, s) } }
        for (k in 0 until p.size - 1) look(k, k + 1)
        while (true) {
            val x = q.poll() ?: break
            if (p[x.at] == null || p[x.with] == null || next[x.at] != x.with || p[x.at]!! + p[x.with]!! != x.text) continue
            p[x.at] = x.text; p[x.with] = null; next[x.at] = next[x.with]; if (next[x.at] >= 0) prev[next[x.at]] = x.at
            look(prev[x.at], x.at); look(x.at, next[x.at])
        }
        return p.filterNotNull()
    }
    /** What the translator reads: from which language, into which, the text, the end. */
    fun ask(text: String, from: Lang, to: Lang): IntArray = intArrayOf(number(Script.tag.getValue(from)), number(Script.tag.getValue(to))) + numbers(text, from) + END
    fun numbers(text: String, l: Lang): IntArray = cut(Script.into(text, l)).map(::number).toIntArray()
    /** The way back, still in Devanagari letters. */
    fun text(ids: IntArray) = ids.joinToString("") { back.getOrNull(it)?.takeIf { p -> p != "<unk>" } ?: "" }.replace('\u2581', ' ').trim()
    private val back: Array<String?> by lazy { arrayOfNulls<String>((id.values.maxOrNull() ?: 0) + 1).also { a -> for ((k, v) in id) a[v] = k } }

    companion object {
        const val UNKNOWN = 3; const val END = 2
        /** `{"piece": 5, ...}` read by hand: org.json needs seconds for 3 MB on a phone. */
        fun numbers(json: ByteArray): HashMap<String, Int> {
            val s = String(json, Charsets.UTF_8); val out = HashMap<String, Int>(s.length / 12); val b = StringBuilder(); var i = s.indexOf('{') + 1
            while (true) {
                i = s.indexOf('"', i); if (i < 0) return out
                i++; b.setLength(0)
                while (s[i] != '"') { if (s[i] == '\\') { i++; when (val c = s[i]) { 'u' -> { b.append(s.substring(i + 1, i + 5).toInt(16).toChar()); i += 4 }; 'n' -> b.append('\n'); 't' -> b.append('\t'); 'r' -> b.append('\r'); 'b' -> b.append('\b'); 'f' -> b.append('\u000C'); else -> b.append(c) } } else b.append(s[i]); i++ }
                i = s.indexOf(':', i) + 1; while (s[i] == ' ') i++
                var n = 0; while (i < s.length && s[i] in '0'..'9') n = n * 10 + (s[i++] - '0')
                out[b.toString()] = n
            }
        }
    }
}

/** The engine behind a translator: numbers in, numbers out. The app and the tests use [NativeMover]. */
interface Mover {
    /** The best translations, best first, each with how likely it is (closer to 0 is better). */
    fun ask(source: IntArray, beam: Int, most: Int): List<Pair<Float, IntArray>>
    /** How likely `target` is as a translation of `source`. */
    fun rate(source: IntArray, target: IntArray): Float
}
class NativeMover private constructor(private var at: Long) : Mover, AutoCloseable {
    @Synchronized override fun ask(source: IntArray, beam: Int, most: Int) = if (at == 0L) emptyList() else Native.quickly { Native.ask(at, source, beam, most) }.decodeToString().lines().filter { '\t' in it }.map { l -> l.substringBefore('\t').toFloat() to l.substringAfter('\t').split(' ').filter { it.isNotEmpty() }.map { it.toInt() }.toIntArray() }
    @Synchronized override fun rate(source: IntArray, target: IntArray) = if (at == 0L) -99f else Native.quickly { Native.rate(at, source, target) }
    @Synchronized fun touch() { if (at != 0L) Native.touch(at) }
    @Synchronized override fun close() { if (at != 0L) Native.closeBridge(at); at = 0L }
    companion object { fun open(file: String, threads: Int = 4): NativeMover? = Native.openBridge(file.toByteArray(), threads).takeIf { it != 0L }?.let(::NativeMover) }
}

/** Any of the four languages into any other, without the internet (IndicTrans2, the small version). `source` and `target` cut the text for what goes in and what comes out. */
class Bridge(private val source: Cutter, private val target: Cutter, private val engine: Mover) {
    /** The best translations, best first. Text that is too long for the engine must be split before, see [fits]. */
    fun translate(text: String, from: Lang, to: Lang, beam: Int = 1): List<Pair<Float, String>> {
        val ask = source.ask(text, from, to); if (ask.size < 4 || ask.size > LONGEST) return emptyList()
        return engine.ask(ask, beam, minOf(LONGEST, ask.size * 2 + 16)).map { (s, ids) -> s to Script.back(target.text(ids), to) }.filter { it.second.isNotEmpty() }.distinctBy { it.second }
    }
    /** How likely `said` is as a translation of `text`. */
    fun rate(text: String, from: Lang, said: String, to: Lang): Float {
        val ask = source.ask(text, from, to); val out = target.numbers(said, to); return if (ask.size < 4 || ask.size > LONGEST || out.isEmpty() || out.size >= LONGEST) -99f else engine.rate(ask, out)
    }
    fun fits(text: String, from: Lang, to: Lang) = source.ask(text, from, to).size <= 120
    private companion object { const val LONGEST = 250 }
}
