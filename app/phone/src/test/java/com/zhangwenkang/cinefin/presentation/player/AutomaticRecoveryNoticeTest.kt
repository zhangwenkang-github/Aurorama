package com.zhangwenkang.cinefin.presentation.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutomaticRecoveryNoticeTest {
    @Test
    fun quickRecoveryStaysSilent() = runTest {
        val visibility = mutableListOf<Boolean>()
        withDelayedRecoveryNotice(visibility::add) { delay(100) }
        assertEquals(emptyList<Boolean>(), visibility)
    }

    @Test
    fun slowRecoveryClearsTheNoticeOnCompletion() = runTest {
        val visibility = mutableListOf<Boolean>()
        withDelayedRecoveryNotice(visibility::add) { delay(2_000) }
        assertEquals(listOf(true, false), visibility)
    }

    @Test
    fun leavingThePlayerClearsAnActiveNotice() = runTest {
        val visibility = mutableListOf<Boolean>()
        val recovery = launch { withDelayedRecoveryNotice(visibility::add) { awaitCancellation() } }
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf(true), visibility)
        recovery.cancelAndJoin()
        assertEquals(listOf(true, false), visibility)
    }
}
