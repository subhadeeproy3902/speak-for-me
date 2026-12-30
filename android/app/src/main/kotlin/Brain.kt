package io.github.subhadeeproy3902.speakforme

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import io.github.subhadeeproy3902.speakforme.core.Ear
import io.github.subhadeeproy3902.speakforme.core.Engine
import io.github.subhadeeproy3902.speakforme.core.Interpreter
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Native
import io.github.subhadeeproy3902.speakforme.core.Near
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.PhoneInterpreter
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.RATE_IN
import io.github.subhadeeproy3902.speakforme.core.Reader
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.Talk
import io.github.subhadeeproy3902.speakforme.core.Way
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.core.Words
import io.github.subhadeeproy3902.speakforme.core.resample
import io.github.subhadeeproy3902.speakforme.core.wav
import io.github.subhadeeproy3902.speakforme.ui.Does
import io.github.subhadeeproy3902.speakforme.ui.Need
import io.github.subhadeeproy3902.speakforme.ui.Net
import io.github.subhadeeproy3902.speakforme.ui.Phone
import io.github.subhadeeproy3902.speakforme.ui.Place
import io.github.subhadeeproy3902.speakforme.ui.Prefs
import io.github.subhadeeproy3902.speakforme.ui.Step
import io.github.subhadeeproy3902.speakforme.ui.Typed
import io.github.subhadeeproy3902.speakforme.ui.Ui
import io.github.subhadeeproy3902.speakforme.ui.Wait
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class KtApp : Application() { val brain by lazy { Brain(this) } }
val Context.brain get() = (applicationContext as KtApp).brain

/** Something only the visible app can do. */
sealed interface Ask { data class Open(val place: Place, /** Which page of the introduction. */ val page: Int = 0) : Ask; data class Allow(val need: Need) : Ask; data class Tell(val text: String) : Ask; data class Link(val url: String) : Ask }

/** Ties everything together: one of these lives as long as the app does. */
class Brain(val app: Application) : Does {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("SpeakForMe", "went wrong", e) })
    private val work = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
    private val audio = app.getSystemService(AudioManager::class.java); private val net = app.getSystemService(ConnectivityManager::class.java)
    private val store = Store(app)
    /** How the phone is connected right now. */ @Volatile private var line = Net.Wifi
    private fun now() = SystemClock.elapsedRealtime()

    private val _ui = MutableStateFlow(store.prefs().let { Ui(prefs = it, history = store.history(), typed = Typed(from = it.read, to = it.theirs)) }); val ui = _ui.asStateFlow()
    val asks = MutableSharedFlow<Ask>(extraBufferCapacity = 8)
    private val prefs get() = _ui.value.prefs
    private val packs: Packs = Packs(app, OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).build(), scope, { when (line) { Net.None -> Wait.Net; Net.Mobile -> if (prefs.mobile) null else Wait.Wifi; Net.Wifi -> null } }) { got() }
    @Volatile var visible = false; set(on) { field = on; if (on) warm() else restLater() }
    @Volatile private var blocked = false; /** The last try to understand something went wrong. */ @Volatile private var broken = false

    // ------------------------------------------------ the parts

    private val vad by lazy { SpeechDetector(app) }; private val ends by lazy { EndDetector(app) }; private val voice by lazy { PhoneVoice(app) }
    private val engines = HashMap<String, Engine?>()
    /** The small translators inside the app: Malayalam and English, until the big ones are downloaded. */
    private fun engine(from: Lang, to: Lang): Engine? = synchronized(engines) { val pair = from.code + to.code; engines[pair] ?: runCatching { if (from != to && from in small && to in small) Engines.inside(app, pair) else null }.getOrNull()?.also { engines[pair] = it } }
    private val small = setOf(Lang.En, Lang.Ml)
    private val bridges = Bridges(packs)
    private val words = Words({ f, t -> bridges.of(f, t) }, ::engine)
    private var ears: AllEar? = null; private val door = Any()
    /** Loading it takes some seconds the first time. Whoever talks meanwhile is heard right after. */
    private fun ear(): AllEar = synchronized(door) { ears ?: AllEar(packs.hear ?: error("the hearing part is not there"), plan = plan(app)).also { ears = it } }
    private val hearing = Ear { pcm, langs -> timed("heard ${pcm.size / 16} ms of sound") { ear().hear(pcm, langs) }.also { if (broken) broke(false) } }
    private fun broke(now: Boolean) { broken = now; _ui.update { it.copy(phone = it.phone.copy(broken = now)) } }
    /** What took how long. Only the test build uses it. */
    @Volatile var clock: ((String) -> Unit)? = null
    private inline fun <T> timed(what: String, work: () -> T): T { val c = clock ?: return work(); val t = now(); return work().also { c("$what: ${now() - t} ms") } }
    /** Starts the engine again. */
    override fun again() { broke(false); scope.launch(work) { rest(); fresh() } }
    /** Which ways were already used once: the first sentence takes several times as long. */
    private val warmed = java.util.Collections.synchronizedSet(HashSet<String>())
    private val warm = mapOf(Lang.Ml to "ഞാൻ നാളെ രാവിലെ വരാം.", Lang.Bn to "আমি কাল সকালে আসব।", Lang.Hi to "मैं कल सुबह आऊँगा।", Lang.En to "I will come tomorrow morning.")
    /** After the languages were changed the old translators go, 0.5 GB of memory. A little later, because somebody may have been in the middle of a sentence. */
    private var tidying: Job? = null
    /** Loads what the next sentence needs. */
    private fun wake() { if (!hears) return
        tidying?.cancel(); tidying = scope.launch(work) { delay(20_000); val b = prefs.both; bridges.keep(listOf(b.theirs to b.mine, b.mine to b.theirs)); warmed.retainAll(setOf(b.theirs.code + b.mine.code, b.mine.code + b.theirs.code)) }
        scope.launch(work) {
            val fresh = ears == null; if (fresh) _ui.update { it.copy(phone = it.phone.copy(waking = true)) }
            try {
                ear(); val b = prefs.both; bridges.of(b.theirs, b.mine); bridges.of(b.mine, b.theirs)
                // The very first sentence takes several times as long as the others, so that is not the user's.
                if (fresh) ear().hear(ShortArray(16_000), setOf(b.mine, b.theirs))
                for ((f, t) in listOf(b.theirs to b.mine, b.mine to b.theirs)) if (warmed.add(f.code + t.code)) { bridges.of(f, t)?.translate(warm.getValue(f), f, t, 4) }
                voices(); if (broken) broke(false)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { Log.w("SpeakForMe", "loading", e); runCatching { rest() }; broke(true) }
            _ui.update { it.copy(phone = it.phone.copy(waking = false)) }
        } }
    /** The voices that may be needed in a moment. */
    private suspend fun voices() { val b = prefs.both; for (l in listOf(b.theirs, b.mine)) if (l == b.theirs || prefs.aloud) voice.wake(l) }
    /** Nobody uses it: after three minutes the memory is given back. */
    private var resting: Job? = null
    private fun restLater() { resting?.cancel(); resting = scope.launch { delay(180_000); if (!visible && !mic.on) rest() } }
    private fun rest() { synchronized(door) { ears?.close(); ears = null }; bridges.close(); warmed.clear() }

    /** Music and videos get quieter while the phone speaks, as they do for a voice that says "turn left". */
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(speech()).build(); private val sounding = AtomicLong()
    private fun duck(id: Long) { sounding.set(id); scope.launch(Dispatchers.IO) { runCatching { audio.requestAudioFocus(focus) } } }
    private fun unduck(id: Long) { scope.launch(Dispatchers.IO) { delay(400); if (sounding.compareAndSet(id, 0)) runCatching { audio.abandonAudioFocusRequest(focus) } } }
    private val speaker = Speaker(audio, { duck(it); talk.voiceStarted(it) }, { unduck(it); talk.voiceEnded(it); if (it == outside.get()) quiet() }) { talk.voiceLevel(it) }
    val talk: Talk = Talk(scope, ::now, speaker, { ends.of(it) > .5f }, { prefs.let { Talk.Rules(it.auto, it.pace.fast, it.pace.slow, it.aloud, it.both) } }, ::phone,
        speakIt = { t, l -> withContext(work) { voice.speak(t, l) } },
        translateBack = { said -> withContext(work) { back(said) } }, save = { l -> if (prefs.log && (l.heard.isNotBlank() || l.said.isNotBlank())) scope.launch(Dispatchers.IO) { store.remember(l, System.currentTimeMillis()); _ui.update { it.copy(history = store.history()) } } }, expect = { warm() })
    /** Only the test build uses it. */
    internal fun inWords(t: String, from: Lang, to: Lang) = words.translate(t, from, to)
    /** What they hear, in your language, or at least in English. */
    private fun back(said: String) = prefs.both.let { words.translate(said, it.theirs, it.mine) ?: if (it.theirs == Lang.En) null else words.translate(said, it.theirs, Lang.En) }?.text?.ifBlank { null }
    /** Gets the microphone's sound too. Only the test build uses it. */
    @Volatile var tap: ((ShortArray) -> Unit)? = null
    /** How sure it is that somebody talks, for every 32 ms. Only the test build uses it. */
    @Volatile var sure: ((Float) -> Unit)? = null
    private val near = Near()
    /** 32 ms from the microphone. While the phone speaks, its own voice must not count as somebody close by. */
    fun sound(raw: ShortArray) { tap?.invoke(raw); val f = if (talk.state.value.phase == Phase.Speaking) raw else near.of(raw); val p = vad.of(f); sure?.invoke(p); talk.frame(f, p) }
    private val mic = Mic(audio, { b -> if (b != blocked) { blocked = b; refresh() } }) { sound(it) }

    // ------------------------------------------------ who translates

    private var phoneNow: PhoneInterpreter? = null
    /** The translator for these two languages is on the phone. */
    private val hears get() = packs.can(prefs.both)
    @Synchronized private fun phone(): PhoneInterpreter? = if (!hears) null else phoneNow ?: PhoneInterpreter(prefs.both, hearing, { s, f, t -> timed("translated ${s.length} letters") { words.translate(s, f, t) } }, { t, l -> if (l == prefs.theirs || prefs.aloud) timed("voice for ${t.length} letters") { voice.speak(t, l) } else null }, scope, work, { Log.w("SpeakForMe", "on the phone", it); broke(true) }, stop = { Native.stop() }, soon = { scope.launch(Dispatchers.IO) { bridges.touch() } }) { talk.on(it) }.also { phoneNow = it }
    /** A setting was changed. What is being said right now is still finished the old way. */
    @Synchronized internal fun fresh() { phoneNow = null; if (talk.state.value.phase != Phase.Off || visible) warm() }
    private fun warm() { if (hears) wake() }

    init {
        scope.launch { talk.state.collect { t -> _ui.update { it.copy(talk = t) } } }
        talk.watch()
        // A network that Android has not checked yet may work all the same, so only one that says it has no internet counts as none.
        // Some phones call an unlimited 5G plan "not metered". A gigabyte over it is still something to ask about.
        fun line(c: NetworkCapabilities?) { val now = if (c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) Net.None else if (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) && !c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) Net.Wifi else Net.Mobile; if (now != line) { line = now; _ui.update { it.copy(phone = it.phone.copy(net = now)) } } }
        line(runCatching { net.getNetworkCapabilities(net.activeNetwork) }.getOrNull())
        runCatching { net.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() { override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) = line(c); override fun onLost(n: Network) = line(null) }) }
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() { override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>) = refresh(); override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>) = refresh() }, android.os.Handler(app.mainLooper))
        if (Lang.Ml in prefs.both) scope.launch(work) { runCatching { engine(Lang.Ml, Lang.En); engine(Lang.En, Lang.Ml); reader.load() } }
        scope.launch { delay(300); voice.has(prefs.theirs); voice.has(prefs.read); refresh() }
        scope.launch(work) { talk.state.map { it.phase }.distinctUntilChanged().collect { if (it == Phase.Hearing) voices() } }      // somebody is talking: soon a voice is needed
        refresh()
    }

    /** Looks again at what this phone allows and has. */
    fun refresh() { scope.launch(Dispatchers.IO) {
        fun ok(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        speaker.ear = audio.buds() != null
        val x = Phone(
            mic = ok(Manifest.permission.RECORD_AUDIO), voice = voice.has(prefs.theirs), mine = voice.has(prefs.read), battery = app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName),
            overlay = Settings.canDrawOverlays(app), notify = Build.VERSION.SDK_INT < 33 || ok(Manifest.permission.POST_NOTIFICATIONS), earbuds = audio.buds()?.productName?.toString(),
            xiaomi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco"), packs = packs.list(prefs.both), version = BuildConfig.VERSION_NAME,
            blocked = blocked && mic.on, mute = mute(), call = away, waking = _ui.value.phone.waking, broken = broken, net = line, roomMb = packs.roomMb, small = few,
        )
        _ui.update { it.copy(phone = x) }
    } }
    /** Less than 5 GB of memory. The translator takes one of them. */
    private val few by lazy { ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem < 5_000_000_000L }
    /** So quiet that nobody would hear the phone. */
    private fun mute() = audio.buds() == null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 5 < audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    /** A download moved on. */
    private fun got() { val l = packs.list(prefs.both); val more = l.count { it.done } != _ui.value.phone.packs.count { it.done }; _ui.update { it.copy(phone = it.phone.copy(packs = l)) }; if (more) { fresh(); refresh() }; if (packs.busy) Loader.start(app) }

    // ------------------------------------------------ listening

    val listening get() = mic.on
    fun listen(on: Boolean) {
        val waited = away; if (!on) away = false
        if (on == mic.on) { if (waited && !on) { store.wasOn = false; refresh() }; return }
        if (on) {
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { asks.tryEmit(Ask.Allow(Need.Mic)); return }
            if (!hears) { asks.tryEmit(if (_ui.value.loading != null) Ask.Open(Place.Offline) else Ask.Open(Place.Hello, 3)); return }
            talk.start(); mic.open(); warm(); store.wasOn = true; Listener.start(app)
        } else { mic.close(); talk.pause(); store.wasOn = false; if (!visible) restLater() }
        Listener.changed(app); refresh()
    }
    /** A phone call needs the microphone more. Whoever starts it again during the call gets it anyway. */
    @Volatile private var away = false; @Volatile private var anyway = false
    fun everySecond() {
        val busy = audio.mode != AudioManager.MODE_NORMAL; if (!busy) anyway = false
        if (busy && mic.on && !anyway) { away = true; mic.close(); talk.pause(silent = true); saying?.cancel(); speaker.stop(); refresh() } else if (!busy && away) { away = false; talk.start(); mic.open(); warm(); refresh() }
        if (mute() != _ui.value.phone.mute) refresh()
    }
    val onHold get() = away
    /** The translator for these languages is not there (any more). Going on listening would only look as if it worked. */
    private fun stopIfLost() { if (mic.on && !hears) scope.launch(Dispatchers.Main) { listen(false) } }
    override fun mic() { if (away) { anyway = true; away = false }; listen(!mic.on) }
    override fun hold(down: Boolean) { if (down && !mic.on) listen(true); talk.hold(down) }
    override fun hush() { saying?.cancel(); talk.hush(); quiet() }
    override fun side(who: Who?) = talk.side(who)

    // ------------------------------------------------ saying things

    private val outside = AtomicLong(); private var saying: Job? = null
    /** Speaks something that did not come from the conversation, such as a phrase. */
    private fun speak(text: String, l: Lang = Lang.ofScript(text) ?: prefs.theirs) { saying?.cancel(); _ui.update { it.copy(playing = text) }; saying = scope.launch {
        val s = voice.speak(text, l); ensureActive()
        if (s != null) play(s) else { quiet(); asks.tryEmit(Ask.Tell("This phone has no ${l.english} voice yet. Get it in Settings, Phone setup.")) }
    } }
    /** The app stops listening while this sounds. */
    internal fun play(s: Sound) { val id = outside.decrementAndGet(); speaker.stop(); talk.outside(id); speaker.say(id, s.pcm, s.rate); speaker.finish(id) }
    private fun quiet() = _ui.update { it.copy(playing = null, typed = it.typed.copy(speaking = false)) }

    override fun say(line: Line) { saying?.cancel(); quiet(); if (talk.hasVoice(line.id)) talk.again(line.id) else speak(line.said, Lang.ofScript(line.said) ?: prefs.both.into(line.who)) }
    override fun hear(line: Line) { val r = talk.recording(line.id); if (r != null) { saying?.cancel(); play(Sound(r, RATE_IN)) } else speak(line.heard) }
    override fun phrase(p: Phrase) { val said = p.said(prefs.theirs); if (_ui.value.playing == said) hush() else speak(said) }
    override fun reply(p: Phrase) { val said = p.said(prefs.theirs); talk.tell(p.text(prefs.read), said, prefs.read); speak(said) }
    override fun copy(text: String) { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("translation", text)); if (Build.VERSION.SDK_INT < 33) asks.tryEmit(Ask.Tell("Copied")) }
    override fun paste(): String? = app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString()

    // ------------------------------------------------ typing

    private var typing: Job? = null
    private val way = Way(); private val reader = Reader { app.assets.open("words/ml.txt").bufferedReader().lineSequence() }
    override fun type(text: String) {
        val shown = _ui.value.typed; val script = Lang.ofScript(text); val both = prefs.both
        val spelled = script == Lang.En && Lang.Ml in both && reader.sure(text); val to = way.of(text, both, spelled); val out = to == both.theirs
        val from = if (spelled) Lang.Ml.takeIf { it != to } ?: Lang.En else if (out) script?.takeIf { it != to } ?: both.mine else both.theirs
        val roman = script == Lang.En && from != Lang.En               // Malayalam in English letters
        _ui.update { it.copy(typed = Typed(text, from, to, if (text.isBlank()) "" else shown.out, text.isNotBlank())) }
        typing?.cancel(); if (text.isBlank()) return
        typing = scope.launch {
            delay(350)
            // "evide pokunnu" is Malayalam in English letters. It is written in its own letters first, and shown that way, because that is guesswork.
            val read = if (roman && from == Lang.Ml) withContext(work) { reader.of(text) } else null
            val own = if (roman && read == null) null else withContext(work) { words.translate(read ?: text, if (read != null) Lang.Ml else script ?: Lang.En, to) }; val said = own?.text ?: ""
            val means = if (out && said.isNotBlank()) withContext(work) { back(said) } else null
            _ui.update { if (it.typed.text != text) it else it.copy(typed = it.typed.copy(out = said.ifBlank { if (Words.canTry(from, to, packs.bridge(from, to) != null)) "I could not make sense of this. Try other words." else "This needs the translator. Get it in Settings, Translator." }, busy = false, sure = own?.sure == true && read == null, means = means, read = read, failed = said.isBlank())) }
        }
    }
    override fun turn() {
        val t = _ui.value.typed; val both = prefs.both; val from = t.to; val to = if (from == both.theirs) both.mine else both.theirs; val text = way.turn(t.text, if (t.busy || t.failed) "" else t.out, from, both)
        typing?.cancel(); hushTyped(); _ui.update { it.copy(typed = Typed(from = from, to = to)) }; if (text.isNotBlank()) type(text)
    }
    private fun hushTyped() { if (_ui.value.typed.speaking) hush() }
    override fun sayTyped() { val t = _ui.value.typed; if (t.speaking) { hush(); return }; _ui.update { it.copy(typed = t.copy(speaking = true)) }
        speak(t.out, t.to) }
    override fun saveTyped() { val t = _ui.value.typed; if (prefs.saved.any { it.ml == t.out }) forget(prefs.saved.first { it.ml == t.out }) else prefs { it.copy(saved = listOf(Phrase(Phrase.Group.Mine, t.text, t.text, t.text, t.out, own = true)) + it.saved) } }
    override fun forget(p: Phrase) = prefs { x -> x.copy(saved = x.saved.filter { it.ml != p.ml }) }
    // ------------------------------------------------ settings

    override fun prefs(change: (Prefs) -> Prefs) {
        val a = prefs; val b = change(a); if (a == b) return
        _ui.update { it.copy(prefs = b, typed = if (a.both != b.both) Typed(from = b.read, to = b.theirs) else it.typed) }; store.save(b)
        if (a.both != b.both) { typing?.cancel(); way.reset(); if (Lang.Ml in b.both && !reader.ready) scope.launch(work) { runCatching { reader.load() } } }
        if (a.both != b.both) { fresh(); stopIfLost() }
        refresh()
    }
    override fun fix(need: Need) { asks.tryEmit(Ask.Allow(need)) }
    override fun link(url: String) { asks.tryEmit(Ask.Link(url)) }
    override fun pack(id: String, get: Boolean) {
        if (get) { if (packs.fits(id)) packs.get(id) else asks.tryEmit(Ask.Tell("There is not enough free space on this phone.")); refresh() }
        else if (_ui.value.phone.packs.firstOrNull { it.id == id }?.progress != null) packs.stop(id) else scope.launch(Dispatchers.IO) { packs.delete(id); rest(); fresh(); stopIfLost(); refresh() }
    }
    override fun load() { for (p in _ui.value.needs) if (!p.done && p.progress == null) pack(p.id, true) }
    override fun sample(l: Lang) { if (_ui.value.playing == l.code) { hush(); return }; saying?.cancel(); _ui.update { it.copy(playing = l.code) }; saying = scope.launch {
        val s = withContext(work) { voice.speak(voice.hello.getValue(l), l) }; ensureActive(); if (s != null) play(s) else { quiet(); refresh() } } }
    override fun clearTalk() = talk.clear()
    override fun clearHistory() { store.forgetHistory(); talk.clear(); _ui.update { it.copy(history = emptyList()) } }
    fun louder() { audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 7 / 10, 0); refresh() }
    override fun turnUp() = louder()

    // ------------------------------------------------ the test page

    override fun check() { scope.launch(Dispatchers.IO) {
        val names = listOf("Microphone", "Noticing speech", "Translating on the phone", if (prefs.aloud) "They speak, the phone tells you" else "They speak, you read", "You speak, the phone answers", "${prefs.theirs.english} voice on the phone")
        val steps = names.map { Step(it, "", Step.State.Wait) }.toMutableList()
        fun set(i: Int, s: Step.State, t: String = "") { steps[i] = Step(names[i], t, s); _ui.update { it.copy(steps = steps.toList()) } }
        suspend fun step(i: Int, job: suspend () -> Pair<Boolean, String>) { set(i, Step.State.Run); val (ok, t) = try { job() } catch (e: Exception) { false to (e.message ?: "Failed") }; set(i, if (ok) Step.State.Good else Step.State.Bad, t) }
        listen(false); delay(200)
        val sample = app.assets.open("sample.raw").use { it.readBytes() }.let { wav(it).pcm }

        step(0) { if (!_ui.value.phone.mic) false to "Not allowed yet. Allow it in Phone setup." else { var top = 0; var n = 0; var silenced = false; val m = Mic(audio, { silenced = it }) { f -> n++; for (v in f) top = maxOf(top, kotlin.math.abs(v.toInt())) }; m.open(); delay(1500); m.close(); (n > 20 && !silenced) to if (silenced) "Another app is using it, or it is switched off in the quick settings." else if (n <= 20) "It gives no sound." else if (top > 3) "Works" else "Works. It is very quiet here." } }
        step(1) { val d = SpeechDetector(app); val t = System.nanoTime(); var talk = 0; val frames = sample.size / 512; for (i in 0 until frames) if (d.of(sample.copyOfRange(i * 512, i * 512 + 512)) > .5f) talk++; val each = (System.nanoTime() - t) / 1e6 / frames; val t2 = System.nanoTime(); ends.of(sample); val ms = (System.nanoTime() - t2) / 1_000_000; (talk * 2 > frames) to if (talk * 2 > frames) "It hears the voice, and notices the end of a sentence in $ms ms." else "It missed the voice in the recording ($talk of $frames, ${"%.1f".format(Locale.US, each)} ms)." }
        step(2) { val t = System.nanoTime(); val o = words.translate("നാളെ രാവിലെ ഒൻപത് മണിക്ക് വരൂ", Lang.Ml, Lang.En); (o != null && o.text.isNotBlank()) to "“${o?.text}” in ${(System.nanoTime() - t) / 1_000_000} ms" }
        if (phone() == null) for (i in 3..4) set(i, Step.State.Bad, "Needs the download, see Settings, Translator.") else {
            step(3) { val theirs = if (prefs.theirs == Lang.Ml) sample else voice.speak(question.getValue(prefs.theirs), prefs.theirs)?.let { resample(it.pcm, it.rate, RATE_IN) } ?: return@step false to "The phone has no ${prefs.theirs.english} voice to test with."; val r = tryOut(theirs, null); if (prefs.aloud) r.voice?.let { play(it); delay(it.pcm.size * 1000L / it.rate + 600) }; (r.said.isNotBlank()) to if (r.said.isBlank()) r.problem else "“${r.said}” ${"%.1f".format(Locale.US, r.ms / 1000f)} s after the last word" }
            step(4) { val mine = voice.speak(question.getValue(prefs.read), prefs.read); if (mine == null) false to "The phone has no ${prefs.read.english} voice to test with." else { val r = tryOut(resample(mine.pcm, mine.rate, RATE_IN), true); (r.voice != null) to if (r.voice == null) r.problem else { play(r.voice!!); "“${r.said}” Voice ready ${"%.1f".format(Locale.US, r.ms / 1000f)} s after the last word" } } }
            delay(2500)
        }
        step(5) { val v = voice.speak(well.getValue(prefs.theirs), prefs.theirs); if (v != null) play(v); (v != null) to if (v != null) "It says: ${well[prefs.theirs]} (all is well)" else "Not installed. Get it in Phone setup." }
        refresh()
    } }
    private val question = mapOf(Lang.En to "Where is the bus stop?", Lang.Hi to "बस स्टॉप कहाँ है?", Lang.Bn to "বাস স্টপ কোথায়?", Lang.Ml to "ബസ് സ്റ്റോപ്പ് എവിടെയാണ്?")
    private val well = mapOf(Lang.En to "Everything is fine", Lang.Hi to "सब ठीक है", Lang.Bn to "সব ঠিক আছে", Lang.Ml to "എല്ലാം ശരിയായി")
    private class Tried { @Volatile var said = ""; @Volatile var ms = 0L; @Volatile var voice: Sound? = null; @Volatile var problem = "No answer came." }
    /** Plays a recording into the translator at normal speed and measures how long the answer takes. */
    private suspend fun tryOut(pcm: ShortArray, mine: Boolean?): Tried {
        val r = Tried(); val sound = ArrayList<ShortArray>(); var rate = 24_000; var ended = 0L; val done = MutableStateFlow(false); var first = 0L
        val side = if (mine == true) Who.Me else Who.Them
        val out: (Interpreter.Out) -> Unit = { e -> when (e) { is Interpreter.Out.Said -> if (e.side == side) { r.said = e.text; if (mine == null) r.ms = maxOf(0, now() - ended).takeIf { ended > 0 } ?: 0 }; is Interpreter.Out.Voice -> if (e.side == side) { if (first == 0L) first = now(); synchronized(sound) { sound += e.pcm; rate = e.rate } }; is Interpreter.Out.Done -> done.value = true; else -> {} } }
        val i: Interpreter = PhoneInterpreter(prefs.both, hearing, words::translate, { t, l -> voice.speak(t, l) }, scope, work, { r.problem = it.message ?: "Failed" }, out = out)
        try {
            val near = Near(); val all = ShortArray(RATE_IN * 3 / 10) + pcm
            i.begin(1, null); var n = 0; val from = now(); while (n + 512 <= all.size) { i.audio(1, near.of(all.copyOfRange(n, n + 512))); n += 512; delay(maxOf(0, from + n / 16 - now())) }
            ended = now(); i.pause(1); repeat(15) { i.audio(1, ShortArray(512)); delay(32) }; i.end(1)
            withTimeoutOrNull(12_000) { done.first { it } }
            if (first > 0) { if (mine == true) r.ms = maxOf(480, first - ended); r.voice = synchronized(sound) { val all = ShortArray(sound.sumOf { it.size }); var at = 0; for (s in sound) { s.copyInto(all, at); at += s.size }; Sound(all, rate) } }
        } finally { i.close() }
        return r
    }
}
