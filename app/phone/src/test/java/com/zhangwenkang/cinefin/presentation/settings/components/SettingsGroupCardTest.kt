package com.zhangwenkang.cinefin.presentation.settings.components

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.settings.R
import com.zhangwenkang.cinefin.settings.domain.models.Preference
import com.zhangwenkang.cinefin.settings.presentation.models.PreferenceGroup
import com.zhangwenkang.cinefin.settings.presentation.models.PreferenceSelect
import com.zhangwenkang.cinefin.settings.presentation.settings.SettingsAction
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "en-w393dp-h873dp")
class SettingsGroupCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `changing subtitle language refreshes the row with the new priority`() {
        var firstPreferredLanguage: String? = "zh-Hant"
        val shownLanguage = mutableStateOf(firstPreferredLanguage)
        compose.setContent {
            CinefinTheme {
                SettingsGroupCard(
                    group =
                        PreferenceGroup(
                            preferences =
                                listOf(
                                    PreferenceSelect(
                                        nameStringResource =
                                            R.string.settings_preferred_subtitle_language,
                                        backendPreference = Preference("subtitle", null),
                                        options = R.array.languages,
                                        optionValues = R.array.languages_values,
                                        value = shownLanguage.value,
                                        onUpdate = { firstPreferredLanguage = it },
                                    )
                                )
                        ),
                    onAction = { action ->
                        if (action is SettingsAction.OnUpdate) {
                            shownLanguage.value = firstPreferredLanguage
                        }
                    },
                )
            }
        }

        compose.onNodeWithText("Chinese (Traditional)").assertIsDisplayed().performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("jpn")
        compose.onNodeWithText("Japanese").performClick()
        compose.onNodeWithText("Japanese").assertIsDisplayed()
    }
}
