import SwiftUI

/// Saved: the check pops, and the screen says where the file went, or that it waits.
struct SavedView: View {
    @Environment(AppModel.self) private var model
    var flow: Flow
    var outcome: SaveOutcome
    @State private var popped = false
    @State private var sharing = false
    @State private var preview: URL?

    var body: some View {
        // At the largest text sizes the screen scrolls; else the buttons sit at the bottom.
        GeometryReader { space in
            ScrollView {
                content.frame(minHeight: space.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollIndicators(.hidden)
        }
        .background(Color.ground)
        .toolbar(.hidden, for: .navigationBar)
        .sensoryFeedback(refused ? .warning : .success, trigger: popped)
        .quickLookPreview($preview)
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

    private var content: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 24)
            Image(systemName: refused ? "key" : "checkmark")
                .font(.system(size: 44, weight: .semibold))
                .foregroundStyle(refused ? Color.amberInk : Color.onTeal)
                .frame(width: 112, height: 112)
                // The shadow is the square's, not the symbol's.
                .background {
                    RoundedRectangle(cornerRadius: 30, style: .continuous)
                        .fill(refused ? Color.amberGround : Color.teal)
                        .shadow(color: Color.teal.opacity(refused ? 0 : 0.3), radius: 18, y: 8)
                }
                .scaleEffect(popped ? 1 : 0.4)
                .opacity(popped ? 1 : 0)
                .accessibilityHidden(true)
            Text(title)
                .font(.largeTitleSoft)
                .foregroundStyle(Color.ink)
                .multilineTextAlignment(.center)
                .padding(.top, 22)
            Text(subtitle)
                .font(.subheadline)
                .foregroundStyle(waiting || refused ? Color.amberInk : Color.secondaryInk)
                .multilineTextAlignment(.center)
                .padding(.top, 4)
            if let file {
                Button {
                    preview = file.url
                } label: {
                    HStack(spacing: 14) {
                        PaperIcon()
                        VStack(alignment: .leading, spacing: 2) {
                            Text(file.name).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink)
                                .multilineTextAlignment(.leading)
                            Text(file.searchable
                                ? "\(pagesText(file.pages)) · \(file.bytes.formatted(.byteCount(style: .file))) · searchable"
                                : "\(pagesText(file.pages)) · \(file.bytes.formatted(.byteCount(style: .file)))")
                                .font(.caption)
                                .foregroundStyle(Color.secondaryInk)
                        }
                        Spacer(minLength: 0)
                        if file.url != nil {
                            Image(systemName: "eye").font(.footnote.weight(.semibold)).foregroundStyle(Color.teal)
                                .accessibilityHidden(true)
                        }
                    }
                    .padding(14)
                    .background(Color.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .allowsHitTesting(file.url != nil)
                .accessibilityHint(Text("Opens the PDF"))
                .padding(.top, 28)
            }
            Spacer(minLength: 28)
            VStack(spacing: 10) {
                if case .share = outcome {
                    Button { sharing = true } label: { Label("Share…", systemImage: "square.and.arrow.up") }
                        .buttonStyle(PrimaryButtonStyle())
                } else if case .refused(_, _, let id) = outcome {
                    Button {
                        model.closeFlow()
                        model.showPlace(id)
                    } label: {
                        Label("Change the password", systemImage: "key")
                    }
                    .buttonStyle(PrimaryButtonStyle())
                }
                // Beside Change the password, Scan another is not the main step.
                if refused {
                    scanAnother.buttonStyle(SecondaryButtonStyle())
                } else {
                    scanAnother.buttonStyle(PrimaryButtonStyle())
                }
                Button("Done") { model.closeFlow() }
                    .buttonStyle(SecondaryButtonStyle())
            }
        }
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
        .frame(maxWidth: 480)
        .frame(maxWidth: .infinity)
    }

    private var scanAnother: some View {
        Button {
            model.flow = Flow(draft: model.newDraft(), camera: VisionKitCamera.isAvailable ? .add : nil,
                picking: !VisionKitCamera.isAvailable)
            flow.draft.discard()
        } label: {
            Label("Scan another", systemImage: "viewfinder")
        }
    }

    private var waiting: Bool {
        if case .waiting = outcome { return true }
        return false
    }

    private var refused: Bool {
        if case .refused = outcome { return true }
        return false
    }

    private var file: SaveOutcome.File? {
        switch outcome {
        case .saved(let file, _), .waiting(let file, _), .share(let file, _), .refused(let file, _, _): file
        case .failed: nil
        }
    }

    private var title: String {
        switch outcome {
        case .share: String(localized: "Ready to share")
        case .refused: String(localized: "Not uploaded yet")
        default: String(localized: "Saved")
        }
    }

    private var subtitle: String {
        switch outcome {
        case .saved(_, let place): String(localized: "to \(place)")
        case .waiting(_, let place): String(localized: "Waiting for \(place)")
        case .refused(_, let place, _):
            String(localized: "\(place) did not accept the password. The scan waits on this phone until you change it.")
        case .share: String(localized: "Choose an app to send the PDF to.")
        case .failed(let message): message
        }
    }
}
