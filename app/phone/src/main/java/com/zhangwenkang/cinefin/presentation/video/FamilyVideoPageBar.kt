package com.zhangwenkang.cinefin.presentation.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.film.presentation.library.FamilyVideoPage

@Composable
internal fun FamilyVideoPageBar(
    page: FamilyVideoPage,
    enabled: Boolean,
    sidePaddingStart: Dp,
    sidePaddingEnd: Dp,
    bottomPadding: Dp,
    onPageChange: (Int) -> Unit,
) {
    val colors = LocalCinefinColors.current
    val expanded = LocalConfiguration.current.screenWidthDp >= 600
    val pageTextStyle = if (expanded) CinefinType.BodyLarge else CinefinType.BodyMedium
    var showJump by rememberSaveable { mutableStateOf(false) }
    Surface(color = colors.surface) {
        Column {
            HorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.18f))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(if (expanded) 60.dp else 48.dp)
                        .padding(
                            start = sidePaddingStart,
                            end = sidePaddingEnd,
                        ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    enabled = enabled && page.number > 1,
                    onClick = { onPageChange(page.number - 1) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                ) {
                    Text(
                        stringResource(FilmR.string.family_video_previous_page),
                        style = pageTextStyle,
                    )
                }
                TextButton(
                    enabled = enabled && page.totalPages > 1,
                    onClick = { showJump = true },
                    modifier = Modifier.widthIn(min = if (expanded) 112.dp else 84.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.onSurfaceVariant.copy(alpha = 0.28f)),
                    colors =
                        ButtonDefaults.textButtonColors(
                            containerColor = colors.onSurfaceVariant.copy(alpha = 0.10f),
                            contentColor = colors.onSurface,
                        ),
                ) {
                    Text(
                        stringResource(
                            FilmR.string.family_video_page_indicator,
                            page.number,
                            page.totalPages,
                        ),
                        style = pageTextStyle,
                    )
                }
                TextButton(
                    enabled = enabled && page.number < page.totalPages,
                    onClick = { onPageChange(page.number + 1) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                ) {
                    Text(stringResource(FilmR.string.family_video_next_page), style = pageTextStyle)
                }
            }
            Spacer(Modifier.height(bottomPadding))
        }
    }
    if (showJump) {
        FamilyVideoJumpDialog(
            page = page,
            onDismiss = { showJump = false },
            onJump = {
                showJump = false
                onPageChange(it)
            },
        )
    }
}

@Composable
private fun FamilyVideoJumpDialog(
    page: FamilyVideoPage,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
) {
    val colors = LocalCinefinColors.current
    val keyboard = LocalSoftwareKeyboardController.current
    var input by rememberSaveable { mutableStateOf(page.number.toString()) }
    val destination = input.toIntOrNull()?.takeIf { it in 1..page.totalPages }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { dialogWindow?.setDimAmount(0f) }

        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val expanded = maxWidth >= 600.dp
            val width = if (expanded) maxWidth * 0.47f else maxWidth * 0.61f
            val scale = if (expanded) 1.22f else 1f
            Surface(
                modifier = Modifier.width(width.coerceIn(224.dp, 380.dp)),
                color = colors.surfaceContainer,
                shape = RoundedCornerShape(18.dp * scale),
                border = BorderStroke(1.dp, colors.outlineVariant),
            ) {
                Column(modifier = Modifier.padding(20.dp * scale)) {
                    Text(
                        text = stringResource(FilmR.string.family_video_jump_title),
                        style = if (expanded) CinefinType.TitleLarge else CinefinType.TitleMedium,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(18.dp * scale))
                    val fieldShape = RoundedCornerShape(10.dp * scale)
                    BasicTextField(
                        value = input,
                        onValueChange = { value ->
                            input = value.filter { it in '0'..'9' }.take(10)
                        },
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(40.dp * scale)
                                .border(1.dp, colors.auroraInk, fieldShape),
                        singleLine = true,
                        cursorBrush = SolidColor(colors.auroraInk),
                        textStyle = CinefinType.BodyLarge.copy(color = colors.onSurface),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        decorationBox = { field ->
                            Box(
                                Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                field()
                            }
                        },
                    )
                    Spacer(Modifier.height(4.dp * scale))
                    Text(
                        text =
                            stringResource(FilmR.string.family_video_jump_range, page.totalPages),
                        style = if (expanded) CinefinType.BodyMedium else CinefinType.BodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp * scale))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            colors =
                                ButtonDefaults.textButtonColors(
                                    contentColor = colors.onSurfaceVariant
                                ),
                        ) {
                            Text(stringResource(CoreR.string.cancel))
                        }
                        Button(
                            enabled = destination != null,
                            onClick = {
                                keyboard?.hide()
                                destination?.let(onJump)
                            },
                            shape = RoundedCornerShape(10.dp * scale),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = colors.aurora1,
                                    contentColor = colors.onAurora,
                                ),
                        ) {
                            Text(stringResource(FilmR.string.family_video_jump_confirm))
                        }
                    }
                }
            }
        }
    }
}
