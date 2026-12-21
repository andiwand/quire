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

    /// The same page under a warm lamp with a shadow and under daylight comes out the same, with
    /// white paper.
    func testColourEvensTheLight() throws {
        func page(_ light: (Float, Float) -> [Float]) -> CIImage {
            let size = CGSize(width: 600, height: 800)
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
                for y in stride(from: 0, to: 800, by: 8) {
                    for x in stride(from: 0, to: 600, by: 8) {
                        let l = light(Float(x) / 600, Float(y) / 800)
                        // Lines of ink in the upper half, paper elsewhere.
                        let ink: CGFloat = (y < 400 && y % 32 == 0 && x > 40 && x < 560) ? 0.08 : 0.9
                        UIColor(red: ink * CGFloat(l[0]), green: ink * CGFloat(l[1]), blue: ink * CGFloat(l[2]), alpha: 1).setFill()
                        context.fill(CGRect(x: x, y: y, width: 8, height: 8))
                    }
                }
            }
            return CIImage(cgImage: image.cgImage!)
        }
        let context = CIContext()
        func pixels(_ image: CIImage) -> [UInt8] {
            var bytes = [UInt8](repeating: 0, count: 600 * 800 * 4)
            context.render(image, toBitmap: &bytes, rowBytes: 600 * 4, bounds: image.extent, format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB))
            return bytes
        }
        let warm = pixels(PageImaging.apply(.colour, to: page(PaperLightTests.lamp), keptWhole: false))
        let cool = pixels(PageImaging.apply(.colour, to: page(PaperLightTests.daylight), keptWhole: false))
        // The paper on the bright left, the dark right and in the shadow at the bottom.
        for (x, y) in [(20, 500), (580, 500), (300, 780), (580, 780)] {
            let i = (y * 600 + x) * 4
            XCTAssertTrue((0..<3).allSatisfy { warm[i + $0] > 240 }, "paper at \(x),\(y): \(warm[i..<i + 3])")
        }
        let ink = (64 * 600 + 300) * 4
        XCTAssertTrue((0..<3).allSatisfy { warm[ink + $0] < 70 }, "ink: \(warm[ink..<ink + 3])")
        let difference = zip(warm, cool).reduce(0) { $0 + abs(Int($1.0) - Int($1.1)) } / warm.count
        XCTAssertLessThan(difference, 8)
    }
}
