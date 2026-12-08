package com.zhangwenkang.cinefin.setup.presentation.users

import com.zhangwenkang.cinefin.models.User
import com.zhangwenkang.cinefin.setup.domain.SavedUserActivationFailure
import java.util.UUID

data class UsersState(
    val users: List<User> = emptyList(),
    val publicUsers: List<User> = emptyList(),
    val serverName: String? = null,
    val currentUserId: UUID? = null,
    val activatingUserId: UUID? = null,
    val activationFailure: SavedUserActivationFailure? = null,
    val reloginRequirements: Map<UUID, SavedUserActivationFailure> = emptyMap(),
)
