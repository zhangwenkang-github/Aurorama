package com.zhangwenkang.cinefin.film.presentation.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnContentSnapshotTest {
    @Test
    fun `empty collector emission cannot erase retained rows`() {
        val snapshot = ReturnContentSnapshot<String>()

        snapshot.remember(listOf("a", "b"))
        snapshot.remember(emptyList())

        assertEquals(listOf("a", "b"), snapshot.items.value)
    }

    @Test
    fun `non-empty emission replaces retained rows atomically`() {
        val snapshot = ReturnContentSnapshot<String>()

        snapshot.remember(listOf("old"))
        snapshot.remember(listOf("new"))

        assertEquals(listOf("new"), snapshot.items.value)
    }

    @Test
    fun `retained rows are bounded and clearable`() {
        val snapshot = ReturnContentSnapshot<Int>(maxItems = 2)

        snapshot.remember(listOf(1, 2, 3))
        assertEquals(listOf(1, 2), snapshot.items.value)

        snapshot.clear()
        assertTrue(snapshot.items.value.isEmpty())
    }
}
