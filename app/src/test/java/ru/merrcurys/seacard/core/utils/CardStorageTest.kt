package ru.merrcurys.seacard.core.utils

import org.junit.Assert.*
import org.junit.Test
import ru.merrcurys.seacard.data.storage.TemporaryPhotos
import ru.merrcurys.seacard.core.backup.unpackBackup
import ru.merrcurys.seacard.core.backup.validCard
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CardStorageTest {
    private val catalog = "cards/store.webp"

    private fun choose(front: String?, back: String?, exists: Boolean = true) =
        selectCovers(front, back, catalog, { exists }, { "local/$it" }, { "generated" })

    @Test fun catalogOnly() = assertEquals(catalog to null, choose(null, null))

    @Test fun keepCatalogWithBackPhoto() =
        assertEquals(catalog to "local/back", choose(null, "back"))

    @Test fun overrideFrontForOneCard() {
        assertEquals("local/front" to null, choose("front", null))
        assertEquals(catalog to null, choose(null, null))
    }

    @Test fun bothPhotosOverrideCatalog() =
        assertEquals("local/front" to "local/back", choose("front", "back"))

    @Test fun missingAssetKeepsBack() =
        assertEquals("generated" to "local/back", choose(null, "back", false))

    @Test fun onlyNoCodeCardsAllowEmptyCodes() {
        assertTrue(validCard("Store", "", "none"))
        assertFalse(validCard("Store", "", "qr"))
        assertFalse(validCard(" ", "", "none"))
    }

    @Test fun cleanupKeepsSharedFilesAndCatalog() {
        val root = Files.createTempDirectory("seacard").toFile()
        try {
            val covers = root.resolve("covers").apply { mkdir() }
            val shared = covers.resolve("shared.webp").apply { createNewFile() }
            val old = covers.resolve("old.webp").apply { createNewFile() }
            val other = root.resolve("outside.webp").apply { createNewFile() }
            val removed = unusedLocalCovers(covers,
                listOf(old.path, old.path, null, shared.path, catalog, other.path), setOf(shared.path))
            assertEquals(listOf(old), removed)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun cleanOnlyTemporaryPhotos() {
        val cache = Files.createTempDirectory("seacard").toFile()
        try {
            val first = TemporaryPhotos(cache)
            val second = TemporaryPhotos(cache)
            val camera = first.cameraFile()
            val crop = first.cropFile()
            val active = second.cropFile()
            val legacy = listOf("cover_123.jpg", "front_crop_456.webp", "back_crop_789.webp", "crop_123.webp")
                .map { cache.resolve(it).apply { createNewFile() } }
            val unrelated = cache.resolve("cover_preview.jpg").apply { createNewFile() }
            val permanent = cache.resolve("covers").apply { mkdir() }.resolve("photo_1.webp").apply { createNewFile() }

            first.discardCamera(camera.name)
            assertFalse(camera.exists())
            assertTrue(crop.exists())
            first.close()
            assertFalse(camera.exists() || crop.exists())
            assertTrue(active.exists())
            TemporaryPhotos.clearAll(cache)
            TemporaryPhotos.clearAll(cache)
            assertFalse(active.exists())
            assertTrue(legacy.none { it.exists() })
            assertTrue(unrelated.exists() && permanent.exists())
        } finally {
            cache.deleteRecursively()
        }
    }

    private fun archive(vararg entries: Pair<String, String>) = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            for ((key, data) in entries) {
                zip.putNextEntry(ZipEntry(key))
                zip.write(data.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray().inputStream()

    @Test fun extractCoversIndependentlyOfEntryOrder() {
        val dir = Files.createTempDirectory("seacard").toFile()
        try {
            val entries = unpackBackup(archive("covers/0_back.webp" to "back",
                "cards.json" to "[]", "covers/0_front.webp" to "front"), dir)
            assertEquals("back", entries.getValue("covers/0_back.webp").readText())
            assertEquals("front", entries.getValue("covers/0_front.webp").readText())
            assertTrue(entries.values.all { it.parentFile == dir })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectIncompleteBackup() {
        val dir = Files.createTempDirectory("seacard").toFile()
        try {
            unpackBackup(archive("folders.json" to "[]"), dir)
        } finally {
            dir.deleteRecursively()
        }
    }
}
