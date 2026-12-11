package com.rust.assistant

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import kotlin.math.abs

enum class BubbleState { SLEEPING, LISTENING, WORKING, SPEAKING }

/**
 * Floating bubble drawn with SYSTEM_ALERT_WINDOW + TYPE_APPLICATION_OVERLAY,
 * so it shows over YouTube, WhatsApp and every other app.
 *
 * - 60dp colored circle with the persona letter (R / K / R)
 * - glowing pulse while LISTENING
 * - draggable, tap = listen again, long press = sleep
 * - SLEEPING: small faded 30dp dot (or hidden, see Settings)
 *
 * Every method must be called on the main thread.
 */
class OverlayManager(
    context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit
) {
    private val ctx: Context = context.applicationContext
    private val wm: WindowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = ctx.resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())

    private var view: BubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private var personality: Personality = PersonalityManager.getActive(ctx)
    private var state: BubbleState = BubbleState.SLEEPING

    private fun dp(v: Float) = (v * density).toInt()

    // Window sizes: awake window leaves room for the glow ring; sleeping window is the 30dp dot.
    private val awakeSize get() = dp(90f)
    private val sleepSize get() = dp(30f)

    fun canDraw(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx)

    /** Apply a new state (and optionally a new personality) and show/hide accordingly. */
    fun update(newState: BubbleState, p: Personality = personality) {
        personality = p
        state = newState

        val bubbleOn = PersonalityManager.isBubbleEnabled(ctx)
        val hideWhenSleeping = newState == BubbleState.SLEEPING && !PersonalityManager.isSleepDotEnabled(ctx)
        if (!bubbleOn || hideWhenSleeping || !canDraw()) {
            hide()
            return
        }
        ensureAttached()
        resizeFor(newState)
        view?.setBubble(p, newState)
    }

    fun hide() {
        val v = view ?: return
        savePosition()
        try { v.stopAnim(); wm.removeView(v) } catch (_: Exception) {}
        view = null
        params = null
    }

    fun destroy() = hide()

    private fun ensureAttached() {
        if (view != null) return
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        val lp = WindowManager.LayoutParams(
            awakeSize, awakeSize, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        val prefs = ctx.getSharedPreferences(PersonalityManager.PREFS, Context.MODE_PRIVATE)
        lp.x = prefs.getInt(KEY_X, ctx.resources.displayMetrics.widthPixels - awakeSize - dp(8f))
        lp.y = prefs.getInt(KEY_Y, dp(160f))

        val v = BubbleView(ctx)
        try {
            wm.addView(v, lp)
            view = v
            params = lp
        } catch (_: Exception) {
            view = null
            params = null
        }
    }

    /** Keep the bubble centered on the same spot when switching between dot and full bubble. */
    private fun resizeFor(s: BubbleState) {
        val lp = params ?: return
        val v = view ?: return
        val target = if (s == BubbleState.SLEEPING) sleepSize else awakeSize
        if (lp.width != target) {
            val cx = lp.x + lp.width / 2
            val cy = lp.y + lp.height / 2
            lp.width = target
            lp.height = target
            lp.x = cx - target / 2
            lp.y = cy - target / 2
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
        }
    }

    private fun savePosition() {
        val lp = params ?: return
        // store as the awake-size top-left so both sizes restore to the same center
        val cx = lp.x + lp.width / 2
        val cy = lp.y + lp.height / 2
        ctx.getSharedPreferences(PersonalityManager.PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_X, cx - awakeSize / 2)
            .putInt(KEY_Y, cy - awakeSize / 2)
            .apply()
    }

    private inner class BubbleView(c: Context) : View(c) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(2f).toFloat()
            color = 0xCCFFFFFF.toInt()
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = dp(26f).toFloat()
        }

        private var p: Personality = personality
        private var s: BubbleState = BubbleState.SLEEPING
        private var pulse = 0f // 0..1
        private var anim: ValueAnimator? = null

        private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var longFired = false
        private val longRunnable = Runnable {
            if (!dragging) {
                longFired = true
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                onLongPress()
            }
        }

        fun setBubble(persona: Personality, state: BubbleState) {
            p = persona
            s = state
            fill.color = persona.color
            glow.color = persona.color
            // pulse while listening (strong) and speaking/working (soft)
            if (state == BubbleState.LISTENING || state == BubbleState.SPEAKING || state == BubbleState.WORKING) {
                startAnim(if (state == BubbleState.LISTENING) 900L else 1500L)
            } else {
                stopAnim()
            }
            invalidate()
        }

        private fun startAnim(duration: Long) {
            stopAnim()
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                this.duration = duration
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        fun stopAnim() {
            anim?.cancel()
            anim = null
            pulse = 0f
        }

        override fun onDetachedFromWindow() {
            stopAnim()
            main.removeCallbacks(longRunnable)
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            if (s == BubbleState.SLEEPING) {
                fill.alpha = 90 // faded dot
                canvas.drawCircle(cx, cy, minOf(width, height) / 2f - dp(2f), fill)
                return
            }
            val base = dp(30f).toFloat() // 60dp circle
            val maxGlow = width / 2f - dp(1f)
            if (s == BubbleState.LISTENING || s == BubbleState.SPEAKING || s == BubbleState.WORKING) {
                val r = base + (maxGlow - base) * pulse
                glow.alpha = ((1f - pulse) * 150).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx, cy, r, glow)
                glow.alpha = 70
                canvas.drawCircle(cx, cy, base + dp(5f), glow)
            } else {
                glow.alpha = 60
                canvas.drawCircle(cx, cy, base + dp(5f), glow)
            }
            fill.alpha = 255
            canvas.drawCircle(cx, cy, base, fill)
            canvas.drawCircle(cx, cy, base - dp(1f), ring)
            val ty = cy - (text.descent() + text.ascent()) / 2f
            canvas.drawText(p.letter, cx, ty, text)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val lp = params ?: return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = e.rawX; downRawY = e.rawY
                    startX = lp.x; startY = lp.y
                    dragging = false; longFired = false
                    main.postDelayed(longRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downRawX
                    val dy = e.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        main.removeCallbacks(longRunnable)
                    }
                    if (dragging) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(this, lp) } catch (_: Exception) {}
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(longRunnable)
                    if (dragging) savePosition()
                    else if (!longFired) { performClick(); onTap() }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longRunnable)
                    return true
                }
            }
            return super.onTouchEvent(e)
        }

        override fun performClick(): Boolean = super.performClick()
    }

    companion object {
        private const val KEY_X = "bubble_x"
        private const val KEY_Y = "bubble_y"
    }
}
