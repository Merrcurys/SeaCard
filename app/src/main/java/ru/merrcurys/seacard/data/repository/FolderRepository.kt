package ru.merrcurys.seacard.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import ru.merrcurys.seacard.core.db.AppDatabase
import ru.merrcurys.seacard.core.db.CardFolderRefEntity
import ru.merrcurys.seacard.core.db.createWithValidation
import ru.merrcurys.seacard.core.utils.FolderCreationResult
import ru.merrcurys.seacard.core.utils.FolderNameValidator

internal class FolderRepository(private val db: AppDatabase) {
    private val folderDao = db.cardFolderDao()
    private val refDao = db.cardFolderRefDao()
    val folders = folderDao.getAllFlow().map { rows -> rows.map { it.toFolder() } }

    suspend fun create(name: String): FolderCreationResult = db.withTransaction {
        folderDao.createWithValidation(name)
    }

    suspend fun renameFolder(id: Long, rawName: String): FolderCreationResult = db.withTransaction {
        val existing = folderDao.getAll()
        val folder = existing.firstOrNull { it.id == id }
            ?: return@withTransaction FolderCreationResult.Failure("Вкладка не найдена")
        val normalized = FolderNameValidator.normalize(rawName)
        FolderNameValidator.validate(
            raw = normalized,
            existing = existing.map { it.id to it.name },
            selfId = id
        )?.let { return@withTransaction FolderCreationResult.Failure(it.message) }

        val updated = folder.copy(name = normalized)
        folderDao.update(updated)
        FolderCreationResult.Success(updated.toFolder())
    }

    suspend fun reorder(orderedIds: List<Long>) = db.withTransaction {
        val byId = folderDao.getAll().associateBy { it.id }
        orderedIds.forEachIndexed { index, id ->
            val folder = byId[id] ?: return@forEachIndexed
            if (folder.sortOrder != index.toLong()) {
                folderDao.update(folder.copy(sortOrder = index.toLong()))
            }
        }
    }

    suspend fun delete(id: Long) = db.withTransaction {
        refDao.deleteByFolder(id)
        folderDao.deleteById(id)
    }

    /** Добавляет карты в папку или убирает из неё, не затрагивая другие папки. */
    suspend fun setCardsInFolder(cardIds: Collection<Long>, folderId: Long, inFolder: Boolean) {
        if (cardIds.isEmpty()) return
        db.withTransaction {
            if (inFolder) {
                if (folderDao.getById(folderId) == null) return@withTransaction
                refDao.insertAll(cardIds.map { CardFolderRefEntity(it, folderId) })
            } else {
                cardIds.forEach { id -> refDao.deleteRef(id, folderId) }
            }
        }
    }
}
