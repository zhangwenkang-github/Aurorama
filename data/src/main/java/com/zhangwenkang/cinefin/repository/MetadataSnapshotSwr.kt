package com.zhangwenkang.cinefin.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class MetadataSnapshotTtlPolicy(
    val softTtlMs: Long,
    val maxAgeMs: Long,
    /**
     * W9-T5（⑥）：磁盘快照的「可服务窗口」，必须 ≥ [maxAgeMs]。
     *
     * 断网（飞行模式）时页面只能读缓存：浏览类快照在冷启动后仍可展示，直到超过本窗口才视为过期、回到真实请求（并可能报错）。 这里只放宽读上限，不改变 FRESH / STALE 判定（仍由
     * [softTtlMs] 决定），也不改变写 / 清理语义。
     */
    val readMaxAgeMs: Long = maxAgeMs,
) {
    companion object {
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val BROWSE_MAX_AGE_MS = 7L * DAY_MS

        /** W9-T5（⑥）：浏览类内容离线可展示上限（30 天），覆盖长假期断网等场景。 */
        private const val BROWSE_OFFLINE_MAX_AGE_MS = 30L * DAY_MS
        private const val SEARCH_MAX_AGE_MS = DAY_MS

        fun forKey(key: String): MetadataSnapshotTtlPolicy =
            when {
                key.startsWith(MetadataCacheKeys.SEARCH_PREFIX) ->
                    MetadataSnapshotTtlPolicy(
                        softTtlMs = MetadataCacheRules.SEARCH_TTL_MS,
                        maxAgeMs = SEARCH_MAX_AGE_MS,
                        readMaxAgeMs = SEARCH_MAX_AGE_MS,
                    )
                key.startsWith(MetadataCacheKeys.ITEMS_PREFIX) ->
                    MetadataSnapshotTtlPolicy(
                        softTtlMs = MetadataCacheRules.PAGING_TTL_MS,
                        maxAgeMs = BROWSE_MAX_AGE_MS,
                        readMaxAgeMs = BROWSE_OFFLINE_MAX_AGE_MS,
                    )
                else ->
                    MetadataSnapshotTtlPolicy(
                        softTtlMs = MetadataCacheRules.DEFAULT_TTL_MS,
                        maxAgeMs = BROWSE_MAX_AGE_MS,
                        readMaxAgeMs = BROWSE_OFFLINE_MAX_AGE_MS,
                    )
            }
    }
}

internal enum class MetadataSnapshotFreshness {
    FRESH,
    STALE,
}

internal data class MetadataSnapshotRead<T>(
    val value: T,
    val freshness: MetadataSnapshotFreshness,
    val observedAtEpochMs: Long,
)

internal class MetadataSnapshotFenceChangedException :
    CancellationException("metadata fence changed")

internal object MetadataSnapshotStoreLimits {
    const val maxFiles: Int = 4096
    const val maxBytes: Long = 256L * 1024L * 1024L
}

/**
 * Repository-side stale-while-revalidate coordinator.
 *
 * Memory is checked first, then a validated disk snapshot. Any usable old value is returned before
 * an expired snapshot is refreshed. Background work shares the same fence-aware
 * [MetadataRequestCoordinator] as foreground misses, so one namespace/generation/key has at most
 * one active network request.
 */
internal class MetadataSnapshotSwr(
    private val cache: MetadataCache,
    private val store: MetadataSnapshotStore,
    private val coordinator: MetadataRequestCoordinator = MetadataRequestCoordinator(),
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val diskMutationLock = Any()

    suspend fun <P : Any, T> read(
        fence: MetadataFence,
        key: String,
        policy: MetadataSnapshotTtlPolicy,
        decodeSnapshot: (Any) -> P?,
        fetch: suspend () -> P,
        materialize: suspend (P) -> T,
    ): T =
        readWithMetadata(
                fence = fence,
                key = key,
                policy = policy,
                decodeSnapshot = decodeSnapshot,
                fetch = fetch,
                materialize = materialize,
            )
            .value

    suspend fun <P : Any, T> readWithMetadata(
        fence: MetadataFence,
        key: String,
        policy: MetadataSnapshotTtlPolicy,
        decodeSnapshot: (Any) -> P?,
        fetch: suspend () -> P,
        materialize: suspend (P) -> T,
        validateFence: (suspend (MetadataFence) -> Boolean)? = null,
        onSnapshotMiss: (() -> Unit)? = null,
    ): MetadataSnapshotRead<T> {
        requireCurrent(fence, validateFence)
        val pageRead = currentCoroutineContext()[BrowsePageRead]
        if (pageRead?.cacheOnly == false) {
            return readNetwork(fence, key, fetch, materialize, validateFence)
        }
        val now = cache.now()
        cache.get<P>(fence, key)?.let { entry ->
            val freshness =
                if (MetadataCacheRules.isFresh(entry.fetchedAtMs, now, policy.softTtlMs)) {
                    MetadataSnapshotFreshness.FRESH
                } else {
                    MetadataSnapshotFreshness.STALE
                }
            if (pageRead == null && freshness == MetadataSnapshotFreshness.STALE) {
                scheduleRefresh(fence, key, fetch, validateFence)
            }
            return MetadataSnapshotRead(
                value = materializeCurrent(fence, entry.value, materialize, validateFence),
                freshness = freshness,
                observedAtEpochMs = entry.fetchedAtMs,
            )
        }

        val diskResult =
            withContext(ioDispatcher) { store.read(fence, key, maxAgeMs = policy.readMaxAgeMs) }
        if (diskResult is MetadataSnapshotReadResult.Hit) {
            val value = decodeSnapshot(diskResult.value)
            if (value != null) {
                requireCurrent(fence, validateFence)
                if (cache.putIfCurrent(fence, key, value, diskResult.savedAtEpochMs)) {
                    val freshness =
                        if (
                            MetadataCacheRules.isFresh(
                                diskResult.savedAtEpochMs,
                                now,
                                policy.softTtlMs,
                            )
                        ) {
                            MetadataSnapshotFreshness.FRESH
                        } else {
                            MetadataSnapshotFreshness.STALE
                        }
                    if (pageRead == null && freshness == MetadataSnapshotFreshness.STALE) {
                        scheduleRefresh(fence, key, fetch, validateFence)
                    }
                    return MetadataSnapshotRead(
                        value = materializeCurrent(fence, value, materialize, validateFence),
                        freshness = freshness,
                        observedAtEpochMs = diskResult.savedAtEpochMs,
                    )
                }
            }
        }

        if (pageRead?.cacheOnly == true) throw BrowseSnapshotMissing()
        onSnapshotMiss?.invoke()
        return readNetwork(fence, key, fetch, materialize, validateFence)
    }

    private suspend fun <P : Any, T> readNetwork(
        fence: MetadataFence,
        key: String,
        fetch: suspend () -> P,
        materialize: suspend (P) -> T,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ): MetadataSnapshotRead<T> {
        val value =
            fetchForeground(
                fence = fence,
                key = key,
                allowJoin = true,
                fetch = fetch,
                validateFence = validateFence,
            )
        val observedAtEpochMs = cache.get<P>(fence, key)?.fetchedAtMs ?: cache.now()
        return MetadataSnapshotRead(
            value = materializeCurrent(fence, value, materialize, validateFence),
            freshness = MetadataSnapshotFreshness.FRESH,
            observedAtEpochMs = observedAtEpochMs,
        )
    }

    fun invalidateAll() {
        val expectedFence = cache.currentFence() ?: return
        invalidateAll(expectedFence)
    }

    /** Invalidate the explicitly bound fence, never re-reading a potentially newer namespace. */
    fun invalidateAll(expectedFence: MetadataFence): Boolean =
        synchronized(diskMutationLock) {
            if (!cache.invalidateAll(expectedFence)) return@synchronized false
            store.invalidateNamespace(expectedFence.namespace)
            true
        }

    /** Advances the list generation and keeps the stopped episode's validated static snapshot. */
    suspend fun invalidateAllPreserving(
        namespace: MetadataNamespace,
        key: String,
        acceptsSnapshot: (Any?) -> Boolean,
    ): Unit =
        withContext(ioDispatcher) {
            synchronized(diskMutationLock) {
                val fence =
                    cache.currentFence()?.takeIf { it.namespace == namespace }
                        ?: return@synchronized
                val memory = cache.get<Any?>(fence, key)
                val preserved =
                    if (memory != null && acceptsSnapshot(memory.value)) {
                        memory
                    } else {
                        val disk =
                            store.read(
                                fence = fence,
                                logicalKey = key,
                                maxAgeMs = MetadataSnapshotTtlPolicy.forKey(key).readMaxAgeMs,
                            )
                        if (disk is MetadataSnapshotReadResult.Hit && acceptsSnapshot(disk.value)) {
                            MetadataCacheEntry<Any?>(disk.value, disk.savedAtEpochMs)
                        } else {
                            null
                        }
                    }
                if (!cache.invalidateAll(fence, key, preserved)) return@synchronized
                store.invalidateNamespace(namespace)
                if (preserved?.value != null) {
                    val successor = fence.copy(contentGeneration = fence.contentGeneration + 1)
                    store.write(successor, key, preserved.value, preserved.fetchedAtMs)
                }
            }
        }

    private suspend fun <P : Any> scheduleRefresh(
        fence: MetadataFence,
        key: String,
        fetch: suspend () -> P,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ) {
        requireCurrent(fence, validateFence)
        val now = cache.now()
        if (!cache.canStartFetch(key, now)) return
        val (deferred, owner) = coordinator.join(fence, key)
        if (!owner) return

        backgroundScope.launch {
            try {
                executeOwner(fence, key, deferred, fetch, validateFence)
            } catch (cancellation: CancellationException) {
                if (deferred.isActive) deferred.completeExceptionally(cancellation)
            } catch (_: Throwable) {
                if (deferred.isActive) {
                    deferred.completeExceptionally(
                        IllegalStateException("background refresh failed")
                    )
                }
            } finally {
                coordinator.finish(fence, key, deferred)
            }
        }
    }

    private suspend fun <P : Any> fetchForeground(
        fence: MetadataFence,
        key: String,
        allowJoin: Boolean,
        fetch: suspend () -> P,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ): P {
        requireCurrent(fence, validateFence)
        if (allowJoin) {
            val (deferred, owner) = coordinator.join(fence, key)
            if (!owner) {
                return try {
                    @Suppress("UNCHECKED_CAST")
                    deferred.await() as P
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    if (!cache.isCurrent(fence)) {
                        throw MetadataSnapshotFenceChangedException()
                    }
                    fetchForeground(
                        fence = fence,
                        key = key,
                        allowJoin = false,
                        fetch = fetch,
                        validateFence = validateFence,
                    )
                }
            }
            return try {
                executeOwner(fence, key, deferred, fetch, validateFence)
            } finally {
                coordinator.finish(fence, key, deferred)
            }
        }

        cache.markFetchStarted(key, cache.now())
        val value = fetch()
        if (!commit(fence, key, value, validateFence)) {
            throw MetadataSnapshotFenceChangedException()
        }
        return value
    }

    private suspend fun <P : Any> executeOwner(
        fence: MetadataFence,
        key: String,
        deferred: CompletableDeferred<Any?>,
        fetch: suspend () -> P,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ): P {
        requireCurrent(fence, validateFence)
        cache.markFetchStarted(key, cache.now())
        val value =
            try {
                fetch()
            } catch (throwable: Throwable) {
                if (deferred.isActive) deferred.completeExceptionally(throwable)
                throw throwable
            }
        if (!commit(fence, key, value, validateFence)) {
            throw MetadataSnapshotFenceChangedException()
        }
        deferred.complete(value)
        return value
    }

    private suspend fun <P : Any> commit(
        fence: MetadataFence,
        key: String,
        value: P,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ): Boolean {
        if (!cache.isCurrent(fence) || validateFence?.invoke(fence) == false) return false
        withContext<Unit>(ioDispatcher) {
            synchronized(diskMutationLock) {
                if (cache.isCurrent(fence)) store.write(fence, key, value)
            }
        }
        if (!cache.isCurrent(fence) || validateFence?.invoke(fence) == false) return false
        return cache.putIfCurrent(fence, key, value)
    }

    private suspend fun <T, R> materializeCurrent(
        fence: MetadataFence,
        value: T,
        materialize: suspend (T) -> R,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ): R {
        requireCurrent(fence, validateFence)
        val result = materialize(value)
        requireCurrent(fence, validateFence)
        return result
    }

    private suspend fun requireCurrent(
        fence: MetadataFence,
        validateFence: (suspend (MetadataFence) -> Boolean)?,
    ) {
        if (!cache.isCurrent(fence) || validateFence?.invoke(fence) == false) {
            throw MetadataSnapshotFenceChangedException()
        }
    }
}
