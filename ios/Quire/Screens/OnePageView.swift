import SwiftUI

/// One page: the page large, swiped between pages, with five tools in a floating bar. Always dark.
struct OnePageView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @Bindable var flow: Flow
    @State var current: UUID
    @State private var removed: (page: DraftPage, index: Int)?
    @State private var cameraMissing = false

    private var draft: Draft { flow.draft }
    private var index: Int { draft.pages.firstIndex { $0.id == current } ?? 0 }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                RoundIconButton(symbol: "chevron.left", label: String(localized: "Back")) { dismiss() }
                Spacer()
                Text("Page \(index + 1) of \(draft.pages.count)")
                    .font(.headline)
                    .foregroundStyle(.white)
                Spacer()
                Color.clear.frame(width: 36, height: 36)
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)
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
            if let removed {
                undo(removed)
            }
            tools
                .padding(.horizontal, 16)
                .padding(.bottom, 8)
        }
        .frame(maxWidth: .infinity)
        .background(Color.darkGround.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .preferredColorScheme(.dark)
        .alert("The camera is not available here.", isPresented: $cameraMissing) {
            Button("OK", role: .cancel) {}
        }
    }

    private var page: DraftPage? { draft.pages.first { $0.id == current } }

    private var tools: some View {
        HStack(spacing: 0) {
            tool("Rotate", symbol: "rotate.right") {
                draft.update(current) { $0.rotation = ($0.rotation + 1) % 4 }
            }
            tool("Corners", symbol: "crop") { flow.corners = .page(current) }
            Menu {
                Picker("Look", selection: lookBinding) {
                    Text("As the document").tag(Look?.none)
                    ForEach(Look.allCases) { look in Text(look.title).tag(Look?.some(look)) }
                }
            } label: {
                toolLabel("Look", symbol: "camera.filters", color: Color(white: 0.11))
            }
            .buttonStyle(.plain)
            tool("Retake", symbol: "camera") {
                if VisionKitCamera.isAvailable { flow.camera = .retake(current) } else { cameraMissing = true }
            }
            tool("Delete", symbol: "trash", color: Color("Red")) { delete() }
        }
        .padding(.vertical, 10)
        .background(Color.white, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .environment(\.colorScheme, .light)
        .frame(maxWidth: 480)
    }

    private var lookBinding: Binding<Look?> {
        Binding(get: { page?.look }, set: { look in draft.update(current) { $0.look = look } })
    }

    private func tool(
        _ title: LocalizedStringKey, symbol: String, color: Color = Color(white: 0.11), action: @escaping () -> Void
    ) -> some View {
        Button(action: action) { toolLabel(title, symbol: symbol, color: color) }.buttonStyle(.plain)
    }

    private func toolLabel(_ title: LocalizedStringKey, symbol: String, color: Color) -> some View {
        VStack(spacing: 4) {
            Image(systemName: symbol).font(.system(size: 19, weight: .regular))
            Text(title).font(.caption2.weight(.semibold))
        }
        .foregroundStyle(color)
        .frame(maxWidth: .infinity, minHeight: 44)
        .contentShape(Rectangle())
    }

    private func delete() {
        let next = draft.pages.indices.contains(index + 1) ? draft.pages[index + 1].id : (index > 0 ? draft.pages[index - 1].id : nil)
        guard let gone = draft.remove(current) else { return }
        guard let next else {
            // The last page is gone: back to Pages, which offers more.
            dismiss()
            return
        }
        current = next
        withAnimation { removed = gone }
        Task {
            try? await Task.sleep(for: .seconds(4))
            withAnimation { if removed?.page.id == gone.page.id { removed = nil } }
        }
    }

    private func undo(_ removed: (page: DraftPage, index: Int)) -> some View {
        HStack {
            Text("Page removed").foregroundStyle(.white)
            Spacer()
            Button("Undo") {
                draft.restore(removed.page, at: removed.index)
                current = removed.page.id
                withAnimation { self.removed = nil }
            }
            .fontWeight(.semibold)
            .foregroundStyle(Color(red: 0.18, green: 0.75, blue: 0.68))
        }
        .font(.subheadline)
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(Color.black, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.bottom, 10)
        .frame(maxWidth: 480)
        .transition(.move(edge: .bottom).combined(with: .opacity))
    }
}
