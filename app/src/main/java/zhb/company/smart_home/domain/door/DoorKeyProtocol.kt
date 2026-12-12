package zhb.company.smart_home.domain.door

/**
 * The phone as a front door key: how the app answers Node 3's NFC reader (PN532) through host card
 * emulation. Same protocol as smart-home-mcu `nodes/node3_front_door/lib/door_core/src/phone_key.h`:
 *
 * - SELECT AID F05A4842445231 → `01 | id(8) | 9000`
 * - AUTH `80 A1 00 00 10 | nonce(16) | 20` → `HMAC-SHA256(key, "ZHBDOOR1" | id | nonce) | 9000`
 * - PAIR `80 A2 00 00 00` → `id(8) | key(32) | name(UTF-8, ≤ 24 bytes) | 9000` while pairing was started
 *   in the app, `6985` otherwise.
 *
 * Pure Kotlin: the keys come from [Keys] (Android Keystore in the app, a fake in the tests).
 */
object DoorKeyProtocol {
    const val AID_HEX = "F05A4842445231"
    val AID = byteArrayOf(0xF0.toByte(), 0x5A, 0x48, 0x42, 0x44, 0x52, 0x31)
    const val VERSION: Byte = 1
    const val ID_LEN = 8
    const val KEY_LEN = 32
    const val NONCE_LEN = 16
    const val NAME_MAX_BYTES = 24

    const val SW_OK = 0x9000
    const val SW_NOT_ALLOWED = 0x6985
    const val SW_NOT_FOUND = 0x6A82
    const val SW_WRONG_LENGTH = 0x6700
    const val SW_INS_NOT_SUPPORTED = 0x6D00

    private val AUTH_LABEL = "ZHBDOOR1".toByteArray(Charsets.US_ASCII)

    /** What pairing hands to the node; [key] is the secret, used once and then wiped. */
    class PairingOffer(val id: ByteArray, val key: ByteArray, val name: String)

    interface Keys {
        /** This phone's id, null before pairing was ever started. */
        fun phoneId(): ByteArray?

        /** HMAC-SHA256 of [message] with the paired key, null if this phone has no key. */
        fun mac(message: ByteArray): ByteArray?

        /** The offer if pairing was started in the app and is still open; taking it makes the key final. */
        fun takePairing(): PairingOffer?
    }

    /** The message the node expects to be signed for [nonce]. */
    fun authMessage(id: ByteArray, nonce: ByteArray): ByteArray = AUTH_LABEL + id + nonce

    /** Answer to one command APDU from the reader. */
    fun respond(apdu: ByteArray, keys: Keys): ByteArray {
        if (apdu.size < 4) return sw(SW_WRONG_LENGTH)
        val cla = apdu[0].toInt() and 0xFF
        val ins = apdu[1].toInt() and 0xFF
        return when {
            cla == 0x00 && ins == 0xA4 -> select(apdu, keys)
            cla == 0x80 && ins == 0xA1 -> auth(apdu, keys)
            cla == 0x80 && ins == 0xA2 -> pair(keys)
            else -> sw(SW_INS_NOT_SUPPORTED)
        }
    }

    private fun select(apdu: ByteArray, keys: Keys): ByteArray {
        if (apdu.size < 5 + AID.size || apdu[2] != 0x04.toByte() || (apdu[4].toInt() and 0xFF) != AID.size) {
            return sw(SW_NOT_FOUND)
        }
        if (!apdu.copyOfRange(5, 5 + AID.size).contentEquals(AID)) return sw(SW_NOT_FOUND)
        val id = keys.phoneId() ?: return sw(SW_NOT_FOUND)
        return byteArrayOf(VERSION) + id + sw(SW_OK)
    }

    private fun auth(apdu: ByteArray, keys: Keys): ByteArray {
        if (apdu.size < 5 + NONCE_LEN || (apdu[4].toInt() and 0xFF) != NONCE_LEN) return sw(SW_WRONG_LENGTH)
        val id = keys.phoneId() ?: return sw(SW_NOT_ALLOWED)
        val nonce = apdu.copyOfRange(5, 5 + NONCE_LEN)
        val mac = keys.mac(authMessage(id, nonce)) ?: return sw(SW_NOT_ALLOWED)
        return mac + sw(SW_OK)
    }

    private fun pair(keys: Keys): ByteArray {
        val offer = keys.takePairing() ?: return sw(SW_NOT_ALLOWED)
        return try {
            offer.id + offer.key + nameBytes(offer.name) + sw(SW_OK)
        } finally {
            offer.key.fill(0)
        }
    }

    /** [name] as UTF-8, cut to at most [NAME_MAX_BYTES] bytes without splitting a character. */
    fun nameBytes(name: String): ByteArray {
        var out = ByteArray(0)
        for (ch in name.codePoints().toArray()) {
            val b = String(Character.toChars(ch)).toByteArray(Charsets.UTF_8)
            if (ch < 0x20 || out.size + b.size > NAME_MAX_BYTES) break
            out += b
        }
        return out
    }

    private fun sw(code: Int) = byteArrayOf((code shr 8).toByte(), code.toByte())
}
