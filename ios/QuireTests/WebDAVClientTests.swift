import XCTest

@testable import Quire

/// A WebDAV server in memory, behind URLSession: it knows which folders and files exist.
final class FakeDAV: URLProtocol, @unchecked Sendable {
    private static let lock = NSLock()
    nonisolated(unsafe) private static var paths: Set<String> = []
    nonisolated(unsafe) private static var log: [String] = []
    /// A full server: every PUT is answered with 507.
    nonisolated(unsafe) private static var full = false
    static let password = "app-password"

    static func reset(_ existing: Set<String>, full: Bool = false) {
        lock.withLock {
            paths = existing
            log = []
            Self.full = full
        }
    }

    static var requests: [String] { lock.withLock { log } }

    static var session: URLSession {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [FakeDAV.self]
        return URLSession(configuration: configuration)
    }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}

    override func startLoading() {
        let method = request.httpMethod ?? "GET"
        let path = request.url!.path(percentEncoded: false)
        if path.hasSuffix("/moved/") { return redirect(method: method, path: path) }
        let authorized = request.value(forHTTPHeaderField: "Authorization")
            == "Basic " + Data("maria:\(Self.password)".utf8).base64EncodedString()
        let status: Int = Self.lock.withLock {
            Self.log.append("\(method) \(path)")
            guard authorized else { return 401 }
            let trimmed = path.hasSuffix("/") ? String(path.dropLast()) : path
            switch method {
            case "PROPFIND": return Self.paths.contains(trimmed) ? 207 : 404
            case "MKCOL":
                Self.paths.insert(trimmed)
                return 201
            case "PUT":
                if Self.full { return 507 }
                // As a real server: no file in a folder that is not there.
                guard Self.paths.contains(String(trimmed[..<trimmed.lastIndex(of: "/")!])) else { return 409 }
                Self.paths.insert(trimmed)
                return 201
            default: return 405
            }
        }
        client?.urlProtocol(
            self, didReceive: HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: nil, headerFields: nil)!,
            cacheStoragePolicy: .notAllowed)
        client?.urlProtocolDidFinishLoading(self)
    }

    /// A server that sends the client to another host.
    private func redirect(method: String, path: String) {
        Self.lock.withLock { Self.log.append("\(method) \(path)") }
        let target = URL(string: "https://elsewhere.example/stolen/")!
        let response = HTTPURLResponse(
            url: request.url!, statusCode: 301, httpVersion: nil, headerFields: ["Location": target.absoluteString])!
        client?.urlProtocol(self, wasRedirectedTo: URLRequest(url: target), redirectResponse: response)
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocolDidFinishLoading(self)
    }
}

final class WebDAVClientTests: XCTestCase {
    private let root = URL(string: "https://cloud.example.com/remote.php/dav/files/maria/")!
    private let base = "/remote.php/dav/files/maria"

    private func client(password: String = FakeDAV.password) -> WebDAVClient {
        WebDAVClient(root: root, user: "maria", password: password, session: FakeDAV.session)
    }

    func testCheckMakesTheMissingFolders() async throws {
        FakeDAV.reset([base])
        try await client().prepare(folder: ["Documents", "Scans"])
        XCTAssertEqual(
            FakeDAV.requests,
            [
                "PROPFIND \(base)/Documents/Scans/", "PROPFIND \(base)/Documents/", "MKCOL \(base)/Documents/",
                "PROPFIND \(base)/Documents/Scans/", "MKCOL \(base)/Documents/Scans/",
            ])
    }

    func testAWrongPasswordIsSaidAsSuch() async {
        FakeDAV.reset([base])
        do {
            try await client(password: "wrong").prepare(folder: ["Scans"])
            XCTFail("The check passed")
        } catch {
            XCTAssertEqual(error, .auth)
        }
    }

    func testARedirectIsNotFollowed() async {
        FakeDAV.reset([base])
        do {
            try await client().prepare(folder: ["moved"])
            XCTFail("The check passed")
        } catch {
            XCTAssertEqual(error, .moved)
        }
        // The password never went to the other host.
        XCTAssertEqual(FakeDAV.requests, ["PROPFIND \(base)/moved/"])
    }

    func testUploadTakesTheNextFreeName() async throws {
        FakeDAV.reset([base, "\(base)/Scans", "\(base)/Scans/2026-12-21 Scan.pdf", "\(base)/Scans/2026-12-21 Scan 2.pdf"])
        let file = URL.temporaryDirectory.appending(path: "upload.pdf")
        try Data("%PDF-1.7".utf8).write(to: file)
        let name = try await client().upload(file, folder: ["Scans"], name: "2026-12-21 Scan")
        XCTAssertEqual(name, "2026-12-21 Scan 3.pdf")
        XCTAssertEqual(FakeDAV.requests.last, "PUT \(base)/Scans/2026-12-21 Scan 3.pdf")
    }
}


/// The queue with a server behind it: a folder that went away, a server that keeps refusing.
@MainActor
final class UploadQueueTests: XCTestCase {
    private let base = "/remote.php/dav/files/maria"
    private let place = Place(kind: .nextcloud, name: "Nextcloud", address: "https://cloud.example.com", user: "maria", folder: "Scans")

    private func queue(refusals: Int? = nil) throws -> (UploadQueue, RecentStore, UUID) {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        let directory = URL.temporaryDirectory.appending(path: "QueueTest-\(UUID().uuidString)", directoryHint: .isDirectory)
        addTeardownBlock {
            defaults.removePersistentDomain(forName: suite)
            try? FileManager.default.removeItem(at: directory)
        }
        let entry = Recent(name: "Scan", pages: 1, destination: place.id.uuidString, placeName: place.name, state: .waiting, date: .now)
        let recents = RecentStore(defaults: defaults, entries: [entry])
        let item = QueuedUpload(id: entry.id, name: entry.name, placeID: place.id, nextTry: .now, refusals: refusals)
        let queue = UploadQueue(
            directory: directory, places: PlaceStore(defaults: defaults, places: [place]), recents: recents, items: [item],
            session: FakeDAV.session, password: { _ in FakeDAV.password })
        try Data("%PDF-1.7".utf8).write(to: queue.file(of: item))
        return (queue, recents, entry.id)
    }

    func testAFolderThatIsGoneIsMadeAgain() async throws {
        FakeDAV.reset([base])
        let (queue, recents, id) = try queue()
        await queue.run()
        XCTAssertEqual(
            FakeDAV.requests,
            [
                "PROPFIND \(base)/Scans/Scan.pdf", "PUT \(base)/Scans/Scan.pdf", "PROPFIND \(base)/Scans/",
                "PROPFIND \(base)/Scans/", "MKCOL \(base)/Scans/", "PROPFIND \(base)/Scans/Scan.pdf",
                "PUT \(base)/Scans/Scan.pdf",
            ])
        XCTAssertTrue(queue.items.isEmpty)
        XCTAssertEqual(recents.entries.first { $0.id == id }?.state, .done)
    }

    func testAFullServerIsTriedAgainAndThenSaysWhy() async throws {
        FakeDAV.reset([base, "\(base)/Scans"], full: true)
        let (first, firstRecents, firstID) = try queue()
        await first.run()
        XCTAssertEqual(first.items.first?.refusals, 1)
        XCTAssertNil(first.problem(firstID))
        XCTAssertEqual(firstRecents.entries.first?.state, .waiting)

        let (last, recents, id) = try queue(refusals: RetrySchedule.maxRefusals - 1)
        await last.run()
        XCTAssertEqual(last.problem(id), .full)
        XCTAssertEqual(recents.entries.first?.state, .failed)
        // The PDF stays until the user tries again.
        XCTAssertTrue(FileManager.default.fileExists(atPath: last.file(of: last.items[0]).path))
    }

    func testOnlyRefusalsStop() {
        XCTAssertEqual(UploadProblem(.status(507)), .full)
        XCTAssertEqual(UploadProblem(.folder), .folder)
        XCTAssertEqual(UploadProblem(.status(405)), .refused)
        XCTAssertEqual(UploadProblem(.moved), .refused)
        XCTAssertNil(UploadProblem(.status(503)))
        XCTAssertNil(UploadProblem(.noAnswer))
        XCTAssertNil(UploadProblem(.auth))
    }
}
