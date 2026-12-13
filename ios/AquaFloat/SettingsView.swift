import SwiftUI

struct SettingsView: View {
    @EnvironmentObject var store: Store
    @State private var testing = false
    @State private var showGuide = false

    var body: some View {
        ZStack {
            AppBackground()
            ScrollView {
                VStack(spacing: 16) {
                    header
                    sourceCard
                    connectionCard
                    guideCard
                    aboutCard
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 30)
            }
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("CÀI ĐẶT")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .tracking(2.2)
                .foregroundStyle(Theme.aqua)
            Text("Nguồn dữ liệu")
                .font(.system(size: 24, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.text)
            Text("Chọn LAN tại nhà hoặc Google Sheet khi ở xa")
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(Theme.muted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var sourceCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                SectionTitle(text: "Chế độ xem", icon: "switch.2")
                HStack(spacing: 10) {
                    ForEach(SourceMode.allCases) { mode in
                        Button {
                            withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                                store.source = mode
                            }
                        } label: {
                            VStack(alignment: .leading, spacing: 5) {
                                HStack {
                                    Image(systemName: mode == .cloud ? "cloud.fill" : "wifi.router.fill")
                                        .font(.system(size: 14, weight: .semibold))
                                    Spacer()
                                    if store.source == mode {
                                        Image(systemName: "checkmark.circle.fill")
                                            .font(.system(size: 13))
                                    }
                                }
                                Text(mode.label)
                                    .font(.system(size: 14, weight: .bold, design: .rounded))
                                Text(mode.detail)
                                    .font(.system(size: 10, design: .rounded))
                                    .opacity(0.8)
                            }
                            .foregroundStyle(store.source == mode ? Color.black : Theme.text)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .fill(store.source == mode
                                          ? AnyShapeStyle(LinearGradient(colors: [Theme.aqua, Theme.sky],
                                                                         startPoint: .topLeading, endPoint: .bottomTrailing))
                                          : AnyShapeStyle(Color.white.opacity(0.05)))
                            )
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private var connectionCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 13) {
                SectionTitle(text: store.source == .cloud ? "Apps Script" : "Trạm B", icon: "link")

                if store.source == .local {
                    field("Địa chỉ trạm B", "phao.local", text: $store.host)
                    Text("Thường là phao.local khi iPhone cùng WiFi. Nếu không vào được, nhập IP hiện trên màn hình trạm B.")
                        .font(.system(size: 10, design: .rounded))
                        .foregroundStyle(Theme.muted)
                } else {
                    field("URL Apps Script (/exec)", "https://script.google.com/macros/s/…/exec", text: $store.cloudURL)
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Thiết bị")
                            .font(.system(size: 11, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.muted)
                        HStack(spacing: 8) {
                            deviceButton("A", label: "Phao A")
                            deviceButton("B", label: "Trạm B")
                        }
                    }
                }

                HStack(spacing: 10) {
                    Button {
                        testing = true
                        Task {
                            await store.refresh()
                            testing = false
                        }
                    } label: {
                        HStack(spacing: 7) {
                            if testing {
                                ProgressView().tint(.black).scaleEffect(0.7)
                            } else {
                                Image(systemName: "bolt.horizontal.circle.fill")
                            }
                            Text("Kiểm tra kết nối")
                        }
                        .font(.system(size: 12, weight: .bold, design: .rounded))
                        .foregroundStyle(.black)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(Theme.aqua, in: Capsule())
                    }
                    .buttonStyle(.plain)

                    StatusPill(text: store.statusText, color: store.statusColor)
                    Spacer(minLength: 0)
                }
            }
        }
    }

    private func deviceButton(_ id: String, label: String) -> some View {
        Button {
            store.device = id
        } label: {
            Text(label)
                .font(.system(size: 12, weight: .semibold, design: .rounded))
                .foregroundStyle(store.device == id ? Theme.aqua : Theme.muted)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(
                    Capsule().fill(store.device == id ? Theme.aqua.opacity(0.14) : Color.white.opacity(0.04))
                )
                .overlay(Capsule().stroke(store.device == id ? Theme.aqua.opacity(0.4) : Theme.hairline, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var guideCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                Button {
                    withAnimation(.easeInOut(duration: 0.2)) { showGuide.toggle() }
                } label: {
                    HStack {
                        SectionTitle(text: "Tạo Google Sheet trong 3 phút", icon: "doc.text.fill")
                        Image(systemName: showGuide ? "chevron.up" : "chevron.down")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(Theme.muted)
                    }
                }
                .buttonStyle(.plain)

                if showGuide {
                    VStack(alignment: .leading, spacing: 12) {
                        step(1, "Tạo Google Sheet mới, đặt tên tuỳ ý. Dán link vào cấu hình BLE của A và B.")
                        step(2, "Mở Tiện ích mở rộng → Apps Script, dán toàn bộ file cloud/apps-script.gs trong dự án.")
                        step(3, "Triển khai → Tuỳ chọn triển khai mới → Ứng dụng web → Quyền: Mọi người.")
                        step(4, "Copy URL kết thúc bằng /exec, dán vào đây và vào cấu hình BLE.")
                        Text("Firmware tự gửi bản tin lên Sheet; app đọc lại bằng action=latest và action=history.")
                            .font(.system(size: 10, design: .rounded))
                            .foregroundStyle(Theme.muted)
                    }
                    .padding(.top, 4)
                }
            }
        }
    }

    private func step(_ index: Int, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Text("\(index)")
                .font(.system(size: 11, weight: .bold, design: .rounded))
                .foregroundStyle(Theme.aqua)
                .frame(width: 22, height: 22)
                .background(Theme.aqua.opacity(0.13), in: Circle())
            Text(text)
                .font(.system(size: 11, design: .rounded))
                .foregroundStyle(Theme.text.opacity(0.9))
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var aboutCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 8) {
                SectionTitle(text: "Về ứng dụng", icon: "water.waves")
                Text("Aqua Float · phiên bản 1.1")
                    .font(.system(size: 13, weight: .semibold, design: .rounded))
                    .foregroundStyle(Theme.text)
                Text("Phao A đo pH, TDS, nhiệt độ nước, mưa, GPS và gửi LoRa về trạm B. Trạm B hiển thị, đẩy Google Sheet và điều khiển rơ le. Lịch sử trên app chỉ lưu trong RAM, dữ liệu dài hạn nằm trong Google Sheet.")
                    .font(.system(size: 11, design: .rounded))
                    .foregroundStyle(Theme.muted)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func field(_ title: String, _ placeholder: String, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.system(size: 11, weight: .semibold, design: .rounded))
                .foregroundStyle(Theme.muted)
            TextField(placeholder, text: text)
                .font(.system(size: 13, design: .rounded))
                .foregroundStyle(Theme.text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.URL)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(Color.black.opacity(0.22), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                        .stroke(Theme.hairline, lineWidth: 1)
                )
        }
    }
}
