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

    func look(of page: DraftPage) -> Look { page.look ?? look }

    func render(_ page: DraftPage, maxSide: Int) -> RenderRequest {
        RenderRequest(geometry: page.geometry, look: look(of: page), keptWhole: page.keptWhole, maxSide: maxSide)
    }

    // MARK: - Pages in

    /// Keeps a photo in the draft's folder.
    func store(_ data: Data) throws -> URL {
        let url = folder.appending(path: "\(UUID().uuidString).jpg")
        try data.write(to: url, options: .atomic)
        return url
    }

    /// The pages of VisionKit's camera (JPEG): already found, straightened and evened.
    func addScanned(_ jpegs: [Data], replacing id: UUID? = nil) {
        let added = jpegs.compactMap { data in (try? store(data)).map { DraftPage(source: $0) } }
        if let id, let index = pages.firstIndex(where: { $0.id == id }), let first = added.first {
            // Retake: the new photo in the old page's place, with the old page's look.
            var page = first
            page.look = pages[index].look
            pages[index] = page
        } else {
            pages.append(contentsOf: added)
        }
        readText()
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

    func update(_ id: UUID, change: (inout DraftPage) -> Void) {
        guard let index = pages.firstIndex(where: { $0.id == id }) else { return }
        change(&pages[index])
        readText()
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
        try? FileManager.default.removeItem(at: folder)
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

    func makePDF(title: String, version: String) async -> Data {
        await waitForText()
        let jobs = pages.map { page in (render(page, maxSide: 2480), lines[page.geometry] ?? []) }
        let created = created
        return await Task.detached(priority: .userInitiated) {
            let inputs = jobs.compactMap { request, lines in
                // One page's pixels at a time.
                autoreleasepool { () -> PDFPageInput? in
                    guard let image = PageImaging.render(request), let jpeg = PageImaging.jpeg(image, quality: 0.7) else {
                        return nil
                    }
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
            guard let data = try? await item.loadTransferable(type: Data.self), let url = try? draft.store(data) else {
                continue
            }
            let quad = await Task.detached(priority: .userInitiated) { () -> Quad? in
                guard let image = PageImaging.load(url, maxSide: 1600) else { return nil }
                return PageImaging.detect(in: image)
            }.value
            photos.append(Photo(page: DraftPage(source: url, quad: quad, detected: quad, keptWhole: quad == nil)))
        }
    }

    func update(_ id: UUID, quad: Quad?) {
        guard let index = photos.firstIndex(where: { $0.id == id }) else { return }
        photos[index].page.quad = quad
    }
}
