package com.zhangwenkang.cinefin.film.presentation.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.repository.SearchScope
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadPort
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import com.zhangwenkang.cinefin.repository.catalog.CatalogSearchQuery
import com.zhangwenkang.cinefin.utils.Downloader
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class SearchViewModel
@Inject
constructor(
    private val catalogReadPort: CatalogReadPort,
    /** W43：本地媒体库并入搜索（服务器 + 本地两来源并行查询）。 */
    private val localLibraryRepository: LocalLibraryRepository,
    private val downloader: Downloader,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val libraryId = savedStateHandle.get<String>("libraryId")?.let(UUID::fromString)
    val libraryName = libraryId?.let { savedStateHandle.get<String>("libraryName") }

    private val _state =
        MutableStateFlow(
            SearchState(
                query = savedStateHandle.get<String>(SEARCH_QUERY_KEY).orEmpty(),
                scope =
                    SearchScope.fromRouteValue(
                        savedStateHandle.get<String>(SEARCH_SCOPE_KEY)
                            ?: savedStateHandle.get<String>(SEARCH_ROUTE_SCOPE_KEY)
                    ),
            )
        )
    val state = _state.asStateFlow()

    var currentJob: Job? = null

    /** 已完成请求：返回搜索结果页时 `LaunchedEffect(query)` 会再触发一次，这里跳过重复请求。 */
    private var completedRequest: SearchRequest? = null
    private var completedScope: CatalogScope? = null
    private var completedScopeResolved = false
    private val catalogGuard = SearchCatalogGuard()
    private var visibleResultScope: CatalogScope? = null

    private fun search(
        query: String,
        scope: SearchScope = _state.value.scope,
        force: Boolean = false,
        preserveVisibleResults: Boolean = false,
    ) {
        val request = SearchRequest(query = query, scope = scope)
        val previousState = _state.value
        val previousResultScope = visibleResultScope
        val shouldPreserveVisibleResults =
            preserveVisibleResults &&
                request.query == previousState.query &&
                request.scope == previousState.scope &&
                previousState.results.isNotEmpty()
        currentJob?.cancel()
        catalogGuard.invalidate()
        currentJob = viewModelScope.launch {
            if (query.isBlank()) {
                clearCompletedRequest()
                _state.emit(SearchState(loading = false, scope = scope))
                return@launch
            }
            val requestGeneration = catalogGuard.beginPending()
            try {
                val requestedScope = catalogReadPort.currentScope()
                val currentAtStart = catalogReadPort.currentScope()
                if (catalogGuard.start(requestGeneration, requestedScope, currentAtStart).not()) {
                    if (catalogGuard.isCurrent(requestGeneration)) {
                        clearCompletedRequest()
                        _state.emit(
                            SearchState(
                                loading = false,
                                query = query,
                                scope = scope,
                                serverFailed = true,
                                localFailed = true,
                            )
                        )
                    }
                    return@launch
                }
                if (!catalogGuard.isScopeStarted(requestGeneration)) {
                    clearCompletedRequest()
                    _state.emit(
                        SearchState(
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = true,
                            localFailed = true,
                        )
                    )
                    return@launch
                }
                val frozenScope =
                    requestedScope
                        ?: run {
                            clearCompletedRequest()
                            _state.emit(
                                SearchState(
                                    loading = false,
                                    query = query,
                                    scope = scope,
                                    serverFailed = true,
                                    localFailed = true,
                                )
                            )
                            return@launch
                        }
                if (
                    !force &&
                        request == completedRequest &&
                        completedScopeResolved &&
                        frozenScope == completedScope
                ) {
                    return@launch
                }

                val keepVisible = shouldPreserveVisibleResults && previousResultScope == frozenScope
                if (keepVisible) {
                    _state.emit(
                        _state.value.copy(
                            loading = true,
                            serverFailed = false,
                            localFailed = false,
                        )
                    )
                } else {
                    // 新 query / scope 先清掉上一轮结果，避免旧域结果在新域短暂泄漏。
                    _state.emit(SearchState(loading = true, query = query, scope = scope))
                }
                val downloadRecords =
                    if (libraryId == null) {
                        withContext(Dispatchers.IO) {
                            runCatching { downloader.downloadedMediaRecords() }
                                .getOrDefault(emptyList())
                        }
                    } else emptyList()
                val outcome =
                    executeSearch(
                        request = request,
                        serverSearch = {
                            catalogReadPort.search(
                                CatalogSearchQuery(
                                    term = it.query,
                                    scope = it.scope,
                                    frozenScope = frozenScope,
                                    parentId = libraryId,
                                )
                            )
                        },
                        localSearch = {
                            if (libraryId == null) localLibraryRepository.search(it.query, it.scope)
                            else emptyList()
                        },
                        scope = frozenScope,
                        downloads = downloadRecords,
                    )
                if (!catalogGuard.isCurrent(requestGeneration)) return@launch
                val currentScope = catalogReadPort.currentScope()
                if (
                    !catalogGuard.accepts(
                        requestGeneration,
                        outcome.serverSnapshot,
                        currentScope,
                    )
                ) {
                    clearCompletedRequest()
                    _state.emit(
                        SearchState(
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = true,
                            localFailed = true,
                        )
                    )
                    return@launch
                }
                if (outcome.serverFailed && outcome.localFailed) {
                    clearCompletedRequest()
                } else {
                    completedRequest = request
                    completedScope = frozenScope
                    completedScopeResolved = true
                }
                _state.emit(
                    if (keepVisible && (outcome.serverFailed || outcome.localFailed)) {
                        _state.value.copy(
                            loading = false,
                            serverFailed = outcome.serverFailed,
                            localFailed = outcome.localFailed,
                        )
                    } else {
                        visibleResultScope = frozenScope
                        SearchState(
                            results = outcome.results,
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = outcome.serverFailed,
                            localFailed = outcome.localFailed,
                        )
                    }
                )
            } catch (_: CancellationException) {} catch (_: Exception) {
                if (!catalogGuard.isCurrent(requestGeneration)) return@launch
                if (!catalogGuard.isScopeStarted(requestGeneration)) {
                    clearCompletedRequest()
                    _state.emit(
                        SearchState(
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = true,
                            localFailed = true,
                        )
                    )
                    return@launch
                }
                val currentScope = runCatching { catalogReadPort.currentScope() }.getOrNull()
                if (!catalogGuard.accepts(requestGeneration, null, currentScope)) {
                    clearCompletedRequest()
                    _state.emit(
                        SearchState(
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = true,
                            localFailed = true,
                        )
                    )
                    return@launch
                }
                clearCompletedRequest()
                _state.emit(
                    if (shouldPreserveVisibleResults && previousResultScope == currentScope) {
                        _state.value.copy(
                            loading = false,
                            serverFailed = true,
                            localFailed = true,
                        )
                    } else {
                        SearchState(
                            loading = false,
                            query = query,
                            scope = scope,
                            serverFailed = true,
                            localFailed = true,
                        )
                    }
                )
            }
        }
    }

    fun onAction(action: SearchAction) {
        when (action) {
            is SearchAction.UpdateQuery -> {
                if (action.query == _state.value.query) return
                currentJob?.cancel()
                catalogGuard.invalidate()
                clearCompletedRequest()
                savedStateHandle[SEARCH_QUERY_KEY] = action.query
                _state.value =
                    _state.value.copy(
                        query = action.query,
                        loading = false,
                        serverFailed = false,
                        localFailed = false,
                    )
            }
            is SearchAction.Search -> {
                val current = _state.value
                if (current.loading && current.query == action.query) {
                    return
                }
                search(query = action.query, scope = current.scope)
            }
            is SearchAction.ChangeScope -> {
                if (libraryId != null || action.scope == _state.value.scope) return
                currentJob?.cancel()
                catalogGuard.invalidate()
                clearCompletedRequest()
                savedStateHandle[SEARCH_SCOPE_KEY] = action.scope.name
                _state.value =
                    _state.value.copy(
                        scope = action.scope,
                        results = emptyList(),
                        loading = _state.value.query.isNotBlank(),
                        serverFailed = false,
                        localFailed = false,
                    )
                if (_state.value.query.isNotBlank()) {
                    search(query = _state.value.query, scope = action.scope)
                }
            }
            SearchAction.Retry ->
                search(query = _state.value.query, scope = _state.value.scope, force = true)
            SearchAction.RefreshVisibleResults ->
                if (_state.value.query.isNotBlank()) {
                    search(
                        query = _state.value.query,
                        scope = _state.value.scope,
                        force = true,
                        preserveVisibleResults = true,
                    )
                }
            else -> Unit
        }
    }

    private fun clearCompletedRequest() {
        completedRequest = null
        completedScope = null
        completedScopeResolved = false
    }

    private companion object {
        const val SEARCH_QUERY_KEY = "search_query"
        const val SEARCH_SCOPE_KEY = "search_scope"
        const val SEARCH_ROUTE_SCOPE_KEY = "initialScope"
    }
}
