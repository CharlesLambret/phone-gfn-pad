package fr.charles.gfnpad

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.WindowManager

class GamepadActivity : Activity() {

    private lateinit var pad: GamepadView
    private val listener: () -> Unit = { pad.status = HidGamepad.statusText() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        pad = GamepadView(this) { HidGamepad.send(it) }
        setContentView(pad)
        HidGamepad.init(this)
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        HidGamepad.addListener(listener)
        listener()
    }

    override fun onPause() {
        super.onPause()
        pad.reset() // évite un bouton "coincé" côté TV
        HidGamepad.removeListener(listener)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }
}
