import Foundation

/// How a page is cleaned up (spec/flow.md: the look, not "filter").
enum Look: String, Codable, CaseIterable, Identifiable, Sendable {
    case colour, grey, bw

    var id: String { rawValue }

    var title: String {
        switch self {
        case .colour: String(localized: "Colour")
        case .grey: String(localized: "Grey")
        case .bw: String(localized: "B&W")
        }
    }
}
