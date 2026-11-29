package dev.jdtech.mpv

import org.junit.Assert.assertEquals
import org.junit.Test

class MPVLibCommandContractTest {

    @Test
    fun `command APIs expose boolean success`() {
        val stringArrayClass = arrayOf<String>().javaClass

        assertEquals(
            java.lang.Boolean.TYPE,
            MPVLib::class.java.getDeclaredMethod("command", stringArrayClass).returnType,
        )
        assertEquals(
            java.lang.Boolean.TYPE,
            MPVLib::class
                .java
                .getDeclaredMethod("nativeCommand", java.lang.Long.TYPE, stringArrayClass)
                .returnType,
        )
    }
}
