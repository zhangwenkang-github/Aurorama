package com.zhangwenkang.cinefin.presentation.settings

import android.app.Application
import android.content.Context
import com.zhangwenkang.cinefin.language.LanguageMatcher
import com.zhangwenkang.cinefin.settings.R
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * W74 U7：设置页「首选语言」读数由优先级列表派生（不再直读遗留单值键）。
 *
 * 候选值域取自 `R.array.languages_values` 的同一批取值（ISO 639-2 与 BCP-47 混合）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LanguagePreferenceDisplayTest {

    private val optionValues =
        listOf("chi", "zh-Hans", "zh-Hant", "eng", "jpn", "kor", "fre", "ger")

    @Test
    fun `客户端所有可见语言均能通过两个首选项存取并回显`() {
        val resources = RuntimeEnvironment.getApplication().resources
        val values = resources.getStringArray(R.array.languages_values).toList()
        assertEquals(resources.getStringArray(R.array.languages).size, values.size)
        val mismatches = buildList {
            for (defaults in
                listOf(
                    LanguageMatcher.DEFAULT_AUDIO_PRIORITY,
                    LanguageMatcher.DEFAULT_SUBTITLE_PRIORITY,
                )) {
                for (option in values) {
                    val priority = LanguageMatcher.buildPriority(option, defaults)
                    val saved = LanguageMatcher.priorityToString(priority)
                    val restored = LanguageMatcher.parsePriority(saved, defaults)
                    val displayed = LanguageMatcher.optionValueFor(restored.first(), values)
                    if (displayed != option) add("$option -> $saved -> $displayed")
                }
            }
        }
        assertEquals(emptyList<String>(), mismatches)
    }

    @Test
    fun `三字母语言码与二字母轨道语言一致`() {
        assertEquals("aa", LanguageMatcher.normalize("aar"))
        assertEquals("bn", LanguageMatcher.detect("ben", "English"))
        assertEquals("jv", LanguageMatcher.normalize("jav"))
        assertEquals("kv", LanguageMatcher.normalize("kom"))
        assertEquals("kg", LanguageMatcher.normalize("kon"))
        assertEquals("ve", LanguageMatcher.normalize("ven"))
        assertEquals("za", LanguageMatcher.normalize("zha"))
        assertEquals("he", LanguageMatcher.normalize("iw"))
        assertEquals("id", LanguageMatcher.normalize("in"))
        assertEquals("yi", LanguageMatcher.normalize("ji"))
        assertEquals(
            listOf("aa", "en", "ko"),
            LanguageMatcher.parsePriority("aar, AA, eng, kor", emptyList()),
        )
    }

    @Test
    fun `明确码优先且自由文本仍可识别简繁`() {
        assertEquals("sc", LanguageMatcher.detect("SC", "简体中文"))
        assertEquals("zh-Hans", LanguageMatcher.detect(null, "SC"))
        assertEquals("zh-Hans", LanguageMatcher.fromFileName("movie.sc.srt"))
        assertEquals("zh-Hant", LanguageMatcher.detect("chi", "繁日双语"))
        assertEquals("zh-Hans", LanguageMatcher.detect("chi", "简日[CHS-JPN]"))
    }

    @Test
    fun `旧设置中因语言码丢失或误认写坏的两项首选会恢复`() {
        val storage =
            RuntimeEnvironment.getApplication()
                .getSharedPreferences("legacy-language", Context.MODE_PRIVATE)
        storage
            .edit()
            .putString("pref_audio_language", "ben")
            .putString("pref_audio_languages", "en,zh-Hans,zh-Hant,zh,ja")
            .putString("pref_subtitle_language", "aar")
            .putString("pref_subtitle_languages", "zh-Hans,zh-Hant,zh,en")
            .commit()

        val preferences = AppPreferences.fromExistingStorage(storage)
        assertEquals(
            "bn,zh-Hans,zh-Hant,zh,ja,en",
            preferences.getValue(preferences.preferredAudioLanguages),
        )
        assertEquals(
            "aa,zh-Hans,zh-Hant,zh,en",
            preferences.getValue(preferences.preferredSubtitleLanguages),
        )

        preferences.setValue(preferences.preferredSubtitleLanguages, "zh-Hans,zh-Hant,zh,en")
        assertEquals(
            "zh-Hans,zh-Hant,zh,en",
            AppPreferences.fromExistingStorage(storage)
                .getValue(preferences.preferredSubtitleLanguages),
        )
    }

    @Test
    fun `旧单值不会覆盖后来有明确内容的手动选轨列表`() {
        val storage =
            RuntimeEnvironment.getApplication()
                .getSharedPreferences("manual-language", Context.MODE_PRIVATE)
        storage
            .edit()
            .putString("pref_audio_language", "kom")
            .putString("pref_audio_languages", "ja,zh-Hans,zh-Hant,zh,en")
            .putString("pref_subtitle_language", "nob")
            .commit()

        val preferences = AppPreferences.fromExistingStorage(storage)
        assertEquals(
            "ja,zh-Hans,zh-Hant,zh,en",
            preferences.getValue(preferences.preferredAudioLanguages),
        )
        assertEquals(
            "nb,zh-Hans,zh-Hant,zh,en",
            preferences.getValue(preferences.preferredSubtitleLanguages),
        )
    }

    @Test
    fun `归一化标签映射回下拉选项值`() {
        assertEquals("eng", LanguageMatcher.optionValueFor("en", optionValues))
        assertEquals("jpn", LanguageMatcher.optionValueFor("ja", optionValues))
        assertEquals("zh-Hans", LanguageMatcher.optionValueFor("zh-Hans", optionValues))
        assertEquals("zh-Hant", LanguageMatcher.optionValueFor("zh-Hant", optionValues))
        // 泛化中文码归一化后落到 ISO 639-2 的 chi
        assertEquals("chi", LanguageMatcher.optionValueFor("zh", optionValues))
        assertEquals("chi 与归一化 zh 等价", "chi", LanguageMatcher.optionValueFor("chi", optionValues))
    }

    @Test
    fun `无法识别的标签返回 null 让下拉显示未设置`() {
        assertNull(LanguageMatcher.optionValueFor(null, optionValues))
        assertNull(LanguageMatcher.optionValueFor("", optionValues))
        assertNull(LanguageMatcher.optionValueFor("und", optionValues))
        assertNull("候选值域里没有对应项时不猜", LanguageMatcher.optionValueFor("ko", emptyList()))
    }

    @Test
    fun `手动选轨写入优先级列表后读数与实际一致`() {
        // 手动选音轨（英语）→ rememberSelectedLanguage 把它提到 pref_audio_languages 最前面
        val manual = "en,zh-Hans,zh-Hant,zh,ja"
        val head =
            LanguageMatcher.parsePriority(manual, LanguageMatcher.DEFAULT_AUDIO_PRIORITY)
                .firstOrNull()
        assertEquals("en", head)
        assertEquals("设置页应显示 English", "eng", LanguageMatcher.optionValueFor(head, optionValues))

        // 手动选字幕轨（繁体中文）
        val subtitleManual = "zh-Hant,zh-Hans,zh,en"
        val subtitleHead =
            LanguageMatcher.parsePriority(subtitleManual, LanguageMatcher.DEFAULT_SUBTITLE_PRIORITY)
                .firstOrNull()
        assertEquals(
            "设置页应显示 Chinese (Traditional)",
            "zh-Hant",
            LanguageMatcher.optionValueFor(subtitleHead, optionValues),
        )
    }

    @Test
    fun `空列表回落到默认优先级首项`() {
        val head =
            LanguageMatcher.parsePriority(null, LanguageMatcher.DEFAULT_AUDIO_PRIORITY)
                .firstOrNull()
        assertEquals("zh-Hans", head)
        assertEquals("zh-Hans", LanguageMatcher.optionValueFor(head, optionValues))
    }
}
