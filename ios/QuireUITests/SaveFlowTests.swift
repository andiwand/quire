import XCTest

/// The way from Pages to Saved on the phone, with the text read by Vision from drawn pages (the
/// debug scene `read`). Not part of the store screenshots.
final class SaveFlowTests: XCTestCase {
    @MainActor
    func testReadsNamesAndSavesOnThePhone() throws {
        let app = XCUIApplication()
        app.launchEnvironment["TZ"] = "UTC"
        app.launchArguments = ["-QuireScreenshot", "read"]
        app.launch()
        XCTAssertTrue(app.staticTexts["Text read"].waitForExistence(timeout: 60))
        app.buttons["Save"].tap()
        let name = app.textViews["name"].exists ? app.textViews["name"] : app.textFields["name"]
        XCTAssertTrue(name.waitForExistence(timeout: 10))
        XCTAssertEqual(name.value as? String, "2026-12-21 Brightline Energy Invoice")
        // Return ends the editing; it does not put a new line into the name.
        name.tap()
        name.typeText("\n")
        XCTAssertEqual(name.value as? String, "2026-12-21 Brightline Energy Invoice")
        app.buttons["place-phone"].tap()
        app.buttons["Save · 3 pages"].tap()
        XCTAssertTrue(app.staticTexts["Saved"].waitForExistence(timeout: 60))
        XCTAssertTrue(app.staticTexts["to This phone › Open Scanner"].exists)
    }
}
