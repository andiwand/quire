import PhotosUI
import SwiftUI

/// A scan from the first page to Saved: the camera and the photo picker bring pages in, Pages
/// shows them, Name & save sends them away.
struct ScanFlowView: View {
    @Environment(AppModel.self) private var model
    @Bindable var flow: Flow
    @State private var pickerItems: [PhotosPickerItem] = []

    var body: some View {
        NavigationStack(path: $flow.path) {
            Group {
                if let saved = flow.saved {
                    SavedView(flow: flow, outcome: saved)
                } else if let batch = flow.importing {
                    ImportView(flow: flow, batch: batch)
                } else if flow.draft.pages.isEmpty {
                    // Behind the camera or the photo picker, before the first page.
                    Color.ground.ignoresSafeArea()
                } else {
                    PagesView(flow: flow)
                }
            }
            .navigationDestination(for: UUID.self) { id in OnePageView(flow: flow, current: id) }
        }
        .fullScreenCover(item: $flow.camera) { purpose in
            DocumentCamera { images in taken(images, for: purpose) }
                .ignoresSafeArea()
        }
        .photosPicker(isPresented: $flow.picking, selection: $pickerItems, matching: .images, photoLibrary: .shared())
        .onChange(of: pickerItems) { _, items in
            guard !items.isEmpty else { return }
            // "More" on the Import screen adds to the photos already there.
            let batch = flow.importing ?? ImportBatch()
            batch.expect(items.count)
            flow.importing = batch
            pickerItems = []
            Task { await batch.load(items, into: flow.draft) }
        }
        .onChange(of: flow.picking) { _, picking in
            guard !picking else { return }
            // The picker gives its items just after it closes.
            Task {
                try? await Task.sleep(for: .milliseconds(400))
                closeIfEmpty()
            }
        }
        .fullScreenCover(item: $flow.corners) { target in corners(for: target) }
        .sheet(isPresented: $flow.naming) { NameSaveSheet(flow: flow) }
    }

    private func taken(_ images: [UIImage], for purpose: Flow.Camera) {
        flow.camera = nil
        if case .retake(let id) = purpose {
            flow.draft.addScanned(images, replacing: id)
        } else {
            flow.draft.addScanned(images)
        }
        closeIfEmpty()
    }

    /// Nothing was scanned or picked: back to Home.
    private func closeIfEmpty() {
        if flow.draft.pages.isEmpty && flow.importing == nil && flow.camera == nil && !flow.picking && flow.saved == nil {
            model.closeFlow()
        }
    }

    @ViewBuilder private func corners(for target: Flow.Corners) -> some View {
        switch target {
        case .page(let id):
            if let page = flow.draft.pages.first(where: { $0.id == id }) {
                CornersView(source: page.source, quad: page.quad, detected: page.detected) { quad in
                    flow.draft.update(id) {
                        $0.quad = quad
                        if quad != nil { $0.keptWhole = false }
                    }
                }
            }
        case .photo(let id):
            if let batch = flow.importing, let photo = batch.photos.first(where: { $0.id == id }) {
                CornersView(source: photo.page.source, quad: photo.page.quad, detected: photo.page.detected) { quad in
                    batch.update(id, quad: quad)
                }
            }
        }
    }
}

/// The top bar of the flow's light screens: a round back button and something at the end.
struct FlowTopBar<Trailing: View>: View {
    var back: () -> Void
    @ViewBuilder var trailing: Trailing

    var body: some View {
        HStack {
            Button(action: back) {
                Image(systemName: "chevron.left")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Color.ink)
                    .frame(width: 36, height: 36)
                    .background(Color.card, in: Circle())
            }
            .accessibilityLabel(Text("Back"))
            Spacer()
            trailing
        }
    }
}
