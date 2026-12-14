package com.aquafloat.app

import android.annotation.SuppressLint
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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.UUID

data class Finding(val address: String, val name: String, val rssi: Int)

data class WifiNet(val ssid: String, val rssi: Int, val secure: Boolean)

data class DeviceInfo(
    val dev: String? = null,
    val fw: String? = null,
    val ssid: String? = null,
    val sheet: String? = null,
    val script: String? = null,
    val pass: Int? = null,
    val rlow: Int? = null,
    val relay: Int? = null,
    val cal7: Double? = null,
    val cal4: Double? = null,
    val span: Double? = null,
    val phv: Double? = null,
    val ph: Double? = null,
    val net: Int? = null,
    val eth: Int? = null,
    val wifi: Int? = null,
    val ip: String? = null,
    val seq: Int? = null
)

fun JSONObject.toDeviceInfo(): DeviceInfo = DeviceInfo(
    dev = nString("dev"),
    fw = nString("fw"),
    ssid = nString("ssid"),
    sheet = nString("sheet"),
    script = nString("script"),
    pass = nInt("pass"),
    rlow = nInt("rlow"),
    relay = nInt("relay"),
    cal7 = nDouble("cal7"),
    cal4 = nDouble("cal4"),
    span = nDouble("span"),
    phv = nDouble("phv"),
    ph = nDouble("ph")?.takeIf { it >= 0 },   // -1 = firmware báo đầu đo ngoài dải, không phải giá trị pH
    net = nInt("net"),
    eth = nInt("eth"),
    wifi = nInt("wifi"),
    ip = nString("ip"),
    seq = nInt("seq")
)

/** Nordic UART Service — giống firmware A/B. */
class Ble(private val ctx: Context) {
    companion object {
        val SVC: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
        val RX: UUID = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
        val TX: UUID = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    private val manager = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val main = Handler(Looper.getMainLooper())

    var isScanning: Boolean by mutableStateOf(false)
        private set
    var findings: List<Finding> by mutableStateOf(emptyList())
        private set
    var isConnected: Boolean by mutableStateOf(false)
        private set
    var connectedName: String? by mutableStateOf(null)
        private set
    var info: DeviceInfo? by mutableStateOf(null)
        private set
    var lastMessage: String by mutableStateOf("")
        private set
    var errorText: String? by mutableStateOf(null)
        private set
    var busy: Boolean by mutableStateOf(false)
        private set
    var bluetoothOff: Boolean by mutableStateOf(false)
        private set
    var wifiNets: List<WifiNet> by mutableStateOf(emptyList())
        private set
    var scanningWifi: Boolean by mutableStateOf(false)
        private set

    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private val devices = mutableMapOf<String, BluetoothDevice>()
    private val queue = ArrayDeque<ByteArray>()
    private val buffer = StringBuilder()
    private var writing = false

    private val scanTimeout = Runnable {
        scanningWifi = false
        errorText = "Thiết bị không trả lời quét WiFi"
    }

    /** Nhờ firmware quét WiFi, kết quả về qua NET / NET END. */
    fun scanWifi() {
        if (!isConnected) return
        wifiNets = emptyList()
        scanningWifi = true
        errorText = null
        send("SCAN")
        main.removeCallbacks(scanTimeout)
        main.postDelayed(scanTimeout, 25000)
    }

    fun clearWifiNets() {
        wifiNets = emptyList()
    }

    private fun post(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    val bluetoothEnabled: Boolean
        get() = runCatching { manager?.adapter?.isEnabled == true }.getOrDefault(false)

    // MARK: - Quét

    @SuppressLint("MissingPermission")
    fun startScan() {
        if (!bluetoothEnabled) {
            bluetoothOff = true
            isScanning = false
            return
        }
        bluetoothOff = false
        val scanner = runCatching { manager?.adapter?.bluetoothLeScanner }.getOrNull() ?: return
        findings = emptyList()
        devices.clear()
        errorText = null
        isScanning = true
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SVC)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            scanner.startScan(listOf(filter), settings, scanCallback)
        } catch (e: SecurityException) {
            isScanning = false
            errorText = "Ứng dụng chưa được cấp quyền Bluetooth"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        runCatching { manager?.adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
        isScanning = false
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName
                ?: runCatching { result.device.name }.getOrNull()
                ?: "AQUA-mới"
            val device = result.device
            val finding = Finding(device.address, name, result.rssi)
            post {
                devices[device.address] = device
                findings = (findings.filterNot { it.address == finding.address } + finding).sortedByDescending { it.rssi }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            post {
                isScanning = false
                errorText = "Không quét được BLE (mã $errorCode)"
            }
        }
    }

    // MARK: - Kết nối

    @SuppressLint("MissingPermission")
    fun connect(finding: Finding) {
        val device = devices[finding.address] ?: return
        stopScan()
        busy = true
        errorText = null
        connectedName = finding.name
        gatt = try {
            device.connectGatt(ctx, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            errorText = "Thiếu quyền Bluetooth"
            busy = false
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        reset()
        startScan()
    }

    private fun reset() {
        gatt = null
        rxChar = null
        txChar = null
        isConnected = false
        connectedName = null
        info = null
        busy = false
        writing = false
        queue.clear()
        buffer.setLength(0)
        wifiNets = emptyList()
        scanningWifi = false
        main.removeCallbacks(scanTimeout)
    }

    // MARK: - Gửi lệnh (chia gói 18 byte)

    fun send(text: String) {
        post {
            val bytes = (text + "\n").toByteArray()
            var offset = 0
            while (offset < bytes.size) {
                val end = minOf(offset + 18, bytes.size)
                queue.addLast(bytes.copyOfRange(offset, end))
                offset = end
            }
            pump()
        }
    }

    @SuppressLint("MissingPermission")
    private fun pump() {
        if (writing) return
        val g = gatt ?: return
        val c = rxChar ?: return
        val chunk = queue.removeFirstOrNull()
        if (chunk == null) {
            busy = false
            return
        }
        writing = true
        busy = true
        @Suppress("DEPRECATION")
        c.value = chunk
        @Suppress("DEPRECATION")
        val ok = g.writeCharacteristic(c)
        if (!ok) {
            writing = false
            busy = false
            errorText = "Không gửi được lệnh xuống thiết bị"
        }
    }

    fun set(key: String, value: String) = send("SET $key=$value")
    fun save() = send("SAVE")
    fun calibrate(key: String) = send("SET $key=1")
    fun refreshInfo() = send("INFO")

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                post {
                    isConnected = true
                    busy = false
                    errorText = null
                    connectedName = runCatching { g.device.name }.getOrNull() ?: connectedName
                }
                runCatching { g.discoverServices() }
            } else {
                runCatching { g.close() }
                post { reset() }
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    post { errorText = "Thiết bị đã ngắt kết nối" }
                }
                startScan()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(SVC)
            if (service == null) {
                post { errorText = "Thiếu dịch vụ cấu hình BLE" }
                return
            }
            val rx = service.getCharacteristic(RX)
            val tx = service.getCharacteristic(TX)
            rxChar = rx
            txChar = tx
            if (rx == null) {
                post { errorText = "Thiết bị không hỗ trợ cấu hình BLE" }
                return
            }
            rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            if (tx != null) {
                runCatching {
                    g.setCharacteristicNotification(tx, true)
                    val desc = tx.getDescriptor(CCCD)
                    if (desc == null) {
                        send("INFO")
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(desc)
                    }
                }
            }
            runCatching { g.requestMtu(185) }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (descriptor.characteristic.uuid == TX) send("INFO")
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            onIncoming(c.value)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            onIncoming(value)
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            post {
                writing = false
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    queue.clear()
                    busy = false
                    errorText = "Ghi BLE thất bại (mã $status)"
                } else {
                    pump()
                }
            }
        }
    }

    private fun onIncoming(value: ByteArray?) {
        if (value == null) return
        val text = String(value, Charsets.UTF_8)
        post {
            buffer.append(text)
            while (true) {
                val index = buffer.indexOf("\n")
                if (index < 0) break
                val line = buffer.substring(0, index).trim()
                buffer.delete(0, index + 1)
                if (line.isNotEmpty()) handle(line)
            }
            if (buffer.length > 1200) buffer.setLength(0)
        }
    }

    private fun handle(line: String) {
        when {
            line == "SCAN START" -> {
                scanningWifi = true
                wifiNets = emptyList()
            }
            line.startsWith("NET {") -> {
                val o = runCatching { JSONObject(line.substring(4)) }.getOrNull()
                val ssid = o?.optString("s").orEmpty()
                if (ssid.isNotEmpty()) {
                    val net = WifiNet(ssid, o?.optInt("r") ?: 0, o?.optInt("e") == 1)
                    wifiNets = (wifiNets.filterNot { it.ssid == net.ssid } + net).sortedByDescending { it.rssi }
                }
            }
            line == "NET END" -> {
                scanningWifi = false
                main.removeCallbacks(scanTimeout)
            }
            line.startsWith("{") -> runCatching { info = JSONObject(line).toDeviceInfo() }
            else -> lastMessage = line
        }
        busy = false
    }
}
