package com.zhangwenkang.cinefin.presentation.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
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
    var showJump by rememberSaveable { mutableStateOf(false) }
    Surface(color = colors.surface) {
        Column {
            HorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.18f))
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(48.dp)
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
                    Text(stringResource(FilmR.string.family_video_previous_page))
                }
                TextButton(
                    enabled = enabled && page.totalPages > 1,
                    onClick = { showJump = true },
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
                        )
                    )
                }
                TextButton(
                    enabled = enabled && page.number < page.totalPages,
                    onClick = { onPageChange(page.number + 1) },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurface),
                ) {
                    Text(stringResource(FilmR.string.family_video_next_page))
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(bottomPadding))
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(FilmR.string.family_video_jump_title)) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { value -> input = value.filter { it in '0'..'9' }.take(10) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = {
                    Text(stringResource(FilmR.string.family_video_jump_range, page.totalPages))
                },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(CoreR.string.cancel)) }
        },
        confirmButton = {
            Button(
                enabled = destination != null,
                onClick = {
                    keyboard?.hide()
                    destination?.let(onJump)
                },
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.aurora1,
                        contentColor = colors.onAurora,
                    ),
            ) {
                Text(stringResource(FilmR.string.family_video_jump_confirm))
            }
        },
    )
}
