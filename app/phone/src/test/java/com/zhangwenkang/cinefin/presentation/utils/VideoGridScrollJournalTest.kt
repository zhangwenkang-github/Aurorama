package com.zhangwenkang.cinefin.presentation.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoGridScrollJournalTest {

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun keepsCurrentAndPreviousFilesAcrossWriterRecreation() {
        val directory = File(folder.root, "diagnostics")
        val current = File(directory, "video-grid-scroll.log")
        val previous = File(directory, "video-grid-scroll.previous.log")
        val journal = VideoGridScrollJournal(directory, maxFileBytes = 15)

        journal.append("leave 1")
        journal.append("return 2")
        VideoGridScrollJournal(directory, maxFileBytes = 15).append("settle 3")

        assertEquals(listOf("settle 3"), current.readLines())
        assertEquals(listOf("return 2"), previous.readLines())
    }

    @Test
    fun skipsAnEntryLargerThanTheFileLimit() {
        val journal = VideoGridScrollJournal(folder.root, maxFileBytes = 8)

        journal.append("both fields are longer than the limit")

        assertFalse(File(folder.root, "video-grid-scroll.log").exists())
    }
}
