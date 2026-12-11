package com.zhangwenkang.cinefin.presentation.video

import com.zhangwenkang.cinefin.film.presentation.library.FamilyVideoPage
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemCountQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemsPageQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadOutcome
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadPort
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import java.util.UUID
import org.jellyfin.sdk.model.api.BaseItemKind

private val familyVideoTypes = listOf(BaseItemKind.VIDEO)

internal data class FamilyVideoWindow(val page: FamilyVideoPage, val items: List<FindroidItem>)

internal suspend fun readFamilyVideoWindow(
    catalog: CatalogReadPort,
    scope: CatalogScope,
    libraryId: UUID,
    requestedPage: Int,
): FamilyVideoWindow {
    val count =
        catalog.itemCount(
            CatalogItemCountQuery(scope, libraryId, familyVideoTypes, recursive = true)
        ) as? CatalogReadOutcome.Available ?: throw CatalogIdentityChangedException()
    if (count.snapshot.scope != scope) throw CatalogIdentityChangedException()
    val page = FamilyVideoPage.resolve(requestedPage, count.snapshot.value)
    val rows =
        catalog.itemsPage(
            CatalogItemsPageQuery(
                frozenScope = scope,
                parentId = libraryId,
                includeTypes = familyVideoTypes,
                recursive = true,
                sortBy = SortBy.DATE_ADDED,
                sortOrder = SortOrder.DESCENDING,
                startIndex = page.startIndex,
                limit = FamilyVideoPage.Size,
                filters = null,
                genres = null,
                studios = null,
            )
        ) as? CatalogReadOutcome.Available ?: throw CatalogIdentityChangedException()
    if (
        rows.snapshot.scope != scope ||
            rows.snapshot.contentGeneration != count.snapshot.contentGeneration
    ) {
        throw ContentGenerationChangedException()
    }
    return FamilyVideoWindow(page, rows.snapshot.value.distinctBy { it.id })
}
