import Foundation
import Observation

/// Where the app is and what it keeps: the settings, the places, the recent list, the upload
/// queue, and the scan being made.
@MainActor @Observable
final class AppModel {
    let settings: Settings
    let places: PlaceStore
    let recents: RecentStore
    let queue: UploadQueue
    /// The clock: the real one, or the fixed time of the demo mode.
    @ObservationIgnored let now: () -> Date
    /// The calendar for the greeting and the names.
    @ObservationIgnored let calendar: Calendar

    /// The scan being made, shown over Home.
    var flow: Flow?
    /// The simulator and some iPads have no document camera.
    var cameraMissing = false
    /// The screens pushed on Home: only Settings.
    var homePath: [HomeRoute] = []

    func showSettings() { homePath = [.settings] }

    init(
        settings: Settings, places: PlaceStore, recents: RecentStore, queue: UploadQueue,
        now: @escaping () -> Date = Date.init, calendar: Calendar = .current
    ) {
        self.settings = settings
        self.places = places
        self.recents = recents
        self.queue = queue
        self.now = now
        self.calendar = calendar
    }

    /// The app as it starts: everything kept in the app's settings and storage.
    static func live() -> AppModel {
        // The photos of a scan that was never saved or discarded, because the app was ended.
        try? FileManager.default.removeItem(at: Draft.directory)
        let defaults = UserDefaults.standard
        let places = PlaceStore(defaults: defaults)
        let recents = RecentStore(defaults: defaults)
        let queue = UploadQueue(
            directory: URL.applicationSupportDirectory.appending(path: "Queue", directoryHint: .isDirectory),
            places: places, recents: recents)
        return AppModel(settings: Settings(defaults: defaults), places: places, recents: recents, queue: queue)
    }

    static var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0"
    }

    // MARK: - Starting a scan

    func newDraft() -> Draft {
        Draft(look: settings.look, languages: settings.languages, created: now())
    }

    /// Opens the camera, or says that there is none.
    func scan() {
        guard VisionKitCamera.isAvailable else {
            cameraMissing = true
            return
        }
        flow = Flow(draft: newDraft(), camera: .add)
    }

    func importPhotos() {
        flow = Flow(draft: newDraft(), picking: true)
    }

    func closeFlow() {
        flow?.draft.discard()
        flow = nil
    }

    // MARK: - Saving

    /// The places to save to, in the order of the Save sheet: the phone, each WebDAV place, Share.
    var destinations: [Destination] {
        [.phone] + places.places.map { .place($0.id) } + [.share]
    }

    func title(of destination: Destination) -> String {
        switch destination {
        case .phone: String(localized: "This phone")
        case .share: String(localized: "Share…")
        case .place(let id): places.place(id)?.name ?? ""
        }
    }

    func subtitle(of destination: Destination) -> String {
        switch destination {
        case .phone: String(localized: "Files › Open Scanner")
        case .share: String(localized: "Another app")
        case .place(let id):
            places.place(id).map { WebDAVAddress.folderComponents($0.folder).joined(separator: " › ") } ?? ""
        }
    }

    /// The place to select in the Save sheet: the one used last.
    var preferredDestination: Destination {
        Destination(key: settings.lastDestination).flatMap { destinations.contains($0) ? $0 : nil } ?? .phone
    }

    /// Writes the PDF and sends it where the user chose.
    func save(_ draft: Draft, name: String, to destination: Destination) async -> SaveOutcome {
        let cleaned = DocumentName.clean(name)
        let name = cleaned.isEmpty ? DocumentName.suggest(date: draft.created, lines: nil, calendar: calendar) : cleaned
        let pdf = await draft.makePDF(title: name, version: Self.version)
        let pages = draft.pages.count
        switch destination {
        case .phone:
            do {
                let fileName = try PhoneFolder.save(pdf, name: name)
                settings.lastDestination = destination.key
                let file = SaveOutcome.File(name: String(fileName.dropLast(4)), pages: pages, bytes: pdf.count)
                recents.add(Recent(
                    name: file.name, pages: pages, destination: destination.key, placeName: title(of: .phone),
                    state: .done, date: now(), fileName: fileName))
                return .saved(file, to: String(localized: "This phone › Open Scanner"))
            } catch {
                return .failed(String(localized: "The PDF could not be written on this phone."))
            }
        case .place(let id):
            guard let place = places.place(id) else { return .failed(String(localized: "This place no longer exists.")) }
            settings.lastDestination = destination.key
            let entry = Recent(
                name: name, pages: pages, destination: destination.key, placeName: place.name, state: .waiting, date: now())
            recents.add(entry)
            do {
                let uploaded = try await queue.add(pdf: pdf, id: entry.id, name: name, place: place)
                let file = SaveOutcome.File(name: uploaded ?? name, pages: pages, bytes: pdf.count)
                return uploaded != nil ? .saved(file, to: place.label) : .waiting(file, for: place.name)
            } catch {
                recents.remove(entry.id)
                return .failed(String(localized: "The PDF could not be kept for the upload."))
            }
        case .share:
            let url = URL.temporaryDirectory.appending(path: "Share/\(name).pdf")
            do {
                try FileManager.default.createDirectory(
                    at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
                try pdf.write(to: url, options: .atomic)
                return .share(SaveOutcome.File(name: name, pages: pages, bytes: pdf.count), url)
            } catch {
                return .failed(String(localized: "The PDF could not be written on this phone."))
            }
        }
    }

    // MARK: - Home

    /// "Good morning" before 12:00, "Good afternoon" before 18:00, else "Good evening".
    var greeting: String {
        let hour = calendar.component(.hour, from: now())
        if hour < 12 { return String(localized: "Good morning") }
        if hour < 18 { return String(localized: "Good afternoon") }
        return String(localized: "Good evening")
    }
}

enum HomeRoute: Hashable { case settings }

/// What happened when a document was saved.
enum SaveOutcome: Equatable {
    struct File: Equatable {
        var name: String
        var pages: Int
        var bytes: Int
    }

    case saved(File, to: String)
    case waiting(File, for: String)
    case share(File, URL)
    case failed(String)
}

/// A scan being made: the draft and the screens over it.
@MainActor @Observable
final class Flow: Identifiable {
    enum Camera: Identifiable, Equatable {
        case add
        case retake(UUID)
        var id: String {
            switch self {
            case .add: "add"
            case .retake(let id): id.uuidString
            }
        }
    }

    /// A page or an imported photo whose corners are moved.
    enum Corners: Identifiable, Equatable {
        case page(UUID)
        case photo(UUID)
        var id: UUID {
            switch self {
            case .page(let id), .photo(let id): id
            }
        }
    }

    let id = UUID()
    let draft: Draft
    var camera: Camera?
    var picking: Bool
    /// The Import screen, while photos are looked at.
    var importing: ImportBatch?
    var corners: Corners?
    var naming = false
    var saved: SaveOutcome?
    /// The pages opened one by one (the One page screen).
    var path: [UUID] = []

    init(draft: Draft, camera: Camera? = nil, picking: Bool = false, importing: ImportBatch? = nil) {
        self.draft = draft
        self.camera = camera
        self.picking = picking
        self.importing = importing
    }
}
