import Foundation
import SwiftUI

enum SourceMode: String, CaseIterable, Identifiable {
    case local
    case cloud

    var id: String { rawValue }
    var label: String {
        switch self {
        case .local: return "LAN"
        case .cloud: return "Google Sheet"
        }
    }
    var detail: String {
        switch self {
        case .local: return "Cùng WiFi / RJ45 với trạm B"
        case .cloud: return "Xem từ xa qua Apps Script"
        }
    }
}

@MainActor
final class Store: ObservableObject {
    @Published var snap: Snapshot?
    @Published var history: [HistorySample] = []
    @Published var statusText = "Đang kết nối…"
    @Published var statusColor: Color = Theme.muted
    @Published var lastUpdate: Date?
    @Published var usedEndpoint = ""

    @Published var source: SourceMode {
        didSet {
            defaults.set(source.rawValue, forKey: "source")
            history = []
            restart()
        }
    }
    @Published var host: String {
        didSet { defaults.set(host, forKey: "host") }
    }
    @Published var cloudURL: String {
        didSet { defaults.set(cloudURL, forKey: "cloud") }
    }
    @Published var device: String {
        didSet {
            defaults.set(device, forKey: "device")
            restart()
        }
    }

    private var task: Task<Void, Never>?
    private var busy = false
    private var tick = 0
    private var localHistory: [HistorySample] = []
    private let defaults = UserDefaults.standard

    init() {
        source = SourceMode(rawValue: defaults.string(forKey: "source") ?? "") ?? .local
        host = defaults.string(forKey: "host") ?? "phao.local"
        cloudURL = defaults.string(forKey: "cloud") ?? ""
        device = defaults.string(forKey: "device") ?? "A"
    }

    // MARK: - Vòng quét dữ liệu

    func start() {
        restart()
    }

    private func restart() {
        task?.cancel()
        task = Task { [weak self] in
            while !Task.isCancelled {
                await self?.refresh()
                let seconds: UInt64 = (self?.source == .cloud) ? 15 : 4
                try? await Task.sleep(nanoseconds: seconds * 1_000_000_000)
            }
        }
    }

    func refresh() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }

        let points = endpoints()
        guard !points.isEmpty else {
            statusText = source == .cloud ? "Chưa có URL Apps Script" : "Chưa có địa chỉ trạm B"
            statusColor = Theme.amber
            return
        }

        for endpoint in points {
            do {
                let fresh: Snapshot = try await ApiClient.get(endpoint)
                snap = fresh
                usedEndpoint = endpoint
                lastUpdate = Date()
                statusColor = fresh.isStale ? Theme.amber : Theme.green
                statusText = fresh.isStale ? "Dữ liệu cũ \(agoText(fresh.ageSeconds))" : "Đã kết nối"
                tick += 1
                appendLocal(fresh)
                if source == .cloud && (tick == 1 || tick % 5 == 0) {
                    await loadCloudHistory()
                } else if source == .local {
                    history = localHistory
                }
                return
            } catch {
                continue
            }
        }

        statusText = "Mất kết nối"
        statusColor = Theme.red
    }

    private func appendLocal(_ snap: Snapshot) {
        guard snap.tw != nil || snap.ph != nil else { return }
        let sample = HistorySample(
            t: Int(Date().timeIntervalSince1970),
            tw: snap.tw,
            ph: snap.ph,
            tds: snap.tds,
            rn: snap.rn
        )
        if localHistory.last?.t == sample.t { return }
        localHistory.append(sample)
        if localHistory.count > 288 { localHistory.removeFirst(localHistory.count - 288) }
        if source == .local { history = localHistory }
    }

    private func loadCloudHistory() async {
        guard let url = cloudHistoryURL else { return }
        do {
            let response: HistoryResponse = try await ApiClient.get(url, timeout: 12)
            history = response.items ?? []
        } catch {
            // giữ lịch sử cũ, không làm hỏng màn hình
        }
    }

    // MARK: - URL

    private var cloudBase: String {
        var base = cloudURL.trimmingCharacters(in: .whitespacesAndNewlines)
        if base.isEmpty { return "" }
        if !base.lowercased().hasPrefix("http") { base = "https://" + base }
        if base.hasSuffix("/") { base.removeLast() }
        return base
    }

    private var cloudHistoryURL: String? {
        guard !cloudBase.isEmpty else { return nil }
        let sep = cloudBase.contains("?") ? "&" : "?"
        return cloudBase + sep + "action=history&device=" + device + "&n=120"
    }

    private func endpoints() -> [String] {
        if source == .cloud {
            let base = cloudBase
            guard !base.isEmpty else { return [] }
            return [base + (base.contains("?") ? "&" : "?") + "action=latest&device=" + device]
        }

        var hosts: [String] = []
        let typed = host.trimmingCharacters(in: .whitespacesAndNewlines)
        if !typed.isEmpty { hosts.append(typed) }
        for fallback in ["phao.local", "aqua-b.local", "192.168.4.1"] where !hosts.contains(fallback) {
            hosts.append(fallback)
        }
        return hosts.map { h in
            let base = h.hasPrefix("http") ? h : "http://\(h)"
            return "\(base)/api"
        }
    }

    // MARK: - Tiện ích

    var hasData: Bool { snap != nil }
    var alerts: [AlertInfo] { snap?.alerts ?? [] }
    var sensors: [SensorReading] { snap?.sensors ?? [] }

    var sourceText: String {
        if source == .cloud { return "Google Sheet · \(device)" }
        let clean = usedEndpoint.replacingOccurrences(of: "http://", with: "")
        return clean.isEmpty ? "LAN" : "LAN · \(clean)"
    }

    var onlineText: String {
        guard let snap else { return "Chưa có dữ liệu" }
        return snap.isStale ? "Mất tín hiệu" : "Đang hoạt động"
    }
}
