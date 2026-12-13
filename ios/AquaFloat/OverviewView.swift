import SwiftUI

struct OverviewView: View {
    @EnvironmentObject var store: Store

    var body: some View {
        ZStack {
            AppBackground()

            ScrollView {
                VStack(spacing: 14) {
                    header
                    if let snap = store.snap {
                        hero(snap)
                        phCard(snap)
                        grid(snap)
                        predictionCard(snap)
                        alertCard
                        footer
                    } else {
                        emptyState
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 30)
            }
            .refreshable { await store.refresh() }
        }
    }

    // MARK: - Header

    private var header: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 3) {
                Text("AQUA FLOAT")
                    .font(.system(size: 11, weight: .bold, design: .rounded))
                    .tracking(2.4)
                    .foregroundStyle(Theme.aqua)
                Text("Phao giám sát ao")
                    .font(.system(size: 24, weight: .bold, design: .rounded))
                    .foregroundStyle(Theme.text)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 5) {
                StatusPill(text: store.onlineText, color: store.snap?.isStale == true ? Theme.amber : Theme.green)
                Text(store.sourceText)
                    .font(.system(size: 10, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.muted)
                    .lineLimit(1)
            }
        }
        .padding(.bottom, 2)
    }

    // MARK: - Hero nhiệt độ

    private func hero(_ snap: Snapshot) -> some View {
        GlassCard(padding: 0) {
            ZStack(alignment: .bottom) {
                AnimatedWaves(tint: Theme.aqua)
                VStack(spacing: 0) {
                    HStack {
                        Label(snap.modeText, systemImage: snap.modeIcon)
                            .font(.system(size: 12, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.aqua)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(Theme.aqua.opacity(0.12), in: Capsule())
                        Spacer()
                        Text(snap.isStale ? "Mất tín hiệu" : "Cập nhật \(agoText(snap.ageSeconds))")
                            .font(.system(size: 11, weight: .medium, design: .rounded))
                            .foregroundStyle(snap.isStale ? Theme.amber : Theme.muted)
                    }
                    Spacer()
                    HStack(alignment: .lastTextBaseline, spacing: 6) {
                        Text(number(snap.tempC, digits: 1))
                            .font(.system(size: 66, weight: .bold, design: .rounded))
                            .foregroundStyle(Theme.text)
                        Text("°C")
                            .font(.system(size: 24, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.muted)
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text("NHIỆT ĐỘ NƯỚC")
                                .font(.system(size: 10, weight: .semibold, design: .rounded))
                                .tracking(1.2)
                                .foregroundStyle(Theme.muted)
                            Text(snap.peakText ?? "Theo dõi liên tục")
                                .font(.system(size: 11, weight: .medium, design: .rounded))
                                .foregroundStyle(Theme.muted.opacity(0.9))
                        }
                    }
                }
                .padding(18)
            }
            .frame(height: 180)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
    }

    // MARK: - pH

    private func phCard(_ snap: Snapshot) -> some View {
        GlassCard {
            HStack(spacing: 18) {
                GaugeRing(
                    value: snap.phValue,
                    range: 0...14,
                    tint: phTint(snap.phValue),
                    size: 118,
                    lineWidth: 11,
                    text: number(snap.phValue, digits: 2),
                    caption: "pH"
                )
                VStack(alignment: .leading, spacing: 8) {
                    Text("Độ pH nước")
                        .font(.system(size: 15, weight: .semibold, design: .rounded))
                        .foregroundStyle(Theme.text)
                    Text(phComment(snap.phValue))
                        .font(.system(size: 12, weight: .medium, design: .rounded))
                        .foregroundStyle(Theme.muted)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 6) {
                        legend("6.5", color: Theme.red)
                        legend("9.0", color: Theme.green)
                    }
                    if let phv = snap.phValue, phv < 2 {
                        Text("Kiểm tra hiệu chuẩn đầu đo pH")
                            .font(.system(size: 11, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.amber)
                    }
                }
                Spacer(minLength: 0)
            }
        }
    }

    private func legend(_ text: String, color: Color) -> some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 5, height: 5)
            Text(text).font(.system(size: 10, weight: .medium, design: .rounded)).foregroundStyle(Theme.muted)
        }
    }

    // MARK: - Lưới chỉ số

    private func grid(_ snap: Snapshot) -> some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            MetricTile(icon: "atom", label: "TDS hòa tan",
                       value: snap.tdsValue.map { String(Int($0)) } ?? "—", unit: "ppm",
                       tint: Theme.violet, note: tdsNote(snap.tdsValue))
            MetricTile(icon: "cloud.rain.fill", label: "Cảm biến mưa",
                       value: snap.rainPct.map { String(Int($0)) } ?? "—", unit: "%",
                       tint: Theme.sky, note: rainNote(snap.rainPct))
            MetricTile(icon: "battery.75", label: "Pin phao",
                       value: number(snap.batteryV, digits: 2), unit: "V",
                       tint: Theme.green, note: batteryNote(snap.batteryV))
            MetricTile(icon: "bolt.fill", label: "Rơ le",
                       value: snap.relayOn ? "BẬT" : "Tắt", unit: "",
                       tint: snap.relayOn ? Theme.amber : Theme.muted,
                       note: snap.relayOn ? "Đang cấp nguồn" : "Đang ngắt")
            MetricTile(icon: "wifi", label: "Kết nối trạm B",
                       value: snap.networkText, unit: "",
                       tint: Theme.aqua, note: "IP \(snap.ip ?? "--")")

            if snap.hasFix, let lat = snap.lat, let lon = snap.lon {
                Link(destination: URL(string: "https://maps.google.com/?q=\(lat),\(lon)")!) {
                    MetricTile(icon: "location.fill", label: "Vị trí phao",
                               value: "GPS", unit: "",
                               tint: Theme.coral, note: "Mở bản đồ")
                }
            } else {
                MetricTile(icon: "location.slash.fill", label: "Vị trí phao",
                           value: "—", unit: "",
                           tint: Theme.muted, note: "Chưa bắt được GPS")
            }
        }
    }

    // MARK: - Dự báo

    private func predictionCard(_ snap: Snapshot) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(text: "Dự báo sớm", icon: "sparkles")
                if let focus = snap.focusText {
                    infoRow(icon: "chart.line.uptrend.xyaxis", color: Theme.sky,
                            title: "Biến động nổi bật", value: focus)
                }
                if let eta = snap.etaText {
                    infoRow(icon: "clock.badge.exclamationmark", color: Theme.amber,
                            title: "Nguy cơ chạm ngưỡng", value: eta)
                }
                if snap.focusText == nil && snap.etaText == nil {
                    infoRow(icon: "checkmark.shield.fill", color: Theme.green,
                            title: "Chưa có bất thường", value: "Các chỉ số đang ổn định")
                }
                if let peak = snap.peakText {
                    infoRow(icon: "clock.arrow.circlepath", color: Theme.violet,
                            title: "Giờ biến động", value: peak)
                }
            }
        }
    }

    private func infoRow(icon: String, color: Color, title: String, value: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(color)
                .frame(width: 26, height: 26)
                .background(color.opacity(0.12), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
            VStack(alignment: .leading, spacing: 1) {
                Text(title)
                    .font(.system(size: 11, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.muted)
                Text(value)
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .foregroundStyle(Theme.text)
            }
            Spacer(minLength: 0)
        }
    }

    // MARK: - Cảnh báo

    private var alertCard: some View {
        VStack(spacing: 10) {
            if store.alerts.isEmpty {
                GlassCard {
                    HStack(spacing: 12) {
                        Image(systemName: "checkmark.seal.fill")
                            .font(.system(size: 22))
                            .foregroundStyle(Theme.green)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Nước ao ổn định")
                                .font(.system(size: 14, weight: .semibold, design: .rounded))
                                .foregroundStyle(Theme.text)
                            Text("Chưa có cảnh báo nào từ phao")
                                .font(.system(size: 12, design: .rounded))
                                .foregroundStyle(Theme.muted)
                        }
                        Spacer()
                    }
                }
            } else {
                GlassCard {
                    VStack(alignment: .leading, spacing: 12) {
                        SectionTitle(text: "Cảnh báo đang có", icon: "bell.badge.fill")
                        ForEach(store.alerts.prefix(3)) { alert in
                            HStack(spacing: 10) {
                                Image(systemName: alert.icon)
                                    .foregroundStyle(alert.color)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(alert.title)
                                        .font(.system(size: 13, weight: .semibold, design: .rounded))
                                        .foregroundStyle(Theme.text)
                                    Text(alert.detail)
                                        .font(.system(size: 11, design: .rounded))
                                        .foregroundStyle(Theme.muted)
                                        .lineLimit(2)
                                }
                                Spacer(minLength: 0)
                            }
                        }
                        if store.alerts.count > 3 {
                            Text("+\(store.alerts.count - 3) cảnh báo khác")
                                .font(.system(size: 11, weight: .medium, design: .rounded))
                                .foregroundStyle(Theme.muted)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Trạng thái rỗng

    private var emptyState: some View {
        VStack(spacing: 18) {
            Spacer(minLength: 40)
            ZStack {
                Circle().fill(Theme.aqua.opacity(0.10)).frame(width: 130, height: 130)
                Image(systemName: "water.waves")
                    .font(.system(size: 52, weight: .light))
                    .foregroundStyle(Theme.aqua)
            }
            Text("Chưa có dữ liệu")
                .font(.system(size: 20, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text("Kết nối cùng WiFi với trạm B (phao.local)\nhoặc nhập URL Google Apps Script trong Cài đặt.")
                .font(.system(size: 13, design: .rounded))
                .multilineTextAlignment(.center)
                .foregroundStyle(Theme.muted)
            StatusPill(text: store.statusText, color: store.statusColor)
            Spacer(minLength: 40)
        }
        .frame(maxWidth: .infinity)
    }

    private var footer: some View {
        VStack(spacing: 4) {
            Text("LoRa 8 km · Google Sheet · BLE cấu hình")
                .font(.system(size: 10, weight: .medium, design: .rounded))
                .foregroundStyle(Theme.muted.opacity(0.8))
            if let last = store.lastUpdate {
                Text("Đồng bộ \(last.formatted(date: .omitted, time: .shortened))")
                    .font(.system(size: 10, design: .rounded))
                    .foregroundStyle(Theme.muted.opacity(0.6))
            }
        }
        .padding(.top, 4)
    }

    // MARK: - Nhận xét

    private func phTint(_ value: Double?) -> Color {
        guard let value else { return Theme.muted }
        if value < 6.5 || value > 9.0 { return Theme.red }
        if value < 7.0 || value > 8.5 { return Theme.amber }
        return Theme.aqua
    }

    private func phComment(_ value: Double?) -> String {
        guard let value else { return "Chưa đọc được đầu đo pH" }
        if value < 2 { return "Giá trị bất thường — hiệu chuẩn lại pH 7 và pH 4" }
        if value < 6.5 { return "Nước quá chua, cần tăng pH từ từ" }
        if value > 9.0 { return "Nước quá kiềm, chú ý tảo và độ mặn" }
        if value < 7.0 { return "Hơi chua nhẹ, trong dải theo dõi" }
        if value > 8.5 { return "Hơi kiềm, theo dõi vào buổi trưa" }
        return "pH lý tưởng cho ao nuôi"
    }

    private func tdsNote(_ value: Double?) -> String {
        guard let value else { return "Chưa có dữ liệu" }
        return value > 1000 ? "Vượt ngưỡng 1000 ppm" : "Trong ngưỡng an toàn"
    }

    private func rainNote(_ value: Double?) -> String {
        guard let value else { return "Chưa có dữ liệu" }
        if value > 70 { return "Mưa lớn" }
        if value > 20 { return "Có mưa nhẹ" }
        return "Không mưa"
    }

    private func batteryNote(_ value: Double?) -> String {
        guard let value else { return "Chưa đo pin" }
        if value < 3.5 { return "Pin yếu, cần sạc" }
        if value < 3.8 { return "Pin trung bình" }
        return "Pin tốt"
    }
}

// MARK: - Ô chỉ số

struct MetricTile: View {
    let icon: String
    let label: String
    let value: String
    let unit: String
    let tint: Color
    var note: String?

    var body: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Image(systemName: icon)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(tint)
                        .frame(width: 28, height: 28)
                        .background(tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    Spacer()
                }
                HStack(alignment: .lastTextBaseline, spacing: 3) {
                    Text(value)
                        .font(.system(size: 22, weight: .bold, design: .rounded))
                        .foregroundStyle(Theme.text)
                        .lineLimit(1)
                        .minimumScaleFactor(0.6)
                    Text(unit)
                        .font(.system(size: 11, weight: .medium, design: .rounded))
                        .foregroundStyle(Theme.muted)
                }
                Text(label)
                    .font(.system(size: 11, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.muted)
                if let note {
                    Text(note)
                        .font(.system(size: 10, design: .rounded))
                        .foregroundStyle(Theme.muted.opacity(0.85))
                        .lineLimit(2)
                }
            }
        }
    }
}
