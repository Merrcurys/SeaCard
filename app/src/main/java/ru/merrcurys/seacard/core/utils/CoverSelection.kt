package ru.merrcurys.seacard.core.utils

import java.io.File

internal fun <T> selectCovers(
    front: T?,
    back: T?,
    asset: String?,
    assetExists: (String) -> Boolean,
    photo: (T) -> String,
    generate: () -> String
): Pair<String, String?> {
    val face = front?.let(photo) ?: asset?.takeIf(assetExists) ?: generate()
    return face to back?.let(photo)
}

internal fun unusedLocalCovers(directory: File, paths: Collection<String?>, used: Set<String>): List<File> =
    paths.filterNotNull().distinct()
        .filterNot { it in used }
        .map { File(it) }
        .filter { it.parentFile == directory && it.isFile }
