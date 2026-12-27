package com.wolfcola.simplenotepadcontinued.text

/**
 * Undo and redo for full values. Fast typing becomes one step: a value replaces the last one if it
 * is mergeable and the group started less than [groupMs] ago.
 */
class UndoHistory<T>(
    initial: T,
    private val limit: Int = 200,
    private val groupMs: Long = 1_500,
    /** Long notes keep fewer steps, because each step holds the full text. */
    private val maxWeight: Long = Long.MAX_VALUE,
    private val weight: (T) -> Int = { 1 },
    private val now: () -> Long,
) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()
    private var groupStart: Long? = null

    var current: T = initial
        private set

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    fun record(value: T, mergeable: Boolean) {
        if (value == current) return
        val start = groupStart
        val merge = mergeable && start != null && now() - start < groupMs
        if (!merge) {
            past.addLast(current)
            if (past.size > limit) past.removeFirst()
            var total = past.sumOf { weight(it).toLong() }
            while (total > maxWeight && past.size > 1) total -= weight(past.removeFirst())
            groupStart = if (mergeable) now() else null
        }
        current = value
        future.clear()
    }

    fun undo(): T? {
        val value = past.removeLastOrNull() ?: return null
        future.addLast(current)
        groupStart = null
        current = value
        return value
    }

    fun redo(): T? {
        val value = future.removeLastOrNull() ?: return null
        past.addLast(current)
        groupStart = null
        current = value
        return value
    }

    /** Changes the current value but adds no step, for example to add the database ids after a save. */
    fun amend(value: T) { current = value }
}
