package su.bvgm.ui.settings

import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import su.bvgm.BvgmApplication
import su.bvgm.R
import su.bvgm.data.model.AppSettings
import su.bvgm.databinding.ActivitySettingsBinding

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val repo by lazy { (application as BvgmApplication).repository }
    private var currentSettings: AppSettings? = null

    private val pickDir = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { handleNewPath(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.settings)

        setupLanguage()

        lifecycleScope.launch {
            val s = repo.getSettings()
            currentSettings = s
            binding.etHost.setText(s.serverHost)
            binding.etPort.setText(s.serverPort.toString())
            binding.switchTls.isChecked = s.useTls
            binding.tvDownloadPath.text = s.downloadPath.ifEmpty { repo.defaultDownloadDir() }
        }

        binding.btnChoosePath.setOnClickListener {
            pickDir.launch(null)
        }

        binding.btnSave.setOnClickListener { saveSettings() }
    }

    private fun setupLanguage() {
        val langs = listOf(
            getString(R.string.lang_system) to "",
            getString(R.string.lang_ru) to "ru",
            getString(R.string.lang_en) to "en"
        )
        binding.etLanguage.setAdapter(ArrayAdapter(this, android.R.layout.simple_list_item_1, langs.map { it.first }))
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val selected = langs.firstOrNull { it.second == current }?.first ?: langs.first().first
        binding.etLanguage.setText(selected, false)
        binding.etLanguage.setOnItemClickListener { _, _, pos, _ ->
            val tag = langs[pos].second
            val locales = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }

    private fun handleNewPath(uri: Uri) {
        val docFile = DocumentFile.fromTreeUri(this, uri) ?: return
        val path = getRealPath(uri) ?: docFile.uri.toString()
        binding.tvDownloadPath.text = path
        lifecycleScope.launch {
            try {
                repo.changeDownloadPath(path)
                Toast.makeText(this@SettingsActivity, R.string.path_changed_files_moved, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this@SettingsActivity, e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun getRealPath(uri: Uri): String? {
        // Try to get real filesystem path from content URI
        if (uri.scheme == "file") return uri.path
        val docId = androidx.documentfile.provider.DocumentFile.fromTreeUri(this, uri)?.uri?.lastPathSegment ?: return null
        // For /tree/primary:Download/bvgm style URIs
        return if (docId.contains(":")) {
            val parts = docId.split(":")
            android.os.Environment.getExternalStorageDirectory().absolutePath + "/" + parts[1]
        } else null
    }

    private fun saveSettings() {
        val host = binding.etHost.text.toString().trim()
        val port = binding.etPort.text.toString().toIntOrNull() ?: 443
        val tls = binding.switchTls.isChecked
        lifecycleScope.launch {
            val s = repo.getSettings()
            repo.saveSettings(s.copy(serverHost = host, serverPort = port, useTls = tls))
            Toast.makeText(this@SettingsActivity, R.string.settings_saved, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSupportNavigateUp(): Boolean { onBackPressedDispatcher.onBackPressed(); return true }
}
