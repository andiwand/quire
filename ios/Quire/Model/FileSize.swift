import Foundation

/// How large the PDF is (spec/pdf.md): the long side of a page and the quality of its JPEG. B&W
/// pages are 1-bit images at any size.
enum FileSize: String, Codable, CaseIterable, Identifiable, Sendable {
    case small, standard, best

    var id: String { rawValue }

    var title: String {
        switch self {
        case .small: String(localized: "Small")
        case .standard: String(localized: "Standard")
        case .best: String(localized: "Best")
        }
    }

    /// Pixels on the long side of a page: 200 dpi for A4 when small, else 300 dpi.
    var maxSide: Int {
        switch self {
        case .small: 1654
        case .standard, .best: 2480
        }
    }

    /// The quality of the JPEG of a Colour or Grey page.
    var jpegQuality: Double {
        switch self {
        case .small: 0.6
        case .standard: 0.7
        case .best: 0.9
        }
    }
}
