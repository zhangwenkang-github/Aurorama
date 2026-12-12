package com.zhangwenkang.cinefin.repository

import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceDto
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.models.isAvailableForSourceSelection
import com.zhangwenkang.cinefin.models.toFindroidSource
import java.io.File
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun ServerDatabaseDao.findMusicQueueDownload(
    itemId: UUID,
    sourceId: String,
    origin: JellyfinOrigin,
    expectedPath: String?,
): FindroidSource? =
    withContext(Dispatchers.IO) {
        if (sourceId.isBlank()) return@withContext null
        val stored = getSource(sourceId)?.takeIf { it.id == sourceId } ?: return@withContext null
        verifiedMusicQueueDownload(stored, itemId, origin, expectedPath)
    }

internal suspend fun ServerDatabaseDao.findMusicQueueDownload(
    itemId: UUID,
    origin: JellyfinOrigin,
    expectedPath: String? = null,
): FindroidSource? =
    withContext(Dispatchers.IO) {
        getSources(itemId).firstNotNullOfOrNull { stored ->
            verifiedMusicQueueDownload(stored, itemId, origin, expectedPath)
        }
    }

/** 离线清单允许无账号点播。只认所选本机源，不能回退到同 ID 的另一份文件。 */
internal suspend fun ServerDatabaseDao.findOfflineMusicDownload(
    itemId: UUID,
    sourceId: String,
): FindroidSource? =
    withContext(Dispatchers.IO) {
        if (sourceId.isBlank()) return@withContext null
        val stored = getSource(sourceId) ?: return@withContext null
        if (stored.id != sourceId || !stored.allowOffline) return@withContext null
        completedMusicFile(stored, itemId, expectedPath = null)
    }

private suspend fun ServerDatabaseDao.verifiedMusicQueueDownload(
    stored: FindroidSourceDto,
    itemId: UUID,
    origin: JellyfinOrigin,
    expectedPath: String?,
): FindroidSource? {
    if (
        stored.originServerId != origin.serverId ||
            !stored.originUserId.equals(origin.userId.toString(), ignoreCase = true)
    ) {
        return null
    }
    return completedMusicFile(stored, itemId, expectedPath)
}

private suspend fun ServerDatabaseDao.completedMusicFile(
    stored: FindroidSourceDto,
    itemId: UUID,
    expectedPath: String?,
): FindroidSource? {
    if (stored.itemId != itemId || stored.type != FindroidSourceType.LOCAL) return null
    val file = musicQueueFile(stored.path) ?: return null
    if (expectedPath != null && musicQueueFile(expectedPath) != file) return null
    if (file.name.endsWith(".download", ignoreCase = true)) return null
    val size = file.length()
    if (size <= 0L || (stored.totalBytes > 0L && stored.totalBytes != size)) return null
    return stored.copy(path = file.path).toFindroidSource(this).takeIf {
        it.isAvailableForSourceSelection()
    }
}

private fun musicQueueFile(value: String): File? = runCatching {
    val file = if (value.startsWith("file:", ignoreCase = true)) File(URI(value)) else File(value)
    file.takeIf { it.isAbsolute }?.toPath()?.normalize()?.toFile()
}
    .getOrNull()
