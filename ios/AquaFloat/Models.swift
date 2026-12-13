import Foundation
import SwiftUI

// MARK: - Bản tin mới nhất (trạm B /api hoặc Google Apps Script ?action=latest)

struct Snapshot: Codable {
    var ok: Int?
    var ts: Int?
    var age: Int?
    var seq: Int?
    var tw: Int?
    var tb: Int?
    var ph: Int?
    var tds: Int?
    var rn: Int?
    var bat: Int?
    var lat: Double?
    var lon: Double?
    var al: Int?
    var fl: Int?
    var mode: Int?
    var relay: Int?
    var rel: String?
    var top: Int?
    var eta: Int?
    var peak: Int?
    var net: Int?
    var eth: Int?
    var wifi: Int?
    var up: String?
    var ip: String?

    // Giá trị đã quy đổi
    var tempC: Double? { tw.flatMap { $0 == -9999 ? nil : Double($0) / 100 } }
    var phValue: Double? { ph.flatMap { $0 == -9999 ? nil : Double($0) / 100 } }
    var tdsValue: Double? { tds.flatMap { $0 == -9999 ? nil : Double($0) } }
    var rainPct: Double? { rn.map(Double.init) }
    var batteryV: Double? { bat.flatMap { $0 == 0 ? nil : Double($0) / 1000 } }
    var hasFix: Bool { (lat ?? 0) != 0 && (lon ?? 0) != 0 }
    var relayOn: Bool { (relay ?? 0) != 0 }
    var ageSeconds: Int { age ?? 0 }
    var isStale: Bool { ageSeconds > 900 }
    var modeText: String {
        switch mode ?? 0 {
        case 1: return "Theo dõi"
        case 2: return "Cảnh báo"
        case 3: return "Pin yếu"
        default: return "Ổn định"
        }
    }
    var modeIcon: String {
        switch mode ?? 0 {
        case 1: return "eye.fill"
        case 2: return "exclamationmark.triangle.fill"
        case 3: return "battery.25"
        default: return "checkmark.seal.fill"
        }
    }
    var networkText: String {
        if (net ?? 0) == 0 { return "Không có internet" }
        switch (eth ?? 0, wifi ?? 0) {
        case (1, 0): return "RJ45"
        case (0, 1): return "WiFi"
        case (1, 1): return "RJ45 + WiFi"
        default: return "Có internet"
        }
    }

    var alerts: [AlertInfo] {
        let bits = al ?? 0
        return AlertInfo.all.filter { bits & (1 << $0.bit) != 0 }
    }

    var sensors: [SensorReading] {
        let chars = Array(rel ?? "9999")
        return (0..<4).map { i in
            let score = i < chars.count ? Int(String(chars[i])) ?? 9 : 9
            let flags = ((fl ?? 0) >> (5 * i)) & 0x1F
            return SensorReading(index: i, score: score, flags: flags)
        }
        .filter { $0.index != 1 }   // đã bỏ cảm biến nhiệt độ đáy
    }

    var focusText: String? {
        switch top ?? 9 {
        case 0: return "Nhiệt độ nước"
        case 2: return "pH"
        case 3: return "TDS"
        default: return nil
        }
    }

    var etaText: String? {
        guard let eta = eta, eta < 9999 else { return nil }
        if eta < 60 { return "Dự báo chạm ngưỡng sau ~\(eta) phút" }
        let h = eta / 60, m = eta % 60
        return "Dự báo chạm ngưỡng sau ~\(h)h\(m > 0 ? "\(m)p" : "")"
    }

    var peakText: String? {
        guard let peak = peak, peak < 24 else { return nil }
        return "Ao thường biến động lúc ~\(peak)h"
    }
}

// MARK: - Lịch sử (Apps Script ?action=history)

struct HistoryResponse: Codable {
    var ok: Int?
    var items: [HistorySample]?
}

struct HistorySample: Codable, Identifiable {
    var t: Int?
    var tw: Int?
    var ph: Int?
    var tds: Int?
    var rn: Int?

    var id: Int { t ?? 0 }
    var date: Date { Date(timeIntervalSince1970: TimeInterval(t ?? 0)) }

    func value(for series: Series) -> Double? {
        switch series {
        case .temp: return tw.flatMap { $0 == -9999 ? nil : Double($0) / 100 }
        case .ph: return ph.flatMap { $0 == -9999 ? nil : Double($0) / 100 }
        case .tds: return tds.flatMap { $0 == -9999 ? nil : Double($0) }
        case .rain: return rn.map(Double.init)
        }
    }
}

enum Series: String, CaseIterable, Identifiable {
    case temp, ph, tds, rain
    var id: String { rawValue }

    var label: String {
        switch self {
        case .temp: return "Nhiệt độ"
        case .ph: return "pH"
        case .tds: return "TDS"
        case .rain: return "Mưa"
        }
    }
    var unit: String {
        switch self {
        case .temp: return "°C"
        case .ph: return ""
        case .tds: return "ppm"
        case .rain: return "%"
        }
    }
    var icon: String {
        switch self {
        case .temp: return "thermometer.medium"
        case .ph: return "drop.triangle.fill"
        case .tds: return "atom"
        case .rain: return "cloud.rain.fill"
        }
    }
    var tint: Color {
        switch self {
        case .temp: return Theme.coral
        case .ph: return Theme.aqua
        case .tds: return Theme.violet
        case .rain: return Theme.sky
        }
    }
}

// MARK: - Cảnh báo

struct AlertInfo: Identifiable {
    let bit: Int
    let title: String
    let detail: String
    let level: Level

    enum Level { case critical, warning, info }

    var id: Int { bit }
    var color: Color {
        switch level {
        case .critical: return Theme.red
        case .warning: return Theme.amber
        case .info: return Theme.sky
        }
    }
    var icon: String {
        switch level {
        case .critical: return "exclamationmark.octagon.fill"
        case .warning: return "exclamationmark.triangle.fill"
        case .info: return "info.circle.fill"
        }
    }

    static let all: [AlertInfo] = [
        .init(bit: 0, title: "pH thấp", detail: "pH dưới 6.5 — kiểm tra nước và vôi.", level: .critical),
        .init(bit: 1, title: "pH cao", detail: "pH trên 9.0 — tảo phát triển mạnh.", level: .critical),
        .init(bit: 2, title: "TDS cao", detail: "Chất hòa tan vượt 1000 ppm.", level: .critical),
        .init(bit: 3, title: "Nhiệt độ cao", detail: "Nhiệt độ nước trên 33°C.", level: .critical),
        .init(bit: 6, title: "Mưa lớn", detail: "Mưa nhiều — chú ý pH và độ mặn.", level: .warning),
        .init(bit: 7, title: "Sắp chạm ngưỡng pH", detail: "Xu hướng pH đang đi về ngưỡng an toàn.", level: .info),
        .init(bit: 8, title: "Sắp vượt ngưỡng TDS", detail: "TDS đang tăng nhanh.", level: .info),
        .init(bit: 9, title: "Sắp vượt ngưỡng nhiệt", detail: "Nhiệt độ nước đang tăng nhanh.", level: .info),
        .init(bit: 11, title: "Cảm biến có vấn đề", detail: "Xem độ tin cậy từng đầu đo bên dưới.", level: .warning),
        .init(bit: 12, title: "Pin phao yếu", detail: "Sạc hoặc thay pin cho phao A.", level: .warning),
        .init(bit: 13, title: "Biến động bất thường", detail: "Một chỉ số đang thay đổi mạnh.", level: .warning)
    ]
}

// MARK: - Độ tin cậy cảm biến

struct SensorReading: Identifiable {
    let index: Int
    let score: Int
    let flags: Int

    var id: Int { index }

    var name: String {
        switch index {
        case 0: return "Nhiệt độ nước"
        case 2: return "pH"
        case 3: return "TDS"
        default: return "Cảm biến"
        }
    }
    var icon: String {
        switch index {
        case 0: return "thermometer.medium"
        case 2: return "drop.triangle.fill"
        default: return "atom"
        }
    }
    var status: String {
        if score >= 8 { return "Tốt" }
        if score >= 5 { return "Theo dõi" }
        return "Cần vệ sinh"
    }
    var color: Color {
        if score >= 8 { return Theme.green }
        if score >= 5 { return Theme.amber }
        return Theme.red
    }
    var issues: [String] {
        let names = ["Ngoài dải đo", "Dữ liệu đứng", "Dao động mạnh", "Trôi số liệu", "Kiểm tra đầu đo"]
        return (0..<5).compactMap { flags & (1 << $0) != 0 ? names[$0] : nil }
    }
}
