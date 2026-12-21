import XCTest

@testable import Quire

/// The cases of spec/names.md; the Android app has the same ones.
final class NamesTests: XCTestCase {
    private let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Vienna")!
        return calendar
    }()

    private func date(_ year: Int, _ month: Int, _ day: Int, hour: Int = 10) -> Date {
        calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour))!
    }

    private func line(_ text: String, top: Double, height: Double, x: Double = 0.08) -> TextLine {
        TextLine(text: text, box: CGRect(x: x, y: top, width: 0.5, height: height))
    }

    func testWithoutTextTheNameIsScan() {
        XCTAssertEqual(DocumentName.suggest(date: date(2026, 12, 21), lines: nil, calendar: calendar), "2026-12-21 Scan")
        XCTAssertEqual(DocumentName.suggest(date: date(2026, 12, 21), lines: [], calendar: calendar), "2026-12-21 Scan")
    }

    func testTheDayIsInThePhonesTimeZone() {
        // 23:30 in Vienna is already the next day in UTC+2, but still the 21st here.
        XCTAssertEqual(DocumentName.day(of: date(2026, 12, 21, hour: 23), calendar: calendar), "2026-12-21")
    }

    func testWienEnergieExample() {
        let lines = [
            line("Wien Energie", top: 0.06, height: 0.05),
            line("Wien Energie GmbH", top: 0.06, height: 0.015, x: 0.7),
            line("Rechnung", top: 0.13, height: 0.04),
            line("Maria Muster", top: 0.21, height: 0.02),
            line("Rechnungsnummer 4711-2026-118 · 21.12.2026", top: 0.3, height: 0.015),
            line("Gesamtbetrag", top: 0.58, height: 0.02),
        ]
        XCTAssertEqual(
            DocumentName.suggest(date: date(2026, 12, 21), lines: lines, calendar: calendar),
            "2026-12-21 Wien Energie Rechnung")
    }

    func testOnlyTheUpperSixtyPercentCount() {
        let lines = [line("Kleingedrucktes", top: 0.1, height: 0.01), line("Riesige Fusszeile", top: 0.7, height: 0.1)]
        XCTAssertEqual(DocumentName.words(from: lines), ["Kleingedrucktes"])
    }

    func testLinesWithFewerThanThreeLettersAreDropped() {
        let lines = [line("AB 12", top: 0.05, height: 0.08), line("Mahnung", top: 0.2, height: 0.03)]
        XCTAssertEqual(DocumentName.words(from: lines), ["Mahnung"])
    }

    func testSmallPrintIsNotAdded() {
        let lines = [
            line("Stadtwerke Beispiel", top: 0.06, height: 0.04),
            line("Kundenservice Postfach 7", top: 0.11, height: 0.012),
        ]
        XCTAssertEqual(DocumentName.words(from: lines), ["Stadtwerke", "Beispiel"])
    }

    func testNoiseIsDropped() {
        for noise in [
            "Kundennummer 12345678",  // more digits than letters
            "office@example.com",
            "www.wienenergie.at",
            "Tel. +43 1 234 5678",
            "AT61 1904 3002 3457 3201",
            "21. Dezember 2026",
            "Wien, am 21.12.2026",
        ] {
            XCTAssertTrue(DocumentName.isNoise(noise), noise)
        }
        for text in ["Wien Energie", "Rechnung 2026", "Bescheid", "Mietvertrag"] {
            XCTAssertFalse(DocumentName.isNoise(text), text)
        }
    }

    func testTheUpperQuarterGetsABonus() {
        // 0.03 × 1.2 = 0.036 beats 0.034 lower down.
        let lines = [line("Oben", top: 0.1, height: 0.03), line("Weiter unten", top: 0.4, height: 0.034)]
        XCTAssertEqual(DocumentName.words(from: lines).first, "Oben")
    }

    func testALongBestLineStandsAlone() {
        let lines = [line("Bescheid über die Steuer", top: 0.1, height: 0.05), line("Einkommen", top: 0.16, height: 0.04)]
        XCTAssertEqual(DocumentName.words(from: lines), ["Bescheid", "über", "die", "Steuer"])
    }

    func testANextLineFarAwayIsNotAdded() {
        let lines = [line("Mahnung", top: 0.05, height: 0.04), line("Zahlungserinnerung", top: 0.4, height: 0.03)]
        XCTAssertEqual(DocumentName.words(from: lines), ["Mahnung"])
    }

    func testWordsAreCleaned() {
        XCTAssertEqual(DocumentName.cleanWords("RECHNUNG Nr. 2026, A1-Strom & Co."), ["Rechnung", "Nr", "2026", "A1-Strom", "Co"])
        XCTAssertEqual(DocumentName.cleanWords("a 5 x ÖBB"), ["5", "ÖBB"])
    }

    func testAtMostFiveWords() {
        let lines = [line("Eins Zwei Drei Vier Fünf Sechs Sieben", top: 0.1, height: 0.05)]
        XCTAssertEqual(DocumentName.words(from: lines).count, 5)
    }

    func testAnEditedNameIsMadeSafe() {
        XCTAssertEqual(DocumentName.clean("  2026/12:21  Brief*?\"<>|\\x\n.pdf "), "2026 12 21 Brief x")
        XCTAssertEqual(DocumentName.clean(String(repeating: "a", count: 200)).count, 120)
    }

    func testTakenNamesGetANumber() {
        XCTAssertEqual(DocumentName.numbered("2026-12-21 Scan", 1), "2026-12-21 Scan.pdf")
        XCTAssertEqual(DocumentName.numbered("2026-12-21 Scan", 2), "2026-12-21 Scan 2.pdf")
    }
}
