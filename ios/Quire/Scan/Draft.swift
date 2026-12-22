import CoreImage
import Foundation
import Observation
import PhotosUI
import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// The document being made (the Pages screen). Its photos live in a folder of the app's own
/// storage until the document is saved or discarded.
@MainActor @Observable
final class Draft {
    let folder: URL
    let created: Date
    var pages: [DraftPage] = []
    /// The look of all pages that have none of their own.
    var look: Look
    /// The text read on each part of a page, by what the text depends on.
    private(set) var lines: [PageGeometry: [TextLine]] = [:]
    /// The size each part was read at, to place its text on two pages on one.
    private var readSizes: [PageGeometry: CGSize] = [:]
    /// The sizes of the photos, for Split in two.
    @ObservationIgnored private var photoSizes: [URL: CGSize] = [:]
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
        var chosen: [Look] = []
        for part in page.parts {
            guard let look = part.keptWhole ? .colour : autoLooks[Self.checked(part)] else { return nil }
            chosen.append(look)
        }
        // Two pages on one: one look for both.
        return Look.combined(chosen)
    }

    /// The look the page is drawn with: Auto as it chose. Before it has chosen, Auto, which the
    /// drawing picks by itself.
    func drawnLook(of page: DraftPage) -> Look {
        let look = look(of: page)
        return look == .auto ? autoChoice(of: page) ?? .auto : look
    }

    func render(_ page: DraftPage, maxSide: Int) -> RenderRequest {
        RenderRequest(
            geometry: page.geometry, look: drawnLook(of: page), keptWhole: page.keptWhole, maxSide: maxSide, under: page.under)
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
        guard let data = try? await item.loadTransferable(type: Data.self) else { return nil }
        return await page(from: data)
    }

    /// A photo (from the picker or from Files) kept in the draft's folder, with its page found.
    func page(from data: Data) async -> DraftPage? {
        guard let url = try? store(data) else { return nil }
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

    // MARK: - Two pages on one, one page in two (spec/pages.md)

    /// Whether the page after this one can be put under it: there is one, and neither is two
    /// pages already.
    func canPutNextUnder(_ id: UUID) -> Bool {
        guard let index = pages.firstIndex(where: { $0.id == id }), pages.indices.contains(index + 1) else { return false }
        return pages[index].under == nil && pages[index + 1].under == nil
    }

    /// The page after this one becomes the lower half of this one.
    func putNextUnder(_ id: UUID) {
        guard canPutNextUnder(id), let index = pages.firstIndex(where: { $0.id == id }) else { return }
        let next = pages.remove(at: index + 1)
        pages[index].under = next.part
        pagesChanged()
    }

    /// Two pages on one back into two, in the same place; the lower one gets the page's look.
    func split(_ id: UUID) {
        guard let index = pages.firstIndex(where: { $0.id == id }), let under = pages[index].under else { return }
        pages[index].under = nil
        pages.insert(DraftPage(part: under, look: pages[index].look), at: index + 1)
        pagesChanged()
    }

    /// Whether a page can be split in two: a page that was found (not kept as is), wider than high
    /// after its turn, and not two pages on one.
    func canSplitInTwo(_ page: DraftPage) -> Bool {
        guard !page.keptWhole, page.under == nil else { return false }
        let size: CGSize
        if let known = photoSizes[page.source] {
            size = known
        } else {
            guard let read = PageImaging.pixelSize(of: page.source) else { return false }
            photoSizes[page.source] = read
            size = read
        }
        let quad = page.quad ?? .whole
        func length(_ a: CGPoint, _ b: CGPoint) -> CGFloat {
            hypot((a.x - b.x) * size.width, (a.y - b.y) * size.height)
        }
        var across = (length(quad.topLeft, quad.topRight) + length(quad.bottomLeft, quad.bottomRight)) / 2
        var down = (length(quad.topLeft, quad.bottomLeft) + length(quad.topRight, quad.bottomRight)) / 2
        if page.rotation % 2 != 0 { swap(&across, &down) }
        return across > down
    }

    /// A two-page spread becomes its left half and its right half, in its place. The corners of
    /// each half are those of the page, cut at the middle of the top and of the bottom edge; each
    /// keeps the turn and the look. The page and where it was, for Undo; nil if it cannot be split.
    func splitInTwo(_ id: UUID) -> (page: DraftPage, index: Int, halves: [UUID])? {
        guard let index = pages.firstIndex(where: { $0.id == id }), canSplitInTwo(pages[index]) else { return nil }
        let page = pages[index]
        let (left, right) = (page.quad ?? .whole).halves(quarterTurns: page.rotation)
        let halves = [left, right].map { quad in
            var half = DraftPage(source: page.source, quad: quad, detected: quad, fromPDF: page.fromPDF)
            half.rotation = page.rotation
            half.look = page.look
            return half
        }
        pages.replaceSubrange(index...index, with: halves)
        pagesChanged()
        return (page, index, halves.map(\.id))
    }

    /// Undo of Split in two: the halves go, the page comes back.
    func unsplit(_ page: DraftPage, at index: Int, halves: [UUID]) {
        pages.removeAll { halves.contains($0.id) }
        restore(page, at: index)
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
    private static func checked(_ page: DraftPage) -> PageGeometry { checked(page.part) }

    private static func checked(_ part: PagePart) -> PageGeometry {
        PageGeometry(source: part.source, quad: part.quad, rotation: 0)
    }

    /// Looks at the pages not looked at yet, one after another, off the main thread: for blur, its
    /// print and the look Auto picks. A part kept as is (a photo without a page) is not looked at;
    /// both parts of two pages on one are, for Auto.
    func checkPages() {
        guard checker == nil else { return }
        checker = Task {
            while !Task.isCancelled,
                let part = pages.lazy.flatMap(\.parts).first(where: { !$0.keptWhole && checks[Self.checked($0)] == nil })
            {
                let geometry = Self.checked(part)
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

    /// The mark of a page: the same as the page before (Delete) comes before blurry (Retake). Two
    /// pages on one are not marked, nor compared with the page after them; a page of a PDF is never
    /// blurry (it was not photographed).
    func mark(of page: DraftPage) -> PageMark? {
        guard !page.keptWhole, page.under == nil, let index = pages.firstIndex(where: { $0.id == page.id }),
            let quality = checks[Self.checked(page)] ?? nil
        else { return nil }
        if index > 0, !pages[index - 1].keptWhole, pages[index - 1].under == nil {
            let pair = [Self.checked(pages[index - 1]), Self.checked(page)]
            if let before = checks[pair[0]] ?? nil, isSame(pair, quality, before) { return .same(as: index) }
        }
        return quality.isBlurry && !page.fromPDF ? .blurry : nil
    }

    /// Two prints compared once: the marks are asked for each time Pages is drawn, on the main thread.
    @ObservationIgnored private var compared: [[PageGeometry]: Bool] = [:]

    private func isSame(_ pair: [PageGeometry], _ quality: PageQuality, _ before: PageQuality) -> Bool {
        if let known = compared[pair] { return known }
        let same = PageQuality.isSame(quality, before)
        compared[pair] = same
        return same
    }

    // MARK: - Text

    #if DEBUG
        /// The text of a page known without reading it (the demo mode).
        func setLines(_ found: [TextLine], for geometry: PageGeometry) { lines[geometry] = found }
    #endif

    /// Whether the text of every page is read.
    var textRead: Bool { !pages.isEmpty && pages.allSatisfy { $0.parts.allSatisfy { lines[$0.geometry] != nil } } }

    /// The lines of the first page, once read; of its upper part for two pages on one.
    var firstPageLines: [TextLine]? { pages.first.flatMap { lines[$0.geometry] } }

    /// The lines of a page, once read: for two pages on one, the lines of both parts placed where
    /// they are drawn.
    func text(of page: DraftPage) -> [TextLine]? {
        guard page.under != nil else { return lines[page.geometry] }
        var placed: [TextLine] = []
        for (half, part) in page.parts.enumerated() {
            guard let found = lines[part.geometry] else { return nil }
            guard let size = readSizes[part.geometry] else { continue }
            placed += CombinedPage.place(found, in: CombinedPage.fraction(of: size, half: half))
        }
        return placed
    }

    /// Reads the parts whose text is not known yet, one after another, so that only one large
    /// image is in memory at a time.
    func readText() {
        guard reader == nil else { return }
        let languages = languages
        reader = Task {
            while !Task.isCancelled, let part = pages.lazy.flatMap(\.parts).first(where: { lines[$0.geometry] == nil }) {
                let geometry = part.geometry
                let request = RenderRequest(geometry: geometry, look: nil, keptWhole: part.keptWhole, maxSide: 2480)
                let (found, size) = await Task.detached(priority: .utility) { () -> ([TextLine], CGSize?) in
                    guard let image = PageImaging.render(request) else { return ([], nil) }
                    return (PageImaging.read(image, languages: languages), CGSize(width: image.width, height: image.height))
                }.value
                if let size { readSizes[geometry] = size }
                lines[geometry] = found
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
    /// With `scanned`, each page gets the look of a scanner (ScannedLook) on top of its own; with
    /// a `password`, the PDF is encrypted. `saved` is its creation date: the time of saving.
    func makePDF(
        title: String, version: String, size: FileSize, scanned: Bool = false, password: String? = nil, saved: Date = .now
    ) async -> Data {
        await waitForText()
        let jobs = pages.map { page in (render(page, maxSide: size.maxSide), text(of: page) ?? [], scanned ? page.id : nil) }
        return await Task.detached(priority: .userInitiated) {
            let inputs = jobs.compactMap { request, lines, scanned in
                // One page's pixels at a time.
                autoreleasepool { () -> PDFPageInput? in
                    guard let drawn = PageImaging.renderPage(request) else { return nil }
                    var image = drawn.image
                    // The text stays where it is on the straight page.
                    if let scanned, let tilted = ScannedLook.apply(to: image, id: scanned) { image = tilted }
                    // A B&W page has two colours only: one bit a pixel, not a JPEG.
                    if drawn.look == .bw, let bits = PDFPageInput.Bits(image) {
                        return PDFPageInput(image: .bits(bits), lines: lines)
                    }
                    guard let jpeg = PageImaging.jpeg(image, quality: size.jpegQuality) else { return nil }
                    return PDFPageInput(jpeg: jpeg, lines: lines)
                }
            }
            return PDFWriter.write(pages: inputs, title: title, version: version, created: saved, password: password)
        }.value
    }
}

/// Photos picked to be imported (the Import screen): each is looked at for a page.
@MainActor @Observable
final class ImportBatch {
    struct Photo: Identifiable {
        var page: DraftPage
        /// A page of a PDF, not a photo.
        var fromPDF: Bool { page.fromPDF }
        var found: Bool { !page.keptWhole }
        var id: UUID { page.id }
    }

    private(set) var photos: [Photo]
    private(set) var loading = 0
    /// What went wrong with a file, said once each ("This PDF is locked.").
    private(set) var notices: [String] = []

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

    /// Loads files from Files: a PDF gives its pages, a picture is a photo like one from the
    /// photo picker. Each file was expected with `expect(1)`.
    func load(files urls: [URL], into draft: Draft, pageLimit: Int = PDFImport.pageLimit) async {
        for url in urls {
            defer { loading -= 1 }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let type = (try? url.resourceValues(forKeys: [.contentTypeKey]))?.contentType ?? UTType(filenameExtension: url.pathExtension)
            if type?.conforms(to: .pdf) == true {
                await loadPDF(url, into: draft, pageLimit: pageLimit)
            } else {
                let data = await Task.detached(priority: .userInitiated) { try? Data(contentsOf: url) }.value
                if let data, let page = await draft.page(from: data) { photos.append(Photo(page: page)) }
            }
        }
    }

    /// Each page of a PDF, one after another off the main thread: drawn at 2480 px, with its
    /// corners on the whole page (it is straight), so its look and Auto apply as for any page.
    private func loadPDF(_ url: URL, into draft: Draft, pageLimit: Int) async {
        let opened = await Task.detached(priority: .userInitiated) { () -> Result<PDFImport, Error> in
            Result { try PDFImport(url: url) }
        }.value
        let pdf: PDFImport
        switch opened {
        case .success(let document): pdf = document
        case .failure(PDFImport.Failure.locked):
            say(String(localized: "This PDF is locked."))
            return
        case .failure:
            say(String(localized: "A PDF could not be read."))
            return
        }
        let count = min(pdf.pageCount, pageLimit)
        if pdf.pageCount > pageLimit { say(String(localized: "Only the first \(pageLimit) pages were taken.")) }
        guard count > 0 else { return }
        // The file was expected as one; now each page is (the last one is the file's).
        loading += count - 1
        let folder = draft.folder
        for index in 0..<count {
            let url = await Task.detached(priority: .userInitiated) { () -> URL? in
                guard let jpeg = pdf.jpeg(at: index) else { return nil }
                let url = folder.appending(path: "\(UUID().uuidString).jpg")
                return (try? jpeg.write(to: url, options: .atomic)) == nil ? nil : url
            }.value
            if let url { photos.append(Photo(page: DraftPage(source: url, quad: .whole, detected: .whole, fromPDF: true))) }
            if index < count - 1 { loading -= 1 }
        }
    }

    private func say(_ notice: String) {
        if !notices.contains(notice) { notices.append(notice) }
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
