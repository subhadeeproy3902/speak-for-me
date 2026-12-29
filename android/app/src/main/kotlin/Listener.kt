package io.github.subhadeeproy3902.speakforme

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keeps the app alive while it listens, with a notification to pause it from anywhere. */
class Listener : Service() {
    private var scope: CoroutineScope? = null
    private val lock by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "speakforme:listening") }
    private val captions by lazy { Captions(this) }

    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val b = brain
        when (intent?.action) { PAUSE -> b.listen(false); RESUME -> b.listen(true); STOP -> { b.listen(false); quit(); return START_NOT_STICKY } }
        if (intent == null && !b.listening) { if (Store(this).wasOn) offer(this); quit(); return START_NOT_STICKY }      // Android closed the app and woke it up again
        try { startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) } catch (e: Exception) { b.listen(false); offer(this); quit(); return START_NOT_STICKY }
        if (scope == null) watch(b)
        return START_STICKY
    }
    private fun quit() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }

    @OptIn(FlowPreview::class) private fun watch(b: Brain) {
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main); scope = s
        s.launch { b.talk.state.map { it.phase to it.lines.lastOrNull()?.let { l -> l.said + l.heard } }.distinctUntilChanged().sample(500).collect { getSystemService(NotificationManager::class.java).notify(1, note()) } }
        s.launch { b.ui.collect { captions.show(it, !b.visible) } }
        s.launch { var idle = 0; var n = 0; while (isActive) {
            delay(1_000); b.everySecond(); if (++n % 15 == 0) b.count()
            if (b.listening) { idle = 0; if (!lock.isHeld) lock.acquire(6 * 3_600_000L) } else { if (lock.isHeld) lock.release(); if (!b.onHold && ++idle > 1_800) quit() }
        } }
    }
    override fun onDestroy() { scope?.cancel(); scope = null; captions.hide(); if (lock.isHeld) lock.release(); super.onDestroy() }

    private fun note(): Notification {
        val t = brain.talk.state.value; val on = t.phase != Phase.Off; val last = t.lines.lastOrNull()
        fun action(name: String, what: String) = Notification.Action.Builder(null, name, PendingIntent.getService(this, what.hashCode(), Intent(this, Listener::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this, channel(this)).setSmallIcon(R.drawable.ic_note).setColor(0xFFFFE500.toInt()).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setCategory(Notification.CATEGORY_SERVICE)
            .setContentTitle(if (brain.onHold) "Waiting for your call to end" else if (on) status(t, brain.ui.value.prefs.both) else "Paused").setContentText(last?.let { if (it.who == Who.Them) it.said else it.heard } ?: brain.ui.value.prefs.both.let { "${it.theirs.english} and ${it.mine.english}" })
            .setContentIntent(open(this)).apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .addAction(if (on) action("Pause", PAUSE) else action("Listen", RESUME)).addAction(action("Close", STOP)).build()
    }

    companion object {
        private const val PAUSE = "pause"; private const val RESUME = "resume"; private const val STOP = "stop"
        fun start(c: Context) { runCatching { c.startForegroundService(Intent(c, Listener::class.java)) } }
        /** The state changed: a running service shows it. */
        fun changed(c: Context) { TileService.requestListeningState(c, android.content.ComponentName(c, QuickTile::class.java)) }
        private fun channel(c: Context): String { c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("listening", "Listening", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }); return "listening" }
        fun open(c: Context): PendingIntent = PendingIntent.getActivity(c, 0, Intent(c, Main::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        /** Android does not let an app switch on the microphone by itself, so it asks. */
        fun offer(c: Context) = c.getSystemService(NotificationManager::class.java).notify(2, Notification.Builder(c, channel(c)).setSmallIcon(R.drawable.ic_note).setColor(0xFFFFE500.toInt()).setAutoCancel(true).setContentTitle("Tap to listen again").setContentText("The translator was stopped by the phone.").setContentIntent(PendingIntent.getActivity(c, 1, Intent(c, Door::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)).build())
    }
}

/** An invisible page that switches listening on: Android wants the app to be on the screen for that. */
class Door : Activity() { override fun onResume() { super.onResume(); val b = brain; b.listen(true); if (!b.listening && !b.ui.value.ready) startActivity(Intent(this, Main::class.java)); window.decorView.postDelayed({ finish() }, 250) } }

/** The switch in the quick settings. */
class QuickTile : TileService() {
    override fun onStartListening() { qsTile?.apply { val on = brain.listening; state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; subtitle = if (on) "Listening" else "Off"; updateTile() } }
    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") override fun onClick() {
        if (brain.listening) { brain.listen(false); onStartListening(); return }
        val i = Intent(this, Door::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE)) else startActivityAndCollapse(i)
    }
}

class Boot : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_BOOT_COMPLETED) { val s = Store(c); if (s.wasOn && s.prefs().keep) Listener.offer(c) } } }
