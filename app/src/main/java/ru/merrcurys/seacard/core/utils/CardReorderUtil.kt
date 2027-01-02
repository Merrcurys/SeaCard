package ru.merrcurys.seacard.core.utils

object CardReorderUtil {
    /**
     * Переставляем видимые карты на их исходных местах. Нумеруем весь список,
     * поскольку прежние sortOrder могут быть отрицательными, разреженными или одинаковыми.
     */
    fun assignSlots(allInCustomOrder: List<Long>, visibleNewOrder: List<Long>): Map<Long, Long> {
        val known = allInCustomOrder.toHashSet()
        val visible = visibleNewOrder.filterTo(linkedSetOf()) { it in known }
        if (visible.isEmpty()) return emptyMap()
        val replacements = visible.iterator()
        return buildMap {
            allInCustomOrder.forEachIndexed { index, id ->
                val key = if (id in visible) replacements.next() else id
                put(key, index.toLong())
            }
        }
    }
}
