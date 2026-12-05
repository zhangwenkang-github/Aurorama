package com.zhangwenkang.cinefin.presentation.film

import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadDetailRow
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyBuilder
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyEntry
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyLeaf
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadSortMode
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import com.zhangwenkang.cinefin.utils.DownloadTaskStatus
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProgramRowsTest {
    private val show = UUID.randomUUID()
    private val season = UUID.randomUUID()
    private val virtualSeason = UUID.randomUUID()

    @Test
    fun `program with only a virtual unknown season opens directly to its tasks`() {
        val entries =
            listOf(
                episode(
                    "Episode 2",
                    DownloadTaskStatus.COMPLETED,
                    virtualSeason,
                    "Unknown Season",
                    2,
                ),
                episode("Episode 1", DownloadTaskStatus.PAUSED, null, null, 1),
            )
        val details =
            downloadVideoDetails(entries.flatMap { DownloadHierarchyBuilder.build(listOf(it)) })
        val rows = downloadProgramRows(details.single(), DownloadSortMode.DEFAULT)

        assertEquals(
            listOf("Episode 1", "Episode 2"),
            rows.filterIsInstance<DownloadDetailRow.Item>().map { it.entry.name },
        )
        assertEquals(2, rows.size)
    }

    @Test
    fun `mixed program keeps its season and unassigned entries across task states`() {
        val active = episode("Episode 2", DownloadTaskStatus.PAUSED, season, "Season 1", 2)
        val complete = episode("Episode 1", DownloadTaskStatus.COMPLETED, season, "Season 1", 1)
        val loose = episode("Bonus", DownloadTaskStatus.FAILED, virtualSeason, "Unknown Season", 1)
        val groups =
            listOf(active, complete, loose, active).flatMap {
                DownloadHierarchyBuilder.build(listOf(it))
            }
        val program = downloadVideoDetails(groups).single()
        val rows =
            downloadProgramRows(program, DownloadSortMode.NAME)
                .filterIsInstance<DownloadDetailRow.Season>()

        assertEquals(3, program.totalCount)
        assertEquals(1, program.completedCount)
        assertEquals("Program synopsis", program.overview)
        assertEquals(listOf("Season 1", "其他"), rows.map { it.season.title })
        assertEquals("Season synopsis", rows.first().season.overview)
        assertEquals(listOf("Bonus"), rows.last().season.children.map { it.entry.name })
    }

    @Test
    fun `movie container has one direct task and no season`() {
        val movie =
            episode("Movie", DownloadTaskStatus.COMPLETED, null, null, 0).copy(seriesId = null)
        val container = downloadVideoDetails(DownloadHierarchyBuilder.build(listOf(movie))).single()

        assertTrue(container.children.single() is DownloadHierarchyLeaf)
        assertEquals(1, container.completedCount)
    }

    private fun episode(
        name: String,
        status: DownloadTaskStatus,
        seasonId: UUID?,
        seasonName: String?,
        episodeIndex: Int,
    ) =
        DownloadHierarchyEntry(
            itemId = UUID.nameUUIDFromBytes(name.toByteArray()),
            name = name,
            mediaKind = DownloadMediaKind.VIDEO,
            status = status,
            sourceId = "source-$name",
            seriesId = show,
            seasonId = seasonId,
            seriesName = "Test program",
            seasonName = seasonName,
            episodeIndex = episodeIndex,
            seriesOverview = "Program synopsis",
            seasonOverview = "Season synopsis",
        )
}
