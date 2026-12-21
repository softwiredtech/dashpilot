import SwiftUI

/// 36pt rounded-square icon chip used on stat cards and list rows (port of the
/// Android 36dp Box + 20dp Icon pattern). Grows with Dynamic Type like the
/// text next to it. Decorative: the row's text says what it is.
struct IconChip: View {
    let systemName: String
    var tint: Color = .white
    var background: Color = Color.white.opacity(0.08)

    @ScaledMetric(relativeTo: .body) private var side: CGFloat = 36

    var body: some View {
        Image(systemName: systemName)
            .dashFont(18, weight: .medium)
            .foregroundColor(tint)
            .frame(width: side, height: side)
            .background(background)
            .clipShape(RoundedRectangle(cornerRadius: 10))
            .accessibilityHidden(true)
    }
}
