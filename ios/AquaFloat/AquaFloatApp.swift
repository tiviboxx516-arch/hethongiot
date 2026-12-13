import SwiftUI

@main
struct AquaFloatApp: App {
    @StateObject private var store = Store()
    @StateObject private var ble = BLEManager()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
                .environmentObject(ble)
                .preferredColorScheme(.dark)
                .tint(Theme.aqua)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var store: Store

    var body: some View {
        TabView {
            OverviewView()
                .tabItem { Label("Tổng quan", systemImage: "gauge") }

            TrendsView()
                .tabItem { Label("Xu hướng", systemImage: "chart.bar.fill") }

            AlertsView()
                .tabItem { Label("Cảnh báo", systemImage: "bell.badge.fill") }

            DevicesView()
                .tabItem { Label("Thiết bị", systemImage: "antenna.radiowaves.left.and.right") }

            SettingsView()
                .tabItem { Label("Cài đặt", systemImage: "slider.horizontal.3") }
        }
        .task { store.start() }
    }
}
