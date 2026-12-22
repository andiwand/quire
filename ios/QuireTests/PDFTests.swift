import PDFKit
import XCTest

@testable import Quire

/// The PDF of spec/pdf.md, from a page drawn in the test.
final class PDFTests: XCTestCase {
    private func drawnPage(width: Int = 1240, height: Int = 1754) throws -> Data {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
            NSAttributedString(string: "Rechnung", attributes: [.font: UIFont.boldSystemFont(ofSize: 80)])
                .draw(at: CGPoint(x: 100, y: 100))
        }
        return try XCTUnwrap(PageImaging.jpeg(try XCTUnwrap(image.cgImage), quality: 0.7))
    }

    func testThePDFHasThePagesTheTextAndTheMetadata() throws {
        let created = Date(timeIntervalSince1970: 1_798_000_000)
        let pages = [
            PDFPageInput(
                jpeg: try drawnPage(),
                lines: [
                    TextLine(text: "Rechnung", box: CGRect(x: 0.08, y: 0.057, width: 0.3, height: 0.055)),
                    TextLine(text: "Gesamtbetrag € 187,42", box: CGRect(x: 0.08, y: 0.5, width: 0.5, height: 0.02)),
                ]),
            PDFPageInput(jpeg: try drawnPage(width: 1600, height: 1200), lines: []),
        ]
        let data = PDFWriter.write(pages: pages, title: "2026-12-21 Rechnung", version: "1.2.3", created: created)

        XCTAssertTrue(data.starts(with: Array("%PDF-1.7".utf8)))
        let document = try XCTUnwrap(PDFDocument(data: data))
        XCTAssertEqual(document.pageCount, 2)
        // A4 height for a portrait page; a landscape photo keeps its shape with the long side 842 pt.
        XCTAssertEqual(document.page(at: 0)!.bounds(for: .mediaBox).size.height, 842, accuracy: 0.5)
        let landscape = document.page(at: 1)!.bounds(for: .mediaBox).size
        XCTAssertEqual(landscape.width, 842, accuracy: 0.5)
        XCTAssertEqual(landscape.height, 632, accuracy: 0.5)

        // The invisible text layer can be searched.
        let text = try XCTUnwrap(document.page(at: 0)?.string)
        XCTAssertTrue(text.contains("Rechnung"), text)
        XCTAssertTrue(text.contains("187,42"), text)
        XCTAssertFalse(document.findString("Gesamtbetrag", withOptions: []).isEmpty)
        // It is drawn in render mode 3 (invisible), and the image stays a JPEG.
        let raw = String(decoding: data, as: UTF8.self)
        XCTAssertTrue(raw.contains("DCTDecode"))

        let attributes = try XCTUnwrap(document.documentAttributes)
        XCTAssertEqual(attributes[PDFDocumentAttribute.titleAttribute] as? String, "2026-12-21 Rechnung")
        XCTAssertEqual(attributes[PDFDocumentAttribute.creatorAttribute] as? String, "Open Scanner")
        XCTAssertEqual(attributes[PDFDocumentAttribute.producerAttribute] as? String, "Open Scanner 1.2.3")
        let date = try XCTUnwrap(attributes[PDFDocumentAttribute.creationDateAttribute] as? Date)
        XCTAssertEqual(date.timeIntervalSince1970, created.timeIntervalSince1970, accuracy: 1)
    }

    func testAPasswordLocksThePDF() throws {
        let pages = [
            PDFPageInput(
                jpeg: try drawnPage(),
                lines: [TextLine(text: "Rechnung", box: CGRect(x: 0.08, y: 0.057, width: 0.3, height: 0.055))])
        ]
        let data = PDFWriter.write(pages: pages, title: "Locked", version: "1", created: .now, password: "geheim 42")
        XCTAssertTrue(data.starts(with: Array("%PDF-1.7".utf8)))
        let raw = String(decoding: data, as: UTF8.self)
        XCTAssertTrue(raw.contains("/Encrypt"))
        XCTAssertFalse(raw.contains("Rechnung"))

        let document = try XCTUnwrap(PDFDocument(data: data))
        XCTAssertTrue(document.isEncrypted)
        XCTAssertTrue(document.isLocked)
        XCTAssertFalse(document.unlock(withPassword: "falsch"))
        XCTAssertTrue(document.isLocked)
        XCTAssertTrue(document.unlock(withPassword: "geheim 42"))
        XCTAssertFalse(document.isLocked)
        XCTAssertEqual(document.pageCount, 1)
        XCTAssertTrue(document.page(at: 0)?.string?.contains("Rechnung") ?? false)
        XCTAssertTrue(document.allowsPrinting)
        XCTAssertTrue(document.allowsCopying)
        XCTAssertEqual(document.documentAttributes?[PDFDocumentAttribute.titleAttribute] as? String, "Locked")

        // Without a password, nothing is encrypted.
        let open = PDFWriter.write(pages: pages, title: "Open", version: "1", created: .now)
        let plain = try XCTUnwrap(PDFDocument(data: open))
        XCTAssertFalse(plain.isEncrypted)
        XCTAssertFalse(plain.isLocked)
        XCTAssertFalse(String(decoding: open, as: UTF8.self).contains("/Encrypt"))
    }

    func testTheTextIsInvisible() throws {
        // A page with text only and no image draws nothing visible.
        let data = PDFWriter.write(
            pages: [PDFPageInput(jpeg: try drawnPage(), lines: [TextLine(text: "Unsichtbar", box: CGRect(x: 0.1, y: 0.8, width: 0.4, height: 0.05))])],
            title: "t", version: "1", created: .now)
        let page = try XCTUnwrap(PDFDocument(data: data)?.page(at: 0))
        let picture = page.thumbnail(of: CGSize(width: 595, height: 842), for: .mediaBox)
        // Where the text is, the page is as white as the drawn page.
        let cg = try XCTUnwrap(picture.cgImage)
        let pixel = try XCTUnwrap(cg.cropping(to: CGRect(x: cg.width / 4, y: Int(Double(cg.height) * 0.82), width: 1, height: 1)))
        var rgba = [UInt8](repeating: 0, count: 4)
        let context = CGContext(
            data: &rgba, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        context.draw(pixel, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        XCTAssertGreaterThan(rgba[0], 240)
        XCTAssertTrue(page.string?.contains("Unsichtbar") ?? false)
    }

    /// A page of text, drawn at 300 dpi for A4, made B&W as the app does.
    private func bwTextPage() throws -> CGImage {
        let width = 2480, height = 3508
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let drawn = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor(white: 0.93, alpha: 1).setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
            let line = "Rechnung Nr. 2026-1187 · Gesamtbetrag € 187,42 · zahlbar binnen 14 Tagen"
            for row in 0..<60 {
                NSAttributedString(string: line, attributes: [.font: UIFont.systemFont(ofSize: 38)])
                    .draw(at: CGPoint(x: 200, y: 200 + row * 52))
            }
        }
        let url = URL.temporaryDirectory.appending(path: "bw-\(UUID().uuidString).jpg")
        try XCTUnwrap(PageImaging.jpeg(try XCTUnwrap(drawn.cgImage), quality: 0.9)).write(to: url)
        addTeardownBlock { try? FileManager.default.removeItem(at: url) }
        let request = RenderRequest(
            geometry: PageGeometry(source: url, quad: nil, rotation: 0), look: .bw, keptWhole: false, maxSide: FileSize.standard.maxSide)
        return try XCTUnwrap(PageImaging.render(request))
    }

    /// The BitsPerComponent of each image on the first page, also of images inside forms.
    private func imageBits(_ data: Data) throws -> [Int] {
        let provider = try XCTUnwrap(CGDataProvider(data: data as CFData))
        // The dictionaries belong to the document, so it stays alive while they are read.
        let document = try XCTUnwrap(CGPDFDocument(provider))
        let page = try XCTUnwrap(document.page(at: 1)?.dictionary)
        var bits: [Int] = []
        func walk(_ owner: CGPDFDictionaryRef) {
            var resources: CGPDFDictionaryRef?
            var objects: CGPDFDictionaryRef?
            guard CGPDFDictionaryGetDictionary(owner, "Resources", &resources), let resources,
                CGPDFDictionaryGetDictionary(resources, "XObject", &objects), let objects
            else { return }
            var streams: [CGPDFDictionaryRef] = []
            CGPDFDictionaryApplyBlock(objects, { _, object, _ in
                var stream: CGPDFStreamRef?
                if CGPDFObjectGetValue(object, .stream, &stream), let stream, let info = CGPDFStreamGetDictionary(stream) {
                    streams.append(info)
                }
                return true
            }, nil)
            for info in streams {
                var value: CGPDFInteger = 0
                if CGPDFDictionaryGetInteger(info, "BitsPerComponent", &value) { bits.append(value) } else { walk(info) }
            }
        }
        withExtendedLifetime(document) { walk(page) }
        return bits
    }

    func testABlackAndWhitePageIsA1BitImageAndMuchSmaller() throws {
        let image = try bwTextPage()
        let lines = [TextLine(text: "Rechnung", box: CGRect(x: 0.08, y: 0.057, width: 0.3, height: 0.02))]
        let grey = PDFWriter.write(
            pages: [PDFPageInput(jpeg: try XCTUnwrap(PageImaging.jpeg(image, quality: 0.7)), lines: lines)], title: "t",
            version: "1", created: .now)
        let bits = try XCTUnwrap(PDFPageInput.Bits(image))
        let oneBit = PDFWriter.write(pages: [PDFPageInput(image: .bits(bits), lines: lines)], title: "t", version: "1", created: .now)
        print("B&W page PDF: greyscale JPEG \(grey.count) bytes, 1-bit \(oneBit.count) bytes")

        XCTAssertEqual(try imageBits(oneBit), [1])
        XCTAssertEqual(try imageBits(grey), [8])
        XCTAssertLessThan(oneBit.count * 3, grey.count)
        // The page is still the size of the image, and the text can be found.
        let document = try XCTUnwrap(PDFDocument(data: oneBit))
        XCTAssertEqual(document.page(at: 0)!.bounds(for: .mediaBox).size.height, 842, accuracy: 0.5)
        XCTAssertFalse(document.findString("Rechnung", withOptions: []).isEmpty)
        // Ink stays black and paper white, the right way up: the first line of text is near the top.
        let picture = try XCTUnwrap(document.page(at: 0)?.thumbnail(of: CGSize(width: 595, height: 842), for: .mediaBox).cgImage)
        XCTAssertGreaterThan(try brightness(picture, x: 0.02, y: 0.5), 240)
        XCTAssertLessThan(try darkest(picture, rows: 0.055..<0.075), 128)
    }

    func testTheFileSizesGetSmaller() {
        XCTAssertLessThan(FileSize.small.maxSide, FileSize.standard.maxSide)
        XCTAssertLessThan(FileSize.small.jpegQuality, FileSize.standard.jpegQuality)
        XCTAssertLessThan(FileSize.standard.jpegQuality, FileSize.best.jpegQuality)
    }

    private func grey(_ image: CGImage) -> [UInt8] {
        var bytes = [UInt8](repeating: 0, count: image.width * image.height)
        let context = CGContext(
            data: &bytes, width: image.width, height: image.height, bitsPerComponent: 8, bytesPerRow: image.width,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)!
        context.draw(image, in: CGRect(x: 0, y: 0, width: image.width, height: image.height))
        return bytes
    }

    /// The grey of a pixel, from the top left.
    private func brightness(_ image: CGImage, x: Double, y: Double) throws -> UInt8 {
        grey(image)[Int(y * Double(image.height)) * image.width + Int(x * Double(image.width))]
    }

    /// The darkest pixel of some rows, from the top.
    private func darkest(_ image: CGImage, rows: Range<Double>) throws -> UInt8 {
        let pixels = grey(image)
        let start = Int(rows.lowerBound * Double(image.height)) * image.width
        let end = Int(rows.upperBound * Double(image.height)) * image.width
        return pixels[start..<end].min() ?? 255
    }
}
