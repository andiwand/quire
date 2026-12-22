import SwiftUI

/// Import: the picked photos, each with its page found and outlined, or kept as it is.
struct ImportView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.horizontalSizeClass) private var sizeClass
    @Bindable var flow: Flow
    var batch: ImportBatch
    @State private var discarding = false

    /// 2 columns, 3 on a tablet, as on Pages.
    private var columns: [GridItem] {
        Array(repeating: GridItem(.flexible(), spacing: 14), count: sizeClass == .regular ? 3 : 2)
    }

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // Before the first page, going back closes the scan.
                    FlowTopBar(closes: flow.draft.pages.isEmpty, back: back) {
                        Menu {
                            Button("Photos", systemImage: "photo.on.rectangle") { flow.picking = true }
                            Button("Files", systemImage: "folder") { flow.filing = true }
                        } label: {
                            Label("More", systemImage: "plus")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(Color.ink)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Color.card, in: Capsule())
                                .frame(minHeight: 44)
                                .contentShape(Rectangle())
                        }
                        .menuStyle(.button)
                        .buttonStyle(.plain)
                        .accessibilityLabel(Text("More photos or files"))
                    }
                    Text(foundText)
                        .font(.largeTitleSoft)
                        .foregroundStyle(Color.ink)
                        .padding(.top, 14)
                    Text(photosText)
                        .font(.subheadline)
                        .foregroundStyle(Color.secondaryInk)
                    ForEach(batch.notices, id: \.self) { notice in
                        Label(notice, systemImage: "exclamationmark.circle")
                            .font(.footnote)
                            .foregroundStyle(Color.amberInk)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(Color.amberGround, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .padding(.top, 8)
                    }
                    if !batch.photos.isEmpty {
                        Label("Tap a photo to adjust its corners.", systemImage: "crop")
                            .font(.footnote)
                            .foregroundStyle(Color.secondaryInk)
                            .padding(.top, 6)
                    }
                    LazyVGrid(columns: columns, spacing: 14) {
                        ForEach(Array(batch.photos.enumerated()), id: \.element.id) { index, photo in
                            tile(photo, number: index + 1)
                        }
                        ForEach(0..<batch.loading, id: \.self) { _ in
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(Color.card)
                                .aspectRatio(0.75, contentMode: .fit)
                                .overlay(ProgressView())
                        }
                    }
                    .padding(.top, 18)
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 20)
                .centredColumn()
            }
            .scrollIndicators(.hidden)
            Button(addText) { add() }
                .buttonStyle(PrimaryButtonStyle())
                .disabled(batch.loading > 0 || batch.photos.isEmpty)
                .padding(.horizontal, 18)
                .padding(.bottom, 8)
                .frame(maxWidth: 480)
        }
        .background(Color.ground)
        .toolbar(.hidden, for: .navigationBar)
        .confirmationDialog("Discard these photos?", isPresented: $discarding, titleVisibility: .visible) {
            Button("Discard", role: .destructive) { leave() }
        } message: {
            Text("They are not added to the scan.")
        }
        #if DEBUG
            .screenshotReady(for: .importing)
        #endif
    }

    private var foundText: String {
        batch.found == 1 ? String(localized: "1 page found") : String(localized: "\(batch.found) pages found")
    }

    private var photosText: String {
        let pdfPages = batch.photos.filter(\.fromPDF).count
        let photos = batch.photos.count - pdfPages
        if pdfPages > 0 {
            return photos > 0 ? String(localized: "in photos and PDFs") : String(localized: "from PDFs")
        }
        let count = photos + batch.loading
        return count == 1 ? String(localized: "in 1 photo") : String(localized: "in \(count) photos")
    }

    private var addText: String {
        batch.photos.count == 1 ? String(localized: "Add 1 page") : String(localized: "Add \(batch.photos.count) pages")
    }

    private func tile(_ photo: ImportBatch.Photo, number: Int) -> some View {
        Button {
            flow.corners = .photo(photo.id)
        } label: {
            let whole = RenderRequest(
                geometry: PageGeometry(source: photo.page.source, quad: nil, rotation: 0), look: nil, keptWhole: true,
                maxSide: 700)
            PageImage(request: whole, contentMode: .fill)
                .overlay {
                    if let quad = photo.page.quad {
                        GeometryReader { space in
                            let points = quad.points.map { CGPoint(x: $0.x * space.size.width, y: $0.y * space.size.height) }
                            Path { path in path.addLines(points); path.closeSubpath() }
                                .fill(Color.teal.opacity(0.18))
                            Path { path in path.addLines(points); path.closeSubpath() }
                                .stroke(Color(red: 0.25, green: 0.82, blue: 0.75), lineWidth: 2)
                        }
                    }
                }
                .frame(maxWidth: .infinity)
                .aspectRatio(0.75, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(alignment: .bottomLeading) { badge(found: photo.found, pdf: photo.fromPDF) }
        }
        .buttonStyle(.plain)
        .overlay(alignment: .topTrailing) {
            Button { withAnimation(.snappy) { batch.remove(photo.id) } } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 26, height: 26)
                    .background(Color.black.opacity(0.6), in: Circle())
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHidden(true)
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(
            photo.fromPDF
                ? Text("Page \(number), from a PDF")
                : photo.found ? Text("Photo \(number), page found") : Text("Photo \(number), kept as is"))
        .accessibilityHint(Text("Adjusts the corners."))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { flow.corners = .photo(photo.id) }
        .accessibilityAction(named: Text("Remove")) { withAnimation(.snappy) { batch.remove(photo.id) } }
        .contextMenu {
            Button(role: .destructive) { withAnimation(.snappy) { batch.remove(photo.id) } } label: {
                Label("Remove", systemImage: "trash")
            }
        }
    }

    private func badge(found: Bool, pdf: Bool) -> some View {
        HStack(spacing: 4) {
            if pdf {
                Image(systemName: "doc")
                Text(verbatim: "PDF")
            } else {
                if found { Image(systemName: "checkmark") }
                Text(found ? "Page found" : "Kept as is")
            }
        }
        .font(.caption2.weight(.bold))
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .foregroundStyle(found ? Color.teal : Color.white)
        .padding(.horizontal, 9)
        .padding(.vertical, 5)
        .background(found ? Color.white : Color.black.opacity(0.6), in: Capsule())
        .environment(\.colorScheme, .light)
        .padding(8)
        // On the photo, it stays small; the label of the tile says it for VoiceOver.
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }

    private func add() {
        flow.draft.pages.append(contentsOf: batch.photos.map(\.page))
        flow.draft.pagesChanged()
        flow.importing = nil
    }

    /// Photos that would be lost ask first.
    private func back() {
        if batch.photos.isEmpty && batch.loading == 0 { leave() } else { discarding = true }
    }

    private func leave() {
        flow.importing = nil
        if flow.draft.pages.isEmpty { model.closeFlow() }
    }
}
