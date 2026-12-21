import PhotosUI
import SwiftUI

/// One page: the page large, swiped between pages, with six tools in a floating bar (the last a
/// menu: two pages on one, one page in two). Always dark.
struct OnePageView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    @Bindable var flow: Flow
    @State var current: UUID
    @State private var cameraMissing = false
    @State private var picking = false
    @State private var pickerItem: PhotosPickerItem?
    @State private var discarding = false

    private var draft: Draft { flow.draft }
    private var index: Int { draft.pages.firstIndex { $0.id == current } ?? 0 }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                RoundIconButton(symbol: "chevron.left", label: String(localized: "Back")) { dismiss() }
                Spacer()
                VStack(spacing: 2) {
                    Text("Page \(index + 1) of \(draft.pages.count)")
                        .font(.headline)
                        .foregroundStyle(.white)
                    // What Auto chose for this page.
                    if let auto = page.flatMap(draft.autoChoice(of:)) {
                        Text(Look.autoTitle(auto))
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(Color(white: 0.7))
                    }
                }
                .accessibilityElement(children: .combine)
                Spacer()
                Color.clear.frame(width: 44, height: 44)
            }
            .padding(.horizontal, 12)
            .padding(.top, 4)
            TabView(selection: $current) {
                ForEach(draft.pages) { page in
                    PageImage(request: draft.render(page, maxSide: 1600))
                        .shadow(color: .black.opacity(0.4), radius: 12, y: 4)
                        .padding(.horizontal, 28)
                        .padding(.vertical, 20)
                        .tag(page.id)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            UndoToast(flow: flow) { id in current = id }
            markLine
            tools
                .padding(.horizontal, 16)
                .padding(.bottom, 8)
        }
        .frame(maxWidth: .infinity)
        .background(Color.darkGround.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .preferredColorScheme(.dark)
        // A page replaced or removed: show the one now in its place.
        .onChange(of: draft.pages.map(\.id)) { old, new in
            guard !new.contains(current), !new.isEmpty, let at = old.firstIndex(of: current) else { return }
            current = new[min(at, new.count - 1)]
        }
        .alert("The camera is not available here.", isPresented: $cameraMissing) {
            Button("Choose a photo") { picking = true }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Choose a photo you already took for this page instead.")
        }
        .photosPicker(isPresented: $picking, selection: $pickerItem, matching: .images, photoLibrary: .shared())
        .onChange(of: pickerItem) { _, item in
            guard let item else { return }
            pickerItem = nil
            let id = current
            Task {
                if let page = await draft.page(from: item) { draft.replace(id, with: [page]) }
            }
        }
        .confirmationDialog("Discard this scan?", isPresented: $discarding, titleVisibility: .visible) {
            Button("Discard", role: .destructive) { model.closeFlow() }
        } message: {
            Text("This is the only page. Without it, nothing is left to save.")
        }
    }

    private var page: DraftPage? { draft.pages.first { $0.id == current } }

    private var tools: some View {
        HStack(spacing: 0) {
            tool("Rotate", symbol: "rotate.right") {
                // Two pages on one: both parts turn.
                draft.update(current) {
                    $0.rotation = ($0.rotation + 1) % 4
                    if var under = $0.under {
                        under.rotation = (under.rotation + 1) % 4
                        $0.under = under
                    }
                }
            }
            if page?.under != nil {
                // Two pages on one have no corners of their own: Split gives them back.
                tool("Split", symbol: "rectangle.split.1x2") { split() }
            } else {
                tool("Corners", symbol: "crop") { flow.corners = .page(current) }
            }
            Menu {
                Picker("Look", selection: lookBinding) {
                    Text("As the document").tag(Look?.none)
                    ForEach(Look.allCases) { look in Text(look.title).tag(Look?.some(look)) }
                }
            } label: {
                toolLabel("Look", symbol: "camera.filters", color: Color(white: 0.11))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Look"))
            .accessibilityShowsLargeContentViewer { Label("Look", systemImage: "camera.filters") }
            tool("Retake", symbol: "camera") { retake() }
            tool("Delete", symbol: "trash", color: .danger) { delete() }
            more
        }
        .padding(.vertical, 10)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .environment(\.colorScheme, .light)
        .frame(maxWidth: 480)
    }

    /// Two pages on one and one page in two (spec/pages.md), in a menu so that the bar keeps room
    /// at large text.
    private var more: some View {
        let putUnder = draft.canPutNextUnder(current)
        let splitInTwo = page.map(draft.canSplitInTwo) ?? false
        return Menu {
            if putUnder {
                Button("Put the next page under this one", systemImage: "rectangle.split.1x2") {
                    withAnimation(.snappy) { draft.putNextUnder(current) }
                    AccessibilityNotification.Announcement(String(localized: "The next page is under this one.")).post()
                }
            }
            if splitInTwo {
                Button("Split in two", systemImage: "rectangle.split.2x1") {
                    withAnimation(.snappy) { flow.splitInTwo(current) }
                }
            }
        } label: {
            toolLabel("More", symbol: "ellipsis.circle", color: Color(white: 0.11))
                .opacity(putUnder || splitInTwo ? 1 : 0.35)
        }
        .buttonStyle(.plain)
        .disabled(!putUnder && !splitInTwo)
        .accessibilityLabel(Text("More"))
        .accessibilityShowsLargeContentViewer { Label("More", systemImage: "ellipsis.circle") }
    }

    /// Two pages on one back into two, in the same place.
    private func split() {
        withAnimation(.snappy) { draft.split(current) }
        AccessibilityNotification.Announcement(String(localized: "The page is two pages again.")).post()
    }

    private var lookBinding: Binding<Look?> {
        Binding(get: { page?.look }, set: { look in draft.update(current) { $0.look = look } })
    }

    private func tool(
        _ title: LocalizedStringKey, symbol: String, color: Color = Color(white: 0.11), action: @escaping () -> Void
    ) -> some View {
        Button(action: action) { toolLabel(title, symbol: symbol, color: color) }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(title))
            .accessibilityShowsLargeContentViewer { Label(title, systemImage: symbol) }
    }

    /// The symbol with its word; at the largest text sizes the symbol alone, and a long press
    /// shows the word large.
    private func toolLabel(_ title: LocalizedStringKey, symbol: String, color: Color) -> some View {
        VStack(spacing: 4) {
            Image(systemName: symbol).font(.system(size: 19, weight: .regular))
            if !typeSize.isAccessibilitySize {
                Text(title).font(.caption2.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.7)
            }
        }
        .foregroundStyle(color)
        .frame(maxWidth: .infinity, minHeight: 44)
        .contentShape(Rectangle())
    }

    /// A page that may be blurry or the same as the page before (spec/quality.md): the hint and the
    /// tool that helps.
    @ViewBuilder private var markLine: some View {
        if let page, let mark = draft.mark(of: page) {
            HStack(spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill").font(.system(size: 15, weight: .medium))
                    .accessibilityHidden(true)
                Text(mark.text)
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button(mark == .blurry ? "Retake" : "Delete") {
                    if mark == .blurry { retake() } else { delete() }
                }
                .font(.subheadline.weight(.bold))
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .foregroundStyle(Color.amberInk)
            .padding(.leading, 14)
            .padding(.trailing, 2)
            .padding(.vertical, 2)
            .background(Color.amberGround, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .frame(maxWidth: 480)
            .padding(.horizontal, 16)
            .padding(.bottom, 8)
        }
    }

    private func retake() {
        if VisionKitCamera.isAvailable { flow.camera = .retake(current) } else { cameraMissing = true }
    }

    /// The only page is not removed without a question: the scan would be gone.
    private func delete() {
        if draft.pages.count <= 1 {
            discarding = true
        } else {
            flow.removePage(current)
        }
    }
}
