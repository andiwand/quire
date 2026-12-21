import XCTest

@testable import Quire

/// A WebDAV server in memory, behind URLSession: it knows which folders and files exist.
final class FakeDAV: URLProtocol, @unchecked Sendable {
    private static let lock = NSLock()
    nonisolated(unsafe) private static var paths: Set<String> = []
    nonisolated(unsafe) private static var log: [String] = []
    static let password = "app-password"

    static func reset(_ existing: Set<String>) {
        lock.withLock {
            paths = existing
            log = []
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
            XCTAssertEqual(error, .folder)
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
