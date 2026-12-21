import FileProvider
import SwiftUI

@main
struct EspaceDocApp: App {
    @State private var registrationMessage = "Initialisation du fournisseur de fichiers..."

    var body: some Scene {
        WindowGroup {
            ContentView(registrationMessage: registrationMessage)
                .task {
                    await registerFileProviderDomain()
                }
        }
    }

    @MainActor
    private func registerFileProviderDomain() async {
        let domain = NSFileProviderDomain(
            identifier: NSFileProviderDomainIdentifier("EspaceDoc"),
            displayName: "Espace documentaire"
        )

        do {
            try await NSFileProviderManager.add(domain)
            registrationMessage = "Le fournisseur de fichiers est enregistré. Le stockage distant sera connecté dans une prochaine étape."
        } catch {
            registrationMessage = "État du fournisseur de fichiers : \(error.localizedDescription)"
        }
    }
}
