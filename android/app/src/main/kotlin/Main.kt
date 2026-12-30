package io.github.subhadeeproy3902.speakforme

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.subhadeeproy3902.speakforme.ui.App
import io.github.subhadeeproy3902.speakforme.ui.Faces
import io.github.subhadeeproy3902.speakforme.ui.Look
import io.github.subhadeeproy3902.speakforme.ui.Nav
import io.github.subhadeeproy3902.speakforme.ui.Need
import io.github.subhadeeproy3902.speakforme.ui.Place
import io.github.subhadeeproy3902.speakforme.ui.Shade
import kotlinx.coroutines.delay

class Main : ComponentActivity() {
    private val nav = Nav(); private var wants = false; private var battery = false; /** When Android was asked for something. An answer that comes at once means that nobody saw a question: it was refused for good before. */ private var asked = 0L
    private fun unseen() = android.os.SystemClock.elapsedRealtime() - asked < 400
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> brain.refresh(); if (ok && wants) brain.listen(true) else if (!ok && unseen()) go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())); wants = false }
    private val askNotes = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> brain.refresh(); if (!ok && unseen()) go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); enableEdgeToEdge(); volumeControlStream = android.media.AudioManager.STREAM_MUSIC; val b = brain      // the volume keys always mean the voice
        if (!b.ui.value.prefs.met) nav.hello(state?.getInt("hello") ?: 0)      // the first start, also when the phone was turned or the app was closed in the middle of it
        setContent {
            val ui by b.ui.collectAsStateWithLifecycle(); val dark = when (ui.prefs.shade) { Shade.Phone -> isSystemInDarkTheme(); Shade.Dark -> true; Shade.Light -> false }; val here = nav.here
            LaunchedEffect(Unit) { b.asks.collect { answer(it) } }
            // The screen stays on during a talk, and may go dark two minutes after the last word. The app keeps listening.
            LaunchedEffect(ui.talk.lines.lastOrNull(), b.listening, here) { val stay = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON; if (b.listening && (here == Place.Talk || here == Place.Face)) { window.addFlags(stay); delay(120_000) }; window.clearFlags(stay) }
            SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !dark || here == Place.Show; isAppearanceLightNavigationBars = !dark || here == Place.Show || here == Place.Face } }
            BackHandler(here != Place.Talk) { if (here != Place.Hello) nav.back() else if (nav.hello > 0) nav.hello-- else if (ui.prefs.met) nav.back() else finish() }
            Look(dark, remember { faces() }) { App(ui, { b.talk.level.value }, nav, b, WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()) }
        }
        if (state == null) shared(intent)
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("hello", nav.hello) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared(intent) }
    override fun onStart() { super.onStart(); brain.visible = true; brain.refresh() }
    override fun onStop() { super.onStop(); brain.visible = false; if (!brain.ui.value.prefs.keep && !isChangingConfigurations) brain.listen(false) }

    /** Text sent here from another app. */
    private fun shared(i: Intent?) {
        val text = when (i?.action) { Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT); Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(); else -> return }
        if (!text.isNullOrBlank()) { if (brain.ui.value.let { it.typed.to == it.prefs.theirs }) brain.turn(); brain.type(text.take(2000)); nav.home(); nav.go(Place.Type) }
    }

    @android.annotation.SuppressLint("BatteryLife") private fun answer(a: Ask): Unit = when (a) {
        is Ask.Open -> if (a.place == Place.Hello) nav.hello(a.page) else nav.go(a.place)
        is Ask.Tell -> Toast.makeText(this, a.text, Toast.LENGTH_LONG).show()
        is Ask.Link -> go(Intent(if (a.url.startsWith("tel:")) Intent.ACTION_DIAL else Intent.ACTION_VIEW, a.url.toUri()))
        is Ask.Allow -> when (a.need) {
            Need.Mic -> { wants = (nav.here == Place.Talk || nav.here == Place.Face); asked = android.os.SystemClock.elapsedRealtime(); askMic.launch(Manifest.permission.RECORD_AUDIO) }
            Need.Notify -> if (android.os.Build.VERSION.SDK_INT >= 33) { asked = android.os.SystemClock.elapsedRealtime(); askNotes.launch(Manifest.permission.POST_NOTIFICATIONS) } else Unit
            Need.Overlay -> go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:$packageName".toUri()))
            Need.Battery -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri()).let { own ->
                // Xiaomi answers with its own battery page. If that was not enough, the second tap asks Android itself.
                if (battery) go(Intent(own).setClassName("com.android.settings", "com.android.settings.fuelgauge.RequestIgnoreBatteryOptimizations"), own) else go(own); battery = true
            }
            Need.Voice -> go(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage("com.google.android.tts"), Intent("com.android.settings.TTS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))
            Need.Autostart -> go(Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")), Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
        }
    }
    private fun go(vararg i: Intent) { for (x in i) if (runCatching { startActivity(x) }.isSuccess) return; Toast.makeText(this, "Your phone does not have this page", Toast.LENGTH_SHORT).show() }

    private fun face(id: Int) = FontFamily(listOf(400, 450, 500, 550, 600, 700).map { Cut(id, it) })
    private fun faces() = Faces(face(R.font.onest), face(R.font.anek_malayalam), face(R.font.anek_devanagari), face(R.font.anek_bangla))
}

/**
 * One weight of a font that has all of them. Compose has its own way for that, but on Android 16 it drew everything in the thin one: every headline and every translation
 * looked like small print (seen on a Redmi, 31 December 2026, and never in the pictures from the computer). Android's own way works everywhere.
 */
private class Cut(val id: Int, private val bold: Int) : AndroidFont(FontLoadingStrategy.Blocking, Cutter, FontVariation.Settings()) {
    override val weight = FontWeight(bold); override val style = FontStyle.Normal
    override fun equals(other: Any?) = other is Cut && other.id == id && other.bold == bold
    override fun hashCode() = id * 31 + bold
    private object Cutter : TypefaceLoader {
        override fun loadBlocking(context: Context, font: AndroidFont): Typeface? { val f = font as Cut
            val one = android.graphics.fonts.Font.Builder(context.resources, f.id).setWeight(f.bold).setFontVariationSettings("'wght' ${f.bold}").build()
            return Typeface.CustomFallbackBuilder(android.graphics.fonts.FontFamily.Builder(one).build()).setStyle(one.style).setSystemFallback("sans-serif").build() }
        override suspend fun awaitLoad(context: Context, font: AndroidFont): Typeface? = loadBlocking(context, font)
    }
}
