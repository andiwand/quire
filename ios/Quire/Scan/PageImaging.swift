import CoreImage
import CoreImage.CIFilterBuiltins
import ImageIO
import UniformTypeIdentifiers
import Vision

/// What a drawn page depends on. A look of nil draws the straightened page without a look, for
/// reading the text.
struct RenderRequest: Hashable, Sendable {
    var geometry: PageGeometry
    var look: Look?
    var keptWhole: Bool
    var maxSide: Int
    /// The part under the page (spec/pages.md): both are drawn on one A4 page.
    var under: PagePart? = nil
}

/// Finding, straightening, cleaning and reading a page. Everything runs on the phone, with Vision
/// and Core Image; the functions are pure and run off the main thread.
enum PageImaging {
    /// CIContext is thread-safe (Core Image Programming Guide), so one context serves all threads.
    nonisolated(unsafe) private static let context = CIContext(options: [.cacheIntermediates: false])

    /// The photo upright (EXIF orientation applied), at most `maxSide` pixels on the long side.
    static func load(_ url: URL, maxSide: Int) -> CGImage? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxSide,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        return CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary)
    }

    /// Writes an image as JPEG. A grey image stays grey.
    static func jpeg(_ image: CGImage, quality: Double) -> Data? {
        let data = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil)
        else { return nil }
        CGImageDestinationAddImage(destination, image, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
        return CGImageDestinationFinalize(destination) ? data as Data : nil
    }

    // MARK: - Drawing a page

    /// The page straightened by its corners, turned, cleaned with its look, and scaled down.
    static func render(_ request: RenderRequest) -> CGImage? { renderPage(request)?.image }

    /// The page drawn, with the look it was drawn with: Auto as it chose (nil without a look).
    static func renderPage(_ request: RenderRequest) -> (image: CGImage, look: Look?)? {
        if let under = request.under { return renderCombined(request, under: under) }
        guard var image = straightened(request.geometry, maxSide: request.maxSide) else { return nil }
        var look = request.look
        if look == .auto { look = autoLook(image, keptWhole: request.keptWhole) }
        if let look { image = apply(look, to: image, keptWhole: request.keptWhole) }
        let longSide = max(image.extent.width, image.extent.height)
        if longSide > CGFloat(request.maxSide) {
            let scale = CGFloat(request.maxSide) / longSide
            image = image.applyingFilter("CILanczosScaleTransform", parameters: [kCIInputScaleKey: scale])
        }
        let extent = image.extent.integral
        let drawn =
            look == .bw
            ? context.createCGImage(image, from: extent, format: .L8, colorSpace: CGColorSpaceCreateDeviceGray())
            : context.createCGImage(image, from: extent)
        return drawn.map { ($0, look) }
    }

    /// The photo's page straightened and turned, with its origin at zero.
    private static func straightened(_ geometry: PageGeometry, maxSide: Int) -> CIImage? {
        // Straightening throws away the area around the page, so load more pixels than are drawn.
        guard let photo = load(geometry.source, maxSide: min(maxSide * 2, 4096)) else { return nil }
        var image = CIImage(cgImage: photo)
        if let quad = geometry.quad { image = straighten(image, quad) }
        image = image.oriented(orientation(quarterTurns: geometry.rotation))
        return image.transformed(by: CGAffineTransform(translationX: -image.extent.minX, y: -image.extent.minY))
    }

    /// Two pages on one (spec/pages.md): A4 portrait in white at the long side of the request, the
    /// page in the upper half and the part under it in the lower half (CombinedPage). The look
    /// applies to both; Auto picks one for both (Look.combined).
    private static func renderCombined(_ request: RenderRequest, under: PagePart) -> (image: CGImage, look: Look?)? {
        guard let upper = straightened(request.geometry, maxSide: request.maxSide),
            let lower = straightened(under.geometry, maxSide: request.maxSide)
        else { return nil }
        let parts = [(upper, request.keptWhole), (lower, under.keptWhole)]
        var look = request.look
        if look == .auto { look = Look.combined(parts.map { autoLook($0.0, keptWhole: $0.1) }) }
        let (width, height) = CombinedPage.pixels(longSide: request.maxSide)
        let pixelsPerMM = CGFloat(height) / CombinedPage.size.height
        let page = CGRect(x: 0, y: 0, width: width, height: height)
        var image = CIImage(color: .white).cropped(to: page)
        for (half, (part, keptWhole)) in parts.enumerated() {
            let cleaned = look.map { apply($0, to: part, keptWhole: keptWhole) } ?? part
            let size = cleaned.extent.size
            guard size.width >= 1, size.height >= 1 else { continue }
            let frame = CombinedPage.frame(of: size, half: half)
            let target = CGRect(
                x: (frame.minX * pixelsPerMM).rounded(), y: (frame.minY * pixelsPerMM).rounded(),
                width: (frame.width * pixelsPerMM).rounded(), height: (frame.height * pixelsPerMM).rounded())
            let scaleY = target.height / size.height
            let scaled = cleaned.applyingFilter(
                "CILanczosScaleTransform",
                parameters: [kCIInputScaleKey: scaleY, kCIInputAspectRatioKey: (target.width / size.width) / scaleY])
            // Core Image counts from the bottom left.
            let placed = scaled
                .transformed(by: CGAffineTransform(translationX: -scaled.extent.minX, y: -scaled.extent.minY))
                .cropped(to: CGRect(origin: .zero, size: target.size))
                .transformed(by: CGAffineTransform(translationX: target.minX, y: CGFloat(height) - target.maxY))
            image = placed.composited(over: image)
        }
        image = image.cropped(to: page)
        let drawn =
            look == .bw
            ? context.createCGImage(image, from: page, format: .L8, colorSpace: CGColorSpaceCreateDeviceGray())
            : context.createCGImage(image, from: page)
        return drawn.map { ($0, look) }
    }

    /// The size of a photo as it is shown (its EXIF orientation applied), read from its header.
    static func pixelSize(of url: URL) -> CGSize? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
            let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
            let width = properties[kCGImagePropertyPixelWidth] as? Int,
            let height = properties[kCGImagePropertyPixelHeight] as? Int
        else { return nil }
        let orientation = properties[kCGImagePropertyOrientation] as? UInt32 ?? 1
        return orientation >= 5 ? CGSize(width: height, height: width) : CGSize(width: width, height: height)
    }

    /// The look Auto picks for a straightened page (spec/looks.md, Auto); a photo kept as is is Colour.
    static func autoLook(_ image: CIImage, keptWhole: Bool) -> Look {
        guard !keptWhole, let small = smallRGB(image) else { return .colour }
        return AutoLook.look(rgb: small.rgb, width: small.width, height: small.height)
    }

    /// The page cut out of the photo along its corners and made a rectangle.
    static func straighten(_ image: CIImage, _ quad: Quad) -> CIImage {
        let size = image.extent.size
        // Core Image counts from the bottom left.
        func point(_ p: CGPoint) -> CIVector { CIVector(x: p.x * size.width, y: (1 - p.y) * size.height) }
        let filter = CIFilter.perspectiveCorrection()
        filter.inputImage = image
        filter.topLeft = point(quad.topLeft).cgPointValue
        filter.topRight = point(quad.topRight).cgPointValue
        filter.bottomRight = point(quad.bottomRight).cgPointValue
        filter.bottomLeft = point(quad.bottomLeft).cgPointValue
        return filter.outputImage ?? image
    }

    private static func orientation(quarterTurns: Int) -> CGImagePropertyOrientation {
        switch ((quarterTurns % 4) + 4) % 4 {
        case 1: .right
        case 2: .down
        case 3: .left
        default: .up
        }
    }

    /// The looks (spec/looks.md): Colour makes the paper the same white everywhere and keeps the
    /// colours, Grey does the same without colour, B&W divides out the shadows and keeps only the ink.
    static func apply(_ look: Look, to image: CIImage, keptWhole: Bool) -> CIImage {
        let look = look == .auto ? autoLook(image, keptWhole: keptWhole) : look
        // A photo without a page is a picture, not paper: Colour leaves it as it is.
        let evened = keptWhole ? image : even(image)
        if look == .colour { return evened }
        let controls = CIFilter.colorControls()
        controls.inputImage = evened
        controls.saturation = 0
        let grey = controls.outputImage ?? evened
        if look == .grey { return grey }
        // The paper around each point is its blurred surroundings; ink is much darker than that.
        let radius = max(grey.extent.width, grey.extent.height) / 60
        let paper = grey.clampedToExtent().applyingGaussianBlur(sigma: radius).cropped(to: grey.extent)
        // The divide blend divides the background by the input: the page by its paper.
        let divided = paper.applyingFilter("CIDivideBlendMode", parameters: [kCIInputBackgroundImageKey: grey])
        let threshold = CIFilter.colorThreshold()
        threshold.inputImage = divided
        threshold.threshold = 0.8
        return (threshold.outputImage ?? grey).cropped(to: grey.extent)
    }

    /// The page divided by the light on its paper (PaperLight), then the levels: the darkest ink
    /// black, the paper white. Pages under any light come out with the same white paper.
    static func even(_ image: CIImage) -> CIImage {
        let extent = image.extent
        guard let small = smallRGB(image) else { return image }
        let sRGB = CGColorSpace(name: CGColorSpace.sRGB)!
        let light = PaperLight(rgb: small.rgb, width: small.width, height: small.height)
        // The paper as an image of one pixel per cell, stretched over the page.
        var grid = [Float](repeating: 1, count: light.columns * light.rows * 4)
        for i in 0..<light.columns * light.rows {
            for k in 0..<3 { grid[i * 4 + k] = light.paper[i * 3 + k] }
        }
        let gridImage = CIImage(
            bitmapData: grid.withUnsafeBytes { Data($0) }, bytesPerRow: light.columns * 16,
            size: CGSize(width: light.columns, height: light.rows), format: .RGBAf, colorSpace: sRGB)
        let paper = gridImage.samplingLinear().clampedToExtent()
            .transformed(by: CGAffineTransform(scaleX: extent.width / CGFloat(light.columns), y: extent.height / CGFloat(light.rows)))
            .transformed(by: CGAffineTransform(translationX: extent.minX, y: extent.minY))
            .cropped(to: extent)
        // The divide blend divides the background by the input: the page by its paper.
        let divided = paper.applyingFilter("CIDivideBlendMode", parameters: [kCIInputBackgroundImageKey: image])
        // The levels, in sRGB values as PaperLight counts them.
        let gain = CGFloat(1 / (PaperLight.white - light.black))
        let offset = -CGFloat(light.black) * gain
        let levels = CIFilter.colorMatrix()
        levels.inputImage = divided.applyingFilter("CILinearToSRGBToneCurve")
        levels.rVector = CIVector(x: gain, y: 0, z: 0, w: 0)
        levels.gVector = CIVector(x: 0, y: gain, z: 0, w: 0)
        levels.bVector = CIVector(x: 0, y: 0, z: gain, w: 0)
        levels.biasVector = CIVector(x: offset, y: offset, z: offset, w: 0)
        let clamped = (levels.outputImage ?? divided).applyingFilter("CIColorClamp")
        return clamped.applyingFilter("CISRGBToneCurveToLinear").cropped(to: extent)
    }

    /// The small copy PaperLight looks at: at most PaperLight.side pixels on the long side, three
    /// sRGB floats (0...1) a pixel. Nil for an image smaller than 8 pixels.
    static func smallRGB(_ image: CIImage) -> (rgb: [Float], width: Int, height: Int)? {
        let extent = image.extent
        guard extent.width >= 8, extent.height >= 8 else { return nil }
        let scale = min(1, CGFloat(PaperLight.side) / max(extent.width, extent.height))
        let width = max(1, Int(extent.width * scale)), height = max(1, Int(extent.height * scale))
        let small = image.transformed(by: CGAffineTransform(scaleX: CGFloat(width) / extent.width, y: CGFloat(height) / extent.height))
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        context.render(
            small, toBitmap: &bytes, rowBytes: width * 4,
            bounds: CGRect(x: small.extent.minX, y: small.extent.minY, width: CGFloat(width), height: CGFloat(height)),
            format: .RGBA8, colorSpace: CGColorSpace(name: CGColorSpace.sRGB)!)
        var rgb = [Float](repeating: 0, count: width * height * 3)
        for i in 0..<width * height {
            for k in 0..<3 { rgb[i * 3 + k] = Float(bytes[i * 4 + k]) / 255 }
        }
        return (rgb, width, height)
    }

    // MARK: - Finding the page

    /// The corners of the paper in a photo, or nil if there is no page in it.
    static func detect(in image: CGImage) -> Quad? {
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        let segmentation = VNDetectDocumentSegmentationRequest()
        if (try? handler.perform([segmentation])) != nil, let found = segmentation.results?.first,
            found.confidence > 0.6, let quad = quad(of: found), quad.area > 0.1
        {
            return quad
        }
        // The segmentation needs the Neural Engine; plain rectangles work everywhere.
        let rectangles = VNDetectRectanglesRequest()
        rectangles.minimumConfidence = 0.7
        rectangles.minimumSize = 0.3
        rectangles.minimumAspectRatio = 0.3
        rectangles.quadratureTolerance = 30
        rectangles.maximumObservations = 1
        guard (try? handler.perform([rectangles])) != nil, let found = rectangles.results?.first,
            let quad = quad(of: found), quad.area > 0.1
        else { return nil }
        return quad
    }

    private static func quad(of found: VNRectangleObservation) -> Quad? {
        // Vision counts from the bottom left.
        func flip(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x, y: 1 - p.y) }
        return Quad(
            topLeft: flip(found.topLeft), topRight: flip(found.topRight),
            bottomRight: flip(found.bottomRight), bottomLeft: flip(found.bottomLeft))
    }

    // MARK: - Reading the text

    /// The lines of text on a page, with the languages to read in order of preference.
    static func read(_ image: CGImage, languages: [String]) -> [TextLine] {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = true
        if !languages.isEmpty { request.recognitionLanguages = languages }
        let handler = VNImageRequestHandler(cgImage: image, options: [:])
        guard (try? handler.perform([request])) != nil else { return [] }
        return (request.results ?? []).compactMap { found in
            guard let text = found.topCandidates(1).first?.string, !text.isEmpty else { return nil }
            let box = found.boundingBox
            return TextLine(text: text, box: CGRect(x: box.minX, y: 1 - box.maxY, width: box.width, height: box.height))
        }
    }
}

/// Draws pages off the main thread and keeps the recent ones.
final class PageRenderer: @unchecked Sendable {
    static let shared = PageRenderer()

    // NSCache is thread-safe; that is why this class can be shared.
    private let cache = NSCache<NSString, CGImage>()

    /// At most about 150 MB of pixels: a page for One page alone is about 14 MB.
    init() { cache.totalCostLimit = 150 << 20 }

    func image(_ request: RenderRequest) async -> CGImage? {
        let key = String(describing: request) as NSString
        if let image = cache.object(forKey: key) { return image }
        let image = await Task.detached(priority: .userInitiated) { PageImaging.render(request) }.value
        if let image { cache.setObject(image, forKey: key, cost: image.bytesPerRow * image.height) }
        return image
    }
}
