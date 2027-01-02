package ru.merrcurys.seacard.features.main

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.design.GradientBackground
import ru.merrcurys.seacard.core.design.SeaCardTheme
import ru.merrcurys.seacard.core.design.applySeaCardSystemBarColors
import ru.merrcurys.seacard.core.play.PlayInAppUpdateController
import ru.merrcurys.seacard.core.play.PlayReviewHelper
import ru.merrcurys.seacard.core.rustore.RuStoreInAppUpdateController
import ru.merrcurys.seacard.core.rustore.RuStoreReviewHelper
import ru.merrcurys.seacard.core.store.AppInstallSource
import ru.merrcurys.seacard.features.detail.CardDetailActivity
import ru.merrcurys.seacard.features.main.folders.folderIdOrNull
import ru.merrcurys.seacard.features.scan.ScanCardActivity
import ru.merrcurys.seacard.features.settings.SettingsActivity
import ru.merrcurys.seacard.widget.SeaCardAppWidgetProvider

private const val IN_APP_REVIEW_LOG_TAG = "InAppReview"

class MainActivity : ComponentActivity() {

    private var playUpdateController: PlayInAppUpdateController? = null
    private var ruStoreUpdateController: RuStoreInAppUpdateController? = null
    private val installSource: AppInstallSource by lazy { AppInstallSource.detect(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySeaCardSystemBarColors()

        when (installSource) {
            AppInstallSource.GOOGLE_PLAY ->
                playUpdateController = PlayInAppUpdateController(this).also { it.checkOnLaunch() }
            AppInstallSource.RU_STORE ->
                ruStoreUpdateController = RuStoreInAppUpdateController(this).also { it.checkOnLaunch() }
            AppInstallSource.UNKNOWN -> Unit
        }

        // Самовосстановление виджета при открытии приложения. Раньше вызов был в
        // SeaCardApplication.onCreate и срабатывал на любом старте процесса — включая
        // старт только ради обновления виджета, из-за чего процесс сам себе слал
        // повторный APPWIDGET_UPDATE. Теперь лечим только при реальном открытии UI.
        SeaCardAppWidgetProvider.notifyDataChanged(this)

        setContent {
            val viewModel: MainViewModel = viewModel()
            val cards by viewModel.cards.collectAsStateWithLifecycle(initialValue = emptyList())
            val cardsFromDbReady by viewModel.cardsFromDbReady.collectAsStateWithLifecycle(initialValue = false)
            val currentSortType by viewModel.sortType.collectAsStateWithLifecycle()
            val showCoverPicker by viewModel.showCoverPicker.collectAsStateWithLifecycle()
            val gridColumns by viewModel.gridColumns.collectAsStateWithLifecycle()
            val gradientColor by viewModel.gradientColor.collectAsStateWithLifecycle()
            val folders by viewModel.folders.collectAsStateWithLifecycle()
            val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
            val folderCardCounts by viewModel.folderCardCounts.collectAsStateWithLifecycle()
            val totalCardCount by viewModel.totalCardCount.collectAsStateWithLifecycle()
            val foldersEnabled by viewModel.foldersEnabled.collectAsStateWithLifecycle()

            val scanCardLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
            val cardDetailLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
            val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
            val context = this@MainActivity

            LaunchedEffect(installSource) {
                if (installSource == AppInstallSource.UNKNOWN) return@LaunchedEffect

                Log.i(
                    IN_APP_REVIEW_LOG_TAG,
                    "Ожидание: главный экран (!picker) и карт >= 5, магазин=$installSource, сейчас карт=$totalCardCount",
                )
                snapshotFlow { !showCoverPicker && totalCardCount >= 5 }
                    .first { it }
                Log.i(IN_APP_REVIEW_LOG_TAG, "Условие выполнено, запрос отзыва ($installSource)")
                when (installSource) {
                    AppInstallSource.GOOGLE_PLAY -> PlayReviewHelper.tryLaunchReview(this@MainActivity)
                    AppInstallSource.RU_STORE -> RuStoreReviewHelper.tryLaunchReview(this@MainActivity)
                    AppInstallSource.UNKNOWN -> Unit
                }
            }

            SeaCardTheme {
                GradientBackground(gradientColor = gradientColor) {
                    if (showCoverPicker) {
                        CardCoverPickerScreen(
                            gradientColor = gradientColor,
                            onCoverSelected = { coverAsset: String? ->
                                viewModel.setShowCoverPicker(false)
                                val intent = Intent(context, ScanCardActivity::class.java)
                                if (coverAsset != null) intent.putExtra("cover_asset", coverAsset)
                                if (foldersEnabled) {
                                    selectedTab.folderIdOrNull()?.let { folderId ->
                                        intent.putExtra("folder_id", folderId)
                                    }
                                }
                                scanCardLauncher.launch(intent)
                            },
                            onBack = { viewModel.setShowCoverPicker(false) }
                        )
                    } else {
                        MainScreen(
                            cards = cards,
                            cardsFromDbReady = cardsFromDbReady,
                            currentSortType = currentSortType,
                            gridColumns = gridColumns,
                            gradientColor = gradientColor,
                            folders = folders,
                            selectedTab = selectedTab,
                            folderCardCounts = folderCardCounts,
                            hasAnyCards = totalCardCount > 0,
                            foldersEnabled = foldersEnabled,
                            onAddCard = { viewModel.setShowCoverPicker(true) },
                            onCardClick = { card ->
                                // Счётчик использования увеличивается при открытии CardDetailActivity
                                // (в т.ч. при клике по карточке из виджета).
                                cardDetailLauncher.launch(Intent(context, CardDetailActivity::class.java).apply { putExtra("card_id", card.id) })
                            },
                            onSettingsClick = { settingsLauncher.launch(Intent(context, SettingsActivity::class.java)) },
                            onSortTypeChange = { viewModel.setSortType(it) },
                            onReorderCards = { viewModel.reorderCards(it) },
                            onDeleteCards = { viewModel.deleteCards(it) },
                            onTabSelected = { viewModel.selectTab(it) },
                            onCreateFolder = { viewModel.createFolder(it) },
                            onRenameFolder = { id, name -> viewModel.renameFolder(id, name) },
                            onDeleteFolder = { viewModel.deleteFolder(it) },
                            onReorderFolders = { viewModel.reorderFolders(it) },
                            onSetCardsFolder = { ids, folderId, inFolder ->
                                viewModel.setCardsInFolder(ids, folderId, inFolder)
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        playUpdateController?.dispose()
        ruStoreUpdateController?.dispose()
        super.onDestroy()
    }
}
