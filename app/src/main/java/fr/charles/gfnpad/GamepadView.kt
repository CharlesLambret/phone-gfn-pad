package fr.charles.gfnpad

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Manette virtuelle plein écran, disposition inspirée de la manette tactile GeForce NOW :
 * LT/LB et RT/RB en haut, View/Home/Menu au centre, stick gauche + croix à gauche,
 * stick droit + ABXY à droite, L3/R3 à côté des sticks.
 */
@SuppressLint("ViewConstructor")
class GamepadView(
    context: Context,
    private val onState: (GamepadState) -> Unit,
    private val onExit: () -> Unit,
    private val onReconnect: () -> Unit,
) : View(context) {

    /** Boutons de l'app (pas envoyés à la TV). */
    private val exitRect = RectF()
    private val reconnectRect = RectF()
    var connected: Boolean = false
        set(v) { field = v; invalidate() }

    private class Button(val label: String, val bit: Int, val round: Boolean, val color: Int = Color.WHITE) {
        val rect = RectF()
        fun hit(x: Float, y: Float, slop: Float) =
            x >= rect.left - slop && x <= rect.right + slop && y >= rect.top - slop && y <= rect.bottom + slop
    }

    private class Stick {
        var cx = 0f; var cy = 0f; var r = 0f
        var vx = 0f; var vy = 0f
        var active = false
        fun hit(x: Float, y: Float) = hypot(x - cx, y - cy) <= r * 1.4f
        fun set(x: Float, y: Float) {
            var dx = (x - cx) / r
            var dy = (y - cy) / r
            val m = hypot(dx, dy)
            if (m > 1f) { dx /= m; dy /= m }
            vx = dx; vy = dy
        }
    }

    private class Dpad {
        var cx = 0f; var cy = 0f; var s = 0f
        var hat = GamepadState.HAT_CENTER
        fun hit(x: Float, y: Float) = abs(x - cx) <= s * 1.2f && abs(y - cy) <= s * 1.2f
        fun hatAt(x: Float, y: Float): Int {
            val dx = x - cx
            val dy = y - cy
            if (hypot(dx, dy) < s * 0.25f) return GamepadState.HAT_CENTER
            val deg = Math.toDegrees(atan2(dy, dx).toDouble())
            val sector = ((deg / 45.0).roundToInt() + 8) % 8 // 0=droite, 2=bas, 4=gauche, 6=haut
            return (sector + 2) % 8                          // HID : 0=haut, 2=droite, 4=bas, 6=gauche
        }
    }

    private sealed class Target {
        object Buttons : Target()
        object Pad : Target()
        class S(val stick: Stick) : Target()
    }

    private val buttons = listOf(
        Button("LT", Btn.LT, false), Button("LB", Btn.LB, false),
        Button("RT", Btn.RT, false), Button("RB", Btn.RB, false),
        Button("View", Btn.VIEW, true), Button("Home", Btn.HOME, true), Button("Menu", Btn.MENU, true),
        Button("A", Btn.A, true, Color.rgb(108, 194, 74)),
        Button("B", Btn.B, true, Color.rgb(229, 72, 63)),
        Button("X", Btn.X, true, Color.rgb(61, 143, 224)),
        Button("Y", Btn.Y, true, Color.rgb(242, 194, 48)),
        Button("L3", Btn.L3, true), Button("R3", Btn.R3, true),
    )
    private val leftStick = Stick()
    private val rightStick = Stick()
    private val dpad = Dpad()

    private val targets = HashMap<Int, Target>()
    private val pos = HashMap<Int, PointF>()
    private var pressedBits = 0
    private var slop = 0f

    var status: String = ""
        set(v) { field = v; invalidate() }

    private val green = Color.rgb(118, 185, 0)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * resources.displayMetrics.density
        color = Color.argb(140, 255, 255, 255)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun btn(bit: Int) = buttons.first { it.bit == bit }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val W = w.toFloat()
        val H = h.toFloat()
        slop = 0.02f * H
        fun rect(bit: Int, l: Float, t: Float, r: Float, b: Float) = btn(bit).rect.set(l * W, t * H, r * W, b * H)
        fun circ(bit: Int, cx: Float, cy: Float, rad: Float) = btn(bit).rect.set(cx - rad, cy - rad, cx + rad, cy + rad)

        rect(Btn.LT, .02f, .04f, .16f, .15f); rect(Btn.LB, .02f, .18f, .16f, .28f)
        rect(Btn.RT, .84f, .04f, .98f, .15f); rect(Btn.RB, .84f, .18f, .98f, .28f)

        val sr = .05f * H
        circ(Btn.VIEW, .40f * W, .12f * H, sr)
        circ(Btn.HOME, .50f * W, .12f * H, sr * 1.15f)
        circ(Btn.MENU, .60f * W, .12f * H, sr)

        leftStick.cx = .17f * W; leftStick.cy = .55f * H; leftStick.r = .17f * H
        dpad.cx = .36f * W; dpad.cy = .78f * H; dpad.s = .13f * H
        rightStick.cx = .64f * W; rightStick.cy = .78f * H; rightStick.r = .15f * H

        val ax = .85f * W; val ay = .55f * H; val d = .13f * H; val br = .075f * H
        circ(Btn.Y, ax, ay - d, br); circ(Btn.A, ax, ay + d, br)
        circ(Btn.X, ax - d, ay, br); circ(Btn.B, ax + d, ay, br)

        circ(Btn.L3, .06f * W, .86f * H, .055f * H)
        circ(Btn.R3, .76f * W, .88f * H, .05f * H)

        val ch = .07f * H
        exitRect.set(.36f * W, .40f * H, .48f * W, .40f * H + ch)
        reconnectRect.set(.52f * W, .40f * H, .66f * W, .40f * H + ch)

        // Évite que le geste "retour" d'Android se déclenche en jouant sur les bords.
        if (Build.VERSION.SDK_INT >= 29) {
            systemGestureExclusionRects = listOf(Rect(0, 0, (0.25f * W).toInt(), h), Rect((0.75f * W).toInt(), 0, w, h))
        }
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.rgb(16, 20, 24))

        text.color = Color.argb(200, 255, 255, 255)
        text.textSize = 0.045f * height
        c.drawText(status, width / 2f, 0.30f * height, text)

        for (b in buttons) {
            val pressed = ((pressedBits shr b.bit) and 1) == 1
            fill.color = if (pressed) green else Color.argb(34, 255, 255, 255)
            val cx = b.rect.centerX(); val cy = b.rect.centerY()
            if (b.round) {
                c.drawCircle(cx, cy, b.rect.width() / 2f, fill)
                c.drawCircle(cx, cy, b.rect.width() / 2f, stroke)
                text.textSize = if (b.label.length > 2) b.rect.width() * 0.28f else b.rect.width() * 0.45f
            } else {
                val rr = b.rect.height() * 0.3f
                c.drawRoundRect(b.rect, rr, rr, fill)
                c.drawRoundRect(b.rect, rr, rr, stroke)
                text.textSize = b.rect.height() * 0.45f
            }
            text.color = if (pressed) Color.BLACK else b.color
            c.drawText(b.label, cx, cy - (text.descent() + text.ascent()) / 2f, text)
        }

        drawChip(c, exitRect, "← Menu", Color.argb(200, 255, 255, 255))
        if (!connected) drawChip(c, reconnectRect, "↻ Reconnecter", green)

        drawStick(c, leftStick)
        drawStick(c, rightStick)
        drawDpad(c)
    }

    private fun drawChip(c: Canvas, r: RectF, label: String, color: Int) {
        fill.color = Color.argb(40, 255, 255, 255)
        val rr = r.height() / 2f
        c.drawRoundRect(r, rr, rr, fill)
        text.color = color
        text.textSize = r.height() * 0.45f
        c.drawText(label, r.centerX(), r.centerY() - (text.descent() + text.ascent()) / 2f, text)
    }

    private fun drawStick(c: Canvas, s: Stick) {
        fill.color = Color.argb(24, 255, 255, 255)
        c.drawCircle(s.cx, s.cy, s.r, fill)
        c.drawCircle(s.cx, s.cy, s.r, stroke)
        fill.color = if (s.active) green else Color.argb(90, 255, 255, 255)
        c.drawCircle(s.cx + s.vx * s.r * 0.55f, s.cy + s.vy * s.r * 0.55f, s.r * 0.45f, fill)
    }

    private fun drawDpad(c: Canvas) {
        val s = dpad.s; val t = s / 3f; val cx = dpad.cx; val cy = dpad.cy
        val arms = mapOf(
            0 to RectF(cx - t, cy - s, cx + t, cy - t),  // haut
            2 to RectF(cx + t, cy - t, cx + s, cy + t),  // droite
            4 to RectF(cx - t, cy + t, cx + t, cy + s),  // bas
            6 to RectF(cx - s, cy - t, cx - t, cy + t),  // gauche
        )
        val h = dpad.hat
        val on = setOfNotNull(
            if (h == 7 || h == 0 || h == 1) 0 else null,
            if (h in 1..3) 2 else null,
            if (h in 3..5) 4 else null,
            if (h in 5..7) 6 else null,
        )
        fill.color = Color.argb(34, 255, 255, 255)
        c.drawRect(cx - t, cy - t, cx + t, cy + t, fill)
        for ((k, r) in arms) {
            fill.color = if (k in on) green else Color.argb(34, 255, 255, 255)
            c.drawRoundRect(r, t * 0.3f, t * 0.3f, fill)
            c.drawRoundRect(r, t * 0.3f, t * 0.3f, stroke)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                // Reçoit les mouvements dès qu'ils arrivent, sans attendre l'image suivante.
                if (e.actionMasked == MotionEvent.ACTION_DOWN) requestUnbufferedDispatch(e)
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val x = e.getX(i); val y = e.getY(i)
                if (exitRect.contains(x, y)) { onExit(); return true }
                if (!connected && reconnectRect.contains(x, y)) { onReconnect(); return true }
                targets[id] = when {
                    leftStick.hit(x, y) -> Target.S(leftStick)
                    rightStick.hit(x, y) -> Target.S(rightStick)
                    dpad.hit(x, y) -> Target.Pad
                    else -> Target.Buttons // on peut glisser d'un bouton à l'autre
                }
                pos[id] = PointF(x, y)
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                pos[e.getPointerId(i)]?.set(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                targets.remove(id); pos.remove(id)
            }
            MotionEvent.ACTION_CANCEL -> { targets.clear(); pos.clear() }
        }
        update()
        return true
    }

    /** Remet tout au neutre (ex. quand l'app passe en arrière-plan). */
    fun reset() {
        targets.clear(); pos.clear()
        update()
    }

    private fun update() {
        var bits = 0
        var hat = GamepadState.HAT_CENTER
        leftStick.active = false
        rightStick.active = false
        for ((id, t) in targets) {
            val p = pos[id] ?: continue
            when (t) {
                is Target.S -> { t.stick.set(p.x, p.y); t.stick.active = true }
                Target.Pad -> hat = dpad.hatAt(p.x, p.y)
                Target.Buttons -> buttons.forEach { if (it.hit(p.x, p.y, slop)) bits = bits or (1 shl it.bit) }
            }
        }
        if (!leftStick.active) { leftStick.vx = 0f; leftStick.vy = 0f }
        if (!rightStick.active) { rightStick.vx = 0f; rightStick.vy = 0f }

        val newPress = (bits and pressedBits.inv()) != 0
        val newDir = hat != dpad.hat && hat != GamepadState.HAT_CENTER
        if (newPress || newDir) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

        pressedBits = bits
        dpad.hat = hat
        onState(GamepadState(bits, hat, leftStick.vx, leftStick.vy, rightStick.vx, rightStick.vy))
        invalidate()
    }
}
