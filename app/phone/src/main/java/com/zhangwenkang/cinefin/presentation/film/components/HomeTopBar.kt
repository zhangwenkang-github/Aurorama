package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.presentation.components.TopBarAction

/**
 * 首页顶栏：左侧抽屉入口、品牌标题和状态动作，下一行是整宽搜索入口。
 *
 * 搜索入口本身只导航到独立搜索目的地；搜索页进入后负责聚焦输入框并打开键盘，避免首页与搜索结果共用两套输入状态。
 */
@Composable
fun HomeTopBar(
    /** 抽屉入口；null = 不显示入口（控制台等不渲染侧柜的页面）。 */
    onOpenDrawer: (() -> Unit)?,
    onSearchClick: () -> Unit,
    isLoading: Boolean,
    isError: Boolean,
    onErrorClick: () -> Unit,
    onRetryClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    Column(modifier = modifier.fillMaxWidth().padding(bottom = CinefinSpacing.Space3)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onOpenDrawer != null) {
                TopBarAction(
                    icon = CoreR.drawable.ic_menu,
                    onClick = onOpenDrawer,
                    contentDescription = stringResource(CoreR.string.nav_open_drawer),
                )
                Spacer(Modifier.width(CinefinSpacing.Space2))
            }
            Text(
                text = stringResource(CoreR.string.app_name),
                modifier = Modifier.weight(1f),
                style = CinefinType.HeadlineMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            AnimatedVisibility(visible = isError, enter = fadeIn(), exit = fadeOut()) {
                TopBarAction(
                    icon = CoreR.drawable.ic_alert_circle,
                    onClick = onErrorClick,
                    tint = colors.error,
                )
            }

            AnimatedVisibility(visible = isLoading, enter = fadeIn(), exit = fadeOut()) {
                TopBarAction(onClick = onRetryClick) {
                    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        Surface(
            onClick = onSearchClick,
            modifier = Modifier.fillMaxWidth(),
            shape = CinefinShapes.Button,
            color = colors.surfaceContainerHigh,
        ) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = CinefinSpacing.Space4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(CoreR.drawable.ic_search),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(CinefinSpacing.Space3))
                Text(
                    text = stringResource(FilmR.string.search_home_hint),
                    style = CinefinType.BodyLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
