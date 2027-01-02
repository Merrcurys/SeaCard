package ru.merrcurys.seacard.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import ru.merrcurys.seacard.data.repository.repositories
import android.content.Intent
import android.util.Log
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import kotlinx.coroutines.runBlocking
import ru.merrcurys.seacard.domain.entity.Card

/**
 * Ленивая фабрика виджета для API ≤ 30: RemoteViews и обложка строятся только для
 * той ячейки, которую запрашивает лончер (`getViewAt`).
 *
 * На API 31+ этот путь не используется — провайдер отправляет RemoteCollectionItems
 * напрямую (см. [SeaCardWidgetData]).
 */
class SeaCardRemoteViewsFactory(
    private val context: Context,
    private val widgetId: Int
) : RemoteViewsService.RemoteViewsFactory {

    private var legacyWidthDp: Float? = null

    private fun cellWidthDp(): Float {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val config = context.resources.configuration
        val widthKey = if (config.orientation == Configuration.ORIENTATION_LANDSCAPE)
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        val width = options.getInt(widthKey).takeIf { it > 0 } ?: config.screenWidthDp
        val columns = context.repositories.settings.widgetColumns.value
        // Отступы виджета 12dp, промежутки 8dp, отступы элемента 2dp.
        return ((width - 24f - 8f * (columns - 1)) / columns - 4f).coerceAtLeast(1f)
    }

    private var cards: List<Card> = emptyList()

    // onCreate() вызывается на главном потоке прямо из onBind(), поэтому тяжёлую работу
    // (запрос к Room) здесь не делаем — иначе лончер может не дождаться сервиса
    // и показать «Не удалось загрузить виджет». Данные грузит onDataSetChanged().
    override fun onCreate() = Unit

    override fun onDataSetChanged() = loadCards()

    /** Данные грузим с защитой: сбой не должен ронять процесс приложения при обновлении виджета. */
    private fun loadCards() {
        cards = try {
            if (Build.VERSION.SDK_INT < 31) legacyWidthDp = cellWidthDp()
            runBlocking { SeaCardWidgetData.loadCards(context) }
        } catch (t: Throwable) {
            Log.e(TAG, "loadCards failed", t)
            // Не превращаем временный сбой БД в пустой виджет: оставляем предыдущий список.
            cards
        }
    }

    override fun onDestroy() {
        cards = emptyList()
    }

    override fun getCount(): Int = cards.size

    // null здесь недопустим: на Android 16+ один null-элемент ломает всю коллекцию.
    override fun getViewAt(position: Int): RemoteViews {
        val card = cards.getOrNull(position) ?: return SeaCardWidgetData.buildPlaceholderItem(context)
        return SeaCardWidgetData.buildItem(context, card, legacyWidthDp)
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = cards.getOrNull(position)?.id ?: position.toLong()

    override fun hasStableIds(): Boolean = true

    private companion object {
        private const val TAG = "SeaCardWidget"
    }
}
