package zhb.company.smart_home.data.door

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import zhb.company.smart_home.domain.door.DoorKeyProtocol

/**
 * The phone as the front door key: answers Node 3's NFC reader (host card emulation). Android routes
 * the reader's SELECT of our AID here (res/xml/door_key_apdu_service.xml) only while the phone is
 * unlocked, so a lost locked phone does not open the door.
 */
class DoorKeyApduService : HostApduService() {

    private val keys by lazy { DoorPhoneKey(this) }

    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray =
        DoorKeyProtocol.respond(commandApdu, keys)

    override fun onDeactivated(reason: Int) = Unit
}
