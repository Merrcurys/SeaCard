package ru.merrcurys.seacard.data.repository

import android.app.Application
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.db.AppDatabase
import ru.merrcurys.seacard.core.db.CardEntity
import ru.merrcurys.seacard.core.db.CardFolderRefEntity
import ru.merrcurys.seacard.core.utils.CardReorderUtil
import ru.merrcurys.seacard.core.utils.CardSortUtil
import ru.merrcurys.seacard.core.utils.ColorCoverGenerator
import ru.merrcurys.seacard.core.utils.SortType
import ru.merrcurys.seacard.core.utils.selectCovers
import ru.merrcurys.seacard.data.storage.CoverStorage
import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import ru.merrcurys.seacard.data.storage.deleteUnusedCovers
import ru.merrcurys.seacard.domain.entity.Card
import ru.merrcurys.seacard.widget.SeaCardAppWidgetProvider

internal class CardRepository(
    private val app: Application,
    private val db: AppDatabase,
    private val settings: SettingsRepository
) {
    private val dao = db.cardDao()
    private val refDao = db.cardFolderRefDao()

    val cards = combine(dao.getAllFlow(), refDao.getAllFlow()) { entities, refs ->
        val byCard = refs.groupBy({ it.cardId }, { it.folderId })
        entities.map { row -> row.toCard().copy(folderIds = byCard[row.id].orEmpty().toSet()) }
    }.flowOn(Dispatchers.Default)

    suspend fun sortedCards(): List<Card> =
        CardSortUtil.sorted(dao.getAll().map { it.toCard() }, settings.sortType.value.name)

    suspend fun get(id: Long): Card? = db.withTransaction {
        dao.getById(id)?.toCard()?.copy(folderIds = refDao.getFolderIds(id).toSet())
    }

    suspend fun updateNote(id: Long, note: String) = dao.updateNote(id, note)

    suspend fun recordUse(id: Long) {
        dao.incrementUsage(id)
        if (settings.sortType.value == SortType.USAGE_FREQ) SeaCardAppWidgetProvider.notifyDataChanged(app)
    }

    suspend fun reorder(visibleIds: List<Long>, previousSort: SortType) {
        if (visibleIds.isEmpty()) return
        db.withTransaction {
            val all = CardSortUtil.sorted(dao.getAll().map { it.toCard() }, previousSort.name)
            val positions = CardReorderUtil.assignSlots(all.map { it.id }, visibleIds)
            for (card in all) {
                val position = positions[card.id] ?: continue
                if (position != card.sortOrder) dao.updateSortOrder(card.id, position)
            }
        }
        settings.setSortType(SortType.CUSTOM)
    }

    suspend fun add(
        name: String, code: String, type: String, color: Int,
        front: Uri?, back: Uri?, asset: String?, selectedFolders: Set<Long>
    ) = withContext(Dispatchers.IO) {
        val normalizedName = normalizeName(name)
        require(normalizedName.isNotBlank() && (type == "none" || code.isNotBlank()))
        CoverStorage(app).save {
            val (frontPath, backPath) = selectCovers(
                front, back, asset,
                assetExists = { path ->
                    try {
                        app.assets.open(path).use { true }
                    } catch (_: java.io.IOException) {
                        false
                    }
                },
                photo = this::photo,
                generate = { generated(normalizedName, color) }
            )
            val timestamp = System.currentTimeMillis()
            commit(db) {
                val id = dao.insert(CardEntity(
                    name = normalizedName, code = code, type = type,
                    addTime = timestamp, usageCount = 0, color = color,
                    frontCoverPath = frontPath, backCoverPath = backPath,
                    note = null, sortOrder = -timestamp
                ))
                if (selectedFolders.isNotEmpty()) {
                    refDao.insertAll(selectedFolders.map { CardFolderRefEntity(id, it) })
                }
            }
        }
        SeaCardAppWidgetProvider.notifyDataChanged(app)
    }

    suspend fun update(id: Long, edit: CardEdit) = withContext(Dispatchers.IO) {
        val (name, code, type, color, frontChange, backChange, folderIds) = edit
        val original = checkNotNull(dao.getById(id))
        val normalized = normalizeName(name)
        val oldFront = original.frontCoverPath
        val oldBack = original.backCoverPath
        CoverStorage(app).save {
            val front = when (frontChange) {
                CoverChange.Remove -> generated(normalized, color)
                is CoverChange.Replace -> photo(frontChange.uri)
                CoverChange.Keep -> {
                    val changed = color != original.color || normalized != original.name
                    if (changed && oldFront != null && ColorCoverGenerator.isGeneratedColorCover(oldFront, original.color)) {
                        generated(normalized, color)
                    } else oldFront
                }
            }
            val back = when (backChange) {
                CoverChange.Keep -> oldBack
                CoverChange.Remove -> null
                is CoverChange.Replace -> photo(backChange.uri)
            }
            commit(db) {
                val current = checkNotNull(dao.getById(id))
                dao.update(current.copy(
                    name = normalized, code = code, type = type, color = color,
                    frontCoverPath = front, backCoverPath = back
                ))
                refDao.deleteByCard(id)
                if (folderIds.isNotEmpty()) {
                    refDao.insertAll(folderIds.map { CardFolderRefEntity(id, it) })
                }
            }
        }
        db.deleteUnusedCovers(app, listOf(oldFront, oldBack))
        SeaCardAppWidgetProvider.notifyDataChanged(app)
    }

    private fun normalizeName(name: String) =
        name.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")

    suspend fun delete(ids: Set<Long>) = deleteCards(ids)

    suspend fun deleteAll() = deleteCards(null)

    private suspend fun deleteCards(ids: Set<Long>?) = withContext(Dispatchers.IO) {
        val paths = db.withTransaction {
            val cards = if (ids == null) dao.getAll() else ids.mapNotNull { dao.getById(it) }
            if (ids == null) {
                refDao.deleteAll()
                dao.deleteAll()
            } else {
                for (id in ids) {
                    refDao.deleteByCard(id)
                    dao.deleteById(id)
                }
            }
            cards.flatMap { listOf(it.frontCoverPath, it.backCoverPath) }
        }
        db.deleteUnusedCovers(app, paths)
        if (ids == null) TemporaryPhotos.clearAll(app.cacheDir)
        SeaCardAppWidgetProvider.notifyDataChanged(app)
    }
}
