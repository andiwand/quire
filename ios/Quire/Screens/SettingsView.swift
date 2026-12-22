import SwiftUI

/// Settings: the places first, since they are the only thing that needs setting up; everything
/// else has a good default.
struct SettingsView: View {
    @Environment(AppModel.self) private var model
    @State private var adding = false

    static let website = URL(string: "https://andiwand.github.io/quire/")!

    var body: some View {
        @Bindable var settings = model.settings
        List {
            Section("Places to save") {
                ForEach(model.places.places) { place in
                    NavigationLink(value: HomeRoute.place(place.id)) {
                        HStack(spacing: 14) {
                            IconWell(symbol: place.kind == .webdav ? "externaldrive" : "cloud")
                            VStack(alignment: .leading, spacing: 2) {
                                Text(place.name).font(.subheadline.weight(.semibold))
                                Text(placeDetail(place)).font(.caption).foregroundStyle(Color.secondaryInk)
                            }
                        }
                    }
                }
                Button {
                    adding = true
                } label: {
                    HStack(spacing: 14) {
                        IconWell(symbol: "plus")
                        Text("Add a place").font(.subheadline.weight(.semibold)).foregroundStyle(Color.teal)
                    }
                }
                .accessibilityIdentifier("add-place")
            }
            .listRowBackground(Color.card)

            Section {
                Toggle("Save without asking", isOn: $settings.saveWithoutAsking)
                    .accessibilityIdentifier("save-without-asking")
            } header: {
                Text("Saving")
            } footer: {
                Text("Save on Pages saves at once to the place used last, with the suggested name. Change… still asks.")
            }
            .listRowBackground(Color.card)

            Section {
                Picker("Look for new scans", selection: $settings.look) {
                    ForEach(Look.allCases) { look in Text(look.title).tag(look) }
                }
                Picker("File size", selection: $settings.fileSize) {
                    ForEach(FileSize.allCases) { size in Text(size.title).tag(size) }
                }
            } header: {
                Text("Scanning")
            } footer: {
                Text("The camera takes the photo by itself when the page is still. Its Auto button turns that off.")
            }
            .listRowBackground(Color.card)

            Section {
                // About 30 languages: on a screen of their own, so the rest of Settings stays in reach.
                NavigationLink(value: HomeRoute.languages) {
                    LabeledContent("Languages", value: languageNames)
                }
                .accessibilityIdentifier("languages")
            } header: {
                Text("Text")
            } footer: {
                Text("The languages to read. The text is read on this phone.")
            }
            .listRowBackground(Color.card)

            Section {
                Toggle("Name from the text", isOn: $settings.nameFromText)
            } header: {
                Text("Names")
            } footer: {
                Text("Like “2026-12-21 Brightline Energy Invoice”. Without it, the name is the date and “Scan”.")
            }
            .listRowBackground(Color.card)

            Section("About") {
                LabeledContent("Version", value: AppModel.version)
                Link("Help", destination: Self.website.appending(path: "help/"))
                Link("Privacy", destination: Self.website.appending(path: "privacy/"))
                Link("Source code", destination: URL(string: "https://github.com/andiwand/quire")!)
                Link("MIT licence", destination: URL(string: "https://github.com/andiwand/quire/blob/main/LICENSE")!)
            }
            .listRowBackground(Color.card)
        }
        .scrollContentBackground(.hidden)
        .background(Color.ground)
        .navigationTitle("Settings")
        .toolbar(.visible, for: .navigationBar)
        .sheet(isPresented: $adding) { AddPlaceView() }
        #if DEBUG
            .onAppear { if ScreenshotMode.scene == .addPlace { adding = true } }
        #endif
    }

    private func placeDetail(_ place: Place) -> String {
        let folder = WebDAVAddress.folderComponents(place.folder).joined(separator: " › ")
        let shown = folder.isEmpty ? place.kind.title : folder
        return model.settings.lastDestination == place.id.uuidString ? String(localized: "\(shown) · last used") : shown
    }

    /// The languages that are on, in their order: "English (United States), German (Germany)".
    private var languageNames: String {
        model.settings.languages
            .map { code in Settings.readableLanguages.first { $0.code == code }?.name ?? code }
            .formatted(.list(type: .and, width: .narrow))
    }
}

/// Settings › Text › Languages: every language the system reads (spec/flow.md, Settings).
struct LanguagesView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        List {
            Section {
                ForEach(Settings.readableLanguages, id: \.code) { language in
                    Toggle(language.name, isOn: languageBinding(language.code))
                }
            } footer: {
                Text("The languages to read. The text is read on this phone.")
            }
            .listRowBackground(Color.card)
        }
        .scrollContentBackground(.hidden)
        .background(Color.ground)
        .navigationTitle("Languages")
        .toolbar(.visible, for: .navigationBar)
    }

    /// At least one language stays on.
    private func languageBinding(_ code: String) -> Binding<Bool> {
        Binding(
            get: { model.settings.languages.contains(code) },
            set: { on in
                if on {
                    model.settings.languages.append(code)
                } else if model.settings.languages.count > 1 {
                    model.settings.languages.removeAll { $0 == code }
                }
            })
    }
}

/// A place: what it is, changing its password, and Remove. Removing a place with waiting scans
/// asks first and offers to share them instead (spec/places.md).
struct PlaceView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    var id: UUID
    @State private var asking = false
    @State private var editing = false
    @State private var sharing: [URL]?
    /// The user asked to try the uploads again, so the screen says how it went.
    @State private var tried = false

    var body: some View {
        if let place = model.places.place(id) {
            content(place)
        } else {
            // Removed: nothing to show while the screen goes away.
            Color.ground.ignoresSafeArea()
        }
    }

    private func content(_ place: Place) -> some View {
        let waiting = model.queue.waiting(for: place.id)
        let refused = waiting.contains(where: \.authFailed)
        return List {
            if refused {
                Section {
                    AmberBanner(
                        title: String(localized: "\(place.name) did not accept the password."),
                        detail: String(localized: "Change the password; the scans that wait go up after the check."),
                        symbol: "key")
                        .listRowInsets(EdgeInsets())
                        .listRowBackground(Color.clear)
                }
            }
            Section {
                LabeledContent("Kind", value: place.kind.title)
                LabeledContent("Address", value: place.address)
                LabeledContent("User", value: place.user)
                LabeledContent("Folder", value: place.folder.isEmpty ? "/" : place.folder)
                Button("Change the password or the user") { editing = true }
                    .accessibilityIdentifier("edit-place")
            }
            .listRowBackground(Color.card)
            if !waiting.isEmpty {
                Section {
                    Button {
                        retry()
                    } label: {
                        HStack {
                            Text("Try the uploads again")
                            Spacer()
                            if model.queue.trying { ProgressView() }
                        }
                    }
                    .disabled(model.queue.trying)
                } footer: {
                    Text(waitingText(waiting.count))
                }
                .listRowBackground(Color.card)
            } else if tried {
                Section {
                    Label("Everything is uploaded.", systemImage: "checkmark")
                        .foregroundStyle(Color.teal)
                }
                .listRowBackground(Color.card)
            }
            Section {
                Button("Remove this place", role: .destructive) { asking = true }
            }
            .listRowBackground(Color.card)
        }
        .scrollContentBackground(.hidden)
        .background(Color.ground)
        .navigationTitle(place.name)
        .confirmationDialog(
            waiting.isEmpty ? "Remove \(place.name)?" : "\(waiting.count) scans wait for \(place.name).",
            isPresented: $asking, titleVisibility: .visible
        ) {
            if !waiting.isEmpty {
                Button("Share them first") { sharing = model.queue.copiesToShare(for: place.id) }
            }
            Button(waiting.isEmpty ? "Remove" : "Remove them and the place", role: .destructive) { remove() }
        } message: {
            if !waiting.isEmpty { Text("They are not uploaded yet. Removing the place removes them too.") }
        }
        .sheet(isPresented: Binding(get: { sharing != nil }, set: { if !$0 { sharing = nil } })) {
            ShareSheet(items: sharing ?? []) { done in
                if done { remove() }
            }
        }
        .sheet(isPresented: $editing) { AddPlaceView(editing: place) }
    }

    /// "2 scans wait for this place.", and after a try that it was tried.
    private func waitingText(_ count: Int) -> String {
        let waits = count == 1
            ? String(localized: "1 scan waits for this place.") : String(localized: "\(count) scans wait for this place.")
        return tried ? String(localized: "Tried again just now. \(waits)") : waits
    }

    private func retry() {
        Task {
            await model.queue.retryNow(placeID: id)
            tried = true
            let left = model.queue.waiting(for: id).count
            AccessibilityNotification.Announcement(
                left == 0 ? String(localized: "Everything is uploaded.") : waitingText(left)
            ).post()
        }
    }

    private func remove() {
        model.queue.remove(placeID: id)
        model.places.remove(id)
        dismiss()
    }
}
