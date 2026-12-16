package com.clma.app.ui.pages.assistant

internal object AssistantReorder {
    fun <T> move(items: MutableList<T>, from: Int, to: Int) {
        if (from != to && from in items.indices && to in items.indices) {
            val dragged = items.removeAt(from)
            items.add(to, dragged)
        }
    }

    fun <T, K> merge(current: List<T>, orderedKeys: List<K>, key: (T) -> K): List<T> {
        if (orderedKeys.isEmpty() || current.isEmpty()) return current

        // Reverse assignment gives the earliest occurrence the final say.
        val positions = mutableMapOf<K, Int>()
        for (index in orderedKeys.indices.reversed()) {
            positions[orderedKeys[index]] = index
        }
        val byPosition = compareBy<T> { positions[key(it)] ?: orderedKeys.size }
        return current.sortedWith(byPosition)
    }
}
