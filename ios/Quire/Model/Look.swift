import Foundation

/// How a page is cleaned up (spec/flow.md: the look, not "filter"). Auto picks one of the others
/// for each page by what is on it (spec/looks.md, Auto).
enum Look: String, Codable, CaseIterable, Identifiable, Sendable {
    case auto, colour, grey, bw

    var id: String { rawValue }

    var title: String {
        switch self {
        case .auto: String(localized: "Auto")
        case .colour: String(localized: "Colour")
        case .grey: String(localized: "Grey")
        case .bw: String(localized: "B&W")
        }
    }

    /// Auto with what it chose for a page: "Auto · B&W".
    static func autoTitle(_ chosen: Look) -> String { String(localized: "Auto · \(chosen.title)") }
}
