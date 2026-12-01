package com.zhangwenkang.cinefin.settings.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerAutomaticFallbackTest {
    @Test
    fun `recognized exo decode failure selects mpv only when software backup exists`() {
        assertEquals(
            PlayerDecodeFallback.BACKEND_MPV,
            PlayerDecodeFallback.automaticBackendTarget(
                autoFallbackEnabled = true,
                currentBackend = PlayerDecodeFallback.BACKEND_EXOPLAYER,
                codecCapabilityError = true,
                networkOrSourceError = false,
                alreadyAttemptedForCurrentItem = false,
                backupSupportsSoftwareDecode = true,
            ),
        )
    }

    @Test
    fun `automatic switch is denied by setting network ambiguity progress or prior attempt`() {
        val base =
            PlayerDecodeFallback.AutomaticFallbackDecisionInput(
                autoFallbackEnabled = true,
                currentBackend = PlayerDecodeFallback.BACKEND_EXOPLAYER,
                codecCapabilityError = true,
                networkOrSourceError = false,
                alreadyAttemptedForCurrentItem = false,
                backupSupportsSoftwareDecode = true,
            )

        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(base.copy(autoFallbackEnabled = false))
        )
        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(base.copy(networkOrSourceError = true))
        )
        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(base.copy(codecCapabilityError = false))
        )
        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(
                base.copy(alreadyAttemptedForCurrentItem = true)
            )
        )
        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(
                base.copy(backupSupportsSoftwareDecode = false)
            )
        )
    }

    @Test
    fun `mpv decode failure has no clear automatic backup`() {
        assertNull(
            PlayerDecodeFallback.automaticBackendTarget(
                autoFallbackEnabled = true,
                currentBackend = PlayerDecodeFallback.BACKEND_MPV,
                codecCapabilityError = true,
                networkOrSourceError = false,
                alreadyAttemptedForCurrentItem = false,
                backupSupportsSoftwareDecode = true,
            )
        )
    }
}
