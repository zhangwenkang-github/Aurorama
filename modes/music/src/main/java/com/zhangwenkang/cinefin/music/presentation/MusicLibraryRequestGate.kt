package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicLibraryCacheScope

internal data class MusicLibraryRequest(
    val serial: Long,
    val scope: MusicLibraryCacheScope?,
)

/** 阻止切库或切账户后，上一请求的晚到结果覆盖当前页面。 */
internal class MusicLibraryRequestGate(private val currentScope: () -> MusicLibraryCacheScope?) {
    private var serial = 0L

    fun begin(scope: MusicLibraryCacheScope?): MusicLibraryRequest {
        serial += 1L
        return MusicLibraryRequest(serial = serial, scope = scope)
    }

    fun isCurrent(request: MusicLibraryRequest): Boolean =
        request.serial == serial && request.scope == currentScope()
}
