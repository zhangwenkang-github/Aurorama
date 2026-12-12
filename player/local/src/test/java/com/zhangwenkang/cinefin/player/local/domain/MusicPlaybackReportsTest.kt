package com.zhangwenkang.cinefin.player.local.domain

import android.content.SharedPreferences
import com.zhangwenkang.cinefin.identity.IdentitySelection
import com.zhangwenkang.cinefin.identity.IdentitySnapshot
import com.zhangwenkang.cinefin.identity.IdentityStateStatus
import com.zhangwenkang.cinefin.identity.IdentityStateStore
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.repository.catalog.CatalogPrincipalContext
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Test

class MusicPlaybackReportsTest {
    private val item = UUID.randomUUID()
    private val user = UUID.randomUUID()
    private val storage = mockk<SharedPreferences>(relaxed = true)
    private val prefs = AppPreferences(storage)
    private val online = mockk<JellyfinRepository>(relaxUnitFun = true)
    private val offline = mockk<JellyfinRepository>(relaxUnitFun = true)
    private var server: String? = "A"
    private var disconnected = false
    private val session = MediaCatalogSession({ if (disconnected) offline else online }, prefs)
    private val identity = mockk<IdentityStateStore>()
    private val reports = MusicPlaybackReports(session, identity)
    private val local = PlayerItem("track", item, "source", 0, "/downloads/track")
    private val remote =
        local.copy(mediaSourceUri = "https://example.invalid/Audio/$item/universal")
    private val origin = JellyfinOrigin("A", user)

    init {
        every { identity.read() } answers
            {
                IdentitySnapshot(
                    IdentitySelection(
                        server,
                        server?.let { user.toString() },
                        offlineMode = disconnected,
                    ),
                    if (disconnected) 2L else 1L,
                    IdentityStateStatus.READY,
                )
            }
        every { storage.getString(prefs.currentServer.backendName, null) } answers { server }
        every { storage.getBoolean(prefs.offlineMode.backendName, false) } answers { disconnected }
        every { online.getUserId() } returns user
        every { offline.getUserId() } returns user
    }

    private fun activate(song: PlayerItem) =
        reports.activate(
            item,
            MusicQueue(
                listOf(song),
                source = QueueSource.MANUAL,
                owner = session.currentAccountKey(),
            ),
        )

    private suspend fun play(song: PlayerItem) {
        val track = activate(song)
        reports.start(track)
        reports.progress(track, 1000, true)
        reports.stop(checkNotNull(reports.detach()), 2000, 5000)
    }

    @Test
    fun sameProcessFollowsBothModeChangesAndPreservesOrder() = runBlocking {
        coEvery {
            offline.getMusicQueueDownload(item, "source", origin, local.mediaSourceUri)
        } returns mockk()
        val connected = CatalogScope(origin, CatalogPrincipalContext.ONLINE_ACCOUNT, 1L)
        play(remote)
        disconnected = true
        val saved = CatalogScope(origin, CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT, 2L)
        play(local)
        disconnected = false
        play(remote)
        coVerifyOrder {
            online.postPlaybackStart(item, connected)
            online.postPlaybackProgress(item, 10000000L, true, connected)
            online.postPlaybackStop(item, 20000000L, 40, connected)
            offline.postPlaybackStart(item, saved)
            offline.postPlaybackProgress(item, 10000000L, true, saved)
            offline.postPlaybackStop(item, 20000000L, 40, saved)
            online.postPlaybackStart(item, connected)
            online.postPlaybackProgress(item, 10000000L, true, connected)
            online.postPlaybackStop(item, 20000000L, 40, connected)
        }
        coVerify(exactly = 2) { online.postPlaybackStart(any(), any()) }
    }

    @Test
    fun coldOfflineWithSavedAccountVerifiesTheDownloadWithoutPublishedApiUser() = runBlocking {
        disconnected = true
        every { offline.getUserId() } throws IllegalStateException("未发布网络身份")
        coEvery {
            offline.getMusicQueueDownload(item, "source", origin, local.mediaSourceUri)
        } returns mockk()
        play(local)
        coVerify(exactly = 1) {
            offline.postPlaybackStop(
                item,
                20000000L,
                40,
                CatalogScope(origin, CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT, 2L),
            )
        }
    }

    @Test
    fun sameTrackResolvesModeAgainForPauseAndStop() = runBlocking {
        val track = activate(remote)
        reports.start(track)
        disconnected = true
        reports.progress(track, 1000, true)
        reports.stop(checkNotNull(reports.detach()), 2000, 5000)
        coVerifyOrder {
            online.postPlaybackStart(item, any())
            offline.postPlaybackProgress(item, 10000000L, true, any())
            offline.postPlaybackStop(item, 20000000L, 40, any())
        }
        coVerify(exactly = 0) { online.postPlaybackStop(any(), any(), any(), any()) }
    }

    @Test
    fun foreignLocalFileAnonymousSessionAndReplacedAccountCannotWrite() = runBlocking {
        disconnected = true
        coEvery {
            offline.getMusicQueueDownload(item, "source", origin, local.mediaSourceUri)
        } returns null
        play(local)
        play(local.copy(mediaSourceUri = "content://local/song"))
        val old = activate(remote)
        server = "B"
        reports.stop(old, 2000, 5000)
        server = null
        val anonymous = activate(local)
        server = "A"
        reports.progress(anonymous, 1000, true)
        reports.stop(anonymous, 2000, 5000)
        coVerify(exactly = 3) {
            offline.getMusicQueueDownload(item, "source", origin, local.mediaSourceUri)
        }
        verifyNoWrites()
    }

    @Test
    fun switchingAccountDuringLocalVerificationDropsThePendingReport() = runBlocking {
        disconnected = true
        coEvery {
            offline.getMusicQueueDownload(item, "source", origin, local.mediaSourceUri)
        } coAnswers
            {
                server = "B"
                mockk()
            }
        val old = activate(local)
        reports.stop(checkNotNull(reports.detach()), 2000, 5000)
        reports.start(old)
        verifyNoWrites()
    }

    private fun verifyNoWrites() {
        for (repo in listOf(online, offline)) {
            coVerify(exactly = 0) {
                repo.postPlaybackStart(any(), any())
                repo.postPlaybackProgress(any(), any(), any(), any())
                repo.postPlaybackStop(any(), any(), any(), any())
            }
        }
    }
}
