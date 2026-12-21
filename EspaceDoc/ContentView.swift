import SwiftUI

struct ContentView: View {
    let registrationMessage: String

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Image(systemName: "externaldrive")
                    .font(.system(size: 44))
                    .foregroundStyle(.secondary)

                Text("Espace documentaire")
                    .font(.title2)
                    .fontWeight(.semibold)

                Text(registrationMessage)
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.secondary)
            }
            .padding()
            .navigationTitle("Espace documentaire")
        }
    }
}

#Preview {
    ContentView(registrationMessage: "Aperçu")
}
