import CoreGraphics
import Foundation

/// Whether a page may be blurry, and its print to find a page taken twice (spec/quality.md).
/// Plain Swift on the grey of the straightened page; the Android app computes the same numbers
/// (PageQuality.kt).
struct PageQuality: Hashable, Sendable {
    /// The long side the sharpness is measured at.
    static let side = 1000
    /// Below this sharpness a page may be blurry.
    static let blurry: Double = 100
    /// A page whose print is at least this similar to the page before may be the same page.
    static let same = 0.6
    /// The size of the print: cells across and down.
    static let printWidth = 96
    static let printHeight = 128
    /// The print is compared in tiles: across and down.
    private static let tilesAcross = 3
    private static let tilesDown = 4
    /// How far a tile is moved to find its best match, in cells (±23 px at 1000 px).
    private static let shift = 3
    /// A tile of a print with less spread (standard deviation) than this is empty.
    private static let empty = 0.01

    /// The variance of the Laplacian of the grey at 1000 px, the outer 5 % left out.
    let sharpness: Double
    /// The print, `printWidth` × `printHeight`.
    let print: [Float]

    var isBlurry: Bool { sharpness < Self.blurry }

    /// Whether two pages may be the same page.
    static func isSame(_ a: PageQuality, _ b: PageQuality) -> Bool { similarity(a.print, b.print) >= same }

    /// `grey`: 0.299 r + 0.587 g + 0.114 b in 0...255, row by row, of any size.
    init(grey: [Float], width: Int, height: Int) {
        precondition(grey.count == width * height && width > 0 && height > 0)
        let scale = Double(Self.side) / Double(max(width, height))
        let w = max(1, Int((Double(width) * scale).rounded()))
        let h = max(1, Int((Double(height) * scale).rounded()))
        let page = Self.areaAverage(grey, width: width, height: height, to: w, h)
        sharpness = Self.sharpness(page, width: w, height: h)
        print = Self.print(grey, width: width, height: height)
    }

    /// The variance of the 4-neighbour Laplacian, without the outer 5 % on each side.
    static func sharpness(_ grey: [Float], width: Int, height: Int) -> Double {
        let left = max(1, Int((Double(width) * 0.05).rounded()))
        let top = max(1, Int((Double(height) * 0.05).rounded()))
        guard width - left > left, height - top > top else { return 0 }
        var sum = 0.0, squares = 0.0, n = 0.0
        for y in top..<(height - top) {
            for x in left..<(width - left) {
                let i = y * width + x
                let l = Double(grey[i - 1] + grey[i + 1] + grey[i - width] + grey[i + width] - 4 * grey[i])
                sum += l
                squares += l * l
                n += 1
            }
        }
        let mean = sum / n
        return squares / n - mean * mean
    }

    /// The print of a page: its grey divided by the light on the paper (PaperLight, as the looks do,
    /// spec/looks.md), so the light does not matter; scaled to `printWidth` × `printHeight` (area
    /// average); smoothed twice with 1 2 1 each way; minus itself smoothed 8 times more, so only the
    /// shapes of the text and the edges are left, not the layout of the page.
    static func print(_ grey: [Float], width: Int, height: Int) -> [Float] {
        let scale = min(1, Double(PaperLight.side) / Double(max(width, height)))
        let w = max(1, Int((Double(width) * scale).rounded()))
        let h = max(1, Int((Double(height) * scale).rounded()))
        let values = areaAverage(grey, width: width, height: height, to: w, h).map { $0 / 255 }
        var rgb = [Float](repeating: 0, count: w * h * 3)
        for i in 0..<w * h { for k in 0..<3 { rgb[i * 3 + k] = values[i] } }
        let light = PaperLight(rgb: rgb, width: w, height: h)
        var even = [Float](repeating: 0, count: w * h)
        for y in 0..<h {
            for x in 0..<w {
                even[y * w + x] = light.even(
                    values[y * w + x], x: (Float(x) + 0.5) / Float(w), y: (Float(y) + 0.5) / Float(h), k: 0)
            }
        }
        var print = areaAverage(even, width: w, height: h, to: printWidth, printHeight)
        for _ in 0..<2 { print = smoothed(print) }
        var background = print
        for _ in 0..<8 { background = smoothed(background) }
        return zip(print, background).map { $0 - $1 }
    }

    /// How alike two prints are, -1...1: the print is cut into `tilesAcross` × `tilesDown` tiles;
    /// each tile that is not empty in one of them is matched (Pearson correlation) against the other
    /// print moved by up to `shift` cells each way, the best of these counts; the result is the
    /// worst tile. Two pages without anything on them are not alike (0).
    static func similarity(_ a: [Float], _ b: [Float]) -> Double {
        let w = printWidth, h = printHeight
        precondition(a.count == w * h && b.count == a.count)
        var worst = Double.greatestFiniteMagnitude
        for ty in 0..<tilesDown {
            for tx in 0..<tilesAcross {
                let x0 = tx * w / tilesAcross, x1 = (tx + 1) * w / tilesAcross
                let y0 = ty * h / tilesDown, y1 = (ty + 1) * h / tilesDown
                if spread(a, x0, y0, x1, y1) < empty && spread(b, x0, y0, x1, y1) < empty { continue }
                var best = -1.0
                for dy in -shift...shift {
                    for dx in -shift...shift {
                        var sa = 0.0, sb = 0.0, aa = 0.0, bb = 0.0, ab = 0.0, n = 0.0
                        for y in max(y0, -dy)..<min(y1, h - dy) {
                            for x in max(x0, -dx)..<min(x1, w - dx) {
                                let p = Double(a[y * w + x]), q = Double(b[(y + dy) * w + x + dx])
                                sa += p
                                sb += q
                                aa += p * p
                                bb += q * q
                                ab += p * q
                                n += 1
                            }
                        }
                        let va = aa / n - (sa / n) * (sa / n), vb = bb / n - (sb / n) * (sb / n)
                        let r = va <= 1e-12 || vb <= 1e-12 ? 0 : (ab / n - sa / n * sb / n) / (va * vb).squareRoot()
                        best = max(best, r)
                    }
                }
                worst = min(worst, best)
            }
        }
        return worst == .greatestFiniteMagnitude ? 0 : worst
    }

    /// The standard deviation of a tile of a print.
    private static func spread(_ p: [Float], _ x0: Int, _ y0: Int, _ x1: Int, _ y1: Int) -> Double {
        var s = 0.0, ss = 0.0
        for y in y0..<y1 {
            for x in x0..<x1 {
                let v = Double(p[y * printWidth + x])
                s += v
                ss += v * v
            }
        }
        let n = Double((x1 - x0) * (y1 - y0))
        return max(0, ss / n - (s / n) * (s / n)).squareRoot()
    }

    /// A print smoothed with 1 2 1 across and down, the edges repeated.
    private static func smoothed(_ p: [Float]) -> [Float] {
        let w = printWidth, h = printHeight
        var across = [Float](repeating: 0, count: p.count)
        for y in 0..<h {
            for x in 0..<w {
                let i = y * w
                across[i + x] = (p[i + max(0, x - 1)] + 2 * p[i + x] + p[i + min(w - 1, x + 1)]) / 4
            }
        }
        var out = [Float](repeating: 0, count: p.count)
        for y in 0..<h {
            for x in 0..<w {
                let up = across[max(0, y - 1) * w + x], down = across[min(h - 1, y + 1) * w + x]
                out[y * w + x] = (up + 2 * across[y * w + x] + down) / 4
            }
        }
        return out
    }

    /// Scales by the area average: each new pixel is the mean of the old pixels it covers, parts of
    /// a pixel counted by their part.
    static func areaAverage(_ grey: [Float], width: Int, height: Int, to newWidth: Int, _ newHeight: Int) -> [Float] {
        let columns = weights(from: width, to: newWidth)
        let rows = weights(from: height, to: newHeight)
        var across = [Float](repeating: 0, count: newWidth * height)
        for y in 0..<height {
            for (x, taps) in columns.enumerated() {
                var v: Float = 0
                for (i, w) in taps { v += grey[y * width + i] * w }
                across[y * newWidth + x] = v
            }
        }
        var out = [Float](repeating: 0, count: newWidth * newHeight)
        for (y, taps) in rows.enumerated() {
            for (i, w) in taps {
                for x in 0..<newWidth { out[y * newWidth + x] += across[i * newWidth + x] * w }
            }
        }
        return out
    }

    /// For each new pixel the old pixels it covers and their share.
    private static func weights(from old: Int, to new: Int) -> [[(Int, Float)]] {
        let step = Double(old) / Double(new)
        return (0..<new).map { j in
            let start = Double(j) * step, end = Double(j + 1) * step
            var taps: [(Int, Float)] = []
            var i = Int(start.rounded(.down))
            while Double(i) < end && i < old {
                let part = min(end, Double(i + 1)) - max(start, Double(i))
                if part > 1e-9 { taps.append((i, Float(part / step))) }
                i += 1
            }
            return taps
        }
    }
}

extension PageQuality {
    /// The quality of a drawn page (sRGB).
    init?(image: CGImage) {
        let width = image.width, height = image.height
        guard width > 0, height > 0, let sRGB = CGColorSpace(name: CGColorSpace.sRGB) else { return nil }
        var bytes = [UInt8](repeating: 0, count: width * height * 4)
        let drawn = bytes.withUnsafeMutableBytes { buffer -> Bool in
            guard
                let context = CGContext(
                    data: buffer.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                    space: sRGB, bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
            else { return false }
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        guard drawn else { return nil }
        var grey = [Float](repeating: 0, count: width * height)
        for i in 0..<width * height {
            grey[i] = 0.299 * Float(bytes[i * 4]) + 0.587 * Float(bytes[i * 4 + 1]) + 0.114 * Float(bytes[i * 4 + 2])
        }
        self.init(grey: grey, width: width, height: height)
    }
}

/// What a page is marked with on Pages and One page (spec/quality.md). A hint; the page is kept.
enum PageMark: Equatable, Sendable {
    /// The sharpness is below the line: Retake.
    case blurry
    /// The page looks like page `number`, the page before it: Delete.
    case same(as: Int)

    var text: String {
        switch self {
        case .blurry: String(localized: "This page may be blurry.")
        case .same(let number): String(localized: "Same as page \(number)?")
        }
    }
}
