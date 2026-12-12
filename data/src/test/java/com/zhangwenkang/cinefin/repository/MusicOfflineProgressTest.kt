package com.zhangwenkang.cinefin.repository

import android.content.SharedPreferences
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.identity.IDENTITY_STATE_PREFERENCE_KEY
import com.zhangwenkang.cinefin.identity.IdentitySelection
import com.zhangwenkang.cinefin.identity.IdentitySnapshot
import com.zhangwenkang.cinefin.identity.IdentityStateCodec
import com.zhangwenkang.cinefin.identity.IdentityStateStatus
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.models.ServerAddress
import com.zhangwenkang.cinefin.models.User
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Test

class MusicOfflineProgressTest {
    @Test
    fun onlyCurrentScopeWritesLocalProgressAndPendingSync() = runBlocking {
        val user = UUID.randomUUID()
        val song = UUID.randomUUID()
        val storage = mockk<SharedPreferences>(relaxed = true)
        val prefs = AppPreferences(storage)
        every { storage.getString(prefs.currentServer.backendName, null) } returns "A"
        every { storage.getBoolean(prefs.offlineMode.backendName, false) } returns true
        val api = mockk<JellyfinApi>()
        every { api.userId } returns null
        val address = UUID.randomUUID()
        val snapshot =
            IdentitySnapshot(
                IdentitySelection("A", user.toString(), address.toString(), true),
                2L,
                IdentityStateStatus.READY,
            )
        every { storage.getString(IDENTITY_STATE_PREFERENCE_KEY, null) } returns
            IdentityStateCodec.encode(snapshot)
        val db = mockk<ServerDatabaseDao>(relaxUnitFun = true)
        coEvery { db.getServerCurrentUser("A") } returns
            User(id = user, name = "fixture", serverId = "A", accessToken = "fixture")
        coEvery { db.getServerCurrentAddress("A") } returns
            ServerAddress(id = address, serverId = "A", address = "https://example.invalid")
        val library = mockk<LocalLibraryRepository>()
        coEvery { library.isLocalItem(song) } returns false
        val repo = JellyfinRepositoryOfflineImpl(mockk(), api, db, prefs, library)
        val scope = checkNotNull(repo.currentScope())
        repo.postPlaybackProgress(song, 10000000L, true, scope)
        repo.postPlaybackStop(song, 20000000L, 40, scope)
        repo.postPlaybackProgress(
            song,
            30000000L,
            true,
            scope.copy(origin = JellyfinOrigin("B", user)),
        )
        repo.postPlaybackStop(song, 40000000L, 60, scope.copy(identityGeneration = 1))
        coEvery { db.getServerCurrentUser("A") } returns
            User(id = UUID.randomUUID(), name = "other", serverId = "A", accessToken = "fixture")
        repo.postPlaybackStop(song, 50000000L, 70, scope)
        coEvery { db.getServerCurrentUser("A") } returns null
        repo.postPlaybackProgress(song, 60000000L, false, scope)
        coVerify(exactly = 2) {
            db.setPlaybackPositionTicks(any(), any(), any())
            db.setUserDataToBeSynced(user, song, true)
        }
        coVerify(exactly = 1) {
            db.setPlaybackPositionTicks(song, user, 10000000L)
            db.setPlaybackPositionTicks(song, user, 20000000L)
            db.setPlayed(user, song, false)
        }
        verify(exactly = 0) { api.playStateApi }
    }
}
