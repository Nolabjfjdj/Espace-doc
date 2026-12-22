import Foundation

struct ImportedRcloneConfig: Equatable {
    let remoteNames: [String]
    let hasMegaBackend: Bool
    let hasCryptBackend: Bool
}

enum ConfigStoreError: LocalizedError {
    case appGroupUnavailable
    case invalidConfig
    case missingMega
    case missingCrypt

    var errorDescription: String? {
        switch self {
        case .appGroupUnavailable:
            return "Le stockage partagé iOS est indisponible."
        case .invalidConfig:
            return "Ce fichier ne ressemble pas à une configuration rclone valide."
        case .missingMega:
            return "Aucun remote MEGA n'a été trouvé dans ce fichier."
        case .missingCrypt:
            return "Aucun remote crypt n'a été trouvé dans ce fichier."
        }
    }
}

final class ConfigStore {
    static let shared = ConfigStore()
    static let appGroupIdentifier = "group.fr.nolabjfjdj.espacedoc"
    private let fileName = "rclone.conf"

    private init() {}

    private var sharedDirectory: URL? {
        FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: Self.appGroupIdentifier
        )
    }

    var configURL: URL? {
        sharedDirectory?.appendingPathComponent(fileName)
    }

    var hasImportedConfig: Bool {
        guard let url = configURL else { return false }
        return FileManager.default.fileExists(atPath: url.path)
    }

    func importConfig(from sourceURL: URL) throws -> ImportedRcloneConfig {
        let hasAccess = sourceURL.startAccessingSecurityScopedResource()
        defer {
            if hasAccess {
                sourceURL.stopAccessingSecurityScopedResource()
            }
        }

        let data = try Data(contentsOf: sourceURL)
        guard let contents = String(data: data, encoding: .utf8) else {
            throw ConfigStoreError.invalidConfig
        }

        let parsed = try Self.inspect(contents)
        guard parsed.hasMegaBackend else {
            throw ConfigStoreError.missingMega
        }
        guard parsed.hasCryptBackend else {
            throw ConfigStoreError.missingCrypt
        }
        guard let destination = configURL else {
            throw ConfigStoreError.appGroupUnavailable
        }

        try FileManager.default.createDirectory(
            at: destination.deletingLastPathComponent(),
            withIntermediateDirectories: true
        )
        try data.write(
            to: destination,
            options: [.atomic, .completeFileProtectionUnlessOpen]
        )

        return parsed
    }

    func removeConfig() throws {
        guard let url = configURL else {
            throw ConfigStoreError.appGroupUnavailable
        }
        if FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.removeItem(at: url)
        }
    }

    private static func inspect(_ contents: String) throws -> ImportedRcloneConfig {
        var currentRemote: String?
        var remoteNames: [String] = []
        var backends = Set<String>()

        for rawLine in contents.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespaces)
            if line.hasPrefix("[") && line.hasSuffix("]") && line.count > 2 {
                let name = String(line.dropFirst().dropLast())
                currentRemote = name
                remoteNames.append(name)
                continue
            }

            guard currentRemote != nil,
                  let separator = line.firstIndex(of: "=") else {
                continue
            }

            let key = line[..<separator].trimmingCharacters(in: .whitespaces)
            let value = line[line.index(after: separator)...]
                .trimmingCharacters(in: .whitespaces)
                .lowercased()

            if key == "type" {
                backends.insert(value)
            }
        }

        guard !remoteNames.isEmpty else {
            throw ConfigStoreError.invalidConfig
        }

        return ImportedRcloneConfig(
            remoteNames: remoteNames,
            hasMegaBackend: backends.contains("mega"),
            hasCryptBackend: backends.contains("crypt")
        )
    }
}
