package fr.charles.gfnpad

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

@SuppressLint("MissingPermission", "SetTextI18n")
class MainActivity : Activity() {

    // Couleurs
    private val bg = Color.rgb(18, 20, 23)
    private val cardBg = Color.rgb(30, 34, 38)
    private val rowBg = Color.rgb(42, 47, 52)
    private val green = Color.rgb(118, 185, 0)
    private val grey = Color.rgb(160, 167, 174)

    private val dp by lazy { resources.displayMetrics.density }
    private fun px(v: Int) = (v * dp).toInt()

    private lateinit var statusTitle: TextView
    private lateinit var statusSub: TextView
    private lateinit var openPad: TextView
    private lateinit var openRemote: TextView
    private lateinit var retryBtn: TextView
    private lateinit var scanBtn: TextView
    private lateinit var scanProgress: ProgressBar
    private lateinit var scanHint: TextView
    private lateinit var foundList: LinearLayout
    private lateinit var pairedList: LinearLayout
    private lateinit var showAllBtn: TextView

    private var showAll = false
    private var scanning = false
    private var scannedOnce = false
    private var bondingAddr: String? = null
    private val found = LinkedHashMap<String, Pair<BluetoothDevice, BluetoothClass?>>()
    private val listener: () -> Unit = { refresh() }

    // ---------------------------------------------------------------- UI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18), px(28), px(18), px(28))
        }

        root.addView(text("TV Pad", 30f, Color.WHITE, bold = true))
        root.addView(text("Manette, télécommande et clavier pour ta TV.", 15f, grey).apply {
            setPadding(0, px(2), 0, px(18))
        })

        // --- Statut + bouton principal
        val status = card()
        statusTitle = text("", 20f, Color.WHITE, bold = true)
        statusSub = text("", 14f, grey).apply { setPadding(0, px(4), 0, px(14)) }
        openPad = bigButton("🎮  Manette (GeForce NOW)") {
            startActivity(Intent(this, GamepadActivity::class.java))
        }
        status.addView(statusTitle)
        status.addView(statusSub)
        status.addView(openPad)
        openRemote = bigButton("📺  Télécommande & clavier") {
            startActivity(Intent(this, RemoteActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(10) }
        }
        status.addView(openRemote)
        retryBtn = text("↻  Réessayer l'activation du mode manette", 14f, green, bold = true).apply {
            setPadding(0, px(14), 0, 0)
            setOnClickListener { HidGamepad.retry() }
        }
        status.addView(retryBtn)
        root.addView(status)

        // --- Ajouter une TV
        val add = card()
        add.addView(text("Ajouter ma TV", 18f, Color.WHITE, bold = true))
        add.addView(step("1", "Sur la TV : Paramètres → Télécommandes et accessoires → Associer un accessoire. Laisse cet écran ouvert."))
        add.addView(step("2", "Ici : touche « Rechercher ma TV », puis touche son nom."))
        add.addView(step("3", "Accepte le code d'appairage sur le téléphone et sur la TV."))
        val scanRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(12), 0, 0)
        }
        scanBtn = bigButton("🔍  Rechercher ma TV") { toggleScan() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        }
        scanProgress = ProgressBar(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(px(32), px(32)).apply { marginStart = px(12) }
        }
        scanRow.addView(scanBtn)
        scanRow.addView(scanProgress)
        add.addView(scanRow)
        scanHint = text("", 13f, grey).apply { setPadding(0, px(10), 0, 0) }
        add.addView(scanHint)
        foundList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        add.addView(foundList)
        root.addView(add)

        // --- TV déjà appairées
        val paired = card()
        paired.addView(text("Mes TV", 18f, Color.WHITE, bold = true))
        paired.addView(text("Touche une TV pour t'y connecter.", 13f, grey).apply { setPadding(0, px(2), 0, px(6)) })
        pairedList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        paired.addView(pairedList)
        showAllBtn = text("", 14f, green, bold = true).apply {
            setPadding(0, px(12), 0, px(4))
            setOnClickListener { showAll = !showAll; refresh() }
        }
        paired.addView(showAllBtn)
        paired.addView(text("Se déconnecter", 14f, grey, bold = true).apply {
            setPadding(0, px(10), 0, 0)
            setOnClickListener { HidGamepad.disconnect() }
        })
        root.addView(paired)

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        })

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else registerReceiver(receiver, filter)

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

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(receiver)
        if (hasPermissions()) HidGamepad.btAdapter?.cancelDiscovery()
    }

    private fun refresh() {
        if (!::statusTitle.isInitialized) return

        // Statut
        val connected = HidGamepad.device
        val connecting = HidGamepad.connecting
        when {
            !hasPermissions() -> setStatus("Autorisation nécessaire", "Accepte la permission « Appareils à proximité » pour continuer.", false)
            !HidGamepad.supported -> setStatus("Téléphone incompatible", "Ce téléphone ne permet pas de se faire passer pour une manette Bluetooth.", false)
            !HidGamepad.isBluetoothOn() -> setStatus("Bluetooth désactivé", "Active le Bluetooth du téléphone.", false)
            HidGamepad.gaveUp -> setStatus("❌  Mode manette refusé", "Ton téléphone (${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}) refuse de se faire passer pour une manette. ${HidGamepad.lastError ?: ""}", false)
            !HidGamepad.registered -> setStatus("⏳  Activation du mode manette…", HidGamepad.lastError ?: "Quelques secondes…", false)
            connected != null -> setStatus("✅  Connecté", "${HidGamepad.name(connected)} — choisis un mode ci-dessus.", true)
            connecting != null -> setStatus("Connexion…", "Connexion à ${HidGamepad.name(connecting)}.", false)
            else -> setStatus("Pas connecté", "Ajoute ta TV ci-dessous (une seule fois), ou touche-la dans « Mes TV ».", false)
        }

        retryBtn.visibility = if (hasPermissions() && !HidGamepad.registered && HidGamepad.lastError != null) View.VISIBLE else View.GONE

        // Recherche
        scanBtn.text = if (scanning) "⏹  Arrêter la recherche" else "🔍  Rechercher ma TV"
        scanProgress.visibility = if (scanning) View.VISIBLE else View.GONE
        foundList.removeAllViews()
        val bondedAddrs = bonded().map { it.address }.toSet()
        val candidates = found.values.filter { it.first.address !in bondedAddrs || it.first.address == bondingAddr }
        val tvs = candidates.filter { isTv(it.first, it.second) }
        val others = candidates.filter { !isTv(it.first, it.second) && it.first.name != null }
        for ((d, cls) in tvs + (if (showAll) others else emptyList())) {
            val sub = if (d.address == bondingAddr) "Appairage… accepte le code sur la TV et ici"
            else "Touche pour appairer"
            foundList.addView(deviceRow(d, cls, sub, highlight = isTv(d, cls)) { pair(d) })
        }
        scanHint.text = when {
            scanning && tvs.isEmpty() -> "Recherche en cours… (vérifie que la TV est sur l'écran « Associer un accessoire »)"
            scannedOnce && !scanning && tvs.isEmpty() ->
                "Aucune TV trouvée. Vérifie l'étape 1 puis relance." +
                    if (others.isNotEmpty() && !showAll) " Ou affiche tous les appareils plus bas." else ""
            else -> ""
        }
        scanHint.visibility = if (scanHint.text.isEmpty()) View.GONE else View.VISIBLE

        // Appairées
        pairedList.removeAllViews()
        val pairedDevices = bonded().filter { showAll || isTv(it, it.bluetoothClass) }
        if (pairedDevices.isEmpty()) {
            pairedList.addView(text("Aucune TV appairée pour l'instant.", 14f, grey).apply { setPadding(0, px(8), 0, 0) })
        }
        for (d in pairedDevices) {
            val sub = when {
                d == connected -> "Connectée ✓"
                d == connecting -> "Connexion…"
                else -> "Touche pour connecter"
            }
            pairedList.addView(deviceRow(d, d.bluetoothClass, sub, highlight = d == connected) { HidGamepad.connect(d) })
        }
        showAllBtn.text = if (showAll) "Masquer les autres appareils" else "Ma TV n'est pas là ? Afficher tous les appareils"
    }

    private fun setStatus(title: String, sub: String, ok: Boolean) {
        statusTitle.text = title
        statusTitle.setTextColor(if (ok) green else Color.WHITE)
        statusSub.text = sub
        openPad.alpha = if (ok) 1f else 0.55f
        openRemote.alpha = openPad.alpha
    }

    // ---------------------------------------------------------------- Bluetooth

    private fun bonded(): List<BluetoothDevice> = if (hasPermissions()) HidGamepad.bondedDevices() else emptyList()

    private fun isTv(d: BluetoothDevice, cls: BluetoothClass?): Boolean {
        val n = (d.name ?: "").lowercase()
        if (listOf("tv", "télé", "tele", "tcl", "android", "google", "chromecast", "bravia", "shield").any { n.contains(it) }) return true
        val c = cls ?: return false
        return c.deviceClass in setOf(
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR,
            BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
        )
    }

    private fun typeLabel(d: BluetoothDevice, cls: BluetoothClass?): String = when {
        isTv(d, cls) -> "📺"
        cls?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO -> "🔊"
        cls?.majorDeviceClass == BluetoothClass.Device.Major.WEARABLE -> "⌚"
        cls?.majorDeviceClass == BluetoothClass.Device.Major.PHONE -> "📱"
        cls?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER -> "💻"
        else -> "🔹"
    }

    private fun toggleScan() {
        if (!hasPermissions()) { ensurePermissions(); return }
        val a = HidGamepad.btAdapter ?: return
        if (scanning) {
            a.cancelDiscovery()
            return
        }
        found.clear()
        scannedOnce = true
        if (!a.startDiscovery()) {
            Toast.makeText(this, "Impossible de lancer la recherche Bluetooth.", Toast.LENGTH_SHORT).show()
        }
        refresh()
    }

    private fun pair(d: BluetoothDevice) {
        HidGamepad.btAdapter?.cancelDiscovery()
        if (d.bondState == BluetoothDevice.BOND_BONDED) {
            HidGamepad.connect(d)
        } else {
            bondingAddr = d.address
            if (!d.createBond()) {
                bondingAddr = null
                Toast.makeText(this, "L'appairage n'a pas pu démarrer, réessaie.", Toast.LENGTH_SHORT).show()
            }
        }
        refresh()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> scanning = true
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                BluetoothAdapter.ACTION_STATE_CHANGED -> if (HidGamepad.isBluetoothOn() && hasPermissions()) HidGamepad.init(this@MainActivity)
                BluetoothDevice.ACTION_FOUND -> {
                    val d = deviceExtra(intent) ?: return
                    @Suppress("DEPRECATION")
                    val cls: BluetoothClass? = if (Build.VERSION.SDK_INT >= 33)
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    else intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS)
                    found[d.address] = d to cls
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val d = deviceExtra(intent) ?: return
                    val st = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    if (d.address == bondingAddr) {
                        if (st == BluetoothDevice.BOND_BONDED) {
                            bondingAddr = null
                            found.remove(d.address)
                            HidGamepad.connect(d)
                        } else if (st == BluetoothDevice.BOND_NONE) {
                            bondingAddr = null
                            Toast.makeText(ctx, "Appairage annulé ou refusé.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            refresh()
        }
    }

    private fun deviceExtra(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

    // ---------------------------------------------------------------- Permissions

    private val perms: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 31) arrayOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_ADVERTISE,
        ) else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun hasPermissions(): Boolean = perms.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun ensurePermissions() {
        if (hasPermissions()) start() else requestPermissions(perms, REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS && hasPermissions()) start()
        refresh()
    }

    @Suppress("DEPRECATION")
    private fun start() {
        HidGamepad.init(this)
        if (!HidGamepad.isBluetoothOn()) {
            startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_BT)
        }
        refresh()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        refresh()
    }

    // ---------------------------------------------------------------- Widgets

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
    }

    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(cardBg, 18)
        setPadding(px(16), px(16), px(16), px(16))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = px(14) }
    }

    private fun step(n: String, t: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, px(10), 0, 0)
        addView(text(n, 13f, Color.BLACK, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(green, 11)
            layoutParams = LinearLayout.LayoutParams(px(22), px(22)).apply { marginEnd = px(10) }
        })
        addView(text(t, 14f, Color.WHITE).apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        })
    }

    private fun bigButton(label: String, onClick: () -> Unit) = text(label, 17f, Color.BLACK, bold = true).apply {
        gravity = Gravity.CENTER
        background = rounded(green, 14)
        setPadding(px(12), px(14), px(12), px(14))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun deviceRow(d: BluetoothDevice, cls: BluetoothClass?, sub: String, highlight: Boolean, onClick: () -> Unit) =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(rowBg, 12).apply { if (highlight) setStroke(px(2), green) }
            setPadding(px(14), px(12), px(14), px(12))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(8) }
            isClickable = true
            setOnClickListener { onClick() }
            addView(text(typeLabel(d, cls), 22f, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = px(12) }
            })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
                addView(text(d.name ?: d.address, 16f, Color.WHITE, bold = true))
                addView(text(sub, 13f, if (highlight) green else grey))
            })
        }

    companion object {
        private const val REQ_PERMS = 1
        private const val REQ_BT = 2
    }
}
