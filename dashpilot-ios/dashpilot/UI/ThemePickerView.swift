import SwiftUI

struct ThemePickerView: View {
    @AppStorage(DisplaySettings.keySelectedDashboardId) private var selectedDashboardId = ""

    var body: some View {
        ZStack {
            Color.dashBackground.ignoresSafeArea()
            ScrollView {
                DashboardGallery(selectedDashboardId: $selectedDashboardId)
                    .padding(.vertical, 24)
            }
        }
        .navigationTitle("Dashboard")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct DashboardGallery: View {
    @Environment(\.dashboardPreviewPresented) private var dashboardPreviewPresented
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Binding var selectedDashboardId: String
    @State private var focusedId = ""
    @State private var previewDashboard: DashboardConfig?

    private var effectiveSelectedId: String {
        dashboardById(selectedDashboardId)?.id ?? availableDashboards[0].id
    }

    private var focused: DashboardConfig {
        availableDashboards.first(where: { $0.id == focusedId }) ?? availableDashboards[0]
    }

    private var focusedIndex: Int {
        availableDashboards.firstIndex(where: { $0.id == focusedId }) ?? 0
    }

    private var visibleIndices: [Int] {
        let count = availableDashboards.count
        return [(focusedIndex + count - 1) % count, focusedIndex, (focusedIndex + 1) % count]
    }

    private func moveFocus(_ step: Int) {
        let count = availableDashboards.count
        withAnimation(carouselAnimation) {
            focusedId = availableDashboards[(focusedIndex + step + count) % count].id
        }
    }

    /// With Reduce Motion on, the cards change place without sliding.
    private var carouselAnimation: Animation? {
        reduceMotion ? nil : .spring(response: 0.35, dampingFraction: 0.85)
    }

    /// Side by side; stacked with accessibility text sizes, so the labels fit.
    private var buttonRow: AnyLayout {
        dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(spacing: 12))
            : AnyLayout(HStackLayout(spacing: 12))
    }

    private func showPreview(_ dashboard: DashboardConfig) {
        // Block live Autostart before presentation begins; release only after dismissal.
        dashboardPreviewPresented.wrappedValue = true
        previewDashboard = dashboard
    }

    var body: some View {
        VStack(spacing: 12) {
            GeometryReader { geometry in
                let cardWidth = min(geometry.size.width * 0.72, 480)
                ZStack {
                    ForEach(visibleIndices, id: \.self) { index in
                        let dashboard = availableDashboards[index]
                        let isFocused = index == focusedIndex
                        let direction: CGFloat = isFocused ? 0 : (index == visibleIndices[0] ? -1 : 1)
                        // Tapping a card only browses; the preview opens solely via the explicit
                        // Preview button so swiping through the gallery never launches it by accident.
                        Button {
                            if !isFocused {
                                moveFocus(Int(direction))
                            }
                        } label: {
                            ZStack {
                                Color.dashSurface
                                if let name = dashboard.screenshotName, UIImage(named: name) != nil {
                                    Image(name).resizable().scaledToFit()
                                } else {
                                    Text(dashboard.name).foregroundColor(.white)
                                }
                            }
                            .frame(width: cardWidth, height: cardWidth * 9 / 16)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                            .overlay {
                                RoundedRectangle(cornerRadius: 12)
                                    .stroke(.white.opacity(isFocused ? 1 : 0.35), lineWidth: 2)
                            }
                            .shadow(color: .black.opacity(0.5), radius: 12, y: 8)
                        }
                        .buttonStyle(.plain)
                        .scaleEffect(isFocused ? 1 : 0.82)
                        .opacity(isFocused ? 1 : 0.65)
                        .offset(x: direction * cardWidth * 0.43, y: isFocused ? 0 : 12)
                        .zIndex(isFocused ? 2 : 1)
                        .transition(.opacity)
                    }
                }
                .frame(width: geometry.size.width, height: geometry.size.height)
                .contentShape(Rectangle())
                .simultaneousGesture(
                    DragGesture(minimumDistance: 20).onEnded { value in
                        guard abs(value.translation.width) > 36,
                              abs(value.translation.width) > abs(value.translation.height) else { return }
                        moveFocus(value.translation.width < 0 ? 1 : -1)
                    }
                )
                .animation(carouselAnimation, value: focusedId)
                .clipped()
            }
            .frame(height: 200)
            // One adjustable element: swipe up or down to browse.
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Dashboard previews")
            .accessibilityValue(Text("\(focused.name), \(focusedIndex + 1) of \(availableDashboards.count)"))
            .accessibilityAddTraits(focused.id == effectiveSelectedId ? .isSelected : [])
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment: moveFocus(1)
                case .decrement: moveFocus(-1)
                @unknown default: break
                }
            }

            HStack {
                Text(focused.name)
                    .dashFont(16, weight: .semibold)
                    .foregroundColor(.white)
                Spacer()
                Text("\(focusedIndex + 1) of \(availableDashboards.count)")
                    .dashFont(13)
                    .foregroundColor(.dashTextMuted)
            }
            .padding(.horizontal, 24)
            // The carousel's value already reads the name and position.
            .accessibilityHidden(true)

            buttonRow {
                Button { showPreview(focused) } label: {
                    Text("Preview").frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
                Button {
                    selectedDashboardId = focused.id
                } label: {
                    Text(focused.id == effectiveSelectedId
                        ? LocalizedStringKey("Selected")
                        : LocalizedStringKey("Use dashboard"))
                        .frame(maxWidth: .infinity)
                        // Dark text on the accent fill; the disabled state keeps its gray.
                        .foregroundStyle(focused.id == effectiveSelectedId
                            ? AnyShapeStyle(.secondary) : AnyShapeStyle(Color.dashOnAccent))
                }
                .buttonStyle(.borderedProminent)
                .disabled(focused.id == effectiveSelectedId)
            }
            .tint(.dashAccent)
            .padding(.horizontal, 24)

            Text("Swipe left or right to browse. Preview uses simulated driving data.")
                .dashFont(13)
                .foregroundColor(.dashTextMuted)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 24)
        }
        .onAppear {
            if focusedId.isEmpty {
                focusedId = availableDashboards.first(where: { $0.id == effectiveSelectedId })?.id
                    ?? availableDashboards[0].id
            }
        }
        .fullScreenCover(item: $previewDashboard, onDismiss: {
            dashboardPreviewPresented.wrappedValue = false
        }) { dashboard in
            DashboardPreviewView(dashboard: dashboard)
        }
    }
}

private struct DashboardPreviewView: View {
    let dashboard: DashboardConfig
    @Environment(\.dismiss) private var dismiss
    @State private var previewConnection = ConnectionViewModel(controls: ControlsState())

    var body: some View {
        DashboardView(dashboardType: dashboard.type.rawValue, dashboardUrl: dashboard.url, isPreview: true)
            .environment(previewConnection)
            .overlay(alignment: .topTrailing) {
                Button("Close preview") { dismiss() }
                    .buttonStyle(.borderedProminent)
                    .tint(.black.opacity(0.75))
                    .padding(12)
            }
            .onAppear { previewConnection.connectDemo() }
            .onDisappear { previewConnection.disconnect() }
    }
}
