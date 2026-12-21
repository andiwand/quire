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
    static func render(_ request: RenderRequest) -> CGImage? {
        // Straightening throws away the area around the page, so load more pixels than are drawn.
        guard let photo = load(request.geometry.source, maxSide: min(request.maxSide * 2, 4096)) else { return nil }
        var image = CIImage(cgImage: photo)
        if let quad = request.geometry.quad { image = straighten(image, quad) }
        image = image.oriented(orientation(quarterTurns: request.geometry.rotation))
        image = image.transformed(by: CGAffineTransform(translationX: -image.extent.minX, y: -image.extent.minY))
        if let look = request.look { image = apply(look, to: image, keptWhole: request.keptWhole) }
        let longSide = max(image.extent.width, image.extent.height)
        if longSide > CGFloat(request.maxSide) {
            let scale = CGFloat(request.maxSide) / longSide
            image = image.applyingFilter("CILanczosScaleTransform", parameters: [kCIInputScaleKey: scale])
        }
        let extent = image.extent.integral
        if request.look == .bw {
            return context.createCGImage(image, from: extent, format: .L8, colorSpace: CGColorSpaceCreateDeviceGray())
        }
        return context.createCGImage(image, from: extent)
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

    /// The looks: Colour evens the light and makes the paper white, Grey does the same without
    /// colour, B&W divides out the shadows and keeps only the ink.
    static func apply(_ look: Look, to image: CIImage, keptWhole: Bool) -> CIImage {
        // A photo without a page is a picture, not paper: Colour leaves it as it is.
        let enhanced: CIImage
        if keptWhole {
            enhanced = image
        } else {
            let enhancer = CIFilter.documentEnhancer()
            enhancer.inputImage = image
            enhancer.amount = 1
            enhanced = enhancer.outputImage ?? image
        }
        if look == .colour { return enhanced }
        let controls = CIFilter.colorControls()
        controls.inputImage = enhanced
        controls.saturation = 0
        controls.contrast = 1.05
        let grey = controls.outputImage ?? enhanced
        if look == .grey { return grey }
        // The paper around each point is its blurred surroundings; ink is much darker than that.
        let radius = max(grey.extent.width, grey.extent.height) / 60
        let paper = grey.clampedToExtent().applyingGaussianBlur(sigma: radius).cropped(to: grey.extent)
        // The divide blend divides the background by the input: the page by its paper.
        let evened = paper.applyingFilter("CIDivideBlendMode", parameters: [kCIInputBackgroundImageKey: grey])
        let threshold = CIFilter.colorThreshold()
        threshold.inputImage = evened
        threshold.threshold = 0.8
        return (threshold.outputImage ?? grey).cropped(to: grey.extent)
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
