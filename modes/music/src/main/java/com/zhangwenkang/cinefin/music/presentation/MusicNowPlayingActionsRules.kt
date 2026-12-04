package com.zhangwenkang.cinefin.music.presentation

/**
 * W3-T18 · §4.5：全屏播放页底部辅助行（单入口原则）。
 *
 * 「播放模式 / 音效 / 歌词 / 队列」常驻底部；播放模式单击按五种状态循环。
 */
internal enum class NowPlayingBottomAction {
    PLAY_MODE,
    EFFECTS,
    LYRICS,
    QUEUE,
}

internal fun nowPlayingBottomActions(): List<NowPlayingBottomAction> =
    listOf(
        NowPlayingBottomAction.PLAY_MODE,
        NowPlayingBottomAction.EFFECTS,
        NowPlayingBottomAction.LYRICS,
        NowPlayingBottomAction.QUEUE,
    )

/**
 * 顶栏 ⋮ 菜单只保留底部行没有的功能——收藏 / 桌面歌词 / 睡眠定时。
 *
 * 播放模式、队列与音效已收敛到底部辅助行，菜单不再重复；没有曲目元数据时「收藏」不可用，不渲染。
 */
internal enum class NowPlayingMenuAction {
    FAVORITE,
    LYRIC_OVERLAY,
    SLEEP_TIMER,
}

internal fun nowPlayingMenuActions(hasSongMeta: Boolean): List<NowPlayingMenuAction> = buildList {
    if (hasSongMeta) add(NowPlayingMenuAction.FAVORITE)
    add(NowPlayingMenuAction.LYRIC_OVERLAY)
    add(NowPlayingMenuAction.SLEEP_TIMER)
}
