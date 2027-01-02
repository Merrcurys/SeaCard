package ru.merrcurys.seacard.features.settings

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import ru.merrcurys.seacard.core.design.BerlinAzure
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.core.nfc.NfcPauseManager

class SettingsActivity : ComponentActivity() {
    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
        val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            uri?.let(viewModel::export)
        }
        val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::restore)
        }
        setContent {
            val busy by viewModel.busy.collectAsState()
            LaunchedEffect(viewModel) {
                viewModel.messages.collect { message ->
                    Toast.makeText(this@SettingsActivity, message, Toast.LENGTH_LONG).show()
                }
            }
            val gradientColor by viewModel.gradientColor.collectAsState(initial = BerlinAzure)
            val gridColumns by viewModel.gridColumns.collectAsState(initial = 2)
            val widgetColumns by viewModel.widgetColumns.collectAsState(initial = 2)
            val pauseNfc by viewModel.pauseNfc.collectAsState(initial = false)
            val keepScreenOn by viewModel.keepScreenOn.collectAsState(initial = false)
            val maxBrightness by viewModel.maxBrightness.collectAsState(initial = true)
            val foldersEnabled by viewModel.foldersEnabled.collectAsState(initial = false)
            val nfcSupported = remember { NfcPauseManager.isSupported(this@SettingsActivity) }
            SeaCardTheme {
                if (busy) {
                    androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                }
                GradientBackground(gradientColor = gradientColor) {
                    SettingsScreen(
                        gradientColor = gradientColor,
                        onGradientColorChange = { viewModel.setGradientColor(it) },
                        gridColumns = gridColumns,
                        onGridColumnsChange = { viewModel.setGridColumns(it) },
                        foldersEnabled = foldersEnabled,
                        onFoldersEnabledChange = { viewModel.setFoldersEnabled(it) },
                        widgetColumns = widgetColumns,
                        onWidgetColumnsChange = { viewModel.setWidgetColumns(it) },
                        pauseNfc = pauseNfc,
                        nfcSupported = nfcSupported,
                        onPauseNfcChange = { enabled ->
                            viewModel.setPauseNfc(enabled)
                            NfcPauseManager.apply(this@SettingsActivity, enabled)
                        },
                        keepScreenOn = keepScreenOn,
                        onKeepScreenOnChange = { viewModel.setKeepScreenOn(it) },
                        maxBrightness = maxBrightness,
                        onMaxBrightnessChange = { viewModel.setMaxBrightness(it) },
                        onBack = { finish() },
                        onDeleteAll = viewModel::deleteAll,
                        topBarContainerColor = Color.Transparent,
                        onExport = { exportLauncher.launch("seacard_backup.zip") },
                        onImport = {
                            importLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "text/plain"))
                        }
                    )
                }
            }
        }
    }
}
