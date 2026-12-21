import CoreGraphics

/// Two pages on one A4 page (spec/pages.md), for the two sides of an ID card: where each part is
/// drawn, in millimetres and in fractions of the page.
enum CombinedPage {
    /// A4 portrait, in millimetres.
    static let size = CGSize(width: 210, height: 297)
    /// An ID card (ISO/IEC 7810 ID-1), landscape, in millimetres.
    static let card = CGSize(width: 85.6, height: 54)
    /// A part whose long side divided by its short side is in this range is a card.
    static let cardRatio: ClosedRange<CGFloat> = 1.45...1.75
    /// Around a part that is not a card, in its half.
    static let margin: CGFloat = 10

    /// The pixels of the page for a long side of `longSide` pixels.
    static func pixels(longSide: Int) -> (width: Int, height: Int) {
        (Int((CGFloat(longSide) * size.width / size.height).rounded()), longSide)
    }

    /// Where a part of the shape `part` is drawn in its half (0: upper, 1: lower), in millimetres
    /// from the top left: a card at its real size, anything else as large as fits with the margins,
    /// centred in the half.
    static func frame(of part: CGSize, half: Int) -> CGRect {
        let halfRect = CGRect(x: 0, y: CGFloat(half) * size.height / 2, width: size.width, height: size.height / 2)
        let long = max(part.width, part.height), short = min(part.width, part.height)
        var drawn: CGSize
        if short > 0, cardRatio.contains(long / short) {
            drawn = part.width >= part.height ? card : CGSize(width: card.height, height: card.width)
        } else if part.width > 0, part.height > 0 {
            let box = halfRect.insetBy(dx: margin, dy: margin)
            let scale = min(box.width / part.width, box.height / part.height)
            drawn = CGSize(width: part.width * scale, height: part.height * scale)
        } else {
            drawn = .zero
        }
        return CGRect(
            x: halfRect.midX - drawn.width / 2, y: halfRect.midY - drawn.height / 2, width: drawn.width, height: drawn.height)
    }

    /// The frame of a part as fractions of the page (0…1, from the top left).
    static func fraction(of part: CGSize, half: Int) -> CGRect {
        let mm = frame(of: part, half: half)
        return CGRect(
            x: mm.minX / size.width, y: mm.minY / size.height, width: mm.width / size.width, height: mm.height / size.height)
    }

    /// The lines read on a part, placed where the part is drawn on the page.
    static func place(_ lines: [TextLine], in frame: CGRect) -> [TextLine] {
        lines.map { line in
            TextLine(
                text: line.text,
                box: CGRect(
                    x: frame.minX + line.box.minX * frame.width, y: frame.minY + line.box.minY * frame.height,
                    width: line.box.width * frame.width, height: line.box.height * frame.height))
        }
    }
}

extension Quad {
    /// The corners as the page is shown after `quarterTurns` turns clockwise: the shown top left
    /// first.
    func turned(_ quarterTurns: Int) -> Quad {
        let r = ((quarterTurns % 4) + 4) % 4
        var turned = self
        turned.points = (0..<4).map { points[($0 - r + 4) % 4] }
        return turned
    }

    /// A two-page spread cut at the middle of its top and of its bottom edge, as the page is shown
    /// after `quarterTurns` turns: the left half and the right half, each in the photo's corners.
    func halves(quarterTurns: Int) -> (left: Quad, right: Quad) {
        let shown = turned(quarterTurns)
        func middle(_ a: CGPoint, _ b: CGPoint) -> CGPoint { CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2) }
        let top = middle(shown.topLeft, shown.topRight), bottom = middle(shown.bottomLeft, shown.bottomRight)
        let left = Quad(topLeft: shown.topLeft, topRight: top, bottomRight: bottom, bottomLeft: shown.bottomLeft)
        let right = Quad(topLeft: top, topRight: shown.topRight, bottomRight: shown.bottomRight, bottomLeft: bottom)
        return (left.turned(-quarterTurns), right.turned(-quarterTurns))
    }
}

extension Look {
    /// The look Auto picks for two pages on one: Colour if either part is Colour, else Grey if
    /// either is Grey, else B&W.
    static func combined(_ looks: [Look]) -> Look {
        if looks.contains(.colour) { return .colour }
        return looks.contains(.grey) ? .grey : .bw
    }
}
