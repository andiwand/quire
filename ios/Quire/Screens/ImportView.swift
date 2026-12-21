import SwiftUI

/// Import: the picked photos, each with its page found and outlined, or kept as it is.
struct ImportView: View {
    @Environment(AppModel.self) private var model
    @Bindable var flow: Flow
    var batch: ImportBatch

    private let columns = [GridItem(.adaptive(minimum: 150, maximum: 240), spacing: 14)]

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    FlowTopBar(back: back) {
                        Button { flow.picking = true } label: {
                            Label("More", systemImage: "plus")
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(Color.ink)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Color.card, in: Capsule())
                        }
                    }
                    Text(foundText)
                        .font(.largeTitleSoft)
                        .foregroundStyle(Color.ink)
                        .padding(.top, 14)
                    Text(photosText)
                        .font(.subheadline)
                        .foregroundStyle(Color.secondaryInk)
                    LazyVGrid(columns: columns, spacing: 14) {
                        ForEach(batch.photos) { photo in tile(photo) }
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
        #if DEBUG
            .screenshotReady(for: .importing)
        #endif
    }

    private var foundText: String {
        batch.found == 1 ? String(localized: "1 page found") : String(localized: "\(batch.found) pages found")
    }

    private var photosText: String {
        let count = batch.photos.count + batch.loading
        return count == 1 ? String(localized: "in 1 photo") : String(localized: "in \(count) photos")
    }

    private var addText: String {
        batch.photos.count == 1 ? String(localized: "Add 1 page") : String(localized: "Add \(batch.photos.count) pages")
    }

    private func tile(_ photo: ImportBatch.Photo) -> some View {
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
                .overlay(alignment: .bottomLeading) { badge(found: photo.found) }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(photo.found ? "Page found" : "Kept as is"))
    }

    private func badge(found: Bool) -> some View {
        HStack(spacing: 4) {
            if found { Image(systemName: "checkmark") }
            Text(found ? "Page found" : "Kept as is")
        }
        .font(.caption2.weight(.bold))
        .foregroundStyle(found ? Color.teal : Color.white)
        .padding(.horizontal, 9)
        .padding(.vertical, 5)
        .background(found ? Color.white : Color.black.opacity(0.6), in: Capsule())
        .environment(\.colorScheme, .light)
        .padding(8)
    }

    private func add() {
        flow.draft.pages.append(contentsOf: batch.photos.map(\.page))
        flow.draft.readText()
        flow.importing = nil
    }

    private func back() {
        flow.importing = nil
        if flow.draft.pages.isEmpty { model.closeFlow() }
    }
}
