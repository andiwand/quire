import XCTest

@testable import Quire

/// The WebDAV root and the http rule of spec/places.md.
final class WebDAVTests: XCTestCase {
    func testNextcloudAndOwnCloudRoots() {
        XCTAssertEqual(
            WebDAVAddress.root(kind: .nextcloud, address: "cloud.example.com", user: "maria")?.absoluteString,
            "https://cloud.example.com/remote.php/dav/files/maria/")
        XCTAssertEqual(
            WebDAVAddress.root(kind: .owncloud, address: "https://example.com/owncloud/", user: "max m")?.absoluteString,
            "https://example.com/owncloud/remote.php/dav/files/max%20m/")
        // A pasted WebDAV address of Nextcloud is cut back to the server.
        XCTAssertEqual(
            WebDAVAddress.root(kind: .nextcloud, address: "https://c.example.com/remote.php/webdav", user: "a@b.at")?.absoluteString,
            "https://c.example.com/remote.php/dav/files/a@b.at/")
    }

    func testPlainWebDAVIsTheAddress() {
        XCTAssertEqual(
            WebDAVAddress.root(kind: .webdav, address: "http://192.168.1.20:5005/webdav", user: "x")?.absoluteString,
            "http://192.168.1.20:5005/webdav/")
        XCTAssertNil(WebDAVAddress.root(kind: .webdav, address: "  ", user: "x"))
        XCTAssertNil(WebDAVAddress.root(kind: .webdav, address: "ftp://nas", user: "x"))
    }

    func testFolderAndFileURLs() {
        let root = URL(string: "https://cloud.example.com/remote.php/dav/files/maria/")!
        let folder = WebDAVAddress.folderComponents("/Documents//Scans 2026/")
        XCTAssertEqual(folder, ["Documents", "Scans 2026"])
        XCTAssertEqual(
            WebDAVAddress.url(root: root, folder: folder, file: "2026-12-21 Wien Energie Rechnung.pdf").absoluteString,
            "https://cloud.example.com/remote.php/dav/files/maria/Documents/Scans%202026/2026-12-21%20Wien%20Energie%20Rechnung.pdf")
        XCTAssertEqual(WebDAVAddress.url(root: root, folder: ["A?#"]).absoluteString, root.absoluteString + "A%3F%23/")
    }

    func testHTTPSIsAlwaysAllowed() {
        XCTAssertEqual(WebDAVAddress.security(of: "cloud.example.com"), .encrypted)
        XCTAssertEqual(WebDAVAddress.security(of: "https://8.8.8.8"), .encrypted)
    }

    func testHTTPOnlyInAPrivateNetworkAndAfterAsking() {
        for address in [
            "http://10.0.0.5", "http://172.16.0.1", "http://172.31.255.255/dav", "http://192.168.1.20:5005",
            "http://nas.local/webdav", "http://localhost:8080",
        ] {
            XCTAssertEqual(WebDAVAddress.security(of: address), .unencryptedPrivate, address)
        }
        for address in ["http://172.32.0.1", "http://192.169.0.1", "http://cloud.example.com", "http://11.0.0.1", "http://10.example.com"] {
            XCTAssertEqual(WebDAVAddress.security(of: address), .refused, address)
        }
        XCTAssertEqual(WebDAVAddress.security(of: ""), .invalid)
    }
}

/// The retry schedule of the upload queue.
final class RetryScheduleTests: XCTestCase {
    func testBackoff() {
        XCTAssertEqual(RetrySchedule.delay(afterFailures: 1), 30)
        XCTAssertEqual(RetrySchedule.delay(afterFailures: 2), 120)
        XCTAssertEqual(RetrySchedule.delay(afterFailures: 3), 600)
        XCTAssertEqual(RetrySchedule.delay(afterFailures: 4), 3600)
        XCTAssertEqual(RetrySchedule.delay(afterFailures: 40), 3600)
    }
}
