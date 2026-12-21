import SwiftUI

/// Add a place: the kind, four fields, and Check and add (spec/places.md). The check looks at the
/// folder once and makes it if it is missing. The same screen changes a place, for example its
/// password after the server refused it; it is checked again in the same way.
struct AddPlaceView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    /// The place being changed; nil for a new one.
    private let editing: Place?
    @State private var kind: Place.Kind
    @State private var address: String
    @State private var user: String
    @State private var password = ""
    @State private var folder: String
    @State private var name: String
    @State private var checking = false
    @State private var problem: String?
    @State private var askingForHTTP = false
    /// What the check found, once the place is added or changed.
    @State private var connected: String?

    init(editing: Place? = nil) {
        self.editing = editing
        _kind = State(initialValue: editing?.kind ?? .nextcloud)
        _address = State(initialValue: editing?.address ?? "")
        _user = State(initialValue: editing?.user ?? "")
        _folder = State(initialValue: editing?.folder ?? "Scans")
        _name = State(initialValue: editing?.name ?? "")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Kind", selection: $kind) {
                        ForEach(Place.Kind.allCases) { kind in Text(kind.title).tag(kind) }
                    }
                    .pickerStyle(.segmented)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }
                Section {
                    field("Address", text: $address, prompt: kind == .webdav ? "nas.local/webdav" : "cloud.example.com")
                        .keyboardType(.URL)
                        .textContentType(.URL)
                    field("User", text: $user, prompt: "me")
                        .textContentType(.username)
                    LabeledContent("App password") {
                        SecureField("Required", text: $password)
                            .multilineTextAlignment(.trailing)
                            .textContentType(.password)
                            .accessibilityIdentifier("password")
                    }
                    field("Folder", text: $folder, prompt: "Scans")
                    field("Name", text: $name, prompt: WebDAVAddress.url(address)?.host ?? String(localized: "Optional"))
                } footer: {
                    Text(help)
                }
                .listRowBackground(Color.card)
                // Once connected, the fields show what was saved.
                .disabled(connected != nil)
                if let connected {
                    Section {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Connected").font(.subheadline.weight(.semibold))
                                Text(connected).font(.footnote)
                            }
                        } icon: {
                            Image(systemName: "checkmark.circle.fill")
                        }
                        .foregroundStyle(Color.teal)
                    }
                    .listRowBackground(Color.tealLight)
                } else if let problem {
                    Section {
                        Label(problem, systemImage: "exclamationmark.circle")
                            .font(.subheadline)
                            .foregroundStyle(Color.danger)
                    }
                    .listRowBackground(Color.card)
                }
                Section {
                    Button {
                        if connected != nil { dismiss() } else { check() }
                    } label: {
                        if checking {
                            ProgressView().tint(Color.onTeal)
                        } else if connected != nil {
                            Text("Done")
                        } else {
                            editing == nil ? Text("Check and add") : Text("Check and save")
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(checking || (connected == nil && (address.isEmpty || user.isEmpty || password.isEmpty)))
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Color.ground)
            .navigationTitle(editing.map { Text($0.name) } ?? Text("New place"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if connected == nil {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() }.disabled(checking) }
                }
            }
            // A check that ends after the sheet is gone would still add the place.
            .interactiveDismissDisabled(checking)
            .alert("This address is not encrypted.", isPresented: $askingForHTTP) {
                Button("Use it") { connect() }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("The password and the scans travel unencrypted through your network. Use it only in a network you trust.")
            }
        }
    }

    private var help: String {
        switch kind {
        case .nextcloud:
            String(localized: "Make an app password in Nextcloud under Settings › Security. It is kept in the keychain.")
        case .owncloud:
            String(localized: "Make an app password in ownCloud under Settings › Security. It is kept in the keychain.")
        case .webdav:
            String(localized: "The address of the WebDAV folder, as your NAS or server shows it. The password is kept in the keychain.")
        }
    }

    private func field(_ title: LocalizedStringKey, text: Binding<String>, prompt: String) -> some View {
        LabeledContent(title) {
            TextField(title, text: text, prompt: Text(prompt))
                .multilineTextAlignment(.trailing)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
        }
    }

    private var place: Place {
        let host = WebDAVAddress.url(address)?.host ?? address
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        return Place(
            id: editing?.id ?? UUID(), kind: kind, name: trimmed.isEmpty ? host : trimmed,
            address: address.trimmingCharacters(in: .whitespaces), user: user.trimmingCharacters(in: .whitespaces),
            folder: folder.trimmingCharacters(in: .whitespaces))
    }

    private func check() {
        problem = nil
        switch WebDAVAddress.security(of: address) {
        case .encrypted: connect()
        case .unencryptedPrivate: askingForHTTP = true
        case .refused: problem = String(localized: "Plain http:// works only in a home network. Use https:// for this address.")
        case .invalid: problem = String(localized: "This is not a web address.")
        }
    }

    private func connect() {
        let place = place
        let password = password
        checking = true
        Task {
            defer { checking = false }
            do throws(WebDAVClient.Failure) {
                let client = try WebDAVClient(place: place, password: password)
                let folder = WebDAVAddress.folderComponents(place.folder)
                let made = try await client.prepare(folder: folder)
                if editing == nil {
                    model.places.add(place, password: password)
                } else {
                    model.places.update(place, password: password)
                    // The scans that waited for this place go up now.
                    Task { await model.queue.retryNow(placeID: place.id) }
                }
                let shown = folder.joined(separator: " › ")
                connected =
                    shown.isEmpty
                    ? String(localized: "The folder was found.")
                    : made ? String(localized: "Folder “\(shown)” made.") : String(localized: "Folder “\(shown)” found.")
                AccessibilityNotification.Announcement(String(localized: "Connected. \(connected ?? "")")).post()
            } catch {
                switch error {
                case .auth: problem = String(localized: "The server did not accept the user or the password.")
                case .noAnswer: problem = String(localized: "No server answers at this address.")
                case .status(let status) where status >= 500:
                    problem = String(localized: "The server has a problem right now (error \(status)). Try again later.")
                case .status(let status):
                    problem = String(localized: "The server answered with error \(status). Check the address and the kind.")
                case .moved: problem = String(localized: "The server sends this address elsewhere. Check it; it may need https://.")
                case .folder: problem = String(localized: "This folder does not exist and could not be made.")
                }
            }
        }
    }
}
