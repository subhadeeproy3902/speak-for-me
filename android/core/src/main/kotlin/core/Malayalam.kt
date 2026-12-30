package io.github.subhadeeproy3902.speakforme.core

import java.text.Normalizer

/** Reads Malayalam letters one syllable at a time. Everything here that needs sounds, not letters, is built on it. */
internal object Syllables {
    const val VIRAMA = '\u0D4D'
    private val chillu = mapOf('ൻ' to 'ന', 'ർ' to 'ര', 'ൽ' to 'ല', 'ൾ' to 'ള', 'ൺ' to 'ണ', 'ൿ' to 'ക')
    private val signs = mapOf('ാ' to "aa", 'ി' to "i", 'ീ' to "ii", 'ു' to "u", 'ൂ' to "uu", 'ൃ' to "ru", 'െ' to "e", 'േ' to "ee", 'ൈ' to "ai", 'ൊ' to "o", 'ോ' to "oo", 'ൌ' to "au", 'ൗ' to "au")
    private val vowels = mapOf('അ' to "a", 'ആ' to "aa", 'ഇ' to "i", 'ഈ' to "ii", 'ഉ' to "u", 'ഊ' to "uu", 'ഋ' to "ru", 'എ' to "e", 'ഏ' to "ee", 'ഐ' to "ai", 'ഒ' to "o", 'ഓ' to "oo", 'ഔ' to "au")

    /** One sound: a group of consonants and the vowel after it. `end` marks a consonant with no vowel (a chillu or a virama). */
    data class Syl(val consonants: List<Char>, val vowel: String, val end: Boolean = false, val chillu: Boolean = false)

    /** Old ways of typing the same letters, made into one. */
    fun tidy(text: String): String {
        var s = Normalizer.normalize(text, Normalizer.Form.NFC)
        for ((c, base) in chillu) s = s.replace("$base$VIRAMA\u200D", "$c")
        return s.replace("\u200D", "").replace("\u200C", "").replace("െെ", "ൈ").replace("ൻറ", "ന്റ")
    }

    fun isLetter(c: Char) = c in '\u0D00'..'\u0D7F'

    fun of(word: String): List<Syl> {
        val out = ArrayList<Syl>(); val group = ArrayList<Char>(); var i = 0
        while (i < word.length) {
            val c = word[i++]
            when {
                c in chillu -> out += Syl(listOf(chillu.getValue(c)), "", end = true, chillu = true)
                c == 'ം' -> out += Syl(listOf('മ'), "", end = true, chillu = true)
                c in vowels -> out += Syl(emptyList(), vowels.getValue(c))
                c in 'ക'..'ഹ' || c == 'ഺ' -> {
                    group += c
                    val next = word.getOrNull(i)
                    when {
                        next == VIRAMA -> { i++; if (i >= word.length || !(word[i] in 'ക'..'ഹ')) { out += Syl(group.toList(), "", end = true); group.clear() } }
                        next != null && next in signs -> { i++; out += Syl(group.toList(), signs.getValue(next)); group.clear() }
                        else -> { out += Syl(group.toList(), "a"); group.clear() }
                    }
                }
            }
        }
        return out
    }
}

/** Malayalam in English letters, the way people type it in chats: "എവിടെ" becomes "evide". */
object Manglish {
    private val one = mapOf('ക' to "k", 'ഖ' to "kh", 'ഗ' to "g", 'ഘ' to "gh", 'ങ' to "ng", 'ച' to "ch", 'ഛ' to "chh", 'ജ' to "j", 'ഝ' to "jh", 'ഞ' to "nj", 'ട' to "t", 'ഠ' to "th", 'ഡ' to "d", 'ഢ' to "dh", 'ണ' to "n", 'ത' to "th", 'ഥ' to "th", 'ദ' to "d", 'ധ' to "dh", 'ന' to "n", 'പ' to "p", 'ഫ' to "f", 'ബ' to "b", 'ഭ' to "bh", 'മ' to "m", 'യ' to "y", 'ര' to "r", 'റ' to "r", 'ല' to "l", 'ള' to "l", 'ഴ' to "zh", 'വ' to "v", 'ശ' to "sh", 'ഷ' to "sh", 'സ' to "s", 'ഹ' to "h")
    private val many = mapOf("ക്ക" to "kk", "ങ്ങ" to "ng", "ങ്ക" to "nk", "ച്ച" to "cch", "ച്ഛ" to "chh", "ഞ്ച" to "nch", "ഞ്ഞ" to "nj", "ട്ട" to "tt", "ണ്ട" to "nd", "ണ്ണ" to "nn", "ത്ത" to "tth", "ന്ത" to "nth", "ന്ന" to "nn", "പ്പ" to "pp", "മ്പ" to "mb", "മ്മ" to "mm", "റ്റ" to "tt", "ന്റ" to "nt", "ള്ള" to "ll", "ല്ല" to "ll", "ശ്ശ" to "ssh", "ക്ഷ" to "ksh", "ദ്ധ" to "ddh", "ജ്ഞ" to "njn")
    private val vowel = mapOf("aa" to "aa", "ii" to "ee", "uu" to "oo", "ee" to "e", "oo" to "o")

    fun of(text: String): String {
        val s = Syllables.tidy(text); val out = StringBuilder(); var i = 0
        while (i < s.length) {
            if (!Syllables.isLetter(s[i])) { out.append(if (s[i] == '।') '.' else s[i]); i++; continue }
            var j = i; while (j < s.length && Syllables.isLetter(s[j])) j++
            out.append(word(s.substring(i, j))); i = j
        }
        // a capital letter where a sentence starts
        var up = true
        for (k in out.indices) if (out[k].isLetter()) { if (up) out[k] = out[k].uppercaseChar(); up = false } else if (out[k] in ".?!") up = true
        return out.toString()
    }

    private fun word(w: String): String {
        val units = Syllables.of(w); val b = StringBuilder()
        units.forEachIndexed { n, u ->
            val before = units.getOrNull(n - 1)
            var c = u.consonants
            if (before?.chillu == true && c.size == 2 && c[0] == c[1]) c = c.take(1)      // നാൽപ്പത്: naalpathu, not naalppathu
            b.append(when {
                c.isEmpty() -> ""
                c.size == 1 && c[0] == 'ട' && n > 0 && before?.end == false && !u.end -> "d"   // എവിടെ: evide
                c.size == 1 && c[0] == 'മ' && u.chillu -> "m"
                else -> cluster(c)
            })
            b.append(when {
                u.vowel.isNotEmpty() -> vowel[u.vowel] ?: u.vowel
                !u.chillu && n == units.lastIndex -> "u"                                      // എന്ത്: enthu
                else -> ""
            })
        }
        return b.toString()
    }

    private fun cluster(c: List<Char>): String {
        val b = StringBuilder(); var i = 0
        while (i < c.size) {
            val two = if (i + 1 < c.size) many["${c[i]}${Syllables.VIRAMA}${c[i + 1]}"] else null
            if (two != null) { b.append(two); i += 2 } else { b.append(one[c[i]] ?: ""); i++ }
        }
        return b.toString()
    }
}

/**
 * Turns spoken numbers into digits: "നൂറ്റമ്പത് രൂപ" becomes "150 രൂപ".
 * The offline translator loses such numbers ("one hundred rupees"), and a wrong price is the worst mistake it can make.
 * Numbers up to ten stay as words, because words like "ആറ്" also mean something else (a river).
 */
object MlNumbers {
    private val sound = mapOf('ക' to "k", 'ഖ' to "K", 'ഗ' to "g", 'ഘ' to "G", 'ങ' to "q", 'ച' to "c", 'ഛ' to "C", 'ജ' to "j", 'ഝ' to "J", 'ഞ' to "Y", 'ട' to "T", 'ഠ' to "x", 'ഡ' to "D", 'ഢ' to "X", 'ണ' to "N", 'ത' to "t", 'ഥ' to "w", 'ദ' to "d", 'ധ' to "W", 'ന' to "n", 'പ' to "p", 'ഫ' to "P", 'ബ' to "b", 'ഭ' to "B", 'മ' to "m", 'യ' to "y", 'ര' to "r", 'റ' to "R", 'ല' to "l", 'ള' to "L", 'ഴ' to "z", 'വ' to "v", 'ശ' to "S", 'ഷ' to "Z", 'സ' to "s", 'ഹ' to "h")
    private val long = mapOf("aa" to "A", "ii" to "I", "uu" to "U", "ee" to "E", "oo" to "O", "ai" to "3", "au" to "4")

    private const val UNIT = "onn|raNT|mUnn|nAl|aYc|AR|Ez|eTT|ompat|onpat"
    private val units = mapOf("onn" to 1, "raNT" to 2, "mUnn" to 3, "nAl" to 4, "aYc" to 5, "AR" to 6, "Ez" to 7, "eTT" to 8, "ompat" to 9, "onpat" to 9)
    private val teens = mapOf("patinonn" to 11, "pantraNT" to 12, "patimUnn" to 13, "patinAl" to 14, "patinaYc" to 15, "patinAR" to 16, "patinEz" to 17, "patineTT" to 18, "pattompat" to 19, "pattonpat" to 19, "patt" to 10)
    private val tens = mapOf("irupat" to 20, "muppat" to 30, "nAlppat" to 40, "nAlpat" to 40, "ampat" to 50, "anpat" to 50, "aRupat" to 60, "ezupat" to 70, "eNpat" to 80, "eNppat" to 80, "toNNUR" to 90)
    private val hundreds = mapOf("nUR" to 100, "irunUR" to 200, "irunnUR" to 200, "munnUR" to 300, "mUnnUR" to 300, "nAnUR" to 400, "nAnnUR" to 400, "aYYUR" to 500, "aRunUR" to 600, "aRunnUR" to 600, "ezunUR" to 700, "ezunnUR" to 700, "eNNUR" to 800, "toLLAyir" to 900)
    private val thousands = mapOf("Ayir" to 1, "raNTAyir" to 2, "mUvAyir" to 3, "nAlAyir" to 4, "ayyAyir" to 5, "aYcAyir" to 5, "ARAyir" to 6, "EzAyir" to 7, "eNNAyir" to 8, "eTTAyir" to 8, "ompatinAyir" to 9, "onpatinAyir" to 9, "patinAyir" to 10, "patinonnAyir" to 11, "pantraNTAyir" to 12, "patimUvAyir" to 13, "patimUnnAyir" to 13, "patinAlAyir" to 14, "patinayyAyir" to 15, "patinaYcAyir" to 15, "patinARAyir" to 16, "patinEzAyir" to 17, "patineNNAyir" to 18, "patineTTAyir" to 18, "pattompatinAyir" to 19)
    private val unitThousands = mapOf("onnAyir" to 1, "orAyir" to 1, "raNTAyir" to 2, "mUvAyir" to 3, "mUnnAyir" to 3, "nAlAyir" to 4, "ayyAyir" to 5, "aYcAyir" to 5, "ARAyir" to 6, "EzAyir" to 7, "eNNAyir" to 8, "eTTAyir" to 8, "ompatinAyir" to 9, "onpatinAyir" to 9)
    private val halves = mapOf("onnara" to 1.5, "raNTara" to 2.5, "mUnnara" to 3.5, "nAlara" to 4.5, "aYcara" to 5.5)

    /** `open` means more must follow, as in "hundred and ..." ; `rest` is what is stuck to the end of the word. */
    private data class Part(val value: Int, val open: Boolean, val rest: String)

    private fun say(word: String) = buildString {
        for (u in Syllables.of(word)) { for (c in u.consonants) append(sound[c] ?: ""); append(long[u.vowel] ?: u.vowel) }
    }
    private fun <T> Map<String, T>.start(s: String): Pair<String, T>? = entries.filter { s.startsWith(it.key) }.maxByOrNull { it.key.length }?.toPair()

    /** What may stand between two parts of one number: "നൂറ്റി", "ഇരുപത്തി", "ആയിരത്തി". Returns what is left after it. */
    private fun join(s: String, link: String): String? = when {
        s.startsWith(link + "iy") -> s.drop(link.length + 2)
        s.startsWith(link + "i") -> s.drop(link.length + 1)
        s.startsWith(link) && link.isNotEmpty() -> s.drop(link.length)
        else -> null
    }

    private fun small(s: String): Part? {
        teens.start(s)?.let { (k, v) -> if (tens.start(s) == null) return Part(v, false, s.drop(k.length)) }
        tens.start(s)?.let { (k, v) ->
            val left = s.drop(k.length)
            val after = join(left, if (v == 90) "R" else "t")
            if (after != null) {
                units.start(after)?.let { (u, n) -> return Part(v + n, false, after.drop(u.length)) }
                if (after.isEmpty()) return Part(v, true, "")
            }
            return Part(v, false, left)
        }
        units.start(s)?.let { (k, v) -> return Part(v, false, s.drop(k.length)) }
        return null
    }

    private fun hundred(s: String): Part? {
        val (k, v) = hundreds.start(s) ?: return small(s)
        val left = s.drop(k.length)
        if (v == 900 && !left.startsWith("am") && !left.startsWith("att")) return null
        val after = join(left, if (v == 900) "att" else "R")
        if (after != null) {
            if (after.isEmpty()) return Part(v, true, "")
            small(if (after.length > 1 && after[0] == after[1]) after.drop(1) else after)?.let { return Part(v + it.value, it.open, it.rest) }
            small("i$after")?.let { if (it.value in 20..29) return Part(v + it.value, it.open, it.rest) }  // നൂറ്റിരുപത്
        }
        return Part(v, false, if (v == 900) left.removePrefix("am") else left)
    }

    /** Said quickly, the r of "മൂവായിരത്തഞ്ഞൂറ്" is hardly there, and what is heard is "മൂവായിത്തഞ്ഞൂറ്". 3500 became 350 (31 December 2026). */
    private val quick = Regex("^((?:raNT|mUv|mUnn|nAl|ayy|aYc|AR|Ez|eNN|eTT|ompatin|onpatin|patin)Ay)(?:i|a|)(?=tt[ai])")
    private fun thousand(said: String): Part? {
        val s = quick.replace(said, "$1ira")
        var head: Pair<String, Int>? = thousands.start(s)
        for ((k, v) in tens) if (s.startsWith(k)) {
            val left = s.drop(k.length)
            if (left.startsWith("inAyir")) head = (k + "inAyir") to v
            else if (v == 90 && left.startsWith("Ayir")) head = (k + "Ayir") to v
            else join(left, if (v == 90) "R" else "t")?.let { after -> unitThousands.start(after)?.let { (u, n) -> head = s.dropLast(after.length - u.length) to v + n } }
        }
        val (k, v) = head ?: return hundred(s)
        val left = s.drop(k.length)
        if (left.startsWith("att")) {
            val after = join(left, "att")!!
            if (after.isEmpty()) return Part(v * 1000, true, "")
            hundred(after)?.let { return Part(v * 1000 + it.value, it.open, it.rest) }
        }
        return if (left.startsWith("am")) Part(v * 1000, false, left.drop(2)) else null
    }

    private val endings = mapOf("" to "", "ANN" to " ആണ്", "AN" to " ആണ്", "AyiTT" to " ആയിട്ട്", "O" to " ഓ", "E" to "", "um" to "", "in" to "", "inu" to "", "e" to "", "u" to "", "A" to " ആ", "AyI" to " ആയി", "AyirunnU" to " ആയിരുന്നു", "Avum" to " ആവും", "Akum" to " ആകും")

    fun toDigits(text: String) = write(text, 11)
    /** Every number as digits, also the small ones and "the fifth". Only for comparing. */
    fun all(text: String) = write(text.replace("പൂജ്യം", "0"), 1)
    private fun write(text: String, least: Int): String {
        val s = Syllables.tidy(text); val out = StringBuilder(); var i = 0
        while (i < s.length) {
            if (!Syllables.isLetter(s[i])) { out.append(s[i++]); continue }
            val hit = number(s, i, least)
            if (hit == null) { while (i < s.length && Syllables.isLetter(s[i])) out.append(s[i++]) }
            else { out.append(hit.first); i = hit.second }
        }
        return out.toString()
    }

    /** The number starting at `from`, as written digits, and where it ends. */
    private fun number(s: String, from: Int, least: Int): Pair<String, Int>? {
        var total = 0L; var part = 0L; var at = from; var end = from; var open = true; var tail = ""; var words = 0
        while (true) {
            var j = at; while (j < s.length && Syllables.isLetter(s[j])) j++
            if (j == at) break
            val w = say(s.substring(at, j))
            if (words == 0) halves[w]?.let { return (if (s.startsWith("മണി", j + 1)) "${it.toInt()}:30" else "$it") to j }
            if (least < 11 && words == 0) thousand(w)?.let { p -> if (p.rest.startsWith("ar") && p.value < 13 || w.startsWith("patt") && p.rest == "ar") return " ${p.value}.5 " to j }      // half past
            val scale = when { w.startsWith("lakSam") || w.startsWith("lakZam") -> 100_000 to 6; w.startsWith("lakSatti") || w.startsWith("lakZatti") -> 100_000 to 8; w.startsWith("kOTi") -> 10_000_000 to 4; else -> null }
            if (scale != null && (words > 0 || w.length >= scale.second)) {
                val left = w.drop(scale.second)
                val times = if (part == 0L) 1 else part
                if (left !in endings) break
                total += times * scale.first; part = 0; open = w.contains("atti"); tail = endings.getValue(left); end = j; words++
                if (!open || tail.isNotEmpty()) break
            } else {
                val p = (if (w == "oru") Part(1, false, "") else thousand(w))?.let { if (least < 11 && (it.rest.startsWith("Am") || it.rest.startsWith("i") || it.rest.startsWith("e") || it.rest.startsWith("u"))) Part(it.value, it.open, "") else it }
                if (p == null || p.rest !in endings || (!open && words > 0)) break
                if (words > 0 && part > 0 && p.value >= part) break
                if (w == "oru" && !nextIsScale(s, j)) break
                part += p.value; open = p.open; tail = endings.getValue(p.rest); end = j; words++
                if (tail.isNotEmpty()) break
                if (!open && !nextIsScale(s, j)) break
            }
            // the next word may go on with the same number, if only a space or a dash is in between
            var k = j; while (k < s.length && (s[k] == ' ' || s[k] == '-')) k++
            if (k == j || k >= s.length || !Syllables.isLetter(s[k])) break
            at = k
        }
        val value = total + part
        return if (words == 0 || value < least) null else "$value$tail" to end
    }

    private fun nextIsScale(s: String, from: Int): Boolean {
        var k = from; while (k < s.length && s[k] == ' ') k++
        return s.startsWith("ലക്ഷ", k) || s.startsWith("കോടി", k)
    }
}
