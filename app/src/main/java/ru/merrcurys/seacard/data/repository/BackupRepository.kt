package ru.merrcurys.seacard.data.repository

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.backup.BackupManager
import ru.merrcurys.seacard.core.db.AppDatabase
import ru.merrcurys.seacard.core.db.CardEntity
import ru.merrcurys.seacard.core.utils.CoverNames
import ru.merrcurys.seacard.widget.SeaCardAppWidgetProvider

internal class BackupRepository(private val context: Context, private val db: AppDatabase) {
    suspend fun export(uri: Uri) = withContext(Dispatchers.IO) {
        val (cards, folders, refs) = db.withTransaction {
            Triple(db.cardDao().getAll(), db.cardFolderDao().getAll(), db.cardFolderRefDao().getAll())
        }
        checkNotNull(context.contentResolver.openOutputStream(uri)) { "Не удалось открыть файл" }.use { out ->
            BackupManager.exportToZip(context, cards, folders, refs, out)
        }
    }

    suspend fun restore(uri: Uri): Pair<Int, List<String>> = withContext(Dispatchers.IO) {
        checkNotNull(context.contentResolver.openInputStream(uri)) { "Не удалось открыть файл" }
            .buffered().use { input ->
                input.mark(2)
                val zip = input.read() == 0x50 && input.read() == 0x4B
                input.reset()
                if (zip) BackupManager.importFromZip(context, input)
                else input.bufferedReader().useLines { importLegacyTxt(it) }
            }
    }

    /** Импорт из старого формата TXT (построчно name|code|type|...). Без обложек. */
    private suspend fun importLegacyTxt(lines: Sequence<String>): Pair<Int, List<String>> {
        val dao = db.cardDao()
        val assetList = context.assets.list("cards")?.toSet() ?: emptySet()
        val errors = mutableListOf<String>()
        var imported = 0
        lines.forEach { line ->
            val parts = line.split("|")
            if (parts.size >= 2) {
                val name = parts[0]
                val code = parts[1]
                val type = parts.getOrNull(2) ?: "barcode"
                if (dao.getByNameCodeType(name, code, type) != null) return@forEach
                val coverAsset = if (parts.size >= 7) parts[6] else null
                val fixedCover = if (coverAsset != null && coverAsset.startsWith("cards/") && assetList.contains(coverAsset.removePrefix("cards/"))) {
                    coverAsset
                } else {
                    val found = CoverNames.coverNameMap.entries.find { it.value.equals(name, ignoreCase = true) }?.key
                    if (found != null) "cards/$found" else null
                }
                val addTime = parts.getOrNull(3)?.toLongOrNull() ?: System.currentTimeMillis()
                val usageCount = parts.getOrNull(4)?.toIntOrNull() ?: 0
                val color = parts.getOrNull(5)?.toIntOrNull() ?: 0xFFFFFFFF.toInt()
                try {
                    dao.insert(CardEntity(
                        name = name,
                        code = code,
                        type = type,
                        addTime = addTime,
                        usageCount = usageCount,
                        color = color,
                        frontCoverPath = fixedCover,
                        backCoverPath = null,
                        note = null
                    ))
                    imported++
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    errors.add(name)
                }
            } else if (line.isNotBlank()) {
                errors.add(line)
            }
        }
        if (imported > 0) SeaCardAppWidgetProvider.notifyDataChanged(context)
        return Pair(imported, errors)
    }
}
