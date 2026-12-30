package io.github.subhadeeproy3902.speakforme.core

/**
 * What the big translator reliably gets wrong in everyday talk, found by trying it, and how to say it so that it gets it right.
 * Each rule is about a kind of sentence (calling somebody, prices, times, polite requests), not about a single one.
 */
internal object Care {
    private const val W = """[\p{L}\p{M}]"""
    private fun word(t: String) = Regex("(?<!$W)(?:$t)(?!$W)", RegexOption.IGNORE_CASE)
    private fun by(ml: String, bn: String, hi: String, en: String) = mapOf(Lang.Ml to ml, Lang.Bn to bn, Lang.Hi to hi, Lang.En to en)

    /** Noise can be taken for one endless word or for the same word many times. Nobody says that, and it would keep the translator busy for seconds. */
    fun plain(text: String): String { val out = ArrayList<String>(); for (w in text.trim().split(Regex("\\s+"))) if (w.length <= 60 && !(out.size >= 3 && out.takeLast(3).all { it == w })) out += w; return out.joinToString(" ") }

    // ------------------------------------------------ calling somebody: "brother, ..."

    /** `names`: how people are called, by language. `said`: what to call them in each language. "দাদা" came out as "grandfather", "ചേട്ടാ" as "dude". */
    private class Call(val names: Map<Lang, String>, val said: Map<Lang, String>) { val find = names.mapValues { (_, t) -> Regex("(?:$t)", RegexOption.IGNORE_CASE) } }
    private val calls = listOf(
        Call(by("ചേട്ടാ|ചേട്ടായി|ഏട്ടാ|ഇക്കാ|ഇക്ക|അണ്ണാ|ചേട്ടൻ", "দাদা|দাদাভাই|ভাইয়া|ভাইয়া|ভাই|বড়দা", "भैया|भइया|भाई साहब|भाईसाहब|भाई", "brother|bro|bhaiya|chetta"), by("ചേട്ടാ", "দাদা", "भैया", "Brother")),
        Call(by("ചേച്ചി|ചേച്ചീ|ഇത്താ|ഇത്ത", "দিদি|দিদিভাই|আপু|আপা", "दीदी|बहनजी|बहन जी", "sister|chechi"), by("ചേച്ചി", "দিদি", "दीदी", "Sister")),
        Call(by("അങ്കിളേ|അങ്കിൾ|അമ്മാവാ", "কাকু|কাকা|আঙ্কেল|আংকেল|মামা", "अंकल|चाचा|चाचाजी|चाचा जी", "uncle"), by("അങ്കിൾ", "কাকু", "अंकल", "Uncle")),
        Call(by("ആന്റീ|ആന്റി|അമ്മായി", "কাকিমা|মাসি|মাসিমা|আন্টি", "आंटी|चाची|चाचीजी", "aunty|auntie|aunt"), by("ആന്റി", "কাকিমা", "आंटी", "Aunty")),
        Call(by("സാറേ|സാറെ|സാർ|സർ", "স্যার|সার", "सर|साहब|साहिब", "sir"), by("സാർ", "স্যার", "सर", "Sir")),
        Call(by("മാഡം|മേഡം", "ম্যাডাম|ম্যাম", "मैडम|मैम", "madam|ma'am|ma’am"), by("മാഡം", "ম্যাডাম", "मैडम", "Madam")),
        Call(by("മോനേ|മോനെ|കുഞ്ഞേ|മക്കളേ|മോളേ|മോളെ", "বাবা|সোনা", "बेटा|बेटी|बेटे", "son|dear"), by("മോനേ", "বাবা", "बेटा", "Dear")),
        Call(by("എടാ|എടാ മോനേ|ഡാ|അളിയാ|മച്ചാനേ|മച്ചാ|എടീ", "বন্ধু|দোস্ত|এই", "यार|दोस्त|अरे यार|अरे", "dude|buddy|mate|my friend|hey"), by("സുഹൃത്തേ", "আরে", "अरे", "Hey")),
    )
    /** These are only ever used to call somebody. The others may also be who the sentence is about, unless there is a pause after them. */
    private val always = Regex("ചേട്ടാ|ചേട്ടായി|ഏട്ടാ|ഇക്കാ|അണ്ണാ|ചേച്ചീ|ഇത്താ|അങ്കിളേ|അമ്മാവാ|ആന്റീ|സാറേ|സാറെ|മോനേ|കുഞ്ഞേ|മക്കളേ|മോളേ|എടാ|എടാ മോനേ|ഡാ|അളിയാ|മച്ചാനേ|മച്ചാ|എടീ|দাদা|ভাইয়া|ভাইয়া|দিদি|কাকু|স্যার|ম্যাডাম|भैया|भइया|भाई साहब|भाईसाहब|दीदी|अंकल|आंटी|सर|मैडम|यार|sir|madam|ma'am|ma’am|bro|dude|hey", RegexOption.IGNORE_CASE)

    /** Takes the calling out of a sentence: what is left, and what to call them in the other language. */
    fun calling(text: String, from: Lang, to: Lang): Pair<String, String?> {
        for (c in calls) {
            val n = c.find.getValue(from).pattern
            Regex("^\\s*($n)(\\s*[,!]\\s*|\\s+|\\s*[.!?।]*$)", RegexOption.IGNORE_CASE).find(text)?.let { m ->
                val rest = text.substring(m.range.last + 1).trim(); val pause = m.groupValues[2].any { it in ",!" }
                if (rest.isEmpty() || pause || (always.matches(m.groupValues[1]) && !person(rest, from))) return rest.replaceFirstChar { it.uppercase() } to c.said.getValue(to)
            }
            Regex("(\\s*,\\s*|\\s+)($n)\\s*([.!?।]*)$", RegexOption.IGNORE_CASE).find(text)?.let { m -> if (always.matches(m.groupValues[2]) || ',' in m.groupValues[1]) return (text.substring(0, m.range.first).trim() + m.groupValues[3]) to c.said.getValue(to) }
            Regex("(?<=$W)\\s*,?\\s+($n)\\s*,\\s*", RegexOption.IGNORE_CASE).find(text)?.let { m -> if (always.matches(m.groupValues[1]) || from == Lang.Bn || from == Lang.Hi) return (text.substring(0, m.range.first) + ", " + text.substring(m.range.last + 1)).trim() to c.said.getValue(to) }
        }
        return text to null
    }
    /** "দাদা কাল আসবে" is about the brother, "sir is not here" about the teacher. */
    private fun person(rest: String, l: Lang) = when (l) { Lang.En -> Regex("^(is|was|has|will|said|told|says|came|went|and)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rest); Lang.Bn -> Regex("(বে|ছে|ছেন|লেন|ল|তেন)[।.]?$").containsMatchIn(rest) && !Regex("(?<!$W)(আপনি|আপনার|তুমি|আমি|আমার|আমরা|কি|কত|কোথায়|কখন|কবে|যাবে|লাগবে|হবে|আছে)(?!$W)").containsMatchIn(rest); else -> false }

    // ------------------------------------------------ words it does not know, and words that stand in for them

    /** `find` in the text becomes `stand`, which it does know, and in the translation `seen` becomes `right`. */
    private class Swap(val find: Map<Lang, Regex>, val stand: Map<Lang, String>, val seen: Map<Lang, Regex>, val right: Map<Lang, String>, val fits: (String, Lang) -> Boolean = { _, _ -> true })
    private val tomorrow = by("നാളെ", "আগামীকাল", "कल", "tomorrow"); private val yesterday = by("ഇന്നലെ", "গতকাল", "कल", "yesterday")
    private fun past(t: String, l: Lang) = when (l) { Lang.Bn -> Regex("(লাম|লেন|ছিল|ছিলেন|ছিলাম|েছি|েছে|েছেন|েছিল|েছিলাম|এল|এলো|গেল|গত পরশু)[।.?]?(\\s|,|$)").containsMatchIn(t); Lang.Hi -> Regex("(?<!$W)(था|थी|थे|थीं|गया|गई|गए|आया|आई|आए|किया|दिया|लिया)(?!$W)").containsMatchIn(t); else -> false }
    private val swaps = listOf(
        // the day after tomorrow, which came out as "the next day" or "tomorrow"
        Swap(mapOf(Lang.Ml to word("മറ്റന്നാൾ|മറ്റന്നാള്"), Lang.Bn to word("আগামী পরশু|পরশু|পরশুদিন"), Lang.Hi to word("परसों"), Lang.En to word("(?:on )?(?:the )?day after tomorrow")), tomorrow,
            mapOf(Lang.Ml to Regex("നാളെ"), Lang.Bn to Regex("আগামীকাল|আগামী কাল|কাল"), Lang.Hi to word("कल|आने वाले कल"), Lang.En to Regex("tomorrow", RegexOption.IGNORE_CASE)), by("മറ്റന്നാൾ", "পরশু", "परसों", "the day after tomorrow")) { t, l -> !past(t, l) },
        Swap(mapOf(Lang.Ml to word("മിനിഞ്ഞാന്ന്|മിനിയാന്ന്"), Lang.Bn to word("গত পরশু|পরশু|পরশুদিন"), Lang.Hi to word("परसों"), Lang.En to word("(?:on )?(?:the )?day before yesterday")), yesterday,
            mapOf(Lang.Ml to Regex("ഇന്നലെ"), Lang.Bn to Regex("গতকাল|গত কাল|কাল"), Lang.Hi to word("कल|बीते कल"), Lang.En to Regex("yesterday", RegexOption.IGNORE_CASE)), by("മിനിഞ്ഞാന്ന്", "গত পরশু", "परसों", "the day before yesterday")),
        // it took "Google Pay" for "Google's money"
        Swap(mapOf(Lang.Ml to word("google pay|g ?pay|ഗൂഗിൾ പേ|ജി ?പേ|ഗൂഗിൾപേ"), Lang.Bn to word("google pay|g ?pay|গুগল পে|জি ?পে"), Lang.Hi to word("google pay|g ?pay|गूगल पे|जी ?पे"), Lang.En to word("google pay|g ?pay")), Lang.entries.associateWith { "UPI" },
            mapOf(Lang.Ml to Regex("UPI|യു\\.? ?പി\\.? ?ഐ\\.?|യുപിഐ"), Lang.Bn to Regex("UPI|ইউ\\.? ?পি\\.? ?আই\\.?|ইউপিআই"), Lang.Hi to Regex("UPI|यू\\.? ?पी\\.? ?आई\\.?|यूपीआई"), Lang.En to Regex("UPI|U\\. ?P\\. ?I\\.?")), by("ഗൂഗിൾ പേ", "গুগল পে", "गूगल पे", "Google Pay")),
        // the elder sister or brother who is talked about, not called: "the brothers will come"
        Swap(mapOf(Lang.Ml to word("ചേച്ചി")), mapOf(Lang.Ml to "സഹോദരി"), mapOf(Lang.Bn to Regex("বোন(?:টি|টা)?"), Lang.Hi to Regex("बहन")), mapOf(Lang.Bn to "দিদি", Lang.Hi to "दीदी")),
        Swap(mapOf(Lang.Ml to word("ചേട്ടൻ")), mapOf(Lang.Ml to "സഹോദരൻ"), mapOf(Lang.Bn to Regex("ভাই(?:টি|টা)?"), Lang.Hi to Regex("भाई")), mapOf(Lang.Bn to "দাদা", Lang.Hi to "भैया")),
        // tea to drink, not tea leaves
        Swap(mapOf(Lang.Bn to word("চা"), Lang.Hi to word("चाय")), mapOf(Lang.Bn to "চা", Lang.Hi to "चाय"), mapOf(Lang.Ml to Regex("തേയില")), mapOf(Lang.Ml to "ചായ")) { t, _ -> !Regex("পাতা|पत्ती").containsMatchIn(t) },
    )

    /** Everybody mixes in English words, and they are heard in English letters. The translator knows them far better in the letters of the language: "gate ... closes" became "gate ... goes away". */
    private val mixed = """gate/ഗേറ്റ്/গেট/गेट | app/ആപ്പ്/অ্যাপ/ऐप | order/ഓർഡർ/অর্ডার/ऑर्डर | laptop/ലാപ്ടോപ്പ്/ল্যাপটপ/लैपटॉप | phone/ഫോൺ/ফোন/फ़ोन
        mobile/മൊബൈൽ/মোবাইল/मोबाइल | room/മുറി/রুম/कमरा | rent/വാടക/ভাড়া/किराया | bus/ബസ്/বাস/बस | train/ട്രെയിൻ/ট্রেন/ट्रेन
        auto/ഓട്ടോ/অটো/ऑटो | ticket/ടിക്കറ്റ്/টিকিট/टिकट | shop/കട/দোকান/दुकान | hostel/ഹോസ്റ്റൽ/হোস্টেল/हॉस्टल | hotel/ഹോട്ടൽ/হোটেল/होटल
        office/ഓഫീസ്/অফিস/ऑफिस | station/സ്റ്റേഷൻ/স্টেশন/स्टेशन | doctor/ഡോക്ടർ/ডাক্তার/डॉक्टर | hospital/ആശുപത്രി/হাসপাতাল/अस्पताल | medicine/മരുന്ന്/ওষুধ/दवा
        fever/പനി/জ্বর/बुखार | bill/ബിൽ/বিল/बिल | free/സൗജന്യം/ফ্রি/मुफ़्त | charge/ചാർജ്/চার্জ/चार्ज | charger/ചാർജർ/চার্জার/चार्जर
        repair/റിപ്പയർ/মেরামত/मरम्मत | problem/പ്രശ്നം/সমস্যা/समस्या | time/സമയം/সময়/समय | late/വൈകി/দেরি/देर | meeting/മീറ്റിംഗ്/মিটিং/मीटिंग
        company/കമ്പനി/কোম্পানি/कंपनी | commission/കമ്മീഷൻ/কমিশন/कमीशन | percent/ശതമാനം/শতাংশ/प्रतिशत | number/നമ്പർ/নম্বর/नंबर | address/വിലാസം/ঠিকানা/पता
        key/താക്കോൽ/চাবি/चाबी | fan/ഫാൻ/ফ্যান/पंखा | light/ലൈറ്റ്/লাইট/लाइट | current/കറന്റ്/কারেন্ট/बिजली | water/വെള്ളം/জল/पानी
        food/ഭക്ഷണം/খাবার/खाना | tea/ചായ/চা/चाय | coffee/കാപ്പി/কফি/कॉफ़ी | bike/ബൈക്ക്/বাইক/बाइक | car/കാർ/গাড়ি/कार
        taxi/ടാക്സി/ট্যাক্সি/टैक्सी | school/സ്കൂൾ/স্কুল/स्कूल | college/കോളേജ്/কলেজ/कॉलेज | class/ക്ലാസ്/ক্লাস/क्लास | exam/പരീക്ഷ/পরীক্ষা/परीक्षा
        advance/അഡ്വാൻസ്/অ্যাডভান্স/एडवांस | deposit/ഡെപ്പോസിറ്റ്/ডিপোজিট/डिपॉज़िट | password/പാസ്‌വേഡ്/পাসওয়ার্ড/पासवर्ड | wifi/വൈഫൈ/ওয়াইফাই/वाईफाई | internet/ഇന്റർനെറ്റ്/ইন্টারনেট/इंटरनेट
        online/ഓൺലൈൻ/অনলাইন/ऑनलाइन | photo/ഫോട്ടോ/ছবি/फोटो | document/ഡോക്യുമെന്റ്/ডকুমেন্ট/दस्तावेज़ | form/ഫോം/ফর্ম/फॉर्म | bank/ബാങ്ക്/ব্যাংক/बैंक
        account/അക്കൗണ്ട്/অ্যাকাউন্ট/खाता | cash/ക്യാഷ്/ক্যাশ/नकद | change/ചില്ലറ/খুচরো/छुट्टे | balance/ബാലൻസ്/ব্যালেন্স/बैलेंस | delivery/ഡെലിവറി/ডেলিভারি/डिलीवरी
        customer/കസ്റ്റമർ/কাস্টমার/ग्राहक | friend/സുഹൃത്ത്/বন্ধু/दोस्त | manager/മാനേജർ/ম্যানেজার/मैनेजर | police/പോലീസ്/পুলিশ/पुलिस | plan/പ്ലാൻ/প্ল্যান/प्लान
        party/പാർട്ടി/পার্টি/पार्टी | beach/ബീച്ച്/সৈকত/समुद्र तट | ready/തയ്യാർ/তৈরি/तैयार | sorry/ക്ഷമിക്കണം/দুঃখিত/माफ़ कीजिए | thanks/നന്ദി/ধন্যবাদ/धन्यवाद""".split('|').map { it.trim().split('/') }.associateBy { it[0] }
    private val latin = Regex("(?<![\\p{L}\\p{M}.@/-])[A-Za-z]+(?![\\p{L}\\p{M}.@/-]*[@/])")
    /** An English word that everybody uses in Malayalam too. */ internal fun spelled(w: String) = w in mixed
    fun ownLetters(t: String, l: Lang): String { val k = when (l) { Lang.Ml -> 1; Lang.Bn -> 2; Lang.Hi -> 3; Lang.En -> return t }; return latin.replace(t) { m -> mixed[m.value.lowercase()]?.get(k) ?: m.value } }

    // ------------------------------------------------ the sentence itself

    private val mlEnd = Regex("([\\u0D00-\\u0D7F]{2,})ാ(?=\\s*[,.?!]|\\s*$)"); private val notIs = Regex("(ട|ല്ല|ണ്ട|യ്യ|ുക്ക|ിക്ക|മ്മ|ച്ഛ|ണ്ണ|ത്ത)$"); private val notWords = setOf("അത", "ഇത", "ഇക്ക", "മച്ച", "അളിയ")
    private val bnAsk = Regex("(^|\\s)(কি|কী|কোথায়|কোথায়|কখন|কবে|কেমন|কত|কে|কেন|কোন|কীভাবে|কার|উনি|তিনি|ওনারা|যদি|না)(?=\\s|,|$)"); private val hiAsk = Regex("(^|\\s)(कहाँ|कहां|कब|कैसे|कितना|कितने|कितनी|कौन|क्यों|किस|हम|मैं|वे|वो|अगर|नहीं|मत)(?=\\s|,|$)")
    private val bnDo = mapOf("রাখবেন" to "রাখতে", "দেবেন" to "দিতে", "দিবেন" to "দিতে", "করবেন" to "করতে", "বলবেন" to "বলতে", "আনবেন" to "আনতে", "খুলবেন" to "খুলতে", "জানাবেন" to "জানাতে", "নামিয়ে দেবেন" to "নামিয়ে দিতে")
    /** "It is enough if you come": the translator loses the verb, but understands "come". */
    private val mlEnough = mapOf("വന്നാൽ" to "വരൂ", "നിന്നാൽ" to "നിൽക്കൂ", "വിളിച്ചാൽ" to "വിളിക്കൂ", "ചോദിച്ചാൽ" to "ചോദിക്കൂ", "എടുത്താൽ" to "എടുക്കൂ", "പറഞ്ഞാൽ" to "പറയൂ", "ഇരുന്നാൽ" to "ഇരിക്കൂ", "കൊടുത്താൽ" to "കൊടുക്കൂ", "പോയാൽ" to "പോകൂ", "അയച്ചാൽ" to "അയയ്ക്കൂ")
    /** "Rice one kilo and onions half a kilo" became half a kilo of both. "One kilo rice" does not. */
    private val amount = Regex("(^|, |আর |এবং )($W+) ((?:এক|দুই|দু|তিন|চার|পাঁচ|ছয়|দশ|আধা|হাফ|দেড়|আড়াই|[0-9০-৯.]+)) (কেজি|কিলো|লিটার|গ্রাম|প্যাকেট|ডজন)(?=,| আর | এবং | দিন| দেন| দেবেন| দাও| লাগবে| চাই|\\s*$)")
    private val hiMay = Regex("^(.*(?:रख|कर|ले|दे|बैठ|आ|जा|खोल|बंद कर|पूछ|देख)) (?:दूँ|दूं|लूँ|लूं|जाऊँ|जाऊं)$")
    private val hiDo = mapOf("रखेंगे" to "रख", "देंगे" to "दे", "करेंगे" to "कर", "देखेंगे" to "देख", "बताएंगे" to "बता", "बताएँगे" to "बता", "खोलेंगे" to "खोल")
    private val how = Regex("সময়|সময়|দিন|ঘণ্টা|ঘন্টা|মিনিট|मिनट|समय|टाइम|time|दिन|घंटे|घंटा|লোক|लोग(?!े)|জন", RegexOption.IGNORE_CASE)

    /** "Shall we ...?" is said with "if": "if we went?" The translator needs "can we ...?" */
    private val shall = mapOf("പോയ" to "പോക", "കുടിച്ച" to "കുടിക്ക", "കഴിച്ച" to "കഴിക്ക", "ചെയ്ത" to "ചെയ്യ", "വന്ന" to "വര", "നോക്കിയ" to "നോക്ക", "വിളിച്ച" to "വിളിക്ക", "ഇരുന്ന" to "ഇരിക്ക", "കണ്ട" to "കാണ", "വാങ്ങിയ" to "വാങ്ങ", "എടുത്ത" to "എടുക്ക", "തുടങ്ങിയ" to "തുടങ്ങ", "നടന്ന" to "നടക്ക")
    /** The sentence as the translator understands it best, still without its last sign. */
    fun before(text: String, l: Lang): String {
        var t = ownLetters(text, l)
        when (l) {
            Lang.Ml -> {
                t = Regex("മണി(?:ക്)? ?ക(?=ടയ്ക്ക|ടക്ക|ടച്ച)").replace(t, "മണിക്ക് അ")                                                               // "at ten" and "closes" are spoken as one word
                t = t.replace("റെഡിയായിൽക്ക്", "റെഡിയായി നിൽക്ക്"); t = Regex("(?<= )(?:ആ|ഉം|ഹാ)(?=[.?!]?$)").replace(t, "").trimEnd()
                Regex("(?<!$W)($W+)ാലോ(?=\\s*[?.!,]*$)").find(t)?.let { m -> shall[m.groupValues[1]]?.let { v -> t = (if (Regex("(?<!$W)(?:നമുക്ക്|ഞാൻ|ഞങ്ങൾ|നമ്മൾ)(?!$W)").containsMatchIn(t)) "" else "നമുക്ക് ") + t.substring(0, m.range.first) + v + "ാമോ?" } }   // "shall we go" became "are you going"
                t = Regex("^(?:അതൊക്കെ|അതെല്ലാം|എല്ലാം|അത്) ഞാൻ നോക്കിക്കോളാം").replace(t, "എല്ലാം ഞാൻ കൈകാര്യം ചെയ്യും")                   // "I will take care of it" became "I will look at this much"
                t = word("ഇപ്പൊ|ഇപ്പോ|ഇപ്പം").replace(t, "ഇപ്പോൾ"); t = word("എവിടാ").replace(t, "എവിടെയാണ്")
                t = mlEnd.replace(t) { m -> val s = m.groupValues[1]; if (notIs.containsMatchIn(s) || s in notWords) m.value else s + "ാണ്" }            // "തിരക്കാ" is how people say "തിരക്കാണ്"
                t = Regex("(ാ)(ടാ|ടീ|ടോ)(?=\\s*[,.?!]|\\s*$)").replace(t) { if (it.range.first > 0) "ാണ്" else it.value }                                          // "എവിടെയാടാ": where are you, man
                t = Regex("(എവിടെയാണ്|എന്താണ്|ആരാണ്|എപ്പോഴാണ്|എങ്ങനെയാണ്)\\s*,\\s*").replace(t, "$1? ")
                t = Regex("ില്ലല്ലോ(?=\\s*[,.?!]|\\s*$)").replace(t, "ില്ല")                                                                        // "I did not get it, you know", not a question
                for ((a, b) in mlEnough) t = Regex("(?<!$W)$a മതി(?=\\s*[,.?!]|\\s*$)").replace(t, b)
                t = Regex("(?<!$W)പിന്നെ(?= (വാ|വരൂ|വരാം|വിളിക്ക|വിളിക്കാം|നോക്കാം|പറയാം|കാണാം)(?!$W))").replace(t, "പിന്നീട്"); t = word("ഒന്നുകൂടി|ഒന്നൂടെ|ഒന്നുകൂടെ|ഒന്നൂടി").replace(t, "ഒരിക്കൽ കൂടി"); t = Regex("(?<!$W)പറ(?=\\s*[,.?!]|\\s*$)").replace(t, "പറയൂ")
                if ("ഗസ്റ്റ" in t) { t = t.replace("ഗസ്റ്റിനെ", "അതിഥിയെ").replace("ഗസ്റ്റുകളെ", "അതിഥികളെ").replace("ഗസ്റ്റുകൾ", "അതിഥികൾ").replace("ഗസ്റ്റ്", "അതിഥി"); if ("അതിഥി" in t) t = t.replace("നിർത്താൻ", "താമസിപ്പിക്കാൻ") }
                t = Regex("^(മോൻ|മോന്|മോള്|മോൾ)(?= .*(ോ|ോ\\?)$)").replace(t, "നീ")                                                                    // "has the son eaten?" is said to the person in front
                t = Regex("(?<!$W)(?:(?:നല്ല|ഭയങ്കര|വളരെ) )?എരിവ(?:ാണ്|ുണ്ട്|ുള്ളതാണ്)(?!$W)").replace(t, "മുളക് കൂടുതലാണ്"); t = word("എരിവുണ്ടോ|എരിവാണോ|എരിവുള്ളതാണോ").replace(t, "മുളക് കൂടുതലാണോ"); t = word("എരിവ്").replace(t, "മുളക്")   // "it is hot" became "it itches"
                t = Regex("^വൈകുന്നേരം (?=വരും(?!$W))").replace(t, "അവർ വൈകുന്നേരം ")                                                         // "comes in the evening" became "the evening comes"
                t = Regex("ആരൊക്കെ ?യ?ുണ്ട്(?=\\s*[,.?!]|\\s*$)").replace(t, "ആരെല്ലാം ഉണ്ട്?").replace("??", "?")                                 // "who is at home?" became "somebody is at home"
                if (Regex("(?<!$W)(ചേട്ടൻ|ചേച്ചി|സഹോദരൻ|സഹോദരി|സാർ|മാഡം|ഡോക്ടർ|മാനേജർ|അമ്മ|അച്ഛൻ)(?!$W)").containsMatchIn(t)) t = Regex("ഇല്ല, (?=($W+ ){0,3}വരും\\s*[.]?$)").replace(t, "ഇല്ല, അവർ ")            // "she is not here, comes in the evening"
                t = Regex("കല്ലേ(?=\\s*[,.?!]|\\s*$)").replace(t, "കരുത്")                                                                          // "don't", not a question
            }
            Lang.Bn -> {
                t = word("দাদা(র|কে)?").replace(t) { "বড় ভাই" + when (it.value.removePrefix("দাদা")) { "র" -> "য়ের"; "কে" -> "কে"; else -> "" } }
                t = Regex("(?<!সিলিং )(?<!টেবিল )(?<!$W)ফ্যান(?=(টা|টি|টার|টাও)?(?!$W))").replace(t, "সিলিং ফ্যান"); t = word("ঝাল").replace(t, "মশলাদার"); t = Regex("সিলিং ফ্যান(?= (কাজ|চলছে|ঘুরছে|নষ্ট|খারাপ|বন্ধ))").replace(t, "সিলিং ফ্যানটা"); t = Regex("মানিব্যাগ").replace(t, "ওয়ালেট"); t = amount.replace(t, "$1$3 $4 $2")
                if (Regex("(?<!$W)(জল|পানি)(?!$W)").containsMatchIn(t)) t = Regex("(?<!$W)কল(ে|ের|টা|টায়|টায়)?(?!$W)").replace(t) { "ট্যাপ" + when (it.groupValues[1]) { "ে" -> " থেকে"; "" -> "টা"; else -> it.groupValues[1] } }   // the tap, not a field or a call
                t = t.replace("দেরী", "দেরি"); Regex("(?<!$W)(?:আমার )?(.*?)(ফিরতে|আসতে|পৌঁছতে|পৌঁছাতে|যেতে) (একটু )?দেরি হবে").find(t)?.let { m -> if (!Regex("আপনার|তোমার|তার |ওর ").containsMatchIn(t)) t = t.replaceRange(m.range, "আমি ${m.groupValues[1]}${m.groupValues[3]}দেরিতে ${mapOf("ফিরতে" to "ফিরব", "আসতে" to "আসব", "যেতে" to "যাব")[m.groupValues[2]] ?: "পৌঁছব"}").replace("আমার ", "") }   // "I will be back" without "late"
                t = word("er").replace(t, "এর")                                                                                                       // "ওয়াইফাই er password"
                if (!bnAsk.containsMatchIn(t.removePrefix("না ").removeSuffix(" না")) && !how.containsMatchIn(t) && !Regex("টাকা|মাস|বছর|খারাপ|ভালো|ভাল |মজা|কষ্ট|ভয়|(?<!$W)$W+(?:র|দের)(?!$W)(?<!খাবার)").containsMatchIn(t)) t = Regex("^((?:হ্যাঁ|না|আচ্ছা|ঠিক আছে|আর)[, ]+)?(.{2,40} লাগবে(?: না)?[।.]?)$").replace(t, "$1আমার $2")   // "yes, food is needed": mine, not yours
                t = Regex("(?:সিঙাড়া|সিঙাড়া|সিঙ্গাড়া|সিঙ্গাড়া|শিঙাড়া|শিঙাড়া|সিঙারা)").replace(t, "সামোসা")
                t = Regex("(?<!$W)(এক|দুই|দু|তিন|চার|পাঁচ|ছয়|ছয়|দশ)(?:টা|টো|টে|টি|টির)? চা(?!$W)").replace(t, "$1 কাপ চা")
                if (!bnAsk.containsMatchIn(t)) t = Regex("(?<!$W)($W+লে) (?:হবে|চলবে)[?।.]?$").replace(t, "$1 কি ঠিক আছে?")                             // "is tomorrow all right?" became "it has to be tomorrow"
                t = word("একটু আস্তে|আস্তে আস্তে|আস্তে").replace(t, "ধীরে ধীরে")
                if (!how.containsMatchIn(t)) t = Regex("(?<!$W)কত(?= (নেবেন|নিবেন|নেবে|লাগবে|পড়বে|পড়বে)(?!$W))").replace(t, "কত টাকা")
                if (!bnAsk.containsMatchIn(t)) t = Regex("(?<!$W)(দেখবেন|দেখে দেবেন)$").replace(t, "দেখুন")      // "please have a look"
                if (!bnAsk.containsMatchIn(Regex("(^|\\s)কি(?=\\s|$)").replace(t, " "))) for ((a, b) in bnDo) if (Regex("(?<!$W)$a[?।.]?$").containsMatchIn(t)) { t = Regex("$a[?।.]?$").replace(t, "$b পারবেন?"); break }
                if (!bnAsk.containsMatchIn(t) && Regex("(?<!$W)$W+বি$").containsMatchIn(t) && !Regex("(ছবি|দাবি|চাবি|কবি|রবি|হবি)$").containsMatchIn(t)) t += "?"      // "will you go to the film"
                if (Regex("(করা|পাওয়া|পাওয়া|দেওয়া|দেওয়া|যাওয়া|যাওয়া) যাবে$|(কাছাকাছি|আশেপাশে|এখানে|আপনার কাছে).* আছে$").containsMatchIn(t)) t = t.substringBeforeLast(", ", "").let { a -> if (a.isEmpty()) "$t?" else "$a। " + t.substring(a.length + 2) + "?" }      // "I have a fever, is there a doctor near?"
                // Bengali leaves "I" out. Without it "খাব না" (I will not eat) became "do not eat".
                val clause = t.substringAfterLast(", "); if (Regex("(?<!$W)(?:$W{2,}(ব|বো|লাম|েছি|চ্ছি)|খাই|যাই|থাকি|চাই|পারি|করি|পড়ি|পড়ি|জানি|বুঝি|আসি|শিখি|বলি)( না)?[।.]?$").containsMatchIn(clause) && !Regex("(?<!$W)(আমি|আমরা|সব|খুব)(?!$W)").containsMatchIn(clause)) t = t.dropLast(clause.length) + "আমি " + clause
            }
            Lang.Hi -> {
                if (!how.containsMatchIn(t)) t = Regex("(?<!$W)कितना(?= (लोगे|लेंगे|लगेगा|होगा|लगेंगे)(?!$W))").replace(t, "कितने रुपये")
                if (!hiAsk.containsMatchIn(t)) for ((a, b) in hiDo) if (Regex("(?<!$W)$a[?।.]?$").containsMatchIn(t)) { t = Regex("$a[?।.]?$").replace(t, "$b सकते हैं?"); break }
                hiMay.find(t)?.let { m -> if (!hiAsk.containsMatchIn(t) && "क्या" !in t) t = "क्या मैं ${m.groupValues[1]} सकता हूँ?" }      // "shall I put my things here"
                if ("कब तक" in t && Regex("खोल|खुल|बंद").containsMatchIn(t)) t = t.replace("कब तक", "कितने बजे तक").replace("खोलते हैं", "खुली रखते हैं")
                if (Regex("(?<!$W)$W+ोगे$").containsMatchIn(t)) t += "?"
            }
            Lang.En -> t = Regex("\\bhow much (?:to|till|up to) (?!(?:repair|fix|rent|buy|get|go|pay|send|wash|cut|print|make|do|have|ship|use|change|charge|clean|see|enter|park)\\b)", RegexOption.IGNORE_CASE).replace(t, "How much does it cost to go to ")
        }
        return t
    }
    /** Is this Malayalam word an order ("write it down"), although it ends like a question? */
    fun order(t: String) = Regex("ക്കോ$").containsMatchIn(t)

    /** The text with its stand-ins, and what puts the right words into the translation. */
    fun stand(text: String, from: Lang, to: Lang): Pair<String, (String) -> String> {
        var t = text; val back = ArrayList<(String) -> String>()
        for (s in swaps) {
            val f = s.find[from] ?: continue; if (!f.containsMatchIn(t) || !s.fits(t, from)) continue; val stand = s.stand.getValue(from); val with = f.replace(t, stand)
            if (word(stand).containsMatchIn(f.replace(t, " "))) continue; t = with
            s.seen[to]?.let { seen -> back += { o -> if (seen.containsMatchIn(o)) seen.replaceFirst(o, Regex.escapeReplacement(s.right.getValue(to))).replaceFirstChar { it.uppercase() } else o } }
        }
        // Hot food: the translator says "chilli", "pepper" or even "chicken" and "chilly".
        if (from == Lang.Ml && "എരിവ" in t) back += { o -> when (to) {
            Lang.Bn -> Regex("(?:গোল|কাঁচা |লাল )?(?:মরিচ|লঙ্কা" + (if (Regex("കോഴി|ചിക്കൻ").containsMatchIn(text)) "" else "|মুরগি") + (if ("മീൻ" in text) "" else "|চিং(?:\\u09DC|\\u09A1\\u09BC)ি") + ")").replace(o, "ঝাল"); Lang.Hi -> o.replace("काली मिर्च", "मिर्च")
            Lang.En -> Regex("(?:more |a bit more )?\\bchill(?:y|ier)\\b").replace(o, "spicy"); else -> o } }
        return t to { o -> back.fold(o) { x, f -> f(x) } }
    }
    /** One sentence came in, so a full stop in the middle only belongs to letters that were spelled ("ইউ. পি. আই"). A voice would stop at each. */
    fun after(t: String) = Regex("(?<=[\\u0900-\\u0DFF])\\. ?(?=[\\u0900-\\u0DFF])").replace(t, " ")
}
