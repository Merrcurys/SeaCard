package ru.merrcurys.seacard.features.detail

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import ru.merrcurys.seacard.core.design.DynamicGradientBackground
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.data.repository.repositories

class CardDetailActivity : ComponentActivity() {
    private var originalBrightness: Float = 0f
    private var hasBrightnessPermission: Boolean = false
    private var brightnessForced: Boolean = false

    private val detailViewModel: CardDetailViewModel by viewModels {
        CardDetailViewModelFactory(application, intent.getLongExtra("card_id", -1L))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()

        // «Не давать блокировать экран»: пока открыт экран карты, экран не гаснет.
        if (isKeepScreenOnEnabled()) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val cardId = intent.getLongExtra("card_id", -1L)
        if (cardId < 0) {
            finish()
            return
        }

        // Сохранение текущей яркости и увеличение ее — только если не отключено в настройках.
        if (isMaxBrightnessEnabled()) {
            originalBrightness = window.attributes.screenBrightness
            if (originalBrightness == -1f) {
                originalBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
            }
            setBrightness(1.0f) // Максимальная яркость
            brightnessForced = true
        }

        setContent {
            val card by detailViewModel.card.collectAsState()
            val folders by detailViewModel.folders.collectAsState()
            val gradientColor by detailViewModel.gradientColor.collectAsState()
            val foldersEnabled by detailViewModel.foldersEnabled.collectAsState()
            var frontImageUri by remember { mutableStateOf<Uri?>(null) }
            // Обновляем проверку разрешения при изменении состояния
            LaunchedEffect(Unit) {
                if (!isMaxBrightnessEnabled()) return@LaunchedEffect
                if (Settings.System.canWrite(this@CardDetailActivity)) {
                    hasBrightnessPermission = true
                    originalBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                    setBrightness(1.0f)
                }
            }

            val cardNameState = card?.name ?: ""
            val cardCodeState = card?.code ?: ""
            val codeTypeState = card?.type ?: "barcode"
            val cardColorState = card?.color ?: 0xFFFFFFFF.toInt()
            val frontCoverPath = card?.frontCoverPath

            SeaCardTheme {
                val baseColor = Color(cardColorState)
                val backgroundColor = MaterialTheme.colorScheme.background
                val gradientColors = listOf(
                    baseColor,
                    backgroundColor
                )
                // Вычисляем контрастный цвет для текста на основе базового цвета градиента
                val contrastTextColor = getContrastTextColor(baseColor)

                if (card == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    DynamicGradientBackground(colors = gradientColors) {
                        CardDetailScreen(
                            photos = detailViewModel.photos,
                            gradientColor = gradientColor,
                            cardName = cardNameState,
                            cardCode = cardCodeState,
                            codeType = codeTypeState,
                            cardColor = cardColorState,
                            coverAsset = card?.coverAsset,
                            frontCoverPath = frontCoverPath,
                            frontImageUri = frontImageUri,
                            note = card?.note ?: "",
                            backCoverPath = card?.backCoverPath,
                            folderIds = card?.folderIds ?: emptySet(),
                            folders = folders,
                            showFolderPicker = foldersEnabled,
                            onCreateFolder = { name -> detailViewModel.createFolder(name) },
                            onSaveNote = { detailViewModel.updateNote(it) },
                            onBack = { finish() },
                            onDelete = { detailViewModel.deleteCard { setResult(RESULT_OK); finish() } },
                            onEdit = detailViewModel::updateCardFromEdit,
                            topBarContainerColor = Color.Transparent,
                            topBarTextColor = contrastTextColor
                        )
                    }
                }
            }
        }
    }

    /** Повторный тап по виджету: активность уже открыта, переключаем её на нужную карточку. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newCardId = intent.getLongExtra("card_id", -1L)
        if (newCardId >= 0) {
            detailViewModel.openCard(newCardId)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (brightnessForced) setBrightness(originalBrightness)
    }

    private fun setBrightness(brightness: Float) {
        try {
            val layoutParams = window.attributes
            layoutParams.screenBrightness = brightness.coerceIn(0.01f, 1.0f)
            window.attributes = layoutParams
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun isKeepScreenOnEnabled() = application.repositories.settings.keepScreenOn.value

    private fun isMaxBrightnessEnabled() = application.repositories.settings.maxBrightness.value
}
