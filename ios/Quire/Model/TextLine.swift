import CoreGraphics

/// A line of text read on a page. The box is in fractions of the page (0…1), with the origin at
/// the top left, so `box.minY` is the top of the line and `box.height` its height.
struct TextLine: Codable, Hashable, Sendable {
    var text: String
    var box: CGRect
}
