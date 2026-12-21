import XCTest

@testable import Quire

/// Two pages on one and one page in two (spec/pages.md), with pages drawn in the test.
@MainActor
final class PagesTests: XCTestCase {
    /// A picture drawn in the test, saved as a JPEG.
    private func photo(width: Int, height: Int, draw: (CGContext, CGSize) -> Void) throws -> URL {
        let size = CGSize(width: width, height: height)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: size, format: format).image { draw($0.cgContext, size) }
        let url = URL.temporaryDirectory.appending(path: "part-\(UUID().uuidString).jpg")
        try XCTUnwrap(image.jpegData(compressionQuality: 0.95)).write(to: url)
        return url
    }

    /// A page filled with one colour, as the camera gives it (already straightened).
    private func filled(_ colour: UIColor, width: Int, height: Int) throws -> URL {
        try photo(width: width, height: height) { context, size in
            colour.setFill()
            context.fill(CGRect(origin: .zero, size: size))
        }
    }

    /// The grey of each pixel, row by row from the top.
    private func greys(_ image: CGImage) -> [UInt8] {
        var grey = [UInt8](repeating: 0, count: image.width * image.height)
        let context = CGContext(
            data: &grey, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return grey
    }

    /// The box of the dark pixels in rows `rows`, in pixels from the top left.
    private func darkBox(_ grey: [UInt8], width: Int, rows: Range<Int>) -> CGRect? {
        var minX = Int.max, maxX = -1, minY = Int.max, maxY = -1
        for y in rows {
            for x in 0..<width where grey[y * width + x] < 128 {
                minX = min(minX, x)
                maxX = max(maxX, x)
                minY = min(minY, y)
                maxY = max(maxY, y)
            }
        }
        return maxX < 0 ? nil : CGRect(x: minX, y: minY, width: maxX - minX + 1, height: maxY - minY + 1)
    }

    func testACardFrontAndBackAreOnOneA4PageAtTheirRealSize() throws {
        // The front of a card and a receipt (not a card: it fits its half).
        let front = try filled(.darkGray, width: 1012, height: 638)
        let receipt = try filled(.darkGray, width: 600, height: 1400)
        let request = RenderRequest(
            geometry: PageGeometry(source: front, quad: nil, rotation: 0), look: nil, keptWhole: false, maxSide: 2480,
            under: PagePart(source: receipt))
        let image = try XCTUnwrap(PageImaging.render(request))
        // A4 portrait at the size of the PDF.
        XCTAssertEqual(image.height, 2480)
        XCTAssertEqual(image.width, 1754)
        let grey = greys(image)
        let perMM = 2480.0 / 297
        // The card: 85.6 × 54 mm, centred in the upper half.
        let card = try XCTUnwrap(darkBox(grey, width: image.width, rows: 0..<1240))
        XCTAssertEqual(card.width, 85.6 * perMM, accuracy: 3)
        XCTAssertEqual(card.height, 54 * perMM, accuracy: 3)
        XCTAssertEqual(card.midX, 877, accuracy: 3)
        XCTAssertEqual(card.midY, 620, accuracy: 3)
        // The receipt: as high as the half less the margins of 10 mm.
        let lower = try XCTUnwrap(darkBox(grey, width: image.width, rows: 1240..<2480))
        XCTAssertEqual(lower.height, (148.5 - 20) * perMM, accuracy: 3)
        XCTAssertEqual(lower.width, (148.5 - 20) * perMM * 600 / 1400, accuracy: 3)
        XCTAssertEqual(lower.midY, 1860, accuracy: 3)
        // The rest of the page is white.
        XCTAssertGreaterThan(grey[10 * image.width + 10], 250)
        XCTAssertGreaterThan(grey[1240 * image.width + 877], 250)
    }

    func testAPortraitCardStaysUpright() {
        let frame = CombinedPage.frame(of: CGSize(width: 540, height: 856), half: 1)
        XCTAssertEqual(frame.width, 54, accuracy: 0.01)
        XCTAssertEqual(frame.height, 85.6, accuracy: 0.01)
        XCTAssertEqual(frame.midY, 297 * 0.75, accuracy: 0.01)
    }

    func testTheTextOfAPartIsPlacedWhereItIsDrawn() {
        let frame = CombinedPage.fraction(of: CGSize(width: 856, height: 540), half: 0)
        let placed = CombinedPage.place([TextLine(text: "MUSTER", box: CGRect(x: 0.5, y: 0.5, width: 0.5, height: 0.1))], in: frame)
        XCTAssertEqual(placed[0].box.minX, frame.midX, accuracy: 1e-9)
        XCTAssertEqual(placed[0].box.minY, frame.midY, accuracy: 1e-9)
        XCTAssertEqual(placed[0].box.width, frame.width / 2, accuracy: 1e-9)
        XCTAssertEqual(placed[0].text, "MUSTER")
    }

    func testAutoPicksOneLookForBothParts() {
        XCTAssertEqual(Look.combined([.bw, .colour]), .colour)
        XCTAssertEqual(Look.combined([.grey, .bw]), .grey)
        XCTAssertEqual(Look.combined([.bw, .bw]), .bw)
    }

    func testPuttingUnderAndSplittingGiveThePagesBack() throws {
        let draft = Draft(look: .colour, languages: [], created: .now)
        defer { draft.discard() }
        let urls = try (0..<3).map { _ in try filled(.white, width: 300, height: 424) }
        draft.pages = urls.map { DraftPage(source: $0) }
        draft.pages[1].rotation = 1
        let ids = draft.pages.map(\.id)
        XCTAssertFalse(draft.canPutNextUnder(ids[2]))
        draft.putNextUnder(ids[0])
        XCTAssertEqual(draft.pages.map(\.id), [ids[0], ids[2]])
        XCTAssertEqual(draft.pages[0].under?.source, urls[1])
        XCTAssertEqual(draft.pages[0].under?.rotation, 1)
        // Two pages on one take no third, and are not split in two.
        XCTAssertFalse(draft.canPutNextUnder(ids[0]))
        XCTAssertFalse(draft.canSplitInTwo(draft.pages[0]))
        draft.split(ids[0])
        XCTAssertEqual(draft.pages.count, 3)
        XCTAssertEqual(draft.pages[0].id, ids[0])
        XCTAssertNil(draft.pages[0].under)
        XCTAssertEqual(draft.pages[1].source, urls[1])
        XCTAssertEqual(draft.pages[1].rotation, 1)
        XCTAssertEqual(draft.pages[2].id, ids[2])
    }

    /// A spread on a table: the left page red, the right page blue.
    private let spread = Quad(
        topLeft: CGPoint(x: 0.1, y: 0.2), topRight: CGPoint(x: 0.9, y: 0.15),
        bottomRight: CGPoint(x: 0.92, y: 0.8), bottomLeft: CGPoint(x: 0.08, y: 0.85))

    private func spreadPhoto() throws -> URL {
        try photo(width: 1600, height: 1200) { context, size in
            UIColor(white: 0.2, alpha: 1).setFill()
            context.fill(CGRect(origin: .zero, size: size))
            let p = spread.points.map { CGPoint(x: $0.x * size.width, y: $0.y * size.height) }
            let top = CGPoint(x: (p[0].x + p[1].x) / 2, y: (p[0].y + p[1].y) / 2)
            let bottom = CGPoint(x: (p[3].x + p[2].x) / 2, y: (p[3].y + p[2].y) / 2)
            for (colour, corners) in [(UIColor.red, [p[0], top, bottom, p[3]]), (UIColor.blue, [top, p[1], p[2], bottom])] {
                let path = UIBezierPath()
                path.move(to: corners[0])
                corners.dropFirst().forEach(path.addLine(to:))
                path.close()
                colour.setFill()
                path.fill()
            }
        }
    }

    /// The mean colour of a page drawn without a look.
    private func meanColour(_ page: DraftPage) throws -> (red: Double, blue: Double) {
        let image = try XCTUnwrap(PageImaging.render(
            RenderRequest(geometry: page.geometry, look: nil, keptWhole: false, maxSide: 200)))
        var rgba = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let context = CGContext(
            data: &rgba, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width * 4,
            space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        let count = Double(image.width * image.height)
        let red = stride(from: 0, to: rgba.count, by: 4).reduce(0.0) { $0 + Double(rgba[$1]) } / count / 255
        let blue = stride(from: 2, to: rgba.count, by: 4).reduce(0.0) { $0 + Double(rgba[$1]) } / count / 255
        return (red, blue)
    }

    func testASpreadIsSplitIntoItsLeftAndRightPage() throws {
        let draft = Draft(look: .bw, languages: [], created: .now)
        defer { draft.discard() }
        var page = DraftPage(source: try spreadPhoto(), quad: spread, detected: spread)
        page.look = .grey
        draft.pages = [page]
        XCTAssertTrue(draft.canSplitInTwo(page))
        let split = try XCTUnwrap(draft.splitInTwo(page.id))
        XCTAssertEqual(draft.pages.count, 2)
        let (left, right) = (draft.pages[0], draft.pages[1])
        // The halves meet at the middle of the top and of the bottom edge.
        XCTAssertEqual(left.quad?.topRight, right.quad?.topLeft)
        XCTAssertEqual(left.quad?.bottomRight, right.quad?.bottomLeft)
        XCTAssertEqual(left.quad?.topRight.x ?? 0, 0.5, accuracy: 1e-9)
        XCTAssertEqual(left.quad?.topLeft, spread.topLeft)
        XCTAssertEqual(right.quad?.bottomRight, spread.bottomRight)
        XCTAssertEqual(left.look, .grey)
        XCTAssertEqual(right.detected, right.quad)
        let (leftColour, rightColour) = (try meanColour(left), try meanColour(right))
        XCTAssertGreaterThan(leftColour.red, 0.8)
        XCTAssertLessThan(leftColour.blue, 0.2)
        XCTAssertGreaterThan(rightColour.blue, 0.8)
        XCTAssertLessThan(rightColour.red, 0.2)
        // Undo puts the page back.
        draft.unsplit(split.page, at: split.index, halves: split.halves)
        XCTAssertEqual(draft.pages, [page])
    }

    func testATurnedSpreadIsSplitAsItIsShown() throws {
        // A spread photographed sideways: the red page above the blue one. A quarter turn clockwise
        // shows it upright, the blue page on the left.
        let sideways = try photo(width: 1200, height: 1600) { context, size in
            UIColor.red.setFill()
            context.fill(CGRect(x: 0, y: 0, width: size.width, height: size.height / 2))
            UIColor.blue.setFill()
            context.fill(CGRect(x: 0, y: size.height / 2, width: size.width, height: size.height / 2))
        }
        let draft = Draft(look: .colour, languages: [], created: .now)
        defer { draft.discard() }
        var page = DraftPage(source: sideways)
        XCTAssertFalse(draft.canSplitInTwo(page))
        page.rotation = 1
        draft.pages = [page]
        XCTAssertNotNil(draft.splitInTwo(page.id))
        XCTAssertEqual(draft.pages.map(\.rotation), [1, 1])
        let (left, right) = (try meanColour(draft.pages[0]), try meanColour(draft.pages[1]))
        XCTAssertGreaterThan(left.blue, 0.8)
        XCTAssertLessThan(left.red, 0.2)
        XCTAssertGreaterThan(right.red, 0.8)
        XCTAssertLessThan(right.blue, 0.2)
    }
}
