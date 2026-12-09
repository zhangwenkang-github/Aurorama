package com.zhangwenkang.cinefin.presentation.player

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.util.SparseBooleanArray
import android.view.View
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_MEDIA_SOURCE_ID
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.player.core.playback.EngineTrackType
import com.zhangwenkang.cinefin.player.local.domain.PlaybackCoordinatorImpl
import com.zhangwenkang.cinefin.player.local.domain.PlaybackPositionWriter
import com.zhangwenkang.cinefin.player.local.domain.PlaylistManager
import com.zhangwenkang.cinefin.player.local.domain.SeekState
import com.zhangwenkang.cinefin.player.local.domain.SleepTimerController
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import com.zhangwenkang.cinefin.player.local.presentation.PlaybackSeekSink
import com.zhangwenkang.cinefin.player.local.presentation.PlayerEvents
import com.zhangwenkang.cinefin.player.local.presentation.PlayerHolder
import com.zhangwenkang.cinefin.player.local.presentation.PlayerViewModel
import com.zhangwenkang.cinefin.player.local.subtitle.SideloadedSubtitleStore
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitlePrimarySwitchFailure
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.PlaybackSourceAttemptContext
import com.zhangwenkang.cinefin.setMissingPlayerErrorVisible
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSourceFailureRecoveryTest {
    companion object {
        private val ITEM_ID = UUID.fromString("33333333-3333-4333-8333-333333333333")

        init {
            System.setProperty(
                "slf4j.provider",
                "org.slf4j.helpers.NOP_FallbackServiceProvider",
            )
        }
    }

    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `mpv panel rejects a listed comment only ASS before changing native tracks`() {
        val item = MediaItem.Builder().setMediaId(ITEM_ID.toString()).build()
        val directory = File(folder.root, "player_subtitles/$ITEM_ID").apply { mkdirs() }
        val bad = File(directory, "legacy.zh-Hans.ass")
        bad.writeBytes(
            requireNotNull(javaClass.getResource("/subtitles/legacy-comment-only.ass")).readBytes()
        )
        val primary = File(directory, "a-primary.en.ass")
        primary.writeText(
            bad.readText() +
                "\nDialogue: 0,0:00:00.00,0:00:01.00,Default,,0,0,0,,{\\p1}m 0 0 l 8 8{\\p0}\n"
        )
        File(directory, "b-secondary.zh-Hant.srt")
            .writeText("1\n00:00:00,000 --> 00:00:01,000\n原文\n")
        val harness =
            harness(mediaItem = item, filesDir = folder.root) { player ->
                every { player.currentTracks } returns Tracks.EMPTY
            }
        harness.viewModel.attachToExistingSession()
        val controller = harness.viewModel.subtitleController
        val sources = controller.overlayState.value.sources
        val primaryIndex = sources.single { it.title == primary.name }.index
        val secondaryIndex = sources.single { it.title == "b-secondary.zh-Hant.srt" }.index
        controller.syncPrimaryIndex(primaryIndex)
        controller.assignSecondary(secondaryIndex)
        assertEquals(secondaryIndex, controller.overlayState.value.secondaryIndex)
        every { harness.playerHolder.backend } returns PlayerViewModel.PLAYER_BACKEND_MPV
        mockkConstructor(SparseBooleanArray::class)
        justRun { anyConstructed<SparseBooleanArray>().append(any(), any()) }
        val mpv = mockk<MPVPlayer>(relaxed = true)
        every { mpv.currentMediaItem } returns item
        every { mpv.currentSubtitleSelection() } returns "2"
        every { mpv.currentTracks } returns Tracks.EMPTY
        every { mpv.isSubtitleFileAttached(bad.absolutePath) } returns true
        every { mpv.subtitleTrackIdForPath(bad.absolutePath) } returns 7
        every { mpv.subtitleTrackIdForPath(primary.absolutePath) } returns 2
        every { harness.playerHolder.player } returns mpv
        every { harness.playerHolder.existingPlayer } returns mpv
        harness.viewModel.assignSubtitlePrimary(7)

        verify(exactly = 0) { mpv.selectSubtitleTrack(any()) }
        verify(exactly = 0) { mpv.setSecondarySubtitle(any()) }
        assertEquals(
            SubtitlePrimarySwitchFailure.InvalidContent,
            harness.viewModel.subtitlePanelState.value.primarySwitchFailure,
        )
        assertEquals(primaryIndex, controller.overlayState.value.primaryIndex)
        assertEquals(secondaryIndex, controller.overlayState.value.secondaryIndex)
        harness.viewModel.assignSubtitlePrimary(2)
        verify(exactly = 1) { mpv.selectSubtitleTrack(2) }
        assertNull(harness.viewModel.subtitlePanelState.value.primarySwitchFailure)
        harness.viewModel.assignSubtitlePrimary(11)
        verify(exactly = 1) { mpv.selectSubtitleTrack(11) }
    }

    private data class RemovalFixture(
        val harness: Harness,
        val player: MPVPlayer,
        val old: File,
        val sources: List<PlayerSubtitleSource>,
        val rowId: Int,
    ) {
        suspend fun remove(afterRequest: () -> Unit = {}) {
            val vm = harness.viewModel
            val scope = vm.viewModelScope.coroutineContext.job
            val existing = scope.children.toSet()
            vm.removeSideloadedSubtitle(rowId)
            val operation = (scope.children.toSet() - existing).single()
            afterRequest()
            withTimeout(5000) {
                while (!operation.isCompleted) {
                    harness.dispatcher.scheduler.runCurrent()
                    delay(5)
                }
            }
        }
    }

    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    private suspend fun removalFixture(): RemovalFixture {
        val media = MediaItem.Builder().setMediaId(ITEM_ID.toString()).build()
        val directory = File(folder.root, "player_subtitles/$ITEM_ID").apply { mkdirs() }
        val old = File(directory, "C-PAD-LEGACY.zh-Hans.ass")
        old.writeBytes(
            requireNotNull(javaClass.getResource("/subtitles/legacy-comment-only.ass")).readBytes()
        )
        val sourceFile =
            folder.newFile("subtitle.srt").apply {
                writeText("1\n00:00:00,000 --> 00:00:02,000\n对白\n")
            }
        val sources =
            listOf("Sardinian - ASS - 外部", "tc").mapIndexed { index, label ->
                PlayerSubtitleSource(
                    index + 3,
                    label,
                    "zh",
                    sourceFile.toURI().toString(),
                    "srt",
                    isExternal = true,
                )
            }
        val episode =
            PlayerItem(
                "剑",
                ITEM_ID,
                "episode-source",
                0,
                parentIndexNumber = 1,
                indexNumber = 2,
                subtitleSources = sources,
            )
        val h = harness(mediaItem = media, filesDir = folder.root)
        every { h.playlistManager.getPlayerItem(ITEM_ID) } returns episode
        every { h.playerHolder.backend } returns PlayerViewModel.PLAYER_BACKEND_MPV
        mockkConstructor(SparseBooleanArray::class)
        justRun { anyConstructed<SparseBooleanArray>().append(any(), any()) }
        val mpv = mockk<MPVPlayer>(relaxed = true)
        every { h.playerHolder.player } returns mpv
        every { h.playerHolder.existingPlayer } returns mpv
        every { mpv.currentMediaItem } returns media
        every { mpv.currentTimeline } returns Timeline.EMPTY
        every { mpv.currentSubtitleSelection() } returns "2"
        every { mpv.hasObservedTrackList() } returns true
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        val oldIndex = SideloadedSubtitleStore.INDEX_BASE
        val labels = mapOf(2 to sources[0].title, 3 to sources[1].title, 7 to old.name)
        val visible = mutableListOf(2, 3, 7)
        every { mpv.currentTracks } answers
            {
                Tracks(
                    visible.map { sid ->
                        Tracks.Group(
                            TrackGroup(
                                Format.Builder()
                                    .setId(sid.toString())
                                    .setSampleMimeType("text/vtt")
                                    .build()
                            ),
                            false,
                            intArrayOf(C.FORMAT_HANDLED),
                            booleanArrayOf(sid == 2),
                        )
                    }
                )
            }
        every { mpv.subtitleTrackEntries() } answers
            {
                visible.map { sid ->
                    com.zhangwenkang.cinefin.player.local.mpv.MpvTrackEntry(
                        sid,
                        EngineTrackType.SUBTITLE,
                        "zh",
                        labels.getValue(sid),
                        "ass",
                        true,
                        false,
                        false,
                    )
                }
            }
        every { mpv.subtitleSourceIndexForTrack(any()) } answers
            {
                mapOf(2 to 3, 3 to 4, 7 to oldIndex)[firstArg()]
            }
        every { mpv.isSubtitleFileAttached(old.absolutePath) } answers { 7 in visible }
        every { mpv.subtitleTrackIdForPath(old.absolutePath) } answers
            {
                7.takeIf { it in visible }
            }
        every { mpv.removeSubtitleFile(old.absolutePath) } answers
            {
                visible.remove(7)
                Unit
            }
        val vm = h.viewModel
        vm.onMediaItemTransition(media, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        pump(h.dispatcher)
        val controller = vm.subtitleController
        controller.syncPrimaryIndex(3)
        controller.assignSecondary(4)
        vm.attachToExistingSession()
        val row = vm.subtitlePanelState.value.tracks.single { it.label == old.name }
        assertEquals(7, row.primaryActionId)
        return RemovalFixture(h, mpv, old, sources, row.id)
    }

    @Test
    fun `removing an mpv sideload drops its panel row in the same episode session`() = runBlocking {
        val fixture = removalFixture()
        val (h, mpv, old, sources) = fixture
        val vm = h.viewModel
        val controller = vm.subtitleController
        fixture.remove()
        assertFalse("persistent sideload file", old.exists())
        verify(exactly = 1) { mpv.removeSubtitleFile(old.absolutePath) }
        val panel = vm.subtitlePanelState.value.tracks
        assertFalse(
            "removed sideload remains in the live panel: $panel",
            panel.any { it.label == old.name },
        )
        assertEquals(sources.map { it.title }, panel.map { it.label })
        assertEquals(3, controller.overlayState.value.primaryIndex)
        assertEquals(4, controller.overlayState.value.secondaryIndex)
    }

    @Test
    fun `failed store deletion preserves the current panel and native tracks`() = runBlocking {
        val fixture = removalFixture()
        val (h, mpv, old) = fixture
        val before = h.viewModel.subtitlePanelState.value.tracks
        // A nonempty directory at the cached file path makes File.delete() fail.
        assertTrue(old.delete())
        assertTrue(old.mkdir())
        File(old, "keep").writeText("fixture")
        fixture.remove()
        assertTrue(old.isDirectory)
        assertEquals(before, h.viewModel.subtitlePanelState.value.tracks)
        verify(exactly = 0) { mpv.removeSubtitleFile(any()) }
    }

    @Test
    fun `an old episode deletion completion leaves the new episode player alone`() = runBlocking {
        val fixture = removalFixture()
        val (_, mpv, old) = fixture
        val next = MediaItem.Builder().setMediaId("episode-three").build()
        fixture.remove { every { mpv.currentMediaItem } returns next }
        assertFalse(old.exists())
        verify(exactly = 0) { mpv.removeSubtitleFile(any()) }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `missing engine failure takes touch focus and retry initializes the original item`() =
        runBlocking {
            val harness = harness(hangSource = true)
            val holder = harness.playerHolder
            val restoredPlayer = requireNotNull(holder.existingPlayer)
            every { holder.existingPlayer } returns null
            every { holder.player } throws UnsatisfiedLinkError("mpv unavailable")
            val host = mockk<PlayerOverlayContainer>(relaxUnitFun = true)
            host.setMissingPlayerErrorVisible(harness.viewModel.uiState.value.playerError != null)

            harness.viewModel.initializePlayer(
                itemId = ITEM_ID,
                itemKind = BaseItemKind.MOVIE.serialName,
                startFromBeginning = false,
                playbackSessionId = "engine-construction",
            )

            val error = requireNotNull(harness.viewModel.uiState.value.playerError)
            assertEquals("BACKEND_SWITCH_FAILED", error.codeName)
            assertFalse(error.canSwitchBackend)
            assertNull(harness.viewModel.existingPlayer)
            host.setMissingPlayerErrorVisible(true)
            verifyOrder {
                host.panelOpen = false
                host.visibility = View.INVISIBLE
                host.panelOpen = true
                host.visibility = View.VISIBLE
            }

            var installed = false
            every { holder.existingPlayer } answers { if (installed) restoredPlayer else null }
            every { holder.player } answers
                {
                    installed = true
                    restoredPlayer
                }
            harness.viewModel.retryPlayerError()
            pump(harness.dispatcher)
            assertNull(harness.viewModel.uiState.value.playerError)
            coVerify(exactly = 1) {
                harness.playlistManager.getInitialItem(
                    itemId = ITEM_ID,
                    itemKind = BaseItemKind.MOVIE,
                    mediaSourceIndex = any(),
                    preferredMediaSourceId = any(),
                    startFromBeginning = false,
                    startPositionMs = any(),
                    sourceAttempt = any(),
                )
            }
        }

    @Test
    fun `loading control pause survives source resolution and allows explicit resume`() =
        runBlocking {
            mockkConstructor(SparseBooleanArray::class)
            justRun { anyConstructed<SparseBooleanArray>().append(any(), any()) }
            every { anyConstructed<SparseBooleanArray>().get(any()) } returns false
            val commands = Player.Commands.Builder().build()
            var playingIntent = false
            val harness = harness { active ->
                every { active.availableCommands } returns commands
                every { active.playWhenReady } answers { playingIntent }
                every { active.playWhenReady = any() } answers { playingIntent = firstArg() }
                every { active.play() } answers { playingIntent = true }
                every { active.pause() } answers { playingIntent = false }
            }
            val gate = CompletableDeferred<PlayerItem>()
            coEvery {
                harness.playlistManager.getInitialItem(
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                    any(),
                )
            } coAnswers { gate.await() }
            val vm = harness.viewModel
            vm.initializePlayer(
                itemId = ITEM_ID,
                itemKind = BaseItemKind.MOVIE.serialName,
                startFromBeginning = false,
                playbackSessionId = "buffering-pause",
            )
            pump(harness.dispatcher)
            vm.requestLocalPlayback(false)
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            vm.restorePlayWhenReady()
            gate.complete(PlayerItem("Fixture", ITEM_ID, "source", 0, "file:///movie.mp4"))
            pump(harness.dispatcher)
            assertEquals(1, harness.prepareCalls.get())
            assertFalse("prepare must preserve the user's pause", playingIntent)
            assertFalse(vm.uiState.value.playbackSession.pauseWhenReady)
            vm.requestLocalPlayback(true)
            assertTrue(playingIntent)
            assertTrue(vm.uiState.value.playbackSession.pauseWhenReady)
        }

    @Test
    fun `background video pause keeps playing intent across synchronous listener callback`() {
        val fixture = activityBackgroundFixture(notifyListenerOnPause = true)
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)

            fixture.player.playWhenReady = false

            assertTrue(
                "the Activity policy pause must not overwrite the user's playing intent",
                vm.playWhenReady,
            )
            vm.restorePlayWhenReady()
            assertTrue(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background video pause keeps playing intent across delayed listener callback`() {
        val fixture = activityBackgroundFixture()
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false
            fixture.harness.dispatcher.scheduler.advanceTimeBy(250L)

            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            assertTrue(
                "a delayed callback from the Activity policy pause must keep the intent",
                vm.playWhenReady,
            )
            vm.restorePlayWhenReady()
            assertTrue(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background policy pause keeps a later external pause authoritative`() {
        val fixture = activityBackgroundFixture()
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            fixture.player.playWhenReady = true
            vm.onPlayWhenReadyChanged(
                true,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            vm.restorePlayWhenReady()

            assertFalse(vm.playWhenReady)
            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background policy pause still writes playback progress`() = runBlocking {
        val mediaItem = stalledEpisode()
        val playbackPositionWriter = mockk<PlaybackPositionWriter>(relaxed = true)
        val fixture =
            activityBackgroundFixture(
                mediaItem = mediaItem,
                playbackPositionWriter = playbackPositionWriter,
            )
        val vm = fixture.harness.viewModel
        try {
            every { fixture.player.currentTimeline } returns
                mockk<Timeline> { every { isEmpty } returns false }
            every { fixture.player.currentMediaItemIndex } returns 0
            every { fixture.player.mediaItemCount } returns 1
            every { fixture.player.currentPosition } returns 3_059L
            every { fixture.player.playbackState } returns Player.STATE_READY
            every { fixture.player.duration } returns 245_046L
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false

            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            repeat(4) { fixture.harness.dispatcher.scheduler.runCurrent() }

            coVerify(exactly = 1) {
                playbackPositionWriter.writePosition(
                    itemId = ITEM_ID,
                    positionTicks = 30_590_000L,
                    mediaSourceId = "episode-source",
                    sourceUri = any(),
                )
            }
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background video pause keeps an already paused intent`() {
        val fixture = activityBackgroundFixture(initialPlayWhenReady = false)
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            vm.restorePlayWhenReady()

            assertFalse(vm.playWhenReady)
            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `audio focus loss during background pause clears the play intent`() {
        val fixture = activityBackgroundFixture()
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)

            vm.restorePlayWhenReady()

            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background enabled lets an external pause replace the play intent`() {
        val fixture = activityBackgroundFixture(backgroundAudioEnabled = true)
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = false)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            vm.restorePlayWhenReady()

            assertFalse(vm.playWhenReady)
            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `music session lets an external pause replace the play intent`() {
        val fixture = activityBackgroundFixture(musicSessionActive = true)
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = false)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            vm.restorePlayWhenReady()

            assertFalse(vm.playWhenReady)
            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `picture in picture external pause replaces the play intent`() {
        val fixture = activityBackgroundFixture()
        val vm = fixture.harness.viewModel
        try {
            vm.isInPictureInPictureMode = true
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )

            assertFalse(vm.playWhenReady)
            assertFalse(fixture.playingIntent())
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `startup window background callback leaves the playing intent untouched`() {
        val fixture = activityBackgroundFixture(hangSource = true)
        val vm = fixture.harness.viewModel
        try {
            vm.initializePlayer(
                itemId = ITEM_ID,
                itemKind = BaseItemKind.MOVIE.serialName,
                startFromBeginning = false,
                playbackSessionId = "background-during-startup",
            )
            vm.rememberPlayWhenReady(willPauseForBackground = true)
            fixture.player.playWhenReady = false
            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            vm.restorePlayWhenReady()

            assertTrue(vm.playWhenReady)
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `background pause expectation does not cross a player replacement`() {
        val fixture = activityBackgroundFixture()
        val vm = fixture.harness.viewModel
        try {
            vm.attachToExistingSession()
            vm.rememberPlayWhenReady(willPauseForBackground = true)

            var replacementPlayWhenReady = false
            val replacement = mockk<Player>(relaxed = true)
            every { replacement.currentMediaItem } returns null
            every { replacement.currentTimeline } returns Timeline.EMPTY
            every { replacement.playbackState } returns Player.STATE_IDLE
            every { replacement.playWhenReady } answers { replacementPlayWhenReady }
            every { replacement.playWhenReady = any() } answers
                {
                    replacementPlayWhenReady = firstArg()
                }
            every { fixture.harness.playerHolder.player } returns replacement
            every { fixture.harness.playerHolder.existingPlayer } returns replacement

            vm.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
            )
            vm.restorePlayWhenReady()

            assertFalse(vm.playWhenReady)
            assertFalse(replacementPlayWhenReady)
        } finally {
            vm.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `source resolution failure publishes persistent player error`() = runBlocking {
        val harness = harness()
        harness.viewModel.initializePlayer(
            itemId = ITEM_ID,
            itemKind = BaseItemKind.MOVIE.serialName,
            startFromBeginning = false,
            playbackSessionId = "source-failure-session",
        )

        pump(harness.dispatcher)

        assertEquals(1, harness.sourceCalls.get())
        val error = harness.viewModel.uiState.value.playerError
        assertNotNull(error)
        assertEquals(PlayerViewModel.PLAYER_BACKEND_EXOPLAYER, error?.backend)
        assertEquals("SOURCE_RESOLUTION_FAILED", error?.codeName)
        assertTrue(harness.viewModel.uiState.value.playbackSession.showPlayerError)
        assertEquals(0, harness.toastCalls.get())
    }

    @Test
    fun `source resolution retry repeats the same source intent`() = runBlocking {
        val harness = harness()
        harness.viewModel.initializePlayer(
            itemId = ITEM_ID,
            itemKind = BaseItemKind.MOVIE.serialName,
            startFromBeginning = true,
            startPositionMs = 42_000L,
            playbackSessionId = "source-retry-session",
            preferredMediaSourceId = "source-2",
        )
        pump(harness.dispatcher)
        assertEquals(1, harness.sourceCalls.get())

        harness.viewModel.retryPlayerError()
        pump(harness.dispatcher)

        assertEquals(2, harness.sourceCalls.get())
        val attempts = harness.sourceAttempts.toList()
        assertEquals(2, attempts.size)
        assertEquals(attempts[0].sourceIntentId, attempts[1].sourceIntentId)
        assertNotEquals(attempts[0].attemptId, attempts[1].attemptId)
        coVerify(exactly = 2) {
            harness.playlistManager.getInitialItem(
                itemId = ITEM_ID,
                itemKind = BaseItemKind.MOVIE,
                mediaSourceIndex = null,
                preferredMediaSourceId = "source-2",
                startFromBeginning = true,
                startPositionMs = 42_000L,
                sourceAttempt = any(),
            )
        }
        val error = harness.viewModel.uiState.value.playerError
        assertNotNull(error)
        assertEquals("SOURCE_RESOLUTION_FAILED", error?.codeName)
    }

    @Test
    fun `source resolution without a terminal event times out into persistent error`() =
        runBlocking {
            val harness = harness(hangSource = true)
            harness.viewModel.initializePlayer(
                itemId = ITEM_ID,
                itemKind = BaseItemKind.MOVIE.serialName,
                startFromBeginning = false,
                playbackSessionId = "source-timeout-session",
            )
            pump(harness.dispatcher)
            assertEquals(1, harness.sourceCalls.get())

            delay(36_000L)
            pump(harness.dispatcher)

            val error = harness.viewModel.uiState.value.playerError
            assertNotNull(error)
            assertEquals("SOURCE_RESOLUTION_FAILED", error?.codeName)
            assertTrue(harness.viewModel.uiState.value.playbackSession.showPlayerError)
            assertEquals(0, harness.toastCalls.get())
        }

    @Test
    fun `startup network errors exhaust into a retryable source failure card`() = runBlocking {
        val harness =
            harness(
                hangSource = true,
                // 只设置 mediaId：JVM 单测里 android.net.Uri.parse 没有实现，不能走 setUri。
                mediaItem = MediaItem.Builder().setMediaId("transcode-session").build(),
            )
        harness.viewModel.initializePlayer(
            itemId = ITEM_ID,
            itemKind = BaseItemKind.MOVIE.serialName,
            startFromBeginning = false,
            startPositionMs = 42_000L,
            playbackSessionId = "startup-network-session",
        )
        pump(harness.dispatcher)
        assertEquals(1, harness.sourceCalls.get())

        harness.viewModel.onPlayerError(startupSourceTimeout())
        pump(harness.dispatcher)

        // 起播期只做一次原地重试，不弹错误卡片
        assertNull(harness.viewModel.uiState.value.playerError)
        assertEquals(1, harness.prepareCalls.get())

        harness.viewModel.onPlayerError(startupSourceTimeout())
        pump(harness.dispatcher)

        val error = harness.viewModel.uiState.value.playerError
        assertNotNull(error)
        assertEquals("STARTUP_SOURCE_FAILED", error?.codeName)
        assertEquals(PlayerViewModel.PLAYER_BACKEND_EXOPLAYER, error?.backend)
        assertTrue(harness.viewModel.uiState.value.playbackSession.showPlayerError)

        harness.viewModel.retryPlayerError()
        pump(harness.dispatcher)

        // 重试必须重新解析源（新转码会话），不是对死地址再 prepare 一次
        assertEquals(2, harness.sourceCalls.get())
        assertEquals(1, harness.prepareCalls.get())
        val attempts = harness.sourceAttempts.toList()
        assertEquals(2, attempts.size)
        assertEquals(attempts[0].sourceIntentId, attempts[1].sourceIntentId)
    }

    @Test
    fun `repeated HTTP 500 retries the same engine once and leaves one source error`() =
        runBlocking {
            val harness =
                harness(mediaItem = MediaItem.Builder().setMediaId(ITEM_ID.toString()).build())
            var switchRequests = 0
            val observer =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    harness.viewModel.automaticRecoveryRequests.collect { switchRequests++ }
                }
            try {
                val error =
                    PlaybackException(
                        "HTTP 500",
                        null,
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    )
                harness.viewModel.onPlayerError(error)
                pump(harness.dispatcher)
                assertNull(harness.viewModel.uiState.value.playerError)
                assertEquals(1, harness.prepareCalls.get())

                repeat(3) { harness.viewModel.onPlayerError(error) }
                pump(harness.dispatcher)
                val card = requireNotNull(harness.viewModel.uiState.value.playerError)
                assertEquals("STARTUP_SOURCE_FAILED", card.codeName)
                assertFalse(card.canSwitchBackend)
                assertEquals(PlayerViewModel.PLAYER_BACKEND_EXOPLAYER, card.backend)
                assertEquals(1, harness.prepareCalls.get())
                assertEquals(0, switchRequests)
                assertEquals(0, harness.toastCalls.get())
            } finally {
                observer.cancel()
            }
        }

    @Test
    fun `decoder error on a paused known video issues one request for its item source and position`() =
        runBlocking {
            mockkStatic(TextUtils::class)
            every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
            val source = "episode-source"
            val extras = mockk<Bundle> { every { getString(any()) } returns source }
            val item =
                MediaItem.Builder()
                    .setMediaId(ITEM_ID.toString())
                    .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build())
                    .build()
            val tracks =
                Tracks(
                    listOf(
                        Tracks.Group(
                            TrackGroup(Format.Builder().setSampleMimeType("video/hevc").build()),
                            false,
                            intArrayOf(C.FORMAT_HANDLED),
                            booleanArrayOf(true),
                        )
                    )
                )
            val harness =
                harness(mediaItem = item) { player ->
                    every { player.currentTimeline } returns
                        mockk<Timeline> { every { isEmpty } returns false }
                    every { player.playbackState } returns Player.STATE_READY
                    every { player.currentTracks } returns tracks
                    every { player.currentPosition } returns 789_000L
                }
            val failure =
                PlaybackException(
                    "Decoder unavailable",
                    null,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                )
            repeat(2) { harness.viewModel.onPlayerError(failure) }
            val request = withTimeout(2_000) { harness.viewModel.automaticRecoveryRequests.first() }
            assertEquals(ITEM_ID, request.itemId)
            assertEquals(source, request.mediaSourceId)
            assertEquals(789_000L, request.targetPositionMs)
            assertFalse(request.playWhenReady)
            assertEquals(PlayerViewModel.PLAYER_BACKEND_MPV, request.targetBackend)
            assertNull(harness.viewModel.uiState.value.playerError)
        }

    @Test
    fun stalledEpisodeExposesRetryAfterItsBoundedAttempts() {
        val target = 469_347L
        var buffering = false
        val harness =
            harness(mediaItem = stalledEpisode()) { player ->
                every { player.currentTimeline } returns
                    mockk<Timeline> { every { isEmpty } returns false }
                every { player.currentMediaItemIndex } returns 1
                every { player.mediaItemCount } returns 48
                every { player.playWhenReady } returns true
                every { player.isPlaying } answers { !buffering }
                every { player.playbackState } answers
                    {
                        if (buffering) Player.STATE_BUFFERING else Player.STATE_READY
                    }
                every { player.currentPosition } returns target
                every { player.bufferedPosition } returns target
            }
        val scheduler = harness.dispatcher.scheduler
        every { SystemClock.elapsedRealtime() } answers { 10_000L + scheduler.currentTime }
        val sink = harness.playerHolder.seekSink
        every { sink.state } returns SeekState.Idle
        scheduler.runCurrent()
        buffering = true
        scheduler.advanceTimeBy(19_000)
        assertNull(harness.viewModel.uiState.value.playerError)
        assertEquals(0, harness.prepareCalls.get())
        scheduler.advanceTimeBy(83_650)
        val state = harness.viewModel.uiState.value
        assertEquals(2, harness.prepareCalls.get())
        assertEquals("PLAYBACK_STALLED", state.playerError?.codeName)
        assertTrue(state.playbackSession.showPlayerError)
        assertFalse(
            "A shared-source stall must only offer retry and exit",
            requireNotNull(state.playerError).canSwitchBackend,
        )
        harness.viewModel.retryPlayerError()
        assertEquals(3, harness.prepareCalls.get())
        val engine = requireNotNull(harness.playerHolder.existingPlayer)
        verify(exactly = 3) { engine.seekTo(1, target) }
    }

    @Test
    fun stalledMpvEpisodeRetainsRecoveryThroughItsOwnPrepareCallbacks() {
        val target = 576_000L
        var sourceEpoch = 701L
        var playbackState = Player.STATE_READY
        var playWhenReady = true
        var confirmedPosition: Long? = target
        var prepares = 0
        val observedAttempts = mutableListOf<Int?>()
        val episode = stalledEpisode("https://media.example/episode/stream.mkv")
        val harness = harness(mediaItem = episode)
        val viewModel = harness.viewModel
        mockkConstructor(SparseBooleanArray::class)
        justRun { anyConstructed<SparseBooleanArray>().append(any(), any()) }
        val mpv = mockk<MPVPlayer>(relaxed = true)
        every { harness.playerHolder.backend } returns PlayerViewModel.PLAYER_BACKEND_MPV
        every { harness.playerHolder.player } returns mpv
        every { harness.playerHolder.existingPlayer } returns mpv
        every { mpv.currentMediaItem } returns episode
        every { mpv.currentMediaItemIndex } returns 1
        every { mpv.mediaItemCount } returns 48
        every { mpv.playbackState } answers { playbackState }
        every { mpv.playWhenReady } answers { playWhenReady }
        every { mpv.isPlaying } answers { playWhenReady && playbackState == Player.STATE_READY }
        every { mpv.currentSourceEpoch() } answers { sourceEpoch }
        // This case isolates ownership during prepare callbacks. Native read deadlines are
        // covered separately with a pending phase in PlayerProgressFallbackTest.
        val mpvMethods = MPVPlayer::class.java.declaredMethods
        fun nativeReadMethod(name: String) = mpvMethods.single {
            it.name.substringBefore('$') == name && it.parameterCount == 0
        }
        val usesNativeReadDeadline = nativeReadMethod("usesNativeReadDeadline")
        val nativeReadPhase = nativeReadMethod("nativeReadPhase")
        val pendingRecoverySeek = nativeReadMethod("pendingRecoverySeekMs")
        every { usesNativeReadDeadline.invoke(mpv) } returns true
        every { nativeReadPhase.invoke(mpv) } returns null
        every { pendingRecoverySeek.invoke(mpv) } returns null
        every { mpv.confirmedPosition() } answers { confirmedPosition }
        every { mpv.prepare() } answers
            {
                prepares++
                // prepareMediaItem resets the source before flushing BUFFERING callbacks.
                sourceEpoch++
                playWhenReady = false
                confirmedPosition = null
                playbackState = Player.STATE_BUFFERING
                repeat(2) { viewModel.onPlaybackStateChanged(playbackState) }
                observedAttempts +=
                    viewModel.uiState.value.playbackSession.progressRecovery?.attempt
            }
        every { mpv.play() } answers
            {
                playWhenReady = true
                viewModel.onPlayWhenReadyChanged(
                    true,
                    Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
                )
            }
        val scheduler = harness.dispatcher.scheduler
        every { SystemClock.elapsedRealtime() } answers { 10_000L + scheduler.currentTime }
        val seekSink = harness.playerHolder.seekSink
        every { seekSink.state } returns SeekState.Idle
        try {
            scheduler.runCurrent()
            playbackState = Player.STATE_BUFFERING

            scheduler.advanceTimeBy(21_001)
            assertEquals(702L, sourceEpoch)
            assertTrue(playWhenReady)
            assertEquals(
                "The same episode's first prepare callback must retain attempt one",
                listOf<Int?>(1),
                observedAttempts,
            )

            scheduler.advanceTimeBy(15_000)
            assertEquals(listOf<Int?>(1, 2), observedAttempts)
            assertEquals(2, prepares)
            val state = viewModel.uiState.value
            assertEquals("PLAYBACK_STALLED", state.playerError?.codeName)
            assertTrue(state.playbackSession.showPlayerError)
            assertFalse(requireNotNull(state.playerError).canSwitchBackend)

            viewModel.retryPlayerError()
            assertEquals(3, prepares)
            assertNull(viewModel.uiState.value.playerError)
            verify(exactly = 3) { mpv.seekTo(1, target) }
        } finally {
            viewModel.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `stale ended callback while current player is ready does not navigate back`() =
        runBlocking {
            val harness =
                harness(mediaItem = stalledEpisode()) { player ->
                    every { player.playWhenReady } returns true
                    every { player.playbackState } returns Player.STATE_READY
                    every { player.repeatMode } returns Player.REPEAT_MODE_OFF
                    every { player.currentMediaItemIndex } returns 0
                    every { player.mediaItemCount } returns 1
                    every { player.hasNextMediaItem() } returns false
                }
            try {
                val event =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        withTimeoutOrNull(100) { harness.viewModel.eventsChannelFlow.first() }
                    }

                harness.viewModel.onPlaybackStateChanged(Player.STATE_ENDED)

                assertNull(
                    "A stale ENDED callback must not close the player while the active player is READY",
                    event.await(),
                )
            } finally {
                harness.viewModel.viewModelScope.coroutineContext.job.cancel()
            }
        }

    @Test
    fun `authoritative ended callback still runs the queue tail policy`() = runBlocking {
        val harness =
            harness(mediaItem = stalledEpisode()) { player ->
                every { player.playWhenReady } returns false
                every { player.playbackState } returns Player.STATE_ENDED
                every { player.repeatMode } returns Player.REPEAT_MODE_OFF
                every { player.currentMediaItemIndex } returns 0
                every { player.mediaItemCount } returns 1
                every { player.hasNextMediaItem() } returns false
            }
        try {
            val event =
                async(start = CoroutineStart.UNDISPATCHED) {
                    withTimeout(1_000) { harness.viewModel.eventsChannelFlow.first() }
                }

            harness.viewModel.onPlaybackStateChanged(Player.STATE_ENDED)

            assertEquals(
                "A genuinely ended single-item queue must retain the normal close policy",
                PlayerEvents.NavigateBack,
                event.await(),
            )
        } finally {
            harness.viewModel.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun `stale end intent while current player is playing keeps the play intent`() = runBlocking {
        val harness =
            harness(mediaItem = stalledEpisode()) { player ->
                every { player.playWhenReady } returns true
                every { player.playbackState } returns Player.STATE_READY
                every { player.repeatMode } returns Player.REPEAT_MODE_OFF
                every { player.currentMediaItemIndex } returns 0
                every { player.mediaItemCount } returns 1
                every { player.hasNextMediaItem() } returns false
            }
        try {
            assertTrue(harness.viewModel.uiState.value.playbackSession.pauseWhenReady)

            harness.viewModel.onPlayWhenReadyChanged(
                false,
                Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM,
            )

            assertTrue(
                "A stale end callback must not overwrite the active play intent",
                harness.viewModel.uiState.value.playbackSession.pauseWhenReady,
            )
        } finally {
            harness.viewModel.viewModelScope.coroutineContext.job.cancel()
        }
    }

    @Test
    fun stalledExoHlsSeekStaysNonBlockingThroughQuietWindows() {
        val target = 469_347L
        var buffering = false
        val harness =
            harness(mediaItem = stalledEpisode(), realSeekSink = true) { player ->
                every { player.currentMediaItemIndex } returns 1
                every { player.mediaItemCount } returns 48
                every { player.currentTimeline } returns
                    mockk<Timeline> { every { isEmpty } returns false }
                every { player.duration } returns 1_466_000L
                every { player.playWhenReady } returns true
                every { player.isPlaying } answers { !buffering }
                every { player.playbackState } answers
                    {
                        if (buffering) Player.STATE_BUFFERING else Player.STATE_READY
                    }
                every { player.currentPosition } answers
                    {
                        if (buffering) target else target - 1_000L
                    }
                every { player.bufferedPosition } returns target
            }
        val scheduler = harness.dispatcher.scheduler
        every { SystemClock.elapsedRealtime() } answers { 10_000L + scheduler.currentTime }
        val vm = harness.viewModel
        scheduler.runCurrent()
        vm.requestSeek(target, "progress-bar")
        buffering = true
        scheduler.runCurrent()
        val original = vm.uiState.value.seekState as SeekState.Seeking
        scheduler.advanceTimeBy(102_650L)
        val ui = vm.uiState.value
        val quiet = ui.seekState as SeekState.Seeking
        assertEquals(original.requestGeneration, quiet.requestGeneration)
        assertEquals(target, quiet.targetMs)
        assertFalse(
            "A quiet seek deadline must not publish a blocking failure",
            ui.playbackSession.showSeekFailure,
        )

        scheduler.advanceTimeBy(3_000L)
        assertTrue(vm.uiState.value.seekState is SeekState.Idle)
        assertFalse(vm.uiState.value.playbackSession.showSeekFailure)
        harness.playerHolder.seekSink.onPlayerReleased()
    }

    @Test
    fun quietSeekKeepsItsTargetAcrossNetworkErrors() {
        val target = 469_347L
        var playbackState = Player.STATE_READY
        val harness =
            harness(mediaItem = stalledEpisode(), realSeekSink = true) { player ->
                every { player.currentMediaItemIndex } returns 1
                every { player.mediaItemCount } returns 2
                every { player.duration } returns 1_466_000L
                every { player.currentPosition } answers
                    {
                        if (playbackState == Player.STATE_READY) target - 500L else 710_296L
                    }
                every { player.bufferedPosition } returns target
                every { player.playWhenReady } returns false
                every { player.playbackState } answers { playbackState }
            }
        val scheduler = harness.dispatcher.scheduler
        every { SystemClock.elapsedRealtime() } answers { 10_000L + scheduler.currentTime }
        val vm = harness.viewModel
        val sink = harness.playerHolder.seekSink
        scheduler.runCurrent()
        vm.requestSeek(target, "progress-bar")
        playbackState = Player.STATE_IDLE
        scheduler.advanceTimeBy(36_000L)
        assertEquals(target, (sink.state as SeekState.Seeking).targetMs)
        vm.onPlayerError(startupSourceTimeout())
        scheduler.runCurrent()
        assertEquals(target, (sink.state as SeekState.Seeking).targetMs)
        val player = requireNotNull(harness.playerHolder.existingPlayer)
        verify(exactly = 0) { player.seekTo(1, 710_296L) }
        assertEquals(1, harness.prepareCalls.get())
        verify(exactly = 0) { player.play() }
        scheduler.advanceTimeBy(4_000L)
        vm.onPlayerError(startupSourceTimeout())
        scheduler.runCurrent()
        assertNull(vm.uiState.value.playerError)
        assertEquals(2, harness.prepareCalls.get())
        scheduler.advanceTimeBy(4_000L)
        vm.onPlayerError(startupSourceTimeout())
        scheduler.runCurrent()
        assertEquals(startupSourceTimeout().errorCodeName, vm.uiState.value.playerError?.codeName)
        vm.retryPlayerError()
        scheduler.runCurrent()
        assertEquals(target, (sink.state as SeekState.Seeking).targetMs)
        assertEquals(3, harness.prepareCalls.get())
        verify(exactly = 0) { player.play() }
        sink.onPlayerReleased()
    }

    private fun stalledEpisode(
        uri: String = "https://media.example/episode/master.m3u8"
    ): MediaItem {
        val extras =
            mockk<Bundle>(relaxed = true) {
                every { getString(any()) } returns uri
                every { getString(PLAYER_EXTRA_MEDIA_SOURCE_ID) } returns "episode-source"
            }
        return MediaItem.Builder()
            .setMediaId(ITEM_ID.toString())
            .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build())
            .build()
    }

    private fun startupSourceTimeout(): PlaybackException =
        PlaybackException(
            "source timeout",
            null,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )

    private data class ActivityBackgroundFixture(
        val harness: Harness,
        val player: Player,
        val playingIntent: () -> Boolean,
    )

    private fun activityBackgroundFixture(
        initialPlayWhenReady: Boolean = true,
        backgroundAudioEnabled: Boolean = false,
        musicSessionActive: Boolean = false,
        hangSource: Boolean = false,
        notifyListenerOnPause: Boolean = false,
        mediaItem: MediaItem? = null,
        playbackPositionWriter: PlaybackPositionWriter = mockk(relaxed = true),
    ): ActivityBackgroundFixture {
        var playingIntent = initialPlayWhenReady
        var viewModel: PlayerViewModel? = null
        val harness =
            harness(
                hangSource = hangSource,
                backgroundAudioEnabled = backgroundAudioEnabled,
                musicSessionActive = musicSessionActive,
                mediaItem = mediaItem,
                filesDir = folder.root.takeIf { mediaItem != null },
                playbackPositionWriter = playbackPositionWriter,
            ) { player ->
                every { player.playWhenReady } answers { playingIntent }
                every { player.playWhenReady = any() } answers
                    {
                        playingIntent = firstArg()
                        if (notifyListenerOnPause && !playingIntent) {
                            viewModel?.onPlayWhenReadyChanged(
                                false,
                                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
                            )
                        }
                    }
            }
        viewModel = harness.viewModel
        return ActivityBackgroundFixture(
            harness,
            requireNotNull(harness.playerHolder.existingPlayer),
        ) {
            playingIntent
        }
    }

    @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
    private fun harness(
        hangSource: Boolean = false,
        mediaItem: MediaItem? = null,
        filesDir: File? = null,
        realSeekSink: Boolean = false,
        backgroundAudioEnabled: Boolean = false,
        musicSessionActive: Boolean = false,
        playbackPositionWriter: PlaybackPositionWriter = mockk(relaxed = true),
        configurePlayer: (Player) -> Unit = {},
    ): Harness {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 10_000L
        val toastCalls = AtomicInteger()
        mockkStatic(Toast::class)
        every { Toast.makeText(any<Context>(), any<String>(), any()) } answers
            {
                toastCalls.incrementAndGet()
                mockk<Toast>(relaxed = true)
            }

        val sharedPreferences = mockk<SharedPreferences>(relaxed = true)
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { sharedPreferences.contains(any()) } returns false
        every { sharedPreferences.getBoolean(any(), any()) } answers { secondArg() }
        every { sharedPreferences.getInt(any(), any()) } answers { secondArg() }
        every { sharedPreferences.getLong(any(), any()) } answers { secondArg() }
        every { sharedPreferences.getFloat(any(), any()) } answers { secondArg() }
        every { sharedPreferences.getString(any(), any()) } answers { secondArg() }
        every { sharedPreferences.getStringSet(any(), any()) } answers { secondArg() }
        every { sharedPreferences.edit() } returns editor
        every { editor.putBoolean(any(), any()) } returns editor
        every { editor.putInt(any(), any()) } returns editor
        every { editor.putLong(any(), any()) } returns editor
        every { editor.putFloat(any(), any()) } returns editor
        every { editor.putString(any(), any()) } returns editor
        every { editor.putStringSet(any(), any()) } returns editor
        val appPreferences = AppPreferences(sharedPreferences)
        every {
            sharedPreferences.getBoolean(
                appPreferences.playerBackgroundAudio.backendName,
                any(),
            )
        } returns backgroundAudioEnabled

        val application = mockk<Application>(relaxed = true)
        every { application.getString(any<Int>()) } returns "Playback failed"
        if (filesDir != null) every { application.filesDir } returns filesDir
        val prepareCalls = AtomicInteger()
        val player = mockk<Player>(relaxed = true)
        every { player.currentMediaItem } returns mediaItem
        every { player.currentTimeline } returns Timeline.EMPTY
        every { player.currentMediaItemIndex } returns -1
        every { player.mediaItemCount } returns 0
        every { player.playbackState } returns Player.STATE_IDLE
        every { player.isPlaying } returns false
        every { player.playWhenReady } returns false
        every { player.prepare() } answers
            {
                prepareCalls.incrementAndGet()
                Unit
            }
        val seekSink = mockk<PlaybackSeekSink>(relaxed = true)
        every { seekSink.stateFlow } returns MutableStateFlow(SeekState.Idle)
        every { seekSink.ownedSeekTargetMs(any()) } returns null
        every { seekSink.failOwnedNetworkSeek(any()) } returns null
        configurePlayer(player)
        val playlistManager = mockk<PlaylistManager>(relaxed = true)
        val playerHolder = mockk<PlayerHolder>(relaxed = true)
        every { playerHolder.player } returns player
        every { playerHolder.existingPlayer } returns player
        every { playerHolder.seekSink } returns
            if (realSeekSink) {
                PlayerHolder(
                        application,
                        playlistManager,
                        AppPreferences(sharedPreferences),
                        mockk(relaxed = true),
                        mockk(relaxed = true),
                    )
                    .seekSink
                    .also { it.attach(player) }
            } else seekSink
        every { playerHolder.playlistManager } returns playlistManager
        every { playerHolder.backend } returns PlayerViewModel.PLAYER_BACKEND_EXOPLAYER
        every { playerHolder.musicSessionActive } returns musicSessionActive
        every { playerHolder.isCurrentItemMusic } returns false
        val sourceCalls = AtomicInteger()
        val sourceAttempts =
            Collections.synchronizedList(mutableListOf<PlaybackSourceAttemptContext>())
        if (hangSource) {
            coEvery {
                playlistManager.getInitialItem(
                    itemId = any(),
                    itemKind = any(),
                    mediaSourceIndex = any(),
                    preferredMediaSourceId = any(),
                    startFromBeginning = any(),
                    startPositionMs = any(),
                    sourceAttempt = any(),
                )
            } coAnswers
                {
                    sourceAttempts += invocation.args[6] as PlaybackSourceAttemptContext
                    sourceCalls.incrementAndGet()
                    awaitCancellation()
                }
        } else {
            coEvery {
                playlistManager.getInitialItem(
                    itemId = any(),
                    itemKind = any(),
                    mediaSourceIndex = any(),
                    preferredMediaSourceId = any(),
                    startFromBeginning = any(),
                    startPositionMs = any(),
                    sourceAttempt = any(),
                )
            } answers
                {
                    sourceAttempts += invocation.args[6] as PlaybackSourceAttemptContext
                    sourceCalls.incrementAndGet()
                    throw IOException("source unavailable")
                }
        }

        val viewModel =
            PlayerViewModel(
                application = application,
                repository = mockk<JellyfinRepository>(relaxed = true),
                playbackPositionWriter = playbackPositionWriter,
                appPreferences = appPreferences,
                playerHolder = playerHolder,
                savedStateHandle = androidx.lifecycle.SavedStateHandle(),
                sleepTimerController = mockk<SleepTimerController>(relaxed = true),
                playbackCoordinator = mockk<PlaybackCoordinatorImpl>(relaxed = true),
                jellyfinApi = mockk<JellyfinApi>(relaxed = true),
            )
        return Harness(
            viewModel,
            playerHolder,
            playlistManager,
            sourceCalls,
            toastCalls,
            sourceAttempts,
            prepareCalls,
            dispatcher,
            playbackPositionWriter,
        )
    }

    private suspend fun pump(dispatcher: TestDispatcher) {
        repeat(40) {
            dispatcher.scheduler.runCurrent()
            delay(5)
        }
        dispatcher.scheduler.runCurrent()
    }

    private data class Harness(
        val viewModel: PlayerViewModel,
        val playerHolder: PlayerHolder,
        val playlistManager: PlaylistManager,
        val sourceCalls: AtomicInteger,
        val toastCalls: AtomicInteger,
        val sourceAttempts: MutableList<PlaybackSourceAttemptContext>,
        val prepareCalls: AtomicInteger,
        val dispatcher: TestDispatcher,
        val playbackPositionWriter: PlaybackPositionWriter,
    )
}
