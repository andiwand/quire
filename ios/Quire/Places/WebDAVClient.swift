import Foundation

/// Plain WebDAV over URLSession (spec/places.md): PROPFIND to look, MKCOL to make a folder, PUT
/// to upload. Basic authentication, only over TLS or in a private network.
struct WebDAVClient: Sendable {
    enum Failure: Error, Equatable {
        /// 401 or 403: the user or the password is wrong. Not retried by itself.
        case auth
        /// No answer: no network, a wrong address, a timeout.
        case noAnswer
        /// The folder does not exist and could not be made.
        case folder
        /// A redirect (3xx), which is not followed: the address is not the one the server uses.
        case moved
        /// Any other answer of the server.
        case status(Int)
    }

    var root: URL
    var user: String
    var password: String
    var session: URLSession

    static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 30
        configuration.waitsForConnectivity = false
        return URLSession(configuration: configuration)
    }()

    /// Redirects are not followed: the password goes only to the address the user checked.
    private final class NoRedirects: NSObject, URLSessionTaskDelegate, Sendable {
        func urlSession(
            _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest
        ) async -> URLRequest? { nil }
    }

    private static let noRedirects = NoRedirects()

    init(place: Place, password: String, session: URLSession = Self.session) throws(Failure) {
        guard let root = place.root else { throw .noAnswer }
        self.init(root: root, user: place.user, password: password, session: session)
    }

    init(root: URL, user: String, password: String, session: URLSession = Self.session) {
        self.root = root
        self.user = user
        self.password = password
        self.session = session
    }

    // MARK: - Check and add

    /// Looks at the folder, and makes each missing part of it from the root. Returns whether it
    /// made the folder.
    @discardableResult
    func prepare(folder: [String]) async throws(Failure) -> Bool {
        switch try await propfind(WebDAVAddress.url(root: root, folder: folder)) {
        case 200, 207: return false
        case 401, 403: throw .auth
        case 404, 409: break
        // Another answer, such as 405 (no WebDAV here) or 500: the server says what is wrong.
        case let status: throw .status(status)
        }
        // The root itself is missing: there is no WebDAV folder at this address.
        guard !folder.isEmpty else { throw .status(404) }
        for depth in 1...folder.count {
            let url = WebDAVAddress.url(root: root, folder: Array(folder.prefix(depth)))
            let found = try await propfind(url)
            if found == 200 || found == 207 { continue }
            if found == 401 || found == 403 { throw .auth }
            let made = try await send(request(url, method: "MKCOL"))
            // 405: it exists after all.
            guard made == 201 || made == 405 else { throw made == 401 || made == 403 ? .auth : .folder }
        }
        return true
    }

    // MARK: - Upload

    /// Uploads a PDF under the first free name (`name.pdf`, `name 2.pdf`…) and returns that name.
    func upload(_ file: URL, folder: [String], name: String) async throws(Failure) -> String {
        var free: String?
        for n in 1...100 {
            let candidate = DocumentName.numbered(name, n)
            let found = try await propfind(WebDAVAddress.url(root: root, folder: folder, file: candidate))
            if found == 404 {
                free = candidate
                break
            }
            if found == 401 || found == 403 { throw .auth }
            guard found == 200 || found == 207 else { throw .status(found) }
        }
        // 100 files of that name: never overwrite one.
        guard let fileName = free else { throw .status(409) }
        var put = request(WebDAVAddress.url(root: root, folder: folder, file: fileName), method: "PUT")
        put.setValue("application/pdf", forHTTPHeaderField: "Content-Type")
        let status: Int
        do {
            let (_, response) = try await session.upload(for: put, fromFile: file, delegate: Self.noRedirects)
            status = (response as? HTTPURLResponse)?.statusCode ?? 0
        } catch {
            throw .noAnswer
        }
        switch status {
        case 200, 201, 204: return fileName
        case 401, 403: throw .auth
        case 300..<400: throw .moved
        default: throw .status(status)
        }
    }

    // MARK: - Requests

    private func propfind(_ url: URL) async throws(Failure) -> Int {
        var request = request(url, method: "PROPFIND")
        request.setValue("0", forHTTPHeaderField: "Depth")
        request.setValue("application/xml; charset=utf-8", forHTTPHeaderField: "Content-Type")
        request.httpBody = Data(
            #"<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"#
                .utf8)
        return try await send(request)
    }

    private func request(_ url: URL, method: String) -> URLRequest {
        var request = URLRequest(url: url)
        request.httpMethod = method
        let credentials = Data("\(user):\(password)".utf8).base64EncodedString()
        request.setValue("Basic \(credentials)", forHTTPHeaderField: "Authorization")
        return request
    }

    private func send(_ request: URLRequest) async throws(Failure) -> Int {
        let status: Int
        do {
            let (_, response) = try await session.data(for: request, delegate: Self.noRedirects)
            status = (response as? HTTPURLResponse)?.statusCode ?? 0
        } catch {
            throw .noAnswer
        }
        if (300..<400).contains(status) { throw .moved }
        return status
    }
}
