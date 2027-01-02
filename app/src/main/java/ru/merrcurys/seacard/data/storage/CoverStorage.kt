package ru.merrcurys.seacard.data.storage

import ru.merrcurys.seacard.core.utils.ColorCoverGenerator
import ru.merrcurys.seacard.core.utils.CoverBitmapStorage
import ru.merrcurys.seacard.core.utils.unusedLocalCovers

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import ru.merrcurys.seacard.core.db.AppDatabase
import java.io.File
import java.io.IOException

/** При сбое удаляем только файлы текущей операции. */
internal class CoverStorage(private val context: Context) {
    private val pending = mutableListOf<File>()

    private fun allocate(prefix: String): File {
        val dir = File(context.filesDir, "covers")
        dir.mkdirs()
        return File.createTempFile(prefix, ".webp", dir).also { pending.add(it) }
    }

    fun photo(uri: Uri): String {
        val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: throw IOException("Не удалось прочитать фотографию")
        val file = allocate("photo_")
        if (!CoverBitmapStorage.saveBitmapAsWebpFile(file, bitmap)) throw IOException("Ошибка записи фотографии")
        return file.absolutePath
    }

    fun generated(name: String, color: Int): String =
        ColorCoverGenerator.generateAndSaveAsWebp(context, name, color, allocate("color_").name)
            ?: throw IOException("Ошибка записи обложки")

    fun restore(source: File, photo: Boolean): String {
        val file = allocate(if (photo) "photo_" else "restored_")
        source.inputStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        return file.absolutePath
    }

    suspend fun <T> save(block: suspend CoverStorage.() -> T): T {
        try {
            return block()
        } finally {
            pending.forEach { it.delete() }
        }
    }

    // После фиксации в Room отмена корутины не должна удалить сохранённые файлы.
    suspend fun commit(db: AppDatabase, block: suspend () -> Unit) = withContext(NonCancellable) {
        db.withTransaction { block() }
        pending.clear()
    }
}

internal suspend fun AppDatabase.deleteUnusedCovers(context: Context, paths: Collection<String?>) {
    val directory = File(context.filesDir, "covers")
    val used = cardDao().usedCoverPaths().toSet()
    unusedLocalCovers(directory, paths, used).forEach { it.delete() }
}
