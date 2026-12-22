import CoreImage
import CoreImage.CIFilterBuiltins
import Foundation

/// The look of a flatbed scanner (spec/scanned.md): drawn on top of a page's look, only into the
/// PDF. The page is tilted a little, its toner softened, its paper made off-white with grain, and
/// its edges shaded like under a scanner lid. The numbers come from a random source seeded by the
/// page, so the same page always looks the same.
enum ScannedLook {
    /// The tilt, in degrees, either way.
    static let tilt: ClosedRange<Double> = 0.2...0.6
    /// The blur of the toner, in pixels at 2480 px on the long side.
    static let blur: CGFloat = 0.6
    static let contrast: CGFloat = 1.15
    static let paper: CGFloat = 0.96
    /// The standard deviation of the grain.
    static let grain: CGFloat = 0.015
    /// How much darker the very edge is, and over which part of the short side it fades.
    static let edge: CGFloat = 0.08
    static let edgeWidth: CGFloat = 0.015

    /// No colour management: the values are the sRGB values of the page, as the spec counts them.
    nonisolated(unsafe) private static let context = CIContext(options: [
        .workingColorSpace: NSNull(), .outputColorSpace: NSNull(), .cacheIntermediates: false,
        .workingFormat: NSNumber(value: CIFormat.RGBAf.rawValue),
    ])

    /// SplitMix64: a small random source that gives the same numbers for the same seed everywhere.
    struct Random {
        var state: UInt64
        mutating func next() -> UInt64 {
            state &+= 0x9E37_79B9_7F4A_7C15
            var z = state
            z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
            z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
            return z ^ (z >> 31)
        }
        /// 0 ..< 1.
        mutating func unit() -> Double { Double(next() >> 11) / Double(UInt64(1) << 53) }
    }

    /// The seed of a page: FNV-1a over the bytes of its id.
    static func seed(_ id: UUID) -> UInt64 {
        withUnsafeBytes(of: id.uuid) { bytes in
            bytes.reduce(0xCBF2_9CE4_8422_2325 as UInt64) { ($0 ^ UInt64($1)) &* 0x0000_0100_0000_01B3 }
        }
    }

    /// The tilt of a page in degrees, counterclockwise as the page is seen; and where its grain
    /// is taken from.
    static func numbers(for id: UUID) -> (degrees: Double, grain: CGPoint) {
        var random = Random(state: seed(id))
        let size = tilt.lowerBound + (tilt.upperBound - tilt.lowerBound) * random.unit()
        let sign: Double = random.unit() < 0.5 ? -1 : 1
        let grain = CGPoint(x: Double(random.next() % 8192), y: Double(random.next() % 8192))
        return (size * sign, grain)
    }

    /// The page as if it came out of a scanner. A grey page stays grey (one channel); a B&W page
    /// is grey here too and is made 1-bit again when it is written (PDFPageInput.Bits), where the
    /// tilt and the toner remain and the paper is white again.
    static func apply(to image: CGImage, id: UUID) -> CGImage? {
        let width = CGFloat(image.width), height = CGFloat(image.height)
        guard width >= 8, height >= 8 else { return nil }
        let extent = CGRect(x: 0, y: 0, width: width, height: height)
        let (degrees, grainOrigin) = numbers(for: id)
        let white = CIImage(color: CIColor(red: 1, green: 1, blue: 1)).cropped(to: extent)

        // 1. Tilt around the centre; the corners that come free are paper.
        let turn = CGAffineTransform(translationX: width / 2, y: height / 2)
            .rotated(by: degrees * .pi / 180)
            .translatedBy(x: -width / 2, y: -height / 2)
        var page = CIImage(cgImage: image, options: [.colorSpace: NSNull()]).transformed(by: turn).composited(over: white).cropped(to: extent)

        // 2. Toner: a slight blur, then a little more contrast around the middle grey.
        let sigma = blur * max(width, height) / 2480
        page = page.clampedToExtent().applyingGaussianBlur(sigma: sigma).cropped(to: extent)
        page = levels(page, gain: contrast, offset: 0.5 - 0.5 * contrast).applyingFilter("CIColorClamp")

        // 3. Paper: white becomes 0.96, plus grain the same in every channel. Three uniform numbers
        // (the colour of the random image; its alpha is random too, so it is set to one first)
        // added up are close to Gaussian: their sum has a standard deviation of sqrt(3 / 12). The
        // grain multiplies the page by 1 + grain / 0.96: on paper that adds the grain, on ink less.
        page = levels(page, gain: paper, offset: 0)
        let k = grain / paper / sqrt(3.0 / 12.0)
        let noise = CIFilter.randomGenerator().outputImage!
            .transformed(by: CGAffineTransform(translationX: -grainOrigin.x, y: -grainOrigin.y))
            .settingAlphaOne(in: extent)
            .cropped(to: extent)
        let sum = CIVector(x: k, y: k, z: k, w: 0)
        let grey = CIFilter.colorMatrix()
        grey.inputImage = noise
        grey.rVector = sum
        grey.gVector = sum
        grey.bVector = sum
        grey.aVector = CIVector(x: 0, y: 0, z: 0, w: 0)
        grey.biasVector = CIVector(x: 1 - 1.5 * k, y: 1 - 1.5 * k, z: 1 - 1.5 * k, w: 1)
        page = grey.outputImage!.applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: page])

        // 4. The shadow of the lid along the four edges.
        let band = edgeWidth * min(width, height)
        let dark = CIColor(red: 1 - edge, green: 1 - edge, blue: 1 - edge)
        let light = CIColor(red: 1, green: 1, blue: 1)
        let edges: [(CGPoint, CGPoint)] = [
            (CGPoint(x: 0, y: 0), CGPoint(x: band, y: 0)),
            (CGPoint(x: width, y: 0), CGPoint(x: width - band, y: 0)),
            (CGPoint(x: 0, y: 0), CGPoint(x: 0, y: band)),
            (CGPoint(x: 0, y: height), CGPoint(x: 0, y: height - band)),
        ]
        for (from, to) in edges {
            let gradient = CIFilter.linearGradient()
            gradient.point0 = from
            gradient.point1 = to
            gradient.color0 = dark
            gradient.color1 = light
            page = gradient.outputImage!.cropped(to: extent)
                .applyingFilter("CIMultiplyCompositing", parameters: [kCIInputBackgroundImageKey: page])
        }
        page = page.applyingFilter("CIColorClamp").cropped(to: extent)

        return bitmap(page, width: image.width, height: image.height, grey: image.colorSpace?.model == .monochrome)
    }

    /// The values as they are (no colour matching), tagged sRGB, or grey with one channel.
    private static func bitmap(_ page: CIImage, width: Int, height: Int, grey: Bool) -> CGImage? {
        let channels = grey ? 1 : 4
        var bytes = Data(count: width * height * channels)
        bytes.withUnsafeMutableBytes { buffer in
            context.render(
                page, toBitmap: buffer.baseAddress!, rowBytes: width * channels,
                bounds: CGRect(x: 0, y: 0, width: width, height: height), format: grey ? .R8 : .RGBA8, colorSpace: nil)
        }
        guard let provider = CGDataProvider(data: bytes as CFData) else { return nil }
        let space = grey ? CGColorSpaceCreateDeviceGray() : CGColorSpace(name: CGColorSpace.sRGB)!
        let info = grey ? CGImageAlphaInfo.none.rawValue : CGImageAlphaInfo.noneSkipLast.rawValue
        return CGImage(
            width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 8 * channels, bytesPerRow: width * channels,
            space: space, bitmapInfo: CGBitmapInfo(rawValue: info), provider: provider, decode: nil, shouldInterpolate: true,
            intent: .defaultIntent)
    }

    /// value × gain + offset in each colour channel.
    private static func levels(_ image: CIImage, gain: CGFloat, offset: CGFloat) -> CIImage {
        let filter = CIFilter.colorMatrix()
        filter.inputImage = image
        filter.rVector = CIVector(x: gain, y: 0, z: 0, w: 0)
        filter.gVector = CIVector(x: 0, y: gain, z: 0, w: 0)
        filter.bVector = CIVector(x: 0, y: 0, z: gain, w: 0)
        filter.biasVector = CIVector(x: offset, y: offset, z: offset, w: 0)
        return filter.outputImage ?? image
    }
}
