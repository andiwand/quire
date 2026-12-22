import Foundation
import Observation
import Vision

/// The choices of the Settings screen, kept in the app's settings.
@MainActor @Observable
final class Settings {
    @ObservationIgnored private let defaults: UserDefaults

    var welcomeSeen: Bool { didSet { defaults.set(welcomeSeen, forKey: "welcomeSeen") } }
    var look: Look { didSet { defaults.set(look.rawValue, forKey: "look") } }
    var fileSize: FileSize { didSet { defaults.set(fileSize.rawValue, forKey: "fileSize") } }
    /// The languages to read, as Vision's codes, in order of preference.
    var languages: [String] { didSet { defaults.set(languages, forKey: "languages") } }
    var nameFromText: Bool { didSet { defaults.set(nameFromText, forKey: "nameFromText") } }
    /// `Destination.key` of the place used last.
    var lastDestination: String { didSet { defaults.set(lastDestination, forKey: "lastDestination") } }
    /// The switch Look scanned of Name & save (spec/scanned.md).
    var lookScanned: Bool { didSet { defaults.set(lookScanned, forKey: "lookScanned") } }
    /// Save on Pages saves at once to the place used last (spec/fast.md).
    var saveWithoutAsking: Bool { didSet { defaults.set(saveWithoutAsking, forKey: "saveWithoutAsking") } }

    /// The languages Vision reads (accurate, its current revision), as its codes.
    static let supportedLanguages: [String] = {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.revision = VNRecognizeTextRequest.currentRevision
        return (try? request.supportedRecognitionLanguages()) ?? ["en-US"]
    }()

    /// The languages offered, with their names in the user's language, by name.
    static let readableLanguages: [(code: String, name: String)] =
        supportedLanguages
        .map { code in (code, Locale.current.localizedString(forIdentifier: code) ?? code) }
        .sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending }

    init(defaults: UserDefaults) {
        self.defaults = defaults
        welcomeSeen = defaults.bool(forKey: "welcomeSeen")
        look = defaults.string(forKey: "look").flatMap(Look.init(rawValue:)) ?? .auto
        fileSize = defaults.string(forKey: "fileSize").flatMap(FileSize.init(rawValue:)) ?? .standard
        languages =
            defaults.stringArray(forKey: "languages")
            ?? Self.defaultLanguages(preferred: Locale.preferredLanguages, supported: Self.supportedLanguages)
        nameFromText = defaults.object(forKey: "nameFromText") as? Bool ?? true
        lastDestination = defaults.string(forKey: "lastDestination") ?? Destination.phone.key
        lookScanned = defaults.bool(forKey: "lookScanned")
        saveWithoutAsking = defaults.bool(forKey: "saveWithoutAsking")
    }

    /// The first choice (spec/flow.md, Settings › Text): the phone's preferred languages that can
    /// be read, in their order, then English.
    static func defaultLanguages(preferred: [String], supported: [String]) -> [String] {
        var chosen: [String] = []
        for identifier in preferred {
            if let code = match(identifier, in: supported), !chosen.contains(code) { chosen.append(code) }
        }
        if let english = match("en-US", in: supported), !chosen.contains(english) { chosen.append(english) }
        return chosen.isEmpty ? Array(supported.prefix(1)) : chosen
    }

    /// The code of Vision for a language of the phone ("de-AT" is read as "de-DE", "zh-TW" as
    /// "zh-Hant"): the same code, else the same language with the same script, preferring the same
    /// region; nil when Vision does not read it.
    static func match(_ identifier: String, in supported: [String]) -> String? {
        let wanted = Locale.Language(identifier: identifier.replacingOccurrences(of: "_", with: "-"))
        if let same = supported.first(where: { Locale.Language(identifier: $0) == wanted }) { return same }
        guard let language = wanted.languageCode else { return nil }
        func script(_ language: Locale.Language) -> Locale.Script? { Locale.Language(identifier: language.maximalIdentifier).script }
        let wantedScript = script(wanted)
        let candidates = supported.filter { code in
            let candidate = Locale.Language(identifier: code)
            guard candidate.languageCode == language else { return false }
            let theirs = script(candidate)
            return wantedScript == nil || theirs == nil || wantedScript == theirs
        }
        return candidates.first { Locale.Language(identifier: $0).region == wanted.region && wanted.region != nil }
            ?? candidates.first
    }
}

/// The WebDAV places. Their passwords are in the Keychain.
@MainActor @Observable
final class PlaceStore {
    @ObservationIgnored private let defaults: UserDefaults

    private(set) var places: [Place] {
        didSet { defaults.set(try? JSONEncoder().encode(places), forKey: "places") }
    }

    init(defaults: UserDefaults, places: [Place]? = nil) {
        self.defaults = defaults
        self.places =
            places ?? defaults.data(forKey: "places").flatMap { try? JSONDecoder().decode([Place].self, from: $0) } ?? []
    }

    func place(_ id: UUID) -> Place? { places.first { $0.id == id } }

    func add(_ place: Place, password: String) {
        Keychain.setPassword(password, for: place.id)
        places.append(place)
    }

    /// The place changed, for example its password: the same id, so its waiting scans follow it.
    func update(_ place: Place, password: String) {
        guard let index = places.firstIndex(where: { $0.id == place.id }) else { return }
        Keychain.setPassword(password, for: place.id)
        places[index] = place
    }

    func remove(_ id: UUID) {
        Keychain.delete(id)
        places.removeAll { $0.id == id }
    }
}

/// A document in "Recently saved" (spec/places.md). No copy of the document is kept for it.
struct Recent: Codable, Identifiable, Hashable, Sendable {
    enum State: String, Codable, Sendable { case done, waiting, failed }

    var id = UUID()
    /// The name without `.pdf`.
    var name: String
    var pages: Int
    /// `Destination.key` of the place.
    var destination: String
    var placeName: String
    var state: State
    var date: Date
    /// On the phone: the file name in the app's folder, to open it.
    var fileName: String?
}

/// The last 20 saved documents, and every one that waits or failed (spec/places.md).
@MainActor @Observable
final class RecentStore {
    static let limit = 20
    @ObservationIgnored private let defaults: UserDefaults

    private(set) var entries: [Recent] {
        didSet { defaults.set(try? JSONEncoder().encode(entries), forKey: "recents") }
    }

    init(defaults: UserDefaults, entries: [Recent]? = nil) {
        self.defaults = defaults
        self.entries =
            entries ?? defaults.data(forKey: "recents").flatMap { try? JSONDecoder().decode([Recent].self, from: $0) } ?? []
    }

    func add(_ entry: Recent) {
        entries.insert(entry, at: 0)
        trim()
    }

    func remove(_ id: UUID) { entries.removeAll { $0.id == id } }

    func update(_ id: UUID, change: (inout Recent) -> Void) {
        guard let index = entries.firstIndex(where: { $0.id == id }) else { return }
        change(&entries[index])
        trim()
    }

    /// Keeps the newest 20 done entries; one that waits or failed stays until it is done, since its
    /// scan is still on the phone.
    private func trim() {
        var done = 0
        let kept = entries.filter { entry in
            guard entry.state == .done else { return true }
            done += 1
            return done <= Self.limit
        }
        if kept.count < entries.count { entries = kept }
    }
}

/// The app's folder in Files ("On My iPhone › Open Scanner").
enum PhoneFolder {
    static var url: URL { URL.documentsDirectory }

    /// Writes the PDF under the first free name and returns that name.
    static func save(_ pdf: Data, name: String) throws -> String {
        let manager = FileManager.default
        var n = 1
        while manager.fileExists(atPath: url.appending(path: DocumentName.numbered(name, n)).path) { n += 1 }
        let fileName = DocumentName.numbered(name, n)
        try pdf.write(to: url.appending(path: fileName), options: .atomic)
        return fileName
    }
}
