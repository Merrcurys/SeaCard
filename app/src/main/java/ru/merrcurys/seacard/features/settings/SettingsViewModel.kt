package ru.merrcurys.seacard.features.settings

import android.app.Application
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import ru.merrcurys.seacard.data.repository.repositories

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repositories = application.repositories
    private val settings = repositories.settings
    val gradientColor = settings.gradientColor
    val gridColumns = settings.gridColumns
    val widgetColumns = settings.widgetColumns
    val pauseNfc = settings.pauseNfc
    val keepScreenOn = settings.keepScreenOn
    val maxBrightness = settings.maxBrightness
    val foldersEnabled = settings.foldersEnabled

    fun setGradientColor(color: Color) = settings.setGradientColor(color)
    fun setGridColumns(columns: Int) = settings.setGridColumns(columns)
    fun setWidgetColumns(columns: Int) = settings.setWidgetColumns(columns)
    fun setPauseNfc(enabled: Boolean) = settings.setPauseNfc(enabled)
    fun setKeepScreenOn(enabled: Boolean) = settings.setKeepScreenOn(enabled)
    fun setMaxBrightness(enabled: Boolean) = settings.setMaxBrightness(enabled)
    fun setFoldersEnabled(enabled: Boolean) = settings.setFoldersEnabled(enabled)

    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val results = Channel<String>(Channel.BUFFERED)
    val messages = results.receiveAsFlow()

    fun export(uri: Uri) = perform {
        repositories.backups.export(uri)
        "Бэкап экспортирован (карточки и обложки)"
    }

    fun restore(uri: Uri) = perform {
        val (imported, errors) = repositories.backups.restore(uri)
        if (errors.isEmpty()) "Импортировано карт: $imported"
        else "Импортировано: $imported. Ошибки: " + errors.take(3).joinToString()
    }

    fun deleteAll() = perform {
        repositories.cards.deleteAll()
        "Все карты удалены"
    }

    private fun perform(operation: suspend () -> String) {
        if (!_busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                results.send(operation())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                results.send("Ошибка: " + e.localizedMessage)
            } finally {
                _busy.value = false
            }
        }
    }
}
