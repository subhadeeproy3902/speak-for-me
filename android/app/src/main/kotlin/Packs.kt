package io.github.subhadeeproy3902.speakforme

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Fetch
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Native
import io.github.subhadeeproy3902.speakforme.ui.Pack
import io.github.subhadeeproy3902.speakforme.ui.Wait
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

/**
 * The downloads that make the phone understand and translate by itself. A stopped download carries on where it was, and every file is checked.
 * Files that somebody put into the app's folder `packs` with a cable are taken from there, so nobody has to load a gigabyte over a hotspot.
 */
class Packs(
    private val app: Context, http: OkHttpClient, private val scope: CoroutineScope,
    /** Null: it may load. Otherwise what it has to wait for. */ private val wait: () -> Wait?, private val changed: () -> Unit,
) {
    /** `bridges`: the translators in it. Each becomes one file that the engine reads directly, and what it was made of is thrown away. */
    private class Def(val id: String, val title: String, val text: String, val parts: List<Fetch.Part>, val bridges: List<String>) { val bytes = parts.sumOf { it.bytes }; val mb = (bytes / 1_000_000).toInt() }
    private val home = File(app.filesDir, "packs").apply { mkdirs() }; private val cable = app.getExternalFilesDir(null)?.let { File(it, "packs") }
    private val fetch = Fetch(http)
    private val jobs = HashMap<String, Job>(); private val progress = HashMap<String, Float>(); private val failed = HashSet<String>(); private val waits = HashMap<String, Wait>()
    /** What was asked for and is not finished. When the app was closed in the middle, it goes on at the next start. */ private val open = app.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private fun wanted() = open.getStringSet("wanted", emptySet()).orEmpty()
    private fun want(id: String, on: Boolean) = open.edit { putStringSet("wanted", if (on) wanted() + id else wanted() - id) }

    init {
        scope.launch(Dispatchers.IO) {
            home.listFiles()?.filter { it.isFile }?.forEach { it.delete() }          // the downloads of version 1.0 are of no use any more
            for (d in all) if (!done(d) && (d.id in wanted() || d.parts.any { p -> cable != null && File(cable, p.name).length() == p.bytes })) get(d.id)
        }
    }

    /** The folder of the part that understands speech. */
    val hear get() = File(home, "hear").takeIf { done(all[0]) }
    /** The folder of the translator from one language into another. */
    fun bridge(from: Lang, to: Lang) = name(from, to).let { n -> File(home, n).takeIf { made(n) } }
    fun name(from: Lang, to: Lang) = if (to == Lang.En) "indic-en" else if (from == Lang.En) "en-indic" else "indic-indic"
    /** Can the phone interpret between these two by itself? */
    fun can(both: Both) = hear != null && bridge(both.mine, both.theirs) != null && bridge(both.theirs, both.mine) != null

    private fun made(bridge: String) = File(home, bridge).let { d -> (listOf(BRIDGE) + SMALL).all { File(d, it).exists() } }
    private fun done(d: Def) = d.bridges.all(::made) && d.parts.all { p -> d.bridges.any { p.name.startsWith("$it/") } || File(home, p.name).exists() }
    /** Only what makes sense for the two languages. */
    fun list(both: Both): List<Pack> = synchronized(this) { all.filter { it.id == "hear" || (it.id == "english") == (Lang.En in both) || done(it) }.map { Pack(it.id, it.title, it.text, it.mb, done(it), progress[it.id], it.id in failed, waits[it.id]) } }
    /** Something is being downloaded, or waits for that. */ val busy get() = synchronized(this) { jobs.isNotEmpty() }

    fun get(id: String) { val d = all.first { it.id == id }
        synchronized(this) { if (jobs[id]?.isActive == true) return; failed -= id; progress[id] = 0f; want(id, true)
            jobs[id] = scope.launch(Dispatchers.IO) {
                val me = coroutineContext[Job]; var bad = false
                fun mine() = jobs[id] === me
                fun moved(n: Long) { synchronized(this@Packs) { if (mine()) progress[id] = n / d.bytes.toFloat() }; changed() }
                try {
                    var before = 0L
                    for (p in d.parts.filter { it.name.substringBefore('/') !in d.bridges }) { load(id, p) { moved(before + it) }; before += p.bytes }
                    for (b in d.bridges) {
                        val parts = d.parts.filter { it.name.startsWith("$b/") }
                        if (!made(b)) { for (p in parts) { load(id, p) { moved(before + it) }; before += p.bytes }; ensureActive(); make(b) } else before += parts.sumOf { it.bytes }
                    }
                } catch (e: IOException) { bad = true; Log.w("SpeakForMe", "download of $id: ${e.message}") }
                finally { synchronized(this@Packs) { if (mine()) { jobs -= id; progress -= id; waits -= id; if (bad) failed += id; if (done(d)) want(id, false) } }; changed() }
            }
        }
        changed()
    }
    private suspend fun load(id: String, p: Fetch.Part, progress: (Long) -> Unit) {
        val to = File(home, p.name).also { it.parentFile?.mkdirs() }; val near = cable?.let { File(it, p.name) }
        if (!to.exists() && near != null && near.length() == p.bytes) { Fetch.loading(to).let { near.copyTo(it, overwrite = true) } }      // its checksum is looked at like that of a download
        while (true) {
            // What is here already needs no internet, only its checksum is looked at.
            while (!to.exists() && Fetch.loading(to).length() < p.bytes) { val w = wait(); if (synchronized(this) { if (w == null) waits.remove(id) else waits.put(id, w) } != w) changed(); if (w == null) break; delay(1_000) }
            try { fetch.get(p, to, { wait() == null }, progress); break } catch (_: Fetch.Paused) {} catch (e: IOException) { if (wait() == null) throw e }
        }
        near?.delete()
    }
    /** Makes one file for the engine. It is there completely or not at all. */
    private fun make(b: String) {
        val dir = File(home, b); val half = File(dir, "$BRIDGE.part"); half.delete(); Engines.ready()
        val wrong = Native.build(app.assets.open("bridge/$b.txt").use { it.readBytes() }, dir.path.toByteArray(), half.path.toByteArray()).decodeToString()
        if (wrong.isNotEmpty() || !half.renameTo(File(dir, BRIDGE))) { half.delete(); throw IOException("making $b: $wrong") }
        dir.listFiles()?.filter { it.name != BRIDGE && it.name !in SMALL }?.forEach { it.delete() }
    }
    val roomMb get() = (home.usableSpace / 1_000_000).toInt()
    /** Is there room for it, with something to spare? While it is being made, a translator takes twice its size. */
    fun fits(id: String): Boolean { val d = all.first { it.id == id }; val there = d.parts.sumOf { p -> File(home, p.name).let { it.length() + Fetch.loading(it).length() } }; return d.bytes - there + (if (d.bridges.isEmpty()) 0 else 340_000_000L) + 200_000_000 < home.usableSpace }
    fun stop(id: String) { synchronized(this) { jobs.remove(id)?.cancel(); progress -= id; waits -= id; want(id, false) }; changed() }
    fun delete(id: String) { stop(id); val d = all.first { it.id == id }; d.parts.map { it.name.substringBefore('/') }.distinct().forEach { File(home, it).deleteRecursively() }; changed() }

    companion object {
        /** The file the engine reads, and the ones for cutting text into pieces. */
        const val BRIDGE = "bridge.bin"; val SMALL = listOf("model.SRC", "model.TGT", "dict.SRC.json", "dict.TGT.json")
        private const val HF = "https://huggingface.co"
        private fun part(dir: String, from: String, file: String, bytes: Long, sum: String) = Fetch.Part("$dir/$file", "$from/$file", bytes, sum)
        private val hear = "$HF/SumanthBolle/SraVaani-1.5-sherpa-onnx-int8/resolve/871128932345eabad1e0510a98e61f3cc154f896".let { from -> listOf(
            part("hear", from, "decoder.int8.onnx", 13785942, "bef88379ff35cc7c886a71c412b10fe8308e86602711cf6c24381b6727015e3e"),
            part("hear", from, "encoder.int8.onnx", 476457212, "84ab83dda5fc5ac999635ce9655df38df524b65bd30e594de03e34123943ff6f"),
            part("hear", from, "joiner.int8.onnx", 11630107, "9ca7d313aff1c9e6c35b441ee71e0ecd9d8ca5b204c7dc5f25cb959de111c63f"),
            part("hear", from, "tokens.txt", 294083, "c7ec5663275afc974ef21cc412c46e6210befdb42b2a5b54df9fd895451be1a6")) }
        private val indicIndic = "$HF/hari31416/indictrans2-indic-indic-dist-320M-ONNX-int8/resolve/b04956dee2f2a3e06e44bf09f8d654a6b81af99a".let { from -> listOf(
            part("indic-indic", from, "decoder_shared.onnx.data", 203048944, "5b35423deb71577d1bb95d7abb702042bdf5724846e8b21a8cb9f6757c54dfd7"),
            part("indic-indic", from, "dict.SRC.json", 3391208, "3d3b180702520742dec423a5a7f7b4e3dad399d69e40ca7df294a1567884bed5"),
            part("indic-indic", from, "dict.TGT.json", 3390440, "f7817850c9e4b99c59fad57d0611c7720f1921f215e6f247cf25d52eff7f1146"),
            part("indic-indic", from, "encoder_model.onnx", 831435, "0b965dfef8d5ba16603a9fbcc9d326acf6438e2768c52f6816004d9956e15810"),
            part("indic-indic", from, "encoder_model.onnx.data", 120068096, "914b82d0a08240d8cc133034a0958733ffc4d98b13a69111029ed8a85a9c159b"),
            part("indic-indic", from, "model.SRC", 3256903, "ac9257c8e76b8b607705b959cc3d075656ea33032f7a974e467b8941df6e98d4"),
            part("indic-indic", from, "model.TGT", 3256903, "ac9257c8e76b8b607705b959cc3d075656ea33032f7a974e467b8941df6e98d4")) }
        private val indicEn = "$HF/hari31416/indictrans2-indic-en-dist-200M-ONNX-int8/resolve/a7ecdc0ba73148c6e1d051ca372332471d8aff4f".let { from -> listOf(
            part("indic-en", from, "decoder_shared.onnx.data", 110052040, "abe939ce4d60bcbb9744790640188686c8af084083eb50d63bdbb7266a325d9a"),
            part("indic-en", from, "dict.SRC.json", 3391208, "3d3b180702520742dec423a5a7f7b4e3dad399d69e40ca7df294a1567884bed5"),
            part("indic-en", from, "dict.TGT.json", 644755, "13c3a162fe655dbe99c790a413675c5d0634cd771fadcefe8d407676a7d1a311"),
            part("indic-en", from, "encoder_model.onnx", 831436, "79dd1c3d9f90f8bbd48effcc2d150616ac3a97525c8081481f14cd5095567ca6"),
            part("indic-en", from, "encoder_model.onnx.data", 120068096, "6c402df00dfc45a69607e0231e1e5fd884508b19ca664836c94dd61bfa1ba137"),
            part("indic-en", from, "model.SRC", 3256903, "ac9257c8e76b8b607705b959cc3d075656ea33032f7a974e467b8941df6e98d4"),
            part("indic-en", from, "model.TGT", 759425, "3cedc5cbcc740369b76201942a0f096fec7287fee039b55bdb956f301235b914")) }
        private val enIndic = "$HF/hari31416/indictrans2-en-indic-dist-200M-ONNX-int8/resolve/1eaa43a3fb76f382f1b22c76e56f6ab4926ad68b".let { from -> listOf(
            part("en-indic", from, "decoder_shared.onnx.data", 203048944, "902314746ac629ae2ff584709c03eecdb0b3f7be4fb70ce0ff1bfbe66f14e574"),
            part("en-indic", from, "dict.SRC.json", 645314, "c6f65113581422c8777991d3770123c63447fe63dc5f3e8f4187eeff7553a689"),
            part("en-indic", from, "dict.TGT.json", 3390440, "f7817850c9e4b99c59fad57d0611c7720f1921f215e6f247cf25d52eff7f1146"),
            part("en-indic", from, "encoder_model.onnx", 831399, "87c3d6c6fbc48d9d7081927f3bd59915d5443a06cb63460e0d3705bae74de5a9"),
            part("en-indic", from, "encoder_model.onnx.data", 73791488, "71a4d119514411a3cb3f9d76d2d88d5c4eac7c8e907397d62d5b29e2468a0c16"),
            part("en-indic", from, "model.SRC", 759425, "3cedc5cbcc740369b76201942a0f096fec7287fee039b55bdb956f301235b914"),
            part("en-indic", from, "model.TGT", 3256903, "ac9257c8e76b8b607705b959cc3d075656ea33032f7a974e467b8941df6e98d4")) }
        private val all = listOf(
            Def("hear", "Hearing", "Understands Malayalam, Bengali, Hindi and English.", hear, emptyList()),
            Def("indic", "Malayalam, Bengali, Hindi", "Translates between them.", indicIndic, listOf("indic-indic")),
            Def("english", "English", "Translates to and from English.", indicEn + enIndic, listOf("indic-en", "en-indic")),
        )
    }
}
