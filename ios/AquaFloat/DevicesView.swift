import SwiftUI

struct DevicesView: View {
    @EnvironmentObject var ble: BLEManager

    @State private var ssid = ""
    @State private var password = ""
    @State private var sheet = ""
    @State private var script = ""
    @State private var lowTrigger = false

    var body: some View {
        ZStack {
            AppBackground()
            ScrollView {
                VStack(spacing: 16) {
                    header
                    if ble.isConnected {
                        connectedCard
                        formCard
                        if isDeviceA { calibrationCard }
                        actionCard
                    } else {
                        scanCard
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 30)
            }
        }
        .onAppear {
            if !ble.isConnected && !ble.isScanning { ble.startScan() }
        }
        .onChange(of: ble.info?.ssid) { _ in fillForm() }
    }

    private var isDeviceA: Bool {
        (ble.info?.dev ?? ble.connectedName ?? "").hasSuffix("-A")
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("THIẾT BỊ")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .tracking(2.2)
                .foregroundStyle(Theme.aqua)
            Text("Cấu hình qua Bluetooth")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text("Tìm AQUA-A (phao) hoặc AQUA-B (trạm) ở gần điện thoại")
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - Quét thiết bị

    private var scanCard: some View {
        VStack(spacing: 12) {
            GlassCard {
                VStack(spacing: 14) {
                    if ble.bluetoothOff {
                        Image(systemName: "bolt.slash.fill")
                            .font(.system(size: 34, weight: .light))
                            .foregroundStyle(Theme.amber)
                        Text("Bluetooth đang tắt")
                            .font(.system(size: 15, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.text)
                        Text("Bật Bluetooth trong Cài đặt iOS rồi quay lại.")
                            .font(.system(size: 12, design: .rounded))
                            .multilineTextAlignment(.center)
                            .foregroundStyle(Theme.muted)
                    } else {
                        HStack {
                            Image(systemName: "antenna.radiowaves.left.and.right")
                                .foregroundStyle(Theme.aqua)
                            Text(ble.isScanning ? "Đang tìm thiết bị…" : "Đã dừng quét")
                                .font(.system(size: 13, weight: .semibold, design: .rounded))
                                .foregroundStyle(Theme.text)
                            Spacer()
                            Button(ble.isScanning ? "Dừng" : "Quét lại") {
                                ble.isScanning ? ble.stopScan() : ble.startScan()
                            }
                            .font(.system(size: 12, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.aqua)
                        }

                        if ble.findings.isEmpty {
                            VStack(spacing: 8) {
                                ProgressView().tint(Theme.aqua)
                                Text("Đưa điện thoại lại gần phao/trạm B.\nPhao A chỉ bật Bluetooth 10 phút sau khi cấp nguồn.")
                                    .font(.system(size: 11, design: .rounded))
                                    .multilineTextAlignment(.center)
                                    .foregroundStyle(Theme.muted)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                        }
                    }
                }
            }

            ForEach(ble.findings) { finding in
                Button {
                    ble.connect(finding)
                } label: {
                    GlassCard(padding: 14) {
                        HStack(spacing: 12) {
                            Image(systemName: finding.name.contains("B") ? "wifi" : "drop.fill")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(Theme.aqua)
                                .frame(width: 40, height: 40)
                                .background(Theme.aqua.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            VStack(alignment: .leading, spacing: 2) {
                                Text(finding.name)
                                    .font(.system(size: 15, weight: .semibold, design: .rounded))
                                    .foregroundStyle(Theme.text)
                                Text(finding.name.contains("B") ? "Trạm nhận LoRa tại nhà" : "Phao A trên ao")
                                    .font(.system(size: 11, design: .rounded))
                                    .foregroundStyle(Theme.muted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text("\(finding.rssi) dBm")
                                    .font(.system(size: 11, weight: .medium, design: .rounded))
                                    .foregroundStyle(Theme.muted)
                                Text("Kết nối")
                                    .font(.system(size: 11, weight: .bold, design: .rounded))
                                    .foregroundStyle(Theme.aqua)
                            }
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Đã kết nối

    private var connectedCard: some View {
        GlassCard {
            HStack(spacing: 14) {
                ZStack {
                    Circle().fill(Theme.aqua.opacity(0.14)).frame(width: 54, height: 54)
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 26))
                        .foregroundStyle(Theme.aqua)
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(ble.connectedName ?? ble.info?.dev ?? "Thiết bị")
                        .font(.system(size: 18, weight: .bold, design: .rounded))
                        .foregroundStyle(Theme.text)
                    Text("Đã kết nối Bluetooth · FW \(ble.info?.fw ?? "—")")
                        .font(.system(size: 11, design: .rounded))
                        .foregroundStyle(Theme.muted)
                    if let ip = ble.info?.ip, !ip.isEmpty {
                        Text("IP \(ip) · \(networkLabel)")
                            .font(.system(size: 10, design: .rounded))
                            .foregroundStyle(Theme.muted)
                    }
                }
                Spacer()
                Button("Ngắt") { ble.disconnect() }
                    .font(.system(size: 12, weight: .semibold, design: .rounded))
                    .foregroundStyle(Theme.red)
            }
        }
    }

    private var networkLabel: String {
        guard let info = ble.info else { return "" }
        if (info.net ?? 0) != 0 { return "có internet" }
        return "chưa có internet"
    }

    private var formCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                SectionTitle(text: "Kết nối & Google Sheet", icon: "gear")
                field("WiFi (SSID)", "Tên WiFi nhà", text: $ssid)
                scanRow
                if !ble.wifiNets.isEmpty {
                    VStack(spacing: 6) {
                        ForEach(ble.wifiNets) { net in
                            netRow(net)
                        }
                    }
                }
                field("Mật khẩu WiFi", "Để trống nếu không đổi", text: $password, secure: true)
                field("Link Google Sheet", "https://docs.google.com/spreadsheets/d/…", text: $sheet)
                field("URL Apps Script", "https://script.google.com/macros/s/…/exec", text: $script)

                if isDeviceA {
                    Toggle(isOn: $lowTrigger) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Rơ le kích mức thấp")
                                .font(.system(size: 13, weight: .semibold, design: .rounded))
                                .foregroundStyle(Theme.text)
                            Text("Bật nếu module rơ le hoạt động ở mức LOW")
                                .font(.system(size: 10, design: .rounded))
                                .foregroundStyle(Theme.muted)
                        }
                    }
                    .tint(Theme.aqua)
                }
            }
        }
    }

    private var calibrationCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(text: "Hiệu chuẩn pH", icon: "drop.triangle.fill")
                if let info = ble.info {
                    HStack(spacing: 0) {
                        valuePill("Điện áp", String(format: "%.3f V", info.phv ?? 0))
                        Divider().frame(height: 30).overlay(Theme.hairline)
                        valuePill("pH hiện tại", info.ph.map { String(format: "%.2f", $0) } ?? "—")
                        Divider().frame(height: 30).overlay(Theme.hairline)
                        valuePill("Chênh lệch", String(format: "%.3f V", info.span ?? 0))
                    }
                }
                Text("Ngâm đầu đo vào dung dịch chuẩn pH 7.0, bấm “pH 7”, rồi rửa sạch và làm lại với pH 4.0. Chênh lệch chuẩn khoảng 0.3–0.6V.")
                    .font(.system(size: 10, design: .rounded))
                    .foregroundStyle(Theme.muted)
                    .fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 10) {
                    Button { calibrate("ph7") } label: {
                        Text("pH 7.0")
                            .font(.system(size: 13, weight: .semibold, design: .rounded))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(Theme.aqua.opacity(0.16), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .foregroundStyle(Theme.aqua)
                    }
                    .buttonStyle(.plain)
                    Button { calibrate("ph4") } label: {
                        Text("pH 4.0")
                            .font(.system(size: 13, weight: .semibold, design: .rounded))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(Theme.violet.opacity(0.16), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .foregroundStyle(Theme.violet)
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    ble.set("calreset", "1")
                    DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { ble.refreshInfo() }
                } label: {
                    Text("Đặt lại hiệu chuẩn mặc định (2.50 V / 3.00 V)")
                        .font(.system(size: 10, weight: .medium, design: .rounded))
                        .foregroundStyle(Theme.muted)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var actionCard: some View {
        GlassCard {
            VStack(spacing: 12) {
                if let info = ble.info {
                    HStack {
                        Text("Rơ le phao")
                            .font(.system(size: 13, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.text)
                        Spacer()
                        Button {
                            ble.set("relay", (info.relay ?? 0) == 1 ? "0" : "1")
                            DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { ble.refreshInfo() }
                        } label: {
                            StatusPill(text: (info.relay ?? 0) == 1 ? "Đang BẬT" : "Đang tắt",
                                       color: (info.relay ?? 0) == 1 ? Theme.amber : Theme.muted,
                                       icon: "power")
                        }
                        .buttonStyle(.plain)
                    }
                    Divider().overlay(Theme.hairline)
                }

                Button {
                    saveAll()
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "square.and.arrow.down.fill")
                        Text("Lưu & khởi động lại")
                    }
                    .font(.system(size: 14, weight: .bold, design: .rounded))
                    .foregroundStyle(Color.black)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 13)
                    .background(
                        LinearGradient(colors: [Theme.aqua, Theme.sky],
                                       startPoint: .leading, endPoint: .trailing),
                        in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                    )
                }
                .buttonStyle(.plain)

                HStack(spacing: 14) {
                    Button {
                        ble.refreshInfo()
                    } label: {
                        Label("Đọc lại", systemImage: "arrow.clockwise")
                            .font(.system(size: 12, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.aqua)
                    }
                    .buttonStyle(.plain)

                    Button {
                        ble.send("REBOOT")
                    } label: {
                        Label("Khởi động lại", systemImage: "power")
                            .font(.system(size: 12, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.muted)
                    }
                    .buttonStyle(.plain)
                }

                if !ble.lastMessage.isEmpty {
                    Text(ble.lastMessage)
                        .font(.system(size: 11, weight: .medium, design: .monospaced))
                        .foregroundStyle(ble.lastMessage.hasPrefix("ERR") ? Theme.red : Theme.green)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                if let error = ble.errorText {
                    Text(error)
                        .font(.system(size: 11, design: .rounded))
                        .foregroundStyle(Theme.amber)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }

    // MARK: - Hành động

    private func fillForm() {
        guard let info = ble.info else { return }
        ssid = info.ssid ?? ""
        sheet = info.sheet ?? ""
        script = info.script ?? ""
        lowTrigger = (info.rlow ?? 0) == 1
        password = ""
    }

    private func saveAll() {
        if !ssid.isEmpty { ble.set("ssid", ssid) }
        if !password.isEmpty { ble.set("pass", password) }
        if !sheet.isEmpty { ble.set("sheet", sheet) }
        if !script.isEmpty { ble.set("script", script) }
        if isDeviceA { ble.set("rlow", lowTrigger ? "1" : "0") }
        ble.save()
    }

    private func calibrate(_ key: String) {
        ble.calibrate(key)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
            ble.refreshInfo()
        }
    }

    private var scanRow: some View {
        HStack(spacing: 12) {
            Button {
                ble.scanWifi()
            } label: {
                HStack(spacing: 7) {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 11, weight: .bold))
                    Text(ble.scanningWifi ? "Đang quét…" : "Quét WiFi")
                        .font(.system(size: 12, weight: .semibold, design: .rounded))
                }
                .foregroundStyle(Theme.aqua)
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .background(Theme.aqua.opacity(ble.scanningWifi ? 0.08 : 0.16), in: Capsule())
            }
            .disabled(ble.scanningWifi)
            if !ble.wifiNets.isEmpty {
                Text("Chọn mạng bên dưới")
                    .font(.system(size: 10, design: .rounded))
                    .foregroundStyle(Theme.muted)
            }
        }
    }

    private func netRow(_ net: WifiNet) -> some View {
        let selected = net.s == ssid
        return Button {
            ssid = net.s
        } label: {
            HStack(spacing: 10) {
                Image(systemName: net.secure ? "lock.fill" : "wifi")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(selected ? Theme.aqua : Theme.muted)
                Text(net.s)
                    .font(.system(size: 12, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Spacer(minLength: 8)
                Text("\(net.r) dBm")
                    .font(.system(size: 10, design: .rounded))
                    .foregroundStyle(Theme.muted)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(selected ? Theme.aqua.opacity(0.14) : Color.white.opacity(0.04),
                        in: RoundedRectangle(cornerRadius: 11, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func field(_ title: String, _ placeholder: String, text: Binding<String>, secure: Bool = false) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.system(size: 11, weight: .semibold, design: .rounded))
                .foregroundStyle(Theme.muted)
            Group {
                if secure {
                    SecureField(placeholder, text: text)
                } else {
                    TextField(placeholder, text: text)
                }
            }
            .font(.system(size: 13, design: .rounded))
            .foregroundStyle(Theme.text)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(Color.black.opacity(0.22), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 11, style: .continuous)
                    .stroke(Theme.hairline, lineWidth: 1)
            )
        }
    }

    private func valuePill(_ title: String, _ value: String) -> some View {
        VStack(spacing: 3) {
            Text(value)
                .font(.system(size: 13, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text(title)
                .font(.system(size: 9, weight: .medium, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .frame(maxWidth: .infinity)
    }
}
