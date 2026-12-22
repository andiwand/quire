import PDFKit
import UIKit

/// The pages of a PDF from Files (spec/scanned.md), drawn one at a time. A PDFDocument is not
/// safe to share between threads, so it is used by one task at a time, page after page.
final class PDFImport: @unchecked Sendable {
    enum Failure: Error, Equatable {
        case unreadable
        /// It has a password.
        case locked
    }

    /// The long side a page is drawn at, as the text is read.
    static let longSide: CGFloat = 2480
    /// At most this many pages are taken from one PDF.
    static let pageLimit = 100

    private let document: PDFDocument
    var pageCount: Int { document.pageCount }

    init(url: URL) throws {
        guard let document = PDFDocument(url: url) else { throw Failure.unreadable }
        guard !document.isLocked else { throw Failure.locked }
        self.document = document
    }

    /// The page drawn on white at 2480 px on the long side, turned as the PDF shows it, as JPEG.
    func jpeg(at index: Int) -> Data? {
        autoreleasepool {
            guard let page = document.page(at: index) else { return nil }
            let box = page.bounds(for: .cropBox)
            var size = box.size
            if abs(page.rotation) % 180 == 90 { size = CGSize(width: size.height, height: size.width) }
            guard size.width > 0, size.height > 0 else { return nil }
            let scale = Self.longSide / max(size.width, size.height)
            let pixels = CGSize(width: (size.width * scale).rounded(), height: (size.height * scale).rounded())
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            format.opaque = true
            format.preferredRange = .standard
            let image = UIGraphicsImageRenderer(size: pixels, format: format).image { context in
                UIColor.white.setFill()
                context.fill(CGRect(origin: .zero, size: pixels))
                // PDF counts from the bottom left; PDFKit applies the box and the page's turn.
                let cg = context.cgContext
                cg.translateBy(x: 0, y: pixels.height)
                cg.scaleBy(x: scale, y: -scale)
                page.draw(with: .cropBox, to: cg)
            }
            return image.cgImage.flatMap { PageImaging.jpeg($0, quality: 0.9) }
        }
    }
}
