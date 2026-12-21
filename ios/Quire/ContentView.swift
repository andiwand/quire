import SwiftUI

/// The first screen. A placeholder until the scanner exists (PLAN.md, Next 2).
struct ContentView: View {
    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "doc.viewfinder")
                .font(.system(size: 56))
            Text("Open Scanner")
                .font(.title)
            Text(DocumentName.make(date: .now))
                .foregroundStyle(.secondary)
        }
        .padding()
    }
}

#Preview {
    ContentView()
}
