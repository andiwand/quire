import XCTest

@testable import Quire

/// Recently saved, the queue and the draft: what is kept, what is removed, and where pages go.
@MainActor
final class StoresTests: XCTestCase {
    private func defaults() -> UserDefaults {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        addTeardownBlock { defaults.removePersistentDomain(forName: suite) }
        return defaults
    }

    private func entry(_ name: String, _ state: Recent.State, place: UUID? = nil) -> Recent {
        Recent(
            name: name, pages: 1, destination: place?.uuidString ?? Destination.phone.key, placeName: "Nextcloud", state: state,
            date: .now)
    }

    func testOnlyDoneEntriesAreTrimmed() {
        let place = UUID()
        let recents = RecentStore(defaults: defaults())
        recents.add(entry("waits", .waiting, place: place))
        recents.add(entry("failed", .failed, place: place))
        for n in 1...25 { recents.add(entry("done \(n)", .done)) }
        XCTAssertEqual(recents.entries.filter { $0.state == .done }.count, RecentStore.limit)
        XCTAssertEqual(recents.entries.count, RecentStore.limit + 2)
        XCTAssertTrue(recents.entries.contains { $0.name == "waits" })
        XCTAssertTrue(recents.entries.contains { $0.name == "failed" })
        // The newest done ones stay.
        XCTAssertEqual(recents.entries.first?.name, "done 25")
        XCTAssertFalse(recents.entries.contains { $0.name == "done 5" })
        XCTAssertTrue(recents.entries.contains { $0.name == "done 6" })
    }

    func testRemovingAPlaceRemovesItsWaitingEntries() throws {
        let defaults = defaults()
        let place = Place(kind: .nextcloud, name: "Nextcloud", address: "cloud.example.com", user: "alex", folder: "Scans")
        let other = UUID()
        let waits = entry("waits", .waiting, place: place.id)
        let done = entry("done", .done, place: place.id)
        let elsewhere = entry("elsewhere", .waiting, place: other)
        let recents = RecentStore(defaults: defaults, entries: [waits, done, elsewhere])
        let directory = URL.temporaryDirectory.appending(path: "QueueTest-\(UUID().uuidString)", directoryHint: .isDirectory)
        addTeardownBlock { try? FileManager.default.removeItem(at: directory) }
        let queue = UploadQueue(
            directory: directory, places: PlaceStore(defaults: defaults, places: [place]), recents: recents, uploads: false,
            items: [
                QueuedUpload(id: waits.id, name: waits.name, placeID: place.id, nextTry: .now),
                QueuedUpload(id: elsewhere.id, name: elsewhere.name, placeID: other, nextTry: .now),
            ])
        queue.remove(placeID: place.id)
        XCTAssertEqual(recents.entries.map(\.name), ["done", "elsewhere"])
        XCTAssertEqual(queue.items.map(\.id), [elsewhere.id])
    }

    func testAnEntryWithoutItsUploadIsRemovedAtTheStart() {
        let defaults = defaults()
        let lost = entry("lost", .waiting, place: UUID())
        let recents = RecentStore(defaults: defaults, entries: [lost, entry("done", .done)])
        let directory = URL.temporaryDirectory.appending(path: "QueueTest-\(UUID().uuidString)", directoryHint: .isDirectory)
        addTeardownBlock { try? FileManager.default.removeItem(at: directory) }
        _ = UploadQueue(
            directory: directory, places: PlaceStore(defaults: defaults, places: []), recents: recents, uploads: false, items: [])
        XCTAssertEqual(recents.entries.map(\.name), ["done"])
    }

    func testCornersOnAPhotoKeptAsIsFindThePage() {
        let page = DraftPage(source: URL(filePath: "/photo.jpg"), keptWhole: true)
        let batch = ImportBatch(photos: [ImportBatch.Photo(page: page)])
        let quad = Quad(
            topLeft: CGPoint(x: 0.1, y: 0.1), topRight: CGPoint(x: 0.9, y: 0.1), bottomRight: CGPoint(x: 0.9, y: 0.9),
            bottomLeft: CGPoint(x: 0.1, y: 0.9))
        batch.update(page.id, quad: quad)
        XCTAssertFalse(batch.photos[0].page.keptWhole)
        XCTAssertTrue(batch.photos[0].found)
        batch.update(page.id, quad: nil)
        XCTAssertTrue(batch.photos[0].page.keptWhole)
    }

    func testARetakeOfSeveralPagesKeepsThemAll() {
        let draft = Draft(look: .colour, languages: ["en-US"], created: .now)
        let pages = (0..<3).map { DraftPage(source: URL(filePath: "/page\($0).jpg")) }
        draft.pages = pages
        draft.pages[1].look = .bw
        let new = (0..<2).map { DraftPage(source: URL(filePath: "/new\($0).jpg")) }
        draft.replace(pages[1].id, with: new)
        XCTAssertEqual(draft.pages.map(\.id), [pages[0].id, new[0].id, new[1].id, pages[2].id])
        XCTAssertEqual(draft.pages[1].look, .bw)
        XCTAssertEqual(draft.pages[2].look, .bw)
        draft.discard()
    }

    func testAPageMovesEarlierAndLater() {
        let draft = Draft(look: .colour, languages: ["en-US"], created: .now)
        let pages = (0..<3).map { DraftPage(source: URL(filePath: "/page\($0).jpg")) }
        draft.pages = pages
        draft.move(pages[0].id, by: -1)
        XCTAssertEqual(draft.pages.map(\.id), pages.map(\.id))
        draft.move(pages[0].id, by: 1)
        XCTAssertEqual(draft.pages.map(\.id), [pages[1].id, pages[0].id, pages[2].id])
        draft.discard()
    }
}
