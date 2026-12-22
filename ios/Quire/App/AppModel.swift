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
    /// The screens pushed on Home: Settings, and a place in it.
    var homePath: [HomeRoute] = []

    func showSettings() { homePath = [.settings] }

    /// A place in Settings, for example to change its password.
    func showPlace(_ id: UUID) {
        homePath = places.place(id) == nil ? [.settings] : [.settings, .place(id)]
    }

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
        // The copies for the share sheet and Quick Look of the last run.
        try? FileManager.default.removeItem(at: shareFolder)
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

    /// PDFs and pictures from Files (spec/scanned.md).
    func importFiles() {
        flow = Flow(draft: newDraft(), filing: true)
    }

    /// A way in from outside the app (spec/fast.md): it starts as Scan or Import on Home. An
    /// unfinished scan is never thrown away: it stays open instead.
    func open(_ way: WayIn) {
        settings.welcomeSeen = true
        if let flow {
            guard flow.saved != nil else { return }
            closeFlow()
        }
        switch way {
        case .scan: scan()
        case .importPhotos: importPhotos()
        }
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

    /// Save without asking (spec/fast.md): the place used last, the phone when it is gone; never
    /// Share, which needs the user to pick an app.
    var quickDestination: Destination {
        let destination = preferredDestination
        return destination == .share ? .phone : destination
    }

    /// The primary button of Pages with Save without asking: "Save to Nextcloud".
    var quickSaveTitle: String {
        switch quickDestination {
        case .place(let id): String(localized: "Save to \(places.place(id)?.name ?? "")")
        case .phone, .share: String(localized: "Save to this phone")
        }
    }

    /// The suggested name (spec/names.md), once the text is read.
    func suggestedName(for draft: Draft) -> String {
        DocumentName.suggest(date: draft.created, lines: settings.nameFromText ? draft.firstPageLines : nil, calendar: calendar)
    }

    /// Saves without asking: waits for the text, then saves with the suggested name to the place
    /// used last, with Look scanned as last chosen. It never sets a password.
    func saveWithoutAsking(_ draft: Draft) async -> SaveOutcome {
        await draft.waitForText()
        return await save(draft, name: suggestedName(for: draft), to: quickDestination)
    }

    /// Writes the PDF and sends it where the user chose. A `password` encrypts it; it is not kept,
    /// and the upload queue keeps the encrypted PDF.
    func save(_ draft: Draft, name: String, to destination: Destination, password: String? = nil) async -> SaveOutcome {
        let cleaned = DocumentName.clean(name)
        let name = cleaned.isEmpty ? DocumentName.suggest(date: draft.created, lines: nil, calendar: calendar) : cleaned
        let pdf = await draft.makePDF(title: name, version: Self.version, size: settings.fileSize, scanned: settings.lookScanned, password: password,
            saved: now())
        let pages = draft.pages.count
        let searchable = draft.pages.contains { !(draft.text(of: $0) ?? []).isEmpty }
        switch destination {
        case .phone:
            do {
                let fileName = try PhoneFolder.save(pdf, name: name)
                settings.lastDestination = destination.key
                let file = SaveOutcome.File(
                    name: String(fileName.dropLast(4)), pages: pages, bytes: pdf.count,
                    url: PhoneFolder.url.appending(path: fileName), searchable: searchable)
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
                // A copy to open and share from the Saved screen; the queue deletes its own.
                let file = SaveOutcome.File(
                    name: uploaded ?? name, pages: pages, bytes: pdf.count, url: Self.copyToShare(pdf, name: uploaded ?? name), searchable: searchable)
                if uploaded != nil { return .saved(file, to: place.label) }
                if queue.refused(entry.id) { return .refused(file, place: place.name, id: place.id) }
                return .waiting(file, for: place.name)
            } catch {
                recents.remove(entry.id)
                return .failed(String(localized: "The PDF could not be kept for the upload."))
            }
        case .share:
            guard let url = Self.copyToShare(pdf, name: name) else {
                return .failed(String(localized: "The PDF could not be written on this phone."))
            }
            return .share(SaveOutcome.File(name: name, pages: pages, bytes: pdf.count, url: url, searchable: searchable), url)
        }
    }

    /// The copies of PDFs for the share sheet and Quick Look, in the temporary folder.
    nonisolated static var shareFolder: URL { URL.temporaryDirectory.appending(path: "Share", directoryHint: .isDirectory) }

    /// Writes the PDF under its name into the temporary folder, for the share sheet and Quick Look.
    private static func copyToShare(_ pdf: Data, name: String) -> URL? {
        let url = shareFolder.appending(path: "\(name).pdf")
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try pdf.write(to: url, options: .atomic)
            return url
        } catch {
            return nil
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

enum HomeRoute: Hashable {
    case settings
    case place(UUID)
    /// Settings › Text › Languages.
    case languages
}

/// What happened when a document was saved.
enum SaveOutcome: Equatable {
    struct File: Equatable {
        var name: String
        var pages: Int
        var bytes: Int
        /// The PDF to open or share: the file on the phone, or a copy.
        var url: URL?
        /// Whether text was read on some page: only then is the PDF searchable.
        var searchable = true
    }

    case saved(File, to: String)
    case waiting(File, for: String)
    /// The server of the place did not accept the password; the PDF waits in the queue.
    case refused(File, place: String, id: UUID)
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
    /// The document picker of Files is open.
    var filing: Bool
    /// The Import screen, while photos are looked at.
    var importing: ImportBatch?
    var corners: Corners?
    var naming = false
    var saved: SaveOutcome?
    /// The pages opened one by one (the One page screen).
    var path: [UUID] = []
    /// The page removed or split in two last and where it was, for Undo on One page and on Pages.
    var removed: Removed?

    struct Removed {
        var page: DraftPage
        var index: Int
        /// The halves that took its place (Split in two); none when it was deleted.
        var halves: [UUID] = []
    }

    init(draft: Draft, camera: Camera? = nil, picking: Bool = false, filing: Bool = false, importing: ImportBatch? = nil) {
        self.draft = draft
        self.camera = camera
        self.picking = picking
        self.filing = filing
        self.importing = importing
    }
}
