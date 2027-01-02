package ru.merrcurys.seacard.features.scan

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.features.crop.rememberCoverPicker

class ScanCardActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()
        val coverAsset = intent.getStringExtra("cover_asset")
        val initialFolderId = intent.getLongExtra(EXTRA_FOLDER_ID, -1L).takeIf { it >= 0L }
        val barcodePickOnly = intent.getBooleanExtra(EXTRA_BARCODE_PICK_ONLY, false)

        fun deliverBarcodeResult(code: String, type: String) {
            setResult(
                RESULT_OK,
                android.content.Intent().apply {
                    putExtra(RESULT_BARCODE_CODE, code)
                    putExtra(RESULT_BARCODE_TYPE, type)
                },
            )
            finish()
        }

        fun vibrateOnScan() {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        }

        setContent {
            var hasCameraPermission by remember { mutableStateOf(false) }
            val viewModel: ScanCardViewModel = viewModel(
                factory = ScanCardViewModelFactory(application, coverAsset, initialFolderId)
            )
            val cardName by viewModel.cardName.collectAsState()
            val cardCode by viewModel.cardCode.collectAsState()
            val selectedColor by viewModel.selectedColor.collectAsState()
            val scanned by viewModel.scanned.collectAsState()
            val scanSuccess by viewModel.scanSuccess.collectAsState()
            val codeTypeState by viewModel.codeTypeState.collectAsState()
            val selectedAsset by viewModel.selectedAsset.collectAsState()
            val frontCoverUri by viewModel.frontCoverUri.collectAsState()
            val backCoverUri by viewModel.backCoverUri.collectAsState()
            val folders by viewModel.folders.collectAsState()
            val folderIds by viewModel.folderIds.collectAsState()
            val foldersEnabled by viewModel.foldersEnabled.collectAsState()

            val context = this@ScanCardActivity
            val coroutineScope = rememberCoroutineScope()

            val pickFront = rememberCoverPicker(viewModel.photos, viewModel::setFrontCoverUri)
            val pickBack = rememberCoverPicker(viewModel.photos, viewModel::setBackCoverUri)
            var showOptionsSheet by remember { mutableStateOf(false) }
            var showManualInputWarning by remember { mutableStateOf(false) }
            var showManualBarcodeSelection by remember { mutableStateOf(false) }
            val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCameraPermission = it }
            val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
                if (uri != null) {
                    try {
                        val image = InputImage.fromFilePath(context, uri)
                        BarcodeScanning.getClient().process(image)
                            .addOnSuccessListener { barcodes ->
                                for (barcode in barcodes) {
                                    val codeType = barcodeFormatToCodeType(barcode.format)
                                    val code = barcode.rawValue ?: continue
                                    if (barcodePickOnly) {
                                        vibrateOnScan()
                                        deliverBarcodeResult(code, codeType)
                                        return@addOnSuccessListener
                                    }
                                    if (!viewModel.scanned.value) {
                                        viewModel.onScanResult(code, codeType)
                                        vibrateOnScan()
                                        coroutineScope.launch {
                                            delay(2000.milliseconds)
                                            viewModel.setScanSuccess(false)
                                        }
                                        return@addOnSuccessListener
                                    }
                                }
                                android.widget.Toast.makeText(context, "Код не был найден", android.widget.Toast.LENGTH_SHORT).show()
                            }
                            .addOnFailureListener { e ->
                                android.widget.Toast.makeText(
                                    context,
                                    "Ошибка сканирования: ${e.message}",
                                    android.widget.Toast.LENGTH_SHORT,
                                ).show()
                            }
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, "Ошибка загрузки изображения", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            }

            LaunchedEffect(Unit) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) hasCameraPermission = true
                else permissionLauncher.launch(Manifest.permission.CAMERA)
            }
            val gradientColor by viewModel.gradientColor.collectAsState()
            SeaCardTheme {
                GradientBackground(gradientColor = gradientColor) {
                    when {
                        showManualBarcodeSelection -> {
                            ManualBarcodeSelectionScreen(
                                gradientColor = gradientColor,
                                onBack = { showManualBarcodeSelection = false },
                                onBarcodeSelected = { code, type ->
                                    showManualBarcodeSelection = false
                                    viewModel.enterManualMode(code, type)
                                }
                            )
                        }
                        scanned -> {
                            CardInputSection(
                                gradientColor = gradientColor,
                                cardName = cardName,
                                cardCode = cardCode,
                                selectedColor = selectedColor,
                                onCardNameChange = { viewModel.setCardName(it) },
                                onCardCodeChange = { viewModel.setCardCode(it) },
                                onColorChange = { viewModel.setSelectedColor(it) },
                                onSaveCard = {
                                    coroutineScope.launch {
                                        val type = codeTypeState.ifBlank { if (cardCode.isBlank()) "none" else "code128" }
                                        try {
                                            if (viewModel.saveCard(cardName, cardCode, type, selectedColor)) {
                                                setResult(RESULT_OK)
                                                finish()
                                            }
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            android.widget.Toast.makeText(context, "Не удалось сохранить карту: " + e.localizedMessage, android.widget.Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                coverAsset = selectedAsset,
                                onBack = { finish() },
                                frontCoverUri = frontCoverUri,
                                backCoverUri = backCoverUri,
                                onFrontCoverPick = pickFront,
                                onBackCoverPick = pickBack,
                                onFrontCoverRemove = { viewModel.removeFrontCover() },
                                onBackCoverRemove = { viewModel.setBackCoverUri(null) },
                                codeType = codeTypeState.ifBlank { "code128" },
                                onCodeTypeChange = { viewModel.setCodeType(it) },
                                showBarcodeFields = true,
                                folderIds = folderIds,
                                folders = folders,
                                showFolderPicker = foldersEnabled,
                                onFolderChange = { viewModel.setFolderIds(it) },
                                onCreateFolder = { name -> viewModel.createFolder(name) }
                            )
                        }
                        else -> {
                            ScanCardScreen(
                                hasCameraPermission = hasCameraPermission,
                                scanned = scanned,
                                scanSuccess = scanSuccess,
                                onScanResult = { code, type ->
                                    if (barcodePickOnly) {
                                        vibrateOnScan()
                                        deliverBarcodeResult(code, type)
                                    } else {
                                        viewModel.onScanResult(code, type)
                                    }
                                },
                                alternativeOptionsLabel = if (barcodePickOnly) "Галерея" else "Варианты",
                                alternativeOptionsIcon = if (barcodePickOnly) Icons.Filled.Photo else Icons.Filled.Tune,
                                onOptionsClick = {
                                    if (barcodePickOnly) {
                                        galleryLauncher.launch("image/*")
                                    } else {
                                        showOptionsSheet = true
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Bottom sheet выбора способа добавления карты
            if (showOptionsSheet && !barcodePickOnly) {
                AddCardOptionsSheet(
                    onDismiss = { showOptionsSheet = false },
                    onPickGallery = {
                        showOptionsSheet = false
                        galleryLauncher.launch("image/*")
                    },
                    onManualInput = {
                        showOptionsSheet = false
                        showManualInputWarning = true
                    },
                    onNoBarcode = {
                        showOptionsSheet = false
                        viewModel.enterNoCodeMode()
                    }
                )
            }

            if (showManualInputWarning) {
                ManualInputWarningDialog(
                    onContinue = {
                        showManualInputWarning = false
                        showManualBarcodeSelection = true
                    },
                    onDismiss = { showManualInputWarning = false }
                )
            }
        }
    }

    companion object {
        const val EXTRA_BARCODE_PICK_ONLY = "barcode_pick_only"
        const val EXTRA_FOLDER_ID = "folder_id"
        const val RESULT_BARCODE_CODE = "barcode_code"
        const val RESULT_BARCODE_TYPE = "barcode_type"
    }
}
