package com.zhangwenkang.cinefin.repository

import androidx.paging.PagingData
import com.zhangwenkang.cinefin.api.MusicStreamRequest
import com.zhangwenkang.cinefin.database.DownloadedEpisodeHierarchy
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.FindroidPerson
import com.zhangwenkang.cinefin.models.FindroidSeason
import com.zhangwenkang.cinefin.models.FindroidSegment
import com.zhangwenkang.cinefin.models.FindroidShow
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidTag
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.PublicSystemInfo
import org.jellyfin.sdk.model.api.UserConfiguration

interface JellyfinRepository {
    suspend fun getPublicSystemInfo(): PublicSystemInfo

    suspend fun getEpisode(itemId: UUID): FindroidEpisode

    suspend fun getMovie(itemId: UUID): FindroidMovie

    suspend fun getShow(itemId: UUID): FindroidShow

    suspend fun getSeason(itemId: UUID): FindroidSeason

    suspend fun getLibraries(): List<FindroidCollection>

    suspend fun getItem(itemId: UUID): FindroidItem?

    suspend fun getItems(
        parentId: UUID? = null,
        includeTypes: List<BaseItemKind>? = null,
        recursive: Boolean = false,
        sortBy: SortBy = SortBy.defaultValue,
        sortOrder: SortOrder = SortOrder.ASCENDING,
        startIndex: Int? = null,
        limit: Int? = null,
        /** W54-B 筛选（funnel）：已看 / 未看 / 收藏，映射到 Jellyfin `filters`。 */
        filters: List<ItemFilter>? = null,
        /** W54-B 库内「类型」过滤（按名称）。 */
        genres: List<String>? = null,
        /** W54-B 库内「制片发行商」过滤（按名称）。 */
        studios: List<String>? = null,
    ): List<FindroidItem>

    suspend fun getItemsPaging(
        parentId: UUID? = null,
        includeTypes: List<BaseItemKind>? = null,
        recursive: Boolean = false,
        sortBy: SortBy = SortBy.defaultValue,
        sortOrder: SortOrder = SortOrder.ASCENDING,
        filters: List<ItemFilter>? = null,
        genres: List<String>? = null,
        studios: List<String>? = null,
        refreshFromServer: Boolean = false,
    ): Flow<PagingData<FindroidItem>>

    /**
     * 库内容页条目计数（W54-B）：只取 `TotalRecordCount`（`limit = 1` + 由服务器返回总数）， 供工具行「1-94 /
     * 94」使用；与网格共用同一组过滤条件，保证计数与列表同源。
     */
    suspend fun getItemCount(
        parentId: UUID? = null,
        includeTypes: List<BaseItemKind>? = null,
        recursive: Boolean = false,
        filters: List<ItemFilter>? = null,
        genres: List<String>? = null,
        studios: List<String>? = null,
    ): Int

    /**
     * 库内「建议」（W54-B）：`SortBy=Random` 的库内随机抽样。
     *
     * 说明：SDK 1.8.12 的 `/Items/Suggestions` 没有 `parentId` 参数（官方 OpenAPI stable 同样没有），
     * 无法做「库内建议」，因此用库内随机抽样落地同一 IA 位置。
     */
    suspend fun getLibrarySuggestions(
        parentId: UUID,
        includeTypes: List<BaseItemKind>?,
        limit: Int = 24,
    ): List<FindroidItem>

    /** 「即将播出」（W54-B，仅剧集库）：`/Shows/Upcoming?parentId=`，Jellyfin 官方同名 tab 的同一接口。 */
    suspend fun getUpcomingEpisodes(parentId: UUID, limit: Int = 24): List<FindroidItem>

    /** 库内「类型」（Genre）列表（W54-B）：`/Genres?parentId=`。 */
    suspend fun getGenres(
        parentId: UUID,
        includeItemTypes: List<BaseItemKind>? = null,
    ): List<FindroidTag>

    /** 库内「制片发行商」（Studio）列表（W54-B）：`/Studios?parentId=`。 */
    suspend fun getStudios(
        parentId: UUID,
        includeItemTypes: List<BaseItemKind>? = null,
    ): List<FindroidTag>

    suspend fun getPerson(personId: UUID): FindroidPerson

    suspend fun getPersonItems(
        personIds: List<UUID>,
        includeTypes: List<BaseItemKind>? = null,
        recursive: Boolean = true,
    ): List<FindroidItem>

    /**
     * 跨库收藏查询（W60b「我的收藏」页）：`filters=IsFavorite` + 电影 / 剧集 / 单集。
     *
     * [sortBy] / [sortOrder] 由页面排序选项决定（加入日期 = `DateCreated` 倒序 / 名称 = `SortName` 升序）。
     */
    suspend fun getFavoriteItems(
        sortBy: SortBy = SortBy.DATE_ADDED,
        sortOrder: SortOrder = SortOrder.DESCENDING,
    ): List<FindroidItem>

    suspend fun getSeasons(seriesId: UUID, offline: Boolean = false): List<FindroidSeason>

    suspend fun getNextUp(seriesId: UUID? = null): List<FindroidEpisode>

    suspend fun getEpisodes(
        seriesId: UUID,
        seasonId: UUID,
        fields: List<ItemFields>? = null,
        startItemId: UUID? = null,
        limit: Int? = null,
        offline: Boolean = false,
    ): List<FindroidEpisode>

    /**
     * 拉取条目的播放信息（PlaybackInfo）。
     *
     * @param startPositionTicks 起播位置（Jellyfin ticks，100 ns）。> 0 时透传给 PlaybackInfo 的
     *   `startTimeTicks`，服务器转码会从该位置 开始生成分片（W73：#7 转码流 seek 失效的根因修复）。
     */
    suspend fun getMediaSources(
        itemId: UUID,
        includePath: Boolean = false,
        startPositionTicks: Long = 0L,
    ): List<FindroidSource>

    /**
     * W9-T5（F4）：本机**已下载**条目的本地播放源（离线直开文件，绝不打服务器）。
     *
     * 语义：按 itemId 直查下载记录，**不依赖当前会话身份**——下载行自带 serverId / userId / 文件路径，播放只需要本机文件； 只有「LOCAL 源 + 非
     * `.download` 残片 + 文件存在」才返回非空。默认实现返回 null（不提供本地下载的仓库）。
     */
    suspend fun getDownloadedLocalSource(itemId: UUID): FindroidSource? = null

    /** 只认领属于该账号和媒体源的完整下载文件。已保存本地地址时同时核对路径。 */
    suspend fun getMusicQueueDownload(
        itemId: UUID,
        sourceId: String,
        origin: JellyfinOrigin,
        expectedPath: String? = null,
    ): FindroidSource? = null

    /** 普通音乐点播：只从明确属于本次账号的完整下载中选源。 */
    suspend fun getMusicQueueDownload(
        itemId: UUID,
        origin: JellyfinOrigin,
        expectedPath: String? = null,
    ): FindroidSource? = null

    /** 用于恢复队列来源核验的服务器地址。离线时读取已保存地址。 */
    suspend fun getMusicQueueBaseUrl(serverId: String): String? = getBaseUrl()

    /** 仅离线仓库可解析离线清单选中的具体下载，线上媒体库不得走此路径。 */
    suspend fun getOfflineMusicDownload(itemId: UUID, sourceId: String): FindroidSource? = null

    /** 只协商远端音乐源，跳过通用下载查询。 */
    suspend fun getRemoteMusicQueueSources(itemId: UUID): List<FindroidSource> = emptyList()

    suspend fun getStreamUrl(itemId: UUID, mediaSourceId: String): String

    /**
     * MUSIC-03：`/Audio/{itemId}/universal` 协商地址（Jellyfin 侧音乐流的唯一入口）。
     *
     * 直连 / 转码的决策由调用方（`MusicTrackResolver`）先算好，这里只按 [request] 拼地址； 服务器地址非法时返回 null。
     */
    fun getMusicStreamUrl(itemId: UUID, request: MusicStreamRequest): String?

    suspend fun getSegments(itemId: UUID): List<FindroidSegment>

    suspend fun getTrickplayData(itemId: UUID, width: Int, index: Int): ByteArray?

    suspend fun postCapabilities()

    /** 音乐回调携带事件发生时的身份与模式。未指定时沿用原有视频会话。 */
    suspend fun postPlaybackStart(itemId: UUID, scope: CatalogScope? = null)

    suspend fun postPlaybackStop(
        itemId: UUID,
        positionTicks: Long,
        playedPercentage: Int,
        scope: CatalogScope? = null,
    )

    suspend fun postPlaybackProgress(
        itemId: UUID,
        positionTicks: Long,
        isPaused: Boolean,
        scope: CatalogScope? = null,
    )

    /** W8-T1：收藏 / 已看统一走 [UserDataWriteOutcome]（权限拒绝不落本地，网络失败排队补同步）。 */
    suspend fun markAsFavorite(itemId: UUID): UserDataWriteOutcome

    suspend fun unmarkAsFavorite(itemId: UUID): UserDataWriteOutcome

    suspend fun markAsPlayed(itemId: UUID): UserDataWriteOutcome

    suspend fun markAsUnplayed(itemId: UUID): UserDataWriteOutcome

    /**
     * W8-T5：删除服务器上的单个条目（电影 / 单集）。
     *
     * 删除不可排队补偿：服务器拒绝或网络失败时**本地不做任何改动**，只把 [UserDataWriteOutcome.Failed] 返回给调用方；成功后才清理本地缓存 （条目行 /
     * 用户数据 / 来源与媒体流 / 下载意图）。
     */
    suspend fun deleteItem(itemId: UUID): UserDataWriteOutcome

    /**
     * W8-T6：读取条目元数据（名称 / 简介 / 排序名称）的当前值，供编辑对话框预填。
     *
     * 任何异常都返回 null（fail-closed）：拿不到服务器当前值就不让用户改，避免用稀疏 DTO 覆盖其他字段。
     */
    suspend fun fetchItemMetadataSnapshot(itemId: UUID): ItemMetadataSnapshot?

    /**
     * W8-T6：编辑条目元数据（`POST /Items/{id}`）。
     *
     * 与删除一样**不排队补偿**：先 GET 完整 [org.jellyfin.sdk.model.api.BaseItemDto]，只覆盖名称 / 简介 / 排序名称
     * 再提交；服务器拒绝或网络失败时本地不改动，只把 [UserDataWriteOutcome.Failed] 返回给调用方。
     */
    suspend fun updateItemMetadata(
        itemId: UUID,
        name: String,
        overview: String?,
        sortName: String?,
    ): UserDataWriteOutcome

    /**
     * W69：强制失效元数据缓存（下拉刷新 / 用户主动要求最新数据）。
     *
     * 在线实现清空会话缓存，之后的读取直接打服务器；离线实现是空操作（离线数据本就来自本地库）。
     */
    fun invalidateMetadataCache()

    fun getBaseUrl(): String

    /** W50：当前会话访问令牌（自研下载引擎请求头用；离线 / 未登录为 null）。 */
    fun getAccessToken(): String?

    suspend fun updateDeviceName(name: String)

    suspend fun getUserConfiguration(): UserConfiguration?

    /**
     * 当前登录账号是否为服务器管理员。
     *
     * 界面用它来决定是否显示「服务器控制台」这类只有管理员能用的入口； 服务器端仍会二次校验权限，这里只是不把无权限的入口摆在用户面前。
     */
    suspend fun isCurrentUserAdministrator(): Boolean

    suspend fun getDownloads(): List<FindroidItem>

    /** W34 下载层级：单个条目的主图 URL（`/Items/{id}/Images/Primary?tag=…`）；无图返回 null。 */
    suspend fun getPrimaryImageUrl(itemId: UUID): String?

    /** W34 下载层级：本地已下载剧集的节目 / 季归属（离线读库，不联网）。 */
    suspend fun getDownloadedEpisodeHierarchy(): List<DownloadedEpisodeHierarchy>

    /** W59 下载页钻取：**进行中 / 已完成**剧集的节目 / 季归属（有来源即纳入，离线读库）。 */
    suspend fun getEpisodeHierarchyWithSources(): List<DownloadedEpisodeHierarchy>

    /**
     * W34 下载层级：主库音频快照（id → 专辑 / 艺人）。
     *
     * 音乐曲目在本地库里只按 movies 表存标题，专辑信息只能回主库取；失败返回空表（层级退化为单条）。
     */
    suspend fun getMusicTrackMetadata(): Map<UUID, MusicTrackMetadata>

    fun getUserId(): UUID
}
