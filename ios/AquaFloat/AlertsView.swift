import SwiftUI

struct AlertsView: View {
    @EnvironmentObject var store: Store

    var body: some View {
        ZStack {
            AppBackground()
            ScrollView {
                VStack(spacing: 16) {
                    header
                    summary
                    if !store.alerts.isEmpty { alertList }
                    reliability
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 30)
            }
            .refreshable { await store.refresh() }
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("CẢNH BÁO")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .tracking(2.2)
                .foregroundStyle(Theme.aqua)
            Text("An toàn ao nuôi")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text(store.statusText)
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(store.statusColor)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var summary: some View {
        let alerts = store.alerts
        let critical = alerts.filter { $0.level == .critical }.count
        return GlassCard {
            HStack(spacing: 16) {
                ZStack {
                    Circle()
                        .fill((critical > 0 ? Theme.red : alerts.isEmpty ? Theme.green : Theme.amber).opacity(0.14))
                        .frame(width: 64, height: 64)
                    Image(systemName: critical > 0 ? "exclamationmark.octagon.fill"
                          : alerts.isEmpty ? "checkmark.shield.fill" : "exclamationmark.triangle.fill")
                        .font(.system(size: 26, weight: .semibold))
                        .foregroundStyle(critical > 0 ? Theme.red : alerts.isEmpty ? Theme.green : Theme.amber)
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(critical > 0 ? "Cần xử lý ngay" : alerts.isEmpty ? "Ao đang an toàn" : "Cần theo dõi")
                        .font(.system(size: 17, weight: .bold, design: .rounded))
                        .foregroundStyle(Theme.text)
                    Text(alerts.isEmpty
                         ? "Không có cảnh báo từ phao. Các chỉ số nằm trong ngưỡng an toàn."
                         : "\(alerts.count) cảnh báo, trong đó \(critical) mức nghiêm trọng.")
                        .font(.system(size: 12, design: .rounded))
                        .foregroundStyle(Theme.muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Spacer(minLength: 0)
            }
        }
    }

    private var alertList: some View {
        VStack(spacing: 10) {
            SectionTitle(text: "Chi tiết cảnh báo", icon: "list.bullet.rectangle")
            ForEach(store.alerts) { alert in
                GlassCard(padding: 14) {
                    HStack(alignment: .top, spacing: 12) {
                        Image(systemName: alert.icon)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(alert.color)
                            .frame(width: 34, height: 34)
                            .background(alert.color.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        VStack(alignment: .leading, spacing: 3) {
                            Text(alert.title)
                                .font(.system(size: 14, weight: .semibold, design: .rounded))
                                .foregroundStyle(Theme.text)
                            Text(alert.detail)
                                .font(.system(size: 12, design: .rounded))
                                .foregroundStyle(Theme.muted)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 0)
                    }
                }
            }
        }
    }

    private var reliability: some View {
        VStack(spacing: 10) {
            SectionTitle(text: "Độ tin cậy cảm biến", icon: "checkmark.seal")
            if store.sensors.isEmpty {
                GlassCard {
                    Text("Chưa có dữ liệu cảm biến.")
                        .font(.system(size: 12, design: .rounded))
                        .foregroundStyle(Theme.muted)
                }
            } else {
                ForEach(store.sensors) { sensor in
                    GlassCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 9) {
                            HStack {
                                Image(systemName: sensor.icon)
                                    .foregroundStyle(sensor.color)
                                Text(sensor.name)
                                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                                    .foregroundStyle(Theme.text)
                                Spacer()
                                Text(sensor.status)
                                    .font(.system(size: 11, weight: .semibold, design: .rounded))
                                    .foregroundStyle(sensor.color)
                            }
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(Color.white.opacity(0.07))
                                    Capsule()
                                        .fill(sensor.color)
                                        .frame(width: geo.size.width * CGFloat(sensor.score) / 9.0)
                                }
                            }
                            .frame(height: 6)
                            if !sensor.issues.isEmpty {
                                Text(sensor.issues.joined(separator: " · "))
                                    .font(.system(size: 10, design: .rounded))
                                    .foregroundStyle(Theme.amber)
                            }
                        }
                    }
                }
            }
            Text("Điểm 8–9: tốt · 5–7: theo dõi · dưới 5: vệ sinh hoặc hiệu chuẩn lại đầu đo.")
                .font(.system(size: 10, design: .rounded))
                .foregroundStyle(Theme.muted.opacity(0.8))
                .padding(.horizontal, 4)
        }
    }
}
