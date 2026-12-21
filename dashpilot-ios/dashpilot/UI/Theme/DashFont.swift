import SwiftUI

/// Fixed design sizes that still follow Dynamic Type. At the default text
/// size the font is exactly `size`; larger or smaller text settings scale it
/// like the closest system text style (HIG: support Dynamic Type).
private struct DashFont: ViewModifier {
    @ScaledMetric private var size: CGFloat
    private let weight: Font.Weight
    private let design: Font.Design

    init(size: CGFloat, weight: Font.Weight, design: Font.Design, relativeTo style: Font.TextStyle?) {
        _size = ScaledMetric(wrappedValue: size, relativeTo: style ?? Self.style(for: size))
        self.weight = weight
        self.design = design
    }

    func body(content: Content) -> some View {
        content.font(.system(size: size, weight: weight, design: design))
    }

    /// The system text style whose default size is closest to `size`.
    static func style(for size: CGFloat) -> Font.TextStyle {
        switch size {
        case ..<12: return .caption2
        case ..<13: return .caption
        case ..<14: return .footnote
        case ..<16: return .subheadline
        case ..<17: return .callout
        case ..<19: return .body
        case ..<21: return .title3
        case ..<25: return .title2
        case ..<31: return .title
        default: return .largeTitle
        }
    }
}

extension View {
    /// `.font(.system(size:weight:design:))` that scales with Dynamic Type.
    func dashFont(_ size: CGFloat, weight: Font.Weight = .regular, design: Font.Design = .default,
                  relativeTo style: Font.TextStyle? = nil) -> some View {
        modifier(DashFont(size: size, weight: weight, design: design, relativeTo: style))
    }
}
