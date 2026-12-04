package com.zhangwenkang.cinefin.models

import com.zhangwenkang.cinefin.repository.JellyfinRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.model.api.BaseItemDto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinVideoPermissionMappingTest {
    private val repository =
        mockk<JellyfinRepository> { every { getBaseUrl() } returns "https://example.test" }

    @Test
    fun `剧集保留条目删除权限并对旧缓存缺失字段隐藏`() {
        assertTrue(dto("Series", ",\"CanDelete\":true").toFindroidShow(repository).canDelete)
        assertFalse(dto("Series", ",\"CanDelete\":false").toFindroidShow(repository).canDelete)
        assertFalse(dto("Series", "").toFindroidShow(repository).canDelete)
    }

    @Test
    fun `季保留条目删除权限并对旧缓存缺失字段隐藏`() {
        assertTrue(dto("Season", ",\"CanDelete\":true").toFindroidSeason(repository).canDelete)
        assertFalse(dto("Season", ",\"CanDelete\":false").toFindroidSeason(repository).canDelete)
        assertFalse(dto("Season", "").toFindroidSeason(repository).canDelete)
    }

    private fun dto(type: String, permissionField: String): BaseItemDto =
        Json.decodeFromString(
            """
            {
              "Id":"a2b8ef33-c837-4632-8517-b72b68844193",
              "Name":"Fixture",
              "Type":"$type",
              "SeriesId":"0f99231e-45de-4449-8d29-c489a74fec85"
              $permissionField
            }
            """
                .trimIndent()
        )
}
