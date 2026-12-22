import SwiftUI

/// Name & save: the suggested name, the places, and Save.
struct NameSaveSheet: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Bindable var flow: Flow
    @State private var name = ""
    /// The user changed the name, so the text does not replace it any more.
    @State private var edited = false
    @State private var destination: Destination = .phone
    @State private var saving = false
    @State private var failure: String?
    /// The height of the content, so that the sheet is as tall as it (no empty part below Save).
    @State private var height: CGFloat = 520
    @FocusState private var focused: Bool
    /// Protect with a password: asked for each document, never kept (spec/pdf.md).
    @State private var protect = false
    @State private var password = ""
    @State private var repeated = ""

    private var draft: Draft { flow.draft }
    private var lookScanned: Binding<Bool> {
        Binding(get: { model.settings.lookScanned }, set: { model.settings.lookScanned = $0 })
    }
    private var reading: Bool { model.settings.nameFromText && !draft.textRead }
    /// Both password fields are filled in and the same; always true without a password.
    private var passwordReady: Bool { !protect || (!password.isEmpty && password == repeated) }
    private var passwordsDiffer: Bool { protect && !repeated.isEmpty && password != repeated }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .firstTextBaseline) {
                    Text("Save PDF")
                        .font(.titleSoft)
                        .foregroundStyle(Color.ink)
                    Spacer()
                    Button("Cancel") { dismiss() }
                        .fontWeight(.medium)
                        .foregroundStyle(Color.teal)
                        .frame(minHeight: 44)
                        .disabled(saving)
                }
                .padding(.top, 16)
                nameField.padding(.top, 14)
                Text("Save to")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(Color.secondaryInk)
                    .padding(.leading, 6)
                    .padding(.top, 20)
                    .padding(.bottom, 8)
                Card {
                    ForEach(Array(model.destinations.enumerated()), id: \.element) { index, place in
                        if index > 0 { RowDivider(inset: 62) }
                        row(place)
                    }
                }
                Card {
                    Toggle(isOn: lookScanned) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Look scanned").font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink)
                            Text("As if it came out of a scanner: slightly tilted, with toner and paper grain.")
                                .font(.caption)
                                .foregroundStyle(Color.secondaryInk)
                        }
                    }
                    .tint(Color.teal)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 11)
                    .accessibilityIdentifier("look-scanned")
                }
                .padding(.top, 12)
                passwordCard.padding(.top, 12)
                if let failure {
                    Text(failure).font(.footnote).foregroundStyle(Color.danger).padding(.top, 12)
                }
                Button {
                    save()
                } label: {
                    if saving {
                        ProgressView().tint(Color.onTeal)
                    } else {
                        Text("Save · \(pagesText(draft.pages.count))")
                    }
                }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(saving || !passwordReady)
                .padding(.top, 20)
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 16)
            .centredColumn()
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        }
        .scrollIndicators(.hidden)
        .scrollBounceBehavior(.basedOnSize)
        .background(Color.ground)
        .presentationDetents([.height(height + 24), .large])
        .fittedOnTablet()
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(28)
        .interactiveDismissDisabled(saving)
        .onAppear {
            destination = model.preferredDestination
            suggest()
        }
        .onChange(of: draft.textRead) { suggest() }
        #if DEBUG
            .screenshotReady(for: .save)
        #endif
    }

    private var nameField: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Name").font(.caption.weight(.medium)).foregroundStyle(Color.secondaryInk)
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                TextField("Name", text: $name, axis: .vertical)
                    .font(.body.weight(.medium))
                    .foregroundStyle(Color.ink)
                    .focused($focused)
                    .submitLabel(.done)
                    .onChange(of: name) { _, new in
                        // A field of several lines takes Return as a new line; here it ends the editing.
                        if new.contains(where: \.isNewline) {
                            name = new.filter { !$0.isNewline }
                            focused = false
                            return
                        }
                        if focused { edited = true }
                    }
                    .accessibilityIdentifier("name")
                Text(verbatim: ".pdf").foregroundStyle(Color.secondaryInk)
            }
            if reading {
                HStack(spacing: 6) {
                    ProgressView().controlSize(.mini)
                    Text("Reading the text…")
                }
                .font(.caption)
                .foregroundStyle(Color.secondaryInk)
                .padding(.top, 2)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(Color.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(Color.teal, lineWidth: focused ? 2 : 1.5))
    }

    private var passwordCard: some View {
        Card {
            Toggle(isOn: $protect.animation()) {
                Text("Protect with a password").font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink)
            }
            .tint(Color.teal)
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .accessibilityIdentifier("protect")
            if protect {
                RowDivider(inset: 14)
                SecureField("Password", text: $password)
                    .textContentType(.newPassword)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("password")
                RowDivider(inset: 14)
                SecureField("Repeat the password", text: $repeated)
                    .textContentType(.newPassword)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 44)
                    .accessibilityIdentifier("password-repeat")
                if passwordsDiffer {
                    Text("The passwords are not the same.")
                        .font(.caption)
                        .foregroundStyle(Color.danger)
                        .padding(.horizontal, 14)
                        .padding(.bottom, 10)
                }
            }
        }
        .disabled(saving)
    }

    private func row(_ place: Destination) -> some View {
        Button {
            destination = place
        } label: {
            HStack(spacing: 14) {
                IconWell(symbol: symbol(of: place))
                VStack(alignment: .leading, spacing: 2) {
                    Text(model.title(of: place)).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink)
                    let subtitle = model.subtitle(of: place)
                    if !subtitle.isEmpty {
                        Text(subtitle).font(.caption).foregroundStyle(Color.secondaryInk)
                    }
                }
                Spacer(minLength: 0)
                if destination == place {
                    Image(systemName: "checkmark").font(.footnote.weight(.bold)).foregroundStyle(Color.teal)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(destination == place ? .isSelected : [])
        .accessibilityIdentifier("place-\(place.key)")
    }

    private func symbol(of place: Destination) -> String {
        switch place {
        case .phone: "iphone"
        case .share: "square.and.arrow.up"
        case .place(let id): model.places.place(id)?.kind == .webdav ? "externaldrive" : "cloud"
        }
    }

    /// The date alone while the text is read, then the words from it, unless the user typed a name.
    private func suggest() {
        guard !edited else { return }
        let lines = model.settings.nameFromText ? draft.firstPageLines : nil
        name = lines == nil && reading
            ? DocumentName.day(of: draft.created, calendar: model.calendar)
            : model.suggestedName(for: draft)
    }

    private func save() {
        saving = true
        failure = nil
        Task {
            // Saved before the text was read: the name from the text, unless the user typed one.
            if !edited {
                await draft.waitForText()
                suggest()
            }
            let outcome = await model.save(draft, name: name, to: destination, password: protect ? password : nil)
            saving = false
            if case .failed(let message) = outcome {
                failure = message
                return
            }
            flow.saved = outcome
            dismiss()
        }
    }
}

extension View {
    /// On an iPad the sheet is as large as its content (iOS 18), not a full form sheet.
    @ViewBuilder func fittedOnTablet() -> some View {
        if #available(iOS 18.0, *) {
            presentationSizing(.form.fitted(horizontal: false, vertical: true))
        } else {
            self
        }
    }
}
