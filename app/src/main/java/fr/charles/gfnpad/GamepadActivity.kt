package fr.charles.gfnpad

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

class GamepadActivity : Activity() {

    private lateinit var pad: GamepadView
    private val listener: () -> Unit = {
        pad.status = HidGamepad.statusText()
        pad.connected = HidGamepad.device != null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        pad = GamepadView(
            this,
            onState = { HidGamepad.send(it) },
            onExit = { finish() },
            onReconnect = { HidGamepad.reconnect() },
        )
        setContentView(pad)
        HidGamepad.init(this)
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        HidGamepad.addListener(listener)
        HidGamepad.setLowLatency(true)
        listener()
    }

    override fun onPause() {
        super.onPause()
        pad.reset() // évite un bouton "coincé" côté TV
        HidGamepad.setLowLatency(false)
        HidGamepad.removeListener(listener)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            return
        }
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN)
    }
}
