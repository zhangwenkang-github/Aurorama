package com.zhangwenkang.cinefin.film.presentation.library

data class FamilyVideoPage(val number: Int, val totalPages: Int) {
    val startIndex: Int
        get() = (number - 1) * Size

    companion object {
        const val Size = 12

        fun resolve(requestedPage: Int, totalVideos: Int): FamilyVideoPage {
            val totalPages = ((totalVideos.coerceAtLeast(1) - 1) / Size) + 1
            return FamilyVideoPage(requestedPage.coerceIn(1, totalPages), totalPages)
        }
    }
}
