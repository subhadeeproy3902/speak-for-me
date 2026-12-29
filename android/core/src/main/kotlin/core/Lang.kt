package io.github.subhadeeproy3902.speakforme.core

/** The languages the app knows. Any two of them can talk with each other, see [Both]. */
enum class Lang(val code: String, val own: String, val english: String) {
    En("en", "English", "English"),
    Hi("hi", "हिन्दी", "Hindi"),
    Bn("bn", "বাংলা", "Bengali"),
    Ml("ml", "മലയാളം", "Malayalam");

    companion object {
        /** From a code such as "ml-IN". Null when it is a language the app does not know. */
        fun of(code: String?): Lang? = code?.trim()?.lowercase()?.takeWhile { it != '-' && it != '_' }?.let { c -> entries.firstOrNull { it.code == c } }

        /** The language a text is written in, judged by its letters. Null when there are too few letters to tell. */
        fun ofScript(text: String): Lang? {
            val n = IntArray(4)
            for (c in text) when (c) {
                in 'a'..'z', in 'A'..'Z' -> n[0]++
                in '\u0900'..'\u097F' -> n[1]++
                in '\u0980'..'\u09FF' -> n[2]++
                in '\u0D00'..'\u0D7F' -> n[3]++
            }
            val top = n.indices.maxBy { n[it] }
            return if (n[top] < 2) null else entries[top]
        }
    }
}

/** Who is talking. */
enum class Who { Them, Me }

/** The two languages of a conversation, never the same one twice. */
data class Both(val mine: Lang = Lang.En, val theirs: Lang = Lang.Ml) {
    /** What this person speaks. */
    fun of(who: Who) = if (who == Who.Them) theirs else mine
    /** What the words of this person are translated into. */
    fun into(who: Who) = if (who == Who.Them) mine else theirs
    /** Choosing the language that the other one has already swaps the two. */
    fun mine(l: Lang) = Both(l, if (l == theirs) mine else theirs)
    fun theirs(l: Lang) = Both(if (l == mine) theirs else mine, l)

    /**
     * Whose language this is. Google sometimes hears a third one, then it belongs to whoever speaks something closer to it: next to Malayalam everything
     * else is the other person, next to English every Indian language is. Null when that says nothing, such as English words between Hindi and Bengali.
     */
    fun who(l: Lang): Who? = when {
        l == theirs -> Who.Them
        l == mine -> Who.Me
        Lang.Ml in this -> if (theirs == Lang.Ml) Who.Me else Who.Them
        Lang.En in this -> if (theirs == Lang.En) Who.Me else Who.Them
        else -> null
    }
    /**
     * Which language these words are. The letters are right more often than the name Google gives them: on 29 December 2026 it called "Can I come and see it" Bengali.
     * Only when nobody here speaks English, English letters may spell anything, and the name counts.
     */
    fun lang(text: String, called: Lang?): Lang? { val l = Lang.ofScript(text); return if (l != null && (l != Lang.En || l in this)) l else called ?: l }
    operator fun contains(l: Lang) = l == mine || l == theirs
}
