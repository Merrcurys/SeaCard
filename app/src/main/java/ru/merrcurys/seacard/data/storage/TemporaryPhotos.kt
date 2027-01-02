package ru.merrcurys.seacard.data.storage

import java.io.File
import java.util.UUID

/** Одна сессия на форму. Постоянные обложки и URI галереи сюда не попадают. */
internal class TemporaryPhotos(cache: File) : AutoCloseable {
    private val directory = File(File(cache, ROOT), UUID.randomUUID().toString())

    fun cameraFile(): File = newFile("camera_", ".jpg")
    fun cropFile(): File = newFile("crop_", ".webp")

    fun discardCamera(name: String) {
        val file = File(directory, name)
        if (file.parentFile == directory && name.startsWith("camera_") && name.endsWith(".jpg")) {
            file.delete()
        }
    }

    private fun newFile(prefix: String, suffix: String): File {
        directory.mkdirs()
        return File.createTempFile(prefix, suffix, directory)
    }

    override fun close() = clear()

    fun clear() {
        directory.deleteRecursively()
    }

    companion object {
        private const val ROOT = "card_photos"
        private val legacy = Regex("""cover_[0-9]+[.]jpg|(?:(?:front|back)_)?crop_-?[0-9]+[.]webp""")

        fun clearAll(cache: File) {
            val photos = File(cache, ROOT)
            check(photos.deleteRecursively()) { "Не удалось очистить временные фотографии" }
            cache.listFiles()?.forEach { file ->
                if (file.isFile && legacy.matches(file.name)) {
                    check(file.delete() || !file.exists()) { "Не удалось удалить временный снимок" }
                }
            }
        }
    }
}
