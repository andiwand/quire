import Foundation

/// A WebDAV folder to save to (spec/places.md). The password is not here but in the Keychain.
struct Place: Codable, Identifiable, Hashable, Sendable {
    enum Kind: String, Codable, CaseIterable, Identifiable, Sendable {
        case nextcloud, owncloud, webdav

        var id: String { rawValue }

        var title: String {
            switch self {
            case .nextcloud: "Nextcloud"
            case .owncloud: "ownCloud"
            case .webdav: "WebDAV"
            }
        }
    }

    var id = UUID()
    var kind: Kind
    /// The name shown in the app; the host unless the user gives one.
    var name: String
    var address: String
    var user: String
    var folder: String

    /// The WebDAV root of the place; nil for an address that is not a URL.
    var root: URL? { WebDAVAddress.root(kind: kind, address: address, user: user) }

    /// "Nextcloud › Scans", or the name alone for the root folder.
    var label: String {
        let path = WebDAVAddress.folderComponents(folder)
        return path.isEmpty ? name : "\(name) › \(path.joined(separator: " › "))"
    }
}

/// Where a document goes when it is saved.
enum Destination: Hashable, Sendable {
    case phone
    case place(UUID)
    case share

    /// The id kept for "the last place used" and in the recent list.
    var key: String {
        switch self {
        case .phone: "phone"
        case .share: "share"
        case .place(let id): id.uuidString
        }
    }

    init?(key: String) {
        switch key {
        case "phone": self = .phone
        case "share": self = .share
        default:
            guard let id = UUID(uuidString: key) else { return nil }
            self = .place(id)
        }
    }
}
