#if DEBUG
    import SwiftUI

    /// The scenes of the store screenshots (spec/screenshots.md).
    enum ScreenshotScene: String {
        case home = "01-home"
        case corners = "02-corners"
        case pages = "03-pages"
        case save = "04-save"
        case importing = "05-import"
        // Not in the store: more screens to look at during the development.
        case welcome, settings, addPlace = "add-place", onePage = "one-page", saved, waiting, refused, grey, bw
        /// Pages with the look Auto and what it chose; Save without asking; the same page twice
        /// (marked); two pages on one on One page.
        case auto, quick, marks, combined
        /// The pages without their text, so it is read as after a scan.
        case read
    }

    /// The demo mode: the launch argument `-QuireScreenshot <scene>`, only in debug builds. It
    /// uses no camera, no network and none of the stored data; the pages are drawn in code.
    enum ScreenshotMode {
        static var scene: ScreenshotScene? {
            UserDefaults.standard.string(forKey: "QuireScreenshot").flatMap(ScreenshotScene.init(rawValue:))
        }

        /// 2026-12-21 18:30 in UTC.
        static let calendar: Calendar = {
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = TimeZone(identifier: "UTC")!
            return calendar
        }()
        static let now = calendar.date(from: DateComponents(year: 2026, month: 12, day: 21, hour: 18, minute: 30))!

        @MainActor
        static func model(for scene: ScreenshotScene) -> AppModel {
            let suite = "at.stefl.quire.screenshots"
            let defaults = UserDefaults(suiteName: suite)!
            defaults.removePersistentDomain(forName: suite)

            let nextcloud = Place(kind: .nextcloud, name: "Nextcloud", address: "cloud.example.com", user: "alex", folder: "Scans")
            let nas = Place(kind: .webdav, name: "NAS", address: "nas.local/webdav", user: "alex", folder: "Documents")
            let places = PlaceStore(defaults: defaults, places: [nextcloud, nas])
            func day(_ d: Int) -> Date { calendar.date(from: DateComponents(year: 2026, month: 12, day: d, hour: 9))! }
            let waiting = Recent(
                name: "2026-12-21 Brightline Energy Invoice", pages: 3, destination: nextcloud.id.uuidString,
                placeName: nextcloud.name, state: .waiting, date: day(21))
            let recents = RecentStore(
                defaults: defaults,
                entries: [
                    waiting,
                    Recent(
                        name: "2026-12-19 Copperleaf Policy Renewal", pages: 2, destination: nas.id.uuidString, placeName: nas.name,
                        state: .done, date: day(19)),
                    Recent(
                        name: "2026-12-12 Lease Agreement", pages: 8, destination: Destination.phone.key,
                        placeName: String(localized: "This phone"), state: .done, date: day(12), fileName: "2026-12-12 Lease Agreement.pdf"),
                ])
            let queue = UploadQueue(
                directory: URL.temporaryDirectory.appending(path: "ScreenshotQueue", directoryHint: .isDirectory),
                places: places, recents: recents, uploads: false,
                items: [QueuedUpload(id: waiting.id, name: waiting.name, placeID: nextcloud.id, nextTry: now)])
            let settings = Settings(defaults: defaults)
            settings.welcomeSeen = true
            settings.look = .colour
            settings.languages = ["en-US"]
            settings.lastDestination = nextcloud.id.uuidString
            let model = AppModel(
                settings: settings, places: places, recents: recents, queue: queue, now: { now }, calendar: calendar)

            switch scene {
            case .home:
                break
            case .welcome:
                settings.welcomeSeen = false
            case .settings, .addPlace:
                model.showSettings()
            case .pages, .save, .onePage, .saved, .waiting, .refused, .grey, .bw, .read, .auto, .quick, .marks, .combined:
                if scene == .auto || scene == .marks || scene == .combined { settings.look = .auto }
                if scene == .quick { settings.saveWithoutAsking = true }
                let flow = Flow(draft: model.newDraft())
                let kinds: [DemoPages.Kind] = scene == .marks ? [.invoice, .invoice, .letter] : [.invoice, .letter, .contract]
                for kind in kinds { add(kind, to: flow.draft, withText: scene != .read) }
                model.flow = flow
                let file = SaveOutcome.File(name: "2026-12-21 Brightline Energy Invoice", pages: 3, bytes: 1_240_000)
                switch scene {
                case .save: later { flow.naming = true }
                case .onePage: flow.path = [flow.draft.pages[1].id]
                case .saved: flow.saved = .saved(file, to: nextcloud.label)
                case .waiting: flow.saved = .waiting(file, for: nextcloud.name)
                case .refused: flow.saved = .refused(file, place: nextcloud.name, id: nextcloud.id)
                case .grey: flow.draft.look = .grey
                case .bw: flow.draft.look = .bw
                case .auto, .marks: flow.draft.checkPages()
                case .combined:
                    flow.draft.putNextUnder(flow.draft.pages[0].id)
                    flow.path = [flow.draft.pages[0].id]
                default: break
                }
            case .corners:
                let flow = Flow(draft: model.newDraft())
                let (page, _) = DemoPages.page(.invoice)
                let photo = DemoPages.photo(of: page, corners: invoiceCorners)
                if let url = try? flow.draft.store(photo.jpegData(compressionQuality: 0.9)!) {
                    flow.draft.pages = [DraftPage(source: url, quad: invoiceCorners, detected: invoiceCorners)]
                    model.flow = flow
                    later { flow.corners = .page(flow.draft.pages[0].id) }
                }
            case .importing:
                let draft = model.newDraft()
                let photos: [(UIImage, Quad?)] = [
                    (DemoPages.photo(of: DemoPages.page(.invoice).image, corners: invoiceCorners), invoiceCorners),
                    (DemoPages.photo(of: DemoPages.page(.letter).image, corners: letterCorners), letterCorners),
                    (DemoPages.photo(of: DemoPages.page(.contract).image, corners: contractCorners), contractCorners),
                    (DemoPages.landscape(), nil),
                ]
                let found = photos.compactMap { image, quad -> ImportBatch.Photo? in
                    guard let url = try? draft.store(image.jpegData(compressionQuality: 0.9)!) else { return nil }
                    return ImportBatch.Photo(page: DraftPage(source: url, quad: quad, detected: quad, keptWhole: quad == nil))
                }
                model.flow = Flow(draft: draft, importing: ImportBatch(photos: found))
            }
            return model
        }

        static let invoiceCorners = Quad(
            topLeft: CGPoint(x: 0.17, y: 0.15), topRight: CGPoint(x: 0.85, y: 0.2),
            bottomRight: CGPoint(x: 0.81, y: 0.87), bottomLeft: CGPoint(x: 0.11, y: 0.82))
        static let letterCorners = Quad(
            topLeft: CGPoint(x: 0.2, y: 0.12), topRight: CGPoint(x: 0.88, y: 0.14),
            bottomRight: CGPoint(x: 0.86, y: 0.86), bottomLeft: CGPoint(x: 0.14, y: 0.84))
        static let contractCorners = Quad(
            topLeft: CGPoint(x: 0.12, y: 0.17), topRight: CGPoint(x: 0.8, y: 0.12),
            bottomRight: CGPoint(x: 0.87, y: 0.82), bottomLeft: CGPoint(x: 0.16, y: 0.88))

        /// A drawn page with the text where it was drawn.
        @MainActor
        private static func add(_ kind: DemoPages.Kind, to draft: Draft, withText: Bool) {
            let (image, lines) = DemoPages.page(kind)
            guard let url = try? draft.store(image.jpegData(compressionQuality: 0.9)!) else { return }
            let page = DraftPage(source: url)
            if withText { draft.setLines(lines, for: page.geometry) }
            draft.pages.append(page)
            if !withText { draft.readText() }
        }

        /// A sheet or a cover opens after the screen under it is in place.
        @MainActor
        private static func later(_ action: @escaping @MainActor () -> Void) {
            Task { @MainActor in
                try? await Task.sleep(for: .seconds(1))
                action()
            }
        }
    }

    /// Shows the accessibility identifier `quire-screenshot-ready` when the scene is in place.
    private struct ScreenshotReady: ViewModifier {
        var scene: ScreenshotScene
        @State private var ready = false

        func body(content: Content) -> some View {
            content
                .overlay(alignment: .topLeading) {
                    if ready {
                        Color.clear
                            .frame(width: 1, height: 1)
                            .accessibilityElement()
                            .accessibilityLabel(Text(verbatim: "ready"))
                            .accessibilityIdentifier("quire-screenshot-ready")
                    }
                }
                .task {
                    guard ScreenshotMode.scene == scene else { return }
                    // The pages are drawn off the main thread, and sheets slide in.
                    try? await Task.sleep(for: .seconds(2.5))
                    ready = true
                }
        }
    }

    extension View {
        func screenshotReady(for scene: ScreenshotScene) -> some View { modifier(ScreenshotReady(scene: scene)) }
    }
#endif
