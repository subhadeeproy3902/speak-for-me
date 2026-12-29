package io.github.subhadeeproy3902.speakforme

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

class Main : ComponentActivity() {
    private val nav = Nav(); private var wants = false; private var battery = false
    private val photo by lazy { File(cacheDir, "photo").apply { mkdirs() }.let { FileProvider.getUriForFile(this, "$packageName.files", File(it, "photo.jpg")) } }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> brain.refresh(); if (ok && wants) brain.listen(true) else if (!ok && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())); wants = false }
    private val askNotes = registerForActivityResult(ActivityResultContracts.RequestPermission()) { brain.refresh() }
    private val take = registerForActivityResult(ActivityResultContracts.TakePicture()) { if (it) load(photo) }
    private val choose = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) load(it) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state); enableEdgeToEdge(); volumeControlStream = android.media.AudioManager.STREAM_MUSIC; val b = brain      // the volume keys always mean the voice
        if (state == null && !b.ui.value.let { it.history.isNotEmpty() } && !b.hasWayToTranslate) nav.go(Place.Setup)
        setContent {
            val ui by b.ui.collectAsStateWithLifecycle(); val dark = when (ui.prefs.shade) { Shade.Phone -> isSystemInDarkTheme(); Shade.Dark -> true; Shade.Light -> false }; val here = nav.here
            LaunchedEffect(Unit) { b.asks.collect { answer(it) } }
            // The screen stays on during a talk, and may go dark two minutes after the last word. The app keeps listening.
            LaunchedEffect(ui.talk.lines.lastOrNull(), b.listening, here) { val stay = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON; if (b.listening && (here == Place.Talk || here == Place.Face)) { window.addFlags(stay); delay(120_000) }; window.clearFlags(stay) }
            SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = !dark || here == Place.Show; isAppearanceLightNavigationBars = !dark || here == Place.Show || here == Place.Face } }
            BackHandler(here != Place.Talk) { nav.back() }
            Look(dark, remember { faces() }) { App(ui, { b.talk.level.value }, nav, b, WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()) }
        }
        if (state == null) shared(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared(intent) }
    override fun onStart() { super.onStart(); brain.visible = true; brain.refresh() }
    override fun onStop() { super.onStop(); brain.visible = false; if (!brain.ui.value.prefs.keep && !isChangingConfigurations) brain.listen(false) }

    /** Text or a picture sent here from another app. */
    @Suppress("DEPRECATION") private fun shared(i: Intent?) {
        val text = when (i?.action) { Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT); Intent.ACTION_PROCESS_TEXT -> i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(); else -> return }
        if (!text.isNullOrBlank()) { if (brain.ui.value.let { it.typed.to == it.prefs.theirs }) brain.turn(); brain.type(text.take(2000)); nav.home(); nav.go(Place.Type) }
        else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { nav.home(); nav.go(Place.Photo); load(it) }
    }

    @android.annotation.SuppressLint("BatteryLife") private fun answer(a: Ask): Unit = when (a) {
        is Ask.Open -> nav.go(a.place)
        is Ask.Tell -> Toast.makeText(this, a.text, Toast.LENGTH_LONG).show()
        is Ask.Link -> go(Intent(if (a.url.startsWith("tel:")) Intent.ACTION_DIAL else Intent.ACTION_VIEW, a.url.toUri()))
        is Ask.Take -> runCatching { if (a.gallery) choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) else take.launch(photo) }.onFailure { Toast.makeText(this, "No camera app found", Toast.LENGTH_SHORT).show() }.let {}
        is Ask.Allow -> when (a.need) {
            Need.Mic -> { wants = (nav.here == Place.Talk || nav.here == Place.Face); askMic.launch(Manifest.permission.RECORD_AUDIO) }
            Need.Notify -> if (android.os.Build.VERSION.SDK_INT >= 33) askNotes.launch(Manifest.permission.POST_NOTIFICATIONS) else Unit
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

    private fun load(u: Uri) { brain.scope.launch(Dispatchers.IO) { runCatching {
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, u)) { d, info, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val m = max(info.size.width, info.size.height); if (m > 1600) d.setTargetSize(info.size.width * 1600 / m, info.size.height * 1600 / m) }
        ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }.onSuccess { brain.read(it) }.onFailure { brain.asks.tryEmit(Ask.Tell("This picture cannot be opened.")) } } }

    @OptIn(ExperimentalTextApi::class) private fun face(id: Int) = FontFamily(listOf(400, 450, 500, 550, 600, 700).map { Font(id, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
    private fun faces() = Faces(face(R.font.onest), face(R.font.anek_malayalam), face(R.font.anek_devanagari), face(R.font.anek_bangla))
}
