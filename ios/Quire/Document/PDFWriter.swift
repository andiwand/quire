import CoreText
import PDFKit
import UIKit

/// A page of the PDF: the JPEG of the page and the text read on it.
struct PDFPageInput: Sendable {
    var jpeg: Data
    var lines: [TextLine]
}

/// Writes the PDF of spec/pdf.md: one page per scanned page, the long side 842 pt, the page image,
/// and every line of text drawn invisibly over its place, so the text can be searched and copied.
enum PDFWriter {
    static let longSide: CGFloat = 842

    static func write(pages: [PDFPageInput], title: String, version: String, created: Date) -> Data {
        let format = UIGraphicsPDFRendererFormat()
        format.documentInfo = [
            kCGPDFContextTitle as String: title,
            kCGPDFContextCreator as String: "Open Scanner",
        ]
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842), format: format)
        let data = renderer.pdfData { context in
            for page in pages {
                guard let provider = CGDataProvider(data: page.jpeg as CFData),
                    let image = CGImage(
                        jpegDataProviderSource: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
                else { continue }
                let size = pageSize(width: image.width, height: image.height)
                let bounds = CGRect(origin: .zero, size: size)
                context.beginPage(withBounds: bounds, pageInfo: [:])
                // An image made from JPEG data goes into the PDF as the JPEG itself (DCTDecode).
                UIImage(cgImage: image).draw(in: bounds)
                for line in page.lines { drawInvisible(line, on: bounds, in: context.cgContext) }
            }
        }
        return finish(data, title: title, version: version, created: created)
    }

    /// The long side is 842 pt (A4); the short side follows the image.
    static func pageSize(width: Int, height: Int) -> CGSize {
        let w = CGFloat(width), h = CGFloat(height)
        return w >= h ? CGSize(width: longSide, height: (longSide * h / w).rounded()) : CGSize(width: (longSide * w / h).rounded(), height: longSide)
    }

    /// Draws a line in render mode 3 (invisible), stretched to fill its box.
    private static func drawInvisible(_ line: TextLine, on page: CGRect, in context: CGContext) {
        let box = CGRect(
            x: line.box.minX * page.width, y: line.box.minY * page.height,
            width: line.box.width * page.width, height: line.box.height * page.height)
        guard box.width > 1, box.height > 1 else { return }
        let font = CTFontCreateWithName("Helvetica" as CFString, box.height, nil)
        let text = NSAttributedString(string: line.text, attributes: [.font: font])
        let ctLine = CTLineCreateWithAttributedString(text)
        let width = CTLineGetTypographicBounds(ctLine, nil, nil, nil)
        guard width > 0 else { return }
        context.saveGState()
        context.textMatrix = .identity
        // UIKit's PDF context counts from the top; text is drawn from the baseline upwards.
        context.translateBy(x: box.minX, y: box.maxY - CTFontGetDescent(font))
        context.scaleBy(x: box.width / width, y: -1)
        context.setTextDrawingMode(.invisible)
        context.textPosition = .zero
        CTLineDraw(ctLine, context)
        context.restoreGState()
    }

    /// Core Graphics cannot set the producer or the creation date, so PDFKit writes them. The
    /// header then says 1.7: nothing in the file needs more than 1.4, and 1.7 is what spec/pdf.md
    /// promises; the header has the same length, so no offset moves.
    private static func finish(_ data: Data, title: String, version: String, created: Date) -> Data {
        guard let document = PDFDocument(data: data) else { return data }
        var attributes = document.documentAttributes ?? [:]
        attributes[PDFDocumentAttribute.titleAttribute] = title
        attributes[PDFDocumentAttribute.creatorAttribute] = "Open Scanner"
        attributes[PDFDocumentAttribute.producerAttribute] = "Open Scanner \(version)"
        attributes[PDFDocumentAttribute.creationDateAttribute] = created
        attributes[PDFDocumentAttribute.modificationDateAttribute] = created
        document.documentAttributes = attributes
        guard var out = document.dataRepresentation() else { return data }
        let header = Array("%PDF-1.".utf8)
        if out.count > 8, Array(out.prefix(header.count)) == header {
            out[out.startIndex + header.count] = UInt8(ascii: "7")
        }
        return out
    }
}
