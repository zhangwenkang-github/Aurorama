package com.zhangwenkang.cinefin.core.presentation.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors

@Immutable
data class CinefinCategoryMenuOption(
    val id: String,
    val label: String,
    @DrawableRes val iconRes: Int,
)

/**
 * Single current-category icon that opens the complete category list.
 *
 * Menu rows expose their checked state to accessibility and keep the selected icon visible.
 */
@Composable
fun CinefinCategoryMenu(
    categoryLabel: String,
    selectedId: String,
    options: List<CinefinCategoryMenuOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    triggerLabel: String? = null,
) {
    if (options.isEmpty()) return
    val colors = LocalCinefinColors.current
    val current = options.firstOrNull { it.id == selectedId } ?: options.first()
    val selectedState = stringResource(CoreR.string.category_menu_selected)
    val notSelectedState = stringResource(CoreR.string.category_menu_not_selected)
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        if (triggerLabel == null) {
            CinefinIconButton(onClick = { expanded = true }) { tint ->
                Icon(
                    painter = painterResource(current.iconRes),
                    contentDescription =
                        stringResource(
                            CoreR.string.category_menu_current_description,
                            categoryLabel,
                            current.label,
                        ),
                    tint = tint,
                )
            }
        } else {
            CinefinButton(
                text = triggerLabel,
                onClick = { expanded = true },
                modifier = Modifier.semantics { stateDescription = current.label },
                variant = CinefinButtonVariant.Text,
                size = CinefinButtonSize.Medium,
                icon = { tint ->
                    Icon(
                        painter = painterResource(CoreR.drawable.ic_view_grid),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CinefinShapes.Card,
            containerColor = colors.surfaceContainerHighest,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            options.forEach { option ->
                val checked = option.id == current.id
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            style = CinefinType.BodyLarge,
                            color = if (checked) navSelectedContent(colors) else colors.onSurface,
                        )
                    },
                    modifier =
                        Modifier.semantics {
                            selected = checked
                            stateDescription = if (checked) selectedState else notSelectedState
                        },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(option.iconRes),
                            contentDescription = null,
                            tint =
                                if (checked) navSelectedContent(colors)
                                else colors.onSurfaceVariant,
                        )
                    },
                    trailingIcon =
                        if (checked) {
                            {
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_check),
                                    contentDescription = null,
                                    tint = navSelectedContent(colors),
                                )
                            }
                        } else {
                            null
                        },
                    onClick = {
                        expanded = false
                        onSelect(option.id)
                    },
                )
            }
        }
    }
}
