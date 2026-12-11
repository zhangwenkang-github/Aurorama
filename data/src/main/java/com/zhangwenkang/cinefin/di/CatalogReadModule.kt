package com.zhangwenkang.cinefin.di

import com.zhangwenkang.cinefin.identity.IdentityReadPort
import com.zhangwenkang.cinefin.identity.IdentitySnapshot
import com.zhangwenkang.cinefin.identity.IdentityStateStatus
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.repository.JellyfinRepositoryImpl
import com.zhangwenkang.cinefin.repository.JellyfinRepositoryOfflineImpl
import com.zhangwenkang.cinefin.repository.catalog.CatalogHomeData
import com.zhangwenkang.cinefin.repository.catalog.CatalogHomeQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemCountQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemsPageQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogLibrariesQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogMovieQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogPrincipalContext
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadOutcome
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadPort
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import com.zhangwenkang.cinefin.repository.catalog.CatalogSearchQuery
import com.zhangwenkang.cinefin.repository.readCachedBrowsePage
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import kotlinx.coroutines.CancellationException

@Module
@InstallIn(SingletonComponent::class)
object CatalogReadModule {
    @Provides
    fun provideCatalogReadPort(
        online: JellyfinRepositoryImpl,
        offline: JellyfinRepositoryOfflineImpl,
        identityReadPort: IdentityReadPort,
    ): CatalogReadPort = dynamicCatalogReadPort(online, offline, identityReadPort)

    internal fun dynamicCatalogReadPort(
        online: CatalogReadPort,
        offline: CatalogReadPort,
        identityReadPort: IdentityReadPort,
    ): CatalogReadPort =
        DynamicCatalogReadPort(
            online = online,
            offline = offline,
            identityReadPort = identityReadPort,
        )
}

private class DynamicCatalogReadPort(
    private val online: CatalogReadPort,
    private val offline: CatalogReadPort,
    private val identityReadPort: IdentityReadPort,
) : CatalogReadPort {
    override suspend fun currentScope(): CatalogScope? = resolveCurrent()?.scope

    override suspend fun search(query: CatalogSearchQuery): CatalogReadOutcome<List<FindroidItem>> {
        val before = resolveCurrent() ?: return CatalogReadOutcome.IdentityUnavailable
        if (query.frozenScope != before.scope) {
            return CatalogReadOutcome.IdentityUnavailable
        }
        val outcome = before.port.search(query)
        val after = resolveCurrent() ?: return CatalogReadOutcome.IdentityUnavailable
        if (after.scope != before.scope) {
            return CatalogReadOutcome.IdentityUnavailable
        }
        return when (outcome) {
            CatalogReadOutcome.IdentityUnavailable -> CatalogReadOutcome.IdentityUnavailable
            is CatalogReadOutcome.Available ->
                if (outcome.snapshot.scope == before.scope) {
                    outcome
                } else {
                    CatalogReadOutcome.IdentityUnavailable
                }
        }
    }

    override suspend fun home(query: CatalogHomeQuery): CatalogReadOutcome<CatalogHomeData> =
        readFrozen(query.frozenScope) { port -> port.home(query) }

    override suspend fun cachedHome(query: CatalogHomeQuery) = readCachedBrowsePage {
        home(query.copy(forceRefresh = false))
    }

    override suspend fun cachedLibraries(query: CatalogLibrariesQuery) = readCachedBrowsePage {
        libraries(query.copy(forceRefresh = false))
    }

    override suspend fun libraries(
        query: CatalogLibrariesQuery
    ): CatalogReadOutcome<List<FindroidCollection>> =
        readFrozen(query.frozenScope) { port -> port.libraries(query) }

    override suspend fun itemsPage(
        query: CatalogItemsPageQuery
    ): CatalogReadOutcome<List<FindroidItem>> =
        readFrozen(query.frozenScope) { port -> port.itemsPage(query) }

    override suspend fun itemCount(query: CatalogItemCountQuery): CatalogReadOutcome<Int> =
        readFrozen(query.frozenScope) { port -> port.itemCount(query) }

    override suspend fun movie(query: CatalogMovieQuery): CatalogReadOutcome<FindroidMovie> =
        readFrozen(query.frozenScope) { port -> port.movie(query) }

    private suspend fun <T> readFrozen(
        frozenScope: CatalogScope,
        read: suspend (CatalogReadPort) -> CatalogReadOutcome<T>,
    ): CatalogReadOutcome<T> {
        val before = resolveCurrent() ?: return CatalogReadOutcome.IdentityUnavailable
        if (frozenScope != before.scope) return CatalogReadOutcome.IdentityUnavailable
        val outcome = read(before.port)
        val after = resolveCurrent() ?: return CatalogReadOutcome.IdentityUnavailable
        if (after.scope != before.scope) return CatalogReadOutcome.IdentityUnavailable
        return when (outcome) {
            CatalogReadOutcome.IdentityUnavailable -> CatalogReadOutcome.IdentityUnavailable
            is CatalogReadOutcome.Available ->
                if (outcome.snapshot.scope == before.scope) {
                    outcome
                } else {
                    CatalogReadOutcome.IdentityUnavailable
                }
        }
    }

    private suspend fun resolveCurrent(): Resolution? {
        val before = canonicalSnapshot() ?: return null
        val port = if (before.selection.offlineMode) offline else online
        val scope =
            try {
                port.currentScope()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            } ?: return null
        val after = canonicalSnapshot() ?: return null
        if (before != after || !scope.matches(before)) return null
        return Resolution(scope = scope, port = port)
    }

    private suspend fun canonicalSnapshot(): IdentitySnapshot? {
        val snapshot =
            try {
                identityReadPort.current()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return null
            }
        return snapshot.takeIf {
            val selection = snapshot.selection
            snapshot.status == IdentityStateStatus.READY &&
                snapshot.identityGeneration > 0L &&
                !selection.serverId.isNullOrBlank() &&
                selection.userId?.let { value ->
                    runCatching { UUID.fromString(value) }.isSuccess
                } == true &&
                selection.addressId?.let { value ->
                    runCatching { UUID.fromString(value) }.isSuccess
                } == true
        }
    }

    private fun CatalogScope.matches(snapshot: IdentitySnapshot): Boolean {
        val selection = snapshot.selection
        val expectedContext =
            if (selection.offlineMode) {
                CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT
            } else {
                CatalogPrincipalContext.ONLINE_ACCOUNT
            }
        return identityGeneration == snapshot.identityGeneration &&
            principalContext == expectedContext &&
            origin.serverId == selection.serverId &&
            origin.userId.toString() == selection.userId
    }

    private data class Resolution(val scope: CatalogScope, val port: CatalogReadPort)
}
