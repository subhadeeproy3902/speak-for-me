package io.github.subhadeeproy3902.speakforme

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.github.subhadeeproy3902.speakforme.core.Phase
import io.github.subhadeeproy3902.speakforme.core.Who
import io.github.subhadeeproy3902.speakforme.ui.Ui
import kotlin.math.abs

/** A strip with the newest translation, on top of whatever app is open. Drag it up or down; tap it to open the translator. */
class Captions(private val c: Context) {
    private val wm = c.getSystemService(WindowManager::class.java); private var box: LinearLayout? = null; private var shown = ""
    private val big = TextView(c); private val small = TextView(c); private val away = Runnable { hide() }
    private fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private val place = WindowManager.LayoutParams(0, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(90) }

    fun show(ui: Ui, outside: Boolean) {
        val l = ui.talk.lines.lastOrNull(); val text = l?.let { if (it.who == Who.Them) it.said else it.heard } ?: ""
        if (!outside || !ui.prefs.captions || ui.talk.phase == Phase.Off || !Settings.canDrawOverlays(c)) { hide(); shown = "${l?.id}$text"; return }
        if (text.isBlank() || "${l?.id}$text" == shown) return
        shown = "${l?.id}$text"; big.text = text; small.text = if (l!!.who == Who.Them) l.heard else l.said; small.visibility = if (small.text.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
        val b = box ?: make().also { place.width = minOf(wm.currentWindowMetrics.bounds.width() - dp(24), dp(560)); runCatching { wm.addView(it, place); box = it } }
        b.removeCallbacks(away); b.postDelayed(away, 9_000)
    }
    fun hide() { box?.let { it.removeCallbacks(away); runCatching { wm.removeView(it) }; it.removeAllViews() }; box = null }

    @SuppressLint("ClickableViewAccessibility") private fun make() = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(13), dp(18), dp(14)); background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xF2252525.toInt()) }
        big.apply { textSize = 19f; setTextColor(0xFFFFFFFF.toInt()); typeface = c.resources.getFont(R.font.onest) }; small.apply { textSize = 15f; setTextColor(0xFFC6C6CC.toInt()); typeface = c.resources.getFont(R.font.anek_malayalam) }
        addView(big); addView(small)
        var from = 0f; var y0 = 0; var moved = false
        setOnTouchListener { v, e -> when (e.action) {
            MotionEvent.ACTION_DOWN -> { from = e.rawY; y0 = place.y; moved = false }
            MotionEvent.ACTION_MOVE -> { val d = (from - e.rawY).toInt(); if (abs(d) > dp(8)) moved = true; if (moved) { place.y = (y0 + d).coerceAtLeast(0); runCatching { wm.updateViewLayout(v, place) } } }
            MotionEvent.ACTION_UP -> if (!moved) { hide(); runCatching { Listener.open(c).send() } }
        }; true }
    }
}
