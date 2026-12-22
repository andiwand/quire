import SwiftUI

@main
struct QuireApp: App {
    @UIApplicationDelegateAdaptor private var delegate: AppDelegate
    @State private var model: AppModel
    @Environment(\.scenePhase) private var scenePhase

    init() {
        #if DEBUG
            if let scene = ScreenshotMode.scene {
                _model = State(initialValue: ScreenshotMode.model(for: scene))
                return
            }
        #endif
        _model = State(initialValue: AppModel.live())
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .tint(.teal)
        }
        .onChange(of: scenePhase) { _, phase in
            // Uploads that wait are tried each time the app comes back.
            if phase == .active { Task { await model.queue.run() } }
        }
        .backgroundTask(.appRefresh(UploadQueue.backgroundTask)) {
            await model.queue.run()
        }
    }
}

/// The welcome screen on the first start, then Home with the scan over it.
struct RootView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        @Bindable var model = model
        Group {
            if model.settings.welcomeSeen {
                HomeView()
            } else {
                WelcomeView()
            }
        }
        .fullScreenCover(item: $model.flow) { flow in
            ScanFlowView(flow: flow)
        }
        // A quick action of the icon, or Shortcuts (spec/fast.md); also the one that started the app.
        .onChange(of: WaysIn.shared.pending, initial: true) { _, way in
            guard let way else { return }
            WaysIn.shared.pending = nil
            model.open(way)
        }
        .alert("The camera is not available here.", isPresented: $model.cameraMissing) {
            Button("Import photos") { model.importPhotos() }
            Button("OK", role: .cancel) {}
        } message: {
            Text("Import photos you already took instead.")
        }
    }
}
