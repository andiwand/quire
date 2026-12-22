import XCTest

@testable import Quire

/// The languages of Settings › Text: the first choice and a choice already made.
@MainActor
final class LanguagesTests: XCTestCase {
    private let supported = ["en-US", "fr-FR", "it-IT", "de-DE", "es-ES", "pt-BR", "zh-Hans", "zh-Hant", "ja-JP", "uk-UA"]

    func testThePhonesLanguagesComeFirstThenEnglish() {
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["de-AT", "fr-CH"], supported: supported), ["de-DE", "fr-FR", "en-US"])
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["en-GB", "de-DE"], supported: supported), ["en-US", "de-DE"])
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["pt-PT"], supported: supported), ["pt-BR", "en-US"])
    }

    func testLanguagesNotReadAreLeftOut() {
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["is-IS", "sv-SE"], supported: supported), ["en-US"])
        XCTAssertEqual(Settings.defaultLanguages(preferred: [], supported: supported), ["en-US"])
    }

    func testChineseFollowsItsScript() {
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["zh-TW"], supported: supported), ["zh-Hant", "en-US"])
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["zh-Hans-CN"], supported: supported), ["zh-Hans", "en-US"])
    }

    func testEachLanguageOnce() {
        XCTAssertEqual(Settings.defaultLanguages(preferred: ["de-DE", "de-CH", "en-US"], supported: supported), ["de-DE", "en-US"])
    }

    func testAStoredChoiceStays() {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        addTeardownBlock { defaults.removePersistentDomain(forName: suite) }
        defaults.set(["de-DE"], forKey: "languages")
        XCTAssertEqual(Settings(defaults: defaults).languages, ["de-DE"])
    }

    func testTheFirstChoiceIsReadable() {
        let suite = "at.stefl.quire.tests.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        addTeardownBlock { defaults.removePersistentDomain(forName: suite) }
        let languages = Settings(defaults: defaults).languages
        XCTAssertFalse(languages.isEmpty)
        XCTAssertTrue(languages.allSatisfy(Settings.supportedLanguages.contains), "\(languages)")
        XCTAssertTrue(languages.contains("en-US"))
    }

    func testEveryReadLanguageIsOfferedWithAName() {
        XCTAssertGreaterThan(Settings.readableLanguages.count, 2)
        XCTAssertTrue(Settings.readableLanguages.contains { $0.code == "de-DE" })
        XCTAssertTrue(Settings.readableLanguages.allSatisfy { !$0.name.isEmpty })
    }
}
