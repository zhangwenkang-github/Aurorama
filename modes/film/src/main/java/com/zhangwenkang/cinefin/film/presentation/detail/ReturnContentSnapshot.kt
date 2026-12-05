package com.zhangwenkang.cinefin.film.presentation.detail

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local rows used only while a recreated Paging collector is rehydrating.
 *
 * The owning ViewModel clears this on route or identity changes; it never survives a cold process.
 */
class ReturnContentSnapshot<T>(private val maxItems: Int = 500) {
    private val mutableItems = MutableStateFlow<List<T>>(emptyList())
    val items = mutableItems.asStateFlow()

    fun remember(renderedItems: List<T>) {
        if (renderedItems.isEmpty()) return
        mutableItems.value = renderedItems.take(maxItems).toList()
    }

    fun clear() {
        mutableItems.value = emptyList()
    }
}
