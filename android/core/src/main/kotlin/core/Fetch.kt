package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** Downloads big files over bad connections. A broken download carries on where it was, and nothing is used before its checksum is right. */
class Fetch(http: OkHttpClient, private val rest: Long = 2_000) {
    class Part(val name: String, val url: String, /** As downloaded. */ val bytes: Long, /** sha256 in hex, or md5 in base64. */ val check: String)
    private val http = http.newBuilder().readTimeout(30, TimeUnit.SECONDS).pingInterval(0, TimeUnit.SECONDS).build()

    /** It may not go on right now, for example because the Wi-Fi is gone. What is there stays. */
    class Paused : IOException("paused")
    /** Ends when the file is there and complete. Files ending in .gz are unpacked. `may` is asked all the time whether the internet may be used. */
    suspend fun get(p: Part, to: File, may: () -> Boolean = { true }, progress: (Long) -> Unit = {}) {
        var tries = 0
        while (!to.exists()) {
            val before = loading(to).length()
            try { runInterruptible(Dispatchers.IO) { load(p, loading(to), progress, may); check(p, loading(to)); place(p, loading(to), to) } } catch (e: Paused) { throw e } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (loading(to).length() > before) tries = 0          // it moved forward, so keep going
                if (++tries > 4) throw e
                delay(rest * tries)
            }
        }
    }
    private fun load(p: Part, f: File, progress: (Long) -> Unit, may: () -> Boolean) {
        if (f.length() > p.bytes) f.delete()
        if (f.length() == p.bytes) return
        if (!may()) throw Paused()
        http.newCall(Request.Builder().url(p.url).header("Range", "bytes=${f.length()}-").header("Accept-Encoding", "identity").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("${r.code}")
            RandomAccessFile(f, "rw").use { out ->
                if (r.code == 206) out.seek(out.length()) else out.setLength(0)      // some servers start from the beginning again
                val b = ByteArray(1 shl 16); val s = r.body.byteStream(); var shown = 0L
                while (true) { val n = s.read(b); if (n < 0) break; out.write(b, 0, n); if (out.filePointer - shown > 700_000) { shown = out.filePointer; progress(shown); if (!may()) throw Paused() } }
            }
        }
        if (f.length() != p.bytes) throw IOException("${f.length()} of ${p.bytes}")
    }
    private fun check(p: Part, f: File) {
        val hex = p.check.length == 64; val sum = MessageDigest.getInstance(if (hex) "SHA-256" else "MD5")
        f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; sum.update(b, 0, n) } }
        val got = sum.digest().let { d -> if (hex) d.joinToString("") { "%02x".format(it) } else Base64.getEncoder().encodeToString(d) }
        if (got != p.check) { f.delete(); throw IOException("damaged") }
    }
    private fun place(p: Part, f: File, to: File) {
        if (!p.url.endsWith(".gz")) { if (!f.renameTo(to)) throw IOException("rename"); return }
        val open = File(to.path + ".open"); GZIPInputStream(f.inputStream().buffered()).use { i -> open.outputStream().use { i.copyTo(it) } }
        if (!open.renameTo(to)) throw IOException("rename"); f.delete()
    }
    companion object { /** Where a download lives until it is complete. */ fun loading(to: File) = File(to.path + ".part") }
}
