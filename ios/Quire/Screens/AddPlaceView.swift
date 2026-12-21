import SwiftUI

/// Add a place: the kind, four fields, and Check and add (spec/places.md). The check looks at the
/// folder once and makes it if it is missing.
struct AddPlaceView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var kind: Place.Kind = .nextcloud
    @State private var address = ""
    @State private var user = ""
    @State private var password = ""
    @State private var folder = "Scans"
    @State private var name = ""
    @State private var checking = false
    @State private var problem: String?
    @State private var askingForHTTP = false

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
                    field("User", text: $user, prompt: "me")
                    LabeledContent("App password") {
                        SecureField("Required", text: $password).multilineTextAlignment(.trailing)
                    }
                    field("Folder", text: $folder, prompt: "Scans")
                    field("Name", text: $name, prompt: WebDAVAddress.url(address)?.host ?? String(localized: "Optional"))
                } footer: {
                    Text(help)
                }
                .listRowBackground(Color.card)
                if let problem {
                    Section {
                        Label(problem, systemImage: "exclamationmark.circle")
                            .font(.subheadline)
                            .foregroundStyle(Color.danger)
                    }
                    .listRowBackground(Color.card)
                }
                Section {
                    Button {
                        check()
                    } label: {
                        if checking {
                            ProgressView().tint(Color.onTeal)
                        } else {
                            Text("Check and add")
                        }
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .disabled(checking || address.isEmpty || user.isEmpty || password.isEmpty)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Color.ground)
            .navigationTitle("New place")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() }.disabled(checking) }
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
            kind: kind, name: trimmed.isEmpty ? host : trimmed, address: address.trimmingCharacters(in: .whitespaces),
            user: user.trimmingCharacters(in: .whitespaces), folder: folder.trimmingCharacters(in: .whitespaces))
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
                try await client.prepare(folder: WebDAVAddress.folderComponents(place.folder))
                model.places.add(place, password: password)
                dismiss()
            } catch {
                switch error {
                case .auth: problem = String(localized: "The server did not accept the user or the password.")
                case .noAnswer, .status: problem = String(localized: "No server answers at this address.")
                case .moved: problem = String(localized: "The server sends this address elsewhere. Check it; it may need https://.")
                case .folder: problem = String(localized: "This folder does not exist and could not be made.")
                }
            }
        }
    }
}
