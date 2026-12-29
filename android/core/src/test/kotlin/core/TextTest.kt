package io.github.subhadeeproy3902.speakforme.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {
    @Test fun whoseLanguage() {
        for (a in Lang.entries) for (b in Lang.entries) if (a != b) { val x = Both(a, b)
            assertEquals(Who.Me, x.who(a)); assertEquals(Who.Them, x.who(b)); assertEquals(b, x.into(Who.Me)); assertEquals(a, x.into(Who.Them)); assertEquals(Both(b, a), x.mine(b)); assertEquals(Both(b, a), x.theirs(a))
            for (c in Lang.entries) { assertTrue(x.mine(c).let { it.mine == c && it.theirs != c }); assertTrue(x.theirs(c).let { it.theirs == c && it.mine != c }) }
            for (t in listOf(a, b)) { val g = Live.guide(t, x); assertTrue(g, a.english in g && b.english in g); for (c in Lang.entries) if (c !in x && Lang.Ml !in x && c != Lang.En) assertTrue(g, c.english !in g) }
        }
        fun Both.whose(t: String, called: Lang?) = lang(t, called)?.let { who(it) }
        Both(Lang.En, Lang.Ml).let { assertEquals(Who.Me, it.whose("ভালো আছি", Lang.Ml)); assertEquals(Who.Me, it.whose("Can I come", Lang.Ml)); assertEquals(Who.Me, it.whose("Hello", null)); assertEquals(null, it.whose("வணக்கம்", null)); assertEquals(Who.Them, it.whose("௨", Lang.Ml)) }
        Both(Lang.Bn, Lang.Ml).let { assertEquals(Who.Them, it.whose("evide", Lang.Ml)); assertEquals(Who.Me, it.whose("Hello", null)) }
        Both(Lang.En, Lang.Bn).let { assertEquals(Who.Them, it.whose("कल आऊँगा", Lang.Hi)); assertEquals(Who.Me, it.whose("Can I come and", Lang.Bn)) }
        Both(Lang.Bn, Lang.Hi).let { assertEquals(null, it.whose("okay", Lang.En)); assertEquals(Who.Me, it.whose("আসব", Lang.Hi)) }
        // One word for tomorrow and yesterday
        Both(Lang.Bn, Lang.Hi).let { assertTrue("always say just কাল" in Live.guide(Lang.Bn, it)); assertTrue("always say just कल" in Live.guide(Lang.Hi, it)) }; Both(Lang.En, Lang.Hi).let { assertTrue("wait for the verb" in Live.guide(Lang.En, it)); assertTrue("कल" !in Live.guide(Lang.Hi, it)) }
    }
    @Test fun phrasesForEveryLanguage() {
        for (l in Lang.entries) { val all = Phrases.to(l); assertEquals(all.size, all.map { it.ml + it.en }.toSet().size); for (o in Lang.entries) if (o != l) assertTrue("$l", all.none { o.english in it.en && "Do you know" !in it.en }); assertTrue(all.any { l.english in it.en })
            for (p in all) for (x in Lang.entries) assertEquals(p.en, x, Lang.ofScript(p.said(x))) }
        assertEquals("কাল", Phrase(Phrase.Group.Mine, "tomorrow", "tomorrow", "tomorrow", "কাল", own = true).said(Lang.Bn))
    }
    @Test fun spokenNumbersBecomeDigits() {
        val cases = mapOf(
            "പതിനൊന്ന്" to "11", "പന്ത്രണ്ട്" to "12", "പതിമൂന്ന്" to "13", "പതിനാല്" to "14", "പതിനഞ്ച്" to "15", "പതിനാറ്" to "16", "പതിനേഴ്" to "17", "പതിനെട്ട്" to "18", "പത്തൊമ്പത്" to "19", "പത്തൊൻപത്" to "19",
            "ഇരുപത്" to "20", "ഇരുപത്തിയൊന്ന്" to "21", "ഇരുപത്തൊന്ന്" to "21", "ഇരുപത്തിരണ്ട്" to "22", "ഇരുപത്തിയഞ്ച്" to "25", "ഇരുപത്തഞ്ച്" to "25", "ഇരുപത്തിയാറ്" to "26", "ഇരുപത്തിയേഴ്" to "27", "ഇരുപത്തെട്ട്" to "28", "ഇരുപത്തിയൊമ്പത്" to "29",
            "മുപ്പത്" to "30", "മുപ്പത്തിമൂന്ന്" to "33", "നാൽപ്പത്" to "40", "നാൽപത്" to "40", "നാല്പത്തിനാല്" to "44", "അമ്പത്" to "50", "അൻപത്" to "50", "അറുപത്" to "60", "എഴുപത്തിയഞ്ച്" to "75", "എൺപത്" to "80", "തൊണ്ണൂറ്" to "90", "തൊണ്ണൂറ്റിയഞ്ച്" to "95", "തൊണ്ണൂറ്റൊമ്പത്" to "99",
            "നൂറ്" to "100", "നൂറ്റിയൊന്ന്" to "101", "നൂറ്റിപ്പത്ത്" to "110", "നൂറ്റിപ്പന്ത്രണ്ട്" to "112", "നൂറ്റിയിരുപത്" to "120", "നൂറ്റിരുപത്" to "120", "നൂറ്റമ്പത്" to "150", "നൂറ്റി അമ്പത്" to "150", "നൂറ്റിയമ്പത്" to "150", "നൂറ്റി ഇരുപത്തിയഞ്ച്" to "125",
            "ഇരുനൂറ്" to "200", "ഇരുനൂറ്റി നാൽപ്പത്" to "240", "ഇരുനൂറ്റമ്പത്" to "250", "മുന്നൂറ്" to "300", "മുന്നൂറ്റമ്പത്" to "350", "നാനൂറ്" to "400", "നാന്നൂറ്റമ്പത്" to "450", "അഞ്ഞൂറ്" to "500", "അഞ്ഞൂറ്റി അമ്പത്" to "550", "അറുനൂറ്" to "600", "എഴുന്നൂറ്റമ്പത്" to "750", "എണ്ണൂറ്" to "800", "തൊള്ളായിരം" to "900", "തൊള്ളായിരത്തി അമ്പത്" to "950",
            "ആയിരം" to "1000", "ആയിരത്തി ഇരുനൂറ്" to "1200", "ആയിരത്തിയഞ്ഞൂറ്" to "1500", "ആയിരത്തി അഞ്ഞൂറ്" to "1500", "രണ്ടായിരം" to "2000", "മൂവായിരം" to "3000", "മൂവായിരത്തി അഞ്ഞൂറ്" to "3500", "നാലായിരം" to "4000", "അയ്യായിരം" to "5000", "ആറായിരം" to "6000", "ഏഴായിരം" to "7000", "എണ്ണായിരം" to "8000", "ഒമ്പതിനായിരം" to "9000", "പതിനായിരം" to "10000", "പന്ത്രണ്ടായിരം" to "12000", "പതിനയ്യായിരം" to "15000", "ഇരുപതിനായിരം" to "20000", "ഇരുപത്തയ്യായിരം" to "25000", "ഇരുപത്തിയയ്യായിരം" to "25000", "അമ്പതിനായിരം" to "50000",
            "ഒരു ലക്ഷം" to "100000", "രണ്ട് ലക്ഷം" to "200000", "ഒരു ലക്ഷത്തി ഇരുപതിനായിരം" to "120000", "രണ്ട് കോടി" to "20000000", "ഒന്നര" to "1.5",
        )
        val wrong = cases.mapNotNull { (w, want) -> MlNumbers.toDigits(w).takeIf { it != want }?.let { "$w wanted $want got $it" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun numbersInsideSentences() {
        assertEquals("ഇത് 150 രൂപയാണ്.", MlNumbers.toDigits("ഇത് നൂറ്റമ്പത് രൂപയാണ്."))
        assertEquals("വാടക മാസം 8000 രൂപയാണ്", MlNumbers.toDigits("വാടക മാസം എണ്ണായിരം രൂപയാണ്"))
        assertEquals("വില 150 ആണ്", MlNumbers.toDigits("വില നൂറ്റമ്പതാണ്"))
        assertEquals("ഒരു കിലോ അരി 60 രൂപ, രണ്ട് കിലോ 120 രൂപ", MlNumbers.toDigits("ഒരു കിലോ അരി അറുപത് രൂപ, രണ്ട് കിലോ നൂറ്റിയിരുപത് രൂപ"))
        for (same in listOf("ഒന്നും വേണ്ട", "അഞ്ച് മിനിറ്റ്", "ആറാം നിലയിൽ", "ആറ് കടന്നു", "ആയിരക്കണക്കിന് ആളുകൾ", "പത്ത് രൂപ", "ഒരു ചായ", "മഴ വരുന്നുണ്ട്", "കുട എടുത്തോ?")) assertEquals(same, MlNumbers.toDigits(same))
    }

    @Test fun manglishLooksLikeChat() {
        assertEquals("Mazha varunnundu. Kuda eduttho?", Manglish.of("മഴ വരുന്നുണ്ട്. കുട എടുത്തോ?"))
        assertEquals("Irunootti naalpathu roopa", Manglish.of("ഇരുനൂറ്റി നാൽപ്പത് രൂപ"))
        assertEquals("Evide pokunnu?", Manglish.of("എവിടെ പോകുന്നു?"))
        assertEquals("Enikku manassilaayilla", Manglish.of("എനിക്ക് മനസ്സിലായില്ല"))
        assertEquals("Ente peru Raahul", Manglish.of("എന്റെ പേര് Raahul"))
        assertEquals("Naale kaanaam", Manglish.of("നാളെ കാണാം"))
    }

    @Test fun pricesAreFound() {
        assertEquals(listOf("₹240"), Money.find("That will be 240 rupees.").map { it.rupees })
        assertEquals(listOf("₹240"), Money.find("Two hundred and forty rupees").map { it.rupees })
        assertEquals(listOf("₹1,25,000"), Money.find("The deposit is Rs. 125000 in total").map { it.rupees })
        assertEquals(listOf("₹1,500", "₹2,000"), Money.find("₹1,500 now, two thousand rupees later").map { it.rupees })
        assertEquals(listOf("₹40"), Money.find("यह 40 रुपये है").map { it.rupees })
        assertEquals(listOf("₹150"), Money.find("দাম ১৫০ টাকা").map { it.rupees })
        assertEquals(emptyList<Money.Price>(), Money.find("Come at 5 with 3 friends"))
        val t = "It costs two hundred rupees today"
        Money.find(t).single().let { assertEquals("two hundred rupees", t.substring(it.from, it.to)) }
    }

    @Test fun languages() {
        assertEquals(Lang.Ml, Lang.ofScript("എവിടെ bus?")); assertEquals(Lang.En, Lang.ofScript("Where is the bus")); assertEquals(Lang.Bn, Lang.ofScript("বাস কোথায়")); assertEquals(Lang.Hi, Lang.ofScript("बस कहाँ है"))
        assertNull(Lang.ofScript("240")); assertEquals(Lang.Ml, Lang.of("ml-IN")); assertNull(Lang.of("ta"))
    }
}
