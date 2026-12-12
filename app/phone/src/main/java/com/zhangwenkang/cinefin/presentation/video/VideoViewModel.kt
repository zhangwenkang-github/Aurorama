package com.zhangwenkang.cinefin.presentation.video

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.InvalidatingPagingSourceFactory
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.cachedIn
import com.zhangwenkang.cinefin.film.presentation.detail.ReturnContentSnapshot
import com.zhangwenkang.cinefin.film.presentation.library.FamilyVideoPage
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.player.local.domain.SleepTimerController
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.repository.MetadataCacheRules
import com.zhangwenkang.cinefin.repository.catalog.*
import com.zhangwenkang.cinefin.repository.readCachedBrowsePage
import com.zhangwenkang.cinefin.repository.refreshBrowsePage
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.settings.domain.models.VideoDisplayMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import timber.log.Timber

enum class VideoLibrarySource {
    Online,
    Offline,
}

internal data class VideoLoadedMarker(
    val scope: CatalogScope,
    val contentGeneration: Long,
)

internal data class VideoLoadRequest(val serial: Long, val scope: CatalogScope)

internal fun shouldReuseVideoCache(
    cachedMarker: VideoLoadedMarker?,
    requestedScope: CatalogScope,
    requestedContentGeneration: Long,
    loaded: Boolean,
    sameTemporaryLibrary: Boolean,
    force: Boolean,
    loadedAtMs: Long,
    nowMs: Long,
): Boolean =
    !force &&
        loaded &&
        cachedMarker?.scope == requestedScope &&
        cachedMarker.contentGeneration == requestedContentGeneration &&
        sameTemporaryLibrary &&
        MetadataCacheRules.isFresh(loadedAtMs, nowMs)

internal fun isCurrentVideoLoad(
    request: VideoLoadRequest,
    currentSerial: Long,
    currentScope: CatalogScope?,
): Boolean = request.serial == currentSerial && request.scope == currentScope

/** 视频模式页（W53）状态。 */
data class VideoState(
    val source: VideoLibrarySource = VideoLibrarySource.Online,
    val allLibraries: List<FindroidCollection> = emptyList(),
    val libraries: List<FindroidCollection> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val loaded: Boolean = false,
    val error: Exception? = null,
    val displayMode: VideoDisplayMode = VideoDisplayMode.defaultValue,
    val aggregateItems: Flow<PagingData<FindroidItem>> = flowOf(PagingData.empty()),
    val loadedAtMs: Long = 0L,
    val temporaryLibrary: FindroidCollection? = null,
    val familyPage: FamilyVideoPage? = null,
)

/** 视频模式页数据源：从 canonical catalog scope 解析视频库，并以同一 scope 维护聚合分页流。 */
@HiltViewModel
class VideoViewModel
private constructor(
    private val catalogReadPort: CatalogReadPort,
    private val appPreferences: AppPreferences,
    initialSleepTimerState: StateFlow<SleepTimerController.State>,
    private val selectSleepTimerAction: (Int?) -> Unit,
    private val catalogSession: MediaCatalogSession?,
) : ViewModel() {
    @Inject
    constructor(
        catalogReadPort: CatalogReadPort,
        appPreferences: AppPreferences,
        sleepTimerController: SleepTimerController,
        catalogSession: MediaCatalogSession,
    ) : this(
        catalogReadPort = catalogReadPort,
        appPreferences = appPreferences,
        initialSleepTimerState = sleepTimerController.state,
        selectSleepTimerAction = sleepTimerController::select,
        catalogSession = catalogSession,
    )

    internal constructor(
        catalogReadPort: CatalogReadPort,
        appPreferences: AppPreferences,
        sleepTimerState: StateFlow<SleepTimerController.State>,
    ) : this(
        catalogReadPort = catalogReadPort,
        appPreferences = appPreferences,
        initialSleepTimerState = sleepTimerState,
        selectSleepTimerAction = {},
        catalogSession = null,
    )

    private val _state = MutableStateFlow(VideoState())
    val state = _state.asStateFlow()
    private val retainedContent = ReturnContentSnapshot<FindroidItem>()
    val retainedItems = retainedContent.items
    private var retainedScope: MediaCatalogScope? = null
    private var loadSerial = 0L
    private var loadingExplicitRequest = false
    private var loadedMarker: VideoLoadedMarker? = null
    private var aggregateSource:
        InvalidatingPagingSourceFactory<VideoAggregateCursor, FindroidItem>? =
        null
    private var activeTemporaryLibraryId: String? = null

    internal val loadedCatalogMarker: VideoLoadedMarker?
        get() = loadedMarker

    val sleepTimerState = initialSleepTimerState

    fun selectSleepTimer(minutes: Int?) = selectSleepTimerAction(minutes)

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            appPreferences.uiVideoDisplayMode.backendName -> applyDisplayMode()
            appPreferences.mediaCatalogScopeRevision.backendName -> {
                clearCatalog()
                load()
            }
        }
    }

    init {
        appPreferences.sharedPreferences.registerOnSharedPreferenceChangeListener(
            preferenceListener
        )
    }

    override fun onCleared() {
        appPreferences.sharedPreferences.unregisterOnSharedPreferenceChangeListener(
            preferenceListener
        )
        super.onCleared()
    }

    fun refresh() {
        val current = _state.value
        if (current.isRefreshing || current.isLoading) return
        _state.value = current.copy(isRefreshing = true, error = null)
        load(force = true)
    }

    fun openFamilyPage(page: Int) {
        val current = _state.value
        val familyPage = current.familyPage ?: return
        if (current.isRefreshing || page == familyPage.number || page !in 1..familyPage.totalPages)
            return
        _state.value = current.copy(isRefreshing = true, error = null)
        load(familyPageNumber = page)
    }

    fun load(
        temporaryLibraryId: String? = activeTemporaryLibraryId,
        force: Boolean = false,
        familyPageNumber: Int? = null,
    ) {
        val explicitRequest = force || familyPageNumber != null
        // 同一个库恢复到前台时，保留已经发出的下拉刷新或翻页请求。
        if (
            !explicitRequest &&
                loadingExplicitRequest &&
                temporaryLibraryId == activeTemporaryLibraryId
        )
            return
        loadingExplicitRequest = explicitRequest
        if (activeTemporaryLibraryId != temporaryLibraryId && loadedMarker != null) {
            retainedContent.clear()
        }
        activeTemporaryLibraryId = temporaryLibraryId
        val requestSerial = ++loadSerial
        val loadJob = viewModelScope.launch {
            val scope = catalogReadPort.currentScope()
            if (scope == null) {
                if (requestSerial == loadSerial && (loadedMarker == null || !_state.value.loaded)) {
                    clearCatalog()
                }
                return@launch
            }
            if (requestSerial != loadSerial) return@launch
            val current = _state.value
            val source = scope.librarySource()
            val sameTemporaryLibrary =
                current.temporaryLibrary?.id?.toString() == temporaryLibraryId
            val request = VideoLoadRequest(serial = requestSerial, scope = scope)
            val scopeChanged = loadedMarker?.scope != scope
            val hydrate = scopeChanged || !sameTemporaryLibrary
            if (scopeChanged) {
                loadedMarker = null
                aggregateSource = null
                retainedContent.clear()
            }
            _state.value =
                current.copy(
                    source = source,
                    allLibraries = if (scopeChanged) emptyList() else current.allLibraries,
                    libraries = if (scopeChanged) emptyList() else current.libraries,
                    temporaryLibrary = if (scopeChanged) null else current.temporaryLibrary,
                    familyPage =
                        current.familyPage.takeUnless { scopeChanged || !sameTemporaryLibrary },
                    isLoading = !hydrate && !current.loaded,
                    loaded = if (scopeChanged) false else current.loaded,
                    error = null,
                    displayMode = readDisplayMode(),
                    aggregateItems =
                        if (scopeChanged) flowOf(PagingData.empty()) else current.aggregateItems,
                    loadedAtMs = if (scopeChanged) 0L else current.loadedAtMs,
                )
            try {
                val requestedPage = familyPageNumber ?: _state.value.familyPage?.number ?: 1
                val query = CatalogLibrariesQuery(frozenScope = scope, forceRefresh = force)
                if (hydrate) {
                    val cached =
                        catalogReadPort.cachedLibraries(query) as? CatalogReadOutcome.Available
                    if (!isCurrentVideoLoad(request, loadSerial, catalogReadPort.currentScope()))
                        return@launch
                    if (cached?.snapshot?.scope == scope) {
                        val all = pickVideoLibraries(cached.snapshot.value)
                        val temporary = all.firstOrNull { it.id.toString() == temporaryLibraryId }
                        val visible =
                            if (temporaryLibraryId != null) listOfNotNull(temporary) else all
                        val family =
                            temporary
                                ?.takeIf { it.type == CollectionType.HomeVideos }
                                ?.let { library ->
                                    readCachedBrowsePage {
                                        readFamilyVideoWindow(
                                            catalogReadPort,
                                            scope,
                                            library.id,
                                            requestedPage,
                                        )
                                    }
                                }
                        val rows =
                            if (temporary?.type == CollectionType.HomeVideos) {
                                family?.items
                            } else if (
                                temporary != null ||
                                    readDisplayMode() == VideoDisplayMode.Aggregated
                            ) {
                                val paging =
                                    VideoAggregatePagingSource(
                                        catalogReadPort,
                                        scope,
                                        visible.map { it.id },
                                    )
                                val page = readCachedBrowsePage {
                                    paging.load(
                                        PagingSource.LoadParams.Refresh(
                                            null,
                                            AGGREGATE_PAGE_SIZE * 3,
                                            false,
                                        )
                                    )
                                }
                                (page as? PagingSource.LoadResult.Page)?.data
                            } else emptyList()
                        if (
                            !isCurrentVideoLoad(request, loadSerial, catalogReadPort.currentScope())
                        )
                            return@launch
                        // 目录和海报分别缓存。海报缺页时继续等待首次在线结果。
                        aggregateSource = null
                        rows?.let(::rememberVisibleItems)
                        _state.value =
                            _state.value.copy(
                                allLibraries = all,
                                libraries = visible,
                                temporaryLibrary = temporary,
                                familyPage = family?.page,
                                isLoading = rows == null,
                                loaded = rows != null,
                                aggregateItems =
                                    flowOf(rows?.let(::completedVideoPage) ?: PagingData.empty()),
                            )
                        loadedMarker = VideoLoadedMarker(scope, cached.snapshot.contentGeneration)
                    } else {
                        _state.value = _state.value.copy(isLoading = true)
                    }
                }
                val outcome =
                    if (hydrate || force) refreshBrowsePage { catalogReadPort.libraries(query) }
                    else catalogReadPort.libraries(query)
                if (!isCurrentVideoLoad(request, loadSerial, catalogReadPort.currentScope())) {
                    return@launch
                }
                when (outcome) {
                    CatalogReadOutcome.IdentityUnavailable -> {
                        if (requestSerial == loadSerial) {
                            if (loadedMarker?.scope == scope && _state.value.loaded) {
                                _state.value =
                                    _state.value.copy(
                                        isLoading = false,
                                        error = IllegalStateException("video identity unavailable"),
                                    )
                            } else {
                                clearCatalog()
                            }
                        }
                    }
                    is CatalogReadOutcome.Available -> {
                        if (outcome.snapshot.scope != scope) {
                            if (requestSerial == loadSerial) clearCatalog()
                            return@launch
                        }
                        val nowMs = System.currentTimeMillis()
                        if (
                            !hydrate &&
                                shouldReuseVideoCache(
                                    cachedMarker = loadedMarker,
                                    requestedScope = scope,
                                    requestedContentGeneration = outcome.snapshot.contentGeneration,
                                    loaded = _state.value.loaded,
                                    sameTemporaryLibrary = sameTemporaryLibrary,
                                    force =
                                        force ||
                                            familyPageNumber != null ||
                                            (_state.value.temporaryLibrary?.type ==
                                                CollectionType.HomeVideos &&
                                                _state.value.familyPage == null),
                                    loadedAtMs = _state.value.loadedAtMs,
                                    nowMs = nowMs,
                                )
                        ) {
                            _state.value = _state.value.copy(isLoading = false)
                            return@launch
                        }
                        val libraries = pickVideoLibraries(outcome.snapshot.value)
                        val temporaryLibrary = temporaryLibraryId?.let { id ->
                            libraries.firstOrNull { it.id.toString() == id }
                        }
                        val visibleLibraries = temporaryLibrary?.let { listOf(it) } ?: libraries
                        val family =
                            temporaryLibrary
                                ?.takeIf { it.type == CollectionType.HomeVideos }
                                ?.let { library ->
                                    refreshBrowsePage {
                                        readFamilyVideoWindow(
                                            catalogReadPort,
                                            scope,
                                            library.id,
                                            requestedPage,
                                        )
                                    }
                                }
                        if (
                            !isCurrentVideoLoad(request, loadSerial, catalogReadPort.currentScope())
                        ) {
                            return@launch
                        }
                        val previous = _state.value
                        val librariesChanged =
                            previous.libraries.map { it.id } != visibleLibraries.map { it.id }
                        if (librariesChanged) retainedContent.clear()
                        val liveAggregate = aggregateSource
                        val aggregateItems =
                            if (family != null) {
                                aggregateSource = null
                                if (family.items.isEmpty()) clearRetainedItems()
                                else rememberVisibleItems(family.items)
                                flowOf(completedVideoPage(family.items))
                            } else if (
                                liveAggregate != null &&
                                    !hydrate &&
                                    previous.loaded &&
                                    sameTemporaryLibrary &&
                                    previous.libraries.map { it.id } ==
                                        visibleLibraries.map { it.id }
                            ) {
                                liveAggregate.invalidate()
                                previous.aggregateItems
                            } else {
                                aggregateFlow(scope, visibleLibraries)
                            }
                        _state.value =
                            previous.copy(
                                allLibraries = libraries,
                                libraries = visibleLibraries,
                                temporaryLibrary = temporaryLibrary,
                                familyPage = family?.page,
                                loaded = true,
                                isLoading = false,
                                error = null,
                                aggregateItems = aggregateItems,
                                loadedAtMs = nowMs,
                            )
                        loadedMarker =
                            VideoLoadedMarker(
                                scope = scope,
                                contentGeneration = outcome.snapshot.contentGeneration,
                            )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Exception) {
                if (requestSerial == loadSerial) {
                    Timber.w(throwable, "读取视频库失败")
                    if (loadedMarker?.scope != scope) {
                        _state.value =
                            _state.value.copy(
                                allLibraries = emptyList(),
                                libraries = emptyList(),
                                aggregateItems = flowOf(PagingData.empty()),
                                loaded = false,
                                loadedAtMs = 0L,
                            )
                    }
                    _state.value =
                        _state.value.copy(
                            isLoading = false,
                            error =
                                throwable.toExceptionOrNull().takeUnless {
                                    !force &&
                                        familyPageNumber == null &&
                                        _state.value.loaded &&
                                        (_state.value.temporaryLibrary?.type !=
                                            CollectionType.HomeVideos ||
                                            _state.value.familyPage != null)
                                },
                        )
                }
            }
        }
        loadJob.invokeOnCompletion {
            if (requestSerial == loadSerial) {
                loadingExplicitRequest = false
                _state.value = _state.value.copy(isRefreshing = false)
            }
        }
    }

    private fun applyDisplayMode() {
        _state.value = _state.value.copy(displayMode = readDisplayMode())
    }

    private fun aggregateFlow(
        scope: CatalogScope,
        libraries: List<FindroidCollection>,
    ): Flow<PagingData<FindroidItem>> {
        if (libraries.isEmpty()) {
            aggregateSource = null
            return flowOf(PagingData.empty())
        }
        val libraryIds = libraries.map { it.id }
        val sourceFactory = InvalidatingPagingSourceFactory {
            VideoAggregatePagingSource(catalogReadPort, scope, libraryIds, refreshFromServer = true)
        }
        aggregateSource = sourceFactory
        return Pager(
                config = PagingConfig(pageSize = AGGREGATE_PAGE_SIZE, enablePlaceholders = false),
                pagingSourceFactory = sourceFactory,
            )
            .flow
            .cachedIn(viewModelScope)
    }

    private fun clearCatalog() {
        loadingExplicitRequest = false
        retainedContent.clear()
        loadedMarker = null
        aggregateSource = null
        _state.value =
            _state.value.copy(
                allLibraries = emptyList(),
                libraries = emptyList(),
                temporaryLibrary = null,
                familyPage = null,
                isLoading = false,
                loaded = false,
                error = null,
                aggregateItems = flowOf(PagingData.empty()),
                loadedAtMs = 0L,
            )
    }

    private fun readDisplayMode(): VideoDisplayMode =
        VideoDisplayMode.fromString(appPreferences.getValue(appPreferences.uiVideoDisplayMode))

    fun rememberVisibleItems(items: List<FindroidItem>) {
        retainedScope = catalogSession?.currentScope()
        retainedContent.remember(items)
    }

    fun clearRetainedItems() {
        retainedContent.clear()
        retainedScope = null
    }

    fun retainedItemsForCurrentScope(items: List<FindroidItem>): List<FindroidItem> {
        if (items.isEmpty() || catalogSession == null) return items
        if (catalogSession.currentScope() == retainedScope) return items
        return emptyList()
    }

    private fun completedVideoPage(items: List<FindroidItem>): PagingData<FindroidItem> =
        PagingData.from(items, sourceLoadStates = completedPageLoadStates)

    private companion object {
        const val AGGREGATE_PAGE_SIZE = 30

        val completedPageLoadStates =
            LoadStates(
                refresh = LoadState.NotLoading(endOfPaginationReached = false),
                prepend = LoadState.NotLoading(endOfPaginationReached = true),
                append = LoadState.NotLoading(endOfPaginationReached = true),
            )
    }
}

private fun CatalogScope.librarySource(): VideoLibrarySource =
    if (principalContext == CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT) {
        VideoLibrarySource.Offline
    } else {
        VideoLibrarySource.Online
    }

private fun Throwable.toExceptionOrNull(): Exception = this as? Exception ?: Exception(this)
