package io.github.subhadeeproy3902.speakforme.core

/**
 * People do not speak full stops. "നാളെ മുതൽ പറ്റില്ല മെസ്സിലെ ഭക്ഷണം വേണോ" is "not from tomorrow. Do you want food?", and taken as one sentence it became
 * "do not want food from tomorrow". In Malayalam, Bengali and Hindi the verb comes last, so a finished verb with another finished sentence after it is an end.
 * Short sentences are also translated sooner, and what was translated once does not have to be done again when more is said.
 */
internal object Clauses {
    private const val W = """[\p{L}\p{M}]"""
    // Words that are certainly the end of a sentence, and those that are only when there is a pause after them.
    private val mlEnd = Regex("""(?:$W*(?:ില്ല|ിക്കണം|ുക്കണം|യ്യണം|യ്ക്കണം|ക്കണം|വരണം|തരണം|പോകണം|പോണം|പറയണം|അറിയണം|ങ്ങണം|കാണണം|ുന്നു|ുന്നുണ്ട്|ിട്ടുണ്ട്|ുകയാണ്|ട്ടെ|രുത്|ക്കോളൂ|ക്കോളാം)|ഇല്ല|വേണം|വേണ്ട|വേണോ|ഉണ്ടോ|ആണോ|അല്ല|അല്ലേ|ഇല്ലേ|മതി|പറ്റില്ല|പറ്റുമോ|$W+(?:ാണോ|ുണ്ടോ|ില്ലേ|ാമോ))""")
    private val mlMaybe = Regex("""$W*(?:ണ്ട്|ാണ്|വരും|പോകും|തരും|ക്കും|യ്യും|റയും|ാകും|ക്കാം|യ്യാം|വരാം|പോകാം|തരാം|റയാം|ാകാം|ക്കൂ|യ്യൂ|വരൂ|തരൂ|റയൂ|ക്കോ|ിൽക്ക്|ിരിക്ക്|ൊടുക്ക്)|വാ|ശരി""")
    /** "Shall we go?" and "I will take care of it": complete, whatever follows. */
    private val mlSure = Regex("""$W{2,}(?:ാലോ|ക്കോളാം|്തോളാം|ന്നോളാം)""")
    /** What people hang on at the end without meaning anything. */
    private val filler = Regex("""[ ,]+(?:ആ|ഉം|ഹാ|അ)[.?!]?$""")
    private val bnListen = Regex("""(?:(?:আর|আচ্ছা|ভাই|এই) )?(?:শোন|শোনো|শুনুন)""")
    private val bnIll = Regex("""(?:.* )?(?:পেট|শরীর|মন|গলা) খারাপ|(?:.* )?(?:জ্বর|মাথাব্যথা|ব্যথা)""")
    /** After a verb, these begin something new, with or without a pause. */
    private val mlNew = Regex("""^(?:അതിനു? |അതിന് |അത് |ഇത് |ഞാൻ |നീ |നിങ്ങൾ |നീയും |നിങ്ങളും |എല്ലാവരും |അവർ |അവൻ |അവൾ |ഞങ്ങൾ |നമുക്ക് |എനിക്ക് |എന്നെ |അപ്പോൾ |പിന്നെ |ഇനി |ഇല്ലെങ്കിൽ |അല്ലെങ്കിൽ |പക്ഷേ |പക്ഷെ )""")
    private val mlOn = Regex("""^(?:എന്ന|എന്നു|എന്നാ|എന്നോ|എന്നി|എങ്കി|കേട്ടോ|ട്ടോ|അല്ലേ|അല്ലെ|അല്ലോ|മുമ്പ|മുൻപ|വരെ|വഴി|പോലെ|തോന്നുന്ന|ആയിരുന്ന|ആണ്|ആയി|ചേട്ടാ|ചേച്ചി|സാർ|മോനേ|ഡാ|എടാ|കാര്യം|സമയ|ദിവസ)""")
    private val bnEnd = Regex("""$W*(?:বে|বেন|চ্ছি|চ্ছে|চ্ছেন|েছি|েছে|েছেন|লাম|লেন|েছিল|েছিলাম|ব|বো|দিন|নিন|যান|আসুন|বলুন|করুন|দাও|নাও|যাও)|না|নেই|নয়|আছে|আছি|চাই|লাগবে|খাই|যাই|করি|জানি|পারি|পারছি|নিই|দিই|থাকি|ছিল|ঠিক আছে|হয়""")
    private val bnNot = setOf("কাছে", "গাছে", "মাছে", "পিছে", "তবে", "কবে", "সবে", "যবে", "সব", "খুব", "আর", "কলাম", "হিসেবে", "হিসাবে", "ভাবে", "কীভাবে", "এভাবে", "সেভাবে", "অভাব")
    /** Finished verbs after which something new begins even without a pause: "I will be late the train arrives at eleven". Not those of saying and thinking: "I heard he will come" is one sentence. */
    private val bnSure = Regex("""(?!বল|ভাব|ভেব|শুন|জান|দেখ|মনে|হচ্ছে)$W{2,}(?:বে|বেন|চ্ছি|চ্ছে|চ্ছেন|েছি|েছে|েছেন|লাম|লেন)|আসব|যাব|দেব|নেব|করব|থাকব|খাব|আনব|পারব|গেছে|গেছি|গেছেন|আছে|নেই|চাই|লাগবে|হবে""")
    private val mlTime = Regex("""^(?:നാളെ|ഇന്ന്|ഇനി|പിന്നെ|അടുത്ത|മറ്റന്നാൾ)(?!$W)""")
    private val hiEnd = Regex("""(?:है|हैं|हूँ|हूं|था|थी|थे|नहीं|दो|दीजिए|दीजिये|लो|लीजिए|चाहिए|$W+(?:[ूऊ][ँं]ग[ाी]|ेगा|ेगी|ेंगे|ोगे|ोगी|िए|िये))""")
    /** "If", "when", "who", "that": the sentence goes on, whatever its verb says. */
    private val open = mapOf(Lang.Ml to Regex("""(?!)"""), Lang.Bn to Regex("""(?<!$W)(?:যদি|যে|যা|যারা|যখন|যেখানে|যেহেতু|যত|যতক্ষণ|যেটা|যেমন)(?!$W)"""), Lang.Hi to Regex("""(?<!$W)(?:अगर|यदि|जो|जब|जिस|जहाँ|जहां|जितना|क्योंकि|कि)(?!$W)"""))
    private val on = mapOf(Lang.Ml to mlOn, Lang.Bn to Regex("""^(?:না|কি|নাকি|তো|যে|বলে|কিনা|আর কি|যদি|কারণ|যখন|মানে|হলে|হয়|হয়|পর্যন্ত|বলল|বলেছে|বলেছেন|বললেন|আর|কিন্তু|তাই|বলছে|বলছেন)(?!$W)"""), Lang.Hi to Regex("""^(?:कि|तो|न|ना|या|अगर|क्योंकि|जब|नहीं)(?!$W)"""))

    private fun last(t: String) = t.trimEnd(' ', ',').substringAfterLast(' ')
    private fun ends(t: String, l: Lang, pause: Boolean): Boolean { val w = last(t); return when (l) { Lang.Ml -> mlEnd.matches(w) || (pause && mlMaybe.matches(w)); Lang.Bn -> pause && w !in bnNot && bnEnd.matches(w); Lang.Hi -> pause && hiEnd.matches(w); Lang.En -> false } }
    private fun whole(t: String, l: Lang): Boolean { val w = last(t.trimEnd('.', '?', '!', '।', ' ')); return when (l) { Lang.Ml -> mlEnd.matches(w) || mlMaybe.matches(w) || w.endsWith("രൂപ"); Lang.Bn -> w !in bnNot && bnEnd.matches(w); Lang.Hi -> hiEnd.matches(w); Lang.En -> false } }

    /** Does it end with a finished verb? Then nothing more has to come. The model that listens for the end of a sentence was never taught Malayalam, but there the verb always comes last. */
    fun complete(text: String, l: Lang): Boolean = whole(if (l == Lang.Ml) filler.replace(text.trim(), "") else text.trim(), l)

    /** The parts of one sentence that are sentences themselves. */
    fun cut(text: String, l: Lang): List<String> {
        if (l == Lang.En || text.length < 12) return listOf(text)
        val out = ArrayList<String>(); var from = 0; var i = text.indexOf(' ')
        while (i > 0) {
            val a = text.substring(from, i).trim(); val b = text.substring(i + 1).trim(); val pause = a.endsWith(',')
            val new = when (l) { Lang.Ml -> last(a) == "മാത്രം" && mlTime.containsMatchIn(b) || mlSure.matches(last(a))
                Lang.Bn -> b.count { it == ' ' } >= 2 && (bnListen.matches(a) || bnIll.matches(a) || a.count { it == ' ' } >= 2 && (last(a) !in bnNot && bnSure.matches(last(a)) || last(a) == "না" && last(a.removeSuffix("না").trim()).let { it !in bnNot && bnSure.matches(it) || it == "হচ্ছে" && "মনে হচ্ছে" !in a }))
                else -> false }
            if (a.length >= 3 && b.contains(' ') && (new || ends(a, l, pause || l == Lang.Ml && mlNew.containsMatchIn(b))) && !open.getValue(l).containsMatchIn(a) && !on.getValue(l).containsMatchIn(b) && rest(b, l)) { out += a.trimEnd(',', ' '); from = i + 1 }
            i = text.indexOf(' ', i + 1)
        }
        out += text.substring(from).trim(); return out
    }
    /** What comes after must be able to stand alone too: "I will go, to the shop" stays together. */
    private fun rest(b: String, l: Lang): Boolean = whole(if (l == Lang.Ml) filler.replace(b, "") else b, l) || b.split(',').dropLast(1).any { it.trim().contains(' ') && whole(it, l) }
}
