package ru.merrcurys.seacard.features.scan

import android.app.Application
import ru.merrcurys.seacard.data.repository.repositories
import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import ru.merrcurys.seacard.core.utils.CoverNames
import ru.merrcurys.seacard.core.utils.FolderCreationResult
import ru.merrcurys.seacard.domain.entity.Folder

class ScanCardViewModel(
    application: Application,
    coverAsset: String?,
    initialFolderId: Long? = null
) : AndroidViewModel(application) {

    private val cards = application.repositories.cards
    private val folderRepository = application.repositories.folders
    val gradientColor = application.repositories.settings.gradientColor
    val foldersEnabled = application.repositories.settings.foldersEnabled
    internal val photos = TemporaryPhotos(application.cacheDir)

    override fun onCleared() {
        photos.close()
        super.onCleared()
    }

    val folderIds = MutableStateFlow(
        initialFolderId?.let { setOf(it) } ?: emptySet()
    )

    val folders: StateFlow<List<Folder>> = folderRepository.folders
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    fun setFolderIds(ids: Set<Long>) {
        folderIds.value = ids
    }

    suspend fun createFolder(rawName: String): FolderCreationResult {
        val result = folderRepository.create(rawName)
        if (result is FolderCreationResult.Success) {
            folderIds.value = folderIds.value + result.folder.id
        }
        return result
    }

    val initialCardName: String = coverAsset?.let {
        val fileName = it.substringAfterLast('/')
        CoverNames.coverNameMap[fileName] ?: fileName.substringBeforeLast('.')
    } ?: ""

    val cardName = MutableStateFlow(initialCardName)
    val cardCode = MutableStateFlow("")
    val selectedColor = MutableStateFlow(0xFFFFFFFF.toInt())
    val scanned = MutableStateFlow(false)
    val scanSuccess = MutableStateFlow(false)
    val codeTypeState = MutableStateFlow("")
    private val saving = MutableStateFlow(false)
    val selectedAsset = MutableStateFlow(coverAsset)
    // true — форма «Добавить карту» открыта (любой способ добавления)
    val manualMode = MutableStateFlow(false)

    val frontCoverUri = MutableStateFlow<Uri?>(null)
    val backCoverUri = MutableStateFlow<Uri?>(null)

    fun setCardName(name: String) { cardName.value = name }
    fun setCardCode(code: String) { cardCode.value = code }
    fun setSelectedColor(color: Int) { selectedColor.value = color }
    fun setScanned(value: Boolean) { scanned.value = value }
    fun setScanSuccess(value: Boolean) { scanSuccess.value = value }
    fun setCodeType(type: String) { codeTypeState.value = type }

    /** Открывает форму «Добавить карту» для ручного ввода. */
    fun enterManualMode(code: String = "", codeType: String = "") {
        cardCode.value = code
        codeTypeState.value = when {
            codeType.isNotBlank() -> codeType
            code.isNotBlank() -> detectCodeType(code)
            else -> "code128"
        }
        scanned.value = true
        scanSuccess.value = false
        manualMode.value = true
    }

    /** Переводит ViewModel в режим карты без штрих-кода. */
    fun enterNoCodeMode() {
        cardCode.value = ""
        codeTypeState.value = "none"
        scanned.value = true
        scanSuccess.value = false
        manualMode.value = true
    }

    fun onScanResult(code: String, type: String) {
        cardCode.value = code
        codeTypeState.value = type
        scanSuccess.value = true
        scanned.value = true
    }

    fun setFrontCoverUri(uri: Uri) { frontCoverUri.value = uri }

    fun removeFrontCover() {
        if (frontCoverUri.value != null) frontCoverUri.value = null
        else selectedAsset.value = null
    }

    fun setBackCoverUri(uri: Uri?) { backCoverUri.value = uri }

    suspend fun saveCard(name: String, code: String, type: String, color: Int): Boolean {
        if (!saving.compareAndSet(false, true)) return false
        val front = frontCoverUri.value
        val back = backCoverUri.value
        val asset = selectedAsset.value
        val selectedFolders = folderIds.value
        return try {
            cards.add(name, code, type, color, front, back, asset, selectedFolders)
            true
        } catch (e: Exception) {
            saving.value = false
            throw e
        }
    }

    companion object {
        fun detectCodeType(code: String): String = when {
            code.all { it.isDigit() } && code.length == 13 -> "ean13"
            code.all { it.isDigit() } && code.length == 12 -> "upca"
            code.all { it.isDigit() } && code.length == 8 -> "ean8"
            code.all { it.isDigit() } -> "code128"
            else -> "qr"
        }
    }
}

class ScanCardViewModelFactory(
    private val application: Application,
    private val coverAsset: String?,
    private val initialFolderId: Long? = null
) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
        ScanCardViewModel(application, coverAsset, initialFolderId) as T
}
