import CoreImage
import Foundation
import Observation
import PhotosUI
import SwiftUI
import UIKit

/// The document being made (the Pages screen). Its photos live in a folder of the app's own
/// storage until the document is saved or discarded.
@MainActor @Observable
final class Draft {
    let folder: URL
    let created: Date
    var pages: [DraftPage] = []
    /// The look of all pages that have none of their own.
    var look: Look
    /// The text read on each page, by what the text depends on.
    private(set) var lines: [PageGeometry: [TextLine]] = [:]
    @ObservationIgnored private var reader: Task<Void, Never>?
    /// Each page looked at for blur and its print (spec/quality.md), by its photo and corners; nil
    /// when it could not be drawn.
    private(set) var checks: [PageGeometry: PageQuality?] = [:]
    @ObservationIgnored private var checker: Task<Void, Never>?
    @ObservationIgnored private let languages: [String]

    /// The folders of all drafts.
    static var directory: URL { URL.cachesDirectory.appending(path: "Drafts", directoryHint: .isDirectory) }

    init(look: Look, languages: [String], created: Date) {
        folder = Self.directory.appending(path: UUID().uuidString, directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        self.look = look
        self.languages = languages
        self.created = created
    }

    /// What Auto chose for each page (spec/looks.md, Auto), by its photo and corners.
    private(set) var autoLooks: [PageGeometry: Look] = [:]

    /// The look of a page as set: its own, or the document's; may be Auto.
    func look(of page: DraftPage) -> Look { page.look ?? look }

    /// What Auto chose for a page that follows Auto; nil for another look or before it has chosen.
    /// A page kept as is is Colour.
    func autoChoice(of page: DraftPage) -> Look? {
        guard look(of: page) == .auto else { return nil }
        return page.keptWhole ? .colour : autoLooks[Self.checked(page)]
    }

    /// The look the page is drawn with: Auto as it chose. Before it has chosen, Auto, which the
    /// drawing picks by itself.
    func drawnLook(of page: DraftPage) -> Look {
        let look = look(of: page)
        return look == .auto ? autoChoice(of: page) ?? .auto : look
    }

    func render(_ page: DraftPage, maxSide: Int) -> RenderRequest {
        RenderRequest(geometry: page.geometry, look: drawnLook(of: page), keptWhole: page.keptWhole, maxSide: maxSide)
    }

    // MARK: - Pages in

    /// Keeps a photo in the draft's folder.
    func store(_ data: Data) throws -> URL {
        let url = folder.appending(path: "\(UUID().uuidString).jpg")
        try data.write(to: url, options: .atomic)
        return url
    }

    /// Loads a picked photo into the draft's folder and finds its page; a photo without one is
    /// kept whole.
    func page(from item: PhotosPickerItem) async -> DraftPage? {
        guard let data = try? await item.loadTransferable(type: Data.self), let url = try? store(data) else { return nil }
        let quad = await Task.detached(priority: .userInitiated) { () -> Quad? in
            guard let image = PageImaging.load(url, maxSide: 1600) else { return nil }
            return PageImaging.detect(in: image)
        }.value
        return DraftPage(source: url, quad: quad, detected: quad, keptWhole: quad == nil)
    }

    /// The pages of VisionKit's camera (JPEG): already found, straightened and evened.
    func addScanned(_ jpegs: [Data], replacing id: UUID? = nil) {
        let added = jpegs.compactMap { data in (try? store(data)).map { DraftPage(source: $0) } }
        if let id {
            replace(id, with: added)
        } else {
            pages.append(contentsOf: added)
            pagesChanged()
        }
    }

    /// Retake: the new pages in the old page's place, with the old page's look. When the camera
    /// took several, the others follow it.
    func replace(_ id: UUID, with added: [DraftPage]) {
        guard !added.isEmpty else { return }
        guard let index = pages.firstIndex(where: { $0.id == id }) else {
            pages.append(contentsOf: added)
            pagesChanged()
            return
        }
        let look = pages[index].look
        let new = added.map { page in
            var page = page
            page.look = look
            return page
        }
        pages.replaceSubrange(index...index, with: new)
        pagesChanged()
    }

    // MARK: - Editing

    /// A page dropped on another one takes its place; the other moves aside.
    func move(_ id: UUID, onto target: UUID) {
        guard id != target, let from = pages.firstIndex(where: { $0.id == id }),
            let to = pages.firstIndex(where: { $0.id == target })
        else { return }
        let page = pages.remove(at: from)
        pages.insert(page, at: to)
    }

    /// A page one place earlier (-1) or later (1), for VoiceOver, which cannot drag.
    func move(_ id: UUID, by offset: Int) {
        guard let from = pages.firstIndex(where: { $0.id == id }), pages.indices.contains(from + offset) else { return }
        pages.swapAt(from, from + offset)
    }

    func update(_ id: UUID, change: (inout DraftPage) -> Void) {
        guard let index = pages.firstIndex(where: { $0.id == id }) else { return }
        change(&pages[index])
        pagesChanged()
    }

    @discardableResult
    func remove(_ id: UUID) -> (page: DraftPage, index: Int)? {
        guard let index = pages.firstIndex(where: { $0.id == id }) else { return nil }
        return (pages.remove(at: index), index)
    }

    func restore(_ page: DraftPage, at index: Int) {
        pages.insert(page, at: min(index, pages.count))
    }

    /// Removes the photos. The draft is not used after this.
    func discard() {
        reader?.cancel()
        checker?.cancel()
        try? FileManager.default.removeItem(at: folder)
    }

    /// Pages added or changed: their text is read and they are looked at.
    func pagesChanged() {
        readText()
        checkPages()
    }

    // MARK: - Blurry and double pages

    /// What a page is checked by: the photo and the corners, not the turn.
    private static func checked(_ page: DraftPage) -> PageGeometry {
        PageGeometry(source: page.source, quad: page.quad, rotation: 0)
    }

    /// Looks at the pages not looked at yet, one after another, off the main thread: for blur, its
    /// print and the look Auto picks. A page kept as is (a photo without a page) is not looked at.
    func checkPages() {
        guard checker == nil else { return }
        checker = Task {
            while !Task.isCancelled,
                let page = pages.first(where: { !$0.keptWhole && checks[Self.checked($0)] == nil })
            {
                let geometry = Self.checked(page)
                // Twice the side measured at, so that the area average makes the 1000 px.
                let request = RenderRequest(geometry: geometry, look: nil, keptWhole: false, maxSide: PageQuality.side * 2)
                let (quality, auto) = await Task.detached(priority: .utility) { () -> (PageQuality?, Look?) in
                    autoreleasepool {
                        guard let image = PageImaging.render(request) else { return (nil, nil) }
                        return (PageQuality(image: image), PageImaging.autoLook(CIImage(cgImage: image), keptWhole: false))
                    }
                }.value
                if let auto { autoLooks[geometry] = auto }
                checks.updateValue(quality, forKey: geometry)
            }
            checker = nil
        }
    }

    /// The mark of a page: the same as the page before (Delete) comes before blurry (Retake).
    func mark(of page: DraftPage) -> PageMark? {
        guard !page.keptWhole, let index = pages.firstIndex(where: { $0.id == page.id }),
            let quality = checks[Self.checked(page)] ?? nil
        else { return nil }
        if index > 0, !pages[index - 1].keptWhole, let before = checks[Self.checked(pages[index - 1])] ?? nil,
            PageQuality.isSame(quality, before)
        {
            return .same(as: index)
        }
        return quality.isBlurry ? .blurry : nil
    }

    // MARK: - Text

    #if DEBUG
        /// The text of a page known without reading it (the demo mode).
        func setLines(_ found: [TextLine], for geometry: PageGeometry) { lines[geometry] = found }
    #endif

    /// Whether the text of every page is read.
    var textRead: Bool { !pages.isEmpty && pages.allSatisfy { lines[$0.geometry] != nil } }

    /// The lines of the first page, once read.
    var firstPageLines: [TextLine]? { pages.first.flatMap { lines[$0.geometry] } }

    /// Reads the pages whose text is not known yet, one after another, so that only one large
    /// image is in memory at a time.
    func readText() {
        guard reader == nil else { return }
        let languages = languages
        reader = Task {
            while !Task.isCancelled, let page = pages.first(where: { lines[$0.geometry] == nil }) {
                let geometry = page.geometry
                let request = RenderRequest(geometry: geometry, look: nil, keptWhole: page.keptWhole, maxSide: 2480)
                lines[geometry] = await Task.detached(priority: .utility) { () -> [TextLine] in
                    guard let image = PageImaging.render(request) else { return [] }
                    return PageImaging.read(image, languages: languages)
                }.value
            }
            reader = nil
        }
    }

    /// Waits until the text of every page is read.
    func waitForText() async {
        readText()
        while !textRead && !pages.isEmpty { try? await Task.sleep(for: .milliseconds(100)) }
    }

    // MARK: - The PDF

    /// The text is read at 2480 px whatever the size; only the page images follow it.
    func makePDF(title: String, version: String, size: FileSize) async -> Data {
        await waitForText()
        let jobs = pages.map { page in (render(page, maxSide: size.maxSide), lines[page.geometry] ?? []) }
        let created = created
        return await Task.detached(priority: .userInitiated) {
            let inputs = jobs.compactMap { request, lines in
                // One page's pixels at a time.
                autoreleasepool { () -> PDFPageInput? in
                    guard let (image, look) = PageImaging.renderPage(request) else { return nil }
                    // A B&W page has two colours only: one bit a pixel, not a JPEG.
                    if look == .bw, let bits = PDFPageInput.Bits(image) {
                        return PDFPageInput(image: .bits(bits), lines: lines)
                    }
                    guard let jpeg = PageImaging.jpeg(image, quality: size.jpegQuality) else { return nil }
                    return PDFPageInput(jpeg: jpeg, lines: lines)
                }
            }
            return PDFWriter.write(pages: inputs, title: title, version: version, created: created)
        }.value
    }
}

/// Photos picked to be imported (the Import screen): each is looked at for a page.
@MainActor @Observable
final class ImportBatch {
    struct Photo: Identifiable {
        var page: DraftPage
        var found: Bool { !page.keptWhole }
        var id: UUID { page.id }
    }

    private(set) var photos: [Photo]
    private(set) var loading = 0

    /// `photos` for the demo mode: photos already looked at.
    init(photos: [Photo] = []) { self.photos = photos }

    /// Photos picked that are about to be loaded.
    func expect(_ count: Int) { loading += count }

    var found: Int { photos.filter(\.found).count }

    /// Loads each photo, finds its page and straightens it; a photo without a page is kept whole.
    func load(_ items: [PhotosPickerItem], into draft: Draft) async {
        for item in items {
            defer { loading -= 1 }
            if let page = await draft.page(from: item) { photos.append(Photo(page: page)) }
        }
    }

    /// New corners; without any, the photo is kept whole, as when no page was found.
    func update(_ id: UUID, quad: Quad?) {
        guard let index = photos.firstIndex(where: { $0.id == id }) else { return }
        photos[index].page.quad = quad
        photos[index].page.keptWhole = quad == nil
    }

    /// A photo that is not to be added.
    func remove(_ id: UUID) { photos.removeAll { $0.id == id } }
}
