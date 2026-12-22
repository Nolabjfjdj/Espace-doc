package fr.nolabjfjdj.espacedoc

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                QuestHome(
                    loadApps = ::loadInstalledApps,
                    openAppSettings = ::openAppSettings,
                    installApk = ::installApk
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
            data = Uri.parse("package:$packageName")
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuestHome(
    loadApps: () -> List<InstalledApp>,
    openAppSettings: (String) -> Unit,
    installApk: (Uri) -> Unit
) {
    var apps by remember { mutableStateOf(loadApps()) }
    var status by remember { mutableStateOf("Choisis un APK pour lancer l’installation système.") }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            status = "Ouverture de l’installateur Android..."
            runCatching { installApk(uri) }
                .onFailure { status = "Impossible d’ouvrir l’installateur : ${it.localizedMessage}" }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Espace documentaire") })
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Meta Quest", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Gestion des applications du casque et installation de fichiers APK.",
                style = MaterialTheme.typography.bodyMedium
            )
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

            if (apps.isEmpty()) {
                Text("Aucune application utilisateur détectée.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    }
}
