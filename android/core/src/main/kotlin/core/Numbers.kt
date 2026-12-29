package io.github.subhadeeproy3902.speakforme.core

/**
 * Finds the numbers in a sentence, however they are written: "five thirty", "সাড়ে পাঁচটায়", "अढ़ाई सौ", "മൂവായിരത്തി അഞ്ഞൂറ്", "3,500".
 * A wrong price or time is the worst mistake a translator can make, so the numbers before and after are compared.
 */
object Numbers {
    /** A list of words for 0, 1, 2 ... ; "/" parts different ways to write the same one. */
    private fun list(t: String) = HashMap<String, Int>().apply { t.trim().split(Regex("\\s+")).forEachIndexed { i, w -> for (x in w.split('/')) put(plain(x), i) } }
    /** One way to write letters that can be typed in two ways, and no nasal sign, which is often left out or put elsewhere. */
    private fun plain(w: String) = java.text.Normalizer.normalize(w.lowercase(), java.text.Normalizer.Form.NFD).filter { it !in "\u0901\u0902\u093C\u0981\u09BC" }

    private val hi = list("""शून्य/ज़ीरो एक दो तीन चार पाँच छह/छः/छे/छ सात आठ नौ दस ग्यारह बारह तेरह चौदह पंद्रह/पन्द्रह सोलह सत्रह अठारह/अट्ठारह उन्नीस बीस इक्कीस बाईस/बाइस तेईस/तेइस चौबीस पच्चीस छब्बीस सत्ताईस/सत्ताइस अट्ठाईस/अठ्ठाईस/अट्ठाइस उनतीस/उन्तीस
        तीस इकतीस/इकत्तीस बत्तीस तैंतीस/तेंतीस चौंतीस पैंतीस छत्तीस सैंतीस अड़तीस उनतालीस/उन्तालीस चालीस इकतालीस बयालीस/बयालिस तैंतालीस/तिरतालीस चौवालीस/चवालीस/चौंतालीस पैंतालीस छियालीस सैंतालीस अड़तालीस उनचास/उन्चास पचास इक्यावन बावन तिरपन/तिरेपन चौवन पचपन छप्पन सत्तावन अट्ठावन/अठावन उनसठ
        साठ इकसठ बासठ तिरसठ/तिरेसठ चौंसठ/चौसठ पैंसठ छियासठ सड़सठ अड़सठ उनहत्तर सत्तर इकहत्तर बहत्तर तिहत्तर चौहत्तर पचहत्तर छिहत्तर सतहत्तर अठहत्तर उनासी/उन्यासी अस्सी इक्यासी बयासी तिरासी चौरासी पचासी छियासी सत्तासी/सतासी अट्ठासी/अठासी नवासी
        नब्बे इक्यानवे/इक्यानबे बानवे/बानबे तिरानवे/तिरानबे चौरानवे/चौरानबे पचानवे/पंचानवे/पंचानबे/पचानबे छियानवे/छियानबे सत्तानवे/सत्तानबे अट्ठानवे/अठानवे/अट्ठानबे निन्यानवे/निन्यानबे""")
    private val bn = list("""শূন্য/জিরো এক দুই/দু তিন চার পাঁচ ছয়/ছ সাত আট নয়/ন দশ এগারো/এগার বারো/বার তেরো/তের চৌদ্দ/চোদ্দ/চোদ্দো পনেরো/পনের ষোলো/ষোল সতেরো/সতের আঠারো/আঠার উনিশ/ঊনিশ বিশ/কুড়ি একুশ বাইশ তেইশ চব্বিশ পঁচিশ ছাব্বিশ সাতাশ আঠাশ/আটাশ ঊনত্রিশ/উনত্রিশ
        ত্রিশ/তিরিশ একত্রিশ বত্রিশ তেত্রিশ চৌত্রিশ পঁয়ত্রিশ ছত্রিশ সাঁইত্রিশ আটত্রিশ ঊনচল্লিশ/উনচল্লিশ চল্লিশ একচল্লিশ বিয়াল্লিশ তেতাল্লিশ চুয়াল্লিশ পঁয়তাল্লিশ ছেচল্লিশ সাতচল্লিশ আটচল্লিশ ঊনপঞ্চাশ/উনপঞ্চাশ পঞ্চাশ একান্ন বাহান্ন/বায়ান্ন তিপ্পান্ন চুয়ান্ন পঞ্চান্ন ছাপ্পান্ন সাতান্ন আটান্ন ঊনষাট/উনষাট
        ষাট একষট্টি বাষট্টি তেষট্টি চৌষট্টি পঁয়ষট্টি ছেষট্টি সাতষট্টি আটষট্টি ঊনসত্তর/উনসত্তর সত্তর একাত্তর বাহাত্তর তিয়াত্তর চুয়াত্তর পঁচাত্তর ছিয়াত্তর সাতাত্তর আটাত্তর ঊনআশি/উনআশি/ঊনাশি আশি একাশি বিরাশি তিরাশি চুরাশি পঁচাশি ছিয়াশি সাতাশি আটাশি/অষ্টআশি ঊননব্বই/উননব্বই
        নব্বই একানব্বই বিরানব্বই তিরানব্বই চুরানব্বই পঁচানব্বই ছিয়ানব্বই সাতানব্বই আটানব্বই নিরানব্বই""")
    private val en = HashMap<String, Int>().apply { "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(' ').forEachIndexed { i, w -> put(w, i) }; "twenty thirty forty fifty sixty seventy eighty ninety".split(' ').forEachIndexed { i, w -> put(w, 20 + 10 * i) } }
    private fun set(t: String) = t.split(' ').map(::plain).toSet()
    private val hundred = set("hundred सौ শো শত শ"); private val thousand = set("thousand हज़ार हजार হাজার"); private val lakh = set("lakh lakhs लाख লাখ লক্ষ"); private val crore = set("crore करोड़ কোটি")
    private val half = mapOf("साढ़े" to .5, "सवा" to .25, "पौने" to -.25, "সাড়ে" to .5, "সোয়া" to .25, "পৌনে" to -.25).mapKeys { plain(it.key) }
    private val whole = mapOf("डेढ़" to 1.5, "ढाई" to 2.5, "अढ़ाई" to 2.5, "দেড়" to 1.5, "আড়াই" to 2.5).mapKeys { plain(it.key) }
    private val order = mapOf("third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6, "seventh" to 7, "eighth" to 8, "ninth" to 9, "tenth" to 10, "तीसरा" to 3, "तीसरी" to 3, "तीसरे" to 3, "चौथा" to 4, "चौथी" to 4, "चौथे" to 4, "छठा" to 6, "छठी" to 6, "छठे" to 6,
        "তৃতীয়" to 3, "চতুর্থ" to 4, "পঞ্চম" to 5, "ষষ্ঠ" to 6, "সপ্তম" to 7, "অষ্টম" to 8, "নবম" to 9, "দশম" to 10, "তিনতলা" to 3).mapKeys { plain(it.key) }
    /** What Bengali and Hindi stick to a number: "পাঁচটায়", "তিনজন", "पाँचवें". */
    private val tail = Regex(plain("(টা|টে|টি|টায়|টার|টের|টেয়|টারও|টাও|টাই|জন|জনের|বার|খানা|তলা|তলায়|ই|ও|মাস|দিন|गुना|वाँ|वां|वीं|वें|वी|वे|वा)")); private val clock = Regex(plain("(টা|টায়|টার|টের|টেয়)"))
    /** "নয়" is nine, but far more often "is not". */
    private val nine = plain("নয়"); private val counted = set("টাকা টা শতাংশ শো শত হাজার লাখ মাস দিন ঘন্টা ঘণ্টা মিনিট জন নম্বর কিলো কিলোমিটার বছর")

    private class Token(val text: String, val from: Int, val to: Int) { val key = plain(text); val digits = text[0].isDigit() }
    private val token = Regex("""\p{Nd}[\p{Nd},]*(?:[.:]\p{Nd}+)?|[\p{L}\p{M}]+""")
    /** `over`: something at its end says that the number is complete. `clock`: and that it is a time. `times`: a hundred is stuck to it. */
    private class Word(val value: Double, val over: Boolean = false, val clock: Boolean = false, val times: Int = 1)
    private class Found(val value: Double, val from: Int, val to: Int, /** A time of day. */ val time: Boolean, /** Single digits one after the other, as in a phone number. */ val row: String? = null)

    private fun written(t: String): Pair<Double, Boolean>? {
        val s = Script.digits(t).replace(",", ""); val at = s.indexOfFirst { it == ':' || it == '.' }; if (at < 0) return s.toDoubleOrNull()?.let { it to false }
        val h = s.substring(0, at).toIntOrNull() ?: return null; val m = s.substring(at + 1); return if (m.length == 2 && h <= 24 && m.toInt() < 60 && (s[at] == ':' || m.toInt() % 5 == 0)) (h + m.toInt() / 60.0) to true else s.replace(':', '.').toDoubleOrNull()?.let { it to false }
    }

    private fun find(text: String, l: Lang): List<Found> {
        val t = token.findAll(text).map { Token(it.value, it.range.first, it.range.last + 1) }.toList(); val words = when (l) { Lang.Hi -> hi; Lang.Bn -> bn; else -> en }; val out = ArrayList<Found>(); var i = 0
        fun word(k: Token): Word? {
            words[k.key]?.let { return Word(it.toDouble()) }; whole[k.key]?.let { return Word(it) }; order[k.key]?.let { return Word(it.toDouble(), true) }
            if (l == Lang.En) return null
            for (n in k.key.length - 1 downTo 1) { val v = words[k.key.substring(0, n)]?.toDouble() ?: whole[k.key.substring(0, n)] ?: continue; val r = k.key.substring(n); if (tail.matches(r)) return Word(v, true, clock.matches(r)); if (r in hundred && l == Lang.Bn) return Word(v, times = 100); if (hundred.any { r.startsWith(it) && tail.matches(r.substring(it.length)) }) return Word(v, true, times = 100) }
            return null
        }
        while (i < t.size) {
            val start = i; var total = 0.0; var part: Double? = null; var plus = 0.0; var room = false; var any = false; var time = false; var after = 0      // `room`: a smaller number may follow, as after "hundred"
            if (l == Lang.En && t[i].key in setOf("half", "quarter") && i + 2 < t.size && t[i + 1].key in setOf("past", "to")) en[t[i + 2].key]?.takeIf { it in 1..12 }?.let { h -> val q = if (t[i].key == "half") .5 else .25; out += Found(if (t[i + 1].key == "to") h - q else h + q, t[i].from, t[i + 2].to, true); i += 3; after = 1 }
            if (after == 1) continue
            half[t[i].key]?.let { if (i + 1 < t.size && (t[i + 1].digits || word(t[i + 1]) != null)) { plus = it; i++; time = true } }
            while (i < t.size) {
                val k = t[i]; if (any && text.substring(t[i - 1].to, k.from).any { it != ' ' && it != '-' }) break
                if (k.digits) { if (any && !room) break; val (v, c) = written(k.text) ?: break; part = (part ?: 0.0) + v + plus; plus = 0.0; any = true; room = false; time = time || c; i++; continue }
                if (k.key in hundred && any && part != null) { part = part * 100; room = true; time = false; i++; continue }
                val scale = if (k.key in thousand) 1e3 else if (k.key in lakh) 1e5 else if (k.key in crore) 1e7 else 0.0
                if (scale > 0) { if (!any && l == Lang.En) break; total += (part ?: 1.0) * scale; part = null; any = true; room = true; time = false; i++; continue }
                if (l == Lang.En && k.key == "and" && room && i + 1 < t.size && en[t[i + 1].key] != null) { i++; continue }
                if (k.key == nine && l == Lang.Bn && !any && t.getOrNull(i + 1)?.key.let { it !in counted && it !in words } && t.getOrNull(i - 1)?.key !in words) break
                val w = word(k) ?: break; val v = w.value
                if (any && !room) {
                    val p = part ?: break; if (l != Lang.En || total > 0) break
                    if (p % 100 >= 20 && p % 10 == 0.0 && v in 1.0..9.0) { part = p + v; i++; continue }                  // twenty five
                    if (p in 1.0..12.0 && v >= 10 && v < 60) { val m = if (v >= 20 && v % 10 == 0.0) t.getOrNull(i + 1)?.let { en[it.key] }?.takeIf { it in 1..9 } else null; if (t.getOrNull(i + if (m == null) 1 else 2)?.key in hundred + thousand) break; part = p + (v + (m ?: 0)) / 60; time = true; i += if (m == null) 1 else 2; break }      // five thirty
                    break
                }
                part = (part ?: 0.0) + (v + plus) * w.times; plus = 0.0; any = true; room = w.times > 1; i++; if (w.over) { time = (time || w.clock) && part < 13; break }; if (part >= 13) time = false
            }
            if (!any) { i = maxOf(i, start + 1); continue }
            if (l == Lang.En && i - 1 > start && t[i - 1].key == "and") i--
            out += Found(total + (part ?: 0.0), t[start].from, t[i - 1].to, time)
        }
        // Single digits in a row are a phone number, whichever way they are grouped.
        val all = ArrayList<Found>(); var a = 0
        while (a < out.size) { var b = a; val s = StringBuilder(); while (b < out.size && out[b].value % 1 == 0.0 && (b == a || text.substring(out[b - 1].to, out[b].from).all { it in " ,-" }) && (out[b].value < 10 || text[out[b].from].isDigit())) { s.append(if (text[out[b].from].isDigit()) Script.digits(text.substring(out[b].from, out[b].to)).filter { it.isDigit() } else out[b].value.toInt().toString()); b++ }
            if (b - a >= 4 || (b - a >= 2 && s.length >= 7)) { all += Found(0.0, out[a].from, out[b - 1].to, false, s.toString()); a = b } else { all += out[a].let { f -> val d = Script.digits(text.substring(f.from, f.to)).filter { it.isDigit() }; if (d.length >= 7 && text.substring(f.from, f.to).all { it.isDigit() }) Found(0.0, f.from, f.to, false, d) else f }; a++ } }
        return all
    }

    /** The numbers from three on, because "one" and "two" are also "a" and "give". A phone number counts as one. */
    fun of(text: String, l: Lang): Set<String> = find(if (l == Lang.Ml) MlNumbers.all(text) else text, if (l == Lang.Ml) Lang.En else l).mapNotNull { it.row ?: if (it.value >= 2.9) show(it.value) else null }.toSet()
    private fun show(v: Double) = if (v % 1 == 0.0) v.toLong().toString() else "%.2f".format(java.util.Locale.US, v)
    /** The same sentence with digits. The engine makes "midnight" out of "সাড়ে পাঁচটায়" and 35 out of "five thirty", but it gets "5:30" right. */
    fun digits(text: String, l: Lang, /** Smaller whole numbers stay as they are. */ least: Double = 2.9): String {
        if (l == Lang.Ml) return MlNumbers.toDigits(text); val b = StringBuilder(); var at = 0
        for (f in find(text, l)) { if (f.row == null && (f.value < 2.9 || f.value < least && f.value % 1 == 0.0) || f.row != null && least > 3) continue; b.append(text, at, f.from); val old = text.substring(f.from, f.to); val end = if (l == Lang.En) "" else Regex("[\\p{L}\\p{M}]+$").find(old)?.value?.let { w -> (w.length - 1 downTo 1).map { w.substring(it) }.lastOrNull { tail.matches(plain(it)) } } ?: ""
            val h = f.value.toInt(); val m = Math.round((f.value - h) * 60).toInt(); b.append(f.row ?: if (f.time && m > 0) "$h:${"%02d".format(m)}" else show(f.value)).append(end); at = f.to }
        return b.append(text, at, text.length).toString()
    }
}
