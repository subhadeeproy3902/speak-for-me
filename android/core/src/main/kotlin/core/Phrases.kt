package io.github.subhadeeproy3902.speakforme.core

/** A ready sentence, checked by hand, so it is right and instant and needs no internet. */
data class Phrase(val group: Group, val en: String, val hi: String, val bn: String, val ml: String, val quick: Boolean = false, /** One you saved. `ml` is what is said then, in whichever language that was. */ val own: Boolean = false) {
    enum class Group(val title: String) { Talk("Basics"), Travel("Travel"), Shop("Shopping"), Food("Food"), Home("Home"), Help("Help"), Mine("Saved") }
    fun text(l: Lang) = when (l) { Lang.Hi -> hi; Lang.Bn -> bn; Lang.Ml -> ml; else -> en }.ifEmpty { en }
    /** What the phone says to somebody who speaks this language. */
    fun said(theirs: Lang) = if (own) ml else text(theirs)
}

object Phrases {
    private fun MutableList<Phrase>.add(g: Phrase.Group, en: String, hi: String, bn: String, ml: String, quick: Boolean = false) { add(Phrase(g, en, hi, bn, ml, quick)) }

    val all: List<Phrase> = buildList {
        with(Phrase.Group.Talk) {
            add(this, "Please say that again", "एक बार फिर बोलिए", "আরেকবার বলবেন?", "ഒന്നുകൂടി പറയാമോ?", quick = true)
            add(this, "Slowly, please", "थोड़ा धीरे बोलिए", "একটু আস্তে বলবেন?", "കുറച്ച് പതുക്കെ പറയാമോ?", quick = true)
            add(this, "Yes", "हाँ", "হ্যাঁ", "അതെ", quick = true)
            add(this, "No", "नहीं", "না", "ഇല്ല", quick = true)
            add(this, "Thank you", "धन्यवाद", "ধন্যবাদ", "നന്ദി", quick = true)
            add(this, "I don't understand", "मुझे समझ नहीं आया", "আমি বুঝতে পারিনি", "എനിക്ക് മനസ്സിലായില്ല", quick = true)
            add(this, "Okay", "ठीक है", "ঠিক আছে", "ശരി", quick = true)
            add(this, "One minute, please", "एक मिनट", "এক মিনিট", "ഒരു മിനിറ്റ്", quick = true)
            add(this, "No, thank you", "नहीं, धन्यवाद", "না, ধন্যবাদ", "വേണ്ട, നന്ദി")
            add(this, "Hello", "नमस्ते", "নমস্কার", "നമസ്കാരം")
            add(this, "How are you?", "आप कैसे हैं?", "কেমন আছেন?", "സുഖമാണോ?")
            add(this, "Sorry", "माफ़ कीजिए", "দুঃখিত", "ക്ഷമിക്കണം")
            add(this, "I don't know Malayalam", "मुझे मलयालम नहीं आती", "আমি মালয়ালম জানি না", "എനിക്ക് മലയാളം അറിയില്ല")
            add(this, "My phone speaks Malayalam for me. Please talk normally.", "मेरा फ़ोन मेरे लिए मलयालम बोलेगा। आप आराम से बात कीजिए।", "আমার ফোন আমার হয়ে মালয়ালম বলবে। আপনি স্বাভাবিকভাবে কথা বলুন।", "എന്റെ ഫോൺ എനിക്കുവേണ്ടി മലയാളം പറയും. സാധാരണ പോലെ സംസാരിച്ചോളൂ.")
            add(this, "Do you know English?", "क्या आपको अंग्रेज़ी आती है?", "আপনি ইংরেজি জানেন?", "ഇംഗ്ലീഷ് അറിയാമോ?")
            add(this, "What is your name?", "आपका नाम क्या है?", "আপনার নাম কী?", "നിങ്ങളുടെ പേരെന്താ?")
            add(this, "What is this called?", "इसे क्या कहते हैं?", "এটাকে কী বলে?", "ഇതിനെ എന്താ പറയുക?")
            add(this, "See you later", "फिर मिलेंगे", "আবার দেখা হবে", "പിന്നെ കാണാം")
        }
        with(Phrase.Group.Travel) {
            add(this, "Stop here, please", "यहाँ रोक दीजिए", "এখানে থামুন", "ഇവിടെ നിർത്തിയാൽ മതി")
            add(this, "Please go by the meter", "मीटर से चलिए", "মিটারে চলুন", "മീറ്റർ ഇട്ട് പോകാമോ?")
            add(this, "How much to go there?", "वहाँ जाने का कितना?", "ওখানে যেতে কত?", "അവിടെ പോകാൻ എത്രയാ?")
            add(this, "Turn left", "बाएँ मुड़िए", "বাঁ দিকে ঘুরুন", "ഇടത്തോട്ട് തിരിയണം")
            add(this, "Turn right", "दाएँ मुड़िए", "ডান দিকে ঘুরুন", "വലത്തോട്ട് തിരിയണം")
            add(this, "Go straight", "सीधे चलिए", "সোজা চলুন", "നേരെ പോകൂ")
            add(this, "How far is it?", "कितनी दूर है?", "কত দূর?", "എത്ര ദൂരമുണ്ട്?")
            add(this, "Does this bus go there?", "क्या यह बस वहाँ जाती है?", "এই বাস কি ওখানে যায়?", "ഈ ബസ് അങ്ങോട്ട് പോകുമോ?")
            add(this, "When is the next bus?", "अगली बस कब है?", "পরের বাস কখন?", "അടുത്ത ബസ് എപ്പോഴാ?")
            add(this, "Please tell me when my stop comes", "मेरा स्टॉप आए तो बता दीजिए", "আমার স্টপ এলে বলবেন", "എന്റെ സ്റ്റോപ്പ് എത്തുമ്പോൾ ഒന്ന് പറയണേ")
            add(this, "Where is the bus stop?", "बस स्टॉप कहाँ है?", "বাস স্টপ কোথায়?", "ബസ് സ്റ്റോപ്പ് എവിടെയാ?")
            add(this, "Where is the railway station?", "रेलवे स्टेशन कहाँ है?", "রেল স্টেশন কোথায়?", "റെയിൽവേ സ്റ്റേഷൻ എവിടെയാ?")
        }
        with(Phrase.Group.Shop) {
            add(this, "How much is this?", "यह कितने का है?", "এটার দাম কত?", "ഇതിന് എത്രയാ?", quick = true)
            add(this, "That's too much. Can you reduce it?", "ज़्यादा है। कुछ कम कीजिए।", "দাম বেশি। একটু কমান।", "വില കൂടുതലാണ്. കുറയ്ക്കാമോ?")
            add(this, "Do you take UPI?", "क्या आप UPI लेते हैं?", "আপনারা UPI নেন?", "യുപിഐ എടുക്കുമോ?")
            add(this, "Do you have this?", "यह मिलेगा?", "এটা আছে?", "ഇത് ഉണ്ടോ?")
            add(this, "Give me one of these", "इसमें से एक दीजिए", "এটা একটা দিন", "ഇത് ഒരെണ്ണം തരൂ")
            add(this, "I don't need a bag", "थैली नहीं चाहिए", "ব্যাগ লাগবে না", "കവർ വേണ്ട")
            add(this, "The bill, please", "बिल दीजिए", "বিলটা দিন", "ബില്ല് തരൂ")
            add(this, "I don't have change", "मेरे पास छुट्टे नहीं हैं", "আমার কাছে খুচরো নেই", "എന്റെ കയ്യിൽ ചില്ലറ ഇല്ല")
        }
        with(Phrase.Group.Food) {
            add(this, "Less spicy, please", "मिर्च कम रखिए", "ঝাল কম দেবেন", "എരിവ് കുറച്ച് മതി")
            add(this, "Is this vegetarian?", "क्या यह शाकाहारी है?", "এটা কি নিরামিষ?", "ഇത് വെജിറ്റേറിയൻ ആണോ?")
            add(this, "No fish or meat, please", "मछली और मांस नहीं चाहिए", "মাছ-মাংস দেবেন না", "മീനും ഇറച്ചിയും വേണ്ട")
            add(this, "One tea, please", "एक चाय दीजिए", "একটা চা দিন", "ഒരു ചായ തരൂ")
            add(this, "Drinking water, please", "पीने का पानी दीजिए", "খাওয়ার জল দিন", "കുടിക്കാൻ വെള്ളം തരൂ")
            add(this, "What is good here?", "यहाँ क्या अच्छा है?", "এখানে কী ভালো?", "ഇവിടെ നല്ലത് എന്താ ഉള്ളത്?")
            add(this, "Pack it to take away", "इसे पैक कर दीजिए", "পার্সেল করে দিন", "പാർസൽ ആക്കിത്തരൂ")
            add(this, "The food was very good", "खाना बहुत अच्छा था", "খাবার খুব ভালো ছিল", "ഭക്ഷണം നന്നായിരുന്നു")
        }
        with(Phrase.Group.Home) {
            add(this, "Is there a room for rent?", "किराये पर कमरा है?", "ভাড়ার ঘর আছে?", "വാടകയ്ക്ക് മുറി ഉണ്ടോ?")
            add(this, "How much is the rent?", "किराया कितना है?", "ভাড়া কত?", "വാടക എത്രയാ?")
            add(this, "How much is the advance?", "एडवांस कितना है?", "অ্যাডভান্স কত?", "അഡ്വാൻസ് എത്രയാ?")
            add(this, "There is no water", "पानी नहीं आ रहा", "জল আসছে না", "വെള്ളം വരുന്നില്ല")
            add(this, "The power is out", "बिजली नहीं है", "কারেন্ট নেই", "കറന്റ് ഇല്ല")
            add(this, "This is not working", "यह काम नहीं कर रहा", "এটা কাজ করছে না", "ഇത് വർക്ക് ചെയ്യുന്നില്ല")
            add(this, "Please send someone to fix it", "ठीक करने के लिए किसी को भेजिए", "সারানোর জন্য কাউকে পাঠাবেন?", "ശരിയാക്കാൻ ആരെയെങ്കിലും അയയ്ക്കാമോ?")
            add(this, "Please leave the parcel at the door", "पार्सल दरवाज़े पर रख दीजिए", "পার্সেলটা দরজায় রেখে দিন", "പാർസൽ വാതിൽക്കൽ വെച്ചാൽ മതി")
        }
        with(Phrase.Group.Help) {
            add(this, "I need a doctor", "मुझे डॉक्टर चाहिए", "আমার ডাক্তার দরকার", "എനിക്ക് ഡോക്ടറെ കാണണം")
            add(this, "Call an ambulance", "एम्बुलेंस बुलाइए", "অ্যাম্বুলেন্স ডাকুন", "ആംബുലൻസ് വിളിക്കൂ")
            add(this, "Please help me", "मेरी मदद कीजिए", "আমাকে একটু সাহায্য করুন", "എന്നെ ഒന്ന് സഹായിക്കൂ")
            add(this, "Call the police", "पुलिस बुलाइए", "পুলিশ ডাকুন", "പോലീസിനെ വിളിക്കൂ")
            add(this, "I have a fever", "मुझे बुखार है", "আমার জ্বর", "എനിക്ക് പനിയുണ്ട്")
            add(this, "It hurts here", "यहाँ दर्द है", "এখানে ব্যথা", "ഇവിടെ വേദനിക്കുന്നു")
            add(this, "I have an allergy", "मुझे एलर्जी है", "আমার অ্যালার্জি আছে", "എനിക്ക് അലർജിയുണ്ട്")
            add(this, "Where is the medical shop?", "दवा की दुकान कहाँ है?", "ওষুধের দোকান কোথায়?", "മെഡിക്കൽ ഷോപ്പ് എവിടെയാ?")
            add(this, "Where is the toilet?", "शौचालय कहाँ है?", "টয়লেট কোথায়?", "ടോയ്ലറ്റ് എവിടെയാ?")
            add(this, "I can't find my way", "मुझे रास्ता नहीं मिल रहा", "আমি রাস্তা খুঁজে পাচ্ছি না", "എനിക്ക് വഴി അറിയില്ല")
        }
    }
    val quick get() = all.filter { it.quick }

    /** The same two about the other languages. In `all` they speak of Malayalam. */
    private val about = mapOf(
        Lang.En to listOf(
            Phrase(Phrase.Group.Talk, "I don't know English", "मुझे अंग्रेज़ी नहीं आती", "আমি ইংরেজি জানি না", "എനിക്ക് ഇംഗ്ലീഷ് അറിയില്ല"),
            Phrase(Phrase.Group.Talk, "My phone speaks English for me. Please talk normally.", "मेरा फ़ोन मेरे लिए अंग्रेज़ी बोलेगा। आप आराम से बात कीजिए।", "আমার ফোন আমার হয়ে ইংরেজি বলবে। আপনি স্বাভাবিকভাবে কথা বলুন।", "എന്റെ ഫോൺ എനിക്കുവേണ്ടി ഇംഗ്ലീഷ് പറയും. സാധാരണ പോലെ സംസാരിച്ചോളൂ.")),
        Lang.Hi to listOf(
            Phrase(Phrase.Group.Talk, "I don't know Hindi", "मुझे हिन्दी नहीं आती", "আমি হিন্দি জানি না", "എനിക്ക് ഹിന്ദി അറിയില്ല"),
            Phrase(Phrase.Group.Talk, "My phone speaks Hindi for me. Please talk normally.", "मेरा फ़ोन मेरे लिए हिन्दी बोलेगा। आप आराम से बात कीजिए।", "আমার ফোন আমার হয়ে হিন্দি বলবে। আপনি স্বাভাবিকভাবে কথা বলুন।", "എന്റെ ഫോൺ എനിക്കുവേണ്ടി ഹിന്ദി പറയും. സാധാരണ പോലെ സംസാരിച്ചോളൂ.")),
        Lang.Bn to listOf(
            Phrase(Phrase.Group.Talk, "I don't know Bengali", "मुझे बंगाली नहीं आती", "আমি বাংলা জানি না", "എനിക്ക് ബംഗാളി അറിയില്ല"),
            Phrase(Phrase.Group.Talk, "My phone speaks Bengali for me. Please talk normally.", "मेरा फ़ोन मेरे लिए बंगाली बोलेगा। आप आराम से बात कीजिए।", "আমার ফোন আমার হয়ে বাংলা বলবে। আপনি স্বাভাবিকভাবে কথা বলুন।", "എന്റെ ഫോൺ എനിക്കുവേണ്ടി ബംഗാളി പറയും. സാധാരണ പോലെ സംസാരിച്ചോളൂ.")),
    )
    /** The phrases that make sense when talking to somebody in this language. */
    fun to(theirs: Lang): List<Phrase> {
        val own = about[theirs]?.iterator() ?: return all
        return all.mapNotNull { p -> if ("Malayalam" in p.en) (if (own.hasNext()) own.next() else null) else if (theirs == Lang.En && p.en == "Do you know English?") null else p }
    }
}
