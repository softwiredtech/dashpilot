import SwiftUI

struct DashboardSelectionView: View {

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// Two columns; one with accessibility text sizes, so names fit.
    private var columns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 16), count: dynamicTypeSize.isAccessibilitySize ? 1 : 2)
    }

    var body: some View {
        ZStack {
            Color(red: 0x0D / 255.0, green: 0x0D / 255.0, blue: 0x0D / 255.0)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                LazyVGrid(columns: columns, spacing: 16) {
                    ForEach(availableDashboards) { dashboard in
                        NavigationLink(value: AppRoute.dashboard(
                            type: dashboard.type.rawValue,
                            url: dashboard.url
                        )) {
                            DashboardCard(dashboard: dashboard)
                        }
                        .buttonStyle(.plain)
                        .simultaneousGesture(TapGesture().onEnded {
                            UserDefaults.standard.set(dashboard.id, forKey: DisplaySettings.keySelectedDashboardId)
                        })
                    }
                }
                .padding(.horizontal, 4)

                Spacer()
            }
            .padding(.horizontal, 32)
            .padding(.vertical, 48)
        }
        .navigationTitle("Dashboard")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct DashboardCard: View {

    let dashboard: DashboardConfig

    var body: some View {
        VStack(spacing: 0) {
            Color(white: 0.16)
                .aspectRatio(16.0 / 9.0, contentMode: .fit)
                .overlay {
                    if let name = dashboard.screenshotName, UIImage(named: name) != nil {
                        Image(name)
                            .resizable()
                            .scaledToFill()
                            .accessibilityHidden(true)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 12))

            Spacer().frame(height: 10)

            Text(dashboard.name)
                .foregroundColor(.white)
                .dashFont(14, weight: .medium)
        }
        .padding(12)
        .background(Color(white: 0.1))
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }
}
