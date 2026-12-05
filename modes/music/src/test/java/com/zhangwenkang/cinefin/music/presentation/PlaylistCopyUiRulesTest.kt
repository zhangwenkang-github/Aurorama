package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCopyUiRulesTest {
    private val userId = UUID.fromString("00000000-0000-0000-0000-000000000701")
    private val libraryId = UUID.fromString("00000000-0000-0000-0000-000000000702")

    @Test
    fun directionFollowsPlaylistSource() {
        assertEquals(
            PlaylistCopyDirection.UPLOAD_TO_SERVER,
            playlistCopyDirection(MusicPlaylistKind.LOCAL),
        )
        assertEquals(
            PlaylistCopyDirection.SAVE_LOCALLY,
            playlistCopyDirection(MusicPlaylistKind.SERVER),
        )
    }

    @Test
    fun scopeGuardRequiresSameServerUserAndLibrary() {
        val prepared = PlaylistCopyScope("server-a", userId, libraryId)

        assertTrue(playlistCopyScopeMatches(prepared, prepared.copy()))
        assertFalse(playlistCopyScopeMatches(prepared, prepared.copy(serverId = "server-b")))
        assertFalse(playlistCopyScopeMatches(prepared, prepared.copy(userId = UUID.randomUUID())))
        assertFalse(
            playlistCopyScopeMatches(
                prepared,
                prepared.copy(libraryId = UUID.randomUUID()),
            )
        )
        assertFalse(playlistCopyScopeMatches(prepared, null))
    }

    @Test
    fun emptyServerPlaylistCanBeSavedLocallyButCannotBeUploaded() {
        val empty =
            PlaylistCopyUiState.Review(
                sourceName = "空歌单",
                direction = PlaylistCopyDirection.SAVE_LOCALLY,
                name = "空歌单",
                itemCount = 0,
                skipped = emptyList(),
            )

        assertTrue(empty.canConfirm)
        assertFalse(empty.copy(direction = PlaylistCopyDirection.UPLOAD_TO_SERVER).canConfirm)
    }

    @Test
    fun submittingReviewCannotBeConfirmedAgain() {
        val state =
            PlaylistCopyUiState.Review(
                sourceName = "通勤",
                direction = PlaylistCopyDirection.UPLOAD_TO_SERVER,
                name = "通勤（2）",
                itemCount = 2,
                skipped = emptyList(),
                submitting = true,
            )

        assertFalse(state.canConfirm)
    }

    @Test
    fun successAndUnconfirmedCopyNeverShareWording() {
        val success =
            playlistCopySuccessMessage(
                direction = PlaylistCopyDirection.UPLOAD_TO_SERVER,
                sourceName = "通勤",
                targetName = "通勤（2）",
                actualCount = 2,
            )
        val unconfirmed =
            playlistCopyUnconfirmedMessage(
                direction = PlaylistCopyDirection.UPLOAD_TO_SERVER,
                sourceName = "通勤",
                targetName = "通勤（2）",
                requestedCount = 2,
            )

        assertTrue(success.contains("2 首"))
        assertFalse(unconfirmed.contains("已将"))
        assertTrue(unconfirmed.contains("未回读确认"))
    }
}
