import SwiftUI

struct TrendsView: View {
    @EnvironmentObject var store: Store
    @State private var series: Series = .temp

    private var points: [(Date, Double)] {
        store.history.compactMap { sample in
            guard let value = sample.value(for: series) else { return nil }
            return (sample.date, value)
        }
    }

    private var latest: Double? { points.last?.1 }
    private var minimum: Double? { points.map { $0.1 }.min() }
    private var maximum: Double? { points.map { $0.1 }.max() }
    private var average: Double? {
        guard !points.isEmpty else { return nil }
        return points.map { $0.1 }.reduce(0, +) / Double(points.count)
    }

    var body: some View {
        ZStack {
            AppBackground()
            ScrollView {
                VStack(spacing: 16) {
                    header
                    picker
                    chartCard
                    statsCard
                    hintCard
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
            Text("XU HƯỚNG")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .tracking(2.2)
                .foregroundStyle(Theme.aqua)
            Text("Diễn biến ao nuôi")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text(store.sourceText)
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var picker: some View {
        HStack(spacing: 8) {
            ForEach(Series.allCases) { item in
                Button {
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                        series = item
                    }
                } label: {
                    VStack(spacing: 5) {
                        Image(systemName: item.icon)
                            .font(.system(size: 13, weight: .semibold))
                        Text(item.label)
                            .font(.system(size: 10, weight: .semibold, design: .rounded))
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .foregroundStyle(series == item ? Color.black : Theme.muted)
                    .background(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(series == item ? item.tint : Color.white.opacity(0.04))
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var chartCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(series.label)
                            .font(.system(size: 13, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.muted)
                        HStack(alignment: .lastTextBaseline, spacing: 4) {
                            Text(number(latest, digits: series == .tds || series == .rain ? 0 : 2))
                                .font(.system(size: 34, weight: .bold, design: .rounded))
                                .foregroundStyle(Theme.text)
                            Text(series.unit)
                                .font(.system(size: 12, weight: .medium, design: .rounded))
                                .foregroundStyle(Theme.muted)
                        }
                    }
                    Spacer()
                    StatusPill(text: "\(points.count) điểm", color: series.tint, icon: "antenna.radiowaves.left.and.right")
                }

                if points.count < 2 {
                    VStack(spacing: 10) {
                        Image(systemName: "chart.bar.fill")
                            .font(.system(size: 32, weight: .light))
                            .foregroundStyle(Theme.muted)
                        Text("Chưa đủ dữ liệu để vẽ")
                            .font(.system(size: 13, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.text)
                        Text(store.source == .cloud
                             ? "Google Sheet sẽ có dữ liệu sau vài bản tin."
                             : "Bật chế độ Google Sheet để xem lịch sử nhiều ngày.")
                            .font(.system(size: 11, design: .rounded))
                            .multilineTextAlignment(.center)
                            .foregroundStyle(Theme.muted)
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 200)
                } else {
                    TrendChart(points: points, tint: series.tint)
                    HStack {
                        Text(points.first?.0.formatted(date: .omitted, time: .shortened) ?? "")
                        Spacer()
                        Text(points.last?.0.formatted(date: .omitted, time: .shortened) ?? "")
                    }
                    .font(.system(size: 9, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.muted.opacity(0.7))
                }
            }
        }
    }

    private var statsCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(text: "Thống kê", icon: "chart.bar.fill")
                HStack(spacing: 0) {
                    stat("Thấp nhất", minimum)
                    Divider().frame(height: 34).overlay(Theme.hairline)
                    stat("Trung bình", average)
                    Divider().frame(height: 34).overlay(Theme.hairline)
                    stat("Cao nhất", maximum)
                }
            }
        }
    }

    private func stat(_ title: String, _ value: Double?) -> some View {
        VStack(spacing: 4) {
            Text(number(value, digits: series == .tds || series == .rain ? 0 : 2))
                .font(.system(size: 16, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text(title)
                .font(.system(size: 10, weight: .medium, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .frame(maxWidth: .infinity)
    }

    private var hintCard: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "server.rack")
                .foregroundStyle(Theme.sky)
            Text("Lịch sử dài hạn nằm trong Google Sheet. Nhập URL Apps Script ở Cài đặt rồi chọn nguồn “Google Sheet”.")
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .padding(.horizontal, 4)
    }
}

// MARK: - Biểu đồ tự vẽ (nhẹ, không cần thư viện)

struct TrendChart: View {
    let points: [(Date, Double)]
    let tint: Color

    var body: some View {
        GeometryReader { geo in
            let width = geo.size.width
            let height = geo.size.height
            let values = points.map { $0.1 }
            let low = values.min() ?? 0
            let high = values.max() ?? 1
            let pad = max((high - low) * 0.18, 0.01)
            let minY = low - pad
            let maxY = high + pad
            let range = max(maxY - minY, 0.0001)
            let step = width / CGFloat(max(points.count - 1, 1))

            let coords: [CGPoint] = points.enumerated().map { index, point in
                let x = CGFloat(index) * step
                let ratio = (point.1 - minY) / range
                return CGPoint(x: x, y: height - CGFloat(ratio) * height)
            }

            ZStack {
                ForEach(0..<4) { row in
                    Path { path in
                        let y = height * CGFloat(row) / 3
                        path.move(to: CGPoint(x: 0, y: y))
                        path.addLine(to: CGPoint(x: width, y: y))
                    }
                    .stroke(Color.white.opacity(0.05), lineWidth: 1)
                }

                Path { path in
                    guard let first = coords.first else { return }
                    path.move(to: first)
                    for point in coords.dropFirst() { path.addLine(to: point) }
                    if let last = coords.last {
                        path.addLine(to: CGPoint(x: last.x, y: height))
                        path.addLine(to: CGPoint(x: first.x, y: height))
                        path.closeSubpath()
                    }
                }
                .fill(
                    LinearGradient(
                        colors: [tint.opacity(0.30), tint.opacity(0.01)],
                        startPoint: .top, endPoint: .bottom
                    )
                )

                Path { path in
                    guard let first = coords.first else { return }
                    path.move(to: first)
                    for point in coords.dropFirst() { path.addLine(to: point) }
                }
                .stroke(tint, style: StrokeStyle(lineWidth: 2.4, lineCap: .round, lineJoin: .round))
                .shadow(color: tint.opacity(0.5), radius: 6)

                if let last = coords.last {
                    Circle()
                        .fill(tint)
                        .frame(width: 7, height: 7)
                        .overlay(Circle().stroke(Color.black.opacity(0.4), lineWidth: 1))
                        .position(last)
                }
            }
        }
        .frame(height: 200)
    }
}
