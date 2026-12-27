package com.wolfcola.simplenotepadcontinued.ui.common

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** Drag to change the order of rows in a LazyColumn. Rows are found by their key. */
class ReorderState(private val list: LazyListState, private val canMove: (Any) -> Boolean, private val onMove: (from: Any, to: Any) -> Unit) {
    var draggedKey by mutableStateOf<Any?>(null)
        private set
    /** Top of the dragged row, relative to the list. */
    private var top by mutableFloatStateOf(0f)

    private fun info(key: Any?) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun offsetOf(key: Any): Float = if (key == draggedKey) top - (info(key)?.offset?.toFloat() ?: top) else 0f

    fun start(key: Any) { info(key)?.let { draggedKey = key; top = it.offset.toFloat() } }
    fun stop() { draggedKey = null }

    fun drag(amount: Float) { top += amount; swap() }

    private fun swap() {
        val dragged = info(draggedKey) ?: return
        val center = top + dragged.size / 2f
        val target = list.layoutInfo.visibleItemsInfo.firstOrNull {
            it.key != dragged.key && canMove(it.key) && center >= it.offset && center < it.offset + it.size &&
                // With rows of different heights, a swap must not immediately cause the opposite swap.
                (if (it.index > dragged.index) center > it.offset + it.size - dragged.size else center < it.offset + dragged.size)
        } ?: return
        onMove(dragged.key, target.key)
    }

    /** Scrolls while the row is near the top or bottom edge. */
    suspend fun autoScroll() {
        while (draggedKey != null) {
            withFrameNanos { }
            val size = info(draggedKey)?.size ?: continue
            val over = when {
                top < list.layoutInfo.viewportStartOffset -> top - list.layoutInfo.viewportStartOffset
                top + size > list.layoutInfo.viewportEndOffset -> top + size - list.layoutInfo.viewportEndOffset
                else -> continue
            }
            list.scrollBy(over.coerceIn(-MAX_SCROLL, MAX_SCROLL))
            swap()
        }
    }

    private companion object { const val MAX_SCROLL = 24f }
}

@Composable
fun rememberReorderState(list: LazyListState, canMove: (Any) -> Boolean, onMove: (Any, Any) -> Unit): ReorderState {
    val move by rememberUpdatedState(onMove)
    val state = remember(list) { ReorderState(list, canMove) { a, b -> move(a, b) } }
    LaunchedEffect(state.draggedKey) { state.autoScroll() }
    return state
}

fun Modifier.dragHandle(state: ReorderState, key: Any): Modifier = pointerInput(state, key) {
    detectDragGestures(onDragStart = { state.start(key) }, onDragEnd = state::stop, onDragCancel = state::stop) { change, amount ->
        change.consume()
        state.drag(amount.y)
    }
}
