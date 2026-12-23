package fr.nolabjfjdj.espacedoc

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import fr.nolabjfjdj.espacedoc.gomobile.Gomobile
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

private data class SyncFile(val path: String, val uri: Uri?, val size: Long, val modified: Long, val mimeType: String)

class BidirectionalSync(private val context: Context) {
    fun synchronize(treeUri: Uri, remoteName: String, remoteRoot: String): String {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: error("Dossier local inaccessible.")
        if (!root.canRead() || !root.canWrite()) throw SecurityException("Le dossier local doit autoriser la lecture et l’écriture.")
        val acl = readAcl(remoteName)
        val local = linkedMapOf<String, SyncFile>()
        collectLocal(root, "", local)
        val cloud = linkedMapOf<String, SyncFile>()
        collectCloud(remoteName, remoteRoot.trim('/'), "", cloud, acl)
        val pairKey = (treeUri.toString() + "|" + remoteName + ":" + remoteRoot).hashCode().toString()
        val preferences = context.getSharedPreferences("sync_baselines", Context.MODE_PRIVATE)
        val baselineKey = "pair_$pairKey"
        val baseline = runCatching { JSONObject(preferences.getString(baselineKey, "{}") ?: "{}") }.getOrDefault(JSONObject())
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var skipped = 0
        val unresolvedConflicts = mutableSetOf<String>()

        (local.keys + cloud.keys).toSortedSet().forEach { path ->
            val l = local[path]
            val c = cloud[path]
            if (l == null && c != null) {
                if (download(remoteName, remoteRoot, c, root, acl)) downloaded++ else skipped++
                return@forEach
            }
            if (c == null && l != null) {
                if (upload(remoteName, remoteRoot, l, acl)) uploaded++ else skipped++
                return@forEach
            }
            if (l == null || c == null) return@forEach
            val old = baseline.optJSONObject(path)
            val localChanged = old == null || changed(l.size, l.modified, old.optLong("ls", -1), old.optLong("lm", -1))
            val cloudChanged = old == null || changed(c.size, c.modified, old.optLong("cs", -1), old.optLong("cm", -1))
            if (!localChanged && !cloudChanged) return@forEach
            val direction = when {
                localChanged && !cloudChanged -> "upload"
                cloudChanged && !localChanged -> "download"
                l.modified > 0 && c.modified > 0 && l.modified > c.modified + 2000 -> "upload"
                l.modified > 0 && c.modified > 0 && c.modified > l.modified + 2000 -> "download"
                else -> "conflict"
            }
            when (direction) {
                "upload" -> if (upload(remoteName, remoteRoot, l, acl)) uploaded++ else skipped++
                "download" -> if (download(remoteName, remoteRoot, c, root, acl)) downloaded++ else skipped++
                else -> {
                    conflicts++
                    unresolvedConflicts.add(path)
                }
            }
        }

        val refreshedLocal = linkedMapOf<String, SyncFile>()
        collectLocal(root, "", refreshedLocal)
        val refreshedCloud = linkedMapOf<String, SyncFile>()
        collectCloud(remoteName, remoteRoot.trim('/'), "", refreshedCloud, acl)
        val newBaseline = JSONObject()
        (refreshedLocal.keys intersect refreshedCloud.keys).filterNot { it in unresolvedConflicts }.forEach { path ->
            val l = refreshedLocal.getValue(path)
            val c = refreshedCloud.getValue(path)
            newBaseline.put(path, JSONObject().put("ls", l.size).put("lm", l.modified).put("cs", c.size).put("cm", c.modified))
        }
        preferences.edit().putString(baselineKey, newBaseline.toString()).apply()
        return "Synchronisation terminée : $uploaded envoyé(s), $downloaded reçu(s), $conflicts conflit(s), $skipped ignoré(s). Aucune suppression propagée."
    }

    private fun changed(size: Long, modified: Long, oldSize: Long, oldModified: Long): Boolean {
        if (oldSize < 0) return true
        if (oldModified <= 0 || modified <= 0) return size != oldSize
        return size != oldSize || kotlin.math.abs(modified - oldModified) > 2000
    }

    private fun collectLocal(folder: DocumentFile, prefix: String, result: MutableMap<String, SyncFile>) {
        folder.listFiles().forEach { child ->
            val name = child.name ?: return@forEach
            require(name != "." && name != ".." && !name.contains('/')) { "Nom de fichier local invalide." }
            val path = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) collectLocal(child, path, result)
            else if (child.isFile) result[path] = SyncFile(path, child.uri, child.length(), child.lastModified(), child.type ?: "application/octet-stream")
        }
    }

    private fun collectCloud(remote: String, root: String, prefix: String, result: MutableMap<String, SyncFile>, acl: WindowsAclManifest?) {
        val directory = listOf(root, prefix).filter { it.isNotBlank() }.joinToString("/")
        val request = JSONObject().put("fs", "$remote:").put("remote", directory).put("opt", JSONObject().put("recurse", false))
        val response = Gomobile.rcloneRPC("operations/list", request.toString())
        if (response.status != 200L) throw IllegalStateException(response.output)
        val list = JSONObject(response.output).optJSONArray("list") ?: return
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val name = item.optString("Name")
            if (name.isBlank() || name == "." || name == ".." || name.contains('/')) continue
            val relative = if (prefix.isEmpty()) name else "$prefix/$name"
            val full = listOf(root, relative).filter { it.isNotBlank() }.joinToString("/")
            val isDirectory = item.optBoolean("IsDir", false)
            if (acl != null && !windowsAclAllowsRead("/$full", isDirectory, acl)) continue
            if (isDirectory) collectCloud(remote, root, relative, result, acl)
            else result[relative] = SyncFile(relative, null, item.optLong("Size", -1), parseRemoteTime(item.optString("ModTime")), item.optString("MimeType", "application/octet-stream"))
        }
    }

    private fun parseRemoteTime(value: String): Long {
        if (value.isBlank()) return 0
        val normalized = value.replace(Regex("""\.(\d{3})\d+"""), ".$1")
        val formats = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX")
        return formats.firstNotNullOfOrNull { pattern -> runCatching { SimpleDateFormat(pattern, Locale.US).parse(normalized)?.time }.getOrNull() } ?: 0L
    }

    private fun readAcl(remote: String): WindowsAclManifest? {
        val response = Gomobile.rcloneReadACLManifest("$remote:")
        return when (response.status) {
            200L -> parseWindowsAclManifest(response.output)
            404L -> null
            else -> throw IllegalStateException(response.output)
        }
    }

    private fun upload(remote: String, root: String, file: SyncFile, acl: WindowsAclManifest?): Boolean {
        val target = listOf(root.trim('/'), file.path).filter { it.isNotBlank() }.joinToString("/")
        if (acl != null) {
            val parent = target.substringBeforeLast('/', "")
            if (!windowsAclAllowsWrite("/$target", false, acl) ||
                !windowsAclAllowsWrite(if (parent.isBlank()) "/" else "/$parent", true, acl)) return false
        }
        val uri = file.uri ?: return false
        val temp = File(context.cacheDir, "sync-upload-" + System.nanoTime() + ".tmp")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input -> temp.outputStream().use { output -> input.copyTo(output) } } ?: return false
            Gomobile.rcloneUploadFile("$remote:", target, temp.absolutePath, file.modified).status == 200L
        } finally { temp.delete() }
    }

    private fun download(remote: String, rootPath: String, file: SyncFile, root: DocumentFile, acl: WindowsAclManifest?): Boolean {
        val targetPath = listOf(rootPath.trim('/'), file.path).filter { it.isNotBlank() }.joinToString("/")
        if (acl != null && !windowsAclAllowsRead("/$targetPath", false, acl)) return false
        val parts = file.path.split('/').filter { it.isNotBlank() }
        if (parts.isEmpty() || parts.any { it == "." || it == ".." }) return false
        var parent = root
        for (segment in parts.dropLast(1)) {
            parent = parent.findFile(segment)?.takeIf { it.isDirectory } ?: parent.createDirectory(segment) ?: return false
        }
        val temp = File(context.cacheDir, "sync-download-" + System.nanoTime() + ".tmp")
        return try {
            val response = Gomobile.rcloneDownloadFile("$remote:", targetPath, temp.absolutePath)
            if (response.status != 200L) return false
            val destination = parent.findFile(parts.last()) ?: parent.createFile(file.mimeType, parts.last()) ?: return false
            context.contentResolver.openOutputStream(destination.uri, "wt")?.use { output -> temp.inputStream().use { input -> input.copyTo(output) } } ?: return false
            true
        } finally { temp.delete() }
    }
}
