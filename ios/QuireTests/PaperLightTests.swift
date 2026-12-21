import XCTest

@testable import Quire

/// A page drawn in the test: white paper with lines of ink, a blue picture and a yellow mark, lit
/// by different lights. After evening, the paper is white and the pages look the same
/// (the same page as PaperLightTest.kt on Android).
final class PaperLightTests: XCTestCase {
    private let width = 360
    private let height = 512

    /// What the page is, without light.
    private func paper(_ x: Int, _ y: Int) -> [Float] {
        if (30...170).contains(x) && (300...460).contains(y) { return [0.1, 0.2, 0.55] }
        if (230...330).contains(x) && (320...340).contains(y) { return [0.95, 0.9, 0.3] }
        if (40...260).contains(y) && (30...330).contains(x) && y % 12 < 3 { return [0.08, 0.08, 0.1] }
        return [0.9, 0.9, 0.9]
    }

    private func photo(_ light: (Float, Float) -> [Float]) -> [Float] {
        var rgb = [Float](repeating: 0, count: width * height * 3)
        for y in 0..<height {
            for x in 0..<width {
                let p = paper(x, y)
                let l = light(Float(x) / Float(width), Float(y) / Float(height))
                for k in 0..<3 { rgb[(y * width + x) * 3 + k] = min(max(p[k] * l[k], 0), 1) }
            }
        }
        return rgb
    }

    private func even(_ rgb: [Float]) -> [Float] {
        let light = PaperLight(rgb: rgb, width: width, height: height)
        var out = rgb
        for y in 0..<height {
            for x in 0..<width {
                for k in 0..<3 {
                    let i = (y * width + x) * 3 + k
                    out[i] = light.even(rgb[i], x: (Float(x) + 0.5) / Float(width), y: (Float(y) + 0.5) / Float(height), k: k)
                }
            }
        }
        return out
    }

    /// Warm lamp light from the left, darker to the right, with a shadow at the bottom.
    static func lamp(_ x: Float, _ y: Float) -> [Float] {
        let bright = (1 - 0.45 * x) * (y > 0.85 ? 0.65 : 1)
        return [1 * bright, 0.82 * bright, 0.58 * bright]
    }

    /// Cool, even daylight.
    static func daylight(_ x: Float, _ y: Float) -> [Float] { [0.8, 0.86, 0.95] }

    private func at(_ rgb: [Float], _ x: Int, _ y: Int) -> [Float] { (0..<3).map { rgb[(y * width + x) * 3 + $0] } }

    func testThePaperIsWhiteEverywhere() {
        let out = even(photo(Self.lamp))
        for (x, y) in [(10, 10), (350, 10), (350, 290), (200, 480), (10, 500)] {
            let p = at(out, x, y)
            XCTAssertTrue(p.allSatisfy { $0 > 0.95 }, "paper at \(x),\(y): \(p)")
        }
    }

    func testInkStaysBlack() {
        let out = even(photo(Self.lamp))
        for (x, y) in [(40, 48), (320, 48), (180, 252)] {
            let p = at(out, x, y)
            XCTAssertTrue(p.allSatisfy { $0 < 0.25 }, "ink at \(x),\(y): \(p)")
        }
    }

    func testColourIsKept() {
        let out = even(photo(Self.lamp))
        let blue = at(out, 100, 380)
        XCTAssertTrue(blue[2] > blue[0] + 0.25 && blue[2] < 0.8, "blue: \(blue)")
        let yellow = at(out, 280, 330)
        XCTAssertTrue(yellow[0] > 0.85 && yellow[2] < 0.5, "yellow: \(yellow)")
    }

    func testPagesUnderDifferentLightLookTheSame() {
        let warm = even(photo(Self.lamp))
        let cool = even(photo(Self.daylight))
        let difference = zip(warm, cool).reduce(0) { $0 + abs($1.0 - $1.1) } / Float(warm.count)
        XCTAssertEqual(difference, 0, accuracy: 0.03)
    }
}
