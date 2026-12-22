import UIKit
import XCTest

@testable import Quire

/// The fast path (spec/fast.md): where Save without asking saves, what its button says, and where
/// the ways in lead.
@MainActor
final class FastTests: XCTestCase {
    private func model(places: [Place] = []) -> AppModel {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        addTeardownBlock { defaults.removePersistentDomain(forName: suite) }
        let placeStore = PlaceStore(defaults: defaults, places: places)
        let recents = RecentStore(defaults: defaults, entries: [])
        let directory = URL.temporaryDirectory.appending(path: "FastTest-\(UUID().uuidString)", directoryHint: .isDirectory)
        addTeardownBlock { try? FileManager.default.removeItem(at: directory) }
        let queue = UploadQueue(directory: directory, places: placeStore, recents: recents, uploads: false, items: [])
        return AppModel(settings: Settings(defaults: defaults), places: placeStore, recents: recents, queue: queue)
    }

    private let nextcloud = Place(kind: .nextcloud, name: "Nextcloud", address: "cloud.example.com", user: "alex", folder: "Inbox")

    func testSaveWithoutAskingIsOffByDefaultAndKept() {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        XCTAssertFalse(Settings(defaults: defaults).saveWithoutAsking)
        Settings(defaults: defaults).saveWithoutAsking = true
        XCTAssertTrue(Settings(defaults: defaults).saveWithoutAsking)
    }

    func testItSavesToThePhoneWhenNoPlaceWasUsed() {
        let model = model()
        XCTAssertEqual(model.quickDestination, .phone)
        XCTAssertEqual(model.quickSaveTitle, "Save to this phone")
    }

    func testItSavesToThePlaceUsedLast() {
        let model = model(places: [nextcloud])
        model.settings.lastDestination = Destination.place(nextcloud.id).key
        XCTAssertEqual(model.quickDestination, .place(nextcloud.id))
        XCTAssertEqual(model.quickSaveTitle, "Save to Nextcloud")
    }

    func testAPlaceThatIsGoneFallsBackToThePhone() {
        let model = model(places: [nextcloud])
        model.settings.lastDestination = Destination.place(UUID()).key
        XCTAssertEqual(model.quickDestination, .phone)
    }

    func testShareIsNeverUsedWithoutAsking() {
        let model = model()
        model.settings.lastDestination = Destination.share.key
        XCTAssertEqual(model.quickDestination, .phone)
    }

    func testTheSuggestedNameFollowsNameFromText() {
        let model = model()
        let draft = Draft(look: .colour, languages: [], created: .now)
        XCTAssertTrue(model.suggestedName(for: draft).hasSuffix(" Scan"))
        model.settings.nameFromText = false
        XCTAssertTrue(model.suggestedName(for: draft).hasSuffix(" Scan"))
    }

    func testTheQuickActionsAreKnown() {
        XCTAssertTrue(WaysIn.shared.handle(UIApplicationShortcutItem(type: "at.stefl.quire.scan", localizedTitle: "Scan")))
        XCTAssertEqual(WaysIn.shared.pending, .scan)
        XCTAssertTrue(WaysIn.shared.handle(UIApplicationShortcutItem(type: "at.stefl.quire.import", localizedTitle: "Import")))
        XCTAssertEqual(WaysIn.shared.pending, .importPhotos)
        XCTAssertFalse(WaysIn.shared.handle(UIApplicationShortcutItem(type: "elsewhere", localizedTitle: "Other")))
        WaysIn.shared.pending = nil
    }

    func testImportOpensThePhotoPicker() {
        let model = model()
        model.open(.importPhotos)
        XCTAssertEqual(model.flow?.picking, true)
        XCTAssertTrue(model.settings.welcomeSeen)
    }

    func testScanWithoutACameraSaysSo() throws {
        try XCTSkipIf(VisionKitCamera.isAvailable, "This device has a camera.")
        let model = model()
        model.open(.scan)
        XCTAssertNil(model.flow)
        XCTAssertTrue(model.cameraMissing)
    }

    func testAnUnfinishedScanStaysOpen() {
        let model = model()
        model.importPhotos()
        let unfinished = model.flow?.id
        model.open(.scan)
        XCTAssertEqual(model.flow?.id, unfinished)
        XCTAssertFalse(model.cameraMissing)
    }

    func testASavedScanMakesRoomForTheNext() {
        let model = model()
        model.importPhotos()
        let saved = model.flow
        saved?.saved = .failed("")
        model.open(.importPhotos)
        XCTAssertNotNil(model.flow)
        XCTAssertNotEqual(model.flow?.id, saved?.id)
    }
}
