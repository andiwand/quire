#if DEBUG
    import CoreImage
    import UIKit

    /// The fictional pages of the demo mode (spec/screenshots.md), drawn in code. Each page also
    /// gives the lines of its text where they were drawn, so the demo needs no text reading.
    enum DemoPages {
        enum Kind { case invoice, letter, contract }

        static let size = CGSize(width: 1240, height: 1754)
        private static let paper = UIColor(red: 0.992, green: 0.988, blue: 0.972, alpha: 1)
        private static let ink = UIColor(red: 0.13, green: 0.15, blue: 0.2, alpha: 1)
        private static let grey = UIColor(red: 0.55, green: 0.56, blue: 0.6, alpha: 1)
        private static let bar = UIColor(red: 0.8, green: 0.81, blue: 0.83, alpha: 1)
        private static let teal = UIColor(red: 0.06, green: 0.55, blue: 0.49, alpha: 1)

        /// A page and the lines of text on it.
        static func page(_ kind: Kind) -> (image: UIImage, lines: [TextLine]) {
            var lines: [TextLine] = []
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let image = UIGraphicsImageRenderer(size: size, format: format).image { context in
                paper.setFill()
                context.fill(CGRect(origin: .zero, size: size))
                func text(_ string: String, _ font: UIFont, _ x: CGFloat, _ y: CGFloat, _ color: UIColor = ink) {
                    let attributed = NSAttributedString(string: string, attributes: [.font: font, .foregroundColor: color])
                    attributed.draw(at: CGPoint(x: x, y: y))
                    let width = attributed.size().width
                    lines.append(TextLine(
                        text: string,
                        box: CGRect(x: x / size.width, y: y / size.height, width: width / size.width, height: font.lineHeight / size.height)))
                }
                func bars(_ y: CGFloat, count: Int, x: CGFloat = 100, width: CGFloat = 1040) {
                    bar.setFill()
                    for i in 0..<count {
                        let w = i == count - 1 ? width * 0.6 : width - CGFloat((i * 37) % 120)
                        UIBezierPath(roundedRect: CGRect(x: x, y: y + CGFloat(i) * 34, width: w, height: 14), cornerRadius: 7).fill()
                    }
                }
                let bold = { (size: CGFloat) in UIFont.systemFont(ofSize: size, weight: .bold) }
                let regular = { (size: CGFloat) in UIFont.systemFont(ofSize: size, weight: .regular) }
                switch kind {
                case .invoice:
                    teal.setFill()
                    UIBezierPath(roundedRect: CGRect(x: 100, y: 100, width: 96, height: 96), cornerRadius: 20).fill()
                    UIColor.white.withAlphaComponent(0.85).setFill()
                    UIBezierPath(ovalIn: CGRect(x: 124, y: 124, width: 48, height: 48)).fill()
                    text("Wien Energie", bold(72), 222, 104)
                    for (i, line) in ["Wien Energie GmbH", "Thomas-Klestil-Platz 14", "1030 Wien"].enumerated() {
                        text(line, regular(22), 860, 110 + CGFloat(i) * 30, grey)
                    }
                    text("Rechnung", bold(60), 100, 236)
                    for (i, line) in ["Maria Muster", "Beispielgasse 12/3", "1070 Wien"].enumerated() {
                        text(line, regular(28), 100, 370 + CGFloat(i) * 38)
                    }
                    text("Rechnungsnummer 4711-2026-118 · 21.12.2026", regular(22), 100, 530, grey)
                    UIColor(white: 0.93, alpha: 1).setFill()
                    context.fill(CGRect(x: 100, y: 600, width: 1040, height: 60))
                    text("Leistung", bold(24), 120, 614)
                    text("Menge", bold(24), 700, 614)
                    text("Betrag", bold(24), 990, 614)
                    let rows = [
                        ("Grundpreis Strom", "12 Monate", "€ 41,88"), ("Energiepreis", "2.140 kWh", "€ 96,30"),
                        ("Netzentgelt", "2.140 kWh", "€ 31,46"), ("Elektrizitätsabgabe", "2.140 kWh", "€ 3,21"),
                        ("Ökostrompauschale", "12 Monate", "€ 14,57"),
                    ]
                    for (i, row) in rows.enumerated() {
                        let y = 676 + CGFloat(i) * 64
                        text(row.0, regular(26), 120, y)
                        text(row.1, regular(26), 700, y, grey)
                        text(row.2, regular(26), 990, y)
                        UIColor(white: 0.88, alpha: 1).setFill()
                        context.fill(CGRect(x: 100, y: y + 50, width: 1040, height: 2))
                    }
                    text("Gesamtbetrag", bold(32), 120, 1020)
                    text("€ 187,42", bold(32), 990, 1020)
                    text("Bitte überweisen Sie den Betrag bis 10.01.2027.", regular(24), 100, 1140, grey)
                    bars(1240, count: 3)
                    bars(1560, count: 2, width: 700)
                case .letter:
                    // A fictional crest: a shield with a band.
                    let shield = UIBezierPath()
                    shield.move(to: CGPoint(x: 100, y: 100))
                    shield.addLine(to: CGPoint(x: 184, y: 100))
                    shield.addLine(to: CGPoint(x: 184, y: 160))
                    shield.addQuadCurve(to: CGPoint(x: 142, y: 206), controlPoint: CGPoint(x: 184, y: 194))
                    shield.addQuadCurve(to: CGPoint(x: 100, y: 160), controlPoint: CGPoint(x: 100, y: 194))
                    shield.close()
                    UIColor(red: 0.78, green: 0.2, blue: 0.2, alpha: 1).setFill()
                    shield.fill()
                    UIColor.white.setFill()
                    context.fill(CGRect(x: 100, y: 136, width: 84, height: 26))
                    text("Finanzamt Österreich", bold(48), 214, 122)
                    text("Dienststelle Wien", regular(24), 214, 182, grey)
                    for (i, line) in ["Maria Muster", "Beispielgasse 12/3", "1070 Wien"].enumerated() {
                        text(line, regular(28), 100, 290 + CGFloat(i) * 38)
                    }
                    text("Bescheid", bold(60), 100, 470)
                    text("über die Einkommensteuer 2025", regular(28), 100, 548, grey)
                    bars(640, count: 6)
                    bars(890, count: 5)
                    bars(1100, count: 6)
                    bars(1350, count: 4)
                    bars(1560, count: 2, width: 500)
                case .contract:
                    text("Mietvertrag", bold(64), 100, 130)
                    text("abgeschlossen zwischen den unten genannten Parteien", regular(26), 100, 222, grey)
                    let sections = ["§ 1 Mietgegenstand", "§ 2 Mietdauer", "§ 3 Mietzins", "§ 4 Kaution", "§ 5 Erhaltung"]
                    for (i, section) in sections.enumerated() {
                        let y = 320 + CGFloat(i) * 270
                        text(section, bold(30), 100, y)
                        bars(y + 60, count: 5)
                    }
                }
            }
            return (image, lines)
        }

        /// A page as a photo: slightly turned and in perspective on a wooden table, with a soft
        /// shadow. The corners are where the page lies in the photo.
        static func photo(of page: UIImage, corners: Quad) -> UIImage {
            let photoSize = CGSize(width: 1500, height: 2000)
            func at(_ p: CGPoint) -> CGPoint { CGPoint(x: p.x * photoSize.width, y: p.y * photoSize.height) }
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let table = UIGraphicsImageRenderer(size: photoSize, format: format).image { context in
                let cg = context.cgContext
                let colors = [
                    UIColor(red: 0.62, green: 0.42, blue: 0.25, alpha: 1).cgColor,
                    UIColor(red: 0.45, green: 0.29, blue: 0.16, alpha: 1).cgColor,
                ]
                let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors as CFArray, locations: [0, 1])!
                cg.drawLinearGradient(
                    gradient, start: .zero, end: CGPoint(x: photoSize.width * 0.3, y: photoSize.height),
                    options: [.drawsBeforeStartLocation, .drawsAfterEndLocation])
                // The grain: thin wavy lines, the same each time.
                var seed: UInt64 = 7
                func random() -> CGFloat {
                    seed = seed &* 6364136223846793005 &+ 1442695040888963407
                    return CGFloat(seed >> 33) / CGFloat(UInt32.max >> 1)
                }
                for _ in 0..<140 {
                    let y = random() * photoSize.height
                    let path = UIBezierPath()
                    path.move(to: CGPoint(x: 0, y: y))
                    path.addCurve(
                        to: CGPoint(x: photoSize.width, y: y + (random() - 0.5) * 60),
                        controlPoint1: CGPoint(x: photoSize.width * 0.33, y: y + (random() - 0.5) * 50),
                        controlPoint2: CGPoint(x: photoSize.width * 0.66, y: y + (random() - 0.5) * 50))
                    UIColor(red: 0.3, green: 0.18, blue: 0.08, alpha: 0.08 + random() * 0.18).setStroke()
                    path.lineWidth = 1 + random() * 4
                    path.stroke()
                }
                let shadow = UIBezierPath()
                shadow.move(to: at(corners.topLeft))
                for point in [corners.topRight, corners.bottomRight, corners.bottomLeft] { shadow.addLine(to: at(point)) }
                shadow.close()
                cg.setShadow(offset: CGSize(width: 14, height: 22), blur: 40, color: UIColor.black.withAlphaComponent(0.55).cgColor)
                UIColor.white.setFill()
                shadow.fill()
            }
            // The page laid on the table along the corners; Core Image counts from the bottom left.
            func ci(_ p: CGPoint) -> CIVector { CIVector(x: p.x * photoSize.width, y: (1 - p.y) * photoSize.height) }
            let placed = CIImage(image: page)!.applyingFilter(
                "CIPerspectiveTransform",
                parameters: [
                    "inputTopLeft": ci(corners.topLeft), "inputTopRight": ci(corners.topRight),
                    "inputBottomRight": ci(corners.bottomRight), "inputBottomLeft": ci(corners.bottomLeft),
                ])
            // A little warm light, as in a room.
            let lit = placed.applyingFilter("CIColorMatrix", parameters: ["inputBVector": CIVector(x: 0, y: 0, z: 0.93, w: 0)])
            let photo = lit.composited(over: CIImage(image: table)!)
            let context = CIContext()
            let cgImage = context.createCGImage(photo, from: CGRect(origin: .zero, size: photoSize))!
            return UIImage(cgImage: cgImage)
        }

        /// A photo with no page in it: hills under a sky.
        static func landscape() -> UIImage {
            let size = CGSize(width: 1500, height: 2000)
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            return UIGraphicsImageRenderer(size: size, format: format).image { context in
                let cg = context.cgContext
                let sky = [UIColor(red: 0.55, green: 0.75, blue: 0.92, alpha: 1).cgColor, UIColor(red: 0.85, green: 0.92, blue: 0.97, alpha: 1).cgColor]
                cg.drawLinearGradient(
                    CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: sky as CFArray, locations: [0, 1])!,
                    start: .zero, end: CGPoint(x: 0, y: size.height * 0.7), options: [.drawsAfterEndLocation])
                UIColor(red: 1, green: 0.85, blue: 0.35, alpha: 1).setFill()
                UIBezierPath(ovalIn: CGRect(x: 950, y: 420, width: 260, height: 260)).fill()
                let far = UIBezierPath()
                far.move(to: CGPoint(x: 0, y: 1500))
                far.addLine(to: CGPoint(x: 500, y: 950))
                far.addLine(to: CGPoint(x: 900, y: 1350))
                far.addLine(to: CGPoint(x: 1200, y: 1100))
                far.addLine(to: CGPoint(x: 1500, y: 1400))
                far.addLine(to: CGPoint(x: 1500, y: 2000))
                far.addLine(to: CGPoint(x: 0, y: 2000))
                far.close()
                UIColor(red: 0.33, green: 0.55, blue: 0.4, alpha: 1).setFill()
                far.fill()
                let near = UIBezierPath()
                near.move(to: CGPoint(x: 0, y: 1700))
                near.addQuadCurve(to: CGPoint(x: 1500, y: 1600), controlPoint: CGPoint(x: 700, y: 1350))
                near.addLine(to: CGPoint(x: 1500, y: 2000))
                near.addLine(to: CGPoint(x: 0, y: 2000))
                near.close()
                UIColor(red: 0.24, green: 0.45, blue: 0.3, alpha: 1).setFill()
                near.fill()
            }
        }
    }
#endif
