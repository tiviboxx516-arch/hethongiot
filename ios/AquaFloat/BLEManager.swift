import Foundation
import CoreBluetooth
import Combine

struct DeviceInfo: Codable {
    var dev: String?
    var fw: String?
    var ssid: String?
    var sheet: String?
    var script: String?
    var pass: Int?
    var rlow: Int?
    var relay: Int?
    var cal7: Double?
    var cal4: Double?
    var span: Double?
    var phv: Double?
    var ph: Double?
    var net: Int?
    var eth: Int?
    var wifi: Int?
    var ip: String?
    var seq: Int?
}

struct BLEFinding: Identifiable, Equatable {
    let id: UUID
    let name: String
    let rssi: Int
}

/// Mạng WiFi thiết bị tự quét được (firmware trả về dòng NET {"s":..,"r":..,"e":..})
struct WifiNet: Codable, Identifiable, Equatable {
    var s: String
    var r: Int
    var e: Int
    var id: String { s }
    var secure: Bool { e == 1 }
}

final class BLEManager: NSObject, ObservableObject {
    static let serviceUUID = CBUUID(string: "6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    static let rxUUID = CBUUID(string: "6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    static let txUUID = CBUUID(string: "6E400003-B5A3-F393-E0A9-E50E24DCCA9E")

    @Published var isScanning = false
    @Published var findings: [BLEFinding] = []
    @Published var isConnected = false
    @Published var connectedName: String?
    @Published var info: DeviceInfo?
    @Published var lastMessage = ""
    @Published var errorText: String?
    @Published var busy = false
    @Published var bluetoothOff = false
    @Published var wifiNets: [WifiNet] = []
    @Published var scanningWifi = false

    private var central: CBCentralManager!
    private var target: CBPeripheral?
    private var rxChar: CBCharacteristic?
    private var txChar: CBCharacteristic?
    private var peripherals: [UUID: CBPeripheral] = [:]
    private var names: [UUID: String] = [:]
    private var rxBuffer = ""
    private var pendingWrites: [Data] = []
    private var scanTimeout: DispatchWorkItem?

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: nil)
    }

    func startScan() {
        guard central.state == .poweredOn else { return }
        findings = []
        peripherals = [:]
        names = [:]
        isScanning = true
        errorText = nil
        central.scanForPeripherals(withServices: [Self.serviceUUID],
                                   options: [CBCentralManagerScanOptionAllowDuplicatesKey: true])
    }

    func stopScan() {
        central.stopScan()
        isScanning = false
    }

    func connect(_ finding: BLEFinding) {
        guard let peripheral = peripherals[finding.id] else { return }
        stopScan()
        target = peripheral
        peripheral.delegate = self
        busy = true
        errorText = nil
        central.connect(peripheral, options: nil)
    }

    func disconnect() {
        if let target {
            central.cancelPeripheralConnection(target)
        }
        resetConnection()
        startScan()
    }

    private func resetConnection() {
        isConnected = false
        connectedName = nil
        info = nil
        rxChar = nil
        txChar = nil
        target = nil
        pendingWrites = []
        rxBuffer = ""
        busy = false
        wifiNets = []
        scanningWifi = false
        scanTimeout?.cancel()
    }

    // MARK: - Gửi lệnh (chia gói 20 byte)

    func send(_ text: String) {
        let data = Data((text + "\n").utf8)
        var offset = 0
        while offset < data.count {
            let end = min(offset + 20, data.count)
            pendingWrites.append(data.subdata(in: offset..<end))
            offset = end
        }
        pump()
    }

    private func pump() {
        guard let rx = rxChar, let target, target.state == .connected else { return }
        guard !pendingWrites.isEmpty else { busy = false; return }
        let chunk = pendingWrites.removeFirst()
        busy = true
        target.writeValue(chunk, for: rx, type: .withResponse)
    }

    func set(_ key: String, _ value: String) {
        send("SET \(key)=\(value)")
    }

    func save() {
        send("SAVE")
    }

    func calibrate(_ key: String) {
        send("SET \(key)=1")
    }

    func refreshInfo() {
        send("INFO")
    }

    /// Nhờ firmware quét WiFi tại chỗ, kết quả về qua SCAN START / NET / NET END.
    func scanWifi() {
        guard isConnected else { return }
        wifiNets = []
        scanningWifi = true
        errorText = nil
        send("SCAN")
        scanTimeout?.cancel()
        let work = DispatchWorkItem { [weak self] in
            guard let self, self.scanningWifi else { return }
            self.scanningWifi = false
            self.errorText = "Thiết bị không trả lời quét WiFi"
        }
        scanTimeout = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 30, execute: work)
    }
}

extension BLEManager: CBCentralManagerDelegate {
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        bluetoothOff = central.state != .poweredOn
        if central.state == .poweredOn && findings.isEmpty {
            startScan()
        }
    }

    func centralManager(_ central: CBCentralManager,
                        didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any],
                        rssi RSSI: NSNumber) {
        let advName = advertisementData[CBAdvertisementDataLocalNameKey] as? String
        let name = advName ?? peripheral.name ?? "AQUA-mới"
        peripherals[peripheral.identifier] = peripheral
        names[peripheral.identifier] = name
        let finding = BLEFinding(id: peripheral.identifier, name: name, rssi: RSSI.intValue)
        if let index = findings.firstIndex(where: { $0.id == finding.id }) {
            findings[index] = finding
        } else {
            findings.append(finding)
        }
        findings.sort { $0.rssi > $1.rssi }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        connectedName = peripheral.name ?? names[peripheral.identifier]
        isConnected = true
        busy = false
        errorText = nil
        peripheral.discoverServices([Self.serviceUUID])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        busy = false
        errorText = error?.localizedDescription ?? "Không kết nối được thiết bị"
        resetConnection()
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        resetConnection()
        errorText = "Thiết bị đã ngắt kết nối"
        startScan()
    }
}

extension BLEManager: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard error == nil else { errorText = error?.localizedDescription; return }
        for service in peripheral.services ?? [] where service.uuid == Self.serviceUUID {
            peripheral.discoverCharacteristics([Self.rxUUID, Self.txUUID], for: service)
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard error == nil else { errorText = error?.localizedDescription; return }
        for characteristic in service.characteristics ?? [] {
            if characteristic.uuid == Self.rxUUID { rxChar = characteristic }
            if characteristic.uuid == Self.txUUID {
                txChar = characteristic
                peripheral.setNotifyValue(true, for: characteristic)
            }
        }
        busy = false
        if rxChar == nil {
            errorText = "Thiết bị không hỗ trợ cấu hình BLE"
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didUpdateNotificationStateFor characteristic: CBCharacteristic,
                    error: Error?) {
        if characteristic.isNotifying {
            send("INFO")
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didUpdateValueFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard characteristic.uuid == Self.txUUID, let data = characteristic.value else { return }
        guard let text = String(data: data, encoding: .utf8) else { return }
        rxBuffer += text
        while let index = rxBuffer.firstIndex(of: "\n") {
            let line = String(rxBuffer[..<index]).trimmingCharacters(in: .whitespacesAndNewlines)
            rxBuffer.removeSubrange(rxBuffer.startIndex...index)
            guard !line.isEmpty else { continue }
            handle(line)
        }
        if rxBuffer.count > 1200 { rxBuffer = "" }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didWriteValueFor characteristic: CBCharacteristic,
                    error: Error?) {
        if let error {
            errorText = error.localizedDescription
            pendingWrites = []
            busy = false
            return
        }
        pump()
    }

    private func handle(_ line: String) {
        if line == "SCAN START" {
            scanningWifi = true
            wifiNets = []
            busy = false
            return
        }
        if line == "NET END" {
            scanningWifi = false
            scanTimeout?.cancel()
            busy = false
            return
        }
        if line.hasPrefix("NET {"), let data = String(line.dropFirst(4)).data(using: .utf8),
           let net = try? JSONDecoder().decode(WifiNet.self, from: data) {
            wifiNets = (wifiNets.filter { $0.s != net.s } + [net]).sorted { $0.r > $1.r }
            busy = false
            return
        }
        if line.hasPrefix("{"), let data = line.data(using: .utf8),
           let decoded = try? JSONDecoder().decode(DeviceInfo.self, from: data) {
            var device = decoded
            if let p = device.ph, p < 0 { device.ph = nil }   // -1 = đầu đo ngoài dải, không phải pH thật
            info = device
            busy = false
            return
        }
        lastMessage = line
        busy = false
    }
}
