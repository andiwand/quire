import AppIntents
import Observation
import UIKit

/// The ways into the app from outside it (spec/fast.md): the quick actions of the icon, and
/// Shortcuts, Siri, Spotlight and the Action button. Each starts as Scan or Import on Home.
enum WayIn: String, Sendable {
    case scan = "at.stefl.quire.scan"
    case importPhotos = "at.stefl.quire.import"
}

/// The way in that has come and is not handled yet. The quick actions and the intents arrive
/// outside SwiftUI; RootView takes it from here.
@MainActor @Observable
final class WaysIn {
    static let shared = WaysIn()

    var pending: WayIn?

    /// A quick action of the icon (UIApplicationShortcutItems in project.yml).
    @discardableResult func handle(_ item: UIApplicationShortcutItem) -> Bool {
        guard let way = WayIn(rawValue: item.type) else { return false }
        pending = way
        return true
    }
}

/// Gives the quick actions to WaysIn: the one that started the app, and those that come while it runs.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(
        _ application: UIApplication, configurationForConnecting session: UISceneSession,
        options: UIScene.ConnectionOptions
    ) -> UISceneConfiguration {
        if let item = options.shortcutItem { WaysIn.shared.handle(item) }
        let configuration = UISceneConfiguration(name: nil, sessionRole: session.role)
        configuration.delegateClass = SceneDelegate.self
        return configuration
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(
        _ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
        completionHandler: @escaping (Bool) -> Void
    ) {
        completionHandler(WaysIn.shared.handle(shortcutItem))
    }
}

/// "Scan a document": opens the app into the camera, as Scan on Home.
struct ScanIntent: AppIntent {
    static let title: LocalizedStringResource = "Scan a document"
    static let description = IntentDescription("Opens Open Scanner with the camera ready.")
    /// Before iOS 26; supportedModes from iOS 26.
    static let openAppWhenRun = true
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .foreground }

    @MainActor
    func perform() async throws -> some IntentResult {
        WaysIn.shared.pending = .scan
        return .result()
    }
}

/// The intent in Shortcuts, Siri, Spotlight and for the Action button, without setting up.
struct QuireShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ScanIntent(),
            phrases: ["Scan a document with \(.applicationName)", "Scan with \(.applicationName)"],
            shortTitle: "Scan",
            systemImageName: "viewfinder")
    }
}
