package fr.nolabjfjdj.espacedoc

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.io.File
import org.json.JSONObject
import org.json.JSONArray
import fr.nolabjfjdj.espacedoc.gomobile.Gomobile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class InstalledApp(
    val label: String,
    val packageName: String,
    val sizeHint: String,
    val storageLocation: String
)

data class LocalEntry(
    val name: String,
    val mimeType: String,
    val size: String,
    val uri: Uri
)

data class LocalFolder(
    val name: String,
    val uri: Uri
)

data class CloudEntry(val name: String, val size: String, val isDirectory: Boolean, val mimeType: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { decryptRcloneConfig()?.let { initializeRclone(it) } }
        setContent {
            MaterialTheme {
                QuestHome(
                    loadApps = ::loadInstalledApps,
                    openAppSettings = ::openAppSettings,
                    installApk = ::installApk,
                    loadSavedTree = ::loadSavedTree,
                    saveTree = ::saveTree,
                    loadTreeEntries = ::loadTreeEntries,
                    openLocalFile = ::openLocalFile,
                    importRcloneConfig = ::importRcloneConfig,
                    listRemoteEntries = ::listRemoteEntries,
                    loadSavedRemotes = ::loadSavedRemotes,
                    downloadRemoteFile = ::downloadAndOpenRemoteFile,
                    synchronizeFolders = ::synchronizeFolders
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun loadInstalledApps(): List<InstalledApp> {
        val manager = packageManager
        return manager.getInstalledApplications(PackageManager.GET_META_DATA)
            .asSequence()
            .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
            .map {
                val isExternal = (it.flags and ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0
                InstalledApp(
                    label = manager.getApplicationLabel(it).toString(),
                    packageName = it.packageName,
                    sizeHint = "Taille non disponible",
                    storageLocation = if (isExternal) "Stockage externe" else "Stockage interne"
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    private fun openAppSettings(packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:" + packageName)
        }
        startActivity(intent)
    }

    private fun installApk(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }

    private fun rcloneKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "espacedoc_rclone_config"
        return (keyStore.getKey(alias, null) as? SecretKey) ?: run {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generator.generateKey()
        }
    }

    private fun encryptRcloneConfig(config: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, rcloneKey())
        val encrypted = cipher.doFinal(config.toByteArray(Charsets.UTF_8))
        val stored = Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
        getSharedPreferences("secure_storage", Context.MODE_PRIVATE).edit().putString("rclone_config_encrypted", stored).apply()
    }

    private fun decryptRcloneConfig(): String? {
        val stored = getSharedPreferences("secure_storage", Context.MODE_PRIVATE).getString("rclone_config_encrypted", null) ?: return null
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        if (bytes.size <= 12) throw IllegalStateException("Configuration chiffrée invalide")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, rcloneKey(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }

    private var rcloneInitialized = false

    private fun initializeRclone(config: String) {
        if (rcloneInitialized) Gomobile.rcloneFinalize()
        rcloneInitialized = false
        val file = File(cacheDir, "rclone-runtime.conf")
        file.writeText(config, Charsets.UTF_8)
        try {
            val error = Gomobile.rcloneInitialize(file.absolutePath)
            if (!error.isNullOrBlank()) throw IllegalStateException(error)
            val version = Gomobile.rcloneRPC("core/version", "{}")
            if (version.status != 200L) throw IllegalStateException(version.output)
            rcloneInitialized = true
        } finally {
            file.delete()
        }
    }

    private fun importRcloneConfig(uri: Uri): List<String> {
        val config = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Fichier illisible")
        if (config.length > 1_000_000) throw IllegalArgumentException("Le fichier dépasse 1 Mo")
        val remotes = config.lineSequence().map { it.trim() }
            .filter { it.startsWith("[") && it.endsWith("]") && it.length > 2 }
            .map { it.substring(1, it.length - 1) }.toList()
        if (remotes.isEmpty()) throw IllegalArgumentException("Aucun remote rclone trouvé")
        initializeRclone(config)
        encryptRcloneConfig(config)
        return remotes
    }

    private fun loadSavedRemotes(): List<String> {
        return runCatching {
            val config = decryptRcloneConfig() ?: return emptyList()
            config.lineSequence().map { it.trim() }
                .filter { it.startsWith("[") && it.endsWith("]") && it.length > 2 }
                .map { it.substring(1, it.length - 1) }.toList()
        }.getOrDefault(emptyList())
    }

    private fun readAclManifest(remoteName: String): WindowsAclManifest? {
        val response = Gomobile.rcloneReadACLManifest("$remoteName:")
        return when (response.status) {
            200L -> parseWindowsAclManifest(response.output)
            404L -> null
            else -> throw IllegalStateException("Lecture du manifeste ACL impossible : " + response.output)
        }
    }

    private fun listRemoteEntries(remoteName: String, remotePath: String): List<CloudEntry> {
        if (!rcloneInitialized) initializeRclone(decryptRcloneConfig() ?: throw IllegalStateException("Importe d’abord un fichier rclone.conf"))
        val aclManifest = readAclManifest(remoteName)
        if (aclManifest != null && !windowsAclAllowsRead("/" + remotePath, true, aclManifest)) {
            throw SecurityException("Accès refusé par les permissions Windows de ce dossier.")
        }
        val request = JSONObject().put("fs", "$remoteName:").put("remote", remotePath)
            .put("opt", JSONObject().put("recurse", false))
        val response = Gomobile.rcloneRPC("operations/list", request.toString())
        if (response.status != 200L) throw IllegalStateException(response.output)
        val items = JSONObject(response.output).optJSONArray("list") ?: JSONArray()
        return (0 until items.length()).map { index ->
            val item = items.getJSONObject(index)
            val name = item.optString("Name", "Sans nom")
            val isDirectory = item.optBoolean("IsDir", false)
            val size = item.optLong("Size", -1)
            CloudEntry(name, if (size < 0) "" else formatSize(size),
                isDirectory, item.optString("MimeType", "application/octet-stream"))
        }.filter { entry ->
            aclManifest == null || runCatching {
                val fullPath = "/" + listOf(remotePath, entry.name).filter { it.isNotBlank() }.joinToString("/")
                windowsAclAllowsRead(fullPath, entry.isDirectory, aclManifest)
            }.getOrElse { false }
        }.sortedWith(compareByDescending<CloudEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    private fun downloadAndOpenRemoteFile(remoteName: String, remotePath: String, entry: CloudEntry) {
        if (!rcloneInitialized) initializeRclone(decryptRcloneConfig() ?: throw IllegalStateException("Importe d’abord un fichier rclone.conf"))
        val aclManifest = readAclManifest(remoteName)
        CloudDownloadManager(this).downloadAndOpen(remoteName, remotePath, entry, aclManifest)
    }

    private fun synchronizeFolders(treeUri: Uri, remoteName: String, remotePath: String): String {
        contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        if (!rcloneInitialized) initializeRclone(decryptRcloneConfig() ?: throw IllegalStateException("Importe d’abord un fichier rclone.conf"))
        return BidirectionalSync(this).synchronize(treeUri, remoteName, remotePath)
    }

    private fun loadSavedTree(): Uri? {
        val value = getSharedPreferences("storage", Context.MODE_PRIVATE)
            .getString("tree_uri", null) ?: return null
        return runCatching { Uri.parse(value) }.getOrNull()
    }

    private fun saveTree(uri: Uri) {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        getSharedPreferences("storage", Context.MODE_PRIVATE)
            .edit()
            .putString("tree_uri", uri.toString())
            .apply()
    }

    private fun loadTreeEntries(treeUri: Uri, folderUri: Uri?): List<LocalEntry> {
        return runCatching {
            val documentId = folderUri?.let { DocumentsContract.getDocumentId(it) }
                ?: DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val result = mutableListOf<LocalEntry>()
            contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null,
                null,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME + " COLLATE NOCASE ASC"
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val childId = cursor.getString(idColumn)
                    val name = cursor.getString(nameColumn) ?: "Sans nom"
                    val mime = cursor.getString(mimeColumn) ?: "application/octet-stream"
                    val size = if (cursor.isNull(sizeColumn)) "" else formatSize(cursor.getLong(sizeColumn))
                    result.add(
                        LocalEntry(
                            name = name,
                            mimeType = mime,
                            size = size,
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                        )
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return bytes.toString() + " o"
        val units = listOf("Ko", "Mo", "Go", "To")
        var value = bytes.toDouble()
        var unit = -1
        do {
            value /= 1024.0
            unit++
        } while (value >= 1024 && unit < units.lastIndex)
        return String.format("%.1f %s", value, units[unit])
    }

    private fun openLocalFile(uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuestHome(
    loadApps: () -> List<InstalledApp>,
    openAppSettings: (String) -> Unit,
    installApk: (Uri) -> Unit,
    loadSavedTree: () -> Uri?,
    saveTree: (Uri) -> Unit,
    loadTreeEntries: (Uri, Uri?) -> List<LocalEntry>,
    openLocalFile: (Uri, String) -> Unit,
    importRcloneConfig: (Uri) -> List<String>,
    listRemoteEntries: (String, String) -> List<CloudEntry>,
    loadSavedRemotes: () -> List<String>,
    downloadRemoteFile: (String, String, CloudEntry) -> Unit,
    synchronizeFolders: (Uri, String, String) -> String
) {
    var apps by remember { mutableStateOf(loadApps()) }
    var status by remember { mutableStateOf("Choisis un APK pour lancer l’installation système.") }
    var selectedTree by remember { mutableStateOf(loadSavedTree()) }
    var folderStack by remember { mutableStateOf(listOf<LocalFolder>()) }
    var localEntries by remember { mutableStateOf(selectedTree?.let { loadTreeEntries(it, null) } ?: emptyList()) }
    var folderStatus by remember { mutableStateOf("Aucun dossier sélectionné.") }
    var remoteNames by remember { mutableStateOf(loadSavedRemotes()) }
    var rcloneStatus by remember { mutableStateOf(if (remoteNames.isEmpty()) "Aucun fichier rclone.conf importé." else "Configuration chargée. Remotes : " + remoteNames.joinToString(", ")) }
    var selectedRemote by remember { mutableStateOf<String?>(null) }
    var remotePath by remember { mutableStateOf("") }
    var cloudEntries by remember { mutableStateOf(emptyList<CloudEntry>()) }
    var cloudStatus by remember { mutableStateOf("Importe une configuration rclone pour voir tes stockages cloud.") }
    val scope = rememberCoroutineScope()

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            status = "Ouverture de l’installateur Android..."
            runCatching { installApk(uri) }
                .onFailure { status = "Impossible d’ouvrir l’installateur : " + (it.localizedMessage ?: "erreur inconnue") }
        }
    }

    val rcloneConfigPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching { importRcloneConfig(uri) }
                .onSuccess { remoteNames = it; selectedRemote = null; cloudEntries = emptyList(); rcloneStatus = "Configuration chargée. Remotes : " + it.joinToString(", ") }
                .onFailure { rcloneStatus = "Import impossible : " + (it.localizedMessage ?: "erreur inconnue") }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                saveTree(uri)
                selectedTree = uri
                folderStack = emptyList()
                localEntries = loadTreeEntries(uri, null)
                folderStatus = "Dossier autorisé. Accès conservé après redémarrage."
            }.onFailure {
                folderStatus = "Impossible d’enregistrer ce dossier : " + (it.localizedMessage ?: "erreur inconnue")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Espace documentaire") })
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Text("Meta Quest", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Gestion des applications et accès aux fichiers locaux du casque.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.InstallMobile, contentDescription = null)
                            Text(" Installer une application", style = MaterialTheme.typography.titleMedium)
                        }
                        Text("Sélectionne un APK depuis un emplacement accessible au casque. Android gère ensuite l’installation et le choix du stockage.")
                        Button(onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) }) {
                            Text("Choisir un fichier APK")
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null)
                            Text(" Accès aux fichiers locaux", style = MaterialTheme.typography.titleMedium)
                        }
                        Text("Autorise un dossier du casque ou d’un stockage USB pour afficher ses fichiers.")
                        Button(onClick = { folderPicker.launch(selectedTree) }) {
                            Text(if (selectedTree == null) "Choisir un dossier" else "Changer de dossier")
                        }
                        Text(folderStatus, style = MaterialTheme.typography.bodySmall)
                        selectedTree?.let {
                            Text("Dossier sélectionné", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = {
                                folderStack = emptyList()
                                localEntries = loadTreeEntries(it, null)
                            }) {
                                Text("Revenir à la racine")
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Configuration rclone", style = MaterialTheme.typography.titleMedium)
                        Text("Importe ton fichier rclone.conf. Les identifiants et mots de passe qu’il contient sont chiffrés sur cet appareil.")
                        Button(onClick = { rcloneConfigPicker.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) }) {
                            Text("Importer rclone.conf")
                        }
                        Text(rcloneStatus, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Stockages cloud rclone", style = MaterialTheme.typography.titleMedium)
                        Text(cloudStatus, style = MaterialTheme.typography.bodySmall)
                        remoteNames.forEach { remote ->
                            Button(onClick = {
                                selectedRemote = remote
                                remotePath = ""
                                cloudStatus = "Connexion à " + remote + "..."
                                scope.launch {
                                    runCatching { withContext(Dispatchers.IO) { listRemoteEntries(remote, "") } }
                                        .onSuccess { cloudEntries = it; cloudStatus = remote + ":" }
                                        .onFailure { cloudStatus = "Erreur rclone : " + (it.localizedMessage ?: "erreur inconnue") }
                                }
                            }) { Text(remote) }
                        }
                        selectedRemote?.let { remote ->
                            Text(remote + ":/" + remotePath, style = MaterialTheme.typography.bodyMedium)
                            if (selectedTree != null) {
                                Button(onClick = {
                                    cloudStatus = "Synchronisation en cours..."
                                    scope.launch {
                                        runCatching {
                                            withContext(Dispatchers.IO) {
                                                synchronizeFolders(selectedTree!!, remote, remotePath)
                                            }
                                        }.onSuccess { cloudStatus = it }
                                            .onFailure { cloudStatus = "Synchronisation interrompue : " + (it.localizedMessage ?: "erreur inconnue") }
                                    }
                                }) { Text("Synchroniser avec le dossier local") }
                            }
                            if (remotePath.isNotEmpty()) {
                                Button(onClick = {
                                    remotePath = remotePath.substringBeforeLast('/', "")
                                    scope.launch {
                                        runCatching { withContext(Dispatchers.IO) { listRemoteEntries(remote, remotePath) } }
                                            .onSuccess { cloudEntries = it }
                                            .onFailure { cloudStatus = "Erreur rclone : " + (it.localizedMessage ?: "erreur inconnue") }
                                    }
                                }) { Text("Dossier précédent") }
                            }
                            cloudEntries.forEach { entry ->
                                Button(onClick = {
                                    if (entry.isDirectory) {
                                        remotePath = listOf(remotePath, entry.name).filter { it.isNotEmpty() }.joinToString("/")
                                        scope.launch {
                                            cloudStatus = "Chargement..."
                                            runCatching { withContext(Dispatchers.IO) { listRemoteEntries(remote, remotePath) } }
                                                .onSuccess { cloudEntries = it; cloudStatus = remote + ":/" + remotePath }
                                                .onFailure { cloudStatus = "Erreur rclone : " + (it.localizedMessage ?: "erreur inconnue") }
                                        }
                                    } else {
                                        cloudStatus = "Téléchargement de " + entry.name + "..."
                                        scope.launch {
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    downloadRemoteFile(remote, remotePath, entry)
                                                }
                                            }.onSuccess {
                                                cloudStatus = "Fichier disponible dans le cache local. Ouverture demandée à Android."
                                            }.onFailure {
                                                cloudStatus = "Téléchargement impossible : " + (it.localizedMessage ?: "erreur inconnue")
                                            }
                                        }
                                    }
                                }) {
                                    Text((if (entry.isDirectory) "📁 " else "📥 ") + entry.name + if (entry.size.isNotEmpty()) " · " + entry.size else "")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("Fichiers du dossier", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (folderStack.isEmpty()) "Racine du dossier autorisé"
                    else "Racine / " + folderStack.joinToString(" / ") { it.name },
                    style = MaterialTheme.typography.bodySmall
                )
                if (folderStack.isNotEmpty()) {
                    Button(onClick = {
                        folderStack = folderStack.dropLast(1)
                        val parent = folderStack.lastOrNull()?.uri
                        localEntries = selectedTree?.let { loadTreeEntries(it, parent) } ?: emptyList()
                    }) {
                        Text("Retour au dossier précédent")
                    }
                }
            }

            if (selectedTree == null) {
                item { Text("Choisis un dossier pour afficher son contenu.") }
            } else if (localEntries.isEmpty()) {
                item { Text("Ce dossier est vide ou son fournisseur ne renvoie aucun élément.") }
            } else {
                items(localEntries, key = { it.uri.toString() }) { entry ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (entry.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                                folderStack = folderStack + LocalFolder(entry.name, entry.uri)
                                localEntries = selectedTree?.let { loadTreeEntries(it, entry.uri) } ?: emptyList()
                            } else {
                                runCatching { openLocalFile(entry.uri, entry.mimeType) }
                                    .onFailure {
                                        folderStatus = "Impossible d’ouvrir le fichier : " + (it.localizedMessage ?: "erreur inconnue")
                                    }
                            }
                        }
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(entry.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (entry.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) "Ouvrir le dossier"
                                else entry.mimeType,
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (entry.size.isNotBlank()) {
                                Text(entry.size, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Applications installées", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { apps = loadApps() }) {
                        Text("Actualiser")
                    }
                }
            }

            items(apps, key = { it.packageName }) { app ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { openAppSettings(app.packageName) }
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
                        Text(app.storageLocation, style = MaterialTheme.typography.bodyMedium)
                        Text(app.sizeHint, style = MaterialTheme.typography.bodySmall)
                        Text("Ouvrir les paramètres de l’application", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
