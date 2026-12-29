package io.github.subhadeeproy3902.speakforme

import android.content.Context
import io.github.subhadeeproy3902.speakforme.core.Fetch
import io.github.subhadeeproy3902.speakforme.core.Both
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.ui.Pack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException

/** The optional downloads for talking without the internet. A stopped download carries on where it was, and every file is checked. */
class Packs(app: Context, http: OkHttpClient, private val scope: CoroutineScope, private val changed: () -> Unit) {
    private class Def(val id: String, val title: String, val text: String, val parts: List<Fetch.Part>) { val mb = (parts.sumOf { it.bytes } / 1_000_000).toInt() }
    private val home = File(app.filesDir, "packs").apply { mkdirs() }
    private val fetch = Fetch(http)
    private val jobs = HashMap<String, Job>(); private val progress = HashMap<String, Float>(); private val failed = HashSet<String>()

    private companion object {
        const val HF = "https://huggingface.co"; const val MOZ = "https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/models"
        val all = listOf(
            Def("ml", "Hear Malayalam", "Understands spoken Malayalam.", listOf(Fetch.Part("ml.onnx", "$HF/csndhanasekar/sherpa-onnx-indicconformer-ml-int8/resolve/394e2c20b57eb0db12839ecff00f904a55ea9f47/model.int8.onnx", 137563723, "357382eb9ad4ef45c9269042af953e627ec9ca66a396cad1a2f4ed8562c012a1"))),
            Def("en", "Hear English", "Understands spoken English.", listOf(Fetch.Part("en.onnx", "$HF/OpenVoiceOS-Model-Exports/nvidia-parakeet-tdt_ctc-110m-onnx/resolve/main/model.int8.onnx", 131651549, "e383a76f912fd687eeef4b7c2b4ffffe3f02dc4913d6bb8d5304e5d950806a84"))),
            Def("hi", "Hindi", "Understands and writes Hindi.", listOf(
                Fetch.Part("hi.onnx", "$HF/OpenVoiceOS-Model-Exports/ai4bharat-indicconformer-hi-onnx/resolve/8960b8611af5b8c375d442d52907360176410c8b/model.int8.onnx", 137677313, "c2044177b6d44494fe40be755466845a4c7bd1b5a5d1f6a15b33b2b4ba6011cd"),
                Fetch.Part("enhi.bin", "$MOZ/en-hi/h1-2025_KoJuCNf_Q42R2Bz6j2jlOQ/exported/model.enhi.intgemm.alphas.bin.gz", 12736263, "72i9hEte0zAjJYaazK9DUw=="), Fetch.Part("enhi.spm", "$MOZ/en-hi/h1-2025_KoJuCNf_Q42R2Bz6j2jlOQ/exported/vocab.enhi.spm.gz", 430026, "fDOKjSWKRQA6R6SVOtuFtQ=="),
                Fetch.Part("hien.bin", "$MOZ/hi-en/h1-2025_IcUQD-GbSJWB6WV08oDoEw/exported/model.hien.intgemm.alphas.bin.gz", 12752013, "W5+xG0z6sqHkzyl4pgOHjQ=="), Fetch.Part("hien.spm", "$MOZ/hi-en/h1-2025_IcUQD-GbSJWB6WV08oDoEw/exported/vocab.hien.spm.gz", 430096, "Cs7eJVbOwEsYU2/e8ELWJA=="))),
            Def("bn", "Bengali", "Understands and writes Bengali.", listOf(
                Fetch.Part("bn.onnx", "$HF/OpenVoiceOS-Model-Exports/ai4bharat-indicconformer-bn-onnx/resolve/main/model.int8.onnx", 137677313, "800f1dd216bc85ebd0ab9b18f35e83d34665b61f24db382683a68616922bf753"),
                Fetch.Part("enbn.bin", "$MOZ/en-bn/h1-2025_TYlSskC_Sk6lBlfWRetXmg/exported/model.enbn.intgemm.alphas.bin.gz", 12821521, "yibQ7KAUnNBtuGo1QJTFxQ=="), Fetch.Part("enbn.spm", "$MOZ/en-bn/h1-2025_TYlSskC_Sk6lBlfWRetXmg/exported/vocab.enbn.spm.gz", 437373, "ObmG4G9OSw8bsEEskssaLA=="),
                Fetch.Part("bnen.bin", "$MOZ/bn-en/h1-2025_XcpBlhA1SyOJCH2UzoIMyQ/exported/model.bnen.intgemm.alphas.bin.gz", 12665857, "IWHpj7qbsq1O902Z/cNFhA=="), Fetch.Part("bnen.spm", "$MOZ/bn-en/h1-2025_XcpBlhA1SyOJCH2UzoIMyQ/exported/vocab.bnen.spm.gz", 437571, "P80JXlIiusHKdoxdajJtaQ=="))),
        )
    }

    fun has(name: String) = File(home, name).takeIf { it.exists() }
    private fun done(d: Def) = d.parts.all { has(it.name) != null }
    /** Only what makes sense for the two languages. */
    fun list(both: Both): List<Pack> = synchronized(this) { all.filter { Lang.of(it.id)!! in both || done(it) }.map { Pack(it.id, it.title, it.text, it.mb, done(it), progress[it.id], it.id in failed) } }

    fun get(id: String) { val d = all.first { it.id == id }
        synchronized(this) { if (jobs[id]?.isActive == true) return; failed -= id; progress[id] = 0f
            jobs[id] = scope.launch(Dispatchers.IO) {
                var bad = false; val all = d.parts.sumOf { it.bytes }.toFloat()
                try {
                    var before = 0L
                    for (p in d.parts) { fetch.get(p, File(home, p.name)) { n -> synchronized(this@Packs) { if (jobs[id] === coroutineContext[Job]) progress[id] = (before + n) / all }; changed() }; before += p.bytes }
                } catch (_: IOException) { bad = true }
                finally { synchronized(this@Packs) { if (jobs[id] === coroutineContext[Job]) { jobs -= id; progress -= id; if (bad) failed += id } }; changed() }
            }
        }
        changed()
    }
    /** Is there room for it, with something to spare? */
    fun fits(id: String) = all.first { it.id == id }.parts.sumOf { it.bytes } + 200_000_000 < home.usableSpace
    fun stop(id: String) { synchronized(this) { jobs.remove(id)?.cancel(); progress -= id }; changed() }
    fun delete(id: String) { stop(id); all.first { it.id == id }.parts.forEach { File(home, it.name).delete(); Fetch.loading(File(home, it.name)).delete() }; changed() }
}
