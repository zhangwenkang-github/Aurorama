package com.zhangwenkang.cinefin.database.music

import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** P01：真实 SQLite v6 → v7 迁移只解除重复曲目约束，不丢歌单行。 */
class LocalPlaylistMigrationTest {

    @Test
    fun `6 to 7 preserves rows and permits duplicate track identities`() {
        val fixture = Files.createTempFile("music-playlist-v6-", ".db").toFile()
        try {
            fixture.delete()
            connect(fixture).use { connection ->
                connection.createV6Tables()
                connection.insertPlaylist()
                connection.insertEntry(id = "entry-a", position = 0)
                assertEquals(1, connection.indexUnique(IDENTITY_INDEX))

                musicMigration6To7Statements { table -> connection.columns(table) }
                    .forEach { sql -> connection.execute(sql) }
                connection.execute("PRAGMA user_version = 7")

                assertEquals(0, connection.indexUnique(IDENTITY_INDEX))
                assertEquals(1, connection.indexUnique(POSITION_INDEX))
                assertTrue("artist" in connection.columns("music_queue_items"))
                musicMigration6To7Statements { table -> connection.columns(table) }
                    .forEach { sql -> connection.execute(sql) }
                assertEquals(0, connection.indexUnique(IDENTITY_INDEX))
                connection.query(
                    "SELECT id, itemId, position FROM local_playlist_entries ORDER BY position"
                ) { result ->
                    assertTrue(result.next())
                    assertEquals("entry-a", result.getString("id"))
                    assertEquals(ITEM_ID, result.getString("itemId"))
                    assertEquals(0, result.getInt("position"))
                }

                connection.insertEntry(id = "entry-b", position = 1)
                connection.query(
                    "SELECT id, itemId, position FROM local_playlist_entries ORDER BY position"
                ) { result ->
                    assertTrue(result.next())
                    assertTrue(result.next())
                    assertEquals("entry-b", result.getString("id"))
                    assertEquals(ITEM_ID, result.getString("itemId"))
                    assertEquals(1, result.getInt("position"))
                }
            }
        } finally {
            fixture.delete()
        }
    }

    @Test
    fun `exported v7 schema matches migration`() {
        val schema =
            Json.parseToJsonElement(File(locateSchemaDir(7), "7.json").readText())
                .jsonObject
                .getValue("database")
                .jsonObject
                .getValue("entities")
                .jsonArray
                .map { it.jsonObject }
        val queue = schema.first {
            it.getValue("tableName").jsonPrimitive.content == "music_queue_items"
        }
        assertTrue(
            queue
                .getValue("fields")
                .jsonArray
                .map { it.jsonObject }
                .any { it.getValue("columnName").jsonPrimitive.content == "artist" }
        )
        val identity =
            schema
                .first {
                    it.getValue("tableName").jsonPrimitive.content == "local_playlist_entries"
                }
                .getValue("indices")
                .jsonArray
                .map { it.jsonObject }
                .first { it.getValue("name").jsonPrimitive.content == IDENTITY_INDEX }
        assertEquals(false, identity.getValue("unique").jsonPrimitive.boolean)
    }

    private fun Connection.createV6Tables() {
        val schema =
            Json.parseToJsonElement(File(locateSchemaDir(6), "6.json").readText())
                .jsonObject
                .getValue("database")
                .jsonObject
        schema
            .getValue("entities")
            .jsonArray
            .map { it.jsonObject }
            .filter { entity ->
                entity.getValue("tableName").jsonPrimitive.content in
                    setOf("music_queue_items", "local_playlists", "local_playlist_entries")
            }
            .forEach { entity ->
                val table = entity.getValue("tableName").jsonPrimitive.content
                execute(
                    entity
                        .getValue("createSql")
                        .jsonPrimitive
                        .content
                        .replace("\${TABLE_NAME}", table)
                )
            }
        schema
            .getValue("entities")
            .jsonArray
            .map { it.jsonObject }
            .filter { it.getValue("tableName").jsonPrimitive.content == "local_playlist_entries" }
            .flatMap { entity -> entity.getValue("indices").jsonArray.map { it.jsonObject } }
            .forEach { index ->
                execute(
                    index
                        .getValue("createSql")
                        .jsonPrimitive
                        .content
                        .replace("\${TABLE_NAME}", "local_playlist_entries")
                )
            }
        execute("PRAGMA user_version = 6")
    }

    private fun Connection.insertPlaylist() {
        execute(
            "INSERT INTO local_playlists (id, name, createdAt, updatedAt) " +
                "VALUES ('$PLAYLIST_ID', 'Road', 1, 2)"
        )
    }

    private fun Connection.insertEntry(id: String, position: Int) {
        execute(
            "INSERT INTO local_playlist_entries " +
                "(id, playlistId, trackKind, serverId, userId, libraryId, itemId, " +
                "displayName, albumName, artist, imageUri, mediaSourceUri, runtimeTicks, position) " +
                "VALUES ('$id', '$PLAYLIST_ID', 'SERVER', 'server-a', '$USER_ID', -1, " +
                "'$ITEM_ID', 'Track', 'Album', 'Artist', NULL, NULL, 1, $position)"
        )
    }

    private fun Connection.indexUnique(name: String): Int =
        query("PRAGMA index_list(`local_playlist_entries`)") { result ->
            while (result.next()) {
                if (result.getString("name") == name) return@query result.getInt("unique")
            }
            error("Missing index $name")
        }

    private fun Connection.columns(table: String): Set<String> = buildSet {
        query("PRAGMA table_info(`$table`)") { result ->
            while (result.next()) add(result.getString("name"))
        }
    }

    private fun connect(file: File): Connection =
        DriverManager.getConnection("jdbc:sqlite:${file.absolutePath}")

    private fun <T> Connection.query(sql: String, read: (java.sql.ResultSet) -> T): T =
        createStatement().use { statement -> statement.executeQuery(sql).use(read) }

    private fun Connection.execute(sql: String) {
        createStatement().use { statement -> statement.execute(sql) }
    }

    private fun locateSchemaDir(version: Int): File =
        generateSequence(File(System.getProperty("user.dir")!!).absoluteFile) { it.parentFile }
            .map {
                it.resolve("data/schemas/com.zhangwenkang.cinefin.database.music.MusicDatabase")
            }
            .firstOrNull { it.resolve("$version.json").isFile }
            ?: error("找不到 MusicDatabase schema $version")

    private companion object {
        const val PLAYLIST_ID = "00000000-0000-0000-0000-000000000501"
        const val ITEM_ID = "00000000-0000-0000-0000-000000000502"
        const val USER_ID = "00000000-0000-0000-0000-000000000503"
        const val IDENTITY_INDEX = "index_local_playlist_entries_identity"
        const val POSITION_INDEX = "index_local_playlist_entries_position"
    }
}
