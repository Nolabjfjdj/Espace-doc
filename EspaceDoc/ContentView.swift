import SwiftUI

struct ContentView: View {
    var body: some View {
        NavigationStack {
            ContentUnavailableView(
                "Espace documentaire",
                systemImage: "externaldrive",
                description: Text("La connexion au stockage sera disponible dans une prochaine étape.")
            )
            .navigationTitle("Espace documentaire")
        }
    }
}

#Preview {
    ContentView()
}
