package io.github.subhadeeproy3902.speakforme.core

/**
 * Malayalam the way people type it in chats, "evide pokunnu", back in its own letters: "എവിടെ പോകുന്നു". Everybody spells it a little differently and many sounds
 * share one letter, so it looks for the most common word that sounds like it. `words`: everyday words, the most common first.
 */
class Reader(private val words: () -> Sequence<String>) {
    private class Book(val exact: HashMap<String, String>, val near: HashMap<String, String>, /** The first two thousand. */ val often: HashSet<String>)
    private val book by lazy { Book(HashMap(90_000), HashMap(90_000), HashSet(4_000)).also { b -> var n = 0; for (w in words()) { if (n++ < 2_000) b.often += w; val k = key(Manglish.of(w)); if (k.isEmpty()) continue; b.exact.putIfAbsent(k, w); b.near.putIfAbsent(near(k), w) } } }

    /** The words are in memory. That takes a moment, so somebody has to do it before the first letter is typed. */
    @Volatile var ready = false; private set
    fun load() { book; ready = true }
    /** Is this plainly Malayalam in English letters? Most of the words are common ones, and it is no English sentence. False as long as the words are not loaded. */
    fun sure(text: String): Boolean {
        if (!ready || Words.english(text)) return false
        val all = Regex("[A-Za-z]+").findAll(text).map { it.value.lowercase() }.filter { it.length > 1 && !Words.little(it) && it !in hello && !Care.spelled(it) }.toList()      // "bus" and "minute" are said in both; if (all.isEmpty()) return false
        val known = all.filter { w -> !Words.english(w) && (w in chat || book.exact[key(w)] != null) }
        return known.size * 2 >= all.size && (known.size > 1 || known.any { w -> chat[w] != null || book.exact[key(w)] in book.often })
    }

    /** Null when there is nothing in it that sounds like Malayalam. */
    fun of(text: String): String? {
        var found = 0; var all = 0
        val out = Regex("[A-Za-z]+").replace(text) { m -> all++; val w = m.value.lowercase(); word(w)?.also { found++ } ?: m.value }
        return if (found == 0 || found * 3 < all) null else out
    }
    private fun word(w: String): String? {
        chat[w]?.let { return it }; if (Words.little(w) || w in hello) return null
        val k = key(w); val own = Words.english(w) || Care.spelled(w); book.exact[k]?.let { if (!own || it in book.often) return it }
        if (own) return null
        book.near[near(k)]?.let { if (k.length > 2) return it }
        // two words written as one, "njanvarum"
        for (i in w.length - 3 downTo 3) { val a = book.exact[key(w.substring(0, i))] ?: continue; val b = book.exact[key(w.substring(i))] ?: continue; if (key(w.substring(0, i)).length > 2 && key(w.substring(i)).length > 2) return "$a $b" }
        return if (foreign.containsMatchIn(w)) null else spell(w)
    }

    companion object {
        private val hello = setOf("ok", "okay", "hi", "hello", "bye", "thanks", "please", "sorry", "sir", "madam", "bro")
        /** Spellings that lead to another word. */
        private val chat = mapOf("nanni" to "നന്ദി", "nandri" to "നന്ദി", "choru" to "ചോറ്", "sheri" to "ശരി", "seri" to "ശരി", "sari" to "ശരി", "evdeya" to "എവിടെയാ", "evda" to "എവിടെ", "ivda" to "ഇവിടെ", "avda" to "അവിടെ", "ntha" to "എന്താ", "nthaa" to "എന്താ", "alle" to "അല്ലേ", "ille" to "ഇല്ലേ", "pinne" to "പിന്നെ", "ella" to "എല്ലാ", "engane" to "എങ്ങനെ", "eppo" to "എപ്പോൾ", "eppol" to "എപ്പോൾ", "ippo" to "ഇപ്പോൾ", "ippol" to "ഇപ്പോൾ")
        /** What an English word may look like and a Malayalam one never does. */
        private val foreign = Regex("tion|ck|[xq]|wh|ght|sch|(st|nt|rt|ct|pt|ld|nd|ft|lt|rd|rm|gs|ts|ds|[bcfgjkp])$")
        /** The same for every way to spell the same word. */
        internal fun key(s: String): String {
            var t = s.lowercase().filter { it in 'a'..'z' }
            for ((a, b) in listOf("cch" to "c", "chh" to "c", "ch" to "c", "njn" to "Q", "nnj" to "Q", "nj" to "Q", "zh" to "Z", "ssh" to "s", "sh" to "s", "tth" to "T", "th" to "T", "ddh" to "D", "dh" to "D", "bh" to "b", "gh" to "g", "kh" to "k", "ph" to "f", "jh" to "j", "w" to "v", "ea" to "e", "ae" to "e", "ii" to "i", "ee" to "i", "uu" to "u", "oo" to "u")) t = t.replace(a, b)
            val b = StringBuilder(); for (c in t) if (b.isEmpty() || b.last() != c) b.append(c)
            return if (b.length > 2 && b.last() == 'u') b.dropLast(1).toString() else b.toString()
        }
        /** Even more alike: t and d, e and i, o and u, l and zh are often mixed up. */
        internal fun near(k: String) = buildString { for (c in k) { val x = when (c) { 'T', 'D', 'd' -> 't'; 'e', 'y' -> 'i'; 'o' -> 'u'; 'Z' -> 'l'; 'Q' -> 'n'; 'j' -> 'c'; 'g' -> 'k'; else -> c }; if (isEmpty() || last() != x) append(x) } }

        private val vowels = listOf("aa" to "ആ", "ai" to "ഐ", "au" to "ഔ", "ee" to "ഈ", "ii" to "ഈ", "oo" to "ഊ", "uu" to "ഊ", "a" to "അ", "e" to "എ", "i" to "ഇ", "o" to "ഒ", "u" to "ഉ")
        private val signs = mapOf("ആ" to "ാ", "ഐ" to "ൈ", "ഔ" to "ൗ", "ഈ" to "ീ", "ഊ" to "ൂ", "അ" to "", "എ" to "െ", "ഇ" to "ി", "ഒ" to "ൊ", "ഉ" to "ു")
        private val inside = listOf("nnj" to "ഞ്ഞ", "nth" to "ന്ത", "nch" to "ഞ്ച", "cch" to "ച്ച", "tth" to "ത്ത", "ksh" to "ക്ഷ", "nj" to "ഞ്ഞ", "ng" to "ങ്ങ", "nk" to "ങ്ക", "mb" to "മ്പ", "mp" to "മ്പ", "nd" to "ണ്ട", "nt" to "ന്റ", "tt" to "ട്ട", "kk" to "ക്ക", "pp" to "പ്പ", "ll" to "ല്ല", "nn" to "ന്ന", "mm" to "മ്മ", "yy" to "യ്യ", "rr" to "റ്റ", "ss" to "സ്സ", "vv" to "വ്വ", "th" to "ത", "dh" to "ധ", "ch" to "ച", "sh" to "ഷ", "zh" to "ഴ", "bh" to "ഭ", "kh" to "ഖ", "gh" to "ഘ", "ph" to "ഫ", "d" to "ട")
        private val single = mapOf('k' to "ക", 'g' to "ഗ", 'c' to "ക", 'j' to "ജ", 't' to "ട", 'd' to "ദ", 'n' to "ന", 'p' to "പ", 'b' to "ബ", 'm' to "മ", 'y' to "യ", 'r' to "ര", 'l' to "ല", 'v' to "വ", 'w' to "വ", 's' to "സ", 'h' to "ഹ", 'f' to "ഫ", 'z' to "സ", 'q' to "ക", 'x' to "ക്സ")
        private val ends = mapOf("ന" to "ൻ", "ല" to "ൽ", "ര" to "ർ", "മ" to "ം")
        /** Letter by letter, for a word that is in no list, such as a name. */
        internal fun spell(w: String): String {
            val out = StringBuilder(); var i = 0; var open = false      // open: a consonant is waiting for its vowel
            while (i < w.length) {
                val v = vowels.firstOrNull { w.startsWith(it.first, i) }
                if (v != null) { out.append(if (open) signs.getValue(v.second) else v.second); open = false; i += v.first.length; continue }
                val c = (if (i > 0) inside.firstOrNull { w.startsWith(it.first, i) } else inside.firstOrNull { it.first.length == 2 && it.first[1] == 'h' && w.startsWith(it.first, i) } ?: if (w.startsWith("nj")) "nj" to "ഞ" else null) ?: (w.substring(i, i + 1) to (single[w[i]] ?: ""))
                i += c.first.length; val last = i >= w.length
                if (open) out.append(Syllables.VIRAMA)
                out.append(if (last) ends[c.second] ?: (c.second + Syllables.VIRAMA) else c.second); open = !last
            }
            return out.toString()
        }
    }
}
