package su.bvgm.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.documentfile.provider.DocumentFile
import android.app.Activity
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import su.bvgm.R
import su.bvgm.data.model.AppSettings
import su.bvgm.data.repository.MediaRepository
import su.bvgm.ui.theme.BvgmTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val DEFAULT_PORT = 443

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: MediaRepository,
    onSave: (AppSettings) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var settings by remember { mutableStateOf<AppSettings?>(null) }
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var useTls by remember { mutableStateOf(false) }
    var downloadPath by remember { mutableStateOf("") }

    val langs = listOf(
        stringResource(R.string.lang_system) to "",
        stringResource(R.string.lang_ru) to "ru",
        stringResource(R.string.lang_en) to "en",
    )
    var selectedLanguageLabel by remember { mutableStateOf(langs.first().first) }

    val coroutineScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }

    LaunchedEffect(Unit) {
        val s = repository.getSettings()
        settings = s
        host = s.serverHost
        port = s.serverPort.toString()
        useTls = s.useTls
        downloadPath = s.downloadPath.ifEmpty { repository.defaultDownloadDir() }
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        selectedLanguageLabel = langs.firstOrNull { it.second == current }?.first ?: langs.first().first
    }

    val pickDir = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        uri?.let { selectedUri ->
            val docFile = DocumentFile.fromTreeUri(context, selectedUri) ?: return@let
            val path = getRealPath(context, selectedUri) ?: selectedUri.toString()
            downloadPath = path
            coroutineScope.launch {
                try {
                    repository.changeDownloadPath(path)
                    Toast.makeText(context, R.string.path_changed_files_moved, Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Unknown error", Toast.LENGTH_LONG).show()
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
                Text(
                    text = stringResource(R.string.language)
                )
                OutlinedTextField(
                    value = selectedLanguageLabel,
                    onValueChange = { selectedLanguageLabel = it },
                    label = { Text(text = stringResource(R.string.language)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = stringResource(R.string.server_settings)
                )

                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(text = stringResource(R.string.server_host)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it },
                    label = { Text(text = stringResource(R.string.server_port)) },
                    modifier = Modifier.fillMaxWidth(),
                )

                androidx.compose.foundation.layout.Row(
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

                androidx.compose.material3.TextButton(
                    onClick = { pickDir.launch(null) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.choose_path))
                }

                Spacer(modifier = Modifier.height(24.dp))

                androidx.compose.material3.TextButton(
                    onClick = {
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
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.save))
                }
            }
        }
    }
}

private fun getRealPath(context: Context, uri: Uri): String? {
    if (uri.scheme == "file") return uri.path
    val docId = DocumentFile.fromTreeUri(context, uri)?.uri?.lastPathSegment ?: return null
    return if (docId.contains(":")) {
        val parts = docId.split(":")
        android.os.Environment.getExternalStorageDirectory().absolutePath + "/" + parts[1]
    } else null
}
