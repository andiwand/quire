import Foundation

/// A page of the document being made. The photo stays as it was taken; the corners, the turn and
/// the look are applied when the page is drawn, so each change can be undone.
struct DraftPage: Identifiable, Hashable, Sendable {
    let id: UUID
    /// The photo in the draft's folder.
    var source: URL
    /// The corners of the page in the photo; nil for the whole photo.
    var quad: Quad?
    /// The corners that were found, for Reset.
    var detected: Quad?
    /// Quarter turns clockwise.
    var rotation: Int = 0
    /// The page's own look; nil follows the document.
    var look: Look?
    /// No page was found in an imported photo, so the photo is kept as it is.
    var keptWhole = false
    /// The page put under this one (spec/pages.md): both are drawn on one A4 page, this one in the
    /// upper half. Nil for a page of its own.
    var under: PagePart?
    /// A page of an imported PDF (spec/scanned.md): never marked blurry.
    var fromPDF = false

    init(
        id: UUID = UUID(), source: URL, quad: Quad? = nil, detected: Quad? = nil, keptWhole: Bool = false, fromPDF: Bool = false
    ) {
        self.id = id
        self.source = source
        self.quad = quad
        self.detected = detected
        self.keptWhole = keptWhole
        self.fromPDF = fromPDF
    }

    /// A page of its own made from a part, with the look of the page it was part of.
    init(id: UUID = UUID(), part: PagePart, look: Look?) {
        self.init(
            id: id, source: part.source, quad: part.quad, detected: part.detected, keptWhole: part.keptWhole, fromPDF: part.fromPDF)
        rotation = part.rotation
        self.look = look
    }

    /// What the text of the page depends on: not the look. For two pages on one, the upper part.
    var geometry: PageGeometry { PageGeometry(source: source, quad: quad, rotation: rotation) }

    /// The page itself as a part (the upper one when another is under it).
    var part: PagePart {
        get { PagePart(source: source, quad: quad, detected: detected, rotation: rotation, keptWhole: keptWhole, fromPDF: fromPDF) }
        set {
            source = newValue.source
            quad = newValue.quad
            detected = newValue.detected
            rotation = newValue.rotation
            keptWhole = newValue.keptWhole
            fromPDF = newValue.fromPDF
        }
    }

    /// The parts drawn on the page: one, or two when a page is under this one.
    var parts: [PagePart] { [part] + (under.map { [$0] } ?? []) }
}

/// One photo's page on a page of the document: its corners, its turn, and whether it was kept as is.
struct PagePart: Hashable, Sendable {
    var source: URL
    var quad: Quad?
    var detected: Quad?
    var rotation: Int = 0
    var keptWhole = false
    var fromPDF = false

    var geometry: PageGeometry { PageGeometry(source: source, quad: quad, rotation: rotation) }
}

/// The part of a page that decides its pixels' places: the photo, the corners and the turn.
struct PageGeometry: Hashable, Sendable {
    var source: URL
    var quad: Quad?
    var rotation: Int
}
