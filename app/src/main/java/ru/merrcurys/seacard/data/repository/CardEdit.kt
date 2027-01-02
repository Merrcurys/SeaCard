package ru.merrcurys.seacard.data.repository

import android.net.Uri

internal data class CardEdit(
    val name: String,
    val code: String,
    val type: String,
    val color: Int,
    val front: CoverChange,
    val back: CoverChange,
    val folderIds: Set<Long>
)

internal sealed interface CoverChange {
    data object Keep : CoverChange
    data object Remove : CoverChange
    data class Replace(val uri: Uri) : CoverChange

    companion object {
        fun from(initial: Uri?, selected: Uri?, removed: Boolean): CoverChange = when {
            removed -> Remove
            selected != null && selected != initial -> Replace(selected)
            else -> Keep
        }
    }
}
