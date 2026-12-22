import SwiftUI

/// Home: the greeting, what waits, the recently saved documents, and the dock with Scan.
struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var preview: URL?
    @State private var note: String?
    /// When the user last asked to try the uploads again, to say that it was tried.
    @State private var tried: Date?

    var body: some View {
        @Bindable var model = model
        NavigationStack(path: $model.homePath) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 10) {
                        Image("Logo").resizable().frame(width: 28, height: 28).accessibilityHidden(true)
                        Text("Open Scanner").font(.subheadline.weight(.bold)).foregroundStyle(Color.ink)
                    }
                    .padding(.top, 8)
                    Text(model.greeting)
                        .font(.largeTitleSoft)
                        .foregroundStyle(Color.ink)
                        .padding(.top, 18)
                    banner.padding(.top, 16)
                    recent.padding(.top, 22)
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 20)
                .centredColumn()
            }
            .scrollIndicators(.hidden)
            // The dock stays at the bottom; the list scrolls above it, never under it.
            .safeAreaInset(edge: .bottom, spacing: 0) { dock }
            .background(Color.ground)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: HomeRoute.self) { route in
                switch route {
                case .settings: SettingsView()
                case .place(let id): PlaceView(id: id)
                case .languages: LanguagesView()
                }
            }
        }
        .quickLookPreview($preview)
        .alert(note ?? "", isPresented: Binding(get: { note != nil }, set: { if !$0 { note = nil } })) {
            Button("OK", role: .cancel) {}
        }
        #if DEBUG
            .screenshotReady(for: .home)
        #endif
    }

    // MARK: - What waits

    @ViewBuilder private var banner: some View {
        let items = model.queue.items
        if let refused = items.first(where: \.authFailed), let place = model.places.place(refused.placeID) {
            Button {
                model.showPlace(place.id)
            } label: {
                AmberBanner(
                    title: String(localized: "\(place.name) did not accept the password."),
                    detail: String(localized: "Tap to change the password."),
                    symbol: "key")
            }
            .buttonStyle(.plain)
        } else if let stopped = items.first(where: { $0.problem != nil }), let problem = stopped.problem,
            let place = model.places.place(stopped.placeID)
        {
            Button {
                fix(problem, placeID: place.id)
            } label: {
                AmberBanner(
                    title: problemText(problem, place: place.name),
                    detail: problem == .folder
                        ? String(localized: "Tap to check the place.") : String(localized: "Tap to try again."),
                    symbol: "exclamationmark.icloud")
            }
            .buttonStyle(.plain)
        } else if !items.isEmpty {
            Button {
                retry()
            } label: {
                AmberBanner(title: waitingTitle(items), detail: waitingDetail, trying: model.queue.trying)
            }
            .buttonStyle(.plain)
            .disabled(model.queue.trying)
            .accessibilityHint(Text("Tries again now"))
        }
    }

    /// Why the server kept refusing a scan, in plain words.
    private func problemText(_ problem: UploadProblem, place: String) -> String {
        switch problem {
        case .folder: String(localized: "The folder on \(place) is gone and could not be made again.")
        case .full: String(localized: "\(place) has no room for the scan.")
        case .refused: String(localized: "\(place) did not take the scan.")
        }
    }

    /// A folder that could not be made is fixed in the place; a full or refusing server is tried again.
    private func fix(_ problem: UploadProblem, placeID: UUID) {
        if problem == .folder {
            model.showPlace(placeID)
        } else {
            retry()
        }
    }

    private var waitingDetail: String {
        if model.queue.trying { return String(localized: "Trying again…") }
        if tried != nil { return String(localized: "Tried again just now. It uploads by itself when you're online.") }
        return String(localized: "Uploads by itself when you're online.")
    }

    /// Tries the uploads now, then says how it went.
    private func retry() {
        guard !model.queue.trying else { return }
        Task {
            await model.queue.retryNow()
            let now = model.now()
            tried = now
            let left = model.queue.items.count
            let message =
                left == 0
                ? String(localized: "Everything is uploaded.")
                : left == 1 ? String(localized: "1 scan still waits.") : String(localized: "\(left) scans still wait.")
            AccessibilityNotification.Announcement(message).post()
            // "Just now" is not true for long: Home stays while the app runs.
            try? await Task.sleep(for: .seconds(60))
            if tried == now { tried = nil }
        }
    }

    private func waitingTitle(_ items: [QueuedUpload]) -> String {
        let places = Set(items.map(\.placeID))
        if places.count == 1, let place = model.places.place(items[0].placeID) {
            return items.count == 1
                ? String(localized: "1 scan waits for \(place.name)")
                : String(localized: "\(items.count) scans wait for \(place.name)")
        }
        return String(localized: "\(items.count) scans wait")
    }

    // MARK: - Recently saved

    @ViewBuilder private var recent: some View {
        if model.recents.entries.isEmpty {
            VStack(spacing: 10) {
                Image(systemName: "doc.viewfinder").font(.system(size: 34, weight: .light)).foregroundStyle(Color.teal)
                Text("Nothing scanned yet.").font(.headline).foregroundStyle(Color.ink)
                Text("Tap Scan to make your first PDF, or Import photos and PDFs you already have.")
                    .font(.footnote)
                    .foregroundStyle(Color.secondaryInk)
                    .multilineTextAlignment(.center)
            }
            .padding(28)
            .frame(maxWidth: .infinity)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        } else {
            // One view, so that the padding above goes above the title alone.
            VStack(alignment: .leading, spacing: 8) {
                Text("Recently saved")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(Color.secondaryInk)
                    .padding(.leading, 6)
                    .accessibilityAddTraits(.isHeader)
                Card {
                    ForEach(Array(model.recents.entries.enumerated()), id: \.element.id) { index, entry in
                        if index > 0 { RowDivider(inset: 62) }
                        Button { open(entry) } label: { row(entry) }.buttonStyle(.plain)
                    }
                }
            }
        }
    }

    /// "21 Dec", or "21 Dec 2025" in another year, in the phone's language.
    private func dateText(_ date: Date) -> String {
        var style = Date.FormatStyle(date: .abbreviated, time: .omitted)
        style.timeZone = model.calendar.timeZone
        if model.calendar.isDate(date, equalTo: model.now(), toGranularity: .year) {
            style = Date.FormatStyle(timeZone: model.calendar.timeZone).day().month(.abbreviated)
        }
        return date.formatted(style)
    }

    private func row(_ entry: Recent) -> some View {
        HStack(spacing: 14) {
            PaperIcon()
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink).lineLimit(2)
                Text(verbatim: "\(pagesText(entry.pages)) · \(entry.placeName) · \(dateText(entry.date))")
                    .font(.caption)
                    .foregroundStyle(Color.secondaryInk)
                if entry.state == .failed, let problem = model.queue.problem(entry.id) {
                    Text(problemText(problem, place: entry.placeName))
                        .font(.caption)
                        .foregroundStyle(Color.danger)
                }
            }
            Spacer(minLength: 0)
            switch entry.state {
            case _ where model.queue.sending.contains(entry.id):
                ProgressView().controlSize(.small).accessibilityLabel(Text("Uploading"))
            case .done:
                Image(systemName: "checkmark").font(.footnote.weight(.semibold)).foregroundStyle(Color.teal)
                    .accessibilityLabel(Text("Saved"))
            case .waiting:
                Image(systemName: "icloud.and.arrow.up").font(.footnote.weight(.semibold)).foregroundStyle(Color.amberInk)
                    .accessibilityLabel(Text("Waiting"))
            case .failed:
                Image(systemName: "exclamationmark.circle").font(.footnote.weight(.semibold)).foregroundStyle(Color.danger)
                    .accessibilityLabel(Text("Not uploaded"))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .contentShape(Rectangle())
    }

    /// The phone's file opens; a place's file is somewhere else, so the app says where.
    private func open(_ entry: Recent) {
        switch entry.state {
        case .waiting:
            retry()
        case .failed:
            if case .place(let id)? = Destination(key: entry.destination) {
                if let problem = model.queue.problem(entry.id) { fix(problem, placeID: id) } else { model.showPlace(id) }
            } else {
                model.showSettings()
            }
        case .done:
            if let fileName = entry.fileName {
                let url = PhoneFolder.url.appending(path: fileName)
                if FileManager.default.fileExists(atPath: url.path) {
                    preview = url
                } else {
                    note = String(localized: "This file is no longer on this phone.")
                }
            } else {
                let place = Destination(key: entry.destination).flatMap { destination -> Place? in
                    if case .place(let id) = destination { return model.places.place(id) }
                    return nil
                }
                note = String(localized: "Saved to \(place?.label ?? entry.placeName).")
            }
        }
    }

    // MARK: - The dock

    private var dock: some View {
        HStack(alignment: .top, spacing: 0) {
            Menu {
                Button("Photos", systemImage: "photo.on.rectangle") { model.importPhotos() }
                Button("Files", systemImage: "folder") { model.importFiles() }
            } label: {
                dockLabel("Import", symbol: "photo.on.rectangle")
            }
            .menuStyle(.button)
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity)
            .accessibilityIdentifier("import")
            .accessibilityHint(Text("Photos, or PDFs and pictures from Files."))
            .accessibilityShowsLargeContentViewer { Label("Import", systemImage: "photo.on.rectangle") }
            .padding(.top, 10)
            Button { model.scan() } label: {
                VStack(spacing: 8) {
                    Image(systemName: "viewfinder")
                        .font(.system(size: 30, weight: .medium))
                        .foregroundStyle(Color.onTeal)
                        .frame(width: 80, height: 80)
                        // The shadow is the circle's, not the symbol's.
                        .background {
                            Circle().fill(Color.teal).shadow(color: Color.teal.opacity(0.35), radius: 14, y: 6)
                        }
                    Text("Scan").font(.footnote.weight(.semibold)).foregroundStyle(Color.ink).lineLimit(1)
                }
            }
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity)
            .accessibilityIdentifier("scan")
            .accessibilityShowsLargeContentViewer { Label("Scan", systemImage: "viewfinder") }
            dockButton("Settings", symbol: "slider.horizontal.3") { model.showSettings() }
                .padding(.top, 10)
        }
        .padding(.horizontal, 24)
        .padding(.top, 24)
        .padding(.bottom, 6)
        .frame(maxWidth: 480)
        .frame(maxWidth: .infinity)
        // The dock keeps its size at the largest text sizes; a long press shows each word large.
        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        .background(
            LinearGradient(colors: [Color.ground.opacity(0), Color.ground, Color.ground], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea())
    }

    private func dockButton(_ title: LocalizedStringKey, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) { dockLabel(title, symbol: symbol) }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .accessibilityShowsLargeContentViewer { Label(title, systemImage: symbol) }
    }

    private func dockLabel(_ title: LocalizedStringKey, symbol: String) -> some View {
        VStack(spacing: 6) {
            Image(systemName: symbol)
                .font(.system(size: 18, weight: .medium))
                .foregroundStyle(Color.ink)
                .frame(width: 50, height: 50)
                .background(Color.card, in: Circle())
            Text(title).font(.caption.weight(.semibold)).foregroundStyle(Color.ink).lineLimit(1)
                .minimumScaleFactor(0.8)
        }
    }
}
