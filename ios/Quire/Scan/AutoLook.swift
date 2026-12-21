import Foundation

/// The look Auto picks for a page (spec/looks.md, Auto), from the small evened copy of the page:
/// Colour if some of it is coloured, else B&W if almost nothing is a flat mid-grey, else Grey. Plain
/// Swift on the rgb values of the small copy; the Android app uses the same numbers.
enum AutoLook {
    /// A pixel is coloured when its channels differ by more than this.
    static let spread: Float = 0.15
    /// Colour when more than this share of the pixels is coloured.
    static let colouredShare: Float = 0.002
    /// Mid-grey: a grey in this range, for the pixel and all its 8 neighbours.
    static let midGrey: ClosedRange<Float> = 0.25...0.75
    /// B&W when less than this share of the pixels is mid-grey.
    static let greyShare: Float = 0.01

    /// What was measured on a page, and the look it gives.
    struct Measure: Sendable {
        /// The share of coloured pixels, 0...1.
        var coloured: Float
        /// The share of mid-grey pixels (with their neighbours), 0...1.
        var grey: Float

        var look: Look {
            if coloured > AutoLook.colouredShare { return .colour }
            return grey < AutoLook.greyShare ? .bw : .grey
        }
    }

    /// The look for a page of `width` × `height` pixels (at most PaperLight.side on the long
    /// side), `rgb` three sRGB floats (0...1) each, as photographed: it is evened first.
    static func look(rgb: [Float], width: Int, height: Int) -> Look { measure(rgb: rgb, width: width, height: height).look }

    static func measure(rgb: [Float], width: Int, height: Int) -> Measure {
        measure(evened: evened(rgb: rgb, width: width, height: height), width: width, height: height)
    }

    /// The page divided by the light on its paper, then the levels (PaperLight).
    static func evened(rgb: [Float], width: Int, height: Int) -> [Float] {
        let light = PaperLight(rgb: rgb, width: width, height: height)
        var out = rgb
        for y in 0..<height {
            let fy = (Float(y) + 0.5) / Float(height)
            for x in 0..<width {
                let fx = (Float(x) + 0.5) / Float(width)
                for k in 0..<3 {
                    let i = (y * width + x) * 3 + k
                    out[i] = light.even(rgb[i], x: fx, y: fy, k: k)
                }
            }
        }
        return out
    }

    /// The shares of coloured and of mid-grey pixels of an evened page. A pixel is mid-grey when it
    /// and its 8 neighbours are: the soft edges of letters lie between ink and paper and do not
    /// count, a flat grey area does. The pixels at the border have no 8 neighbours and are not.
    static func measure(evened rgb: [Float], width: Int, height: Int) -> Measure {
        let count = width * height
        guard count > 0, rgb.count == count * 3 else { return Measure(coloured: 0, grey: 0) }
        var coloured = 0
        var isMid = [Bool](repeating: false, count: count)
        for i in 0..<count {
            let r = rgb[i * 3], g = rgb[i * 3 + 1], b = rgb[i * 3 + 2]
            if max(r, g, b) - min(r, g, b) > spread { coloured += 1 }
            isMid[i] = midGrey.contains(0.299 * r + 0.587 * g + 0.114 * b)
        }
        var grey = 0
        if width > 2, height > 2 {
            for y in 1..<height - 1 {
                for x in 1..<width - 1 where isMid[y * width + x] {
                    var all = true
                    for dy in -1...1 where all {
                        for dx in -1...1 where !isMid[(y + dy) * width + x + dx] {
                            all = false
                            break
                        }
                    }
                    if all { grey += 1 }
                }
            }
        }
        return Measure(coloured: Float(coloured) / Float(count), grey: Float(grey) / Float(count))
    }
}
