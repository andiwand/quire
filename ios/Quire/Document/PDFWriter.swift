import CoreText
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

    /// Core Graphics writes its own producer and the time of writing, and PDFKit keeps them on some
    /// iOS versions, so an incremental update (PDF 1.7, 7.5.6) appends a new document information
    /// dictionary. The header then says 1.7: it has the same length, so no offset moves.
    private static func finish(_ data: Data, title: String, version: String, created: Date) -> Data {
        var out = data
        let header = Array("%PDF-1.".utf8)
        guard out.count > header.count + 1, Array(out.prefix(header.count)) == header else { return data }
        out[out.startIndex + header.count] = UInt8(ascii: "7")

        // The last trailer: the catalogue, the number of objects, the file id and the old xref.
        let tail = String(decoding: out.suffix(4096), as: UTF8.self)
        guard let trailer = tail.range(of: "trailer", options: .backwards).map({ String(tail[$0.upperBound...]) }),
            let size = match(#"/Size\s+(\d+)"#, in: trailer).flatMap({ Int($0) }),
            let root = match(#"/Root\s+(\d+\s+\d+\s+R)"#, in: trailer),
            let previous = match(#"startxref\s+(\d+)"#, in: trailer)
        else { return data }
        let id = match(#"(/ID\s*\[[^\]]*\])"#, in: trailer).map { " \($0)" } ?? ""

        let date = pdfDate(created)
        let object = size
        let info =
            "\(object) 0 obj\n<< /Title \(pdfString(title)) /Creator \(pdfString("Open Scanner")) "
            + "/Producer \(pdfString("Open Scanner \(version)")) /CreationDate (\(date)) /ModDate (\(date)) >>\nendobj\n"
        if out.last != UInt8(ascii: "\n") { out.append(UInt8(ascii: "\n")) }
        let infoOffset = out.count
        out.append(Data(info.utf8))
        let xrefOffset = out.count
        let update =
            "xref\n\(object) 1\n\(String(format: "%010d", infoOffset)) 00000 n \n"
            + "trailer\n<< /Size \(object + 1) /Root \(root) /Info \(object) 0 R /Prev \(previous)\(id) >>\n"
            + "startxref\n\(xrefOffset)\n%%EOF\n"
        out.append(Data(update.utf8))
        return out
    }

    /// The first group of a regular expression in a text.
    private static func match(_ pattern: String, in text: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: pattern),
            let found = regex.firstMatch(in: text, range: NSRange(text.startIndex..., in: text)),
            let range = Range(found.range(at: 1), in: text)
        else { return nil }
        return String(text[range])
    }

    /// A text string in UTF-16BE with its byte order mark, as hex, so any character fits.
    private static func pdfString(_ text: String) -> String {
        "<FEFF" + text.utf16.map { String(format: "%04X", $0) }.joined() + ">"
    }

    /// `D:YYYYMMDDHHmmSS+00'00'`, in UTC.
    private static func pdfDate(_ date: Date) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let c = calendar.dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
        return String(
            format: "D:%04d%02d%02d%02d%02d%02d+00'00'", c.year ?? 0, c.month ?? 0, c.day ?? 0, c.hour ?? 0, c.minute ?? 0,
            c.second ?? 0)
    }
}
