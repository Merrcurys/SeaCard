package ru.merrcurys.seacard.features.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.core.utils.CardSortUtil
import ru.merrcurys.seacard.core.utils.FolderCreationResult
import ru.merrcurys.seacard.core.utils.SortType
import ru.merrcurys.seacard.data.repository.repositories
import ru.merrcurys.seacard.domain.entity.Folder
import ru.merrcurys.seacard.features.main.folders.TabSelection
import ru.merrcurys.seacard.domain.entity.Card as CardModel

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = application.repositories.settings
    private val cardRepository = application.repositories.cards
    private val folderRepository = application.repositories.folders
    private val _cardsFromDbReady = MutableStateFlow(false)
    val cardsFromDbReady = _cardsFromDbReady.asStateFlow()

    private val cardsFromDb = cardRepository.cards
        .onEach { _cardsFromDbReady.value = true }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val sortType = settings.sortType
    val gridColumns = settings.gridColumns
    val gradientColor = settings.gradientColor
    val foldersEnabled = settings.foldersEnabled
    val showCoverPicker = MutableStateFlow(false)

    private val _selectedTab = MutableStateFlow(TabSelection.fromPrefValue(settings.selectedFolder))
    val selectedTab: StateFlow<TabSelection> = _selectedTab.asStateFlow()

    val folders: StateFlow<List<Folder>> = folderRepository.folders.onEach { list ->
        val selected = _selectedTab.value as? TabSelection.Folder ?: return@onEach
        if (list.none { it.id == selected.id }) selectTab(TabSelection.All)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val totalCardCount: StateFlow<Int> = cardsFromDb
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0
        )

    val folderCardCounts: StateFlow<Map<Long?, Int>> = cardsFromDb
        .map { cards ->
            val counts = mutableMapOf<Long?, Int>()
            cards.forEach { card ->
                if (card.folderIds.isEmpty()) {
                    counts[null] = (counts[null] ?: 0) + 1
                } else {
                    card.folderIds.forEach { folderId ->
                        counts[folderId] = (counts[folderId] ?: 0) + 1
                    }
                }
            }
            counts
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyMap()
        )

    val cards: StateFlow<List<CardModel>> =
        combine(cardsFromDb, sortType, selectedTab, foldersEnabled) { list, sort, tab, enabled ->
            val filtered = if (!enabled) {
                list
            } else {
                when (tab) {
                    TabSelection.All -> list
                    is TabSelection.Folder -> list.filter { tab.id in it.folderIds }
                }
            }
            CardSortUtil.sorted(filtered, sort.name)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun selectTab(tab: TabSelection) {
        _selectedTab.value = tab
        settings.selectedFolder = tab.toPrefValue()
    }

    suspend fun createFolder(rawName: String): FolderCreationResult {
        val result = folderRepository.create(rawName)
        if (result is FolderCreationResult.Success) selectTab(TabSelection.Folder(result.folder.id))
        return result
    }

    suspend fun renameFolder(id: Long, rawName: String) = folderRepository.renameFolder(id, rawName)

    fun reorderFolders(orderedIds: List<Long>) {
        viewModelScope.launch { folderRepository.reorder(orderedIds) }
    }

    fun deleteFolder(id: Long) {
        viewModelScope.launch { folderRepository.delete(id) }
    }

    fun setCardsInFolder(cardIds: Collection<Long>, folderId: Long, inFolder: Boolean) {
        viewModelScope.launch { folderRepository.setCardsInFolder(cardIds, folderId, inFolder) }
    }

    fun setSortType(type: SortType) = settings.setSortType(type)

    fun setShowCoverPicker(show: Boolean) {
        showCoverPicker.value = show
    }

    fun reorderCards(orderedCards: List<CardModel>) {
        val previousSort = sortType.value
        viewModelScope.launch { cardRepository.reorder(orderedCards.map { it.id }, previousSort) }
    }

    fun deleteCards(cardsToDelete: List<CardModel>) {
        viewModelScope.launch { cardRepository.delete(cardsToDelete.map { it.id }.toSet()) }
    }
}
