package io.github.subhadeeproy3902.speakforme

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.Pace
import io.github.subhadeeproy3902.speakforme.ui.Prefs
import io.github.subhadeeproy3902.speakforme.ui.Shade
import io.github.subhadeeproy3902.speakforme.ui.Voices
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Everything the app remembers. It all stays on the phone, and is left out of backups. */
class Store(app: Context) {
    private val p = app.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val past = File(app.filesDir, "history.jsonl")

    fun prefs(): Prefs {
        val d = Prefs(); val both = (Lang.of(p.getString("read", null)) ?: d.read).let { d.both.mine(it) }.let { b -> Lang.of(p.getString("theirs", null))?.takeIf { it != b.mine }?.let { b.theirs(it) } ?: b }
        return Prefs(
            read = both.mine, theirs = both.theirs, voice = p.getString("voice2", null)?.takeIf { v -> Voices.all.any { it.first == v } } ?: d.voice,
            auto = p.getBoolean("auto", d.auto), pace = Pace.entries.firstOrNull { it.name == p.getString("pace", null) } ?: d.pace, aloud = p.getBoolean("aloud", d.aloud),
            original = p.getBoolean("original", d.original), manglish = p.getBoolean("manglish", d.manglish), captions = p.getBoolean("captions", d.captions), keep = p.getBoolean("keep", d.keep),
            offlineOnly = p.getBoolean("offlineOnly", d.offlineOnly), log = p.getBoolean("log", d.log), shade = Shade.entries.firstOrNull { it.name == p.getString("shade", null) } ?: d.shade,
            saved = runCatching { JSONArray(p.getString("saved", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Phrase(Phrase.Group.Mine, it.getString("mine"), it.getString("mine"), it.getString("mine"), it.getString("ml"), own = true) } } }.getOrDefault(emptyList()),
        )
    }
    fun save(x: Prefs) = p.edit {
        putString("read", x.read.code); putString("theirs", x.theirs.code); putString("voice2", x.voice); putBoolean("auto", x.auto); putString("pace", x.pace.name); putBoolean("aloud", x.aloud)
        putBoolean("original", x.original); putBoolean("manglish", x.manglish); putBoolean("captions", x.captions); putBoolean("keep", x.keep); putBoolean("offlineOnly", x.offlineOnly); putBoolean("log", x.log); putString("shade", x.shade.name)
        putString("saved", JSONArray(x.saved.map { JSONObject().put("mine", it.en).put("ml", it.ml) }).toString())
    }

    /** Was it listening when the phone went off? */
    var wasOn get() = p.getBoolean("wasOn", false); set(v) = p.edit { putBoolean("wasOn", v) }

    // ---------------------------------------- the Google key, locked with a key that never leaves the phone's secure chip

    private fun lock(): SecretKey {
        val s = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (s.getKey("google", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("google", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }
    var key: String? = p.getString("key", null)?.let { runCatching { val b = Base64.decode(it, Base64.NO_WRAP); Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, lock(), GCMParameterSpec(128, b, 0, 12)); String(doFinal(b, 12, b.size - 12)) } }.getOrNull() }
        set(v) { field = v; p.edit { if (v == null) remove("key") else Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, lock()); putString("key", Base64.encodeToString(iv + doFinal(v.toByteArray()), Base64.NO_WRAP)) } } }

    // ---------------------------------------- past conversations, as text only

    @Synchronized fun remember(l: Line, at: Long) { past.appendText(JSONObject().put("at", at).put("me", l.who == Who.Me).put("heard", l.heard).put("said", l.said).put("lang", l.lang?.code ?: "").toString() + "\n") }
    @Synchronized fun history(): List<Line> {
        if (!past.exists()) return emptyList(); val all = past.readLines(); if (all.size > 3000) past.writeText(all.takeLast(2000).joinToString("\n") + "\n")
        return all.takeLast(500).mapIndexedNotNull { i, s -> runCatching { JSONObject(s).let { Line(i.toLong(), if (it.getBoolean("me")) Who.Me else Who.Them, it.getLong("at"), it.getString("heard"), it.getString("said"), Lang.of(it.getString("lang")), false) } }.getOrNull() }
    }
    @Synchronized fun forgetHistory() { past.delete() }

    // ---------------------------------------- mobile data used today

    fun used(bytes: Long): Int { val today = LocalDate.now().toString(); val n = (if (p.getString("day", "") == today) p.getLong("bytes", 0) else 0) + bytes; if (bytes > 0) p.edit { putString("day", today); putLong("bytes", n) }; return (n / 1_000_000).toInt() }
}
