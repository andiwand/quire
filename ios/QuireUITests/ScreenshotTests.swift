import XCTest

/// Takes the store screenshots. Each scene is a new launch of the app in its demo mode
/// (`-QuireScreenshot <scene>`, see Quire/Demo/ScreenshotMode.swift and spec/screenshots.md).
final class ScreenshotTests: XCTestCase {
    private static let scenes = ["01-home", "02-corners", "03-pages", "04-save", "05-import"]

    override func setUpWithError() throws {
        continueAfterFailure = false
        // The default limit of 10 minutes is short for five launches on a slow runner.
        executionTimeAllowance = 1200
    }

    @MainActor
    func testTakesTheStoreScreenshots() throws {
        // The scenes are for a device in portrait, also on an iPad that starts in landscape.
        XCUIDevice.shared.orientation = .portrait
        let app = XCUIApplication()
        Snapshots.prepare(app)
        // The scenes are in the time zone of Vienna, also on a runner in UTC.
        app.launchEnvironment["TZ"] = "Europe/Vienna"
        let arguments = app.launchArguments
        for scene in Self.scenes {
            app.launchArguments = arguments + ["-QuireScreenshot", scene]
            app.launch()
            XCTAssertTrue(
                app.descendants(matching: .any)["quire-screenshot-ready"].waitForExistence(timeout: 60),
                "\(scene) did not get ready")
            Snapshots.take(scene)
            app.terminate()
        }
    }
}
