package com.zhangwenkang.cinefin.repository

import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.models.FindroidSource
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
        val stored = getSource(sourceId) ?: return@withContext null
        if (
            stored.id != sourceId ||
                stored.itemId != itemId ||
                stored.type != FindroidSourceType.LOCAL ||
                stored.originServerId != origin.serverId ||
                !stored.originUserId.equals(origin.userId.toString(), ignoreCase = true)
        ) {
            return@withContext null
        }
        val file = musicQueueFile(stored.path) ?: return@withContext null
        if (expectedPath != null && musicQueueFile(expectedPath) != file) return@withContext null
        if (file.name.endsWith(".download", ignoreCase = true)) return@withContext null
        val size = file.length()
        if (size <= 0L || (stored.totalBytes > 0L && stored.totalBytes != size)) {
            return@withContext null
        }
        stored.copy(path = file.path).toFindroidSource(this@findMusicQueueDownload).takeIf {
            it.isAvailableForSourceSelection()
        }
    }

private fun musicQueueFile(value: String): File? = runCatching {
    val file = if (value.startsWith("file:", ignoreCase = true)) File(URI(value)) else File(value)
    file.takeIf { it.isAbsolute }?.toPath()?.normalize()?.toFile()
}
    .getOrNull()
