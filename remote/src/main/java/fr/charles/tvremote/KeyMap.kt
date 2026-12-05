package fr.charles.tvremote

import java.text.Normalizer

/** Disposition du clavier physique configurée sur la TV. */
enum class KeyLayout { US, FR }

data class Stroke(val mods: Int, val code: Int)

/** Codes HID (page Keyboard) et conversion texte -> frappes. */
object KeyMap {
    const val SHIFT = 0x02
    const val ALTGR = 0x40

    const val ENTER = 0x28
    const val ESC = 0x29
    const val BACKSPACE = 0x2A
    const val TAB = 0x2B
    const val SPACE = 0x2C
    const val RIGHT = 0x4F
    const val LEFT = 0x50
    const val DOWN = 0x51
    const val UP = 0x52

    // Consumer Control (télécommande / multimédia)
    const val CC_POWER = 0x30
    const val CC_MENU = 0x40
    const val CC_SELECT = 0x41
    const val CC_FFWD = 0xB3
    const val CC_REWIND = 0xB4
    const val CC_NEXT = 0xB5
    const val CC_PREV = 0xB6
    const val CC_PLAY_PAUSE = 0xCD
    const val CC_MUTE = 0xE2
    const val CC_VOL_UP = 0xE9
    const val CC_VOL_DOWN = 0xEA
    const val CC_SEARCH = 0x221
    const val CC_HOME = 0x223
    const val CC_BACK = 0x224

    private fun s(code: Int, mods: Int = 0) = Stroke(mods, code)

    // ---------------------------------------------------------------- QWERTY US
    private val us: Map<Char, List<Stroke>> = buildMap {
        for (i in 0 until 26) {
            put('a' + i, listOf(s(0x04 + i)))
            put('A' + i, listOf(s(0x04 + i, SHIFT)))
        }
        "1234567890".forEachIndexed { i, c -> put(c, listOf(s(0x1E + i))) }
        "!@#$%^&*()".forEachIndexed { i, c -> put(c, listOf(s(0x1E + i, SHIFT))) }
        val plain = "-=[]\\;'`,./"
        val shifted = "_+{}|:\"~<>?"
        val codes = intArrayOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38)
        for (i in codes.indices) {
            put(plain[i], listOf(s(codes[i])))
            put(shifted[i], listOf(s(codes[i], SHIFT)))
        }
        put(' ', listOf(s(SPACE)))
    }

    // ---------------------------------------------------------------- AZERTY FR
    private val fr: Map<Char, List<Stroke>> = buildMap {
        // Lettres : même position que l'US sauf a/q, z/w, m.
        val letterCode = HashMap<Char, Int>()
        for (i in 0 until 26) letterCode['a' + i] = 0x04 + i
        letterCode['a'] = 0x14; letterCode['q'] = 0x04
        letterCode['z'] = 0x1A; letterCode['w'] = 0x1D
        letterCode['m'] = 0x33
        for ((c, code) in letterCode) {
            put(c, listOf(s(code)))
            put(c.uppercaseChar(), listOf(s(code, SHIFT)))
        }
        // Rangée des chiffres
        "&é\"'(-è_çà".forEachIndexed { i, c -> put(c, listOf(s(0x1E + i))) }
        "1234567890".forEachIndexed { i, c -> put(c, listOf(s(0x1E + i, SHIFT))) }
        // AltGr
        mapOf('~' to 0x1F, '#' to 0x20, '{' to 0x21, '[' to 0x22, '|' to 0x23, '`' to 0x24,
            '\\' to 0x25, '^' to 0x26, '@' to 0x27, ']' to 0x2D, '}' to 0x2E, '€' to 0x08)
            .forEach { (c, code) -> put(c, listOf(s(code, ALTGR))) }
        // Autres touches
        mapOf(')' to 0x2D, '=' to 0x2E, '$' to 0x30, 'ù' to 0x34, '*' to 0x31, ',' to 0x10,
            ';' to 0x36, ':' to 0x37, '!' to 0x38, '²' to 0x35, '<' to 0x64, ' ' to SPACE)
            .forEach { (c, code) -> put(c, listOf(s(code))) }
        mapOf('°' to 0x2D, '+' to 0x2E, '£' to 0x30, '%' to 0x34, 'µ' to 0x31, '?' to 0x10,
            '.' to 0x36, '/' to 0x37, '§' to 0x38, '>' to 0x64)
            .forEach { (c, code) -> put(c, listOf(s(code, SHIFT))) }
        // Accents par touche morte : ^ puis lettre, ¨ (Maj+^) puis lettre
        for ((acc, base) in listOf('â' to 'a', 'ê' to 'e', 'î' to 'i', 'ô' to 'o', 'û' to 'u')) {
            val b = letterCode.getValue(base)
            put(acc, listOf(s(0x2F), s(b)))
            put(acc.uppercaseChar(), listOf(s(0x2F), s(b, SHIFT)))
        }
        for ((acc, base) in listOf('ä' to 'a', 'ë' to 'e', 'ï' to 'i', 'ö' to 'o', 'ü' to 'u', 'ÿ' to 'y')) {
            val b = letterCode.getValue(base)
            put(acc, listOf(s(0x2F, SHIFT), s(b)))
        }
    }

    private val replacements = mapOf(
        '’' to "'", '‘' to "'", '“' to "\"", '”' to "\"", '«' to "\"", '»' to "\"",
        '–' to "-", '—' to "-", '…' to "...", ' ' to " ", ' ' to " ",
        'œ' to "oe", 'Œ' to "OE", 'æ' to "ae", 'Æ' to "AE", 'ß' to "ss",
    )

    fun strokes(text: String, layout: KeyLayout): List<Stroke> {
        val map = if (layout == KeyLayout.FR) fr else us
        val out = ArrayList<Stroke>()
        for (c in text) {
            when (c) {
                '\n' -> { out += s(ENTER); continue }
                '\t' -> { out += s(TAB); continue }
                '\r' -> continue
            }
            val direct = map[c]
            if (direct != null) { out += direct; continue }
            // Sinon : remplacement typographique, puis lettre sans accent (É -> E).
            val alt = replacements[c] ?: Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
            for (a in alt) map[a]?.let { out += it }
        }
        return out
    }
}
