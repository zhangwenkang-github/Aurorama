package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicLibraryCacheScope
import java.util.UUID
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibraryRequestGateTest {
    private val libraryA = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val libraryB = UUID.fromString("22222222-2222-4222-8222-222222222222")
    private var current =
        MusicLibraryCacheScope(
            serverId = "server-a",
            userId = "user-a",
            libraryId = libraryA,
        )
    private val gate = MusicLibraryRequestGate { current }

    @Test
    fun `only the newest request for the current library may publish`() {
        val older = gate.begin(current)
        val newer = gate.begin(current)

        assertFalse(gate.isCurrent(older))
        assertTrue(gate.isCurrent(newer))
    }

    @Test
    fun `late response is rejected after account or library switch`() {
        val accountRequest = gate.begin(current)
        current = current.copy(userId = "user-b")
        assertFalse(gate.isCurrent(accountRequest))

        val libraryRequest = gate.begin(current)
        current = current.copy(libraryId = libraryB)
        assertFalse(gate.isCurrent(libraryRequest))
    }
}
