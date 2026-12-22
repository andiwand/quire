import CoreText
import UIKit

/// A page of the PDF: the image of the page and the text read on it.
struct PDFPageInput: Sendable {
    enum Image: Sendable {
        /// A Colour or Grey page.
        case jpeg(Data)
        /// A B&W page, one bit a pixel.
        case bits(Bits)
    }

    /// A black-and-white image packed eight pixels to a byte, each row starting on a new byte; a
    /// set bit is white (DeviceGray, 0 is black).
    struct Bits: Sendable {
        var width: Int
        var height: Int
        var data: Data

        var bytesPerRow: Int { (width + 7) / 8 }

        /// Packs a grey image: a pixel lighter than half grey is white.
        init?(_ image: CGImage) {
            let width = image.width, height = image.height
            guard width > 0, height > 0 else { return nil }
            var grey = [UInt8](repeating: 0, count: width * height)
            let drawn = grey.withUnsafeMutableBytes { buffer -> Bool in
                guard
                    let context = CGContext(
                        data: buffer.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width,
                        space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue)
                else { return false }
                context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
                return true
            }
            guard drawn else { return nil }
            let rowBytes = (width + 7) / 8
            var packed = [UInt8](repeating: 0, count: rowBytes * height)
            for y in 0..<height {
                let row = y * width, out = y * rowBytes
                for x in 0..<width where grey[row + x] >= 128 {
                    packed[out + (x >> 3)] |= 0x80 >> UInt8(x & 7)
                }
            }
            self.init(width: width, height: height, data: Data(packed))
        }

        init(width: Int, height: Int, data: Data) {
            self.width = width
            self.height = height
            self.data = data
        }

        /// A 1-bit DeviceGray image. Core Graphics cannot draw into one, but it can be made from
        /// the bytes, and the PDF keeps it at one bit (FlateDecode).
        var cgImage: CGImage? {
            guard data.count >= bytesPerRow * height, let provider = CGDataProvider(data: data as CFData) else { return nil }
            return CGImage(
                width: width, height: height, bitsPerComponent: 1, bitsPerPixel: 1, bytesPerRow: bytesPerRow,
                space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.none.rawValue),
                provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        }
    }

    var image: Image
    var lines: [TextLine]

    init(image: Image, lines: [TextLine]) {
        self.image = image
        self.lines = lines
    }

    init(jpeg: Data, lines: [TextLine]) { self.init(image: .jpeg(jpeg), lines: lines) }
}

/// Writes the PDF of spec/pdf.md: one page per scanned page, the long side 842 pt, the page image,
/// and every line of text drawn invisibly over its place, so the text can be searched and copied.
enum PDFWriter {
    static let longSide: CGFloat = 842

    /// With a `password`, the PDF is encrypted (spec/pdf.md): the password opens it, and printing
    /// and copying are allowed once it is open. The password is not kept anywhere.
    static func write(pages: [PDFPageInput], title: String, version: String, created: Date, password: String? = nil) -> Data {
        let format = UIGraphicsPDFRendererFormat()
        var info: [String: Any] = [
            kCGPDFContextTitle as String: title,
            kCGPDFContextCreator as String: "Open Scanner",
        ]
        if let password, !password.isEmpty {
            info[kCGPDFContextUserPassword as String] = password
            info[kCGPDFContextOwnerPassword as String] = password
            info[kCGPDFContextAllowsPrinting as String] = true
            info[kCGPDFContextAllowsCopying as String] = true
            info[kCGPDFContextEncryptionKeyLength as String] = 128
        }
        format.documentInfo = info
        let renderer = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842), format: format)
        let data = renderer.pdfData { context in
            for page in pages {
                guard let image = cgImage(page.image) else { continue }
                let size = pageSize(width: image.width, height: image.height)
                let bounds = CGRect(origin: .zero, size: size)
                context.beginPage(withBounds: bounds, pageInfo: [:])
                // An image made from JPEG data goes into the PDF as the JPEG itself (DCTDecode); a
                // 1-bit image stays 1-bit.
                UIImage(cgImage: image).draw(in: bounds)
                for line in page.lines { drawInvisible(line, on: bounds, in: context.cgContext) }
            }
        }
        guard password?.isEmpty ?? true else { return encryptedHeader(data) }
        return finish(data, title: title, version: version, created: created)
    }

    /// An encrypted PDF keeps the document information Core Graphics wrote (the title and the
    /// creator, encrypted with the rest): an appended one would have to be encrypted with the
    /// file's key. Only the header says 1.7.
    private static func encryptedHeader(_ data: Data) -> Data {
        var out = data
        let header = Array("%PDF-1.".utf8)
        guard out.count > header.count + 1, Array(out.prefix(header.count)) == header else { return data }
        out[out.startIndex + header.count] = UInt8(ascii: "7")
        return out
    }

    private static func cgImage(_ image: PDFPageInput.Image) -> CGImage? {
        switch image {
        case .jpeg(let jpeg):
            guard let provider = CGDataProvider(data: jpeg as CFData) else { return nil }
            return CGImage(jpegDataProviderSource: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
        case .bits(let bits):
            return bits.cgImage
        }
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
