import XCTest

/// The simulator has no document camera: Scan says so and offers Import.
final class CameraMissingTests: XCTestCase {
    @MainActor
    func testScanOffersImportWithoutACamera() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-QuireScreenshot", "01-home"]
        app.launch()
        app.buttons["scan"].tap()
        let alert = app.alerts.firstMatch
        XCTAssertTrue(alert.waitForExistence(timeout: 10))
        XCTAssertTrue(alert.staticTexts["The camera is not available here."].exists)
        XCTAssertTrue(alert.buttons["Import photos"].exists)
        alert.buttons["OK"].tap()
    }
}
