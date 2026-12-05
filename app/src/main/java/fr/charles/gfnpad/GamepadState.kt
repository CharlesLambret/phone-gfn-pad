package fr.charles.gfnpad

/**
 * Numéros de bits des boutons dans le rapport HID.
 * Le noyau Linux d'Android TV mappe "Button N" d'un Game Pad sur BTN_GAMEPAD + (N-1) :
 * bit0=A, 1=B, 2=C, 3=X, 4=Y, 5=Z, 6=L1, 7=R1, 8=L2, 9=R2, 10=SELECT, 11=START,
 * 12=MODE, 13=THUMBL, 14=THUMBR. C et Z ne sont pas utilisés.
 */
object Btn {
    const val A = 0
    const val B = 1
    const val X = 3
    const val Y = 4
    const val LB = 6
    const val RB = 7
    const val LT = 8
    const val RT = 9
    const val VIEW = 10
    const val MENU = 11
    const val HOME = 12
    const val L3 = 13
    const val R3 = 14
}

/** État instantané de la manette. Sticks entre -1 et 1 (Y positif = bas). */
data class GamepadState(
    val buttons: Int = 0,
    val hat: Int = HAT_CENTER,
    val lx: Float = 0f,
    val ly: Float = 0f,
    val rx: Float = 0f,
    val ry: Float = 0f,
) {
    /** Rapport HID (sans l'ID de rapport) : 9 octets, cf. HidGamepad.DESCRIPTOR. */
    fun toReport(): ByteArray {
        val lt = if ((buttons and (1 shl Btn.LT)) != 0) 0xFF else 0
        val rt = if ((buttons and (1 shl Btn.RT)) != 0) 0xFF else 0
        return byteArrayOf(
            (buttons and 0xFF).toByte(),
            ((buttons shr 8) and 0xFF).toByte(),
            (hat and 0x0F).toByte(),
            axis(lx), axis(ly), axis(rx), axis(ry),
            lt.toByte(), rt.toByte(),
        )
    }

    private fun axis(v: Float): Byte = (v.coerceIn(-1f, 1f) * 127f).toInt().toByte()

    companion object {
        /** Valeur hors plage 0..7 => "null state" = croix directionnelle relâchée. */
        const val HAT_CENTER = 8
    }
}
