package fr.charles.tvremote

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class RemoteActivity : Activity() {

    private val bg = Color.rgb(18, 20, 23)
    private val cardBg = Color.rgb(30, 34, 38)
    private val keyBg = Color.rgb(48, 54, 60)
    private val green = Color.rgb(118, 185, 0)
    private val grey = Color.rgb(160, 167, 174)

    private val dp by lazy { resources.displayMetrics.density }
    private fun px(v: Int) = (v * dp).toInt()

    private lateinit var status: TextView
    private lateinit var tabRemote: TextView
    private lateinit var tabKeyboard: TextView
    private lateinit var remotePane: View
    private lateinit var keyboardPane: View
    private lateinit var direct: EditText
    private lateinit var layoutUs: TextView
    private lateinit var layoutFr: TextView

    private var kbLayout = KeyLayout.US
    private var suppress = false
    private var lastWarn = 0L
    private val listener: () -> Unit = { updateStatus() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        kbLayout = runCatching {
            KeyLayout.valueOf(prefs().getString("layout", "US") ?: "US")
        }.getOrDefault(KeyLayout.US)
        RemoteHid.init(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        // Barre du haut : retour + statut
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(8), px(14), px(14), px(8))
        }
        top.addView(text("←", 26f, Color.WHITE, bold = true).apply {
            setPadding(px(10), 0, px(14), 0)
            setOnClickListener { finish() }
        })
        status = text("", 15f, Color.WHITE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            setOnClickListener { onStatusClick() }
        }
        top.addView(status)
        root.addView(top)

        // Onglets
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(14), px(4), px(14), px(10))
        }
        tabRemote = tab("📺  Télécommande") { select(remote = true) }
        tabKeyboard = tab("⌨️  Clavier") { select(remote = false) }
        tabs.addView(tabRemote)
        tabs.addView(tabKeyboard)
        root.addView(tabs)

        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        }
        remotePane = ScrollView(this).apply { addView(buildRemote()) }
        keyboardPane = ScrollView(this).apply { addView(buildKeyboard()) }
        content.addView(remotePane)
        content.addView(keyboardPane)
        root.addView(content)

        setContentView(root)
        select(remote = true)
    }

    override fun onResume() {
        super.onResume()
        RemoteHid.addListener(listener)
        updateStatus()
    }

    override fun onPause() {
        super.onPause()
        RemoteHid.keyUp()
        RemoteHid.consumerUp()
        RemoteHid.removeListener(listener)
    }

    private fun prefs() = getSharedPreferences("tvremote_ui", Context.MODE_PRIVATE)

    private fun updateStatus() {
        val d = RemoteHid.device
        if (d != null) {
            status.text = "✅  ${RemoteHid.name(d)}"
            status.setTextColor(green)
        } else {
            status.text = "⚠️  Non connecté — touche ici pour te reconnecter"
            status.setTextColor(Color.rgb(242, 194, 48))
        }
    }

    private fun onStatusClick() {
        if (RemoteHid.device == null) {
            RemoteHid.reconnect()
            Toast.makeText(this, "Reconnexion…", Toast.LENGTH_SHORT).show()
        }
    }

    private fun connected(): Boolean {
        if (RemoteHid.device != null) return true
        val now = System.currentTimeMillis()
        if (now - lastWarn > 2000) {
            lastWarn = now
            Toast.makeText(this, "Pas connecté à la TV (touche le bandeau en haut)", Toast.LENGTH_SHORT).show()
        }
        return false
    }

    private fun select(remote: Boolean) {
        remotePane.visibility = if (remote) View.VISIBLE else View.GONE
        keyboardPane.visibility = if (remote) View.GONE else View.VISIBLE
        tabRemote.background = rounded(if (remote) green else cardBg, 12)
        tabRemote.setTextColor(if (remote) Color.BLACK else Color.WHITE)
        tabKeyboard.background = rounded(if (!remote) green else cardBg, 12)
        tabKeyboard.setTextColor(if (!remote) Color.BLACK else Color.WHITE)
        if (remote) {
            getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(remotePane.windowToken, 0)
        }
    }

    // ---------------------------------------------------------------- Télécommande

    private fun buildRemote(): View {
        val w = resources.displayMetrics.widthPixels
        val d = (w * 0.22f).toInt()       // touches de la croix
        val wide = (w * 0.27f).toInt()    // touches larges
        val h = px(58)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, px(6), 0, px(24))
        }

        col.addView(row(ccKey("⏻  Veille", KeyMap.CC_POWER, wide, px(46), 14f)))

        // Croix directionnelle
        val pad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(cardBg)
            }
            setPadding(px(8), px(8), px(8), px(8))
            layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
                topMargin = px(12); bottomMargin = px(12)
            }
        }
        pad.addView(row(space(d), kbKey("▲", KeyMap.UP, d, d, 26f), space(d)))
        pad.addView(row(
            kbKey("◀", KeyMap.LEFT, d, d, 26f),
            ccKey("OK", KeyMap.CC_SELECT, d, d, 22f, green, round = true),
            kbKey("▶", KeyMap.RIGHT, d, d, 26f),
        ))
        pad.addView(row(space(d), kbKey("▼", KeyMap.DOWN, d, d, 26f), space(d)))
        col.addView(pad)

        col.addView(row(
            ccKey("↩  Retour", KeyMap.CC_BACK, wide, h, 15f),
            ccKey("⌂  Accueil", KeyMap.CC_HOME, wide, h, 15f),
            ccKey("☰  Menu", KeyMap.CC_MENU, wide, h, 15f),
        ))
        col.addView(row(
            ccKey("🔉", KeyMap.CC_VOL_DOWN, wide, h, 22f),
            ccKey("🔇", KeyMap.CC_MUTE, wide, h, 22f),
            ccKey("🔊", KeyMap.CC_VOL_UP, wide, h, 22f),
        ))
        col.addView(row(
            ccKey("⏪", KeyMap.CC_REWIND, wide, h, 22f),
            ccKey("⏯", KeyMap.CC_PLAY_PAUSE, wide, h, 22f),
            ccKey("⏩", KeyMap.CC_FFWD, wide, h, 22f),
        ))
        return col
    }

    // ---------------------------------------------------------------- Clavier

    private fun buildKeyboard(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), px(4), px(14), px(24))
        }

        // Saisie directe
        val c1 = card()
        c1.addView(text("Saisie directe", 17f, Color.WHITE, bold = true))
        c1.addView(text("Chaque caractère tapé ici s'écrit aussitôt sur la TV. Sélectionne d'abord un champ de texte sur la TV.", 13f, grey).apply {
            setPadding(0, px(2), 0, px(8))
        })
        direct = edit("Tape ici…", multiLine = false).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ ->
                if (connected()) RemoteHid.tap(KeyMap.ENTER)
                clearDirect()
                true
            }
            addTextChangedListener(object : TextWatcher {
                private var oldLen = 0
                override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
                    oldLen = s.length
                }
                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                    if (suppress || !connected()) return
                    // La TV a le curseur en fin de texte : on efface depuis la modif, puis on retape la fin.
                    val deletes = oldLen - start
                    if (deletes > 0) RemoteHid.tap(KeyMap.BACKSPACE, times = deletes)
                    val tail = s.subSequence(start, s.length).toString()
                    if (tail.isNotEmpty()) RemoteHid.type(tail, kbLayout)
                }
                override fun afterTextChanged(s: Editable) {}
            })
        }
        c1.addView(direct)
        val small = px(52)
        c1.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, 0)
            addView(kbKey("⌫", KeyMap.BACKSPACE, 0, small, 20f, weight = 1f))
            addView(kbKey("◀", KeyMap.LEFT, 0, small, 18f, weight = 1f))
            addView(kbKey("▶", KeyMap.RIGHT, 0, small, 18f, weight = 1f))
            addView(kbKey("Tab", KeyMap.TAB, 0, small, 15f, weight = 1f))
            addView(kbKey("↵ Entrée", KeyMap.ENTER, 0, small, 15f, green, weight = 1.6f))
        })
        c1.addView(text("Vider le champ (n'efface rien sur la TV)", 13f, green, bold = true).apply {
            setPadding(0, px(10), 0, 0)
            setOnClickListener { clearDirect() }
        })
        col.addView(c1)

        // Copier-coller
        val c2 = card()
        c2.addView(text("Copier-coller", 17f, Color.WHITE, bold = true))
        c2.addView(text("Colle un texte (mot de passe, lien, recherche…) puis envoie-le d'un coup.", 13f, grey).apply {
            setPadding(0, px(2), 0, px(8))
        })
        val paste = edit("Texte à envoyer", multiLine = true)
        c2.addView(paste)
        c2.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, 0)
            addView(button("📋  Coller", keyBg, Color.WHITE, 1f) {
                val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
                val t = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this@RemoteActivity) else null
                if (t.isNullOrEmpty()) Toast.makeText(this@RemoteActivity, "Presse-papier vide", Toast.LENGTH_SHORT).show()
                else paste.setText(t)
            })
            addView(button("Envoyer à la TV", green, Color.BLACK, 1.4f) {
                val t = paste.text.toString()
                if (t.isEmpty()) return@button
                if (!connected()) return@button
                RemoteHid.type(t, kbLayout)
                Toast.makeText(this@RemoteActivity, "Envoi de ${t.length} caractères…", Toast.LENGTH_SHORT).show()
            })
            addView(button("✕", keyBg, Color.WHITE, 0.5f) { paste.setText("") })
        })
        col.addView(c2)

        // Disposition
        val c3 = card()
        c3.addView(text("Clavier de la TV", 17f, Color.WHITE, bold = true))
        c3.addView(text("Si « Tester » affiche « qwerty » ou des lettres inversées sur la TV, change de disposition.", 13f, grey).apply {
            setPadding(0, px(2), 0, px(8))
        })
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        layoutUs = button("QWERTY (US)", keyBg, Color.WHITE, 1f) { setLayout(KeyLayout.US) }
        layoutFr = button("AZERTY (FR)", keyBg, Color.WHITE, 1f) { setLayout(KeyLayout.FR) }
        r.addView(layoutUs)
        r.addView(layoutFr)
        r.addView(button("Tester", keyBg, green, 0.8f) {
            if (connected()) RemoteHid.type("azerty é@", kbLayout)
        })
        c3.addView(r)
        col.addView(c3)
        setLayout(kbLayout)

        col.addView(text(
            "Astuce : quand le téléphone est connecté comme clavier, la TV n'affiche plus son clavier à l'écran — c'est normal.",
            12f, grey,
        ).apply { setPadding(px(4), px(4), px(4), 0) })
        return col
    }

    private fun setLayout(l: KeyLayout) {
        kbLayout = l
        prefs().edit().putString("layout", l.name).apply()
        layoutUs.background = rounded(if (l == KeyLayout.US) green else keyBg, 12)
        layoutUs.setTextColor(if (l == KeyLayout.US) Color.BLACK else Color.WHITE)
        layoutFr.background = rounded(if (l == KeyLayout.FR) green else keyBg, 12)
        layoutFr.setTextColor(if (l == KeyLayout.FR) Color.BLACK else Color.WHITE)
    }

    private fun clearDirect() {
        suppress = true
        direct.setText("")
        suppress = false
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
        setPadding(px(14), px(14), px(14), px(14))
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = px(12) }
    }

    private fun edit(hint: String, multiLine: Boolean) = EditText(this).apply {
        this.hint = hint
        setHintTextColor(grey)
        setTextColor(Color.WHITE)
        textSize = 16f
        background = rounded(keyBg, 12)
        setPadding(px(12), px(12), px(12), px(12))
        if (multiLine) {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    }

    private fun tab(label: String, onClick: () -> Unit) = text(label, 15f, Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        setPadding(0, px(12), 0, px(12))
        layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { setMargins(px(4), 0, px(4), 0) }
        setOnClickListener { onClick() }
    }

    private fun button(label: String, color: Int, textColor: Int, weight: Float, onClick: () -> Unit) =
        text(label, 14f, textColor, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(color, 12)
            setPadding(px(6), px(14), px(6), px(14))
            layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, weight).apply { setMargins(px(3), 0, px(3), 0) }
            setOnClickListener { onClick() }
        }

    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        views.forEach { addView(it) }
    }

    private fun space(size: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(size, size).apply { setMargins(px(4), px(4), px(4), px(4)) }
    }

    /** Touche qui reste enfoncée tant que le doigt est posé (la TV répète d'elle-même). */
    private fun key(
        label: String, w: Int, h: Int, textSize: Float, color: Int, round: Boolean, weight: Float,
        onDown: () -> Unit, onUp: () -> Unit,
    ) = text(label, textSize, Color.WHITE, bold = true).apply {
        gravity = Gravity.CENTER
        val normal: GradientDrawable = if (round) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }
        else rounded(color, 14)
        val pressed: GradientDrawable = if (round) GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        else rounded(green, 14)
        background = normal
        if (color == green) setTextColor(Color.BLACK)
        layoutParams = (if (weight > 0f) LinearLayout.LayoutParams(0, h, weight) else LinearLayout.LayoutParams(w, h))
            .apply { setMargins(px(4), px(4), px(4), px(4)) }
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!connected()) return@setOnTouchListener true
                    background = pressed
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onDown()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    background = normal
                    onUp()
                }
            }
            true
        }
    }

    private fun kbKey(
        label: String, code: Int, w: Int, h: Int, textSize: Float,
        color: Int = keyBg, round: Boolean = false, weight: Float = 0f,
    ) = key(label, w, h, textSize, color, round, weight, { RemoteHid.keyDown(code) }, { RemoteHid.keyUp() })

    private fun ccKey(
        label: String, usage: Int, w: Int, h: Int, textSize: Float,
        color: Int = keyBg, round: Boolean = false, weight: Float = 0f,
    ) = key(label, w, h, textSize, color, round, weight, { RemoteHid.consumerDown(usage) }, { RemoteHid.consumerUp() })
}
