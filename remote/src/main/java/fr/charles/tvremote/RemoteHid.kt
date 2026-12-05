package fr.charles.tvremote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * Fait passer le téléphone pour un clavier + télécommande Bluetooth HID standard.
 * La TV la voit comme un clavier Bluetooth : rien à installer côté TV.
 */
@SuppressLint("MissingPermission")
object RemoteHid {

    private const val ID_KB = 1
    private const val ID_CC = 2
    private const val PREFS = "tvremote"
    private const val KEY_LAST = "last_device"

    /** Clavier (rapport 1) + touches multimédia / télécommande "Consumer Control" (rapport 2). */
    private val DESCRIPTOR: ByteArray = intArrayOf(
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, // Keyboard
        0x85, ID_KB,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, // modificateurs Ctrl/Shift/Alt/GUI
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x08, 0x81, 0x03, // réservé
        0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00, // 6 touches
        0xC0,
        0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, // Consumer Control
        0x85, ID_CC,
        0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03,
        0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
        0xC0,
    ).map { it.toByte() }.toByteArray()

    private lateinit var appCtx: Context
    private var adapter: BluetoothAdapter? = null
    private var hid: BluetoothHidDevice? = null
    private var proxyRequested = false

    var supported = true
        private set
    var registered = false
        private set
    var device: BluetoothDevice? = null
        private set
    private var state = BluetoothProfile.STATE_DISCONNECTED
    private var pending: BluetoothDevice? = null

    private val listeners = mutableSetOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun addListener(l: () -> Unit) { listeners += l }
    fun removeListener(l: () -> Unit) { listeners -= l }
    private fun notifyChanged() = main.post { listeners.toList().forEach { it() } }

    fun init(ctx: Context): Boolean {
        if (proxyRequested) return supported
        appCtx = ctx.applicationContext
        val a = appCtx.getSystemService(BluetoothManager::class.java)?.adapter
        if (a == null) {
            supported = false
            return false
        }
        adapter = a
        supported = a.getProfileProxy(appCtx, serviceListener, BluetoothProfile.HID_DEVICE)
        proxyRequested = supported
        notifyChanged()
        return supported
    }

    fun isBluetoothOn(): Boolean = adapter?.isEnabled == true

    val btAdapter: BluetoothAdapter? get() = adapter

    /** Appareil en cours de connexion (pour l'affichage). */
    val connecting: BluetoothDevice?
        get() = if (state == BluetoothProfile.STATE_CONNECTING) pending else null

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            hid = proxy as BluetoothHidDevice
            register()
        }

        override fun onServiceDisconnected(profile: Int) {
            hid = null
            registered = false
            device = null
            state = BluetoothProfile.STATE_DISCONNECTED
            notifyChanged()
        }
    }

    private const val MAX_ATTEMPTS = 6
    private var attempts = 0
    private var everRegistered = false

    /** Dernier problème rencontré à l'activation (affiché à l'écran pour diagnostiquer). */
    var lastError: String? = null
        private set
    val gaveUp: Boolean get() = !registered && attempts >= MAX_ATTEMPTS

    private val regTimeout = Runnable { if (!registered) retryRegister("sans réponse du système") }

    private fun register() {
        val h = hid ?: return
        attempts++
        main.removeCallbacks(regTimeout)
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Télécommande TV",
            "Télécommande et clavier",
            "TV Remote",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            DESCRIPTOR,
        )
        // Certains constructeurs refusent les paramètres QoS : on alterne avec / sans.
        val qos = if (attempts % 2 == 1) null else BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800, 9, 0, 11250, BluetoothHidDeviceAppQosSettings.MAX,
        )
        val ok = try {
            h.registerApp(sdp, null, qos, appCtx.mainExecutor, callback)
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            false
        }
        if (!ok) {
            retryRegister("refusée par le système")
            return
        }
        main.postDelayed(regTimeout, 4000)
        notifyChanged()
    }

    private fun retryRegister(reason: String) {
        lastError = "Activation $reason (essai $attempts/$MAX_ATTEMPTS)"
        notifyChanged()
        if (attempts >= MAX_ATTEMPTS) return
        // Libère un éventuel enregistrement fantôme (autre app ou ancienne instance).
        try { hid?.unregisterApp() } catch (_: Exception) { }
        main.postDelayed({ register() }, 1000)
    }

    /** Relance l'activation depuis zéro. */
    fun retry() {
        attempts = 0
        lastError = null
        if (hid == null) {
            proxyRequested = false
            init(appCtx)
        } else {
            try { hid?.unregisterApp() } catch (_: Exception) { }
            main.postDelayed({ register() }, 500)
        }
        notifyChanged()
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
            registered = isRegistered
            if (isRegistered) {
                everRegistered = true
                lastError = null
                main.removeCallbacks(regTimeout)
                val target = pending ?: pluggedDevice ?: lastDevice()
                if (target != null && device == null) {
                    pending = target
                    hid?.connect(target)
                }
            } else {
                device = null
                state = BluetoothProfile.STATE_DISCONNECTED
            }
            notifyChanged()
        }

        override fun onConnectionStateChanged(d: BluetoothDevice, newState: Int) {
            state = newState
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    device = d
                    target = d
                    pending = null
                    appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                        .edit().putString(KEY_LAST, d.address).apply()
                }
                BluetoothProfile.STATE_CONNECTING -> pending = d
                BluetoothProfile.STATE_DISCONNECTED -> if (device == null || device == d) { device = null; target = null }
            }
            notifyChanged()
        }

        override fun onGetReport(d: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            hid?.replyReport(d, type, id, ByteArray(if (id.toInt() == ID_CC) 2 else 8))
        }
    }

    private fun lastDevice(): BluetoothDevice? {
        val addr = appCtx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST, null) ?: return null
        return bondedDevices().firstOrNull { it.address == addr }
    }

    fun bondedDevices(): List<BluetoothDevice> =
        adapter?.bondedDevices?.sortedBy { it.name ?: it.address } ?: emptyList()

    fun connect(d: BluetoothDevice) {
        pending = d
        val h = hid
        if (h != null && registered) {
            device?.let { if (it != d) h.disconnect(it) }
            h.connect(d)
        } // sinon : la connexion partira dès que l'enregistrement HID est confirmé
        notifyChanged()
    }

    /** Se reconnecte à la dernière TV utilisée. */
    fun reconnect() {
        if (!registered) { retry(); return }
        (device ?: lastDevice())?.let { connect(it) }
    }

    fun disconnect() {
        pending = null
        device?.let { hid?.disconnect(it) }
    }

    // ------------------------------------------------------------ Envoi des touches
    // Une seule file d'envoi pour garder l'ordre appui / relâchement.
    private val worker = Executors.newSingleThreadExecutor()
    private const val GAP_MS = 12L

    @Volatile private var target: BluetoothDevice? = null

    private fun kb(mods: Int, code: Int) {
        val d = target ?: return
        hid?.sendReport(d, ID_KB, byteArrayOf(mods.toByte(), 0, code.toByte(), 0, 0, 0, 0, 0))
    }

    private fun cc(usage: Int) {
        val d = target ?: return
        hid?.sendReport(d, ID_CC, byteArrayOf((usage and 0xFF).toByte(), ((usage shr 8) and 0xFF).toByte()))
    }

    /** Appui maintenu (la TV gère la répétition), relâché par keyUp(). */
    fun keyDown(code: Int, mods: Int = 0) = worker.execute { kb(mods, code) }
    fun keyUp() = worker.execute { kb(0, 0) }
    fun consumerDown(usage: Int) = worker.execute { cc(usage) }
    fun consumerUp() = worker.execute { cc(0) }

    fun consumerTap(usage: Int) = worker.execute {
        cc(usage); Thread.sleep(GAP_MS * 3)
        cc(0); Thread.sleep(GAP_MS)
    }

    fun tap(code: Int, mods: Int = 0, times: Int = 1) = worker.execute {
        repeat(times) {
            kb(mods, code); Thread.sleep(GAP_MS)
            kb(0, 0); Thread.sleep(GAP_MS)
        }
    }

    /** Tape un texte, caractère par caractère. */
    fun type(text: String, layout: KeyLayout) {
        val strokes = KeyMap.strokes(text, layout)
        worker.execute {
            for (s in strokes) {
                kb(s.mods, s.code); Thread.sleep(GAP_MS)
                kb(0, 0); Thread.sleep(GAP_MS)
            }
        }
    }

    fun name(d: BluetoothDevice): String = d.name ?: d.address

    fun statusText(): String {
        device?.let { return "✅ Connecté à ${name(it)}" }
        return when {
            !supported -> "❌ Ce téléphone ne prend pas en charge le mode clavier Bluetooth (profil HID Device)."
            !isBluetoothOn() -> "Bluetooth désactivé."
            hid == null -> "⏳ Initialisation du Bluetooth…"
            gaveUp -> "❌ Le téléphone refuse le mode clavier. ${lastError ?: ""}"
            !registered && lastError != null -> "⏳ Activation du mode clavier… ($lastError)"
            !registered -> "⏳ Activation du mode clavier…"
            state == BluetoothProfile.STATE_CONNECTING ->
                "🔄 Connexion à ${pending?.let { name(it) } ?: "la TV"}…"
            else -> "Prêt. Choisis ta TV dans la liste."
        }
    }
}
