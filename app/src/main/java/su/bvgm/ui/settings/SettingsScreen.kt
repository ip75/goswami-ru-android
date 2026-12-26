package su.bvgm.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import su.bvgm.R
import su.bvgm.data.model.AppSettings
import su.bvgm.data.repository.MediaRepository
import su.bvgm.ui.theme.BvgmTheme

private const val DEFAULT_PORT = 443
private val PORT_OPTIONS = listOf("443", "40000")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: MediaRepository,
    onSave: (AppSettings) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    onLibraryRestored: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf<AppSettings?>(null) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var useTls by remember { mutableStateOf(false) }
    var downloadPath by remember { mutableStateOf("") }
    var savedHost by remember { mutableStateOf("") }
    var savedPort by remember { mutableStateOf("") }
    var savedUseTls by remember { mutableStateOf(false) }
    var savedDownloadPath by remember { mutableStateOf("") }

    val langs = listOf(
        stringResource(R.string.lang_system) to "",
        stringResource(R.string.lang_ru) to "ru",
        stringResource(R.string.lang_en) to "en",
    )
    var selectedLanguageTag by remember { mutableStateOf("") }
    var savedLanguageTag by remember { mutableStateOf("") }
    var langExpanded by remember { mutableStateOf(false) }
    var portExpanded by remember { mutableStateOf(false) }

    var showBackupDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var backupSettings by remember { mutableStateOf(true) }
    var backupLibrary by remember { mutableStateOf(true) }
    var restoreSettings by remember { mutableStateOf(true) }
    var restoreLibrary by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val s = repository.getSettings()
        settings = s
        host = s.serverHost
        port = s.serverPort.toString()
        useTls = s.useTls
        downloadPath = s.downloadPath.ifEmpty { repository.defaultDownloadDir() }
        savedHost = host
        savedPort = port
        savedUseTls = useTls
        savedDownloadPath = downloadPath
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        selectedLanguageTag = langs.firstOrNull { it.second == current }?.second ?: ""
        savedLanguageTag = selectedLanguageTag
    }

    val pickDir = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        uri?.let { selectedUri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    selectedUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val path = getRealPath(context, selectedUri) ?: selectedUri.toString()
            downloadPath = path
            scope.launch {
                try {
                    repository.changeDownloadPath(path)
                    savedDownloadPath = path
                    Toast.makeText(context, R.string.path_changed_files_moved, Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Unknown error", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val incSettings = backupSettings
        val incLibrary = backupLibrary
        scope.launch(Dispatchers.IO) {
            runCatching {
                val json = repository.exportBackup(incSettings, incLibrary)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                    ?: error("Cannot open output stream")
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.backup_success, Toast.LENGTH_LONG).show()
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.backup_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val doSettings = restoreSettings
        val doLibrary = restoreLibrary
        scope.launch(Dispatchers.IO) {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot open input stream")
                repository.importBackup(json, doSettings, doLibrary)
            }.onSuccess {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.restore_success, Toast.LENGTH_LONG).show()
                    if (doLibrary) onLibraryRestored()
                }
            }.onFailure {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, R.string.restore_failed, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    BvgmTheme {
        Scaffold(
            modifier = modifier,
            topBar = {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.settings)) }
                )
            }
        ) { paddingValues ->
            Column(
                modifier = modifier
                    .padding(paddingValues)
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(text = stringResource(R.string.language))
                val selectedLanguageLabel = langs.firstOrNull { it.second == selectedLanguageTag }?.first
                    ?: langs.first().first
                ExposedDropdownMenuBox(
                    expanded = langExpanded,
                    onExpandedChange = { langExpanded = !langExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedLanguageLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(text = stringResource(R.string.language)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                        langs.forEach { (label, tag) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    selectedLanguageTag = tag
                                    langExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = stringResource(R.string.server_settings)
                )

                Row(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(text = stringResource(R.string.server_host)) },
                        modifier = Modifier.weight(1f),
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    ExposedDropdownMenuBox(
                        expanded = portExpanded,
                        onExpandedChange = { portExpanded = !portExpanded },
                        modifier = Modifier.weight(0.55f)
                    ) {
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit).take(5) },
                            label = { Text(text = stringResource(R.string.server_port)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = portExpanded) },
                            singleLine = true,
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = portExpanded,
                            onDismissRequest = { portExpanded = false }
                        ) {
                            PORT_OPTIONS.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        port = option
                                        portExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.use_tls),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = useTls,
                        onCheckedChange = { useTls = it }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = stringResource(R.string.download_path)
                )

                Text(
                    text = downloadPath
                )

                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = { pickDir.launch(null) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = stringResource(R.string.choose_path))
                    }
                    TextButton(
                        onClick = {
                            val path = repository.defaultDownloadDir()
                            downloadPath = path
                            scope.launch {
                                try {
                                    repository.changeDownloadPath(path)
                                    savedDownloadPath = path
                                    Toast.makeText(context, R.string.path_changed_files_moved, Toast.LENGTH_LONG).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, e.message ?: "Unknown error", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = stringResource(R.string.set_default_path))
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(text = stringResource(R.string.backup_restore))

                TextButton(
                    onClick = { showBackupDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.backup))
                }

                TextButton(
                    onClick = { showRestoreDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.restore))
                }

                Spacer(modifier = Modifier.height(24.dp))

                val isDirty = host != savedHost || port != savedPort || useTls != savedUseTls ||
                    downloadPath != savedDownloadPath || selectedLanguageTag != savedLanguageTag
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            if (selectedLanguageTag != savedLanguageTag) {
                                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedLanguageTag))
                            }
                            onNavigateUp()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = stringResource(R.string.cancel))
                    }
                    TextButton(
                        onClick = {
                            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(selectedLanguageTag))
                            val portVal = port.toIntOrNull() ?: DEFAULT_PORT
                            val current = settings
                                ?: AppSettings(
                                    id = 1,
                                    downloadPath = downloadPath,
                                    serverHost = host,
                                    serverPort = portVal,
                                    useTls = useTls,
                                )
                            val updated = current.copy(
                                serverHost = host,
                                serverPort = portVal,
                                useTls = useTls,
                                downloadPath = downloadPath,
                            )
                            onSave(updated)
                            savedHost = host
                            savedPort = port
                            savedUseTls = useTls
                            savedDownloadPath = downloadPath
                            savedLanguageTag = selectedLanguageTag
                            settings = updated
                            Toast.makeText(context, R.string.settings_saved, Toast.LENGTH_SHORT).show()
                        },
                        enabled = isDirty,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = stringResource(R.string.save))
                    }
                }
            }
        }
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(text = stringResource(R.string.backup)) },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = backupSettings, onCheckedChange = { backupSettings = it })
                        Text(text = stringResource(R.string.backup_settings))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = backupLibrary, onCheckedChange = { backupLibrary = it })
                        Text(text = stringResource(R.string.backup_library))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBackupDialog = false
                        backupLauncher.launch("bvgm-backup.json")
                    },
                    enabled = backupSettings || backupLibrary
                ) {
                    Text(text = stringResource(R.string.backup))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text(text = stringResource(R.string.restore)) },
            text = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restoreSettings, onCheckedChange = { restoreSettings = it })
                        Text(text = stringResource(R.string.backup_settings))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = restoreLibrary, onCheckedChange = { restoreLibrary = it })
                        Text(text = stringResource(R.string.backup_library))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreDialog = false
                        restoreLauncher.launch(arrayOf("application/json", "*/*"))
                    },
                    enabled = restoreSettings || restoreLibrary
                ) {
                    Text(text = stringResource(R.string.restore))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            }
        )
    }
}


private fun getRealPath(context: Context, uri: Uri): String? {
    if (uri.scheme == "file") return uri.path
    val docId = DocumentFile.fromTreeUri(context, uri)?.uri?.lastPathSegment ?: return null
    return if (docId.contains(":")) {
        val parts = docId.split(":")
        val volume = parts[0]
        val relative = parts[1]
        if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory().absolutePath + "/" + relative
        } else {
            "/storage/$volume/$relative"
        }
    } else null
}
