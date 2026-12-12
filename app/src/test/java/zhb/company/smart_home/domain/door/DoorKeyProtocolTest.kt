package zhb.company.smart_home.domain.door

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The phone side of the front door key protocol (smart-home-mcu node3 lib/door_core/src/phone_key.h). */
class DoorKeyProtocolTest {

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private fun hexOf(b: ByteArray) = b.joinToString("") { "%02X".format(it) }

    /** Plain JVM keys: the same HMAC the Android Keystore computes. */
    private class FakeKeys(
        var id: ByteArray? = ByteArray(8) { 1 },
        var key: ByteArray? = ByteArray(32) { (it + 1).toByte() },
        var offer: DoorKeyProtocol.PairingOffer? = null,
    ) : DoorKeyProtocol.Keys {
        override fun phoneId() = id
        override fun mac(message: ByteArray) = key?.let { k ->
            Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(message) }
        }
        override fun takePairing() = offer.also { offer = null }
    }

    private val select = hex("00A4040007F05A484244523100")

    @Test
    fun `select answers version and id`() {
        val r = DoorKeyProtocol.respond(select, FakeKeys())
        assertEquals("01" + "01".repeat(8) + "9000", hexOf(r))
        assertEquals("6A82", hexOf(DoorKeyProtocol.respond(select, FakeKeys(id = null))))
        assertEquals("6A82", hexOf(DoorKeyProtocol.respond(hex("00A4040007A000000003101000"), FakeKeys())))
    }

    @Test
    fun `auth answers the same MAC as the firmware test vector`() {
        val auth = hex("80A1000010" + "00".repeat(16) + "20")
        val r = DoorKeyProtocol.respond(auth, FakeKeys())
        assertEquals("ECBDA50F964C10D0B9C71963AC9C8F308BFABD70EC9FA45B5F20A0EB08B27AF6" + "9000", hexOf(r))
        assertEquals("6985", hexOf(DoorKeyProtocol.respond(auth, FakeKeys(key = null))))
        assertEquals("6700", hexOf(DoorKeyProtocol.respond(hex("80A1000004AABBCCDD20"), FakeKeys())))
    }

    @Test
    fun `pair only while pairing was started, then the key is wiped`() {
        val pair = hex("80A2000000")
        assertEquals("6985", hexOf(DoorKeyProtocol.respond(pair, FakeKeys())))
        val key = ByteArray(32) { 7 }
        val keys = FakeKeys(offer = DoorKeyProtocol.PairingOffer(ByteArray(8) { 2 }, key, "Pixel 7"))
        val r = DoorKeyProtocol.respond(pair, keys)
        assertEquals("02".repeat(8) + "07".repeat(32) + hexOf("Pixel 7".toByteArray()) + "9000", hexOf(r))
        assertArrayEquals(ByteArray(32), key)                            // wiped after use
        assertEquals("6985", hexOf(DoorKeyProtocol.respond(pair, keys)))  // only once
    }

    @Test
    fun `names are cut to 24 bytes without splitting a character`() {
        assertEquals(24, DoorKeyProtocol.nameBytes("a".repeat(30)).size)
        val serbian = DoorKeyProtocol.nameBytes("Božanićevi telefon Ščž")   // 2-byte letters
        assertEquals(true, serbian.size <= 24)
        assertEquals(String(serbian, Charsets.UTF_8), String(serbian, Charsets.UTF_8).trimEnd('�'))
    }

    @Test
    fun `unknown commands`() {
        assertEquals("6D00", hexOf(DoorKeyProtocol.respond(hex("80FF0000"), FakeKeys())))
        assertEquals("6700", hexOf(DoorKeyProtocol.respond(hex("00"), FakeKeys())))
    }
}
