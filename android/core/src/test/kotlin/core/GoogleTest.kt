package io.github.subhadeeproy3902.speakforme.core

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

/** Typed text, photos and voices, against a stand-in that answers in Google's documented format. */
class GoogleTest {
    private fun with(vararg answers: MockResponse, job: suspend (Google, MockWebServer) -> Unit) = MockWebServer().use { s -> answers.forEach { s.enqueue(it) }; s.start(); runBlocking { job(Google(okhttp3.OkHttpClient(), { "k" }, s.url("").toString().trimEnd('/')), s) } }
    private fun ok(content: JSONObject) = MockResponse.Builder().body(JSONObject().put("steps", listOf(JSONObject().put("type", "thought").put("signature", "x"), JSONObject().put("type", "model_output").put("content", listOf(content)))).toString()).build()
    private fun text(json: String) = ok(JSONObject().put("type", "text").put("text", json))
    private fun no(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()
    private suspend fun why(job: suspend () -> Unit) = try { job(); null } catch (p: Google.Problem) { p.why }

    @Test fun typedText() = with(text("""{"translation":" നാളെ വരാം "}""")) { g, s ->
        assertEquals("നാളെ വരാം", g.translate("I'll come tomorrow", Lang.Ml)); val r = s.takeRequest(); val b = JSONObject(r.body!!.utf8())
        assertEquals("/v1beta/interactions", r.url.encodedPath); assertEquals("k", r.headers["x-goog-api-key"]); assertNull(r.url.query); assertFalse(b.getBoolean("store")); assertEquals("I'll come tomorrow", b.getJSONArray("input").getJSONObject(0).getString("text"))
    }
    @Test fun typedTextBetweenAnyTwo() = with(text("""{"translation":"আমি কাল আসব"}"""), text("""{"translation":"I'll come"}""")) { g, s ->
        g.translate("मैं कल आऊँगा", Lang.Bn, Lang.Hi); val a = JSONObject(s.takeRequest().body!!.utf8()).getString("system_instruction"); assertTrue(a, "Bengali letters" in a && "আপনি" in a && "Hindi" in a && "Malayalam" !in a)
        g.translate("আমি আসব", Lang.En, Lang.Bn); val b = JSONObject(s.takeRequest().body!!.utf8()).getString("system_instruction"); assertTrue(b, "spoken English" in b && "likely Bengali" in b && "Malayalam" !in b)
    }
    @Test fun photo() = with(text("""{"lines":[{"written":"ഊണ് തയ്യാർ","meaning":"Meals ready"},{"written":"x","meaning":" "}]}""")) { g, s -> assertEquals(listOf("ഊണ് തയ്യാർ" to "Meals ready"), g.read(byteArrayOf(1, 2, 3), Lang.En)); assertEquals("AQID", JSONObject(s.takeRequest().body!!.utf8()).getJSONArray("input").getJSONObject(0).getString("data")) }
    @Test fun voice() {
        val pcm = byteArrayOf(0xE8.toByte(), 3, 0xD0.toByte(), 7); val head = "RIFF....WAVEfmt ".toByteArray() + byteArrayOf(16, 0, 0, 0, 1, 0, 1, 0, 0x80.toByte(), 0x3e, 0, 0, 0, 0x7d, 0, 0, 2, 0, 16, 0) + "data".toByteArray() + byteArrayOf(4, 0, 0, 0) + pcm
        with(ok(JSONObject().put("type", "audio").put("data", Base64.getEncoder().encodeToString(head)))) { g, _ -> val v = g.speak("നന്ദി", "Kore"); assertEquals(16000, v.rate); assertEquals(listOf<Short>(1000, 2000), v.pcm.toList()) }
        assertEquals(24000, Google.wav(byteArrayOf(1, 0)).rate)
    }
    @Test fun problemsInPlainTerms() = with(no(400, """{"error":{"message":"API key not valid."}}"""), no(429, "RESOURCE_EXHAUSTED"), no(503, "overloaded"), text("not json"), MockResponse.Builder().body("{}").build()) { g, _ ->
        assertEquals(Trouble.BadKey, g.test("bad")); assertEquals(Trouble.Limit, why { g.translate("a", Lang.Ml) }); assertEquals(Trouble.Busy, why { g.translate("a", Lang.Ml) }); assertEquals(Trouble.Busy, why { g.translate("a", Lang.Ml) }); assertNull(g.test("good"))
    }
    @Test fun noInternet() = runBlocking { val g = Google(okhttp3.OkHttpClient(), { "k" }, "http://127.0.0.1:9"); assertEquals(Trouble.NoInternet, why { g.translate("a", Lang.Ml) }); assertEquals(Trouble.BadKey, why { Google(okhttp3.OkHttpClient(), { null }).translate("a", Lang.Ml) }); assertTrue(true) }
}
