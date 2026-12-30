package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.random.Random

/** Big downloads over a line that breaks. */
class FetchTest {
    @get:Rule val dir = TemporaryFolder()
    private val data = Random(7).nextBytes(3_000_000)
    private val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    /** Sends at most `most` bytes per request, then hangs up in the middle. */
    private class Shaky(val data: ByteArray, val most: Int = Int.MAX_VALUE, val ranges: Boolean = true, val slow: Boolean = false) : Dispatcher() {
        val asked = ArrayList<String?>()
        override fun dispatch(request: RecordedRequest): MockResponse {
            val r = request.headers["Range"]; asked += r; val from = if (ranges) r?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0 else 0
            val b = MockResponse.Builder().code(if (ranges && r != null) 206 else 200); val left = data.size - from; val n = minOf(most, left)
            b.body(Buffer().write(data, from, n)); if (n < left) b.setHeader("Content-Length", left).onResponseEnd(SocketEffect.CloseSocket()); if (slow) b.throttleBody(100_000, 100, TimeUnit.MILLISECONDS)
            return b.build()
        }
    }
    private fun with(server: Shaky, job: suspend (String, File) -> Unit) = MockWebServer().use { s -> s.dispatcher = server; s.start(); runBlocking { job(s.url("/model").toString(), File(dir.root, "model")) } }
    private val fetch = Fetch(OkHttpClient(), rest = 10)

    @Test fun wholeFile() = Shaky(data).let { s -> with(s) { url, f -> var seen = 0L; fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f) { seen = it }; assertArrayEquals(data, f.readBytes()); assertTrue(seen > 2_000_000); assertFalse(Fetch.loading(f).exists()) } }
    @Test fun aLineThatKeepsBreaking() = Shaky(data, most = 400_000).let { s -> with(s) { url, f -> fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f); assertArrayEquals(data, f.readBytes()); assertEquals(8, s.asked.size); assertTrue("${s.asked}", s.asked.last()!!.removePrefix("bytes=").removeSuffix("-").toInt() > 2_000_000) } }
    @Test fun carriesOnAfterTheAppWasClosed() = Shaky(data).let { s -> with(s) { url, f -> Fetch.loading(f).writeBytes(data.copyOf(1_000_000)); fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f); assertArrayEquals(data, f.readBytes()); assertEquals(listOf<String?>("bytes=1000000-"), s.asked) } }
    @Test fun aServerThatOnlySendsEverything() = Shaky(data, ranges = false).let { s -> with(s) { url, f -> Fetch.loading(f).writeBytes(ByteArray(1_000_000)); fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f); assertArrayEquals(data, f.readBytes()) } }
    @Test fun damagedFilesAreNeverUsed() = Shaky(data).let { s -> with(s) { url, f -> val e = runCatching { fetch.get(Fetch.Part("m", url, data.size.toLong(), "0".repeat(64)), f) }.exceptionOrNull(); assertTrue("$e", e is IOException); assertFalse(f.exists()); assertFalse(Fetch.loading(f).exists()) } }
    @Test fun aDamagedStartIsLoadedAgain() = Shaky(data).let { s -> with(s) { url, f -> Fetch.loading(f).writeBytes(ByteArray(1_000_000)); fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f); assertArrayEquals(data, f.readBytes()); assertEquals(2, s.asked.size) } }
    @Test fun packedFiles() { val z = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(data) } }.toByteArray(); val md5 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(z)); with(Shaky(z)) { url, f -> fetch.get(Fetch.Part("m", "$url.gz", z.size.toLong(), md5), f); assertArrayEquals(data, f.readBytes()); assertEquals(listOf("model"), dir.root.list()!!.toList()) } }
    @Test fun missingFile() = Shaky(data).let { s -> with(s) { _, f -> MockWebServer().use { m -> repeat(9) { m.enqueue(MockResponse.Builder().code(404).build()) }; m.start(); assertTrue(runCatching { fetch.get(Fetch.Part("m", m.url("/x").toString(), 5, sha), f) }.exceptionOrNull() is IOException) } } }
    /** The Wi-Fi is gone in the middle: not one more byte over mobile data, and later it goes on where it was. */
    @Test fun waitsForWifi() = Shaky(data, slow = true).let { s -> with(s) { url, f -> var wifi = true; var seen = 0L; val p = Fetch.Part("m", url, data.size.toLong(), sha)
        val e = runCatching { fetch.get(p, f, { wifi }) { seen = it; if (it > 700_000) wifi = false } }.exceptionOrNull(); assertTrue("$e", e is Fetch.Paused); assertEquals(1, s.asked.size); val had = Fetch.loading(f).length(); assertTrue("$had", had in 700_000..1_700_000); assertFalse(f.exists())
        assertTrue(runCatching { fetch.get(p, f, { wifi }) }.exceptionOrNull() is Fetch.Paused); assertEquals("it does not even knock", 1, s.asked.size); wifi = true; fetch.get(p, f, { wifi }); assertArrayEquals(data, f.readBytes()); assertEquals("bytes=$had-", s.asked[1]) } }
    @Test fun stopping() = Shaky(data, slow = true).let { s -> with(s) { url, f -> runBlocking { val j = launch(Dispatchers.Default) { try { fetch.get(Fetch.Part("m", url, data.size.toLong(), sha), f) } catch (e: CancellationException) { throw e } }; delay(700); val t = System.nanoTime(); j.cancelAndJoin(); assertTrue(System.nanoTime() - t < 1_000_000_000); assertTrue(j.isCancelled); assertFalse(f.exists()); assertTrue(Fetch.loading(f).length() > 0) } } }
}
