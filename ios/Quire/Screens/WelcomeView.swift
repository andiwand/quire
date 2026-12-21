import SwiftUI

/// The first start: what the app does, and one button. No permission is asked here; the system
/// asks for the camera when it opens the first time.
struct WelcomeView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        // The text scrolls at the largest text sizes; the button stays at the bottom.
        GeometryReader { space in
            ScrollView {
                promises.frame(minHeight: space.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollIndicators(.hidden)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 0) {
                Button("Start scanning") {
                    model.settings.welcomeSeen = true
                    model.scan()
                }
                .buttonStyle(PrimaryButtonStyle())
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 12)
            .frame(maxWidth: 480)
            .frame(maxWidth: .infinity)
            .background(Color.ground)
        }
        .background(Color.ground)
    }

    private var promises: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 24)
            Image("Logo")
                .resizable()
                .frame(width: 96, height: 96)
                .shadow(color: Color.teal.opacity(0.3), radius: 24, y: 8)
                .accessibilityHidden(true)
            Text("Paper in.\nPDF out.")
                .font(.largeTitleSoft)
                .multilineTextAlignment(.center)
                .foregroundStyle(Color.ink)
                .padding(.top, 24)
            Text("Scanned, read and named on this phone.")
                .font(.subheadline)
                .foregroundStyle(Color.secondaryInk)
                .multilineTextAlignment(.center)
                .padding(.top, 10)
            Card {
                promise("doc.viewfinder", "Finds the page", "Straightens it and cleans it up by itself.")
                RowDivider(inset: 60)
                promise("text.viewfinder", "Reads the text", "On this phone, so the PDF can be searched.")
                RowDivider(inset: 60)
                promise("externaldrive", "Saves where you choose", "This phone, Nextcloud, ownCloud or any WebDAV folder.")
            }
            .padding(.top, 28)
            Text("No account, no tracking · Open source")
                .font(.caption)
                .foregroundStyle(Color.secondaryInk)
                .multilineTextAlignment(.center)
                .padding(.top, 16)
            Spacer(minLength: 24)
        }
        .padding(.horizontal, 20)
        .frame(maxWidth: 480)
        .frame(maxWidth: .infinity)
    }

    private func promise(_ symbol: String, _ title: LocalizedStringKey, _ detail: LocalizedStringKey) -> some View {
        HStack(spacing: 14) {
            IconWell(symbol: symbol)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Color.ink)
                Text(detail).font(.footnote).foregroundStyle(Color.secondaryInk)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }
}
