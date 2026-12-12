package com.zhangwenkang.cinefin.music.presentation

/** 全屏播放器底部单排五键；歌曲与歌词两栏共用。 */
internal enum class NowPlayingControlAction {
    PLAY_MODE,
    PREVIOUS,
    PLAY_PAUSE,
    NEXT,
    QUEUE,
}

internal fun nowPlayingControlActions(): List<NowPlayingControlAction> =
    listOf(
        NowPlayingControlAction.PLAY_MODE,
        NowPlayingControlAction.PREVIOUS,
        NowPlayingControlAction.PLAY_PAUSE,
        NowPlayingControlAction.NEXT,
        NowPlayingControlAction.QUEUE,
    )

/**
 * 顶栏 ⋮ 菜单收纳五键之外的播放器功能。
 *
 * 没有曲目元数据时「收藏」不可用，不渲染。
 */
internal enum class NowPlayingMenuAction {
    FAVORITE,
    EFFECTS,
    LYRICS_SETTINGS,
    SLEEP_TIMER,
}

internal fun nowPlayingMenuActions(hasSongMeta: Boolean): List<NowPlayingMenuAction> = buildList {
    if (hasSongMeta) add(NowPlayingMenuAction.FAVORITE)
    add(NowPlayingMenuAction.EFFECTS)
    add(NowPlayingMenuAction.LYRICS_SETTINGS)
    add(NowPlayingMenuAction.SLEEP_TIMER)
}
