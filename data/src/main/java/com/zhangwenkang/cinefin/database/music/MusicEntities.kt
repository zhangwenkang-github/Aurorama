package com.zhangwenkang.cinefin.database.music

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/** 音乐队列条目（position = 队列内顺序，整表替换式保存；[kind] 区分主队列与接下来播放）。 */
@Entity(tableName = "music_queue_items")
data class MusicQueueItemEntity(
    @PrimaryKey val position: Int,
    val itemId: String,
    val name: String,
    val mediaSourceId: String,
    val playbackPositionMs: Long,
    val mediaSourceUri: String,
    val thumbnailUri: String?,
    val indexNumber: Int?,
    /** P01：队列行与冷启动恢复必须保留歌手，旧 v6 行为 null。 */
    val artist: String? = null,
    /** W5 T5：MAIN = 主队列，UP_NEXT = 接下来播放；v3 旧数据由迁移补默认值。 */
    @ColumnInfo(defaultValue = "MAIN") val kind: String = StoredQueueKind.MAIN,
    /** W5-T8（MUSIC-49）：本地文件缺失 / 授权失效；v4 旧数据由迁移补默认值 0。 */
    @ColumnInfo(defaultValue = "0") val unavailable: Boolean = false,
)

/** 队列状态（固定单行，id 恒为 [SINGLETON_ID]）。 */
@Entity(tableName = "music_queue_state")
data class MusicQueueStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val currentIndex: Int,
    val positionMs: Long,
    val repeatMode: String,
    val shuffleEnabled: Boolean,
    val source: String,
    val sourceId: String?,
    val savedAt: Long,
    /** 逗号分隔的 ExoPlayer 实际 shuffle 序；旧 v2 行为 null。 */
    val shuffleOrder: String? = null,
    /** 与 [shuffleOrder] 同代的恢复种子；无可恢复实际序时为 null。 */
    val shuffleSeed: Long? = null,
    /** W5 T5（MUSIC-12）：随机并保持当前曲目居首；v3 旧数据由迁移补默认值 false。 */
    @ColumnInfo(defaultValue = "0") val shuffleKeepCurrentFirst: Boolean = false,
    val owner: String? = null,
) {
    companion object {
        const val SINGLETON_ID = 0
    }
}

/** 最近播放（本地，itemId 主键；重复播放覆盖 playedAt）。 */
@Entity(tableName = "music_recent")
data class MusicRecentEntity(
    @PrimaryKey val itemId: String,
    val name: String,
    val albumName: String,
    val artist: String?,
    val imageUri: String?,
    val runtimeTicks: Long,
    val playedAt: Long,
    /** W9-T2：服务器身份快照（v5 旧行迁移后为 null，本地媒体库曲目同样为 null）。 */
    val serverId: String? = null,
    val userId: String? = null,
)

/** 本地歌单元数据；条目顺序与曲目身份由 [LocalPlaylistEntryEntity] 持有。 */
@Entity(tableName = "local_playlists")
data class LocalPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * 本地歌单有序条目。
 *
 * [serverId] / [userId] / [libraryId] 是全量命名空间；不属于当前来源的列使用固定哨兵，避免 SQLite 唯一索引把多个 `NULL`
 * 视为互不冲突。标题、路径和 URI 只保存为展示 / 解析快照，不参与身份。
 */
@Entity(
    tableName = "local_playlist_entries",
    foreignKeys =
        [
            ForeignKey(
                entity = LocalPlaylistEntity::class,
                parentColumns = ["id"],
                childColumns = ["playlistId"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices =
        [
            Index(value = ["playlistId"], name = "index_local_playlist_entries_playlistId"),
            Index(
                value =
                    [
                        "playlistId",
                        "trackKind",
                        "serverId",
                        "userId",
                        "libraryId",
                        "itemId",
                    ],
                name = "index_local_playlist_entries_identity",
                // P01：同一曲目可在歌单里按队列顺序重复出现；身份索引只用于查询，不再承担去重。
            ),
            Index(
                value = ["playlistId", "position"],
                name = "index_local_playlist_entries_position",
                unique = true,
            ),
        ],
)
data class LocalPlaylistEntryEntity(
    @PrimaryKey val id: String,
    val playlistId: String,
    val trackKind: String,
    val serverId: String,
    val userId: String,
    val libraryId: Long,
    val itemId: String,
    val displayName: String,
    val albumName: String,
    val artist: String?,
    val imageUri: String?,
    val mediaSourceUri: String?,
    val runtimeTicks: Long,
    val position: Int,
)
