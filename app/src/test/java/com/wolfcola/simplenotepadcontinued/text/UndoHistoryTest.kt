package com.wolfcola.simplenotepadcontinued.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class UndoHistoryTest {
    private var time = 0L
    private val history = UndoHistory("", limit = 3, groupMs = 1_000) { time }

    @Test fun `fast typing is one step`() {
        "abc".indices.forEach { time += 100; history.record("abc".take(it + 1), mergeable = true) }
        assertEquals("", history.undo())
        assertEquals("abc", history.redo())
    }

    @Test fun `long texts keep fewer steps`() {
        val long = UndoHistory("", limit = 100, groupMs = 0, maxWeight = 10, weight = { it.length }) { time }
        listOf("1111", "2222", "3333", "4444").forEach { long.record(it, false) }
        assertEquals(listOf("3333", "2222", null), List(3) { long.undo() })
    }

    @Test fun `a pause starts a new step`() {
        history.record("a", true); time += 2_000; history.record("ab", true)
        assertEquals("a", history.undo())
        assertEquals("", history.undo())
        assertNull(history.undo())
    }

    @Test fun `a structural change is always a step`() {
        history.record("a", true); history.record("X", false); history.record("Xb", true)
        assertEquals("X", history.undo())
        assertEquals("a", history.undo())
    }

    @Test fun `a new change clears redo and the limit holds`() {
        history.record("a", false); history.undo(); history.record("b", false)
        assertFalse(history.canRedo)
        "cdefg".forEach { history.record(it.toString(), false) }
        assertEquals(3, generateSequence { history.undo() }.count())
    }
}
