import Foundation

struct ImportedRcloneConfig: Equatable {
    let remoteNames: [String]
    let selectedRemoteName: String
    let selectedBackend: String
}

enum ConfigStoreError: LocalizedError {
    case appGroupUnavailable
    case invalidConfig
    case missingFusion
    case invalidFusionBackend

    var errorDescription: String? {
        switch self {
        case .appGroupUnavailable:
            return "Le stockage partagé iOS est indisponible."
        case .invalidConfig:
            return "Ce fichier ne ressemble pas à une configuration rclone valide."
        case .missingFusion:
            return "Le remote [fusion] est introuvable dans ce fichier rclone.conf."
        case .invalidFusionBackend:
            return "Le remote [fusion] existe, mais son backend n'est pas union."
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

    func loadImportedConfig() throws -> ImportedRcloneConfig? {
        guard let url = configURL,
              FileManager.default.fileExists(atPath: url.path) else {
            return nil
        }

        let data = try Data(contentsOf: url)
        guard let contents = String(data: data, encoding: .utf8) else {
            throw ConfigStoreError.invalidConfig
        }

        return try Self.inspect(contents)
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
        var remoteTypes: [String: String] = [:]
        var remoteNames: [String] = []

        for rawLine in contents.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespaces)

            if line.isEmpty || line.hasPrefix("#") || line.hasPrefix(";") {
                continue
            }

            if line.hasPrefix("[") && line.hasSuffix("]") && line.count > 2 {
                let name = String(line.dropFirst().dropLast())
                currentRemote = name
                remoteNames.append(name)
                continue
            }

            guard let currentRemote,
                  let separator = line.firstIndex(of: "=") else {
                continue
            }

            let key = line[..<separator].trimmingCharacters(in: .whitespaces).lowercased()
            let value = line[line.index(after: separator)...]
                .trimmingCharacters(in: .whitespaces)
                .lowercased()

            if key == "type" {
                remoteTypes[currentRemote.lowercased()] = value
            }
        }

        guard !remoteNames.isEmpty else {
            throw ConfigStoreError.invalidConfig
        }

        guard let fusionName = remoteNames.first(where: { $0.lowercased() == "fusion" }) else {
            throw ConfigStoreError.missingFusion
        }

        guard remoteTypes[fusionName.lowercased()] == "union" else {
            throw ConfigStoreError.invalidFusionBackend
        }

        return ImportedRcloneConfig(
            remoteNames: remoteNames,
            selectedRemoteName: fusionName,
            selectedBackend: "union"
        )
    }
}
