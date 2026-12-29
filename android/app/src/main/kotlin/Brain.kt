package io.github.subhadeeproy3902.speakforme

import android.Manifest
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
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
import io.github.subhadeeproy3902.speakforme.core.Google
import io.github.subhadeeproy3902.speakforme.core.Interpreter
import io.github.subhadeeproy3902.speakforme.core.Lang
import io.github.subhadeeproy3902.speakforme.core.Line
import io.github.subhadeeproy3902.speakforme.core.Live
import io.github.subhadeeproy3902.speakforme.core.LiveInterpreter
import io.github.subhadeeproy3902.speakforme.core.Native
import io.github.subhadeeproy3902.speakforme.core.Near
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.PhoneInterpreter
import io.github.subhadeeproy3902.speakforme.core.Phrase
import io.github.subhadeeproy3902.speakforme.core.Sound
import io.github.subhadeeproy3902.speakforme.core.Talk
import io.github.subhadeeproy3902.speakforme.core.Trouble
import io.github.subhadeeproy3902.speakforme.core.Way
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.core.Words
import io.github.subhadeeproy3902.speakforme.core.resample
import io.github.subhadeeproy3902.speakforme.ui.Does
import io.github.subhadeeproy3902.speakforme.ui.KeyTry
import io.github.subhadeeproy3902.speakforme.ui.Need
import io.github.subhadeeproy3902.speakforme.ui.Phone
import io.github.subhadeeproy3902.speakforme.ui.Photo
import io.github.subhadeeproy3902.speakforme.ui.Place
import io.github.subhadeeproy3902.speakforme.ui.Prefs
import io.github.subhadeeproy3902.speakforme.ui.Step
import io.github.subhadeeproy3902.speakforme.ui.Typed
import io.github.subhadeeproy3902.speakforme.ui.Ui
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
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class KtApp : Application() { val brain by lazy { Brain(this) } }
val Context.brain get() = (applicationContext as KtApp).brain

/** Something only the visible app can do. */
sealed interface Ask { data class Open(val place: Place) : Ask; data class Allow(val need: Need) : Ask; data class Tell(val text: String) : Ask; data class Take(val gallery: Boolean) : Ask; data class Link(val url: String) : Ask }

/** Ties everything together: one of these lives as long as the app does. */
class Brain(val app: Application) : Does {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.w("SpeakForMe", "went wrong", e) })
    private val work = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
    private val audio = app.getSystemService(AudioManager::class.java); private val net = app.getSystemService(ConnectivityManager::class.java)
    private val store = Store(app); private val http = Live.client(); private val google = Google(http, { store.key })
    private val packs: Packs = Packs(app, http, scope) { got() }
    private fun now() = SystemClock.elapsedRealtime()

    private val _ui = MutableStateFlow(store.prefs().let { Ui(prefs = it, history = store.history(), typed = Typed(from = it.read, to = it.theirs)) }); val ui = _ui.asStateFlow()
    val asks = MutableSharedFlow<Ask>(extraBufferCapacity = 8)
    private val prefs get() = _ui.value.prefs
    @Volatile var visible = false; set(on) { field = on; if (on) { if (!prefs.offlineOnly || hears) warm() } else restLater() }
    @Volatile private var online = true; @Volatile private var blocked = false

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
    private val hearing = Ear { pcm, langs -> timed("heard ${pcm.size / 16} ms of sound") { ear().hear(pcm, langs) } }
    /** What took how long. Only the test build uses it. */
    @Volatile var clock: ((String) -> Unit)? = null
    private inline fun <T> timed(what: String, work: () -> T): T { val c = clock ?: return work(); val t = now(); return work().also { c("$what: ${now() - t} ms") } }
    /** Starts the engine again. Only the test build uses it. */
    internal fun again() { rest(); fresh() }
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
                voices()
            } catch (e: Exception) { Log.w("SpeakForMe", "loading", e); asks.tryEmit(Ask.Tell("The translator could not start. Close some other apps and try again.")) }
            _ui.update { it.copy(phone = it.phone.copy(waking = false)) }
        } }
    /** The voices that may be needed in a moment. */
    private suspend fun voices() { val b = prefs.both; for (l in listOf(b.theirs, b.mine)) if (l == b.theirs || prefs.aloud) voice.wake(l) }
    /** Nobody uses it: after three minutes the memory is given back. */
    private var resting: Job? = null
    private fun restLater() { resting?.cancel(); resting = scope.launch { delay(180_000); if (!visible && !mic.on) rest() } }
    private fun rest() { synchronized(door) { ears?.close(); ears = null }; bridges.close(); warmed.clear() }

    private val speaker = Speaker(audio, { talk.voiceStarted(it) }, { talk.voiceEnded(it); if (it == outside.get()) quiet() }) { talk.voiceLevel(it) }
    val talk: Talk = Talk(scope, ::now, speaker, { ends.of(it) > .5f }, { prefs.let { Talk.Rules(it.auto, it.pace.fast, it.pace.slow, it.aloud, it.both, own = it.voice == Live.PHONE) } }, ::pick, { if (it?.alone == true) null else phone() },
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

    private var liveNow: LiveInterpreter? = null; private var phoneNow: PhoneInterpreter? = null; @Volatile private var restUntil = 0L; private var counted = 0L
    @Synchronized private fun live(): LiveInterpreter? {
        val k = store.key ?: return null
        return liveNow ?: LiveInterpreter(http, "${Live.URL}?key=$k", prefs.both, prefs.voice, scope, ::now) { e -> if (e is Interpreter.Out.Failed) android.util.Log.w("SpeakForMe", "Google: ${e.why}: ${Live.complaint}"); if (e is Interpreter.Out.Failed) restUntil = now() + when (e.why) { Trouble.NoInternet -> 8_000; Trouble.Busy -> 15_000; Trouble.Limit -> 60_000; Trouble.BadKey -> 600_000 }; talk.on(e) }.also { liveNow = it; counted = 0 }
    }
    /** The phone understands them without the internet. */
    private val hears get() = packs.can(prefs.both)
    @Synchronized private fun phone(): PhoneInterpreter? = if (!hears) null else phoneNow ?: PhoneInterpreter(prefs.both, hearing, { s, f, t -> timed("translated ${s.length} letters") { words.translate(s, f, t) } }, { t, l -> if (l == prefs.theirs || prefs.aloud) timed("voice for ${t.length} letters") { voice.speak(t, l) } else null }, scope, work, { Log.w("SpeakForMe", "on the phone", it) }, stop = { Native.stop() }, soon = { scope.launch(Dispatchers.IO) { bridges.touch() } }) { talk.on(it) }.also { phoneNow = it }
    /** A setting was changed. What is being said right now is still finished the old way. */
    @Synchronized internal fun fresh() { count(); liveNow?.retire(); liveNow = null; phoneNow = null; restUntil = 0; if (talk.state.value.phase != Phase.Off || (visible && hears)) warm() }
    /** The phone itself comes first: no limits, no waiting for the net. Google only helps until the downloads are there. */
    private fun pick(): Interpreter? = phone() ?: if (prefs.offlineOnly) null else live()
    private fun warm() { if (hears) wake() else if (online && !prefs.offlineOnly && talk.state.value.phase != Phase.Off) live()?.warmUp(them = talk.state.value.only != Who.Me, me = talk.state.value.only.let { it == Who.Me || (it == null && prefs.auto) }) }

    init {
        scope.launch { talk.state.collect { t -> _ui.update { it.copy(talk = t) } } }
        talk.watch()
        net.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) { val o = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED); if (o && !online) { restUntil = 0; online = true; if (talk.state.value.phase != Phase.Off) warm() }; online = o }
            override fun onLost(n: Network) { online = false }
        })
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() { override fun onAudioDevicesAdded(d: Array<out AudioDeviceInfo>) = refresh(); override fun onAudioDevicesRemoved(d: Array<out AudioDeviceInfo>) = refresh() }, android.os.Handler(app.mainLooper))
        if (Lang.Ml in prefs.both) scope.launch(work) { runCatching { engine(Lang.Ml, Lang.En); engine(Lang.En, Lang.Ml) } }
        scope.launch { delay(300); voice.has(prefs.theirs); voice.has(prefs.read); refresh() }
        scope.launch(work) { talk.state.map { it.phase }.distinctUntilChanged().collect { if (it == Phase.Hearing) voices() } }      // somebody is talking: soon a voice is needed
        refresh()
    }

    /** Looks again at what this phone allows and has. */
    fun refresh() { scope.launch(Dispatchers.IO) {
        fun ok(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
        speaker.ear = audio.buds() != null
        val x = Phone(
            mic = ok(Manifest.permission.RECORD_AUDIO), key = store.key != null, voice = voice.has(prefs.theirs), battery = app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName),
            overlay = Settings.canDrawOverlays(app), notify = Build.VERSION.SDK_INT < 33 || ok(Manifest.permission.POST_NOTIFICATIONS), earbuds = audio.buds()?.productName?.toString(),
            xiaomi = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco"), mbToday = store.used(0), packs = packs.list(prefs.both), version = BuildConfig.VERSION_NAME,
            blocked = blocked && mic.on, mute = mute(), call = away, waking = _ui.value.phone.waking,
        )
        _ui.update { it.copy(phone = x) }
    } }
    /** So quiet that nobody would hear the phone. */
    private fun mute() = audio.buds() == null && audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 5 < audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    /** A download moved on. */
    private fun got() { val l = packs.list(prefs.both); val more = l.count { it.done } != _ui.value.phone.packs.count { it.done }; _ui.update { it.copy(phone = it.phone.copy(packs = l)) }; if (more) { fresh(); refresh() } }

    // ------------------------------------------------ listening

    val listening get() = mic.on
    val hasWayToTranslate get() = store.key != null || hears
    fun listen(on: Boolean) {
        val waited = away; if (!on) away = false
        if (on == mic.on) { if (waited && !on) { store.wasOn = false; refresh() }; return }
        if (on) {
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { asks.tryEmit(Ask.Allow(Need.Mic)); return }
            if (!hasWayToTranslate) { asks.tryEmit(Ask.Open(Place.Setup)); return }
            talk.start(); mic.open(); warm(); store.wasOn = true; Listener.start(app)
        } else { mic.close(); talk.pause(); store.wasOn = false; count(); if (!visible) restLater() }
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
    /** What went over the lines to Google since the last change of a setting. */
    val bytes get() = liveNow?.bytes ?: 0
    fun count() { val b = bytes; if (b > counted) { val mb = store.used(b - counted); counted = b; _ui.update { it.copy(phone = it.phone.copy(mbToday = mb)) } } }

    override fun mic() { if (away) { anyway = true; away = false }; listen(!mic.on) }
    override fun hold(down: Boolean) { if (down && !mic.on) listen(true); talk.hold(down) }
    override fun hush() { saying?.cancel(); talk.hush(); quiet() }
    override fun side(who: Who?) = talk.side(who)

    // ------------------------------------------------ saying things

    private val outside = AtomicLong(); private var saying: Job? = null
    /** Speaks something that did not come from the conversation, such as a phrase. */
    private fun speak(text: String, l: Lang = Lang.ofScript(text) ?: prefs.theirs) { saying?.cancel(); _ui.update { it.copy(playing = text) }; saying = scope.launch {
        val s = voice.speak(text, l) ?: runCatching { google.speak(text, Live.voice(prefs.voice, l)) }.getOrNull(); ensureActive()
        if (s != null) play(s) else { quiet(); asks.tryEmit(Ask.Tell("This phone has no ${l.english} voice yet.${if (l == prefs.theirs) " Get it in Settings, Phone setup." else ""}")) }
    } }
    /** The app stops listening while this sounds. */
    internal fun play(s: Sound) { val id = outside.decrementAndGet(); speaker.stop(); talk.outside(id); speaker.sayWhole(id, s.pcm, s.rate); speaker.finish(id) }
    private fun quiet() = _ui.update { it.copy(playing = null, typed = it.typed.copy(speaking = false)) }

    override fun say(line: Line) { saying?.cancel(); quiet(); if (talk.hasVoice(line.id)) talk.again(line.id) else speak(line.said, Lang.ofScript(line.said) ?: prefs.both.into(line.who)) }
    override fun hear(line: Line) { val r = talk.recording(line.id); if (r != null) { saying?.cancel(); play(Sound(r, Live.RATE_IN)) } else speak(line.heard) }
    override fun phrase(p: Phrase) { val said = p.said(prefs.theirs); if (_ui.value.playing == said) hush() else speak(said) }
    override fun reply(p: Phrase) { val said = p.said(prefs.theirs); talk.tell(p.text(prefs.read), said, prefs.read); speak(said) }
    override fun copy(text: String) { app.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("translation", text)); if (Build.VERSION.SDK_INT < 33) asks.tryEmit(Ask.Tell("Copied")) }
    override fun paste(): String? = app.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString()

    // ------------------------------------------------ typing and photos

    private var typing: Job? = null
    private val way = Way()
    override fun type(text: String) {
        val shown = _ui.value.typed; val script = Lang.ofScript(text); val both = prefs.both; val to = way.of(text, both); val out = to == both.theirs
        val from = if (out) script?.takeIf { it != to } ?: both.mine else both.theirs
        val roman = script == Lang.En && from != Lang.En               // Malayalam in English letters
        _ui.update { it.copy(typed = Typed(text, from, to, if (text.isBlank()) "" else shown.out, text.isNotBlank())) }
        typing?.cancel(); if (text.isBlank()) return
        typing = scope.launch {
            delay(350)
            val known = script?.takeIf { !roman }?.let { Words.known(text, it) }?.text(to)
            // Malayalam in English letters ("evide pokunnu") is beyond the phone, so Google may help there while it has a key.
            val big = !roman && packs.bridge(script ?: Lang.En, to) != null
            val best = known ?: if (!big && online && store.key != null && !prefs.offlineOnly) withTimeoutOrNull(5_000) { runCatching { google.translate(text, to, from) }.getOrNull() } else null
            val own = if (best == null && !roman) withContext(work) { words.translate(text, script ?: Lang.En, to) } else null; val said = best ?: own?.text ?: ""
            val means = if (out && said.isNotBlank()) withContext(work) { back(said) } else null
            _ui.update { if (it.typed.text != text) it else it.copy(typed = it.typed.copy(out = said.ifBlank { "This one needs the internet." }, busy = false, sure = best != null || own?.sure == true, means = means, alone = best == null, failed = said.isBlank())) }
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
    override fun photo(gallery: Boolean) { asks.tryEmit(Ask.Take(gallery)) }
    fun read(jpeg: ByteArray) { _ui.update { it.copy(photo = Photo(busy = true)) }; scope.launch {
        val x = try { google.read(jpeg, prefs.read).let { if (it.isEmpty()) Photo(problem = "I could not find any writing. Go closer, and hold the phone still.") else Photo(pairs = it) } } catch (p: Google.Problem) { Photo(problem = explain(p.why)) }
        _ui.update { it.copy(photo = x) }
    } }
    private fun explain(t: Trouble) = when (t) { Trouble.NoInternet -> "This needs the internet, and there is none right now."; Trouble.BadKey -> if (store.key == null) "This needs your free Google key. Add it in Settings." else "Google did not accept your key. Check it in Settings."; Trouble.Limit -> "Google says: too many requests. Try again in a minute."; Trouble.Busy -> "Google did not answer properly. Try again." }

    // ------------------------------------------------ settings

    override fun prefs(change: (Prefs) -> Prefs) {
        val a = prefs; val b = change(a); if (a == b) return
        _ui.update { it.copy(prefs = b, typed = if (a.both != b.both) Typed(from = b.read, to = b.theirs) else it.typed) }; store.save(b)
        if (a.both != b.both) { typing?.cancel(); way.reset() }
        if (a.both != b.both || a.voice != b.voice || a.offlineOnly != b.offlineOnly) fresh()
        refresh()
    }
    override fun key(text: String) { val text = text.filter { it in '!'..'~' }; _ui.update { it.copy(key = KeyTry(busy = true)) }; scope.launch {
        val why = google.test(text); val ok = why == null || why == Trouble.Limit
        if (ok) { store.key = text; fresh(); refresh() }
        _ui.update { it.copy(key = KeyTry(ok = ok, problem = when (why) { null, Trouble.Limit -> null; Trouble.NoInternet -> "There is no internet right now. Try again later."; Trouble.BadKey -> "Google does not know this key. Copy all of it and paste again."; Trouble.Busy -> "Google did not answer properly. Try again in a minute." })) }
    } }
    override fun fix(need: Need) { asks.tryEmit(Ask.Allow(need)) }
    override fun link(url: String) { asks.tryEmit(Ask.Link(url)) }
    override fun pack(id: String, get: Boolean) {
        if (get) { if (packs.fits(id)) packs.get(id) else asks.tryEmit(Ask.Tell("There is not enough free space on this phone.")) }
        else if (_ui.value.phone.packs.firstOrNull { it.id == id }?.progress != null) packs.stop(id) else scope.launch(Dispatchers.IO) { packs.delete(id); rest(); fresh() }
    }
    /** Asked from Google once. After that it comes from memory, because the free limit for these is low. */
    private val samples = java.util.concurrent.ConcurrentHashMap<String, Sound>()
    override fun sample(voice: String) { if (_ui.value.playing == voice) { hush(); return }; saying?.cancel(); _ui.update { it.copy(playing = voice) }; saying = scope.launch {
        try { val l = prefs.theirs; val h = this@Brain.voice.hello.getValue(l); val s = (if (voice == Live.PHONE) withContext(work) { this@Brain.voice.speak(h, l) } else null) ?: samples[voice + l] ?: google.speak(h, Live.voice(voice, l)).also { samples[voice + l] = it }; ensureActive(); play(s) } catch (p: Google.Problem) { quiet(); asks.tryEmit(Ask.Tell(explain(p.why))) } } }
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
        val sample = app.assets.open("sample.raw").use { it.readBytes() }.let { Google.wav(it).pcm }

        step(0) { if (!_ui.value.phone.mic) false to "Not allowed yet. Allow it in Phone setup." else { var top = 0; var n = 0; var silenced = false; val m = Mic(audio, { silenced = it }) { f -> n++; for (v in f) top = maxOf(top, kotlin.math.abs(v.toInt())) }; m.open(); delay(1500); m.close(); (n > 20 && top > 3 && !silenced) to if (silenced) "Another app is using it." else if (n > 20 && top > 3) "Works" else "It gives no sound." } }
        step(1) { val d = SpeechDetector(app); val t = System.nanoTime(); var talk = 0; val frames = sample.size / 512; for (i in 0 until frames) if (d.of(sample.copyOfRange(i * 512, i * 512 + 512)) > .5f) talk++; val each = (System.nanoTime() - t) / 1e6 / frames; val t2 = System.nanoTime(); ends.of(sample); val ms = (System.nanoTime() - t2) / 1_000_000; (talk * 2 > frames) to if (talk * 2 > frames) "It hears the voice, and notices the end of a sentence in $ms ms." else "It missed the voice in the recording ($talk of $frames, ${"%.1f".format(Locale.US, each)} ms)." }
        step(2) { val t = System.nanoTime(); val o = words.translate("നാളെ രാവിലെ ഒൻപത് മണിക്ക് വരൂ", Lang.Ml, Lang.En); (o != null && o.text.isNotBlank()) to "“${o?.text}” in ${(System.nanoTime() - t) / 1_000_000} ms" }
        if (store.key == null || prefs.offlineOnly) { for (i in 3..4) if (phone() == null) set(i, Step.State.Bad, "Needs the download, see Settings, Translator.") }
        if (pick() != null) {
            step(3) { val theirs = if (prefs.theirs == Lang.Ml) sample else voice.speak(question.getValue(prefs.theirs), prefs.theirs)?.let { resample(it.pcm, it.rate, Live.RATE_IN) } ?: return@step false to "The phone has no ${prefs.theirs.english} voice to test with."; val r = tryOut(theirs, null); if (prefs.aloud) r.voice?.let { play(it); delay(it.pcm.size * 1000L / it.rate + 600) }; (r.said.isNotBlank()) to if (r.said.isBlank()) r.problem else "“${r.said}” ${"%.1f".format(Locale.US, r.ms / 1000f)} s after the last word" }
            step(4) { val mine = voice.speak(question.getValue(prefs.read), prefs.read); if (mine == null) false to "The phone has no ${prefs.read.english} voice to test with." else { val r = tryOut(resample(mine.pcm, mine.rate, Live.RATE_IN), true); (r.voice != null) to if (r.voice == null) r.problem else { play(r.voice!!); "“${r.said}” Voice ready ${"%.1f".format(Locale.US, r.ms / 1000f)} s after the last word" } } }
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
        val r = Tried(); val sound = ArrayList<ShortArray>(); var rate = 24_000; var ended = 0L; val done = MutableStateFlow(false); val k = store.key; var first = 0L
        val side = if (mine == true) Who.Me else Who.Them
        val out: (Interpreter.Out) -> Unit = { e -> when (e) { is Interpreter.Out.Said -> if (e.side == side) { r.said = e.text; if (mine == null) r.ms = maxOf(0, now() - ended).takeIf { ended > 0 } ?: 0 }; is Interpreter.Out.Voice -> if (e.side == side) { if (first == 0L) first = now(); synchronized(sound) { sound += e.pcm; rate = e.rate } }; is Interpreter.Out.Failed -> { r.problem = explain(e.why); done.value = true }; is Interpreter.Out.Done -> done.value = true; else -> {} } }
        val i: Interpreter = if (k != null && !hears) LiveInterpreter(http, "${Live.URL}?key=$k", prefs.both, prefs.voice, scope, ::now, out).also { it.warmUp(); delay(1200) } else PhoneInterpreter(prefs.both, hearing, words::translate, { t, l -> voice.speak(t, l) }, scope, work, { r.problem = it.message ?: "Failed" }, out = out)
        try {
            val near = Near(); val all = ShortArray(Live.RATE_IN * 3 / 10) + pcm
            i.begin(1, null); var n = 0; val from = now(); while (n + 512 <= all.size) { i.audio(1, near.of(all.copyOfRange(n, n + 512))); n += 512; delay(maxOf(0, from + n / 16 - now())) }
            ended = now(); i.pause(1); repeat(15) { i.audio(1, ShortArray(512)); delay(32) }; i.end(1)
            withTimeoutOrNull(12_000) { done.first { it } }
            if (first > 0) { if (mine == true) r.ms = maxOf(480, first - ended); r.voice = synchronized(sound) { val all = ShortArray(sound.sumOf { it.size }); var at = 0; for (s in sound) { s.copyInto(all, at); at += s.size }; Sound(all, rate) } }
        } finally { i.close() }
        return r
    }
}
