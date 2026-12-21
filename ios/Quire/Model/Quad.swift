import CoreGraphics

/// The four corners of a page in an image, as fractions of the image (0…1), with the origin at the
/// top left of the image as it is shown (after its EXIF orientation).
struct Quad: Codable, Hashable, Sendable {
    var topLeft: CGPoint
    var topRight: CGPoint
    var bottomRight: CGPoint
    var bottomLeft: CGPoint

    /// The whole image.
    static let whole = Quad(
        topLeft: CGPoint(x: 0, y: 0), topRight: CGPoint(x: 1, y: 0),
        bottomRight: CGPoint(x: 1, y: 1), bottomLeft: CGPoint(x: 0, y: 1))

    var points: [CGPoint] {
        get { [topLeft, topRight, bottomRight, bottomLeft] }
        set { (topLeft, topRight, bottomRight, bottomLeft) = (newValue[0], newValue[1], newValue[2], newValue[3]) }
    }

    /// The area as a fraction of the image (the shoelace formula).
    var area: Double {
        let p = points
        var sum = 0.0
        for i in 0..<4 {
            let a = p[i], b = p[(i + 1) % 4]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2
    }

    static func == (a: Quad, b: Quad) -> Bool { a.points == b.points }

    func hash(into hasher: inout Hasher) {
        for point in points {
            hasher.combine(point.x)
            hasher.combine(point.y)
        }
    }
}
