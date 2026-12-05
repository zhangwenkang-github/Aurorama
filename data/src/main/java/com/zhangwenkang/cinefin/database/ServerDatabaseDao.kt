package com.zhangwenkang.cinefin.database

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import com.zhangwenkang.cinefin.models.BookDownloadTaskDto
import com.zhangwenkang.cinefin.models.DownloadDeleteBatchDto
import com.zhangwenkang.cinefin.models.DownloadDeleteReceiptDto
import com.zhangwenkang.cinefin.models.DownloadIntentDto
import com.zhangwenkang.cinefin.models.FindroidEpisodeDto
import com.zhangwenkang.cinefin.models.FindroidMediaStreamDto
import com.zhangwenkang.cinefin.models.FindroidMovieDto
import com.zhangwenkang.cinefin.models.FindroidSeasonDto
import com.zhangwenkang.cinefin.models.FindroidSegmentDto
import com.zhangwenkang.cinefin.models.FindroidShowDto
import com.zhangwenkang.cinefin.models.FindroidSourceDto
import com.zhangwenkang.cinefin.models.FindroidTrickplayInfoDto
import com.zhangwenkang.cinefin.models.FindroidUserDataDto
import com.zhangwenkang.cinefin.models.LocalLibraryDto
import com.zhangwenkang.cinefin.models.LocalLibraryFolderDto
import com.zhangwenkang.cinefin.models.LocalMediaCountRow
import com.zhangwenkang.cinefin.models.LocalMediaItemDto
import com.zhangwenkang.cinefin.models.Server
import com.zhangwenkang.cinefin.models.ServerAddress
import com.zhangwenkang.cinefin.models.ServerWithAddressAndUser
import com.zhangwenkang.cinefin.models.ServerWithAddresses
import com.zhangwenkang.cinefin.models.ServerWithAddressesAndUsers
import com.zhangwenkang.cinefin.models.User
import java.util.UUID

const val COMPLETED_LOCAL_SOURCE_SQL =
    "(sources.path NOT LIKE '%.download' AND " +
        "(sources.taskStatus = 'COMPLETED' OR sources.taskStatus IS NULL))"

@Dao
interface ServerDatabaseDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertServer(server: Server)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertServerAddress(address: ServerAddress)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertUser(user: User)

    @Update suspend fun updateServer(server: Server)

    @Query("SELECT * FROM servers WHERE id = :id") suspend fun getServer(id: String): Server?

    @Query("SELECT * FROM users WHERE id = :id") suspend fun getUser(id: UUID): User?

    @Transaction
    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getServerWithAddresses(id: String): ServerWithAddresses

    @Query("SELECT * FROM serverAddresses WHERE id = :id")
    suspend fun getAddress(id: UUID): ServerAddress

    @Query("SELECT * FROM users WHERE serverId = :serverId")
    suspend fun getUsers(serverId: String): List<User>

    @Transaction
    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getServerWithAddressesAndUsers(id: String): ServerWithAddressesAndUsers?

    @Transaction
    @Query("SELECT * FROM servers WHERE id = :id")
    suspend fun getServerWithAddressAndUser(id: String): ServerWithAddressAndUser?

    @Transaction
    @Query("SELECT * FROM servers")
    suspend fun getServersWithAddresses(): List<ServerWithAddresses>

    @Query("SELECT * FROM servers") suspend fun getServers(): List<Server>

    @Query("SELECT COUNT(*) FROM servers") suspend fun getServersCount(): Int

    @Query("DELETE FROM servers WHERE id = :id") suspend fun deleteServer(id: String)

    @Query("DELETE FROM users WHERE id = :id") suspend fun deleteUser(id: UUID)

    @Query("DELETE FROM serverAddresses WHERE id = :id") suspend fun deleteServerAddress(id: UUID)

    @Query("UPDATE servers SET currentUserId = :userId WHERE id = :serverId")
    suspend fun updateServerCurrentUser(serverId: String, userId: UUID)

    @Query(
        "SELECT * FROM users WHERE id = (SELECT currentUserId FROM servers WHERE id = :serverId)"
    )
    suspend fun getServerCurrentUser(serverId: String): User?

    @Query(
        "SELECT * FROM serverAddresses WHERE id = (SELECT currentServerAddressId FROM servers WHERE id = :serverId)"
    )
    suspend fun getServerCurrentAddress(serverId: String): ServerAddress?

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertMovie(movie: FindroidMovieDto)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSource(source: FindroidSourceDto)

    @Query("SELECT itemId FROM sources WHERE itemId IN (:itemIds)")
    suspend fun getSourceItemIds(itemIds: Set<UUID>): List<UUID>

    @Query("SELECT * FROM downloadIntents")
    suspend fun getDownloadIntents(): List<DownloadIntentDto>

    @Query("SELECT * FROM downloadIntents WHERE itemId = :itemId")
    suspend fun getDownloadIntent(itemId: UUID): DownloadIntentDto?

    @Query(
        "SELECT * FROM downloadIntents WHERE status IN ('RECEIVED', 'RESOLVING') " +
            "ORDER BY createdAt ASC"
    )
    suspend fun getReceivedDownloadIntents(): List<DownloadIntentDto>

    @Query("SELECT itemId FROM downloadIntents WHERE itemId IN (:itemIds)")
    suspend fun getDownloadIntentItemIds(itemIds: Set<UUID>): List<UUID>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDownloadIntent(intent: DownloadIntentDto): Long

    @Query(SUPERSEDE_DOWNLOAD_INTENT_FOR_COMPLETE_REQUEST_SQL)
    suspend fun supersedeDownloadIntentForCompleteRequest(
        itemId: UUID,
        name: String,
        albumName: String?,
        artist: String?,
        trackIndex: Int,
        originServerId: String?,
        originUserId: String?,
        updatedAt: Long,
        legacyFailureDetail: String,
    ): Int

    @Transaction
    suspend fun saveDownloadIntents(
        intents: List<DownloadIntentDto>,
        supersedableItemIds: Set<UUID>,
        legacyFailureDetail: String,
    ) {
        intents.forEach { intent ->
            val superseded =
                if (intent.itemId in supersedableItemIds) {
                    supersedeDownloadIntentForCompleteRequest(
                        itemId = intent.itemId,
                        name = intent.name,
                        albumName = intent.albumName,
                        artist = intent.artist,
                        trackIndex = intent.trackIndex,
                        originServerId = intent.originServerId,
                        originUserId = intent.originUserId,
                        updatedAt = intent.updatedAt,
                        legacyFailureDetail = legacyFailureDetail,
                    )
                } else {
                    0
                }
            if (superseded <= 0) {
                insertDownloadIntent(intent)
            }
        }
    }

    @Query("DELETE FROM downloadIntents WHERE itemId = :itemId")
    suspend fun deleteDownloadIntent(itemId: UUID)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookDownloadTask(task: BookDownloadTaskDto)

    @Update suspend fun updateBookDownloadTask(task: BookDownloadTaskDto)

    @Query("SELECT * FROM bookDownloadTasks WHERE canonicalKey = :canonicalKey")
    suspend fun getBookDownloadTask(canonicalKey: String): BookDownloadTaskDto?

    @Query("SELECT * FROM bookDownloadTasks ORDER BY updatedAt ASC, canonicalKey ASC")
    suspend fun getBookDownloadTasks(): List<BookDownloadTaskDto>

    @Query("DELETE FROM bookDownloadTasks WHERE canonicalKey = :canonicalKey")
    suspend fun deleteBookDownloadTask(canonicalKey: String)

    @Query(
        "DELETE FROM downloadIntents WHERE itemId = :itemId AND taskGeneration = :taskGeneration"
    )
    suspend fun deleteDownloadIntentIfCurrent(itemId: UUID, taskGeneration: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownloadDeleteBatch(batch: DownloadDeleteBatchDto)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownloadDeleteReceipt(receipt: DownloadDeleteReceiptDto)

    @Query("UPDATE downloadDeleteBatches SET completedAt = :completedAt WHERE id = :batchId")
    suspend fun finishDownloadDeleteBatch(batchId: String, completedAt: Long)

    @Query(
        "SELECT * FROM downloadDeleteBatches WHERE completedAt IS NULL ORDER BY createdAt ASC, id ASC"
    )
    suspend fun getIncompleteDownloadDeleteBatches(): List<DownloadDeleteBatchDto>

    @Query("SELECT * FROM downloadDeleteReceipts WHERE batchId = :batchId ORDER BY ordinal ASC")
    suspend fun getDownloadDeleteReceipts(batchId: String): List<DownloadDeleteReceiptDto>

    @Transaction
    suspend fun beginDownloadDeleteBatch(
        batch: DownloadDeleteBatchDto,
        pendingReceipts: List<DownloadDeleteReceiptDto>,
    ) {
        insertDownloadDeleteBatch(batch)
        for (receipt in pendingReceipts) {
            insertDownloadDeleteReceipt(receipt)
        }
    }

    @Query(
        """
        UPDATE downloadIntents
        SET status = :status, failureReason = :failureReason, failureDetail = :failureDetail,
            updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
        """
    )
    suspend fun setDownloadIntentStatusIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        status: String,
        failureReason: String?,
        failureDetail: String?,
        updatedAt: Long,
    ): Int

    /** 单项解析开始；generation + 状态双 CAS 阻止迟到 attempt 覆盖新代。 */
    @Query(
        """
        UPDATE downloadIntents
        SET status = 'RESOLVING', failureReason = NULL, failureDetail = NULL,
            updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
          AND status IN ('RECEIVED', 'RESOLVING')
        """
    )
    suspend fun beginDownloadIntentResolutionIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        updatedAt: Long,
    ): Int

    /** 插入 source 前的最后一道 generation fence；不匹配时调用方不得写 sidecar 或 source。 */
    @Query(
        """
        UPDATE downloadIntents
        SET updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
          AND status = 'RESOLVING'
        """
    )
    suspend fun confirmDownloadIntentResolutionIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        updatedAt: Long,
    ): Int

    /** source 已真实插入后发布成功终态；同样只允许当前 resolving generation。 */
    @Query(
        """
        UPDATE downloadIntents
        SET status = 'SOURCE_CREATED', failureReason = NULL, failureDetail = NULL,
            updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
          AND status = 'RESOLVING'
        """
    )
    suspend fun markDownloadIntentSourceCreatedIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        updatedAt: Long,
    ): Int

    /** timeout / resolver 失败只收口当前 generation，绝不误写新代成功。 */
    @Query(
        """
        UPDATE downloadIntents
        SET status = 'FAILED', failureReason = :failureReason, failureDetail = :failureDetail,
            updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
          AND status IN ('RECEIVED', 'RESOLVING')
        """
    )
    suspend fun failDownloadIntentResolutionIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        failureReason: String,
        failureDetail: String,
        updatedAt: Long,
    ): Int

    /** 崩溃点 1：sidecar 已冻结但 source 未落库时，把同代解析安全退回待处理。 */
    @Query(
        """
        UPDATE downloadIntents
        SET status = 'RECEIVED', failureReason = NULL, failureDetail = NULL,
            updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :taskGeneration
          AND status = 'RESOLVING'
        """
    )
    suspend fun requeueDownloadIntentResolutionIfCurrent(
        itemId: UUID,
        taskGeneration: Long,
        updatedAt: Long,
    ): Int

    @Transaction
    suspend fun beginDownloadIntentCancellation(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
    ): DownloadIntentDto? {
        if (cancelDownloadIntent(itemId, expectedGeneration, updatedAt) <= 0) return null
        return getDownloadIntent(itemId)
    }

    @Transaction
    suspend fun beginDownloadIntentDeletion(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
        failureDetail: String?,
    ): DownloadIntentDto? {
        if (
            markDownloadIntentDeletionIfCurrent(
                itemId,
                expectedGeneration,
                updatedAt,
                failureDetail,
            ) <= 0
        ) {
            return null
        }
        return getDownloadIntent(itemId)
    }

    @Query(MARK_DOWNLOAD_INTENT_DELETION_SQL)
    suspend fun markDownloadIntentDeletionIfCurrent(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
        failureDetail: String?,
    ): Int

    @Query(
        """
        UPDATE downloadIntents
        SET status = 'FAILED', failureReason = 'CANCELLED', failureDetail = NULL,
            taskGeneration = taskGeneration + 1, updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :expectedGeneration
          AND status IN ('RECEIVED', 'RESOLVING', 'SOURCE_CREATED')
        """
    )
    suspend fun cancelDownloadIntent(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
    ): Int

    @Query(
        """
        UPDATE downloadIntents
        SET status = 'RECEIVED', failureReason = NULL, failureDetail = NULL,
            taskGeneration = taskGeneration + 1, updatedAt = :updatedAt
        WHERE itemId = :itemId AND taskGeneration = :expectedGeneration
          AND status = 'FAILED'
        """
    )
    suspend fun retryDownloadIntent(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
    ): Int

    @Query("SELECT * FROM movies WHERE id = :id") suspend fun getMovie(id: UUID): FindroidMovieDto

    @Query("SELECT * FROM sources WHERE itemId = :itemId")
    suspend fun getSources(itemId: UUID): List<FindroidSourceDto>

    @Query("SELECT * FROM sources WHERE downloadId = :downloadId")
    suspend fun getSourceByDownloadId(downloadId: Long): FindroidSourceDto?

    /** W32：全部下载来源（下载管理页对账 / 已完成后删除）。 */
    @Query("SELECT * FROM sources") suspend fun getAllSources(): List<FindroidSourceDto>

    /** W32：未完成的下载来源（快照状态非 COMPLETED，或路径仍是 .download）。 */
    @Query(
        "SELECT * FROM sources WHERE taskStatus IS NULL OR taskStatus != 'COMPLETED' OR path LIKE '%.download'"
    )
    suspend fun getPendingSources(): List<FindroidSourceDto>

    @Query("UPDATE sources SET path = :path WHERE id = :id")
    suspend fun setSourcePath(id: String, path: String)

    /** final rename 后只发布可恢复路径，完成通知与 COMPLETED 状态仍由 finalizer 收口。 */
    @Query(
        """
        UPDATE sources
        SET path = :path, failureReason = NULL,
            downloadedBytes = :downloadedBytes, totalBytes = :totalBytes,
            resumeValidator = :validator, updatedAt = :updatedAt
        WHERE id = :id AND taskGeneration = :generation AND taskStatus = 'RUNNING'
        """
    )
    suspend fun publishSourcePathIfCurrent(
        id: String,
        generation: Long,
        path: String,
        downloadedBytes: Long,
        totalBytes: Long,
        validator: String?,
        updatedAt: Long,
    ): Int

    /** 原子 claim；旧 claim 或已进入删除栅栏的行不会被重新标 RUNNING。 */
    @Query(
        """
        UPDATE sources
        SET taskStatus = 'RUNNING', failureReason = NULL, updatedAt = :now
        WHERE id = :id
          AND taskGeneration = :generation
          AND taskStatus IN ('PENDING', 'RUNNING')
          AND taskStatus != 'DELETING'
        """
    )
    suspend fun claimSourceRunning(id: String, generation: Long, now: Long): Int

    /** 删除栅栏先落库并推进代次；返回带新代次的行供清理继续使用。 */
    @Transaction
    suspend fun beginSourceDeletion(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): FindroidSourceDto? {
        if (databaseMarkSourceDeleting(id, expectedGeneration, now) <= 0) return null
        return getSource(id)
    }

    @Query(MARK_SOURCE_DELETION_SQL)
    suspend fun databaseMarkSourceDeleting(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): Int

    @Transaction
    suspend fun beginSourceCancellation(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): FindroidSourceDto? {
        if (markSourceCancelled(id, expectedGeneration, now) <= 0) return null
        return getSource(id)
    }

    @Query(MARK_SOURCE_CANCELLATION_SQL)
    suspend fun markSourceCancelled(id: String, expectedGeneration: Long, now: Long): Int

    @Transaction
    suspend fun beginSourcePause(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): FindroidSourceDto? {
        if (markSourcePaused(id, expectedGeneration, now) <= 0) return null
        return getSource(id)
    }

    @Query(MARK_SOURCE_PAUSE_SQL)
    suspend fun markSourcePaused(id: String, expectedGeneration: Long, now: Long): Int

    @Transaction
    suspend fun beginSourceRetry(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): FindroidSourceDto? {
        if (markSourceRetry(id, expectedGeneration, now) <= 0) return null
        return getSource(id)
    }

    @Query(MARK_SOURCE_RETRY_SQL)
    suspend fun markSourceRetry(id: String, expectedGeneration: Long, now: Long): Int

    @Transaction
    suspend fun beginSourceResume(
        id: String,
        expectedGeneration: Long,
        now: Long,
    ): FindroidSourceDto? {
        if (markSourceResume(id, expectedGeneration, now) <= 0) return null
        return getSource(id)
    }

    @Query(MARK_SOURCE_RESUME_SQL)
    suspend fun markSourceResume(id: String, expectedGeneration: Long, now: Long): Int

    @Query("UPDATE sources SET downloadId = :downloadId WHERE id = :id")
    suspend fun setSourceDownloadId(id: String, downloadId: Long?)

    @Query(
        "UPDATE sources SET taskStatus = :status, failureReason = :failureReason, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun setSourceTaskStatus(
        id: String,
        status: String?,
        failureReason: String?,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sources
        SET taskStatus = :status, failureReason = :failureReason, updatedAt = :updatedAt
        WHERE id = :id AND taskGeneration = :generation AND taskStatus != 'DELETING'
        """
    )
    suspend fun setSourceTaskStatusIfCurrent(
        id: String,
        generation: Long,
        status: String?,
        failureReason: String?,
        updatedAt: Long,
    ): Int

    /** W50：按来源 id 查单条下载记录（自研引擎队列用）。 */
    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun getSource(id: String): FindroidSourceDto?

    /** W50：刷新残片进度（已下载 / 总大小 + 更新时间）。 */
    @Query(
        "UPDATE sources SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun setSourceProgress(
        id: String,
        downloadedBytes: Long,
        totalBytes: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sources
        SET downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, updatedAt = :updatedAt
        WHERE id = :id AND taskGeneration = :generation AND taskStatus != 'DELETING'
        """
    )
    suspend fun setSourceProgressIfCurrent(
        id: String,
        generation: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        updatedAt: Long,
    ): Int

    /** W50：记录断点续传校验器（ETag / Last-Modified）。 */
    @Query("UPDATE sources SET resumeValidator = :validator WHERE id = :id")
    suspend fun setSourceResumeValidator(id: String, validator: String?)

    /** W50：记录失败次数与下一次可重试时间（指数退避）。 */
    @Query(
        "UPDATE sources SET retryCount = :retryCount, nextRetryAt = :nextRetryAt, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun setSourceRetry(
        id: String,
        retryCount: Int,
        nextRetryAt: Long,
        updatedAt: Long,
    )

    @Query(
        """
        UPDATE sources
        SET retryCount = :retryCount, nextRetryAt = :nextRetryAt, updatedAt = :updatedAt
        WHERE id = :id AND taskGeneration = :generation AND taskStatus != 'DELETING'
        """
    )
    suspend fun setSourceRetryIfCurrent(
        id: String,
        generation: Long,
        retryCount: Int,
        nextRetryAt: Long,
        updatedAt: Long,
    ): Int

    /** 完成提交与文件 rename 配对；返回 0 表示删除 / 取消已先赢得栅栏。 */
    @Query(
        """
        UPDATE sources
        SET path = :path, taskStatus = 'COMPLETED', failureReason = NULL,
            downloadedBytes = :downloadedBytes, totalBytes = :totalBytes,
            resumeValidator = :validator, retryCount = 0, nextRetryAt = 0,
            updatedAt = :updatedAt
        WHERE id = :id AND taskGeneration = :generation AND taskStatus = 'RUNNING'
          AND path = :path
        """
    )
    suspend fun completeSourceIfCurrent(
        id: String,
        generation: Long,
        path: String,
        downloadedBytes: Long,
        totalBytes: Long,
        validator: String?,
        updatedAt: Long,
    ): Int

    @Query("DELETE FROM sources WHERE id = :id") suspend fun deleteSource(id: String)

    /** W36：切换单个下载来源的「允许离线模式观看」开关。 */
    @Query("UPDATE sources SET allowOffline = :allowOffline WHERE id = :id")
    suspend fun setSourceAllowOffline(id: String, allowOffline: Boolean)

    @Query("DELETE FROM movies WHERE id = :id") suspend fun deleteMovie(id: UUID)

    @Query(
        "UPDATE userdata SET playbackPositionTicks = :playbackPositionTicks WHERE itemId = :itemId AND userid = :userId"
    )
    suspend fun setPlaybackPositionTicks(itemId: UUID, userId: UUID, playbackPositionTicks: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaStream(mediaStream: FindroidMediaStreamDto)

    @Query("SELECT * FROM mediastreams WHERE sourceId = :sourceId")
    suspend fun getMediaStreamsBySourceId(sourceId: String): List<FindroidMediaStreamDto>

    @Query("SELECT * FROM mediastreams WHERE downloadId = :downloadId")
    suspend fun getMediaStreamByDownloadId(downloadId: Long): FindroidMediaStreamDto?

    @Query("UPDATE mediastreams SET downloadId = :downloadId WHERE id = :id")
    suspend fun setMediaStreamDownloadId(id: UUID, downloadId: Long)

    @Query("UPDATE mediastreams SET path = :path WHERE id = :id")
    suspend fun setMediaStreamPath(id: UUID, path: String)

    @Query("DELETE FROM mediastreams WHERE id = :id") suspend fun deleteMediaStream(id: UUID)

    @Query("DELETE FROM mediastreams WHERE sourceId = :sourceId")
    suspend fun deleteMediaStreamsBySourceId(sourceId: String)

    @Query("UPDATE userdata SET played = :played WHERE userId = :userId AND itemId = :itemId")
    suspend fun setPlayed(userId: UUID, itemId: UUID, played: Boolean)

    @Query("UPDATE userdata SET favorite = :favorite WHERE userId = :userId AND itemId = :itemId")
    suspend fun setFavorite(userId: UUID, itemId: UUID, favorite: Boolean)

    @Query("SELECT * FROM movies ORDER BY name ASC") suspend fun getMovies(): List<FindroidMovieDto>

    @Query("SELECT * FROM movies WHERE serverId = :serverId ORDER BY name ASC")
    suspend fun getMoviesByServerId(serverId: String): List<FindroidMovieDto>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertShow(show: FindroidShowDto)

    @Query("SELECT * FROM shows WHERE id = :id") suspend fun getShow(id: UUID): FindroidShowDto

    @Query("SELECT * FROM shows ORDER BY name ASC") suspend fun getShows(): List<FindroidShowDto>

    @Query("SELECT * FROM shows WHERE serverId = :serverId ORDER BY name ASC")
    suspend fun getShowsByServerId(serverId: String): List<FindroidShowDto>

    @Query("DELETE FROM shows WHERE id = :id") suspend fun deleteShow(id: UUID)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSeason(show: FindroidSeasonDto)

    @Query("SELECT * FROM seasons WHERE id = :id")
    suspend fun getSeason(id: UUID): FindroidSeasonDto

    @Query("SELECT * FROM seasons WHERE seriesId = :seriesId ORDER BY indexNumber ASC")
    suspend fun getSeasonsByShowId(seriesId: UUID): List<FindroidSeasonDto>

    /**
     * W9-T4：某服务器的全部季（补同步扫描集用）。
     *
     * `seasons` 表没有 serverId 列，归属经所属剧的 `serverId` 判定（同一服务器的剧其季同属该服务器）。
     */
    @Query(
        """
        SELECT seasons.* FROM seasons
        INNER JOIN shows ON shows.id = seasons.seriesId
        WHERE shows.serverId = :serverId
        ORDER BY seasons.seriesName ASC, seasons.indexNumber ASC
        """
    )
    suspend fun getSeasonsByServerId(serverId: String): List<FindroidSeasonDto>

    @Query("DELETE FROM seasons WHERE id = :id") suspend fun deleteSeason(id: UUID)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEpisode(episode: FindroidEpisodeDto)

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun getEpisode(id: UUID): FindroidEpisodeDto

    @Query(
        "SELECT * FROM episodes WHERE seriesId = :seriesId ORDER BY parentIndexNumber ASC, indexNumber ASC"
    )
    suspend fun getEpisodesByShowId(seriesId: UUID): List<FindroidEpisodeDto>

    @Query("SELECT * FROM episodes WHERE seasonId = :seasonId ORDER BY indexNumber ASC")
    suspend fun getEpisodesBySeasonId(seasonId: UUID): List<FindroidEpisodeDto>

    @Query(
        "SELECT * FROM episodes WHERE serverId = :serverId ORDER BY seriesName ASC, parentIndexNumber ASC, indexNumber ASC"
    )
    suspend fun getEpisodesByServerId(serverId: String): List<FindroidEpisodeDto>

    @Query("DELETE FROM episodes WHERE id = :id") suspend fun deleteEpisode(id: UUID)

    /**
     * W34 下载层级：已下载剧集 + 所属季 / 节目名。
     *
     * 只返回带 LOCAL 完整文件（非 `.download` 残片）的剧集；seasonName 用于「季」容器标题。
     */
    @Query(
        """
        SELECT episodes.id AS episodeId,
               episodes.seasonId AS seasonId,
               episodes.seriesId AS seriesId,
               episodes.name AS episodeName,
               episodes.indexNumber AS episodeIndex,
               episodes.runtimeTicks AS runtimeTicks,
               shows.name AS seriesName,
               seasons.name AS seasonName,
               seasons.indexNumber AS seasonIndex,
               shows.overview AS seriesOverview,
               seasons.overview AS seasonOverview
        FROM episodes
        INNER JOIN seasons ON seasons.id = episodes.seasonId
        INNER JOIN shows ON shows.id = episodes.seriesId
        WHERE EXISTS (
            SELECT 1 FROM sources
            WHERE sources.itemId = episodes.id
              AND sources.type = 'LOCAL'
              AND $COMPLETED_LOCAL_SOURCE_SQL
        )
        ORDER BY shows.name ASC, seasons.indexNumber ASC, episodes.indexNumber ASC
        """
    )
    suspend fun getDownloadedEpisodeHierarchy(): List<DownloadedEpisodeHierarchy>

    /**
     * W34 下载层级：已完成（LOCAL 完整文件）的剧集条目。
     *
     * `getDownloads()` 只返回 movies + shows；剧集存在 `episodes` 表，这里按 LOCAL source 反查， 供下载页「节目 → 季 →
     * 剧集」层级使用（离线读库，不联网）。
     */
    @Query(
        """
        SELECT episodes.id AS episodeId,
               episodes.seasonId AS seasonId,
               episodes.seriesId AS seriesId,
               episodes.name AS episodeName,
               episodes.indexNumber AS episodeIndex,
               episodes.runtimeTicks AS runtimeTicks,
               shows.name AS seriesName,
               seasons.name AS seasonName,
               seasons.indexNumber AS seasonIndex,
               shows.overview AS seriesOverview,
               seasons.overview AS seasonOverview
        FROM episodes
        INNER JOIN seasons ON seasons.id = episodes.seasonId
        INNER JOIN shows ON shows.id = episodes.seriesId
        WHERE EXISTS (
            SELECT 1 FROM sources
            WHERE sources.itemId = episodes.id
              AND sources.type = 'LOCAL'
              AND $COMPLETED_LOCAL_SOURCE_SQL
        )
        """
    )
    suspend fun getCompletedEpisodeHierarchy(): List<DownloadedEpisodeHierarchy>

    /**
     * W59 下载页钻取式 IA：**存在下载来源（进行中 / 已完成）**的剧集所属节目 / 季。
     *
     * 与 [getCompletedEpisodeHierarchy] 的差别只在 WHERE：不要求来源是完整本地文件—— 进行中的 `.download` 残片也要参与 Show → 季
     * → 剧集分组（否则下载中的剧集会被当成电影平条、无法钻取）。
     */
    @Query(
        """
        SELECT episodes.id AS episodeId,
               episodes.seasonId AS seasonId,
               episodes.seriesId AS seriesId,
               episodes.name AS episodeName,
               episodes.indexNumber AS episodeIndex,
               episodes.runtimeTicks AS runtimeTicks,
               shows.name AS seriesName,
               seasons.name AS seasonName,
               seasons.indexNumber AS seasonIndex,
               shows.overview AS seriesOverview,
               seasons.overview AS seasonOverview
        FROM episodes
        INNER JOIN seasons ON seasons.id = episodes.seasonId
        INNER JOIN shows ON shows.id = episodes.seriesId
        WHERE EXISTS (
            SELECT 1 FROM sources
            WHERE sources.itemId = episodes.id
        )
        ORDER BY shows.name ASC, seasons.indexNumber ASC, episodes.indexNumber ASC
        """
    )
    suspend fun getEpisodeHierarchyWithSources(): List<DownloadedEpisodeHierarchy>

    /** W34：剧集 LOCAL 源（取第一个完整文件路径 / 体积）。 */
    @Query(
        """
        SELECT * FROM sources
        WHERE itemId = :itemId AND type = 'LOCAL'
          AND $COMPLETED_LOCAL_SOURCE_SQL
        LIMIT 1
        """
    )
    suspend fun getCompletedSource(itemId: UUID): FindroidSourceDto?

    /** W34 下载层级：已下载音频条目 id（音乐曲目在 movies 表里，只能靠主库曲库快照区分）。 */
    @Query(
        """
        SELECT DISTINCT sources.itemId AS itemId
        FROM sources
        WHERE sources.type = 'LOCAL'
          AND $COMPLETED_LOCAL_SOURCE_SQL
        """
    )
    suspend fun getDownloadedItemIds(): List<UUID>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSegment(segment: FindroidSegmentDto)

    @Query("SELECT * FROM segments WHERE itemId = :itemId")
    suspend fun getSegments(itemId: UUID): List<FindroidSegmentDto>

    @Query("SELECT * FROM seasons") suspend fun getSeasons(): List<FindroidSeasonDto>

    @Query("SELECT * FROM episodes") suspend fun getEpisodes(): List<FindroidEpisodeDto>

    @Query("SELECT * FROM userdata WHERE itemId = :itemId AND userId = :userId")
    suspend fun getUserData(itemId: UUID, userId: UUID): FindroidUserDataDto?

    @Transaction
    suspend fun getUserDataOrCreateNew(itemId: UUID, userId: UUID): FindroidUserDataDto {
        var userData = getUserData(itemId, userId)

        // Create user data when there is none
        if (userData == null) {
            userData =
                FindroidUserDataDto(
                    userId = userId,
                    itemId = itemId,
                    played = false,
                    favorite = false,
                    playbackPositionTicks = 0L,
                )
            insertUserData(userData)
        }

        return userData
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUserData(userData: FindroidUserDataDto)

    @Query("DELETE FROM userdata WHERE itemId = :itemId") suspend fun deleteUserData(itemId: UUID)

    @Query("SELECT * FROM userdata WHERE userId = :userId AND itemId = :itemId AND toBeSynced = 1")
    suspend fun getUserDataToBeSynced(userId: UUID, itemId: UUID): FindroidUserDataDto?

    /**
     * W9-T4：该用户全部待补同步行。
     *
     * 音乐收藏没有 movies/episodes/shows/seasons 投影行，只有这里能把它带进补同步扫描集。
     */
    @Query("SELECT * FROM userdata WHERE userId = :userId AND toBeSynced = 1")
    suspend fun getUserDataToBeSynced(userId: UUID): List<FindroidUserDataDto>

    /**
     * W9-T4：该条目是否有本地投影行（movies / episodes / shows / seasons）。
     *
     * 有投影的条目本地行是完整用户数据镜像，补同步推全量；音乐等没有投影的条目只知道收藏意图，只能推收藏（避免把服务端 played / 进度覆盖成默认值）。
     */
    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM movies WHERE id = :itemId)
            OR EXISTS(SELECT 1 FROM episodes WHERE id = :itemId)
            OR EXISTS(SELECT 1 FROM shows WHERE id = :itemId)
            OR EXISTS(SELECT 1 FROM seasons WHERE id = :itemId)
        """
    )
    suspend fun hasUserDataMirror(itemId: UUID): Boolean

    @Query(
        "UPDATE userdata SET toBeSynced = :toBeSynced WHERE itemId = :itemId AND userId = :userId"
    )
    suspend fun setUserDataToBeSynced(userId: UUID, itemId: UUID, toBeSynced: Boolean)

    @Query("SELECT * FROM movies WHERE serverId = :serverId AND name LIKE '%' || :name || '%'")
    suspend fun searchMovies(serverId: String, name: String): List<FindroidMovieDto>

    @Query("SELECT * FROM shows WHERE serverId = :serverId AND name LIKE '%' || :name || '%'")
    suspend fun searchShows(serverId: String, name: String): List<FindroidShowDto>

    @Query("SELECT * FROM episodes WHERE serverId = :serverId AND name LIKE '%' || :name || '%'")
    suspend fun searchEpisodes(serverId: String, name: String): List<FindroidEpisodeDto>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrickplayInfo(trickplayInfoDto: FindroidTrickplayInfoDto)

    @Query("SELECT * FROM trickplayInfos WHERE sourceId = :sourceId")
    suspend fun getTrickplayInfo(sourceId: String): FindroidTrickplayInfoDto?

    // ---------------------------------------------------------- W37 本地媒体库

    @Insert suspend fun insertLocalLibrary(library: LocalLibraryDto): Long

    @Query("SELECT * FROM local_libraries ORDER BY createdAt ASC, id ASC")
    suspend fun getLocalLibraries(): List<LocalLibraryDto>

    @Query("SELECT * FROM local_libraries WHERE id = :id")
    suspend fun getLocalLibrary(id: Long): LocalLibraryDto?

    @Query("UPDATE local_libraries SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateLocalLibraryName(id: Long, name: String, updatedAt: Long)

    @Query("UPDATE local_libraries SET type = :type, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateLocalLibraryType(id: Long, type: String, updatedAt: Long)

    @Query(
        "UPDATE local_libraries SET visibleInLibrary = :visible, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateLocalLibraryVisible(id: Long, visible: Boolean, updatedAt: Long)

    @Query("DELETE FROM local_libraries WHERE id = :id") suspend fun deleteLocalLibrary(id: Long)

    @Insert suspend fun insertLocalLibraryFolder(folder: LocalLibraryFolderDto): Long

    @Query("SELECT * FROM local_library_folders ORDER BY libraryId ASC, addedAt ASC, id ASC")
    suspend fun getAllLocalLibraryFolders(): List<LocalLibraryFolderDto>

    @Query(
        "SELECT * FROM local_library_folders WHERE libraryId = :libraryId ORDER BY addedAt ASC, id ASC"
    )
    suspend fun getLocalLibraryFolders(libraryId: Long): List<LocalLibraryFolderDto>

    @Query("SELECT * FROM local_library_folders WHERE id = :id")
    suspend fun getLocalLibraryFolder(id: Long): LocalLibraryFolderDto?

    @Query("UPDATE local_library_folders SET browseMode = :mode WHERE id = :id")
    suspend fun updateLocalFolderBrowseMode(id: Long, mode: String)

    @Query("DELETE FROM local_library_folders WHERE id = :id")
    suspend fun deleteLocalLibraryFolder(id: Long)

    @Query("DELETE FROM local_library_folders WHERE libraryId = :libraryId")
    suspend fun deleteLocalLibraryFolders(libraryId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLocalMediaItems(items: List<LocalMediaItemDto>)

    @Query("DELETE FROM local_media_items WHERE folderId = :folderId")
    suspend fun clearLocalMediaByFolder(folderId: Long)

    @Query("DELETE FROM local_media_items WHERE libraryId = :libraryId")
    suspend fun deleteLocalLibraryItems(libraryId: Long)

    @Query("SELECT * FROM local_media_items WHERE libraryId = :libraryId ORDER BY relativePath ASC")
    suspend fun getLocalMediaItems(libraryId: Long): List<LocalMediaItemDto>

    @Query("SELECT * FROM local_media_items WHERE folderId = :folderId ORDER BY relativePath ASC")
    suspend fun getLocalMediaItemsByFolder(folderId: Long): List<LocalMediaItemDto>

    @Query("SELECT * FROM local_media_items ORDER BY relativePath ASC")
    suspend fun getAllLocalMediaItems(): List<LocalMediaItemDto>

    @Query("SELECT * FROM local_media_items WHERE itemId = :itemId LIMIT 1")
    suspend fun getLocalMediaItem(itemId: UUID): LocalMediaItemDto?

    @Query(
        "SELECT libraryId AS libraryId, kind AS kind, COUNT(*) AS count FROM local_media_items GROUP BY libraryId, kind"
    )
    suspend fun getLocalMediaCounts(): List<LocalMediaCountRow>

    companion object {
        internal const val SUPERSEDE_DOWNLOAD_INTENT_FOR_COMPLETE_REQUEST_SQL =
            """
            UPDATE downloadIntents
            SET name = :name, albumName = :albumName, artist = :artist, trackIndex = :trackIndex,
                originServerId = :originServerId, originUserId = :originUserId,
                status = 'RECEIVED', failureReason = NULL, failureDetail = NULL,
                taskGeneration = taskGeneration + 1, updatedAt = :updatedAt
            WHERE itemId = :itemId
              AND (
                status IN ('RECEIVED', 'RESOLVING')
                OR (status = 'FAILED' AND failureDetail = :legacyFailureDetail)
              )
            """

        internal const val MARK_DOWNLOAD_INTENT_DELETION_SQL =
            """
            UPDATE downloadIntents
            SET status = 'FAILED', failureReason = 'CANCELLED', failureDetail = :failureDetail,
                taskGeneration = taskGeneration + 1, updatedAt = :updatedAt
            WHERE itemId = :itemId AND taskGeneration = :expectedGeneration
              AND status IN ('RECEIVED', 'RESOLVING', 'SOURCE_CREATED', 'FAILED')
            """

        internal const val MARK_SOURCE_DELETION_SQL =
            """
            UPDATE sources
            SET taskStatus = 'DELETING', failureReason = NULL,
                taskGeneration = taskGeneration + 1, updatedAt = :now
            WHERE id = :id AND taskGeneration = :expectedGeneration
              AND taskStatus != 'DELETING'
            """

        internal const val MARK_SOURCE_CANCELLATION_SQL =
            """
            UPDATE sources
            SET taskStatus = 'FAILED', failureReason = 'CANCELLED',
                nextRetryAt = 0, taskGeneration = taskGeneration + 1, updatedAt = :now
            WHERE id = :id AND taskGeneration = :expectedGeneration
              AND taskStatus NOT IN ('COMPLETED', 'DELETING')
            """

        internal const val MARK_SOURCE_PAUSE_SQL =
            """
            UPDATE sources
            SET taskStatus = 'PAUSED', failureReason = NULL,
                taskGeneration = taskGeneration + 1, updatedAt = :now
            WHERE id = :id AND taskGeneration = :expectedGeneration
              AND taskStatus NOT IN ('DELETING', 'COMPLETED')
            """

        internal const val MARK_SOURCE_RETRY_SQL =
            """
            UPDATE sources
            SET taskStatus = 'PENDING', failureReason = NULL, retryCount = 0,
                nextRetryAt = 0, taskGeneration = taskGeneration + 1, updatedAt = :now
            WHERE id = :id AND taskGeneration = :expectedGeneration
              AND taskStatus = 'FAILED'
            """

        internal const val MARK_SOURCE_RESUME_SQL =
            """
            UPDATE sources
            SET taskStatus = 'PENDING', failureReason = NULL, retryCount = 0,
                nextRetryAt = 0, taskGeneration = taskGeneration + 1, updatedAt = :now
            WHERE id = :id AND taskStatus = 'PAUSED'
                AND taskGeneration = :expectedGeneration
            """
    }
}
