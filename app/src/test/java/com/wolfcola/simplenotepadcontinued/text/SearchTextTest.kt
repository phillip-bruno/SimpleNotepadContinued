package com.wolfcola.simplenotepadcontinued.text

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTextTest {
    @Test fun `ignores case and accents`() = assertEquals("cafe uber", SearchText.normalize("Café ÜBER"))

    @Test fun `ranges point to the original text`() {
        // The dotted capital I and the combining accent change the length of the text.
        val text = "İİ cafe\u0301 Café"
        val hits = SearchText.findAll(text, listOf("cafe"))
        assertEquals(listOf("cafe", "Café"), hits.map { text.substring(it) })
    }

    @Test fun `joins overlapping words`() = assertEquals(listOf(0..4), SearchText.findAll("apple", listOf("app", "pple")))

    @Test fun `splits a query into words`() = assertEquals(listOf("milk", "eggs"), SearchText.words("  Milk eggs  milk "))
}
