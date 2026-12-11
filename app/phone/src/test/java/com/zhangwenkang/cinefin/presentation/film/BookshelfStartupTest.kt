package com.zhangwenkang.cinefin.presentation.film

import android.app.Application
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogAccessMode
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BookshelfStartupTest {
    @Test
    fun cachedShelfSurvivesTimeoutAndClearsOnConfirmedEmpty() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val id = UUID.randomUUID()
            val library =
                FindroidCollection(
                    id = id,
                    name = "cached shelf",
                    type = CollectionType.Books,
                    images = FindroidImages(),
                )
            val repository = mockk<JellyfinRepository>(relaxed = true)
            val gate = CompletableDeferred<Unit>()
            var reads = 0
            coEvery { repository.getLibraries() } coAnswers
                {
                    when (++reads) {
                        1 -> listOf(library)
                        2 -> {
                            gate.await()
                            throw IOException("offline")
                        }
                        else -> emptyList()
                    }
                }
            val scope =
                MediaCatalogScope("test", UUID.randomUUID(), MediaCatalogAccessMode.Online, 1)
            val session = mockk<MediaCatalogSession> { every { currentScope() } returns scope }
            val prefs =
                AppPreferences(RuntimeEnvironment.getApplication().getSharedPreferences("shelf", 0))
            val vm = BookshelfViewModel(repository, prefs, mockk(relaxed = true), session)
            vm.load(libraryId = id.toString())
            runCurrent()
            assertEquals(BookshelfState.Ready(library, scope), vm.state.value)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(BookshelfState.Ready(library, scope), vm.state.value)
            vm.load(force = true, libraryId = id.toString())
            advanceUntilIdle()
            assertEquals(BookshelfState.Empty, vm.state.value)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
