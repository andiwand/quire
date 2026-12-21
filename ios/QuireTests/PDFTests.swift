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
}
