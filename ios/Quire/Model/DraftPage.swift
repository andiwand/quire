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

    init(id: UUID = UUID(), source: URL, quad: Quad? = nil, detected: Quad? = nil, keptWhole: Bool = false) {
        self.id = id
        self.source = source
        self.quad = quad
        self.detected = detected
        self.keptWhole = keptWhole
    }

    /// What the text of the page depends on: not the look.
    var geometry: PageGeometry { PageGeometry(source: source, quad: quad, rotation: rotation) }
}

/// The part of a page that decides its pixels' places: the photo, the corners and the turn.
struct PageGeometry: Hashable, Sendable {
    var source: URL
    var quad: Quad?
    var rotation: Int
}
