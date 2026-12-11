package com.zhangwenkang.cinefin.repository

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext

/** A composite catalog read applies the same policy to every DTO list in that page. */
internal class BrowsePageRead(val cacheOnly: Boolean) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<BrowsePageRead>
}

internal class BrowseSnapshotMissing : Exception()

/** Reads existing identity-validated metadata without starting or scheduling a network fetch. */
suspend fun <T> readCachedBrowsePage(read: suspend () -> T): T? =
    try {
        withContext(BrowsePageRead(cacheOnly = true)) { read() }
    } catch (_: BrowseSnapshotMissing) {
        null
    }

/** Revalidates just the requested page keys, keeping their snapshots available on failure. */
suspend fun <T> refreshBrowsePage(read: suspend () -> T): T =
    withContext(BrowsePageRead(cacheOnly = false)) { read() }
