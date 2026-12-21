import Foundation

/// The URLs of a WebDAV place (spec/places.md): the root from the address and the preset, the
/// folder below it, and which addresses may use plain http.
enum WebDAVAddress {
    /// Whether an address may be used, and whether the user must agree first.
    enum Security: Equatable {
        case encrypted
        /// http to a host in a private network: allowed after the user agrees.
        case unencryptedPrivate
        /// http to a host on the internet: never.
        case refused
        case invalid
    }

    /// The address as typed, made a URL: `https://` is added when there is no scheme, and a
    /// trailing slash is removed.
    static func url(_ address: String) -> URL? {
        var text = address.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        if !text.contains("://") { text = "https://" + text }
        while text.hasSuffix("/") { text.removeLast() }
        guard let url = URL(string: text), let scheme = url.scheme?.lowercased(), scheme == "https" || scheme == "http",
            let host = url.host, !host.isEmpty
        else { return nil }
        return url
    }

    /// The WebDAV root, with a trailing slash. Nextcloud and ownCloud keep the files of a user
    /// below `remote.php/dav/files/<user>/`; a plain WebDAV address is the root itself.
    static func root(kind: Place.Kind, address: String, user: String) -> URL? {
        guard let base = url(address) else { return nil }
        var text = base.absoluteString
        switch kind {
        case .nextcloud, .owncloud:
            // A pasted WebDAV address of Nextcloud already has the path.
            if let range = text.range(of: "/remote.php/") { text = String(text[..<range.lowerBound]) }
            text += "/remote.php/dav/files/\(encode(user.trimmingCharacters(in: .whitespaces)))/"
        case .webdav:
            text += "/"
        }
        return URL(string: text)
    }

    /// The folder as path parts, without empty parts and slashes.
    static func folderComponents(_ folder: String) -> [String] {
        folder.split(separator: "/").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    }

    /// The URL of a folder (with a trailing slash) or a file below the root.
    static func url(root: URL, folder: [String], file: String? = nil) -> URL {
        var text = root.absoluteString
        for part in folder { text += encode(part) + "/" }
        if let file { text += encode(file) }
        return URL(string: text) ?? root
    }

    /// http is only for a host in a private network: 10/8, 172.16/12, 192.168/16, `.local` and localhost.
    static func security(of address: String) -> Security {
        guard let url = url(address), let host = url.host?.lowercased() else { return .invalid }
        if url.scheme?.lowercased() == "https" { return .encrypted }
        return isPrivate(host: host) ? .unencryptedPrivate : .refused
    }

    static func isPrivate(host: String) -> Bool {
        if host == "localhost" || host.hasSuffix(".local") || host == "127.0.0.1" || host == "::1" { return true }
        let parts = host.split(separator: ".").compactMap { Int($0) }
        guard parts.count == 4, host.split(separator: ".").count == 4, parts.allSatisfy({ (0...255).contains($0) })
        else { return false }
        switch (parts[0], parts[1]) {
        case (10, _): return true
        case (172, 16...31): return true
        case (192, 168): return true
        default: return false
        }
    }

    private static func encode(_ part: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/?#;")
        return part.addingPercentEncoding(withAllowedCharacters: allowed) ?? part
    }
}
