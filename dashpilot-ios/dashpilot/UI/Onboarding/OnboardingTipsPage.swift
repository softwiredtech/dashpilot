import SwiftUI

/// Second onboarding page: static tips + "Get started" CTA (port of the
/// Android `TipsPage`).
struct OnboardingTipsPage: View {

    let onAdvance: () -> Void

    var body: some View {
        OnboardingPageScaffold(
            title: "One more thing",
            subtitle: "You can pair additional devices and install firmware updates anytime from Settings."
        ) {
            EmptyView()
        } extra: {
            VStack(spacing: 8) {
                TipRow(systemImage: "ipad.and.iphone", text: "Pair more DashKit devices")
                TipRow(systemImage: "arrow.down.circle", text: "Check for firmware updates")
            }
        } cta: {
            OnboardingPrimaryButton(
                label: "Get started",
                systemImage: "checkmark.circle",
                action: onAdvance
            )
        }
    }
}

private struct TipRow: View {
    let systemImage: String
    let text: LocalizedStringKey

    /// Icon tile grows with the icon at larger text sizes.
    @ScaledMetric(relativeTo: .caption) private var tileSide: CGFloat = 24

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: OnboardingStyle.radiusSmall)
                    .fill(OnboardingStyle.accent.opacity(0.15))
                Image(systemName: systemImage)
                    .dashFont(12)
                    .foregroundColor(OnboardingStyle.accent)
            }
            .frame(width: tileSide, height: tileSide)
            .accessibilityHidden(true)

            Text(text)
                .foregroundColor(OnboardingStyle.textPrimary)
                .dashFont(OnboardingStyle.bodySize)

            Spacer()
        }
        .padding(12)
        .background(OnboardingStyle.surface)
        .clipShape(RoundedRectangle(cornerRadius: OnboardingStyle.radiusSmall))
    }
}
