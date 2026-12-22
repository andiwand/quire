import SwiftUI

/// Pages: the document being made. A grid of pages to reorder and open, the look for all pages,
/// more pages from the camera or from photos, and Save.
struct PagesView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Environment(\.dynamicTypeSize) private var typeSize
    @Bindable var flow: Flow
    @State private var discarding = false
    /// Save without asking is under way: the text is read, then the PDF is saved.
    @State private var quickSaving = false
    /// Why Save without asking failed.
    @State private var failure: String?

    private var draft: Draft { flow.draft }
    /// 2 columns, 3 on a tablet (spec/flow.md).
    private var columns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 14), count: sizeClass == .regular ? 3 : 2)
    }

    var body: some View {
        @Bindable var draft = flow.draft
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    FlowTopBar(back: close) { textChip }
                    Text(pagesText(draft.pages.count))
                        .font(.largeTitleSoft)
                        .foregroundStyle(Color.ink)
                        .padding(.top, 14)
                    Picker("Look", selection: $draft.look) {
                        ForEach(Look.allCases) { look in Text(look.title).tag(look) }
                    }
                    .pickerStyle(.segmented)
                    .padding(.top, 14)
                    LazyVGrid(columns: columns, spacing: 14) {
                        ForEach(Array(draft.pages.enumerated()), id: \.element.id) { index, page in
                            tile(page, number: index + 1)
                        }
                        VStack(spacing: 12) {
                            addTile("Scan more", symbol: "camera") { model.scanMore(in: flow) }
                            addTile("From photos", symbol: "photo.on.rectangle") { flow.picking = true }
                        }
                        .aspectRatio(0.72, contentMode: .fit)
                    }
                    .padding(.top, 18)
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 20)
                .centredColumn()
            }
            .scrollIndicators(.hidden)
            // Nothing changes the pages while they are saved without asking.
            .disabled(quickSaving)
            UndoToast(flow: flow)
            saveButtons
                .disabled(draft.pages.isEmpty)
                .padding(.horizontal, 18)
                .padding(.bottom, 8)
                .frame(maxWidth: 480)
        }
        .background(Color.ground)
        .toolbar(.hidden, for: .navigationBar)
        .onChange(of: draft.textRead) { _, read in
            if read { AccessibilityNotification.Announcement(String(localized: "The text is read.")).post() }
        }
        .alert(failure ?? "", isPresented: Binding(get: { failure != nil }, set: { if !$0 { failure = nil } })) {
            Button("Change…") { flow.naming = true }
            Button("OK", role: .cancel) {}
        }
        .confirmationDialog("Discard this scan?", isPresented: $discarding, titleVisibility: .visible) {
            Button("Discard", role: .destructive) { model.closeFlow() }
        } message: {
            Text("The pages are not saved anywhere.")
        }
        #if DEBUG
            .screenshotReady(for: .pages)
        #endif
    }

    /// Save, or with Save without asking (spec/fast.md) "Save to <place>" and a small Change….
    @ViewBuilder private var saveButtons: some View {
        if model.settings.saveWithoutAsking {
            // Side by side; one above the other at the largest text sizes, where Change… would
            // leave the main button no room.
            let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 10))
            layout {
                Button(action: saveWithoutAsking) {
                    if quickSaving {
                        HStack(spacing: 8) {
                            ProgressView().tint(Color.onTeal)
                            Text(draft.textRead ? "Saving…" : "Reading the text…")
                        }
                    } else {
                        Text(model.quickSaveTitle).lineLimit(2)
                    }
                }
                .buttonStyle(PrimaryButtonStyle())
                .accessibilityIdentifier("save-without-asking")
                Button("Change…") { flow.naming = true }
                    .buttonStyle(SecondaryButtonStyle())
                    .fixedSize(horizontal: !typeSize.isAccessibilitySize, vertical: false)
                    .accessibilityHint(Text("Choose the name and the place."))
            }
            .disabled(quickSaving)
        } else {
            Button("Save") { flow.naming = true }
                .buttonStyle(PrimaryButtonStyle())
        }
    }

    private func saveWithoutAsking() {
        quickSaving = true
        Task {
            let outcome = await model.saveWithoutAsking(draft)
            quickSaving = false
            if case .failed(let message) = outcome {
                failure = message
            } else {
                flow.saved = outcome
            }
        }
    }

    private func close() {
        if draft.pages.isEmpty { model.closeFlow() } else { discarding = true }
    }

    @ViewBuilder private var textChip: some View {
        if draft.textRead {
            Label("Text read", systemImage: "text.viewfinder")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(Color.teal)
                .padding(.horizontal, 12)
                .padding(.vertical, 7)
                .background(Color.tealLight, in: Capsule())
        } else if !draft.pages.isEmpty {
            HStack(spacing: 6) {
                ProgressView().controlSize(.mini)
                Text("Reading the text…")
            }
            .font(.footnote.weight(.medium))
            .foregroundStyle(Color.secondaryInk)
        }
    }

    private func tile(_ page: DraftPage, number: Int) -> some View {
        let mark = draft.mark(of: page)
        let auto = draft.autoChoice(of: page).map(Look.autoTitle)
        return Button {
            flow.path.append(page.id)
        } label: {
            // Each cell has the shape of a page; the page fits in it, whatever its own shape.
            Color.clear
                .aspectRatio(0.72, contentMode: .fit)
                .overlay {
                    PageImage(request: draft.render(page, maxSide: 600))
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .shadow(color: .black.opacity(0.12), radius: 6, y: 2)
                }
                .overlay(alignment: .bottomLeading) {
                    // Always dark, also in dark mode, where the ink turns light.
                    Text(verbatim: "\(number)")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .frame(minWidth: 22, minHeight: 22)
                        .background(Color(white: 0.11).opacity(0.8), in: Capsule())
                        .padding(6)
                        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
                }
                .overlay(alignment: .bottomTrailing) {
                    // What Auto chose for the page; the label of the tile says it for VoiceOver.
                    if let auto {
                        Text(auto)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .frame(minHeight: 22)
                            .background(Color(white: 0.11).opacity(0.8), in: Capsule())
                            .padding(6)
                            .padding(.leading, 34)
                            .dynamicTypeSize(...DynamicTypeSize.accessibility1)
                            .accessibilityHidden(true)
                    }
                }
                .overlay(alignment: .topTrailing) {
                    if mark != nil {
                        // The label of the tile says it for VoiceOver.
                        Image(systemName: "exclamationmark")
                            .font(.system(size: 12, weight: .heavy))
                            .foregroundStyle(Color.amberInk)
                            .frame(width: 24, height: 24)
                            .background(Color.amberGround, in: Circle())
                            .shadow(color: .black.opacity(0.15), radius: 2, y: 1)
                            .padding(6)
                            .accessibilityHidden(true)
                    }
                }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Page \(number)"))
        .accessibilityValue(Text(verbatim: [auto, mark?.text].compactMap { $0 }.joined(separator: ", ")))
        .accessibilityHint(Text("Opens the page. Move it with the actions."))
        .accessibilityAction(named: Text("Move earlier")) { withAnimation(.snappy) { draft.move(page.id, by: -1) } }
        .accessibilityAction(named: Text("Move later")) { withAnimation(.snappy) { draft.move(page.id, by: 1) } }
        .draggable(page.id.uuidString)
        .dropDestination(for: String.self) { items, _ in
            guard let id = items.first.flatMap(UUID.init(uuidString:)) else { return false }
            withAnimation(.snappy) { draft.move(id, onto: page.id) }
            return true
        }
    }

    private func addTile(_ title: LocalizedStringKey, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 8) {
                Image(systemName: symbol).font(.system(size: 20, weight: .medium))
                Text(title)
                    .font(.footnote.weight(.semibold))
                    .multilineTextAlignment(.center)
                    .minimumScaleFactor(0.6)
            }
            .padding(8)
            .foregroundStyle(Color.teal)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

extension AppModel {
    /// More pages from the camera, or the photos if there is no camera.
    func scanMore(in flow: Flow) {
        if VisionKitCamera.isAvailable { flow.camera = .add } else { flow.picking = true }
    }
}
