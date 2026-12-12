package zhb.company.smart_home.data.door

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import zhb.company.smart_home.domain.door.DoorKeyProtocol
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * This phone's front door key (Node 3, NFC). The phone id is stored in plain preferences (it is not
 * secret); the key lives in the Android Keystore, where it cannot be read back out. Pairing creates a
 * new key, holds it in memory for [PAIRING_WINDOW_MS], and hands it to the node over NFC once
 * ([DoorKeyProtocol.Keys.takePairing]); from then on only the Keystore has it.
 *
 * The pairing offer and the paired flag are process wide, so the NFC service ([DoorKeyApduService])
 * and the settings screen see the same state.
 */
class DoorPhoneKey(context: Context) : DoorKeyProtocol.Keys {

    sealed interface Pairing {
        data object Idle : Pairing
        /** Waiting for the phone to be held to the reader. */
        data class Waiting(val untilMs: Long) : Pairing
        /** The key was handed to the node. */
        data object Done : Pairing
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        paired.value = prefs.getBoolean(KEY_PAIRED, false) && hasKey()
    }

    /** This phone has a key (paired at least once and not removed). */
    val isPaired: StateFlow<Boolean> get() = paired.asStateFlow()
    val pairing: StateFlow<Pairing> get() = pairingState.asStateFlow()

    override fun phoneId(): ByteArray? = prefs.getString(KEY_ID, null)?.let(::fromHex)

    fun phoneIdHex(): String? = prefs.getString(KEY_ID, null)

    /** The name this phone was paired with (shown in the door's access log), null if never paired. */
    fun pairedName(): String? = prefs.getString(KEY_NAME, null)

    /** Starts pairing: a new key waits in memory until the phone is held to the reader. */
    fun startPairing(name: String, nowMs: Long = System.currentTimeMillis()) {
        val id = phoneId() ?: ByteArray(DoorKeyProtocol.ID_LEN).also {
            random.nextBytes(it)
            prefs.edit().putString(KEY_ID, toHex(it)).apply()
        }
        val key = ByteArray(DoorKeyProtocol.KEY_LEN).also(random::nextBytes)
        synchronized(lock) {
            offer?.key?.fill(0)
            offer = DoorKeyProtocol.PairingOffer(id, key, name.trim())
            offerUntilMs = nowMs + PAIRING_WINDOW_MS
        }
        pairingState.value = Pairing.Waiting(offerUntilMs)
    }

    fun cancelPairing() {
        synchronized(lock) {
            offer?.key?.fill(0)
            offer = null
        }
        pairingState.value = Pairing.Idle
    }

    override fun takePairing(): DoorKeyProtocol.PairingOffer? {
        val o = synchronized(lock) {
            val current = offer ?: return null
            offer = null
            if (System.currentTimeMillis() > offerUntilMs) {
                current.key.fill(0)
                pairingState.value = Pairing.Idle
                return null
            }
            current
        }
        // Store the key first: if that fails, the node never gets a key the phone does not have.
        return try {
            keyStore().setEntry(
                ALIAS,
                KeyStore.SecretKeyEntry(SecretKeySpec(o.key, KeyProperties.KEY_ALGORITHM_HMAC_SHA256)),
                KeyProtection.Builder(KeyProperties.PURPOSE_SIGN).build(),
            )
            prefs.edit().putBoolean(KEY_PAIRED, true).putString(KEY_NAME, o.name).apply()
            paired.value = true
            pairingState.value = Pairing.Done
            // A copy for the answer: the protocol wipes it after use.
            DoorKeyProtocol.PairingOffer(o.id, o.key.copyOf(), o.name)
        } catch (e: Exception) {
            pairingState.value = Pairing.Idle
            null
        } finally {
            o.key.fill(0)
        }
    }

    override fun mac(message: ByteArray): ByteArray? = runCatching {
        val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: return null
        Mac.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256).run {
            init(key)
            doFinal(message)
        }
    }.getOrNull()

    /** Forgets the key on this phone (the node is told separately). */
    fun forget() {
        runCatching { keyStore().deleteEntry(ALIAS) }
        prefs.edit().putBoolean(KEY_PAIRED, false).remove(KEY_NAME).apply()
        paired.value = false
        cancelPairing()
    }

    private fun hasKey(): Boolean = runCatching { keyStore().containsAlias(ALIAS) }.getOrDefault(false)

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    companion object {
        const val PAIRING_WINDOW_MS = 120_000L
        private const val PREFS = "door_phone_key"
        private const val KEY_ID = "phone_id"
        private const val KEY_PAIRED = "paired"
        private const val KEY_NAME = "name"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "zhb_front_door_key"

        private val random = SecureRandom()
        private val lock = Any()
        private var offer: DoorKeyProtocol.PairingOffer? = null
        private var offerUntilMs = 0L
        private val paired = MutableStateFlow(false)
        private val pairingState = MutableStateFlow<Pairing>(Pairing.Idle)

        fun toHex(b: ByteArray): String = b.joinToString("") { "%02X".format(it) }
        fun fromHex(s: String): ByteArray? =
            if (s.length % 2 != 0) null
            else runCatching { ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() } }.getOrNull()
    }
}
