package fr.charles.gfnpad

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var deviceList: LinearLayout
    private val listener: () -> Unit = { refresh() }
    private val dp by lazy { resources.displayMetrics.density }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * dp).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = "GFN Pad"
            textSize = 28f
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Ton téléphone devient une manette Bluetooth pour ta TV."
        })
        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, pad, 0, pad)
        }
        root.addView(status)
        root.addView(button("🎮  Ouvrir la manette") {
            startActivity(Intent(this, GamepadActivity::class.java))
        })

        root.addView(header("1. Appairage (une seule fois)"))
        root.addView(TextView(this).apply {
            text = "Garde cette app ouverte, puis appaire la TV depuis les réglages Bluetooth du téléphone " +
                "(sur la TV : Paramètres > Télécommandes et accessoires pour la rendre visible)."
        })
        root.addView(button("Ouvrir les réglages Bluetooth") {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        })
        root.addView(button("Rendre le téléphone visible (2 min)") {
            startActivity(
                Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                    .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
            )
        })

        root.addView(header("2. Connexion à la TV"))
        deviceList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(deviceList)
        root.addView(button("Déconnecter") { HidGamepad.disconnect() })

        setContentView(ScrollView(this).apply { addView(root) })
        ensurePermissions()
    }

    override fun onResume() {
        super.onResume()
        HidGamepad.addListener(listener)
        refresh()
    }

    override fun onPause() {
        super.onPause()
        HidGamepad.removeListener(listener)
    }

    private fun hasPermissions(): Boolean =
        Build.VERSION.SDK_INT < 31 || PERMS.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun ensurePermissions() {
        if (hasPermissions()) start() else requestPermissions(PERMS, REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMS) return
        if (hasPermissions()) start() else status.text = "Permission Bluetooth refusée : l'app ne peut pas fonctionner."
    }

    @Suppress("DEPRECATION")
    private fun start() {
        if (!HidGamepad.init(this)) {
            refresh()
            return
        }
        if (!HidGamepad.isBluetoothOn()) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT)
        }
        refresh()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BT) refresh()
    }

    private fun refresh() {
        status.text = HidGamepad.statusText()
        deviceList.removeAllViews()
        if (!hasPermissions()) return
        val bonded = HidGamepad.bondedDevices()
        if (bonded.isEmpty()) {
            deviceList.addView(TextView(this).apply { text = "Aucun appareil appairé pour l'instant." })
            return
        }
        val current = HidGamepad.device
        for (d in bonded) {
            val mark = if (d == current) "  ✓" else ""
            deviceList.addView(button(HidGamepad.name(d) + mark) { HidGamepad.connect(d) })
        }
    }

    private fun header(t: String) = TextView(this).apply {
        text = t
        textSize = 18f
        setTypeface(null, Typeface.BOLD)
        setPadding(0, (24 * dp).toInt(), 0, (6 * dp).toInt())
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        setOnClickListener { onClick() }
    }

    companion object {
        private const val REQ_PERMS = 1
        private const val REQ_BT = 2
        private val PERMS = arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
        )
    }
}
