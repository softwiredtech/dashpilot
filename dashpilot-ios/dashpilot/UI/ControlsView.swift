import SwiftUI

struct ControlsView: View {
    var isRoot = false
    @Environment(ConnectionViewModel.self) var connectionVM

    @AppStorage("pinned_control_id") var pinnedControlId: String = ""
    @State private var selectedTab = 0
    @State private var expandedCategories: Set<ControlCategory> = []

    private var isConnected: Bool {
        connectionVM.bleManager != nil && connectionVM.connectionStatus == .connected
    }

    private var controlsEnabled: Bool {
        #if DEBUG
        return true
        #else
        return isConnected
        #endif
    }

    var body: some View {
        ZStack {
            Color.dashBackground
                .ignoresSafeArea()

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    SegmentedSelector(
                        options: ["Controls", "Multi-touch"],
                        selection: $selectedTab,
                        background: .dashSurface
                    )
                    Spacer().frame(height: 24)

                    if selectedTab == 0 {
                        controlsTab
                    } else {
                        MultiTouchSection()
                    }
                }
                .padding(DashMetrics.screenPadding)
            }
            .overlay(alignment: .bottom) {
                CommandErrorBanner()
                    .padding(.horizontal, DashMetrics.screenPadding)
                    .padding(.bottom, 12)
                    .animation(.easeInOut(duration: 0.2), value: CommandFeedback.shared.errorMessage)
            }
        }
        .navigationTitle("Commands")
        .toolbarTitleDisplayMode(isRoot ? .inlineLarge : .inline)
    }

    private var controlsTab: some View {
        VStack(spacing: 0) {
            if !isConnected {
                Text("Connect to DashKit to send commands")
                    .foregroundColor(.dashTextMuted)
                    .dashFont(13)
                    .frame(maxWidth: .infinity)
                    .multilineTextAlignment(.center)
                Spacer().frame(height: 16)
            }

            VStack(spacing: 12) {
                ForEach(ControlCategory.allCases) { category in
                    categorySection(category)
                }
                HomeAssistantSection()
            }

            Spacer().frame(height: 20)
            Text("Tip: long-press a control to pin it to Drive")
                .foregroundColor(.dashTextMuted)
                .dashFont(12)
                .frame(maxWidth: .infinity)
                .multilineTextAlignment(.center)
        }
    }

    /// The regen row pins the cycle control, which shows the current limit on
    /// the Drive screen. A long press anywhere on the row pins or unpins it,
    /// and wins over the segment under the finger, so that one isn't selected.
    private var regenLimitRow: some View {
        let pinned = pinnedControlId == regenLimitCycleControlId
        return RegenLimitRow()
            .overlay(alignment: .topTrailing) {
                if pinned {
                    Image(systemName: "pin.fill")
                        .dashFont(12)
                        .foregroundColor(.white)
                        .padding(.top, 8)
                        .padding(.trailing, 10)
                        .accessibilityLabel("Pinned")
                }
            }
            .highPriorityGesture(
                LongPressGesture().onEnded { _ in togglePin(regenLimitCycleControlId) }
            )
            .accessibilityAction(named: pinned ? "Unpin from Drive" : "Pin to Drive") {
                togglePin(regenLimitCycleControlId)
            }
    }

    private func togglePin(_ id: String) {
        pinnedControlId = (pinnedControlId == id) ? "" : id
        // Pinning has no other confirmation.
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }

    private func categorySection(_ category: ControlCategory) -> some View {
        let controls = vehicleControls.filter { $0.category == category && $0.showInControls }
        // The regen limit row also counts as an item in Driving.
        let itemCount = controls.count + (category == .driving ? 1 : 0)
        return DisclosureGroup(isExpanded: Binding(
            get: { expandedCategories.contains(category) },
            set: { expanded in
                if expanded { expandedCategories.insert(category) }
                else { expandedCategories.remove(category) }
            }
        )) {
            VStack(spacing: 10) {
                if category == .driving {
                    regenLimitRow
                }
                ForEach(controls) { control in
                    ControlActionButton(
                        action: control,
                        pinned: control.id == pinnedControlId,
                        enabled: controlsEnabled,
                        onTap: { control.perform(connectionVM.bleManager) },
                        onTogglePin: { togglePin(control.id) }
                    )
                }
            }
            .padding(.top, 12)
        } label: {
            HStack(spacing: 12) {
                Image(systemName: category.icon)
                    .foregroundColor(.dashAccent)
                    .frame(width: 24)
                    .accessibilityHidden(true)
                Text(category.title)
                    .dashFont(16, weight: .semibold)
                    .foregroundColor(.white)
                Spacer()
                Text(itemCount, format: .number)
                    .dashFont(13)
                    .foregroundColor(.dashTextMuted)
            }
            .frame(minHeight: 32)
            // "Doors, 4 controls"; the group adds expanded or collapsed.
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("\(Text(category.title)), \(itemCount) controls"))
        }
        .tint(.dashAccent)
        .padding(16)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .animation(.easeInOut(duration: 0.2), value: expandedCategories)
    }
}
