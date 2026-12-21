import UIKit
import XCTest

@testable import Quire

/// Pages drawn in the test, and the look Auto picks for each (spec/looks.md, Auto).
final class AutoLookTests: XCTestCase {
    private let width = 360
    private let height = 512

    private enum Extra { case none, logo, highlighter, photo }

    /// A letter: a heading and lines of text in black, with an extra.
    private func page(_ extra: Extra) -> [Float] {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.preferredRange = .standard
        let image = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            let cg = context.cgContext
            UIColor.white.setFill()
            cg.fill(CGRect(x: 0, y: 0, width: width, height: height))
            let words = "the paper and the ink of a page read by the phone in any light with its shadows and its lines"
                .split(separator: " ")
            let heading: [NSAttributedString.Key: Any] = [.font: UIFont.boldSystemFont(ofSize: 15), .foregroundColor: UIColor.black]
            NSString(string: "Invoice 2026-12").draw(at: CGPoint(x: 30, y: 30), withAttributes: heading)
            let body: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 8), .foregroundColor: UIColor.black]
            var y: CGFloat = 64
            for line in 0..<34 {
                let text = (0..<16).map { words[(line * 7 + $0 * 3) % words.count] }.joined(separator: " ")
                NSString(string: text).draw(at: CGPoint(x: 30, y: y), withAttributes: body)
                y += 12
            }
            switch extra {
            case .none:
                break
            case .logo:
                // A small logo in the corner, about 1 cm on A4.
                UIColor(red: 0.06, green: 0.55, blue: 0.49, alpha: 1).setFill()
                UIBezierPath(roundedRect: CGRect(x: 298, y: 24, width: 32, height: 32), cornerRadius: 7).fill()
            case .highlighter:
                // A yellow stroke over a line of text: the ink stays dark under it.
                cg.setBlendMode(.multiply)
                UIColor(red: 1, green: 0.93, blue: 0.3, alpha: 1).setFill()
                cg.fill(CGRect(x: 28, y: 64 + 12 * 8 - 1, width: 220, height: 11))
                cg.setBlendMode(.normal)
            case .photo:
                // A grey photo: a sky going light, a dark hill.
                let rect = CGRect(x: 30, y: 300, width: 190, height: 130)
                cg.saveGState()
                cg.clip(to: rect)
                let gradient = CGGradient(
                    colorsSpace: CGColorSpaceCreateDeviceGray(),
                    colors: [UIColor(white: 0.35, alpha: 1).cgColor, UIColor(white: 0.8, alpha: 1).cgColor] as CFArray,
                    locations: [0, 1])!
                cg.drawLinearGradient(gradient, start: rect.origin, end: CGPoint(x: rect.minX, y: rect.maxY), options: [])
                UIColor(white: 0.3, alpha: 1).setFill()
                UIBezierPath(ovalIn: CGRect(x: 10, y: 390, width: 260, height: 120)).fill()
                cg.restoreGState()
            }
        }
        return rgb(image.cgImage!)
    }

    private func rgb(_ image: CGImage) -> [Float] {
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let context = CGContext(
            data: &bytes, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
        var out = [Float](repeating: 0, count: width * height * 3)
        for i in 0..<width * height { for k in 0..<3 { out[i * 3 + k] = Float(bytes[i * 4 + k]) / 255 } }
        return out
    }

    /// The page photographed: paper of 0.9 times the light.
    private func photo(_ rgb: [Float], _ light: (Float, Float) -> [Float]) -> [Float] {
        var out = rgb
        for y in 0..<height {
            for x in 0..<width {
                let l = light(Float(x) / Float(width), Float(y) / Float(height))
                for k in 0..<3 { out[(y * width + x) * 3 + k] = min(max(0.9 * rgb[(y * width + x) * 3 + k] * l[k], 0), 1) }
            }
        }
        return out
    }

    private static func neutral(_ x: Float, _ y: Float) -> [Float] { [1, 1, 1] }

    private func check(_ name: String, _ extra: Extra, light: (Float, Float) -> [Float] = neutral, is look: Look) {
        let measure = AutoLook.measure(rgb: photo(page(extra), light), width: width, height: height)
        print(String(format: "AUTOLOOK %@: coloured %.4f, grey %.4f -> %@", name, measure.coloured, measure.grey, measure.look.rawValue))
        XCTAssertEqual(measure.look, look, "\(name): coloured \(measure.coloured), grey \(measure.grey)")
    }

    func testTextOnlyIsBlackAndWhite() { check("text", .none, is: .bw) }

    func testASmallLogoIsColour() { check("logo", .logo, is: .colour) }

    func testAHighlighterIsColour() { check("highlighter", .highlighter, is: .colour) }

    func testAGreyPhotoIsGrey() { check("grey photo", .photo, is: .grey) }

    func testTextUnderAWarmLampIsStillBlackAndWhite() { check("text under a lamp", .none, light: PaperLightTests.lamp, is: .bw) }

    func testAPhotoKeptAsIsIsColour() {
        XCTAssertEqual(PageImaging.autoLook(CIImage(color: .white).cropped(to: CGRect(x: 0, y: 0, width: 64, height: 64)), keptWhole: true), .colour)
    }

    @MainActor
    func testANewScanIsAutoUnlessChosen() {
        let suite = "at.stefl.quire.autolook-tests"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        XCTAssertEqual(Settings(defaults: defaults).look, .auto)
        defaults.set(Look.bw.rawValue, forKey: "look")
        XCTAssertEqual(Settings(defaults: defaults).look, .bw)
        defaults.removePersistentDomain(forName: suite)
    }

    @MainActor
    func testAPageKeptAsIsFollowingAutoIsColour() {
        let draft = Draft(look: .auto, languages: ["en-US"], created: .now)
        draft.pages = [DraftPage(source: URL(filePath: "/kept.jpg"), keptWhole: true), DraftPage(source: URL(filePath: "/page.jpg"))]
        XCTAssertEqual(draft.autoChoice(of: draft.pages[0]), .colour)
        XCTAssertNil(draft.autoChoice(of: draft.pages[1]))
        XCTAssertEqual(draft.render(draft.pages[1], maxSide: 100).look, .auto)
        draft.pages[1].look = .grey
        XCTAssertNil(draft.autoChoice(of: draft.pages[1]))
        draft.discard()
    }
}
