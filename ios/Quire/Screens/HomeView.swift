import SwiftUI

/// Home: the greeting, what waits, the recently saved documents, and the dock with Scan.
struct HomeView: View {
    @Environment(AppModel.self) private var model
    @State private var preview: URL?
    @State private var note: String?

    var body: some View {
        @Bindable var model = model
        NavigationStack(path: $model.homePath) {
            ZStack(alignment: .bottom) {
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
                    .padding(.bottom, 150)
                    .centredColumn()
                }
                .scrollIndicators(.hidden)
                dock
            }
            .background(Color.ground)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: HomeRoute.self) { _ in SettingsView() }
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
                model.showSettings()
            } label: {
                AmberBanner(
                    title: String(localized: "\(place.name) did not accept the password."),
                    detail: String(localized: "Tap to look at the place in Settings."),
                    symbol: "key")
            }
            .buttonStyle(.plain)
        } else if !items.isEmpty {
            Button {
                Task { await model.queue.retryNow() }
            } label: {
                AmberBanner(title: waitingTitle(items), detail: String(localized: "Uploads by itself when you're online."))
            }
            .buttonStyle(.plain)
            .accessibilityHint(Text("Tries again now"))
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
                Text("Tap Scan to make your first PDF, or Import photos you already took.")
                    .font(.footnote)
                    .foregroundStyle(Color.secondaryInk)
                    .multilineTextAlignment(.center)
            }
            .padding(28)
            .frame(maxWidth: .infinity)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        } else {
            Text("Recently saved")
                .font(.footnote.weight(.medium))
                .foregroundStyle(Color.secondaryInk)
                .padding(.leading, 6)
                .padding(.bottom, 8)
            Card {
                ForEach(Array(model.recents.entries.enumerated()), id: \.element.id) { index, entry in
                    if index > 0 { RowDivider(inset: 62) }
                    Button { open(entry) } label: { row(entry) }.buttonStyle(.plain)
                }
            }
        }
    }

    private func row(_ entry: Recent) -> some View {
        HStack(spacing: 14) {
            PaperIcon()
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink).lineLimit(1)
                Text(verbatim: "\(pagesText(entry.pages)) · \(entry.placeName)").font(.caption).foregroundStyle(Color.secondaryInk)
            }
            Spacer(minLength: 0)
            switch entry.state {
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
            Task { await model.queue.retryNow() }
        case .failed:
            model.showSettings()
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
            dockButton("Import", symbol: "photo.on.rectangle") { model.importPhotos() }
                .padding(.top, 10)
            Button { model.scan() } label: {
                VStack(spacing: 8) {
                    Image(systemName: "viewfinder")
                        .font(.system(size: 30, weight: .medium))
                        .foregroundStyle(Color.onTeal)
                        .frame(width: 80, height: 80)
                        .background(Color.teal, in: Circle())
                        .shadow(color: Color.teal.opacity(0.35), radius: 14, y: 6)
                    Text("Scan").font(.footnote.weight(.semibold)).foregroundStyle(Color.ink)
                }
            }
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity)
            .accessibilityIdentifier("scan")
            dockButton("Settings", symbol: "slider.horizontal.3") { model.showSettings() }
                .padding(.top, 10)
        }
        .padding(.horizontal, 24)
        .padding(.top, 24)
        .padding(.bottom, 6)
        .frame(maxWidth: 480)
        .frame(maxWidth: .infinity)
        .background(
            LinearGradient(colors: [Color.ground.opacity(0), Color.ground, Color.ground], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea())
    }

    private func dockButton(_ title: LocalizedStringKey, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(Color.ink)
                    .frame(width: 50, height: 50)
                    .background(Color.card, in: Circle())
                Text(title).font(.caption.weight(.semibold)).foregroundStyle(Color.ink)
            }
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
    }
}
