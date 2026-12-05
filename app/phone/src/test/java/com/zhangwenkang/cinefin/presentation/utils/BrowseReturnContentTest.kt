package com.zhangwenkang.cinefin.presentation.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseReturnContentTest {
    @Test
    fun `returning with empty paging collector renders retained rows instead of skeleton`() {
        val frame =
            resolveBrowseReturnFrame(
                pagedItems = emptyList<String>(),
                retainedItems = listOf("kept"),
                loading = true,
            )

        assertEquals(listOf("kept"), frame.items)
        assertTrue(frame.usesRetainedItems)
        assertFalse(frame.showSkeleton)
        assertFalse(frame.showEmpty)
    }

    @Test
    fun `cold loading remains skeleton when no retained rows exist`() {
        val frame =
            resolveBrowseReturnFrame(
                pagedItems = emptyList<String>(),
                retainedItems = emptyList(),
                loading = true,
            )

        assertTrue(frame.items.isEmpty())
        assertFalse(frame.usesRetainedItems)
        assertTrue(frame.showSkeleton)
        assertFalse(frame.showEmpty)
    }

    @Test
    fun `next paging emission replaces retained rows`() {
        val frame =
            resolveBrowseReturnFrame(
                pagedItems = listOf("fresh"),
                retainedItems = listOf("kept"),
                loading = false,
            )

        assertEquals(listOf("fresh"), frame.items)
        assertFalse(frame.usesRetainedItems)
        assertFalse(frame.showSkeleton)
        assertFalse(frame.showEmpty)
    }

    @Test
    fun `failed empty refresh keeps retained rows visible`() {
        val frame =
            resolveBrowseReturnFrame(
                pagedItems = emptyList<String>(),
                retainedItems = listOf("kept"),
                loading = false,
            )

        assertEquals(listOf("kept"), frame.items)
        assertTrue(frame.usesRetainedItems)
        assertFalse(frame.showSkeleton)
        assertFalse(frame.showEmpty)
    }
}
