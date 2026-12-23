package fr.nolabjfjdj.espacedoc

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import fr.nolabjfjdj.espacedoc.gomobile.Gomobile
import java.io.File

class CloudDownloadManager(private val context: Context) {
    fun downloadAndOpen(
        remoteName: String,
        remotePath: String,
        entry: CloudEntry,
        aclManifest: WindowsAclManifest?
    ) {
        require(!entry.isDirectory) { "Impossible de télécharger un dossier directement." }
        val relativePath = listOf(remotePath, entry.name).filter { it.isNotBlank() }.joinToString("/")
        if (aclManifest != null && !windowsAclAllowsRead("/$relativePath", false, aclManifest)) {
            throw SecurityException("Accès refusé par les permissions Windows de ce fichier.")
        }
        val segments = relativePath.split('/').filter { it.isNotBlank() }
        require(segments.isNotEmpty() && segments.none { it == "." || it == ".." }) {
            "Chemin distant invalide."
        }
        val safeRemote = remoteName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val destination = File(context.cacheDir, "cloud-cache/$safeRemote/${segments.joinToString("/")}")
        if (!destination.exists()) {
            val response = Gomobile.rcloneDownloadFile("$remoteName:", relativePath, destination.absolutePath)
            if (response.status != 200L) {
                throw IllegalStateException("Téléchargement impossible : ${response.output}")
            }
        }
        val extension = destination.extension.lowercase()
        val mimeType = entry.mimeType.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            destination
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
