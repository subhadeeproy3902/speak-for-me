package io.github.subhadeeproy3902.speakforme.core

/** Finds prices in a translated sentence, so the screen can show them big. */
object Money {
    data class Price(val from: Int, val to: Int, val rupees: String)

    private val words = mapOf("a" to 1L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L, "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L, "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "thirteen" to 13L, "fourteen" to 14L, "fifteen" to 15L, "sixteen" to 16L, "seventeen" to 17L, "eighteen" to 18L, "nineteen" to 19L, "twenty" to 20L, "thirty" to 30L, "forty" to 40L, "fifty" to 50L, "sixty" to 60L, "seventy" to 70L, "eighty" to 80L, "ninety" to 90L)
    private val scales = mapOf("hundred" to 100L, "thousand" to 1000L, "lakh" to 100_000L, "lakhs" to 100_000L, "crore" to 10_000_000L)
    private const val NUM = """[0-9०-९০-৯][0-9०-९০-৯,]*(?:\.[0-9०-९০-৯]+)?"""
    private const val RUPEE = """(?:rupees?|rs\.?|inr|₹|रुपये|रुपए|रुपया|रुपयों|রুপি|টাকা)"""
    private val digits = Regex("""(?:(?:₹|rs\.?|inr)\s*($NUM))(?:\s*$RUPEE)?|($NUM)\s*(?:/-|$RUPEE)""", RegexOption.IGNORE_CASE)
    private val spoken = Regex("""\b((?:(?:${(words.keys + scales.keys).sortedByDescending { it.length }.joinToString("|")}|and)[\s-]+)+)rupees?\b""", RegexOption.IGNORE_CASE)

    fun find(text: String): List<Price> {
        val out = ArrayList<Price>()
        for (m in digits.findAll(text)) {
            val raw = (m.groups[1] ?: m.groups[2])!!.value.map { if (it in '०'..'९') '0' + (it - '०') else if (it in '০'..'৯') '0' + (it - '০') else it }.joinToString("").trim(',')
            pretty(raw)?.let { out += Price(m.range.first, m.range.last + 1, it) }
        }
        for (m in spoken.findAll(text)) {
            val w = m.groupValues[1].lowercase().split(Regex("[\\s-]+")).filter { it.isNotEmpty() }
            val from = m.range.first + if (w.first() == "and") m.value.indexOfFirst { it.isWhitespace() } + 1 else 0
            value(w)?.let { out += Price(from, m.range.last + 1, pretty("$it")!!) }
        }
        return out.sortedBy { it.from }
    }

    private fun value(w: List<String>): Long? {
        var total = 0L; var part = 0L
        for (x in w) when {
            x == "and" -> {}
            x in words -> part += words.getValue(x)
            x == "hundred" -> part = maxOf(part, 1) * 100
            else -> { total += maxOf(part, 1) * scales.getValue(x); part = 0 }
        }
        return (total + part).takeIf { it > 0 }
    }

    /** 125000 becomes ₹1,25,000, the way it is written in India. */
    private fun pretty(raw: String): String? {
        val whole = raw.replace(",", "").substringBefore('.').trimStart('0').ifEmpty { "0" }
        if (whole.length > 9 || whole.any { !it.isDigit() }) return null
        val cents = raw.substringAfter('.', "").takeIf { it.isNotEmpty() && it.any { c -> c != '0' } }?.let { ".$it" } ?: ""
        val tail = whole.takeLast(3); var head = whole.dropLast(3); val parts = ArrayList<String>()
        while (head.isNotEmpty()) { parts.add(0, head.takeLast(2)); head = head.dropLast(2) }
        return "₹" + (parts + tail).joinToString(",") + cents
    }
}
