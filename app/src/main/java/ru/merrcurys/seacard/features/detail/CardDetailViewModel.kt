package ru.merrcurys.seacard.features.detail

import android.app.Application
import ru.merrcurys.seacard.data.repository.repositories
import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import ru.merrcurys.seacard.data.repository.CardEdit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.merrcurys.seacard.domain.entity.Card as CardModel
import ru.merrcurys.seacard.domain.entity.Folder

class CardDetailViewModel(application: Application, initialCardId: Long) : AndroidViewModel(application) {

    private val cards = application.repositories.cards
    private val folderRepository = application.repositories.folders
    val gradientColor = application.repositories.settings.gradientColor
    val foldersEnabled = application.repositories.settings.foldersEnabled
    internal val photos = TemporaryPhotos(application.cacheDir)

    override fun onCleared() {
        photos.close()
        super.onCleared()
    }

    private val _card = MutableStateFlow<CardModel?>(null)
    val card: StateFlow<CardModel?> = _card.asStateFlow()

    val folders: StateFlow<List<Folder>> = folderRepository.folders
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private var cardId: Long = initialCardId
    private val operations = Mutex()

    init {
        openCard(initialCardId)
    }

    /**
     * Открывает карточку: переключает экран и учитывает использование.
     * Вызывается при первом открытии и при повторном тапе по виджету (onNewIntent).
     */
    fun openCard(id: Long) {
        if (id < 0) return
        cardId = id
        _card.value = null
        viewModelScope.launch { operations.withLock { refresh(id) } }
        viewModelScope.launch { cards.recordUse(id) }
    }

    private suspend fun refresh(id: Long) {
        val model = cards.get(id)
        if (cardId == id) _card.value = model
    }

    suspend fun createFolder(rawName: String) = folderRepository.create(rawName)

    fun updateNote(note: String) {
        val id = cardId
        viewModelScope.launch {
            operations.withLock {
                cards.updateNote(id, note)
                refresh(id)
            }
        }
    }

    internal fun updateCardFromEdit(edit: CardEdit, onResult: (Boolean) -> Unit) {
        val id = cardId
        viewModelScope.launch {
            operations.withLock {
                val saved = try {
                    cards.update(id, edit)
                    refresh(id)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    false
                }
                if (cardId == id) onResult(saved)
            }
        }
    }

    fun deleteCard(onDone: () -> Unit) {
        val id = cardId
        viewModelScope.launch {
            operations.withLock {
                cards.delete(setOf(id))
                if (cardId == id) onDone()
            }
        }
    }
}

class CardDetailViewModelFactory(private val application: Application, private val cardId: Long) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = CardDetailViewModel(application, cardId) as T
}
