import SwiftUI
import UniformTypeIdentifiers

struct ContentView: View {
    var registrationMessage: String = ""

    @State private var showingImporter = false
    @State private var statusMessage = "Importe le fichier rclone.conf de ton PC pour préparer la connexion."
    @State private var importedConfig: ImportedRcloneConfig?
    @State private var isImporting = false
    @State private var showingDeleteConfirmation = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 20) {
                Image(systemName: importedConfig == nil ? "externaldrive" : "checkmark.icloud")
                    .font(.system(size: 48))
                    .foregroundStyle(importedConfig == nil ? Color.secondary : Color.green)

                Text("Espace documentaire")
                    .font(.title2)
                    .fontWeight(.semibold)

                Text(statusMessage)
                    .multilineTextAlignment(.center)
                    .foregroundStyle(.secondary)

                if !registrationMessage.isEmpty {
                    Text(registrationMessage)
                        .font(.footnote)
                        .multilineTextAlignment(.center)
                        .foregroundStyle(.secondary)
                }

                if let config = importedConfig {
                    VStack(alignment: .leading, spacing: 8) {
                        Label("Configuration importée", systemImage: "checkmark.circle.fill")
                            .font(.headline)
                        Text("\(config.remoteNames.count) remote(s) détecté(s)")
                            .font(.subheadline)
                        Text(config.remoteNames.joined(separator: ", "))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        Label("Backend MEGA détecté", systemImage: "checkmark")
                            .font(.caption)
                        Label("Backend crypt détecté", systemImage: "checkmark")
                            .font(.caption)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding()
                    .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))

                    Button("Supprimer la configuration", role: .destructive) {
                        showingDeleteConfirmation = true
                    }
                    .confirmationDialog(
                        "Supprimer le fichier rclone.conf importé ?",
                        isPresented: $showingDeleteConfirmation,
                        titleVisibility: .visible
                    ) {
                        Button("Supprimer", role: .destructive) {
                            deleteConfig()
                        }
                    }
                }

                Button {
                    showingImporter = true
                } label: {
                    Label(
                        importedConfig == nil ? "Importer rclone.conf" : "Remplacer rclone.conf",
                        systemImage: "folder"
                    )
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(isImporting)
                .fileImporter(
                    isPresented: $showingImporter,
                    allowedContentTypes: [.data],
                    allowsMultipleSelection: false,
                    onCompletion: handleImport
                )

                Text("Le fichier est conservé dans le conteneur partagé protégé d’iOS. Il n’est jamais envoyé à un serveur.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)

                Spacer(minLength: 0)
            }
            .padding()
            .navigationTitle("Espace documentaire")
            .onAppear(perform: refreshStatus)
        }
    }

    private func handleImport(_ result: Result<[URL], Error>) {
        switch result {
        case .success(let urls):
            guard let url = urls.first else { return }
            isImporting = true
            do {
                let config = try ConfigStore.shared.importConfig(from: url)
                importedConfig = config
                statusMessage = "Import réussi. La configuration MEGA et crypt a été détectée."
            } catch {
                statusMessage = error.localizedDescription
            }
            isImporting = false
        case .failure(let error):
            statusMessage = error.localizedDescription
        }
    }

    private func refreshStatus() {
        if ConfigStore.shared.hasImportedConfig {
            statusMessage = "Une configuration rclone.conf est déjà importée sur cet appareil."
        }
    }

    private func deleteConfig() {
        do {
            try ConfigStore.shared.removeConfig()
            importedConfig = nil
            statusMessage = "Configuration supprimée."
        } catch {
            statusMessage = error.localizedDescription
        }
    }
}

#Preview {
    ContentView()
}
