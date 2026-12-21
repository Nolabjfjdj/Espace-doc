import SwiftUI

struct ContentView: View {
    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                Image(systemName: "externaldrive")
                    .font(.system(size: 44))
                    .foregroundStyle(.secondary)

                Text("Espace documentaire")
                    .font(.title2)
                    .fontWeight(.semibold)

                Text("La connexion au stockage sera disponible dans une prochaine étape.")
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.secondary)
            }
            .padding()
            .navigationTitle("Espace documentaire")
        }
    }
}

#Preview {
    ContentView()
}
