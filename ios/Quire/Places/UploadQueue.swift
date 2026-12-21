import BackgroundTasks
import Foundation
import Network
import Observation

/// A PDF that waits to go to a WebDAV place.
struct QueuedUpload: Codable, Identifiable, Hashable, Sendable {
    /// The same id as its entry in Recently saved.
    var id: UUID
    /// The name without `.pdf`.
    var name: String
    var placeID: UUID
    var failures = 0
    var nextTry: Date
    /// The server did not accept the password: it waits for the user (spec/places.md).
    var authFailed = false
}

/// The uploads (spec/places.md, "The upload queue"). Each PDF is kept in the app's own storage
/// until the server has it; failures are tried again when the network comes back, when the app
/// becomes active, on a schedule, and from a background task.
@MainActor @Observable
final class UploadQueue {
    static let backgroundTask = "at.stefl.quire.upload"

    private(set) var items: [QueuedUpload] {
        didSet { try? JSONEncoder().encode(items).write(to: directory.appending(path: "queue.json"), options: .atomic) }
    }

    @ObservationIgnored private let directory: URL
    @ObservationIgnored private let places: PlaceStore
    @ObservationIgnored private let recents: RecentStore
    /// False in the demo mode: nothing goes out.
    @ObservationIgnored private let uploads: Bool
    @ObservationIgnored private var running = false
    /// The uploads being sent now, so that no file goes up twice.
    @ObservationIgnored private var sending: Set<UUID> = []
    @ObservationIgnored private var timer: Task<Void, Never>?
    @ObservationIgnored private let monitor = NWPathMonitor()
    @ObservationIgnored private var online = true

    init(directory: URL, places: PlaceStore, recents: RecentStore, uploads: Bool = true, items: [QueuedUpload]? = nil) {
        self.directory = directory
        self.places = places
        self.recents = recents
        self.uploads = uploads
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        self.items =
            items ?? (try? Data(contentsOf: directory.appending(path: "queue.json"))).flatMap {
                try? JSONDecoder().decode([QueuedUpload].self, from: $0)
            } ?? []
        guard uploads else { return }
        monitor.pathUpdateHandler = { [weak self] path in
            let online = path.status == .satisfied
            Task { @MainActor in self?.network(online: online) }
        }
        monitor.start(queue: DispatchQueue(label: "at.stefl.quire.network"))
    }

    func waiting(for placeID: UUID) -> [QueuedUpload] { items.filter { $0.placeID == placeID } }

    func file(of item: QueuedUpload) -> URL { directory.appending(path: "\(item.id.uuidString).pdf") }

    /// Keeps the PDF and tries the first upload; returns the name it got on the server (without
    /// `.pdf`) if it went up at once, else nil.
    func add(pdf: Data, id: UUID, name: String, place: Place) async throws -> String? {
        let item = QueuedUpload(id: id, name: name, placeID: place.id, nextTry: .now)
        try pdf.write(to: file(of: item), options: .atomic)
        items.append(item)
        let uploaded = await attempt(item.id)
        // A run schedules the next try when it ends.
        if uploaded == nil && !running { scheduleNext() }
        return uploaded
    }

    /// Tries every upload now, also the ones whose password was refused (the user asked).
    func retryNow() async {
        for index in items.indices {
            items[index].nextTry = .now
            items[index].authFailed = false
        }
        await run()
    }

    /// Tries the uploads that are due. Called when the app becomes active and from the background task.
    func run() async {
        guard uploads, !running else { return }
        running = true
        defer {
            running = false
            scheduleNext()
        }
        for item in items where !item.authFailed && item.nextTry <= .now {
            await attempt(item.id)
        }
    }

    /// Copies of the waiting PDFs under their names, for the share sheet.
    func copiesToShare(for placeID: UUID) -> [URL] {
        let folder = URL.temporaryDirectory.appending(path: "Share", directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return waiting(for: placeID).compactMap { item in
            let copy = folder.appending(path: "\(item.name).pdf")
            try? FileManager.default.removeItem(at: copy)
            return (try? FileManager.default.copyItem(at: file(of: item), to: copy)) != nil ? copy : nil
        }
    }

    /// Forgets the uploads to a place that is removed, with their files.
    func remove(placeID: UUID) {
        for item in items where item.placeID == placeID { try? FileManager.default.removeItem(at: file(of: item)) }
        items.removeAll { $0.placeID == placeID }
    }

    /// Sends one upload; returns its name on the server (without `.pdf`) when it is done.
    @discardableResult
    private func attempt(_ id: UUID) async -> String? {
        guard uploads, !sending.contains(id), let item = items.first(where: { $0.id == id }),
            let place = places.place(item.placeID)
        else { return nil }
        sending.insert(id)
        defer { sending.remove(id) }
        do throws(WebDAVClient.Failure) {
            let client = try WebDAVClient(place: place, password: Keychain.password(for: place.id) ?? "")
            let folder = WebDAVAddress.folderComponents(place.folder)
            let fileName: String
            do throws(WebDAVClient.Failure) {
                fileName = try await client.upload(file(of: item), folder: folder, name: item.name)
            } catch .status(let status) where status == 404 || status == 409 {
                // The folder went away on the server: make it again, then upload.
                try await client.prepare(folder: folder)
                fileName = try await client.upload(file(of: item), folder: folder, name: item.name)
            }
            let name = String(fileName.dropLast(4))
            try? FileManager.default.removeItem(at: file(of: item))
            items.removeAll { $0.id == id }
            recents.update(id) {
                $0.state = .done
                $0.name = name
            }
            return name
        } catch {
            guard let index = items.firstIndex(where: { $0.id == id }) else { return nil }
            if error == .auth {
                items[index].authFailed = true
                recents.update(id) { $0.state = .failed }
            } else {
                items[index].failures += 1
                items[index].nextTry = .now.addingTimeInterval(RetrySchedule.delay(afterFailures: items[index].failures))
                recents.update(id) { $0.state = .waiting }
            }
            return nil
        }
    }

    private func network(online: Bool) {
        defer { self.online = online }
        // The network came back: try everything that waits.
        guard online, !self.online else { return }
        for index in items.indices where !items[index].authFailed { items[index].nextTry = .now }
        Task { await run() }
    }

    /// A timer while the app runs, and a background task for when it does not.
    private func scheduleNext() {
        timer?.cancel()
        guard let next = items.filter({ !$0.authFailed }).map(\.nextTry).min() else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.backgroundTask)
            return
        }
        timer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(max(1, next.timeIntervalSinceNow)))
            guard !Task.isCancelled else { return }
            await self?.run()
        }
        let request = BGAppRefreshTaskRequest(identifier: Self.backgroundTask)
        request.earliestBeginDate = next
        try? BGTaskScheduler.shared.submit(request)
    }
}
