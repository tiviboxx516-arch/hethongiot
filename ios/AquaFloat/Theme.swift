import SwiftUI

enum Theme {
    static let bg = Color(hex: 0x04141C)
    static let bgDeep = Color(hex: 0x021018)
    static let surface = Color(hex: 0x0B2731)
    static let aqua = Color(hex: 0x35E3C6)
    static let sky = Color(hex: 0x55B8FF)
    static let violet = Color(hex: 0x9C8BFF)
    static let coral = Color(hex: 0xFF9A73)
    static let amber = Color(hex: 0xFFC65C)
    static let red = Color(hex: 0xFF6577)
    static let green = Color(hex: 0x51E39B)
    static let text = Color(hex: 0xEDF9F9)
    static let muted = Color(hex: 0x82A6B0)
    static let hairline = Color.white.opacity(0.08)
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            opacity: alpha
        )
    }
}

// MARK: - Nền chuyển động

struct AppBackground: View {
    @State private var drift = false

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [Theme.bgDeep, Theme.bg, Color(hex: 0x062A33)],
                startPoint: .top, endPoint: .bottom
            )

            Circle()
                .fill(Theme.aqua.opacity(0.20))
                .frame(width: 340, height: 340)
                .blur(radius: 90)
                .offset(x: drift ? 130 : -120, y: drift ? -260 : -180)

            Circle()
                .fill(Theme.sky.opacity(0.16))
                .frame(width: 300, height: 300)
                .blur(radius: 100)
                .offset(x: drift ? -140 : 120, y: drift ? 220 : 320)

            Circle()
                .fill(Theme.violet.opacity(0.10))
                .frame(width: 240, height: 240)
                .blur(radius: 90)
                .offset(x: drift ? 60 : -60, y: drift ? 60 : -40)
        }
        .ignoresSafeArea()
        .onAppear {
            withAnimation(.easeInOut(duration: 12).repeatForever(autoreverses: true)) {
                drift = true
            }
        }
    }
}

// MARK: - Thẻ kính

struct GlassCard<Content: View>: View {
    var padding: CGFloat
    let content: Content

    init(padding: CGFloat = 16, @ViewBuilder content: () -> Content) {
        self.padding = padding
        self.content = content()
    }

    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(.ultraThinMaterial)
                    .overlay(
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .fill(
                                LinearGradient(
                                    colors: [Color.white.opacity(0.07), Color.white.opacity(0.01)],
                                    startPoint: .topLeading, endPoint: .bottomTrailing
                                )
                            )
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 22, style: .continuous)
                            .stroke(
                                LinearGradient(
                                    colors: [Color.white.opacity(0.18), Color.white.opacity(0.03)],
                                    startPoint: .topLeading, endPoint: .bottomTrailing
                                ),
                                lineWidth: 1
                            )
                    )
            )
    }
}

struct SectionTitle: View {
    let text: String
    var icon: String?

    var body: some View {
        HStack(spacing: 8) {
            if let icon {
                Image(systemName: icon)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(Theme.aqua)
            }
            Text(text.uppercased())
                .font(.system(size: 12, weight: .semibold, design: .rounded))
                .tracking(1.4)
                .foregroundStyle(Theme.muted)
            Spacer()
        }
    }
}

struct StatusPill: View {
    let text: String
    let color: Color
    var icon: String?

    var body: some View {
        HStack(spacing: 6) {
            if let icon {
                Image(systemName: icon).font(.system(size: 10, weight: .bold))
            } else {
                Circle().fill(color).frame(width: 6, height: 6)
            }
            Text(text)
                .font(.system(size: 11, weight: .semibold, design: .rounded))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(color.opacity(0.14), in: Capsule())
        .overlay(Capsule().stroke(color.opacity(0.28), lineWidth: 1))
    }
}

// MARK: - Vòng đo

struct GaugeRing: View {
    let value: Double?
    let range: ClosedRange<Double>
    let tint: Color
    var size: CGFloat = 132
    var lineWidth: CGFloat = 12
    var text: String = ""
    var caption: String = ""

    private var progress: Double {
        guard let value else { return 0 }
        let clamped = min(max(value, range.lowerBound), range.upperBound)
        return (clamped - range.lowerBound) / (range.upperBound - range.lowerBound)
    }

    var body: some View {
        ZStack {
            Circle()
                .stroke(Color.white.opacity(0.07), lineWidth: lineWidth)
            Circle()
                .trim(from: 0, to: max(0.02, progress))
                .stroke(
                    AngularGradient(colors: [tint.opacity(0.35), tint, tint.opacity(0.75)], center: .center),
                    style: StrokeStyle(lineWidth: lineWidth, lineCap: .round)
                )
                .rotationEffect(.degrees(-90))
                .shadow(color: tint.opacity(0.45), radius: 8)
                .animation(.spring(response: 0.7, dampingFraction: 0.8), value: progress)

            VStack(spacing: 1) {
                Text(text)
                    .font(.system(size: size * 0.25, weight: .bold, design: .rounded))
                    .foregroundStyle(Theme.text)
                Text(caption)
                    .font(.system(size: 11, weight: .medium, design: .rounded))
                    .foregroundStyle(Theme.muted)
            }
        }
        .frame(width: size, height: size)
    }
}

// MARK: - Sóng nước

struct WaveShape: Shape {
    var phase: Double
    var amplitude: CGFloat = 6
    var baseline: CGFloat = 0.6

    var animatableData: Double {
        get { phase }
        set { phase = newValue }
    }

    func path(in rect: CGRect) -> Path {
        var path = Path()
        let y0 = rect.height * baseline
        path.move(to: CGPoint(x: rect.minX, y: y0))
        var x: CGFloat = 0
        while x <= rect.width {
            let relative = Double(x / max(rect.width, 1))
            let y = y0 + CGFloat(sin(relative * .pi * 2 + phase)) * amplitude
            path.addLine(to: CGPoint(x: x, y: y))
            x += 2
        }
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

struct AnimatedWaves: View {
    var tint: Color = Theme.aqua
    @State private var phase: Double = 0

    var body: some View {
        ZStack {
            WaveShape(phase: phase, amplitude: 5, baseline: 0.55)
                .fill(tint.opacity(0.10))
            WaveShape(phase: phase + .pi / 2, amplitude: 8, baseline: 0.68)
                .fill(tint.opacity(0.08))
        }
        .onAppear {
            withAnimation(.linear(duration: 9).repeatForever(autoreverses: false)) {
                phase = .pi * 2
            }
        }
    }
}

// MARK: - Tiện ích

func agoText(_ seconds: Int) -> String {
    if seconds < 60 { return "\(seconds) giây trước" }
    if seconds < 3600 { return "\(seconds / 60) phút trước" }
    return "\(seconds / 3600) giờ trước"
}

func number(_ value: Double?, digits: Int = 1, fallback: String = "—") -> String {
    guard let value else { return fallback }
    return String(format: "%.\(digits)f", value)
}
