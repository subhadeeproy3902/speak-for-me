package io.github.subhadeeproy3902.speakforme.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReaderTest {
    private val reader = Reader { File("../app/src/main/assets/words/ml.txt").readLines().asSequence() }
    /** Malayalam as people type it in chats. A short or a long vowel at the end makes no difference for the translator, a wrong word does. */
    @Test fun chatsAreRead() {
        fun same(w: String) = w.trimEnd('ു', 'ൂ', '്')
        val t = System.nanoTime(); reader.of("evide"); println("the book is ready after ${(System.nanoTime() - t) / 1_000_000} ms")
        var words = 0; var wrong = 0; val say = ArrayList<String>()
        for (l in javaClass.getResource("/chat.tsv")!!.readText().trim().lines()) { val (a, b) = l.split('\t'); val o = reader.of(a) ?: ""; val x = b.split(' '); val y = o.split(' '); val bad = x.indices.count { same(x[it]) != same(y.getOrElse(it) { "" }) }; words += x.size; wrong += bad; if (bad > 0) say += "$a => $o, not $b" }
        println("$wrong of $words words wrong\n${say.joinToString("\n")}"); assertTrue("$wrong of $words", wrong * 10 <= words)
    }
    /** Nobody should have to swap the direction for a chat message, and an English sentence must never be taken for Malayalam. */
    @Test fun whichWayItGoes() {
        assertTrue("before the words are loaded it does not guess", !reader.sure("evide pokunnu")); reader.load(); val both = Both(Lang.En, Lang.Ml)
        for (l in javaClass.getResource("/chat.tsv")!!.readText().trim().lines().map { it.substringBefore('\t') }) assertTrue(l, reader.sure(l))
        val english = listOf("where is the bus stop", "please send me the bill", "ok", "thanks", "I will come tomorrow at ten", "room rent", "no problem", "good morning", "call me", "water", "price", "Infopark", "xyzzy qwrt", "how much", "two tickets to Kochi", "my name is Rahul", "one more", "auto", "current bill", "rent advance", "late", "vegetarian food", "I am in the hostel", "Kakkanad", "deposit", "", "12", "👍")
        println("taken for Malayalam by mistake: ${english.filter(reader::sure)}"); assertTrue(english.count(reader::sure) == 0)
        for (l in listOf("evide pokunnu" to Lang.En, "where are you going" to Lang.Ml)) assertEquals(l.first, l.second, Way().of(l.first, both, reader.sure(l.first))); assertEquals(Lang.Hi, Way().of("njan varam", Both(Lang.Ml, Lang.Hi), true))
        val way = Way(); way.turn("evide", "", Lang.En, both); assertEquals("the swap button has the last word", Lang.Ml, way.of("evide pokunnu", both, true))
    }
    @Test fun englishStaysEnglish() { for (t in listOf("where is the bus stop", "please send me the bill", "ok", "12345", "")) assertNull(t, reader.of(t)) }
    @Test fun aNameIsSpelled() { assertEquals("അഖിൽ", Reader.spell("akhil")); assertEquals("രമ്യ", Reader.spell("ramya")); assertEquals("കൊച്ചി", Reader.spell("kocchi")) }
}
