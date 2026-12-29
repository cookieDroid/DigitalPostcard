package com.digitalpostcard.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import com.digitalpostcard.config.DeviceConfig
import com.digitalpostcard.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

data class BleDeviceItem(
    val name: String,
    val address: String,
    val rssi: Int,
    val device: BluetoothDevice
)

enum class BleConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    READY
}

data class BleUiState(
    val isScanning: Boolean = false,
    val devices: List<BleDeviceItem> = emptyList(),
    val connectionState: BleConnectionState = BleConnectionState.DISCONNECTED,
    val connectedDeviceName: String? = null,
    val negotiatedMtu: Int = 23,
    val isTransferring: Boolean = false,
    val progress: Float = 0f,
    val speedKbps: Float = 0f,
    val lastStatusMessage: String? = null
)

/**
 * Pure, unit-testable BLE framing helpers for the ESP32 custom GATT protocol.
 */
object BleProtocol {
    const val CMD_START: Byte = 0x01
    const val CMD_END: Byte = 0x02

    fun computeCrc32(bytes: ByteArray): Long {
        val crc = CRC32()
        crc.update(bytes)
        return crc.value
    }

    /**
     * START packet: [0x01, slot, lenLE(4), crc32LE(4)] = 10 bytes.
     */
    fun buildStartPacket(slot: Byte, payloadLength: Int, crc32: Long): ByteArray {
        val buf = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(CMD_START)
        buf.put(slot)
        buf.putInt(payloadLength)
        buf.putInt(crc32.toInt())
        return buf.array()
    }

    fun buildEndPacket(): ByteArray = byteArrayOf(CMD_END)

    fun chunkPayload(payload: ByteArray, chunkSize: Int): List<ByteArray> {
        val safeChunk = chunkSize.coerceAtLeast(20)
        val out = ArrayList<ByteArray>((payload.size + safeChunk - 1) / safeChunk)
        var offset = 0
        while (offset < payload.size) {
            val end = minOf(offset + safeChunk, payload.size)
            out.add(payload.copyOfRange(offset, end))
            offset = end
        }
        return out
    }
}

/**
 * Manages BLE scanning, connection, MTU negotiation (up to 512 for ESP32),
 * and chunked RGB565 uploads over the custom GATT service.
 */
@SuppressLint("MissingPermission")
class BleTransferManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(BleUiState())
    val state: StateFlow<BleUiState> = _state.asStateFlow()

    private val serviceUuid = UUID.fromString(DeviceConfig.BLE_SERVICE_UUID)
    private val controlUuid = UUID.fromString(DeviceConfig.BLE_CHAR_CONTROL_UUID)
    private val dataUuid = UUID.fromString(DeviceConfig.BLE_CHAR_DATA_UUID)
    private val statusUuid = UUID.fromString(DeviceConfig.BLE_CHAR_STATUS_UUID)
    private val cccdUuid = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private var bluetoothGatt: BluetoothGatt? = null
    private var controlChar: BluetoothGattCharacteristic? = null
    private var dataChar: BluetoothGattCharacteristic? = null
    private var statusChar: BluetoothGattCharacteristic? = null

    private val bluetoothAdapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val name = dev.name ?: result.scanRecord?.deviceName ?: "ESP32 (${dev.address.takeLast(5)})"
            val item = BleDeviceItem(name = name, address = dev.address, rssi = result.rssi, device = dev)
            _state.update { current ->
                val filtered = current.devices.filterNot { it.address == item.address }
                current.copy(devices = (filtered + item).sortedByDescending { it.rssi })
            }
            AppLogger.v("BLE", "Found $name [${dev.address}] RSSI=${result.rssi}")
        }

        override fun onScanFailed(errorCode: Int) {
            _state.update { it.copy(isScanning = false, lastStatusMessage = "Scan failed ($errorCode)") }
            AppLogger.e("BLE", "Scan failed with errorCode=$errorCode")
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                AppLogger.i("BLE", "Connected to ${gatt.device.address}, requesting MTU 512...")
                _state.update {
                    it.copy(
                        connectionState = BleConnectionState.CONNECTED,
                        connectedDeviceName = gatt.device.name ?: gatt.device.address,
                        lastStatusMessage = "Negotiating MTU..."
                    )
                }
                gatt.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                AppLogger.i("BLE", "Disconnected (status=$status)")
                bluetoothGatt?.close()
                bluetoothGatt = null
                controlChar = null
                dataChar = null
                statusChar = null
                _state.update {
                    it.copy(
                        connectionState = BleConnectionState.DISCONNECTED,
                        connectedDeviceName = null,
                        negotiatedMtu = 23,
                        isTransferring = false,
                        lastStatusMessage = "Disconnected"
                    )
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            val effectiveMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            _state.update { it.copy(negotiatedMtu = effectiveMtu) }
            AppLogger.i("BLE", "MTU negotiated: $effectiveMtu (status=$status). Discovering services...")
            gatt.discoverServices()
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                AppLogger.e("BLE", "Service discovery failed ($status)")
                return
            }
            val service = gatt.getService(serviceUuid)
            if (service == null) {
                AppLogger.e("BLE", "ESP32 postcard service not found: ${DeviceConfig.BLE_SERVICE_UUID}")
                _state.update { it.copy(lastStatusMessage = "Service UUID not found on device") }
                return
            }
            controlChar = service.getCharacteristic(controlUuid)
            dataChar = service.getCharacteristic(dataUuid)
            statusChar = service.getCharacteristic(statusUuid)

            statusChar?.let { ch ->
                gatt.setCharacteristicNotification(ch, true)
                ch.getDescriptor(cccdUuid)?.let { desc ->
                    desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    gatt.writeDescriptor(desc)
                }
            }

            if (controlChar != null && dataChar != null) {
                _state.update {
                    it.copy(
                        connectionState = BleConnectionState.READY,
                        lastStatusMessage = "Ready to upload"
                    )
                }
                AppLogger.i("BLE", "ESP32 GATT ready (Control + Data found)")
            } else {
                AppLogger.e("BLE", "Missing Control or Data characteristic")
                _state.update { it.copy(lastStatusMessage = "Missing required characteristics") }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == statusUuid) {
                val code = characteristic.value?.firstOrNull() ?: return
                val msg = when (code.toInt()) {
                    0 -> "ESP32 ACK: OK"
                    1 -> "ESP32 ACK: CRC mismatch"
                    2 -> "ESP32 ACK: Write error"
                    else -> "ESP32 ACK: code=$code"
                }
                AppLogger.i("BLE", msg)
                _state.update { it.copy(lastStatusMessage = msg) }
            }
        }
    }

    fun startScan() {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            AppLogger.w("BLE", "Bluetooth is unavailable or disabled")
            _state.update { it.copy(lastStatusMessage = "Turn on Bluetooth first") }
            return
        }
        val scanner = adapter.bluetoothLeScanner ?: return
        _state.update { it.copy(isScanning = true, devices = emptyList(), lastStatusMessage = "Scanning...") }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(serviceUuid)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        AppLogger.i("BLE", "Scanning for ESP32 service ${DeviceConfig.BLE_SERVICE_UUID}")
        scanner.startScan(listOf(filter), settings, scanCallback)
    }

    fun stopScan() {
        bluetoothAdapter?.bluetoothLeScanner?.stopScan(scanCallback)
        _state.update { it.copy(isScanning = false, lastStatusMessage = "Scan stopped") }
        AppLogger.v("BLE", "Scan stopped")
    }

    fun connect(device: BluetoothDevice) {
        stopScan()
        disconnect()
        _state.update {
            it.copy(
                connectionState = BleConnectionState.CONNECTING,
                lastStatusMessage = "Connecting to ${device.name ?: device.address}..."
            )
        }
        AppLogger.i("BLE", "Connecting to ${device.name ?: device.address}")
        bluetoothGatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        controlChar = null
        dataChar = null
        statusChar = null
        _state.update {
            it.copy(
                connectionState = BleConnectionState.DISCONNECTED,
                connectedDeviceName = null,
                negotiatedMtu = 23,
                isTransferring = false
            )
        }
    }

    fun uploadRgb565(payload: ByteArray, slot: Byte = DeviceConfig.BLE_SLOT_IMAGE) {
        val gatt = bluetoothGatt
        val ctrl = controlChar
        val data = dataChar
        if (gatt == null || ctrl == null || data == null || _state.value.connectionState != BleConnectionState.READY) {
            AppLogger.w("BLE", "Cannot upload: ESP32 not ready")
            _state.update { it.copy(lastStatusMessage = "Connect to ESP32 first") }
            return
        }
        if (_state.value.isTransferring) return

        scope.launch {
            _state.update {
                it.copy(isTransferring = true, progress = 0f, speedKbps = 0f, lastStatusMessage = "Sending START...")
            }
            val startTime = System.currentTimeMillis()
            try {
                val crc = BleProtocol.computeCrc32(payload)
                val startPacket = BleProtocol.buildStartPacket(slot, payload.size, crc)
                ctrl.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ctrl.value = startPacket
                gatt.writeCharacteristic(ctrl)
                AppLogger.i("BLE", "START sent: slot=$slot len=${payload.size} crc32=0x${crc.toString(16)}")
                delay(40)

                val chunkSize = (_state.value.negotiatedMtu - 3).coerceIn(20, 480)
                val chunks = BleProtocol.chunkPayload(payload, chunkSize)
                AppLogger.v("BLE", "Streaming ${chunks.size} chunks of $chunkSize bytes...")

                data.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                var sent = 0
                for ((idx, chunk) in chunks.withIndex()) {
                    data.value = chunk
                    gatt.writeCharacteristic(data)
                    sent += chunk.size
                    val elapsedSec = ((System.currentTimeMillis() - startTime).coerceAtLeast(1L)) / 1000f
                    val kbps = (sent / 1024f) / elapsedSec
                    if (idx % 12 == 0 || idx == chunks.lastIndex) {
                        _state.update {
                            it.copy(
                                progress = sent.toFloat() / payload.size.toFloat(),
                                speedKbps = kbps,
                                lastStatusMessage = "Uploading ${((sent * 100L) / payload.size)}%"
                            )
                        }
                    }
                    // Gentle pacing so ESP32 BLE RX buffer doesn't overflow
                    delay(8)
                }

                delay(30)
                ctrl.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ctrl.value = BleProtocol.buildEndPacket()
                gatt.writeCharacteristic(ctrl)
                AppLogger.i("BLE", "END sent (${payload.size} bytes in ${System.currentTimeMillis() - startTime}ms)")
                _state.update {
                    it.copy(
                        isTransferring = false,
                        progress = 1f,
                        lastStatusMessage = "Upload complete — waiting for ESP32 ACK"
                    )
                }
            } catch (e: Exception) {
                AppLogger.e("BLE", "Transfer failed: ${e.localizedMessage ?: "unknown"}")
                _state.update {
                    it.copy(isTransferring = false, lastStatusMessage = "Transfer failed")
                }
            }
        }
    }
}
