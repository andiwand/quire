import XCTest

@testable import Quire

final class DocumentNameTests: XCTestCase {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Vienna")!
        return calendar
    }()

    private func date(_ year: Int, _ month: Int, _ day: Int) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: 10))!
    }

    func testWithoutTitle() {
        XCTAssertEqual(DocumentName.make(date: date(2026, 12, 21), calendar: calendar), "2026-12-21 Scan")
    }

    func testTitleWhitespaceIsTidied() {
        XCTAssertEqual(
            DocumentName.make(date: date(2027, 1, 5), title: "  Wien Energie\nRechnung ", calendar: calendar),
            "2027-01-05 Wien Energie Rechnung")
    }
}
