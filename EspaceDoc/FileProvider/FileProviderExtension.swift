import FileProvider
import Foundation
import UniformTypeIdentifiers

final class FileProviderExtension: NSFileProviderExtension {
    override func enumerator(for containerItemIdentifier: NSFileProviderItemIdentifier) throws -> NSFileProviderEnumerator {
        FileProviderEnumerator()
    }

    override func item(for identifier: NSFileProviderItemIdentifier) throws -> NSFileProviderItem {
        if identifier == .rootContainer {
            return FileProviderItem(
                identifier: .rootContainer,
                parentIdentifier: .rootContainer,
                filename: "Espace documentaire",
                isDirectory: true
            )
        }

        throw NSFileProviderError(.noSuchItem)
    }

    override func urlForItem(withPersistentIdentifier identifier: NSFileProviderItemIdentifier) -> URL? {
        nil
    }
}

private final class FileProviderItem: NSObject, NSFileProviderItem {
    let itemIdentifier: NSFileProviderItemIdentifier
    let parentItemIdentifier: NSFileProviderItemIdentifier
    let filename: String
    let typeIdentifier: String
    let capabilities: NSFileProviderItemCapabilities
    let contentType: UTType

    init(
        identifier: NSFileProviderItemIdentifier,
        parentIdentifier: NSFileProviderItemIdentifier,
        filename: String,
        isDirectory: Bool
    ) {
        itemIdentifier = identifier
        parentItemIdentifier = parentIdentifier
        self.filename = filename
        typeIdentifier = isDirectory ? "public.folder" : "public.data"
        contentType = isDirectory ? .folder : .data
        capabilities = isDirectory
            ? [.allowsReading, .allowsContentEnumerating]
            : [.allowsReading]
        super.init()
    }
}

private final class FileProviderEnumerator: NSObject, NSFileProviderEnumerator {
    private let syncAnchor = NSFileProviderSyncAnchor(Data([0]))

    func enumerateItems(for observer: NSFileProviderEnumerationObserver, startingAt page: NSFileProviderPage) {
        observer.finishEnumerating(upTo: nil)
    }

    func enumerateChanges(for observer: NSFileProviderChangeObserver, from syncAnchor: NSFileProviderSyncAnchor) {
        observer.finishEnumeratingChanges(upTo: self.syncAnchor, moreComing: false)
    }

    func currentSyncAnchor(completionHandler: @escaping (NSFileProviderSyncAnchor?) -> Void) {
        completionHandler(syncAnchor)
    }

    func invalidate() {}
}
