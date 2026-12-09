package com.zhangwenkang.cinefin.presentation.player

import android.content.Context
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * 播放控制层的触摸容器。
 *
 * 关键点：**只有落在控件区域内的触摸才交给内部的 ComposeView，其余一律返回 false 放行给下层的 PlayerView**。
 * 这样单击显隐、双击快进/快退、左右滑动进度、上下滑动亮度音量、双指缩放这些既有手势 依然完全由
 * [com.zhangwenkang.cinefin.utils.PlayerGestureHelper] 处理， 不会因为控制层换成 Compose 就把手势全吞掉。
 *
 * 交互区域按**画面区**（而不是整个控件）划带：顶带 = 顶栏（返回 / 标题 / 右上角工具簇 / 锁定）实高、 底带 = 左下角传输行 + 通栏进度条实高——两处都由控制层
 * `onSizeChanged` 回传，不再写死 dp； 中央只有错误卡片才接管触摸（传输键已挪到左下角，中央整块留给手势）。
 * 画面区之外的常驻内容区（平板右侧栏、手机竖屏下方选集、折叠半开下屏）整块接管，这样 Compose 内容不会被手势层穿透，画面区里的手势却一点不受影响。
 *
 * 错误卡片比中央控件高一截，出现时中央命中区放大到 600×400dp，否则重试按钮点不到。
 *
 * 锁定键 / 解锁键（W4-T22）走「实测回传」：尺寸随版式规格收放，而且竖屏容器的下半截是常驻选集区，按容器高度取中点会把 锁定命中区压到选集区上——两处都改为控制层
 * `onGloballyPositioned` 回传的实际矩形。
 */
class PlayerOverlayContainer
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    /** 主控件的触摸可见性；面板和独立控件有各自的命中条件。 */
    var controlsVisible: Boolean = true

    /** 中心加载键是否仍绘制；控件隐藏时只允许这块命中区继续可点 */
    var centerLoadingKeyVisible: Boolean = false

    /** 面板是否打开；打开时全屏接管，避免手势穿透到播放器 */
    var panelOpen: Boolean = false

    /** 锁屏态：只保留解锁按钮那一小块可点 */
    var locked: Boolean = false

    /** 错误卡片是否可见：决定中央命中区用普控件尺寸还是放大尺寸 */
    var errorVisible: Boolean = false

    /**
     * W27 PlayerDebugOverlay 是否打开。
     *
     * 调试面板独立于控制层淡出，且落在顶栏下方的「手势区」；打开期间由这里单独给它一块命中矩形， 否则关闭键 / 面板本身的事件会穿透到
     * PlayerGestureHelper（顶栏三带以外都放行给手势）。
     */
    var debugOverlayVisible: Boolean = false

    /** 当前骨架：决定命中区形状。由 Activity 与控制层同源写入 */
    var chrome: PlayerChromeLayout = PlayerChromeLayout.Fullscreen

    /** 画面区尺寸（px）。竖屏 16:9；侧栏模式也是整窗宽（W12 起选集栏是覆盖层，不再挤压画面） */
    var videoWidthPx: Float = 0f
    var videoHeightPx: Float = 0f

    /**
     * 覆盖层选集栏（W12 反馈 C）：打开时右缘 [sidePanelWidthPx] 宽的一条由控制层接管触摸。
     *
     * 它不改变画面区布局（播放器仍是整窗宽），所以命中区必须单独补这一条；关闭时完全放行。
     */
    var sidePanelOpen: Boolean = false
    var sidePanelWidthPx: Float = 0f

    /** 小窗单行控制条高度（px） */
    var compactBarHeightPx: Float = 0f

    /**
     * 顶栏 / 底栏实测高度（px）：由控制层测量后回传（`onSizeChanged`）。
     *
     * 顶栏要装下「返回 + 标题 + 右上角工具簇 + 锁定」，底栏是「左下角传输行 + 通栏进度条」， 两处高度都会随形态与窗口宽度变化——命中带必须跟实高走，否则会出现「进度条点不到」
     * 或「点画面显隐控制层的可落区被吃掉」（§9 踩坑）。
     */
    var topBarHeightPx: Float = 0f
    var bottomBarHeightPx: Float = 0f

    /**
     * 锁定键 / 解锁键实测矩形（px，容器坐标）：由控制层 `onGloballyPositioned` 回传。
     *
     * 锁定态只保留解锁键可点，命中区必须和解锁键同源：竖屏容器的下半截是常驻选集区，用 `height / 2` 取中点会把命中区 压到选集区上，解锁键点不到（W4-T22 真机：解锁键在
     * y≈471，命中区在 y≥990）。锁定键同理，键尺寸随版式规格收放。
     */
    var lockKeyRectPx: HitRect? = null
    var unlockKeyRectPx: HitRect? = null

    /** 中央播放簇的实测尺寸（px）：控制层回传，命中块跟它同源（窄窗收尺寸时不会多吃掉画面手势）。 */
    var centerClusterWidthPx: Float = 0f
    var centerClusterHeightPx: Float = 0f

    private var handlingSequence = false
    private val density = resources.displayMetrics.density

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            handlingSequence = shouldHandle(ev.x, ev.y)
        }
        val handled = handlingSequence
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            handlingSequence = false
        }
        return handled && super.dispatchTouchEvent(ev)
    }

    internal fun shouldHandle(x: Float, y: Float): Boolean {
        if (panelOpen) return true
        if (chrome == PlayerChromeLayout.Pip) return false
        // 小窗播放失败时，整页只保留可滚的错误卡，卡片优先于旧的锁定状态和底栏命中带。
        if (chrome == PlayerChromeLayout.Compact && errorVisible) return true

        if (locked) {
            return lockTargetRect().contains(x, y)
        }

        val videoWidth = videoWidthPx.takeIf { it > 0f } ?: width.toFloat()
        val videoHeight = videoHeightPx.takeIf { it > 0f } ?: height.toFloat()

        // 覆盖层选集栏：只在它自己的那一条里接管触摸，画面区其余部分照旧留给手势
        if (sidePanelOpen && sidePanelWidthPx > 0f) {
            if (x >= videoWidth - sidePanelWidthPx) return true
        }

        /*
         * 画面区之外的常驻内容区（平板侧栏 / 竖屏下方选集 / 折叠半开下屏）永远接管触摸：
         * 它不随控制层淡出，所以判断要放在 controlsVisible 之前。
         */
        val hasContentRegion =
            chrome == PlayerChromeLayout.SplitPortrait || chrome == PlayerChromeLayout.FoldHalfOpen
        if (hasContentRegion && (x > videoWidth || y > videoHeight)) return true

        // W27：调试面板打开时，面板所在矩形（左上角，顶栏下方）留给 Compose；它不随控制层淡出
        if (debugOverlayVisible) {
            val debugTop =
                topBarHeightPx.takeIf { it > 0f }
                    ?: ((if (chrome == PlayerChromeLayout.SplitPortrait) 64f else 76f) * density)
            if (RectF(0f, debugTop, 344f * density, debugTop + 320f * density).contains(x, y)) {
                return true
            }
        }

        if (centerLoadingKeyVisible && chrome != PlayerChromeLayout.Compact) {
            val keySizePx =
                centerClusterHeightPx.takeIf { it > 0f }
                    ?: (playerCenterSpec(videoWidth / density).playSizeDp * density)
            if (playerCenterLoadingKeyHitRect(videoWidth, videoHeight, keySizePx).contains(x, y)) {
                return true
            }
        }

        if (!controlsVisible) return false

        if (chrome == PlayerChromeLayout.Compact) {
            val barHeight = compactBarHeightPx.takeIf { it > 0f } ?: 56f * density
            return y >= height - barHeight
        }

        if (x > videoWidth || y > videoHeight) return false

        // 竖屏画面区更矮，命中带跟着收窄，否则整块画面区都被控件吃掉、手势无处可落；
        // 有实测高度时用实测（顶栏 / 底栏随形态变高变矮），没有则按骨架取保守值
        val portrait = chrome == PlayerChromeLayout.SplitPortrait
        val topHeight =
            topBarHeightPx.takeIf { it > 0f } ?: ((if (portrait) 64f else 76f) * density)
        val topBand = RectF(0f, 0f, videoWidth, topHeight)
        /*
         * 中央 = 播放簇（W11 反馈③：上一个 · 快退 · 播放 · 快进 · 下一个 五键居中）。命中块跟控件实测尺寸同源
         * （窄窗会收尺寸，见 playerCenterSpec），画面其余部分照旧交给手势；
         * 错误卡片出现时放大到 600×400dp，否则「重试」点不到。
         */
        val centerHalfWidth =
            if (errorVisible) {
                300f
            } else {
                // 宽度按实测的一半再放 8dp 余量（手指落点不需要像素级精确）
                ((centerClusterWidthPx / 2f) / density + 8f).coerceAtLeast(60f)
            }
        val centerHalfHeight = if (errorVisible) 200f else 40f
        val centerBand =
            RectF(
                videoWidth / 2f - centerHalfWidth * density,
                videoHeight / 2f - centerHalfHeight * density,
                videoWidth / 2f + centerHalfWidth * density,
                videoHeight / 2f + centerHalfHeight * density,
            )
        // 锁定键（W11 反馈②）：右缘垂直居中的一个小方块，键之外的右缘仍然放行给手势。
        // W4-T22：键尺寸随版式规格收放（窄窗 38dp / 宽屏 44dp），命中块改用控制层回传的实测矩形。
        val lockBand =
            lockKeyRectPx
                ?: HitRect(
                    left = videoWidth - 76f * density,
                    top = videoHeight / 2f - 36f * density,
                    right = videoWidth,
                    bottom = videoHeight / 2f + 36f * density,
                )
        // 底栏 = 左下角传输行 + 通栏进度条；有实测高度就按实测
        val bottomBandHeight =
            bottomBarHeightPx.takeIf { it > 0f }
                // W12 终版底栏 = 进度条一行（时间-条-时间）+ 6 键工具行，比 W11 的「工具行 + 时间行 + 进度条」矮一截
                ?: ((if (portrait) 110f else 118f) * density)
        val bottomBand = RectF(0f, videoHeight - bottomBandHeight, videoWidth, videoHeight)
        return topBand.contains(x, y) ||
            centerBand.contains(x, y) ||
            lockBand.contains(x, y) ||
            bottomBand.contains(x, y)
    }

    /**
     * 锁定态只留解锁键可点：优先用控制层回传的解锁键实测矩形，未回传时按「画面区右缘垂直居中」兜底。
     *
     * 兜底也**不能**用容器高度取中点——竖屏容器下半截是选集区，中点会落到画面区之外（W4-T22 真机复现）。
     */
    private fun lockTargetRect(): HitRect {
        (unlockKeyRectPx ?: lockKeyRectPx)?.let {
            return it
        }

        val videoWidth = videoWidthPx.takeIf { it > 0f } ?: width.toFloat()
        val videoHeight = videoHeightPx.takeIf { it > 0f } ?: height.toFloat()
        val half = LOCK_TARGET_FALLBACK_DP * density / 2f
        return HitRect(
            left = videoWidth - LOCK_TARGET_FALLBACK_DP * density,
            top = videoHeight / 2f - half,
            right = videoWidth,
            bottom = videoHeight / 2f + half,
        )
    }
}

/** 容器坐标下的命中矩形（px）。纯 Kotlin，便于单测「实测矩形 → 命中判定」的换算。 */
data class HitRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom
}

/** 控制层回传给宿主的绘制状态。逻辑触摸可见性保持独立；宿主是否保留 Compose 合成只看真实绘制层与常驻骨架。 */
internal data class PlayerOverlayRegions(
    val controlsVisible: Boolean = true,
    val chromeDrawing: Boolean = true,
    val panelOpen: Boolean = false,
    val locked: Boolean = false,
    val errorVisible: Boolean = false,
    val buffering: Boolean = false,
    val centerLoadingKeyVisible: Boolean = false,
    val skipChipVisible: Boolean = false,
    val debugOverlayVisible: Boolean = false,
)

internal fun PlayerOverlayRegions.shouldKeepComposition(chromeKeepsComposition: Boolean): Boolean =
    chromeDrawing ||
        panelOpen ||
        locked ||
        errorVisible ||
        buffering ||
        centerLoadingKeyVisible ||
        skipChipVisible ||
        debugOverlayVisible ||
        chromeKeepsComposition

internal fun playerCenterLoadingKeyHitRect(
    videoWidthPx: Float,
    videoHeightPx: Float,
    keySizePx: Float,
): HitRect {
    val half = keySizePx / 2f
    return HitRect(
        left = videoWidthPx / 2f - half,
        top = videoHeightPx / 2f - half,
        right = videoWidthPx / 2f + half,
        bottom = videoHeightPx / 2f + half,
    )
}

/** 实测矩形缺失时的锁定键兜底块（dp）：右缘一个 60dp 见方，垂直居中于画面区 */
private const val LOCK_TARGET_FALLBACK_DP = 60f
