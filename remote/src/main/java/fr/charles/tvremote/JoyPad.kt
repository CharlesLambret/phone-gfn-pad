package fr.charles.tvremote

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Joystick central : on pose le doigt et on glisse dans une direction.
 * Plus on va loin du centre, plus ça défile vite. Un simple tap = OK.
 */
@SuppressLint("ViewConstructor")
class JoyPad(
    context: Context,
    private val canSend: () -> Boolean,
    private val onDirection: (Int) -> Unit, // code HID de la flèche
    private val onOk: () -> Unit,
) : View(context) {

    private val green = Color.rgb(118, 185, 0)
    private val base = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 34, 38) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * resources.displayMetrics.density
        color = Color.argb(90, 255, 255, 255)
    }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var cx = 0f; private var cy = 0f; private var r = 0f
    private var kx = 0f; private var ky = 0f // position du doigt relative au centre
    private var touching = false
    private var dir = 0          // flèche active (0 = aucune)
    private var moved = false    // a déclenché au moins une direction
    private var strength = 0f    // 0..1

    private val handler = Handler(Looper.getMainLooper())
    private val repeater = object : Runnable {
        override fun run() {
            if (dir == 0) return
            onDirection(dir)
            // 260 ms près du centre -> 60 ms au bord
            val delay = (260 - 200 * strength).toLong()
            handler.postDelayed(this, delay)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cx = w / 2f; cy = h / 2f
        r = min(w, h) / 2f * 0.92f
    }

    override fun onDraw(c: Canvas) {
        c.drawCircle(cx, cy, r, base)
        c.drawCircle(cx, cy, r, ring)
        // Chevrons
        for (d in listOf(KeyMap.UP, KeyMap.DOWN, KeyMap.LEFT, KeyMap.RIGHT)) {
            arrow.color = if (d == dir) green else Color.argb(150, 255, 255, 255)
            c.drawPath(chevron(d), arrow)
        }
        // Bouton central / curseur
        val kr = r * 0.30f
        knob.color = if (touching && !moved) green else if (touching) Color.argb(220, 255, 255, 255) else Color.rgb(60, 67, 74)
        c.drawCircle(cx + kx, cy + ky, kr, knob)
        label.textSize = kr * 0.6f
        label.color = if (touching) Color.BLACK else Color.WHITE
        c.drawText("OK", cx + kx, cy + ky - (label.descent() + label.ascent()) / 2f, label)
    }

    private fun chevron(d: Int): Path {
        val s = r * 0.11f
        val off = r * 0.78f
        val (dx, dy) = when (d) {
            KeyMap.UP -> 0f to -1f
            KeyMap.DOWN -> 0f to 1f
            KeyMap.LEFT -> -1f to 0f
            else -> 1f to 0f
        }
        val tipX = cx + dx * (off + s); val tipY = cy + dy * (off + s)
        val bx = cx + dx * (off - s); val by = cy + dy * (off - s)
        return Path().apply {
            moveTo(tipX, tipY)
            lineTo(bx + dy * s * 1.3f, by - dx * s * 1.3f)
            lineTo(bx - dy * s * 1.3f, by + dx * s * 1.3f)
            close()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!canSend()) return true
                parent?.requestDisallowInterceptTouchEvent(true) // pas de défilement de la page
                touching = true; moved = false
                update(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> if (touching) update(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (touching && !moved && e.actionMasked == MotionEvent.ACTION_UP) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onOk()
                }
                touching = false
                setDir(0)
                kx = 0f; ky = 0f
                invalidate()
            }
        }
        return true
    }

    private fun update(x: Float, y: Float) {
        var dx = x - cx
        var dy = y - cy
        val m = hypot(dx, dy)
        if (m > r) { dx = dx / m * r; dy = dy / m * r }
        kx = dx * 0.6f; ky = dy * 0.6f
        val d = min(m, r) / r
        strength = ((d - 0.35f) / 0.65f).coerceIn(0f, 1f)
        val newDir = when {
            d < 0.35f -> 0
            abs(dx) > abs(dy) -> if (dx > 0) KeyMap.RIGHT else KeyMap.LEFT
            else -> if (dy > 0) KeyMap.DOWN else KeyMap.UP
        }
        setDir(newDir)
        invalidate()
    }

    private fun setDir(d: Int) {
        if (d == dir) return
        handler.removeCallbacks(repeater)
        dir = d
        if (d != 0) {
            moved = true
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onDirection(d)
            handler.postDelayed(repeater, 380) // pause avant la répétition, comme une vraie télécommande
        }
    }
}
