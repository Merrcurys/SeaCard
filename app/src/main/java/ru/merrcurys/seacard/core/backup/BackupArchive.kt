package ru.merrcurys.seacard.core.backup

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

internal fun validCard(name: String, code: String, type: String) =
    name.isNotBlank() && (code.isNotBlank() || type == "none")

/** Keep only metadata in memory. Archive paths are lookup keys, never local filenames. */
internal fun unpackBackup(input: InputStream, directory: File): Map<String, File> {
    val entries = mutableMapOf<String, File>()
    val buffer = ByteArray(32 * 1024)
    var remaining = 1024L * 1024 * 1024
    var count = 0
    ZipInputStream(input).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            require(++count <= 20000) { "Слишком много файлов в архиве" }
            val key = entry.name
            require(key.length <= 512 && key !in entries) { "Некорректное имя файла в архиве" }
            val metadata = key == "cards.json" || key == "folders.json"
            val keep = !entry.isDirectory && (metadata || key.startsWith("covers/"))
            val output = if (keep) File(directory, count.toString()).also { entries[key] = it } else null
            var available = (if (metadata) 8 else 32) * 1024 * 1024
            output?.outputStream().use { out ->
                while (true) {
                    val bytes = zip.read(buffer)
                    if (bytes < 0) break
                    available -= bytes
                    remaining -= bytes
                    require(available >= 0 && remaining >= 0) { "Архив слишком большой" }
                    out?.write(buffer, 0, bytes)
                }
            }
        }
    }
    require("cards.json" in entries) { "В архиве нет cards.json" }
    return entries
}
