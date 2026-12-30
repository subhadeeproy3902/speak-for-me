package io.github.subhadeeproy3902.speakforme

import android.content.Context
import androidx.core.content.edit
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.Pace
import io.github.subhadeeproy3902.speakforme.ui.Prefs
import io.github.subhadeeproy3902.speakforme.ui.Shade
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore

/** Everything the app remembers. It all stays on the phone, and is left out of backups. */
class Store(app: Context) {
    private val p = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val past = File(app.filesDir, "history.jsonl")

    fun prefs(): Prefs {
        val d = Prefs(); val both = (Lang.of(p.getString("read", null)) ?: d.read).let { d.both.mine(it) }.let { b -> Lang.of(p.getString("theirs", null))?.takeIf { it != b.mine }?.let { b.theirs(it) } ?: b }
        return Prefs(
            read = both.mine, theirs = both.theirs, met = p.getBoolean("met", d.met), mobile = p.getBoolean("mobile", d.mobile),
            auto = p.getBoolean("auto", d.auto), pace = Pace.entries.firstOrNull { it.name == p.getString("pace", null) } ?: d.pace, aloud = p.getBoolean("aloud", d.aloud),
            original = p.getBoolean("original", d.original), manglish = p.getBoolean("manglish", d.manglish), captions = p.getBoolean("captions", d.captions), keep = p.getBoolean("keep", d.keep),
            log = p.getBoolean("log", d.log), shade = Shade.entries.firstOrNull { it.name == p.getString("shade", null) } ?: d.shade,
            saved = runCatching { JSONArray(p.getString("saved", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Phrase(Phrase.Group.Mine, it.getString("mine"), it.getString("mine"), it.getString("mine"), it.getString("ml"), own = true) } } }.getOrDefault(emptyList()),
        )
    }
    fun save(x: Prefs) = p.edit {
        putString("read", x.read.code); putString("theirs", x.theirs.code); putBoolean("met", x.met); putBoolean("mobile", x.mobile); putBoolean("auto", x.auto); putString("pace", x.pace.name); putBoolean("aloud", x.aloud)
        putBoolean("original", x.original); putBoolean("manglish", x.manglish); putBoolean("captions", x.captions); putBoolean("keep", x.keep); putBoolean("log", x.log); putString("shade", x.shade.name)
        putString("saved", JSONArray(x.saved.map { JSONObject().put("mine", it.en).put("ml", it.ml) }).toString())
    }

    /** Was it listening when the phone went off? */
    var wasOn get() = p.getBoolean("wasOn", false); set(v) = p.edit { putBoolean("wasOn", v) }

    // Versions before 31 December 2026 could use a key for Google. It is of no use any more, so it goes, and so does the lock it was kept with.
    init { if (p.contains("key") || p.contains("voice3")) { p.edit { for (k in listOf("key", "voice3", "voice2", "voice", "offlineOnly", "day", "bytes")) remove(k) }; runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("google") } } } }

    // ---------------------------------------- past conversations, as text only

    @Synchronized fun remember(l: Line, at: Long) { past.appendText(JSONObject().put("at", at).put("me", l.who == Who.Me).put("heard", l.heard).put("said", l.said).put("lang", l.lang?.code ?: "").toString() + "\n") }
    @Synchronized fun history(): List<Line> {
        if (!past.exists()) return emptyList(); val all = past.readLines(); if (all.size > 3000) past.writeText(all.takeLast(2000).joinToString("\n") + "\n")
        return all.takeLast(500).mapIndexedNotNull { i, s -> runCatching { JSONObject(s).let { Line(i.toLong(), if (it.getBoolean("me")) Who.Me else Who.Them, it.getLong("at"), it.getString("heard"), it.getString("said"), Lang.of(it.getString("lang")), false) } }.getOrNull() }
    }
    @Synchronized fun forgetHistory() { past.delete() }
}
