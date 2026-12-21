import SwiftUI

/// Saved: the check pops, and the screen says where the file went, or that it waits.
struct SavedView: View {
    @Environment(AppModel.self) private var model
    var flow: Flow
    var outcome: SaveOutcome
    @State private var popped = false
    @State private var sharing = false

    var body: some View {
        VStack(spacing: 0) {
            Spacer()
            Image(systemName: "checkmark")
                .font(.system(size: 44, weight: .semibold))
                .foregroundStyle(Color.onTeal)
                .frame(width: 112, height: 112)
                .background(Color.teal, in: RoundedRectangle(cornerRadius: 30, style: .continuous))
                .shadow(color: Color.teal.opacity(0.3), radius: 18, y: 8)
                .scaleEffect(popped ? 1 : 0.4)
                .opacity(popped ? 1 : 0)
            Text(title)
                .font(.largeTitleSoft)
                .foregroundStyle(Color.ink)
                .padding(.top, 22)
            Text(subtitle)
                .font(.subheadline)
                .foregroundStyle(waiting ? Color.amberInk : Color.secondaryInk)
                .multilineTextAlignment(.center)
                .padding(.top, 4)
            if let file {
                HStack(spacing: 14) {
                    PaperIcon()
                    VStack(alignment: .leading, spacing: 2) {
                        Text(file.name).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink).lineLimit(1)
                        Text("\(pagesText(file.pages)) · \(file.bytes.formatted(.byteCount(style: .file))) · searchable")
                            .font(.caption)
                            .foregroundStyle(Color.secondaryInk)
                    }
                    Spacer(minLength: 0)
                }
                .padding(14)
                .background(Color.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .padding(.top, 28)
            }
            Spacer()
            VStack(spacing: 10) {
                if case .share = outcome {
                    Button { sharing = true } label: { Label("Share…", systemImage: "square.and.arrow.up") }
                        .buttonStyle(PrimaryButtonStyle())
                }
                Button {
                    model.flow = Flow(draft: model.newDraft(), camera: VisionKitCamera.isAvailable ? .add : nil,
                        picking: !VisionKitCamera.isAvailable)
                    flow.draft.discard()
                } label: {
                    Label("Scan another", systemImage: "viewfinder")
                }
                .buttonStyle(PrimaryButtonStyle())
                Button("Done") { model.closeFlow() }
                    .buttonStyle(SecondaryButtonStyle())
            }
        }
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
        .frame(maxWidth: 480)
        .frame(maxWidth: .infinity)
        .background(Color.ground)
        .toolbar(.hidden, for: .navigationBar)
        .sensoryFeedback(.success, trigger: popped)
        .onAppear {
            withAnimation(.spring(response: 0.45, dampingFraction: 0.55)) { popped = true }
            if case .share = outcome { sharing = true }
        }
        .sheet(isPresented: $sharing) {
            if case .share(_, let url) = outcome {
                ShareSheet(items: [url]).presentationDetents([.medium, .large])
            }
        }
    }

    private var waiting: Bool {
        if case .waiting = outcome { return true }
        return false
    }

    private var file: SaveOutcome.File? {
        switch outcome {
        case .saved(let file, _), .waiting(let file, _), .share(let file, _): file
        case .failed: nil
        }
    }

    private var title: String {
        switch outcome {
        case .share: String(localized: "Ready to share")
        default: String(localized: "Saved")
        }
    }

    private var subtitle: String {
        switch outcome {
        case .saved(_, let place): String(localized: "to \(place)")
        case .waiting(_, let place): String(localized: "Waiting for \(place)")
        case .share: String(localized: "Choose an app to send the PDF to.")
        case .failed(let message): message
        }
    }
}
