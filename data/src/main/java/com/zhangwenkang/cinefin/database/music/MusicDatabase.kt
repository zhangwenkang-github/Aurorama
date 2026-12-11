package com.zhangwenkang.cinefin.database.music

import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * 音乐线独立数据库（W21-R2）。
 *
 * 队列与最近播放不挤进 `ServerDatabase`：W20 正在改 data 层的服务器库 schema / 迁移， 独立库让两波改动在文件级别完全隔离（本波全部为新增文件）。
 */
@Database(
    entities =
        [
            MusicQueueItemEntity::class,
            MusicQueueStateEntity::class,
            MusicRecentEntity::class,
            LocalPlaylistEntity::class,
            LocalPlaylistEntryEntity::class,
        ],
    version = 8,
    exportSchema = true,
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun musicQueueDao(): MusicQueueDao

    abstract fun musicRecentDao(): MusicRecentDao

    abstract fun localPlaylistDao(): LocalPlaylistDao

    companion object {
        /** v1 → v2 仅新增本地歌单表和索引；队列 / 最近播放不迁移、不重建。 */
        val MIGRATION_1_2 =
            object : Migration(startVersion = 1, endVersion = 2) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    connection.execSQL(
                        "CREATE TABLE IF NOT EXISTS `local_playlists` (" +
                            "`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                            "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`id`))"
                    )
                    connection.execSQL(
                        "CREATE TABLE IF NOT EXISTS `local_playlist_entries` (" +
                            "`id` TEXT NOT NULL, `playlistId` TEXT NOT NULL, " +
                            "`trackKind` TEXT NOT NULL, `serverId` TEXT NOT NULL, " +
                            "`userId` TEXT NOT NULL, `libraryId` INTEGER NOT NULL, " +
                            "`itemId` TEXT NOT NULL, `displayName` TEXT NOT NULL, " +
                            "`albumName` TEXT NOT NULL, `artist` TEXT, `imageUri` TEXT, " +
                            "`mediaSourceUri` TEXT, `runtimeTicks` INTEGER NOT NULL, " +
                            "`position` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                            "FOREIGN KEY(`playlistId`) REFERENCES `local_playlists`(`id`) " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )"
                    )
                    connection.execSQL(
                        "CREATE INDEX IF NOT EXISTS " +
                            "`index_local_playlist_entries_playlistId` " +
                            "ON `local_playlist_entries` (`playlistId`)"
                    )
                    connection.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS " +
                            "`index_local_playlist_entries_identity` " +
                            "ON `local_playlist_entries` (`playlistId`, `trackKind`, " +
                            "`serverId`, `userId`, `libraryId`, `itemId`)"
                    )
                    connection.execSQL(
                        "CREATE UNIQUE INDEX IF NOT EXISTS " +
                            "`index_local_playlist_entries_position` " +
                            "ON `local_playlist_entries` (`playlistId`, `position`)"
                    )
                }
            }

        /** v2 → v3 只扩展队列状态行；所有旧值与歌单 / 最近播放行保持不变。 */
        val MIGRATION_2_3 =
            object : Migration(startVersion = 2, endVersion = 3) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    connection.execSQL(
                        "ALTER TABLE `music_queue_state` ADD COLUMN `shuffleOrder` TEXT"
                    )
                    connection.execSQL(
                        "ALTER TABLE `music_queue_state` ADD COLUMN `shuffleSeed` INTEGER"
                    )
                }
            }

        /**
         * v3 → v4（W5 T5，MUSIC-09/12）：队列条目加分区列、状态行加随机细分列。
         *
         * 全部是带默认值的追加列，旧行自动归为「主队列 + 全随机」，不重建表、不动歌单与最近播放。 迁移**幂等**：语句由
         * [musicQueueMigration3To4Statements] 按现有列裁剪，重复执行不会因为列已存在而失败。
         */
        val MIGRATION_3_4 =
            object : Migration(startVersion = 3, endVersion = 4) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    musicQueueMigration3To4Statements { table -> connection.tableColumns(table) }
                        .forEach { sql -> connection.execSQL(sql) }
                }
            }

        /**
         * v4 → v5（W5 T8，MUSIC-49）：队列条目追加「不可用」标记列。
         *
         * 带默认值的单列追加，旧行自动视为可播；迁移幂等（列已存在则跳过），不重建表。
         */
        val MIGRATION_4_5 =
            object : Migration(startVersion = 4, endVersion = 5) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    musicQueueMigration4To5Statements { table -> connection.tableColumns(table) }
                        .forEach { sql -> connection.execSQL(sql) }
                }
            }

        /**
         * v5 → v6（W9-T2，F1b）：最近播放追加服务器身份两列。
         *
         * 两列都可空：旧行（以及本地媒体库曲目）保持 null，等下次播放时写入新身份； 只追加列，不重建表、不动队列与歌单。
         */
        val MIGRATION_5_6 =
            object : Migration(startVersion = 5, endVersion = 6) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    musicRecentMigration5To6Statements { table -> connection.tableColumns(table) }
                        .forEach { sql -> connection.execSQL(sql) }
                }
            }

        /**
         * v6 → v7（P01）：本地歌单允许重复曲目。
         *
         * 队列补 artist，供恢复后的队列行与整队加入歌单使用；同时把身份索引从唯一改为普通索引。 不动已有表和条目，只追加可空列并重建索引。
         */
        val MIGRATION_6_7 =
            object : Migration(startVersion = 6, endVersion = 7) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    musicMigration6To7Statements { table -> connection.tableColumns(table) }
                        .forEach { sql -> connection.execSQL(sql) }
                }
            }
        val MIGRATION_7_8 =
            object : Migration(7, 8) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    connection.execSQL("ALTER TABLE music_queue_state ADD COLUMN owner TEXT")
                }
            }
    }
}

/**
 * v3 → v4 的追加列语句（纯函数，可 JVM 单测）。
 *
 * 入参是「读某张表现有列名」的探针；列已存在就跳过，因此迁移可安全重放（幂等）。
 */
internal fun musicQueueMigration3To4Statements(
    existingColumns: (String) -> Set<String>
): List<String> = buildList {
    if ("kind" !in existingColumns("music_queue_items")) {
        add("ALTER TABLE `music_queue_items` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'MAIN'")
    }
    if ("shuffleKeepCurrentFirst" !in existingColumns("music_queue_state")) {
        add(
            "ALTER TABLE `music_queue_state` ADD COLUMN " +
                "`shuffleKeepCurrentFirst` INTEGER NOT NULL DEFAULT 0"
        )
    }
}

/** v4 → v5 的追加列语句（纯函数，可 JVM 单测）：列已存在就跳过，迁移可安全重放。 */
internal fun musicQueueMigration4To5Statements(
    existingColumns: (String) -> Set<String>
): List<String> = buildList {
    if ("unavailable" !in existingColumns("music_queue_items")) {
        add("ALTER TABLE `music_queue_items` ADD COLUMN `unavailable` INTEGER NOT NULL DEFAULT 0")
    }
}

/** v5 → v6 的追加列语句（W9-T2）：只有可空列，旧行保持 null；列已存在就跳过，迁移可安全重放。 */
internal fun musicRecentMigration5To6Statements(
    existingColumns: (String) -> Set<String>
): List<String> = buildList {
    val current = existingColumns("music_recent")
    if ("serverId" !in current) {
        add("ALTER TABLE `music_recent` ADD COLUMN `serverId` TEXT")
    }
    if ("userId" !in current) {
        add("ALTER TABLE `music_recent` ADD COLUMN `userId` TEXT")
    }
}

/** v6 → v7：队列补 artist，歌单身份索引改为非唯一；均可对已完成迁移重放。 */
internal fun musicMigration6To7Statements(existingColumns: (String) -> Set<String>): List<String> =
    buildList {
        if ("artist" !in existingColumns("music_queue_items")) {
            add("ALTER TABLE `music_queue_items` ADD COLUMN `artist` TEXT")
        }
        add("DROP INDEX IF EXISTS `index_local_playlist_entries_identity`")
        add(
            "CREATE INDEX IF NOT EXISTS `index_local_playlist_entries_identity` " +
                "ON `local_playlist_entries` (`playlistId`, `trackKind`, `serverId`, " +
                "`userId`, `libraryId`, `itemId`)"
        )
    }

private fun SQLiteConnection.tableColumns(table: String): Set<String> = buildSet {
    prepare("PRAGMA table_info(`$table`)").use { statement ->
        while (statement.step()) {
            add(statement.getText(1))
        }
    }
}
