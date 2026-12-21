import SwiftUI

/// The Soft design (design/2026-12-21-open-scanner-design-soft.html): grey ground, white rounded
/// cards, one teal. The colours are in Assets.xcassets, each with its dark-mode value.
extension Color {
    static let ground = Color("Ground")
    static let card = Color("Card")
    static let ink = Color("Ink")
    static let secondaryInk = Color("Secondary")
    static let line = Color("Line")
    static let teal = Color("Teal")
    static let tealPressed = Color("TealPressed")
    static let tealLight = Color("TealLight")
    /// Text and icons on teal: white, and dark on the brighter teal of dark mode.
    static let onTeal = Color("OnTeal")
    static let amberGround = Color("AmberGround")
    static let amberInk = Color("AmberInk")
    static let danger = Color("Red")
    /// The ground of the camera and the page editing screens, always dark.
    static let darkGround = Color(red: 0.11, green: 0.11, blue: 0.118)
}

extension Font {
    /// Titles: the heaviest system font, rounded (Manrope in the design is not on the phone). They
    /// grow with the text size of the phone.
    static let largeTitleSoft = Font.system(.largeTitle, design: .rounded, weight: .heavy)
    static let titleSoft = Font.system(.title2, design: .rounded, weight: .heavy)
}

/// The width of the content on an iPad: a centred column.
let contentMaxWidth: CGFloat = 720

/// A white rounded card on the grey ground.
struct Card<Content: View>: View {
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) { content }
            .background(Color.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// The big teal button (Save, Start scanning).
struct PrimaryButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.bold))
            .multilineTextAlignment(.center)
            .foregroundStyle(Color.onTeal)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 54)
            // The shadow is the button's, not the label's: on the label it glows around the letters.
            .background {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(configuration.isPressed ? Color.tealPressed : Color.teal)
                    .shadow(color: Color.teal.opacity(0.25), radius: 10, y: 4)
            }
            .opacity(enabled ? 1 : 0.5)
    }
}

/// The white button beside a primary one (Done).
struct SecondaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.body.weight(.semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(Color.ink)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, minHeight: 54)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .opacity(configuration.isPressed ? 0.6 : 1)
    }
}

/// A round light-teal well with an icon, at the start of a row.
struct IconWell: View {
    var symbol: String
    var tint: Color = .teal

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 15, weight: .medium))
            .foregroundStyle(tint)
            .frame(width: 32, height: 32)
            .background(Color.tealLight, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }
}

/// The amber note that something waits.
struct AmberBanner: View {
    var title: String
    var detail: String
    var symbol = "icloud.slash"
    /// An upload is being tried: a spinner in place of the symbol.
    var trying = false

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            if trying {
                ProgressView().tint(Color.amberInk)
            } else {
                Image(systemName: symbol).font(.system(size: 17, weight: .medium))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold))
                Text(detail).font(.footnote)
            }
            Spacer(minLength: 0)
        }
        .foregroundStyle(Color.amberInk)
        .padding(14)
        .background(Color.amberGround, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

/// A divider inside a card, from the text on.
struct RowDivider: View {
    var inset: CGFloat = 16

    var body: some View {
        Rectangle().fill(Color.line).frame(height: 0.5).padding(.leading, inset)
    }
}

/// A round button with a symbol, on the dark screens. It looks 36 points large, and a finger
/// hits it in 44.
struct RoundIconButton: View {
    var symbol: String
    var label: String
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 36, height: 36)
                .background(.white.opacity(0.14), in: Circle())
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel(label)
        .accessibilityShowsLargeContentViewer { Label(label, systemImage: symbol) }
    }
}

extension View {
    /// The screen's content in a column that is not wider than an iPad's reading width.
    func centredColumn() -> some View {
        frame(maxWidth: contentMaxWidth).frame(maxWidth: .infinity)
    }
}
