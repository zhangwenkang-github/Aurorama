package com.zhangwenkang.cinefin.presentation.setup.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButton
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButtonSize
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButtonVariant
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.models.User
import com.zhangwenkang.cinefin.presentation.components.TopBarAction
import com.zhangwenkang.cinefin.presentation.setup.components.RootLayout
import com.zhangwenkang.cinefin.presentation.setup.components.SetupBrandMark
import com.zhangwenkang.cinefin.presentation.setup.components.UserItem
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.setup.R as SetupR
import com.zhangwenkang.cinefin.setup.domain.SavedUserActivationFailure
import com.zhangwenkang.cinefin.setup.presentation.users.UsersAction
import com.zhangwenkang.cinefin.setup.presentation.users.UsersEvent
import com.zhangwenkang.cinefin.setup.presentation.users.UsersState
import com.zhangwenkang.cinefin.setup.presentation.users.UsersViewModel
import com.zhangwenkang.cinefin.utils.ObserveAsEvents
import java.util.UUID

@Composable
fun UsersScreen(
    navigateToHome: () -> Unit,
    onChangeServerClick: () -> Unit,
    onAddClick: () -> Unit,
    onBackClick: () -> Unit,
    onPublicUserClick: (String) -> Unit,
    onSavedUserReLoginClick: (String) -> Unit,
    showBack: Boolean = true,
    /** W36：无账号离线模式入口。 */
    onOfflineClick: () -> Unit = {},
    viewModel: UsersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isOfflineMode = LocalOfflineMode.current

    LaunchedEffect(true) { viewModel.loadUsers() }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is UsersEvent.NavigateToHome -> navigateToHome()
        }
    }

    UsersScreenLayout(
        state = state,
        showBack = showBack,
        isOfflineMode = isOfflineMode,
        onOfflineClick = onOfflineClick,
        onAction = { action ->
            when (action) {
                is UsersAction.OnChangeServerClick -> onChangeServerClick()
                is UsersAction.OnAddClick -> onAddClick()
                is UsersAction.OnBackClick -> onBackClick()
                is UsersAction.OnPublicUserClick -> onPublicUserClick(action.username)
                is UsersAction.OnSavedUserReLoginClick -> onSavedUserReLoginClick(action.username)
                else -> Unit
            }
            viewModel.onAction(action)
        },
    )
}

@Composable
private fun UsersScreenLayout(
    state: UsersState,
    showBack: Boolean = true,
    isOfflineMode: Boolean = false,
    onOfflineClick: () -> Unit = {},
    onAction: (UsersAction) -> Unit,
) {
    var openDeleteDialog by remember { mutableStateOf(false) }
    var selectedUser by remember { mutableStateOf<User?>(null) }

    RootLayout {
        Column(
            modifier =
                Modifier.padding(horizontal = CinefinSpacing.Space8)
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .align(Alignment.Center)
        ) {
            Spacer(modifier = Modifier.weight(0.15f))
            SetupBrandMark(
                markSize = 44.dp,
                subtitle = state.serverName ?: stringResource(CoreR.string.app_tagline),
            )
            Spacer(modifier = Modifier.height(CinefinSpacing.Space10))
            Text(
                text = stringResource(SetupR.string.users),
                style = CinefinType.HeadlineMedium,
                color = LocalCinefinColors.current.onSurface,
            )
            Text(
                text = stringResource(SetupR.string.server_subtitle, state.serverName ?: ""),
                style = CinefinType.BodyMedium,
                color = LocalCinefinColors.current.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(CinefinSpacing.Space8))
            if (state.users.isEmpty() && state.publicUsers.isEmpty()) {
                Text(
                    text = stringResource(SetupR.string.users_no_users),
                    style = CinefinType.BodyMedium,
                )
                Spacer(modifier = Modifier.weight(1f))
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    items(state.users) { user ->
                        val reloginFailure = state.reloginRequirements[user.id]
                        Column(modifier = Modifier.fillMaxWidth()) {
                            UserItem(
                                name = user.name,
                                isCurrent = !isOfflineMode && user.id == state.currentUserId,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    onAction(
                                        if (reloginFailure == null) {
                                            UsersAction.OnUserClick(userId = user.id)
                                        } else {
                                            UsersAction.OnSavedUserReLoginClick(
                                                username = user.name
                                            )
                                        }
                                    )
                                },
                                onLongClick = {
                                    selectedUser = user
                                    openDeleteDialog = true
                                },
                            )
                            reloginFailure?.let { failure ->
                                Text(
                                    text = stringResource(activationFailureStringRes(failure)),
                                    style = CinefinType.BodySmall,
                                    color = LocalCinefinColors.current.error,
                                    modifier = Modifier.padding(horizontal = CinefinSpacing.Space4),
                                )
                                TextButton(
                                    onClick = {
                                        onAction(
                                            UsersAction.OnSavedUserReLoginClick(
                                                username = user.name
                                            )
                                        )
                                    },
                                    modifier = Modifier.align(Alignment.End),
                                ) {
                                    Text(text = stringResource(SetupR.string.users_btn_relogin))
                                }
                            }
                        }
                    }
                    items(state.publicUsers) { user ->
                        UserItem(
                            name = user.name,
                            modifier = Modifier.fillMaxWidth().alpha(0.7f),
                            onClick = {
                                onAction(UsersAction.OnPublicUserClick(username = user.name))
                            },
                            onLongClick = {},
                        )
                    }
                }
            }
            if (state.activatingUserId != null) {
                Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
                Text(
                    text = stringResource(SetupR.string.users_verifying),
                    style = CinefinType.BodySmall,
                    color = LocalCinefinColors.current.onSurfaceVariant,
                )
            }
            state.activationFailure?.let { failure ->
                Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
                Text(
                    text = stringResource(activationFailureStringRes(failure)),
                    style = CinefinType.BodySmall,
                    color = LocalCinefinColors.current.error,
                )
            }
        }
        if (showBack) {
            TopBarAction(
                icon = CoreR.drawable.ic_arrow_left,
                onClick = { onAction(UsersAction.OnBackClick) },
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        TopBarAction(
            icon = CoreR.drawable.ic_server,
            onClick = { onAction(UsersAction.OnChangeServerClick) },
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 8.dp),
        )
        CinefinButton(
            text = stringResource(SetupR.string.users_btn_add_user),
            onClick = { onAction(UsersAction.OnAddClick) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(CinefinSpacing.Space6),
            variant = CinefinButtonVariant.Filled,
            size = CinefinButtonSize.Medium,
            icon = { tint ->
                Icon(
                    painter = painterResource(CoreR.drawable.ic_plus),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
        CinefinButton(
            text = "离线模式",
            onClick = onOfflineClick,
            modifier = Modifier.align(Alignment.BottomStart).padding(CinefinSpacing.Space6),
            variant = CinefinButtonVariant.Outlined,
            size = CinefinButtonSize.Medium,
        )

        if (openDeleteDialog && selectedUser != null) {
            AlertDialog(
                title = { Text(text = stringResource(SetupR.string.remove_user_dialog)) },
                text = {
                    Text(
                        text =
                            stringResource(
                                SetupR.string.remove_user_dialog_text,
                                selectedUser!!.name,
                            )
                    )
                },
                onDismissRequest = { openDeleteDialog = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            openDeleteDialog = false
                            onAction(UsersAction.OnDeleteUser(selectedUser!!.id))
                        }
                    ) {
                        Text(text = stringResource(SetupR.string.confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { openDeleteDialog = false }) {
                        Text(text = stringResource(SetupR.string.cancel))
                    }
                },
            )
        }
    }
}

private fun activationFailureStringRes(failure: SavedUserActivationFailure): Int =
    when (failure) {
        SavedUserActivationFailure.TOKEN_EXPIRED,
        SavedUserActivationFailure.SERVER_TOKEN_REJECTED ->
            SetupR.string.users_activation_token_rejected
        SavedUserActivationFailure.ACCESS_TOKEN_MISSING ->
            SetupR.string.users_activation_token_missing
        SavedUserActivationFailure.SERVER_UNAVAILABLE ->
            SetupR.string.users_activation_server_unavailable
        SavedUserActivationFailure.USER_UNAVAILABLE ->
            SetupR.string.users_activation_user_unavailable
        SavedUserActivationFailure.UNKNOWN -> SetupR.string.users_activation_unknown
        SavedUserActivationFailure.INTERRUPTED -> SetupR.string.users_activation_interrupted
        SavedUserActivationFailure.IDENTITY_RECOVERING ->
            SetupR.string.users_activation_identity_recovering
    }

@PreviewScreenSizes
@Composable
private fun UsersScreenLayoutPreview() {
    CinefinTheme {
        UsersScreenLayout(
            state =
                UsersState(
                    users = listOf(User(id = UUID.randomUUID(), name = "Bob", serverId = "")),
                    publicUsers =
                        listOf(User(id = UUID.randomUUID(), name = "Alice", serverId = "")),
                ),
            onAction = {},
        )
    }
}
