import XCTest

@testable import Quire

/// Finding and straightening a page, on a photo drawn in the test: white paper on a dark table.
final class PageImagingTests: XCTestCase {
    private let corners = Quad(
        topLeft: CGPoint(x: 0.2, y: 0.15), topRight: CGPoint(x: 0.82, y: 0.2),
        bottomRight: CGPoint(x: 0.78, y: 0.85), bottomLeft: CGPoint(x: 0.15, y: 0.8))

    private func photo() throws -> URL {
        let size = CGSize(width: 1200, height: 1600)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor(red: 0.3, green: 0.2, blue: 0.12, alpha: 1).setFill()
            context.fill(CGRect(origin: .zero, size: size))
            let page = UIBezierPath()
            let points = corners.points.map { CGPoint(x: $0.x * size.width, y: $0.y * size.height) }
            page.move(to: points[0])
            for point in points.dropFirst() { page.addLine(to: point) }
            page.close()
            UIColor.white.setFill()
            page.fill()
        }
        let url = URL.temporaryDirectory.appending(path: "photo-\(UUID().uuidString).jpg")
        try XCTUnwrap(image.jpegData(compressionQuality: 0.9)).write(to: url)
        return url
    }

    func testThePageIsFound() throws {
        let image = try XCTUnwrap(PageImaging.load(try photo(), maxSide: 1600))
        let found = try XCTUnwrap(PageImaging.detect(in: image))
        for (a, b) in zip(found.points, corners.points) {
            XCTAssertEqual(a.x, b.x, accuracy: 0.03)
            XCTAssertEqual(a.y, b.y, accuracy: 0.03)
        }
    }

    func testThePageIsStraightenedAndTurned() throws {
        let url = try photo()
        let upright = try XCTUnwrap(PageImaging.render(
            RenderRequest(geometry: PageGeometry(source: url, quad: corners, rotation: 0), look: .bw, keptWhole: false, maxSide: 1000)))
        XCTAssertGreaterThan(upright.height, upright.width)
        XCTAssertEqual(max(upright.width, upright.height), 1000)
        // B&W pages are grey images.
        XCTAssertEqual(upright.colorSpace?.model, .monochrome)
        let turned = try XCTUnwrap(PageImaging.render(
            RenderRequest(geometry: PageGeometry(source: url, quad: corners, rotation: 1), look: .colour, keptWhole: false, maxSide: 1000)))
        XCTAssertGreaterThan(turned.width, turned.height)
    }
}
