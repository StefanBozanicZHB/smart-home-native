package zhb.company.smart_home.data.wall

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The Temu LED strip next to the wall tablet: a BJ_LED_M Bluetooth LE controller (the MohuanLED
 * app's). Protocol from github.com/8none1/bj_led: commands are written without response to
 * characteristic `ee01`; on is `69 96 02 01 01`, off is `69 96 02 01 00`, a color is `69 96 05 02 r g b max(r,g,b)`,
 * an effect is `69 96 03 03 id speed` (id 0x00 colorloop ... 0x15 RGB jump).
 *
 * The controller takes one connection at a time, so the tablet connects to the known address (no
 * scan, so no location permission), sends, and lets go after [IDLE_MS], leaving the strip free for
 * the MohuanLED app on a phone. The strip reports no state: [isOn] is only what was last sent.
 * All calls on the main thread.
 */
class LedStrip(private val context: Context, private val address: String = ADDRESS) {
    private val handler = Handler(Looper.getMainLooper())

    private val _isOn = MutableStateFlow<Boolean?>(null)
    val isOn: StateFlow<Boolean?> = _isOn.asStateFlow()

    private var gatt: BluetoothGatt? = null
    private var characteristic: BluetoothGattCharacteristic? = null
    /** The packets of the command waiting for the connection. */
    private var pending: List<ByteArray>? = null
    private var retried = false

    private val disconnect = Runnable { close("idle") }
    private val connectTimeout = Runnable {
        pending = null
        retried = false
        close("connect timeout")
    }

    /** Bluetooth was switched on for the current command already (do not loop when it will not turn on). */
    private var enabling = false

    /** False when Bluetooth cannot be used here (no adapter, no permission); else the command is on its way. */
    fun setOn(on: Boolean): Boolean {
        if (!canConnect()) return false
        _isOn.value = on
        send(listOf(if (on) TURN_ON else TURN_OFF))
        return true
    }

    /** One color, 0-255 per channel; turns the strip on first (a color alone may not). */
    fun setColor(red: Int, green: Int, blue: Int): Boolean {
        if (!canConnect()) return false
        _isOn.value = true
        // The length byte (05) counts a fourth value after r g b; the MohuanLED app sends the largest of the
        // three there. Without it the controller takes the next packet's first byte and loses step until power-cycled.
        val level = maxOf(red, green, blue)
        send(listOf(TURN_ON, byteArrayOf(0x69, 0x96.toByte(), 0x05, 0x02, red.toByte(), green.toByte(), blue.toByte(), level.toByte())))
        return true
    }

    /** The colors changing by themselves (the strip's own fade effect), turned on first. */
    fun playEffect(): Boolean {
        if (!canConnect()) return false
        _isOn.value = true
        send(listOf(TURN_ON, byteArrayOf(0x69, 0x96.toByte(), 0x03, 0x03, EFFECT_ID, EFFECT_SPEED)))
        return true
    }

    @SuppressLint("MissingPermission") // checked in canConnect()
    private fun send(packets: List<ByteArray>) {
        val ready = characteristic
        if (gatt != null && ready != null) {
            writeAll(packets)
            return
        }
        pending = packets
        if (gatt != null) return // connecting: the packet goes out once services are found
        val adapter = adapter() ?: return
        if (!adapter.isEnabled) {
            if (enabling) {
                Log.w(TAG, "Bluetooth did not turn on")
                enabling = false
                pending = null
                return
            }
            enabling = true
            // The wall tablet is a dedicated device: turn Bluetooth on and try again shortly.
            Log.i(TAG, "Bluetooth is off, enabling")
            @Suppress("DEPRECATION")
            adapter.enable()
            handler.postDelayed({ pending?.let(::send) }, ENABLE_WAIT_MS)
            return
        }
        enabling = false
        connect(adapter.getRemoteDevice(address))
    }

    @SuppressLint("MissingPermission")
    private fun connect(device: BluetoothDevice) {
        Log.i(TAG, "connecting to ${device.address}")
        handler.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    /** Writes without response are not queued by Android: one packet every [WRITE_GAP_MS]. */
    private fun writeAll(packets: List<ByteArray>) {
        packets.forEachIndexed { i, packet ->
            handler.postDelayed({ characteristic?.let { write(it, packet) } }, i * WRITE_GAP_MS)
        }
    }

    @SuppressLint("MissingPermission")
    private fun write(c: BluetoothGattCharacteristic, packet: ByteArray) {
        val g = gatt ?: return
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        @Suppress("DEPRECATION")
        c.value = packet
        @Suppress("DEPRECATION")
        val ok = g.writeCharacteristic(c)
        Log.i(TAG, "write ${packet.joinToString(" ") { "%02x".format(it) }} ok=$ok")
        handler.removeCallbacks(disconnect)
        handler.postDelayed(disconnect, IDLE_MS)
    }

    @SuppressLint("MissingPermission")
    private fun close(reason: String) {
        Log.i(TAG, "closing ($reason)")
        handler.removeCallbacks(disconnect)
        handler.removeCallbacks(connectTimeout)
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
        characteristic = null
    }

    private val callback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            handler.post { onConnectionState(g, status, newState) }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            handler.post { onServices(g, status) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun onConnectionState(g: BluetoothGatt, status: Int, newState: Int) {
        if (g != gatt) return
        if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
            g.discoverServices()
            return
        }
        Log.w(TAG, "connection state $newState status $status")
        val packet = pending
        close("disconnected")
        // Android's BLE stack often fails the first connection (status 133): one more try.
        if (packet != null && !retried) {
            retried = true
            handler.postDelayed({ send(packet) }, RETRY_WAIT_MS)
        } else {
            pending = null
            retried = false
        }
    }

    private fun onServices(g: BluetoothGatt, status: Int) {
        if (g != gatt) return
        handler.removeCallbacks(connectTimeout)
        val c = g.services.firstNotNullOfOrNull { it.getCharacteristic(WRITE_UUID) }
        if (c == null) {
            Log.w(TAG, "no write characteristic (status $status)")
            pending = null
            close("no characteristic")
            return
        }
        characteristic = c
        retried = false
        pending?.let(::writeAll)
        pending = null
    }

    private fun adapter(): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private fun canConnect(): Boolean {
        if (adapter() == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "no BLUETOOTH_CONNECT permission")
            return false
        }
        return true
    }

    private companion object {
        const val TAG = "LedStrip"

        /** The living room strip (BJ_LED_M), read with nRF Connect on 2026-12-13. */
        const val ADDRESS = "BE:68:9E:00:09:E5"

        val WRITE_UUID: UUID = UUID.fromString("0000ee01-0000-1000-8000-00805f9b34fb")
        val TURN_ON = byteArrayOf(0x69, 0x96.toByte(), 0x02, 0x01, 0x01)
        val TURN_OFF = byteArrayOf(0x69, 0x96.toByte(), 0x02, 0x01, 0x00)

        /** Colorloop: all colors fading one into the next. */
        const val EFFECT_ID: Byte = 0x00
        /** 0-10, as bj_led sends it. */
        const val EFFECT_SPEED: Byte = 0x03

        const val IDLE_MS = 10_000L
        const val WRITE_GAP_MS = 100L
        const val CONNECT_TIMEOUT_MS = 15_000L
        const val RETRY_WAIT_MS = 1_000L
        const val ENABLE_WAIT_MS = 3_000L
    }
}
