package io.github.subhadeeproy3902.speakforme.core

/**
 * Translates text without the internet. The engine is small and sometimes wrong, so it is surrounded by care:
 * sentences checked by hand come first, every translation is read backwards to see if it still means the same,
 * numbers must survive, rude words are never spoken, and "you" is always the polite one.
 * `bridge` is the big translator between all four languages; without it the small ones do what they can, by way of English.
 */
class Words(private val bridge: (Lang, Lang) -> Bridge? = { _, _ -> null }, private val engine: (Lang, Lang) -> Engine?) {
    data class Out(val text: String, /** False: show it, but do not say it without asking. */ val sure: Boolean)

    fun translate(text: String, from: Lang, to: Lang): Out? {
        val t = text.trim(); if (t.isEmpty() || from == to) return Out(t, true)
        known(t, from)?.let { return Out(it.text(to), true) }
        bridge(from, to)?.let { b -> val all = sentences(Care.plain(text), from).map { big(it, from, to, b) }; return Out(all.joinToString(" ") { it.text }.trim(), all.all { it.sure }) }
        if (from != Lang.En && to != Lang.En) { val a = translate(t, from, Lang.En) ?: return null; val b = translate(a.text, Lang.En, to) ?: return null; return Out(b.text, a.sure && b.sure) }
        val there = engine(from, to) ?: return null; val back = engine(to, from)
        val parts = split(prepare(t, from)).map { p -> known(p, from)?.let { Out(it.text(to), true) } ?: one(p, to, there, back) }
        return Out(parts.joinToString(" ") { it.text }.trim(), parts.all { it.sure })
    }

    /** One sentence through the big translator. Whom it calls ("brother, ...") is taken out first and said in front. */
    private fun big(text: String, from: Lang, to: Lang, there: Bridge): Out {
        known(text, from)?.let { return Out(it.text(to), true) }
        val (rest, call) = Care.calling(text, from, to); if (rest.none { it.isLetterOrDigit() }) return Out(call ?: "", true)
        if (call != null) known(rest, from)?.let { return Out("$call, ${it.text(to)}", true) }
        val (plain, back) = Care.stand(rest, from, to); val ready = prepare(plain, from, big = true)
        val parts = split(ready).flatMap { r -> if (there.fits(r, from, to)) listOf(r) else halves(r) { h -> there.fits(h, from, to) } }.map { over(it, from, to, there) }
        val out = back(parts.joinToString(" ") { it.text }.trim()); return Out(if (call == null || out.isEmpty()) out else "$call, " + if (to == Lang.En && latin(out).firstOrNull().let { it in small && it != "i" && it != "i'm" }) out.replaceFirstChar { it.lowercase() } else out, parts.all { it.sure })
    }
    private fun over(text: String, from: Lang, to: Lang, there: Bridge): Out {
        fun best(t: String) = there.translate(t, from, to, 4).filter { !rude(it.second) }.map { Triple(it.first, it.second, same(text, from, it.second, to)) }.maxByOrNull { it.first - (if (it.third) 0f else 2f) - if (kept(text, it.second)) 0f else .5f }
        var b = best(text) ?: return Out("", false)
        // A number got lost or became another one. With digits it nearly always works.
        if (!b.third) { val d = Numbers.digits(text, from); if (d != text) best(d)?.let { if (it.third) b = it } }
        val out = Care.after(b.second); return Out(if (to == Lang.Ml) polite(out) else out, b.third && b.first > -1.1f && kept(text, b.second))
    }
    private fun one(text: String, to: Lang, there: Engine, back: Engine?): Out {
        val all = there.translate(text, 5, 5).map { (s, t) -> Triple(s, t.trim(), if (back == null || t.isBlank()) -1f else back.score(t, text)) }
        val best = all.filter { !rude(it.second) }.maxByOrNull { it.first + .5f * it.third - if (kept(text, it.second)) 0f else 1.5f } ?: return Out("", false)
        val sure = best.third > -2.2f && best.first > -1.6f && kept(text, best.second)
        return Out(if (to == Lang.Ml) polite(best.second) else best.second, sure)
    }

    companion object {
        private val question = mapOf(
            Lang.En to Regex("""^(what|where|when|why|how|who|whom|whose|which|is|are|am|was|were|do|does|did|can|could|will|would|shall|should|may|have|has|had)\b""", RegexOption.IGNORE_CASE),
            Lang.Hi to Regex("""(^|\s)(क्या|कहाँ|कहां|कब|कैसे|कैसा|कैसी|कितना|कितने|कितनी|कौन|कौनसा|क्यों|किस|किसका)(\s|$)"""),
            Lang.Bn to Regex("""(^|\s)(কি|কী|কোথায়|কখন|কবে|কেমন|কত|কতটা|কে|কেন|কোন|কীভাবে|কার)(\s|$)"""),
            Lang.Ml to Regex("""(^|\s)(എന്ത|എന്താ|എന്ത്|എവിടെ|എവിടന്ന|എപ്പോ|എങ്ങനെ|എങ്ങോട്ട|എത്ര|ആര്|ആരാ|ഏത്|ഏതാ|എന്തിന|എന്തുകൊണ്ട)|(ോ|ല്ലേ)$"""),
        )
        private val rudeWords = listOf("പൂറ", "കുണ്ണ", "മൈര", "തായോളി", "പുണ്ട", "കൂത്തിച്ചി", "ഊമ്പ")
        fun rude(t: String) = t.split(' ', ',', '.', '?', '!').any { w -> rudeWords.any { w.startsWith(it) } }

        /** "You" has a rude and a polite form. Verbs do not change, so the words can simply be swapped. */
        private val you = mapOf("നീ" to "നിങ്ങൾ", "നിന്റെ" to "നിങ്ങളുടെ", "നിനക്ക്" to "നിങ്ങൾക്ക്", "നിന്നെ" to "നിങ്ങളെ", "നിന്നോട്" to "നിങ്ങളോട്", "താങ്കൾ" to "നിങ്ങൾ", "താങ്കളുടെ" to "നിങ്ങളുടെ", "താങ്കൾക്ക്" to "നിങ്ങൾക്ക്")
        fun polite(t: String) = Regex("""[\u0D00-\u0D7F]+""").replace(t) { you[it.value] ?: it.value }

        /** Are the numbers the same before and after? */
        internal fun same(a: String, from: Lang, b: String, to: Lang) = Numbers.of(a, from) == Numbers.of(b, to)
        /** Numbers, days and "not" must still be there after translating: these are the mistakes that hurt. */
        fun kept(from: String, to: String): Boolean {
            val n = numbers(to); if (!numbers(from).all { it.length < 3 || it in n }) return false
            for ((en, ml) in days) if (en.containsMatchIn(from) && !ml.containsMatchIn(to) && Lang.ofScript(to) == Lang.Ml || ml.containsMatchIn(from) && !en.containsMatchIn(to) && Lang.ofScript(to) == Lang.En) return false
            return !(noEn.containsMatchIn(from) && Lang.ofScript(to) == Lang.Ml && !noMl.containsMatchIn(to) || noMl.containsMatchIn(from) && Lang.ofScript(to) == Lang.En && !noEn.containsMatchIn(to))
        }
        private val days = listOf(Regex("""\btomorrow\b""", RegexOption.IGNORE_CASE) to Regex("(^|\\s)നാള"), Regex("""\b(yesterday|last night)\b""", RegexOption.IGNORE_CASE) to Regex("(^|\\s)ഇന്നല"), Regex("""\b(today|tonight|this (morning|evening|afternoon))\b""", RegexOption.IGNORE_CASE) to Regex("(^|\\s)ഇന്ന"))
        private val noEn = Regex("""\b(no|not|never|nothing|none|nobody|without|cannot|cant|dont|doesnt|didnt|wont|isnt|arent)\b|n['’]t\b""", RegexOption.IGNORE_CASE)
        private val noMl = Regex("(ി|ൂ|ു|ാ|യ|െ)ല്ല(?!േ)(\\s|[.,!?]|$)|(^|\\s)(ഇല്ല|അല്ല)(?!േ)|വേണ്ട(?!ി|ത)|രുത്|ാതെ(\\s|[.,!?]|$)|(?<!^ക)(?<!\\sക)ാത്ത")
        private fun numbers(t: String) = Regex("""[0-9०-९০-৯][0-9०-९০-৯,]*""").findAll(t).map { m -> m.value.filter { it != ',' }.map { if (it in '०'..'९') '0' + (it - '०') else if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("") }.sorted().toList()

        /** Speech has no full stops, but the engine was taught with them and does better when they are there. */
        fun prepare(text: String, from: Lang, big: Boolean = false): String {
            var t = text.trim().replace(Regex("""\s+"""), " ")
            if (from == Lang.Ml) { t = MlNumbers.toDigits(tidy(t)); if (!big) t = Regex("""[\u0D00-\u0D7F]+""").replace(t) { if (it.value == "കറന്റ്" || it.value == "കറണ്ട്") "വൈദ്യുതി" else it.value } }
            if (big) t = Care.before(t, from).let { if (from == Lang.Ml) it else Numbers.digits(it, from, 10.5) }
            if (from == Lang.En) { t = t.replaceFirstChar { it.uppercase() }; if (!big) t = Regex("""(?<!ceiling )(?<!table )(?<!a big )\bfan\b""", RegexOption.IGNORE_CASE).replace(t, "ceiling fan") }
            if (t.last() !in ".?!।…") t += if (question.getValue(from).containsMatchIn(t) && !(from == Lang.Ml && Care.order(t))) "?" else if (from == Lang.Hi || from == Lang.Bn) "।" else "."
            return t
        }
        private fun split(t: String): List<String> {
            val out = ArrayList<String>(); for (s in t.split(Regex("""(?<=[.?!।…])\s+|\n+""")).map { it.trim() }.filter { it.isNotEmpty() }) if (out.isNotEmpty() && title.containsMatchIn(out.last())) out[out.size - 1] += " $s" else out += s
            return out
        }
        private val title = Regex("""(^|\s)(Rs|Mr|Mrs|Ms|Dr|St|Sr|Jr|No)\.$""")

        /** The sentences of a text, one by one. */
        fun sentences(t: String, l: Lang? = null) = split(t.trim()).flatMap { if (l == null) listOf(it) else Clauses.cut(it, l) }
        /** Too long for the translator: cut at the comma or the space nearest to the middle, until it fits. */
        internal fun halves(t: String, fits: (String) -> Boolean): List<String> {
            if (fits(t) || t.length < 20) return listOf(t)
            val mid = t.length / 2; val at = t.indices.filter { t[it] == ',' && it in t.length / 5..t.length * 4 / 5 }.minByOrNull { kotlin.math.abs(it - mid) }?.plus(1) ?: t.indices.filter { t[it] == ' ' }.minByOrNull { kotlin.math.abs(it - mid) } ?: mid
            return halves(t.substring(0, at).trim(), fits) + halves(t.substring(at).trim(), fits)
        }
        /** Old and new ways to write the same Malayalam letters become one. */
        fun tidy(t: String): String { var s = t; for ((a, b) in listOf("ന്\u200D" to "ൻ", "ര്\u200D" to "ർ", "ല്\u200D" to "ൽ", "ള്\u200D" to "ൾ", "ണ്\u200D" to "ൺ", "ക്\u200D" to "ൿ")) s = s.replace(a, b); return s.replace("\u200D", "").replace("\u200C", "") }
        private fun key(t: String) = tidy(t).lowercase().filter { it.isLetterOrDigit() || it == ' ' || it.category in setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK) }.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

        /** Things people in Kerala say all day long, which small engines like to get wrong. */
        private val heard = listOf(
            "ചില്ലറ ഉണ്ടോ" to Triple("Do you have change?", "क्या छुट्टे हैं?", "খুচরো আছে?"),
            "കുട എടുത്തോ" to Triple("Did you take an umbrella?", "छाता लिया?", "ছাতা নিয়েছেন?"),
            "എരിവ് കുറച്ച് മതിയോ" to Triple("Do you want it less spicy?", "मिर्च कम चाहिए?", "ঝাল কম দেব?"),
            "എവിടെ പോകണം" to Triple("Where do you want to go?", "कहाँ जाना है?", "কোথায় যাবেন?"),
            "എവിടെയാ പോകേണ്ടത്" to Triple("Where do you want to go?", "कहाँ जाना है?", "কোথায় যাবেন?"),
            "എന്താ വേണ്ടത്" to Triple("What do you need?", "क्या चाहिए?", "কী লাগবে?"),
            "എന്ത് വേണം" to Triple("What do you need?", "क्या चाहिए?", "কী লাগবে?"),
            "എത്ര വേണം" to Triple("How much do you want?", "कितना चाहिए?", "কতটা লাগবে?"),
            "കഴിച്ചോ" to Triple("Have you eaten?", "खाना खाया?", "খেয়েছেন?"),
            "ഊണ് കഴിച്ചോ" to Triple("Have you had lunch?", "दोपहर का खाना खाया?", "দুপুরের খাবার খেয়েছেন?"),
            "നാട്ടിൽ എവിടെയാ" to Triple("Where are you from?", "आप कहाँ से हैं?", "আপনার বাড়ি কোথায়?"),
            "പേരെന്താ" to Triple("What is your name?", "आपका नाम क्या है?", "আপনার নাম কী?"),
            "മലയാളം അറിയാമോ" to Triple("Do you know Malayalam?", "क्या आपको मलयालम आती है?", "আপনি মালয়ালম জানেন?"),
            "കുഴപ്പമില്ല" to Triple("No problem.", "कोई बात नहीं।", "কোনো সমস্যা নেই।"),
            "സാരമില്ല" to Triple("It's okay.", "कोई बात नहीं।", "ঠিক আছে, অসুবিধা নেই।"),
            "വേണ്ട" to Triple("No, not needed.", "नहीं चाहिए।", "লাগবে না।"),
            "മതി" to Triple("That's enough.", "बस, काफ़ी है।", "হয়েছে, যথেষ্ট।"),
            "ഉണ്ട്" to Triple("Yes, there is.", "हाँ, है।", "হ্যাঁ, আছে।"),
            "ഇരിക്കൂ" to Triple("Please sit.", "बैठिए।", "বসুন।"),
            "വരൂ" to Triple("Please come.", "आइए।", "আসুন।"),
            "പാർസൽ ആണോ" to Triple("Is it to take away?", "पैक करना है?", "পার্সেল হবে?"),
            "കവർ വേണോ" to Triple("Do you need a bag?", "थैली चाहिए?", "ব্যাগ লাগবে?"),
            "കറന്റ് പോയി" to Triple("The power went out.", "बिजली चली गई।", "কারেন্ট চলে গেছে।"),
        ).map { (ml, t) -> Phrase(Phrase.Group.Talk, t.first, t.second, t.third, ml) }
        /** Own sentences where a mistake would be dangerous. */
        private val careful = listOf(
            Phrase(Phrase.Group.Help, "I am allergic to nuts", "मुझे मेवों से एलर्जी है", "আমার বাদামে অ্যালার্জি আছে", "എനിക്ക് അണ്ടിപ്പരിപ്പ് അലർജിയാണ്"),
            Phrase(Phrase.Group.Food, "Not too spicy please", "कम तीखा दीजिए", "ঝাল কম দেবেন", "എരിവ് കുറച്ച് മതി"), Phrase(Phrase.Group.Food, "Less spicy please", "तीखा कम", "ঝাল কম", "എരിവ് കുറച്ച് മതി"),
            Phrase(Phrase.Group.Help, "I am allergic to fish", "मुझे मछली से एलर्जी है", "আমার মাছে অ্যালার্জি আছে", "എനിക്ക് മീൻ അലർജിയാണ്"),
        )
        private val book: Map<Lang, Map<String, Phrase>> by lazy { Lang.entries.associateWith { l -> (Phrases.all + heard + careful).asReversed().associateBy { key(it.text(l)) } } }
        private val small = ("a an the i i'm you he she we they it it's me my your his her our is am are was were be been do does did don't have has had can can't could will would shall should may must not no yes " +
            "to of in on at for from with by near and or but if so how what where when why who which this that these those here there please want need much many more very let's").split(' ').toSet()
        private val common by lazy { small + Phrases.all.flatMap { p -> latin(p.en) }.filter { it.length > 1 } }
        private fun latin(t: String) = t.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }
        /** How many of the small words that hold an English sentence together are in it. */
        fun grammar(text: String) = latin(text.replace('’', '\'')).count { it in small }
        /** Is this English, and not Malayalam typed in English letters ("evide pokunnu")? */
        fun english(text: String): Boolean { val w = latin(text.replace('’', '\'')); return w.isNotEmpty() && w.count { it in common } * 2 >= w.size && (w.size == 1 || w.any { it in small }) }

        /** One of the small words that are only English: "the", "is". */ internal fun little(w: String) = w in small && w !in setOf("a", "an", "i", "in", "on", "no", "so", "me", "ma", "all", "are", "or", "any", "not", "ini")
        /** Is there anything that could translate this? `big`: the big translator is there. The small ones only know English and Malayalam. */
        fun canTry(from: Lang, to: Lang, big: Boolean) = big || setOf(from, to) == setOf(Lang.En, Lang.Ml)

        fun known(text: String, from: Lang): Phrase? = book.getValue(from)[key(text)]
    }
}

/** Which way typed text goes: into their language, or from theirs into yours. The letters tell most of it, and the swap button decides the rest. */
class Way {
    /** Their language comes in. */ private var reading = false
    /** You swapped it yourself, so letters that fit both ways do not swap it back. */ private var chosen = false

    /** Into which language this text goes. English letters may be Malayalam too ("evide pokunnu"), unless they plainly spell English. */
    fun of(text: String, both: Both, /** It is Malayalam in English letters, see [Reader.sure]. */ spelled: Boolean = false): Lang {
        val script = Lang.ofScript(text)
        if (spelled && !chosen) { reading = both.theirs == Lang.Ml; return if (reading) both.mine else both.theirs }
        if (script != null && script != Lang.En) both.who(script)?.let { val theirs = it == Who.Them; if (reading != theirs) chosen = false; reading = theirs }
        else if (script == Lang.En && both.theirs == Lang.En && !chosen) reading = true
        return if (reading && (script == both.theirs || chosen || !Words.english(text))) both.mine else both.theirs
    }
    /** The other way round. Gives the text to go on with: the translation becomes the text, as in other translators. Malayalam in English letters stays, because it was only taken for English. */
    fun turn(text: String, out: String, to: Lang, both: Both): String {
        reading = to == both.theirs; chosen = true
        return if (reading != (both.theirs == Lang.En) && Lang.ofScript(text) == Lang.En && !Words.english(text)) text else out
    }
    fun reset() { reading = false; chosen = false }
}
