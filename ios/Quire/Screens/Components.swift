import AVFoundation
import QuickLook
import SwiftUI
import VisionKit

/// A page drawn off the main thread; a paper-coloured placeholder until it is ready.
struct PageImage: View {
    var request: RenderRequest
    var contentMode: ContentMode = .fit
    @State private var image: CGImage?

    var body: some View {
        Group {
            if let image {
                Image(decorative: image, scale: 1).resizable().aspectRatio(contentMode: contentMode)
            } else {
                Rectangle().fill(Color.white.opacity(0.7)).aspectRatio(1 / 1.414, contentMode: contentMode)
            }
        }
        .task(id: request) { image = await PageRenderer.shared.image(request) }
    }
}

/// VisionKit's document camera: it finds the page, takes the photo when it is still, and
/// straightens and evens it.
struct DocumentCamera: UIViewControllerRepresentable {
    /// The pages as JPEG, or none when the camera was cancelled.
    var onFinish: ([Data]) -> Void

    func makeUIViewController(context: Context) -> VNDocumentCameraViewController {
        let camera = VNDocumentCameraViewController()
        camera.delegate = context.coordinator
        return camera
    }

    func updateUIViewController(_ camera: VNDocumentCameraViewController, context: Context) {}

    func makeCoordinator() -> Coordinator { Coordinator(onFinish: onFinish) }

    final class Coordinator: NSObject, VNDocumentCameraViewControllerDelegate {
        let onFinish: ([Data]) -> Void

        init(onFinish: @escaping ([Data]) -> Void) { self.onFinish = onFinish }

        func documentCameraViewController(_ camera: VNDocumentCameraViewController, didFinishWith scan: VNDocumentCameraScan) {
            // One full-size image in memory at a time.
            onFinish((0..<scan.pageCount).compactMap { index in
                autoreleasepool { scan.imageOfPage(at: index).jpegData(compressionQuality: 0.9) }
            })
        }

        func documentCameraViewControllerDidCancel(_ camera: VNDocumentCameraViewController) { onFinish([]) }

        func documentCameraViewController(_ camera: VNDocumentCameraViewController, didFailWithError error: Error) {
            onFinish([])
        }
    }
}

/// Whether this device has VisionKit's document camera and a camera for it. The simulator says
/// the document camera is supported, but has no camera.
@MainActor
enum VisionKitCamera {
    static var isAvailable: Bool {
        VNDocumentCameraViewController.isSupported && AVCaptureDevice.default(for: .video) != nil
    }
}

/// The system share sheet with files.
struct ShareSheet: UIViewControllerRepresentable {
    var items: [URL]
    var onDone: (Bool) -> Void = { _ in }

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let sheet = UIActivityViewController(activityItems: items, applicationActivities: nil)
        sheet.completionWithItemsHandler = { _, completed, _, _ in onDone(completed) }
        return sheet
    }

    func updateUIViewController(_ sheet: UIActivityViewController, context: Context) {}
}

/// A small sheet of paper with lines, for a document in a list (no copy of it is kept).
struct PaperIcon: View {
    var body: some View {
        RoundedRectangle(cornerRadius: 4, style: .continuous)
            .fill(Color.white)
            .overlay(alignment: .topLeading) {
                VStack(alignment: .leading, spacing: 3) {
                    Capsule().fill(Color.teal.opacity(0.7)).frame(width: 10, height: 3)
                    ForEach(0..<4, id: \.self) { i in
                        Capsule().fill(Color.gray.opacity(0.35)).frame(width: i == 3 ? 12 : 20, height: 2)
                    }
                }
                .padding(5)
            }
            .overlay(RoundedRectangle(cornerRadius: 4, style: .continuous).stroke(Color.line, lineWidth: 0.5))
            .frame(width: 32, height: 42)
            .accessibilityHidden(true)
    }
}

/// "Page removed" (or "Page split in two") and Undo, for 8 seconds, on One page and on Pages.
struct UndoToast: View {
    var flow: Flow
    /// The page is back: One page shows it.
    var onUndo: (UUID) -> Void = { _ in }

    var body: some View {
        if let removed = flow.removed {
            HStack {
                Text(removed.halves.isEmpty ? "Page removed" : "Page split in two").foregroundStyle(.white)
                Spacer()
                Button("Undo") {
                    if removed.halves.isEmpty {
                        flow.draft.restore(removed.page, at: removed.index)
                    } else {
                        flow.draft.unsplit(removed.page, at: removed.index, halves: removed.halves)
                    }
                    withAnimation { flow.removed = nil }
                    onUndo(removed.page.id)
                }
                .fontWeight(.semibold)
                .foregroundStyle(Color(red: 0.18, green: 0.75, blue: 0.68))
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
            }
            .font(.subheadline)
            .padding(.leading, 16)
            .padding(.trailing, 6)
            .padding(.vertical, 2)
            .background(Color.black, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.bottom, 10)
            .frame(maxWidth: 480)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}

extension Flow {
    /// Removes a page and offers Undo for 8 seconds; VoiceOver says so.
    func removePage(_ id: UUID) {
        guard let gone = draft.remove(id) else { return }
        offerUndo(Removed(page: gone.page, index: gone.index))
        AccessibilityNotification.Announcement(String(localized: "Page removed. Undo is at the bottom.")).post()
    }

    /// Splits a two-page spread in two (spec/pages.md) and offers Undo for 8 seconds, as Delete does.
    func splitInTwo(_ id: UUID) {
        guard let split = draft.splitInTwo(id) else { return }
        offerUndo(Removed(page: split.page, index: split.index, halves: split.halves))
        AccessibilityNotification.Announcement(String(localized: "Page split in two. Undo is at the bottom.")).post()
    }

    private func offerUndo(_ gone: Removed) {
        withAnimation { removed = gone }
        Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(8))
            withAnimation { if self?.removed?.page.id == gone.page.id { self?.removed = nil } }
        }
    }
}

/// "3 pages", "1 page".
func pagesText(_ count: Int) -> String {
    count == 1 ? String(localized: "1 page") : String(localized: "\(count) pages")
}
