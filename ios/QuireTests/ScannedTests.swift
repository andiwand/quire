import PDFKit
import XCTest

@testable import Quire

/// PDFs from Files and the look of a scanner (spec/scanned.md), with pages drawn in the test.
@MainActor
final class ScannedTests: XCTestCase {
    private let id = UUID(uuidString: "7F1C2A4E-9B3D-4E21-8C55-0A6B1D2E3F40")!

    // MARK: - PDFs in

    /// A PDF with pages of the given sizes in points, drawn with a line of text each.
    private func pdf(_ sizes: [CGSize], password: String? = nil) throws -> URL {
        let format = UIGraphicsPDFRendererFormat()
        if let password {
            format.documentInfo = [
                kCGPDFContextUserPassword as String: password, kCGPDFContextOwnerPassword as String: password + "!",
            ]
        }
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(origin: .zero, size: sizes[0]), format: format)
        let data = renderer.pdfData { context in
            for size in sizes {
                context.beginPage(withBounds: CGRect(origin: .zero, size: size), pageInfo: [:])
                NSAttributedString(string: "Rechnung", attributes: [.font: UIFont.boldSystemFont(ofSize: 30)])
                    .draw(at: CGPoint(x: 50, y: 50))
            }
        }
        let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString).pdf")
        try data.write(to: url)
        return url
    }

    func testAPDFOfThreePagesBecomesThreePages() async throws {
        let url = try pdf([CGSize(width: 595, height: 842), CGSize(width: 842, height: 595), CGSize(width: 595, height: 842)])
        // A page turned in the PDF is taken as it is shown.
        let document = try XCTUnwrap(PDFDocument(url: url))
        document.page(at: 2)?.rotation = 90
        XCTAssertTrue(document.write(to: url))

        let draft = Draft(look: .auto, languages: [], created: .now)
        defer { draft.discard() }
        let batch = ImportBatch()
        batch.expect(1)
        await batch.load(files: [url], into: draft)

        XCTAssertEqual(batch.loading, 0)
        XCTAssertEqual(batch.notices, [])
        XCTAssertEqual(batch.photos.count, 3)
        let expected: [CGFloat] = [842.0 / 595, 595.0 / 842, 595.0 / 842]
        for (photo, ratio) in zip(batch.photos, expected) {
            XCTAssertTrue(photo.fromPDF)
            XCTAssertTrue(photo.found)
            XCTAssertEqual(photo.page.quad, .whole)
            let size = try XCTUnwrap(PageImaging.pixelSize(of: photo.page.source))
            XCTAssertEqual(max(size.width, size.height), 2480)
            XCTAssertEqual(size.height / size.width, ratio, accuracy: 0.005)
        }
        // On white, and the text is there.
        let image = try XCTUnwrap(PageImaging.load(batch.photos[0].page.source, maxSide: 2480))
        let grey = greys(image)
        XCTAssertGreaterThan(grey[image.width * (image.height / 2) + image.width / 2], 250)
        XCTAssertLessThan(grey.min() ?? 255, 64)
        // The turned page: its text, at the top left of the page, is now at the top right.
        let turned = try XCTUnwrap(PageImaging.load(batch.photos[2].page.source, maxSide: 2480))
        let turnedGrey = greys(turned)
        func ink(_ x: Range<Int>, _ y: Range<Int>) -> Bool {
            y.contains { row in x.contains { turnedGrey[row * turned.width + $0] < 100 } }
        }
        XCTAssertTrue(ink((turned.width * 8 / 10)..<turned.width, 0..<(turned.height / 2)))
        XCTAssertFalse(ink(0..<(turned.width / 2), 0..<turned.height))
    }

    func testOnlyTheFirstPagesAreTaken() async throws {
        let url = try pdf(Array(repeating: CGSize(width: 300, height: 400), count: 4))
        let draft = Draft(look: .auto, languages: [], created: .now)
        defer { draft.discard() }
        let batch = ImportBatch()
        batch.expect(1)
        await batch.load(files: [url], into: draft, pageLimit: 2)
        XCTAssertEqual(batch.photos.count, 2)
        XCTAssertEqual(batch.loading, 0)
        XCTAssertEqual(batch.notices, ["Only the first 2 pages were taken."])
        XCTAssertEqual(PDFImport.pageLimit, 100)
    }

    func testALockedPDFIsNotOpened() async throws {
        let url = try pdf([CGSize(width: 595, height: 842)], password: "secret")
        let draft = Draft(look: .auto, languages: [], created: .now)
        defer { draft.discard() }
        let batch = ImportBatch()
        batch.expect(1)
        await batch.load(files: [url], into: draft)
        XCTAssertEqual(batch.photos.count, 0)
        XCTAssertEqual(batch.loading, 0)
        XCTAssertEqual(batch.notices, ["This PDF is locked."])
    }

    func testAFileThatIsNoPDFIsSaidOnce() async throws {
        let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString).pdf")
        try Data("not a PDF".utf8).write(to: url)
        let draft = Draft(look: .auto, languages: [], created: .now)
        defer { draft.discard() }
        let batch = ImportBatch()
        batch.expect(2)
        await batch.load(files: [url, url], into: draft)
        XCTAssertEqual(batch.photos.count, 0)
        XCTAssertEqual(batch.loading, 0)
        XCTAssertEqual(batch.notices, ["A PDF could not be read."])
    }

    /// An empty page of a PDF has no sharpness at all, but it was never photographed (quality.md).
    func testAnEmptyPageOfAPDFIsNotBlurry() async throws {
        let url = try pdf([CGSize(width: 595, height: 842)])
        let draft = Draft(look: .colour, languages: [], created: .now)
        defer { draft.discard() }
        let batch = ImportBatch()
        batch.expect(1)
        await batch.load(files: [url], into: draft)
        var page = try XCTUnwrap(batch.photos.first?.page)
        // The same page without its text: white only.
        let white = UIGraphicsImageRenderer(size: CGSize(width: 707, height: 1000)).jpegData(withCompressionQuality: 0.9) { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 707, height: 1000))
        }
        page.source = try draft.store(white)
        var photo = page
        photo.fromPDF = false
        photo.source = try draft.store(white)
        draft.pages = [page, photo]
        draft.checkPages()
        // Up to a minute: the checks run in a debug build, and CI machines are slow.
        for _ in 0..<1200 where draft.checks.count < 2 { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertEqual(draft.checks.count, 2)
        XCTAssertNil(draft.mark(of: draft.pages[0]))
        // A photo of an empty page is blurry as before (and not the same: there is nothing to compare).
        XCTAssertEqual(draft.mark(of: draft.pages[1]), .blurry)
    }

    // MARK: - Look scanned

    /// A white page with a black horizontal line across the middle.
    private func linePage(width: Int = 1240, height: Int = 1754) -> CGImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        format.preferredRange = .standard
        return UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
            UIColor.black.setFill()
            context.fill(CGRect(x: 100, y: height / 2 - 3, width: width - 200, height: 6))
        }.cgImage!
    }

    private func greys(_ image: CGImage) -> [UInt8] {
        var bytes = [UInt8](repeating: 0, count: image.width * image.height)
        let context = CGContext(
            data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return bytes
    }

    private func rgba(_ image: CGImage) -> [UInt8] {
        var bytes = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let context = CGContext(
            data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width * 4,
            space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return bytes
    }

    /// Mean and standard deviation of the red channel in a rectangle, 0...1.
    private func stats(_ bytes: [UInt8], width: Int, x: Range<Int>, y: Range<Int>) -> (mean: Double, sd: Double) {
        var sum = 0.0, squares = 0.0, n = 0.0
        for row in y {
            for column in x {
                let v = Double(bytes[(row * width + column) * 4]) / 255
                sum += v
                squares += v * v
                n += 1
            }
        }
        let mean = sum / n
        return (mean, sqrt(max(0, squares / n - mean * mean)))
    }

    /// The middle of the dark line in a column (the darkness-weighted row).
    private func lineRow(_ bytes: [UInt8], width: Int, column: Int, rows: Range<Int>) -> Double {
        var weight = 0.0, sum = 0.0
        for row in rows {
            let darkness = 1 - Double(bytes[(row * width + column) * 4]) / 255
            guard darkness > 0.3 else { continue }
            weight += darkness
            sum += darkness * Double(row)
        }
        return sum / weight
    }

    func testTheTiltIsSmallEitherWayAndTheSameForAPage() {
        var signs = Set<Bool>()
        for _ in 0..<40 {
            let page = UUID()
            let degrees = ScannedLook.numbers(for: page).degrees
            XCTAssertTrue(ScannedLook.tilt.contains(abs(degrees)), "\(degrees)")
            XCTAssertEqual(degrees, ScannedLook.numbers(for: page).degrees)
            signs.insert(degrees > 0)
        }
        XCTAssertEqual(signs.count, 2)
    }

    func testAScannedPageIsTiltedWithPaperGrainAndShadedEdges() throws {
        let page = linePage()
        let scanned = try XCTUnwrap(ScannedLook.apply(to: page, id: id))
        XCTAssertEqual(scanned.width, page.width)
        XCTAssertEqual(scanned.height, page.height)
        let width = scanned.width, height = scanned.height
        let bytes = rgba(scanned)

        // The line is turned by the page's angle (rows count down, Core Image's angle up).
        let left = 200, right = width - 200
        let rows = (height / 2 - 40)..<(height / 2 + 40)
        let rise = lineRow(bytes, width: width, column: left, rows: rows) - lineRow(bytes, width: width, column: right, rows: rows)
        let measured = atan2(rise, Double(right - left)) * 180 / .pi
        let expected = ScannedLook.numbers(for: id).degrees
        XCTAssertTrue((0.2...0.6).contains(abs(measured)), "\(measured)")
        XCTAssertEqual(measured, expected, accuracy: 0.05)

        // The paper is 0.96 with grain, the same in every channel.
        let paper = stats(bytes, width: width, x: 300..<900, y: 300..<600)
        XCTAssertEqual(paper.mean, 0.96, accuracy: 0.01)
        XCTAssertEqual(paper.sd, 0.015, accuracy: 0.005)
        let i = (400 * width + 400) * 4
        XCTAssertEqual(bytes[i], bytes[i + 1])
        XCTAssertEqual(bytes[i], bytes[i + 2])

        // The edges are darker than the middle; the shadow is gone further in.
        let edge = stats(bytes, width: width, x: 0..<3, y: 300..<600).mean
        XCTAssertLessThan(edge, paper.mean - 0.05)
        let inside = stats(bytes, width: width, x: 40..<60, y: 300..<600).mean
        XCTAssertEqual(inside, paper.mean, accuracy: 0.005)

        // The same page looks the same every time.
        let again = try XCTUnwrap(ScannedLook.apply(to: page, id: id))
        XCTAssertEqual(rgba(again), bytes)
        // Another page has other grain.
        let other = try XCTUnwrap(ScannedLook.apply(to: page, id: UUID()))
        XCTAssertNotEqual(rgba(other), bytes)
    }

    func testABlackAndWhitePageStaysOneBit() async throws {
        let draft = Draft(look: .bw, languages: [], created: .now)
        defer { draft.discard() }
        let jpeg = try XCTUnwrap(PageImaging.jpeg(linePage(), quality: 0.9))
        draft.pages = [DraftPage(source: try draft.store(jpeg))]
        let data = await draft.makePDF(title: "t", version: "1", size: .standard, scanned: true)
        let raw = String(decoding: data, as: UTF8.self)
        XCTAssertTrue(raw.contains("/BitsPerComponent 1"))
        XCTAssertFalse(raw.contains("DCTDecode"))
        XCTAssertEqual(PDFDocument(data: data)?.pageCount, 1)
    }

    /// A page to look at: written to the temporary folder as scanned-sample.png.
    func testASamplePage() throws {
        let width = 1240, height = 1754
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        format.preferredRange = .standard
        let page = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
            UIColor(red: 0.06, green: 0.55, blue: 0.49, alpha: 1).setFill()
            context.cgContext.fillEllipse(in: CGRect(x: 100, y: 100, width: 90, height: 90))
            NSAttributedString(string: "Brightline Energy", attributes: [.font: UIFont.boldSystemFont(ofSize: 44)])
                .draw(at: CGPoint(x: 220, y: 118))
            NSAttributedString(string: "Invoice 2026-1187", attributes: [.font: UIFont.boldSystemFont(ofSize: 64)])
                .draw(at: CGPoint(x: 100, y: 300))
            let body = UIFont.systemFont(ofSize: 26)
            for line in 0..<24 {
                let text = line % 6 == 5 ? "" : "Line \(line + 1) of the invoice, with a few words of ordinary text on it."
                NSAttributedString(string: text, attributes: [.font: body]).draw(at: CGPoint(x: 100, y: 440 + line * 44))
            }
            UIColor.black.setFill()
            context.fill(CGRect(x: 100, y: 1550, width: width - 200, height: 3))
            NSAttributedString(string: "Total  € 187,42", attributes: [.font: UIFont.boldSystemFont(ofSize: 40)])
                .draw(at: CGPoint(x: 760, y: 1580))
        }.cgImage!
        let scanned = try XCTUnwrap(ScannedLook.apply(to: page, id: id))
        let url = FileManager.default.temporaryDirectory.appending(path: "scanned-sample.png")
        let destination = try XCTUnwrap(CGImageDestinationCreateWithURL(url as CFURL, "public.png" as CFString, 1, nil))
        CGImageDestinationAddImage(destination, scanned, nil)
        XCTAssertTrue(CGImageDestinationFinalize(destination))
        print("Scanned sample: \(url.path)")
    }
}
