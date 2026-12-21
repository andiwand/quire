import XCTest

@testable import Quire

/// Pages drawn in the test (spec/quality.md), the same as PageQualityTest.kt on Android: lines of
/// text, sharp and blurred with a Gaussian of sigma 3 px at 1000 px; the same page taken again
/// (moved, turned, under other light, with noise) and different pages for the print.
final class PageQualityTests: XCTestCase {
    private let width = 707
    private let height = 1000

    /// A small random generator, the same as in the Android test.
    private struct Seeded {
        var state: UInt64
        mutating func next(_ low: Int, _ high: Int) -> Int {
            state = state &* 6364136223846793005 &+ 1442695040888963407
            return low + Int((state >> 33) % UInt64(high - low + 1))
        }
    }

    /// A page: paper at 235, a title of thick letters, then up to `lines` lines of words (letters of
    /// strokes 2 px wide, 14 px high) in ink at 40. `picture` 1 puts a flat picture (grey 90) in the
    /// lower part, 2 in the upper part, instead of the text there. `seed` picks the words.
    private func page(seed: UInt64, picture: Int = 0, lines: Int = 100) -> [Float] {
        var random = Seeded(state: seed)
        var grey = [Float](repeating: 235, count: width * height)
        func box(_ x0: Int, _ y0: Int, _ x1: Int, _ y1: Int, _ value: Float) {
            for y in max(0, y0)..<min(height, y1) {
                for x in max(0, x0)..<min(width, x1) { grey[y * width + x] = value }
            }
        }
        var x = 60
        while x < 420 {
            box(x, 70, x + 5, 104, 30)
            box(x, 70, x + 18, 75, 30)
            x += 26
        }
        var y = 140
        var n = 0
        while y < 930 && n < lines {
            let inPicture = (picture == 1 && y >= 560) || (picture == 2 && y <= 450)
            if !inPicture {
                let end = 640 - random.next(0, 160)
                x = 60
                while x < end {
                    for _ in 0..<random.next(2, 8) {
                        box(x, y, x + 2, y + 14, 40)
                        if random.next(0, 1) == 1 { box(x, y, x + 8, y + 2, 40) }
                        if random.next(0, 1) == 1 { box(x, y + 6, x + 8, y + 8, 40) }
                        if random.next(0, 1) == 1 { box(x, y + 12, x + 8, y + 14, 40) }
                        if random.next(0, 1) == 1 { box(x + 6, y, x + 8, y + 14, 40) }
                        x += 11
                    }
                    x += 9
                }
                n += 1
            }
            y += 26
        }
        if picture == 1 { box(60, 600, 640, 920, 90) }
        if picture == 2 { box(60, 140, 640, 440, 90) }
        return grey
    }

    /// A Gaussian blur, the edges repeated.
    private func blur(_ grey: [Float], sigma: Float) -> [Float] {
        let radius = Int((sigma * 3).rounded())
        var kernel = (-radius...radius).map { exp(-Float($0 * $0) / (2 * sigma * sigma)) }
        let total = kernel.reduce(0, +)
        kernel = kernel.map { $0 / total }
        var across = grey
        for y in 0..<height {
            for x in 0..<width {
                var v: Float = 0
                for k in -radius...radius { v += grey[y * width + min(max(x + k, 0), width - 1)] * kernel[k + radius] }
                across[y * width + x] = v
            }
        }
        var out = across
        for y in 0..<height {
            for x in 0..<width {
                var v: Float = 0
                for k in -radius...radius { v += across[min(max(y + k, 0), height - 1) * width + x] * kernel[k + radius] }
                out[y * width + x] = v
            }
        }
        return out
    }

    /// `grey` taken again: moved by `dx`, `dy` pixels, turned by `degrees` around the centre,
    /// times `gain` under a light that falls off by `light` from the top left to the bottom right,
    /// with noise of ±`noise`.
    private func again(
        _ grey: [Float], dx: Float = 0, dy: Float = 0, degrees: Float = 0, light: Float = 0, noise: Float = 0,
        gain: Float = 1
    ) -> [Float] {
        var random = Seeded(state: 7)
        let angle = degrees * .pi / 180
        let c = cos(angle), s = sin(angle)
        let cx = Float(width) / 2, cy = Float(height) / 2
        var out = [Float](repeating: 0, count: grey.count)
        for i in 0..<grey.count {
            let x = Float(i % width), y = Float(i / width)
            let u = c * (x - cx) + s * (y - cy) + cx - dx
            let v = -s * (x - cx) + c * (y - cy) + cy - dy
            let x0 = min(max(Int(u), 0), width - 2), y0 = min(max(Int(v), 0), height - 2)
            let fx = min(max(u - Float(x0), 0), 1), fy = min(max(v - Float(y0), 0), 1)
            let top = grey[y0 * width + x0] * (1 - fx) + grey[y0 * width + x0 + 1] * fx
            let bottom = grey[(y0 + 1) * width + x0] * (1 - fx) + grey[(y0 + 1) * width + x0 + 1] * fx
            let lit = gain * (1 - light * (x + y) / Float(width + height))
            let n = (Float(random.next(0, 2000)) / 1000 - 1) * noise
            out[i] = min(max((top * (1 - fy) + bottom * fy) * lit + n, 0), 255)
        }
        return out
    }

    private func print(_ grey: [Float]) -> [Float] { PageQuality.print(grey, width: width, height: height) }

    private func similarity(_ a: [Float], _ b: [Float]) -> Double { PageQuality.similarity(print(a), print(b)) }

    func testASharpPageIsNotBlurry() {
        let quality = PageQuality(grey: page(seed: 1), width: width, height: height)
        Swift.print("sharpness, sharp: \(quality.sharpness)")
        XCTAssertFalse(quality.isBlurry, "sharpness \(quality.sharpness)")
    }

    func testABlurredPageIsBlurry() {
        let quality = PageQuality(grey: blur(page(seed: 1), sigma: 3), width: width, height: height)
        Swift.print("sharpness, blurred: \(quality.sharpness)")
        XCTAssertTrue(quality.isBlurry, "sharpness \(quality.sharpness)")
    }

    /// A page of any size is measured at 1000 px: twice as large gives about the same numbers.
    func testTheSizeDoesNotMatter() {
        let grey = page(seed: 1)
        var large = [Float](repeating: 0, count: width * height * 4)
        for y in 0..<(height * 2) {
            for x in 0..<(width * 2) { large[y * width * 2 + x] = grey[(y / 2) * width + x / 2] }
        }
        let small = PageQuality(grey: grey, width: width, height: height)
        let big = PageQuality(grey: large, width: width * 2, height: height * 2)
        XCTAssertEqual(big.sharpness, small.sharpness, accuracy: small.sharpness * 0.01)
        XCTAssertGreaterThan(PageQuality.similarity(big.print, small.print), 0.95)
    }

    func testTheSamePageTakenAgainIsTheSame() {
        let text = page(seed: 1)
        let picture = page(seed: 6, picture: 1)
        let few = page(seed: 5, lines: 3)
        let cases: [(String, Double)] = [
            ("identical", similarity(text, text)),
            ("moved 8, 8", similarity(text, again(text, dx: 8, dy: 8))),
            ("moved -8, 5", similarity(text, again(text, dx: -8, dy: 5))),
            ("noise 8", similarity(text, again(text, noise: 8))),
            ("light 15 %", similarity(text, again(text, light: 0.15))),
            ("turned 1°", similarity(text, again(text, degrees: 1))),
            ("turned -1°, moved 6, -6", similarity(text, again(text, dx: 6, dy: -6, degrees: -1))),
            (
                "all, blurred 1",
                similarity(text, again(blur(text, sigma: 1), dx: 8, dy: 8, degrees: 1, light: 0.15, noise: 6, gain: 0.9))
            ),
            (
                "all, blurred 1.5",
                similarity(
                    text, again(blur(text, sigma: 1.5), dx: -8, dy: -8, degrees: -1, light: 0.15, noise: 8, gain: 0.8))
            ),
            (
                "picture, all",
                similarity(picture, again(picture, dx: 8, dy: -8, degrees: 1, light: 0.15, noise: 8, gain: 0.85))
            ),
            ("few lines, all", similarity(few, again(few, dx: -8, dy: 8, degrees: -1, light: 0.15, noise: 8, gain: 0.85))),
        ]
        for (name, alike) in cases {
            Swift.print("same, \(name): \(String(format: "%.3f", alike))")
            XCTAssertGreaterThanOrEqual(alike, PageQuality.same, name)
        }
    }

    func testDifferentPagesAreNotTheSame() {
        let text = page(seed: 1)
        let cases: [(String, Double)] = [
            ("other text 2", similarity(text, page(seed: 2))),
            ("other text 3", similarity(text, page(seed: 3))),
            ("other text 4", similarity(text, page(seed: 4))),
            ("other text, taken", similarity(text, again(page(seed: 2), dx: 4, dy: 4, light: 0.15, noise: 4))),
            ("few lines", similarity(text, page(seed: 5, lines: 3))),
            ("picture below", similarity(text, page(seed: 6, picture: 1))),
            ("picture above", similarity(text, page(seed: 7, picture: 2))),
            ("picture and picture", similarity(page(seed: 6, picture: 1), page(seed: 8, picture: 1))),
            ("few lines and few lines", similarity(page(seed: 5, lines: 3), page(seed: 9, lines: 3))),
            ("few lines and the title only", similarity(page(seed: 5, lines: 3), page(seed: 9, lines: 0))),
        ]
        for (name, alike) in cases {
            Swift.print("different, \(name): \(String(format: "%.3f", alike))")
            XCTAssertLessThan(alike, PageQuality.same, name)
        }
    }

    func testEmptyPagesAreNotTheSame() {
        let empty = [Float](repeating: 235, count: width * height)
        XCTAssertEqual(similarity(empty, empty), 0, accuracy: 1e-9)
    }

    func testTheAreaAverageKeepsTheMean() {
        let grey = (0..<(7 * 5)).map { Float($0) }
        let out = PageQuality.areaAverage(grey, width: 7, height: 5, to: 3, 2)
        XCTAssertEqual(out.reduce(0, +) / 6, grey.reduce(0, +) / 35, accuracy: 0.001)
    }
}
