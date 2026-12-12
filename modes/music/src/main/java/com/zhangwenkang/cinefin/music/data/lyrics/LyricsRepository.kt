package com.zhangwenkang.cinefin.music.data.lyrics

import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.api.client.extensions.lyricsApi
import org.jellyfin.sdk.model.api.LyricLine as JellyfinLyricLine
import org.jellyfin.sdk.model.api.LyricLineCue

/**
 * 歌词仓库（MU-5）。
 *
 * 来源优先级（W25 起：**本机覆盖 > 外挂歌词 > 服务端 > 本地缓存**）：
 * 1. 本机覆盖——用户在 App 内编辑 / 导入的歌词（`<filesDir>/lyrics/override/<itemId>.lrc`，W25-MUSIC）；
 * 2. 外挂 `.elrc` / `.lrc`——本地音频文件同目录同名文件（离线播放 / 下载后），或 `<filesDir>/lyrics/<itemId>.elrc|.lrc`（手工投放）；
 *    候选顺序与大小写规则见 [LyricsRepositoryImpl.externalLrc]（MUSIC-24）；
 * 3. 服务端 `GET /Audio/{itemId}/Lyrics`（Jellyfin SDK `LyricsApi.getLyrics`；实测服务器会把文件内嵌歌词提取为 metadata
 *    `.lrc` 后由此接口返回）；
 * 4. 本地缓存（上一次成功拉取的原文行）——断网时仍然可用。
 *
 * 客户端内嵌标签解析未做：W25 只读探测确认 Jellyfin 10.11.8 已覆盖（见 `MUSIC_PLAN` §4.2 探测结论）。
 */
interface LyricsRepository {
    /**
     * 读取并解析歌词；没有任何来源时返回 null。
     *
     * @param localMediaPath 本地音频文件路径（离线播放时传入），用于找同目录外挂 LRC；在线播放传 null。
     */
    suspend fun getLyrics(itemId: UUID, localMediaPath: String? = null): LyricsDocument?

    /** 保存本机覆盖（编辑保存）。返回是否落盘成功。 */
    suspend fun saveLocalOverride(itemId: UUID, lines: List<LyricLine>): Boolean

    /** 原样保存 LRC 文本为本机覆盖（导入 `.lrc`）。返回是否落盘成功。 */
    suspend fun saveLocalOverrideText(itemId: UUID, text: String): Boolean

    /** 删除本机覆盖（清除覆盖）；返回是否删除成功。 */
    suspend fun clearLocalOverride(itemId: UUID): Boolean

    /** 当前曲目是否存在本机覆盖。 */
    suspend fun hasLocalOverride(itemId: UUID): Boolean
}

/**
 * 服务端歌词来源（`GET /Audio/{itemId}/Lyrics`）。
 *
 * 单独抽一层是为了让"断网回落缓存"可 JVM 单测（见 `LyricsRepositoryTest`）：网络实现走 Jellyfin SDK， 测试用抛异常的假实现。
 */
interface LyricsRemoteSource {
    /** 取服务端歌词行；没有歌词 / 请求失败由实现方决定返回 null 或抛异常，仓库层统一容错。 */
    suspend fun fetch(itemId: UUID): List<LyricLine>?
}

@Singleton
class JellyfinLyricsRemoteSource
@Inject
constructor(private val jellyfinApi: JellyfinApi, private val preferences: AppPreferences) :
    LyricsRemoteSource {

    /** 服务端 DTO → 行模型（含 `Cues` 逐字片段，W28-MUSIC）。 */
    override suspend fun fetch(itemId: UUID): List<LyricLine>? {
        if (preferences.getValue(preferences.offlineMode)) return null
        return jellyfinApi.api.lyricsApi.getLyrics(itemId).content.lyrics?.let(::mapServerLyrics)
    }
}

/** 服务端 `Start` / `Cue.Start` 是 ticks（1 ms = 10000 ticks，实测 28440000 → 2.844 s）。 */
internal const val LYRICS_TICKS_PER_MS = 10_000L

/**
 * 服务端歌词 DTO → 行模型（W28-MUSIC）。
 *
 * `Cues` 非空时按 `position`/`endPosition`（UTF-16 下标，与 Kotlin String 一致）截取行文本子串作为逐字片段； 越界 / 空片段跳过。本库实测
 * 100 首 `Cues` 全为空（见 `MUSIC_PLAN` §4.4），该映射为数据链就绪 + 单测覆盖。
 */
internal fun mapServerLyrics(lines: List<JellyfinLyricLine>): List<LyricLine> = lines.map { line ->
    val text = line.text.orEmpty()
    LyricLine(
        startMs = line.start?.let { ticks -> ticks / LYRICS_TICKS_PER_MS },
        text = text,
        words = line.cues.orEmpty().mapNotNull { cue -> cue.toWord(text) },
    )
}

private fun LyricLineCue.toWord(text: String): LyricWord? {
    if (position < 0 || endPosition > text.length || endPosition <= position) return null
    val wordText = text.substring(position, endPosition)
    if (wordText.isBlank()) return null
    return LyricWord(startMs = start / LYRICS_TICKS_PER_MS, text = wordText)
}

@Singleton
class LyricsRepositoryImpl
@Inject
constructor(
    private val remote: LyricsRemoteSource,
    private val cache: LyricsCache,
    private val overrideStore: LyricsOverrideStore,
) : LyricsRepository {

    /** 外挂 LRC 与缓存共用同一目录（`<filesDir>/lyrics`）。 */
    private val lyricsDir: File = cache.directory

    override suspend fun getLyrics(itemId: UUID, localMediaPath: String?): LyricsDocument? =
        withContext(Dispatchers.IO) {
            overrideStore.load(itemId)?.let { lines ->
                return@withContext LyricsDocumentBuilder.build(lines, LyricsSource.LOCAL_OVERRIDE)
                    .takeIf { !it.isEmpty }
            }

            externalLrc(itemId, localMediaPath)?.let { lines ->
                return@withContext LyricsDocumentBuilder.build(lines, LyricsSource.EXTERNAL_LRC)
                    .takeIf { !it.isEmpty }
            }

            val serverLines = runCatching { remote.fetch(itemId) }.getOrNull()
            if (!serverLines.isNullOrEmpty()) {
                cache.save(itemId, serverLines)
                return@withContext LyricsDocumentBuilder.build(serverLines, LyricsSource.SERVER)
                    .takeIf { !it.isEmpty }
            }

            cache.load(itemId)?.let { lines ->
                return@withContext LyricsDocumentBuilder.build(lines, LyricsSource.CACHE).takeIf {
                    !it.isEmpty
                }
            }
            null
        }

    override suspend fun saveLocalOverride(itemId: UUID, lines: List<LyricLine>): Boolean =
        withContext(Dispatchers.IO) { overrideStore.save(itemId, lines) }

    override suspend fun saveLocalOverrideText(itemId: UUID, text: String): Boolean =
        withContext(Dispatchers.IO) { overrideStore.saveText(itemId, text) }

    override suspend fun clearLocalOverride(itemId: UUID): Boolean =
        withContext(Dispatchers.IO) { overrideStore.clear(itemId) }

    override suspend fun hasLocalOverride(itemId: UUID): Boolean =
        withContext(Dispatchers.IO) { overrideStore.has(itemId) }

    /**
     * 外挂歌词候选（MUSIC-24）：本地媒体同目录 `<文件名>.elrc` → `<文件名>.lrc` → `<完整文件名含扩展>.elrc` →
     * `<完整文件名含扩展>.lrc`，再到应用歌词目录 `<itemId>.elrc` → `<itemId>.lrc`。
     *
     * `.elrc`（增强 LRC，行内词级标签）优先于同名 `.lrc`；扩展名大小写不敏感（按目录列举 + `equalsIgnoreCase` 匹配，`listFiles` 为 null
     * 时该目录整体跳过）。
     */
    private fun externalLrc(itemId: UUID, localMediaPath: String?): List<LyricLine>? {
        val media = localMediaPath?.let(::File)
        val candidates = buildList {
            if (media != null) {
                val name = media.name.substringBeforeLast('.', media.name)
                val parent = media.parentFile
                add(parent to "$name.elrc")
                add(parent to "$name.lrc")
                add(parent to "${media.name}.elrc")
                add(parent to "${media.name}.lrc")
            }
            add(lyricsDir to "$itemId.elrc")
            add(lyricsDir to "$itemId.lrc")
        }
        for ((directory, name) in candidates) {
            val file = findIgnoreCase(directory, name) ?: continue
            val text = readText(file) ?: continue
            val lines = LrcParser.parse(text)
            if (lines.isNotEmpty()) return lines
        }
        return null
    }

    /**
     * 在 [directory] 里找名字等于 [name]（忽略大小写）的普通文件。
     *
     * 多个大小写变体同时存在时取字典序最小者，保证候选顺序确定；目录不可列举（`listFiles` 返回 null）时返回 null。
     */
    private fun findIgnoreCase(directory: File?, name: String): File? {
        // 相对路径（无 parentFile）沿用"直接按给定名字探测"的老语义
        if (directory == null) return File(name).takeIf { it.isFile }
        val entries = directory.listFiles() ?: return null
        return entries
            .filter { it.isFile && it.name.equals(name, ignoreCase = true) }
            .minByOrNull { it.name }
    }

    /** 外挂 LRC 常见 GBK 编码：先按 UTF-8 读，出现替换字符再按 GBK 重读（与导入共用 [LyricTextCodec]）。 */
    private fun readText(file: File): String? {
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        return LyricTextCodec.decode(bytes)
    }
}
