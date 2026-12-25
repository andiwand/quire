import SwiftUI

/// Adjust corners: four round handles on the photo, a loupe while one is dragged. Always dark.
struct CornersView: View {
    var source: URL
    var detected: Quad?
    var onDone: (Quad?) -> Void
    @State private var quad: Quad
    @State private var photo: CGImage?
    @State private var dragging: Int?
    @Environment(\.dismiss) private var dismiss

    init(source: URL, quad: Quad?, detected: Quad?, onDone: @escaping (Quad?) -> Void) {
        self.source = source
        self.detected = detected
        self.onDone = onDone
        _quad = State(initialValue: quad ?? .whole)
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button("Cancel") { dismiss() }.foregroundStyle(.white)
                Spacer()
                Text("Adjust corners").font(.headline).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7)
                Spacer()
                Button("Done") {
                    onDone(quad == .whole ? nil : quad)
                    dismiss()
                }
                .fontWeight(.semibold)
                .foregroundStyle(Color.teal)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .lineLimit(1)
            // The photo needs the room; the bar keeps its size at the largest text sizes.
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            GeometryReader { space in
                if let photo { editor(photo, in: space.size) }
            }
            .padding(24)
            HStack(spacing: 10) {
                pill("Whole photo", symbol: "crop") { withAnimation(.snappy) { quad = .whole } }
                pill("Reset", symbol: "arrow.counterclockwise") { withAnimation(.snappy) { quad = detected ?? .whole } }
            }
            .padding(.bottom, 12)
            .lineLimit(1)
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
        }
        .background(Color.darkGround.ignoresSafeArea())
        .preferredColorScheme(.dark)
        .tint(Color.teal)
        .task {
            let url = source
            photo = await Task.detached(priority: .userInitiated) { PageImaging.load(url, maxSide: 2048) }.value
        }
        #if DEBUG
            .screenshotReady(for: .corners)
        #endif
    }

    private func editor(_ photo: CGImage, in space: CGSize) -> some View {
        let aspect = CGFloat(photo.width) / CGFloat(photo.height)
        let size = space.width / space.height > aspect
            ? CGSize(width: space.height * aspect, height: space.height)
            : CGSize(width: space.width, height: space.width / aspect)
        let origin = CGPoint(x: (space.width - size.width) / 2, y: (space.height - size.height) / 2)
        func place(_ p: CGPoint) -> CGPoint { CGPoint(x: origin.x + p.x * size.width, y: origin.y + p.y * size.height) }
        let points = quad.points.map(place)
        return ZStack(alignment: .topLeading) {
            Image(decorative: photo, scale: 1)
                .resizable()
                .frame(width: size.width, height: size.height)
                .offset(x: origin.x, y: origin.y)
            Path { path in path.addLines(points); path.closeSubpath() }
                .fill(Color.teal.opacity(0.14))
            Path { path in path.addLines(points); path.closeSubpath() }
                .stroke(Color(red: 0.25, green: 0.82, blue: 0.75), lineWidth: 2)
            ForEach(0..<4, id: \.self) { corner in
                Circle()
                    .fill(Color.white)
                    .overlay(Circle().stroke(Color.teal, lineWidth: 3))
                    .frame(width: dragging == corner ? 30 : 24, height: dragging == corner ? 30 : 24)
                    .shadow(color: .black.opacity(0.3), radius: 3)
                    .frame(width: 48, height: 48)
                    .contentShape(Circle())
                    .position(points[corner])
                    .gesture(
                        DragGesture(minimumDistance: 0)
                            .onChanged { value in
                                dragging = corner
                                quad.points[corner] = CGPoint(
                                    x: min(max((value.location.x - origin.x) / size.width, 0), 1),
                                    y: min(max((value.location.y - origin.y) / size.height, 0), 1))
                            }
                            .onEnded { _ in dragging = nil }
                    )
                    .accessibilityLabel(Text(cornerName(corner)))
                    .accessibilityValue(Text(position(quad.points[corner])))
                    .accessibilityAction(named: Text("Move up")) { nudge(corner, x: 0, y: -1) }
                    .accessibilityAction(named: Text("Move down")) { nudge(corner, x: 0, y: 1) }
                    .accessibilityAction(named: Text("Move left")) { nudge(corner, x: -1, y: 0) }
                    .accessibilityAction(named: Text("Move right")) { nudge(corner, x: 1, y: 0) }
            }
            if let dragging {
                loupe(photo, at: quad.points[dragging], size: size)
                    // Away from the finger: the opposite top corner.
                    .position(x: quad.points[dragging].x < 0.5 ? space.width - 64 : 64, y: 64)
            }
        }
        .frame(width: space.width, height: space.height)
    }

    /// The photo twice as large under the finger, in a circle.
    private func loupe(_ photo: CGImage, at point: CGPoint, size: CGSize) -> some View {
        let diameter: CGFloat = 112
        let zoom: CGFloat = 2.5
        return Image(decorative: photo, scale: 1)
            .resizable()
            .frame(width: size.width * zoom, height: size.height * zoom)
            .offset(x: diameter / 2 - point.x * size.width * zoom, y: diameter / 2 - point.y * size.height * zoom)
            .frame(width: diameter, height: diameter, alignment: .topLeading)
            // Beyond the photo: black, not the picture behind the loupe.
            .background(Color.black)
            .clipShape(Circle())
            .overlay {
                Image(systemName: "plus").font(.system(size: 14, weight: .light)).foregroundStyle(Color.teal)
            }
            .overlay(Circle().stroke(Color.white, lineWidth: 3))
            .shadow(color: .black.opacity(0.4), radius: 8)
            .allowsHitTesting(false)
    }

    /// VoiceOver cannot drag: each action moves the corner by 2 % of the photo.
    private func nudge(_ corner: Int, x: CGFloat, y: CGFloat) {
        let point = quad.points[corner]
        quad.points[corner] = CGPoint(x: min(max(point.x + x * 0.02, 0), 1), y: min(max(point.y + y * 0.02, 0), 1))
        AccessibilityNotification.Announcement(position(quad.points[corner])).post()
    }

    /// "40 % from the left, 12 % from the top".
    private func position(_ point: CGPoint) -> String {
        String(localized: "\(Int((point.x * 100).rounded())) % from the left, \(Int((point.y * 100).rounded())) % from the top")
    }

    private func cornerName(_ corner: Int) -> LocalizedStringKey {
        ["Top left corner", "Top right corner", "Bottom right corner", "Bottom left corner"][corner]
    }

    private func pill(_ title: LocalizedStringKey, symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(Color.white.opacity(0.14), in: Capsule())
                .frame(minHeight: 44)
                .contentShape(Capsule())
        }
        .accessibilityShowsLargeContentViewer { Label(title, systemImage: symbol) }
    }
}
