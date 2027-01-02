package ru.merrcurys.seacard.core.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.merrcurys.seacard.domain.entity.Card

class CardReorderUtilTest {

    @Test
    fun `folder reorder preserves hidden position with negative timestamps`() {
        val stored = mutableMapOf(1L to -300L, 2L to -200L, 3L to -100L)
        stored.putAll(CardReorderUtil.assignSlots(listOf(1L, 2L, 3L), listOf(3L, 1L)))
        assertEquals(listOf(3L, 2L, 1L), stored.keys.sortedBy { stored.getValue(it) })
    }

    @Test
    fun `all folder subsets preserve hidden positions after switching to custom order`() {
        val cards = (1L..6L).map { id ->
            Card(id, "Card $id", "$id", "qr", id, (id % 3).toInt(), 0, null, null, null, -id)
        }
        for (sort in SortType.entries) {
            val ordered = CardSortUtil.sorted(cards, sort.name).map { it.id }
            for (mask in 1 until (1 shl cards.size)) {
                val visible = ordered.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.reversed()
                val slots = CardReorderUtil.assignSlots(ordered, visible)
                val stored = cards.map { it.copy(sortOrder = slots.getValue(it.id)) }
                val result = CardSortUtil.sorted(stored, SortType.CUSTOM.name).map { it.id }
                assertEquals(visible, result.filter { it in visible })
                ordered.forEachIndexed { index, id ->
                    if (id !in visible) assertEquals(id, result[index])
                }
            }
        }
    }

    @Test
    fun `full list reorder assigns sequential slots`() {
        val all = listOf(10L, 20L, 30L, 40L)
        val newOrder = listOf(30L, 10L, 40L, 20L)

        val slots = CardReorderUtil.assignSlots(all, newOrder)

        assertEquals(mapOf(30L to 0L, 10L to 1L, 40L to 2L, 20L to 3L), slots)
    }

    @Test
    fun `subset reorder keeps slots of other cards`() {
        val all = listOf(1L, 2L, 3L, 4L, 5L)
        val newVisibleOrder = listOf(5L, 2L, 4L)

        val slots = CardReorderUtil.assignSlots(all, newVisibleOrder)

        // Видимые карты занимали глобальные позиции 1, 3, 4 — их и получают.
        assertEquals(mapOf(1L to 0L, 5L to 1L, 3L to 2L, 2L to 3L, 4L to 4L), slots)
    }

    @Test
    fun `subset reorder normalizes duplicate and sparse keys with stale ids`() {
        val saved = mutableMapOf(1L to -50L, 2L to 0L, 3L to 0L, 4L to 99L)
        saved.putAll(CardReorderUtil.assignSlots(saved.keys.toList(), listOf(4L, 99L, 4L, 2L)))
        assertEquals(listOf(1L, 4L, 3L, 2L), saved.keys.sortedBy { saved.getValue(it) })
        assertEquals(4, saved.values.distinct().size)
    }

    @Test
    fun `empty input returns empty map`() {
        assertTrue(CardReorderUtil.assignSlots(emptyList(), listOf(1L)).isEmpty())
        assertTrue(CardReorderUtil.assignSlots(listOf(1L), emptyList()).isEmpty())
    }

    @Test
    fun `unknown ids are ignored`() {
        val slots = CardReorderUtil.assignSlots(listOf(1L, 2L), listOf(99L, 2L, 1L))

        assertEquals(mapOf(2L to 0L, 1L to 1L), slots)
    }
}
