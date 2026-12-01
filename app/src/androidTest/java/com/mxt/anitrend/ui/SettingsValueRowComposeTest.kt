@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import androidx.core.content.edit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4

import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.settings.SettingsSingleChoiceRow
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import com.mxt.anitrend.widget.installComposeContent

import kotlin.time.Duration.Companion.minutes

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsValueRowComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun selectedThemeCommitsAndSurvivesLeavingTheSettingsDestination() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val settings = Settings(context)
        settings.theme = KeyUtil.THEME_LIGHT
        settings.userLanguage = "en"
        val listViewStyleValues = context.resources.getStringArray(R.array.pref_selected_list_view_style_values)
        val selectedListViewStyle = listViewStyleValues.first()
        settings.edit {
            putString(context.getString(R.string.pref_key_list_view_style), selectedListViewStyle)
        }

        runAndroidComposeUiTest<MainActivity>(testTimeout = 3.minutes) {
            val mainActivity = requireNotNull(activity)
            val navHost = mainActivity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
            val navController = navHost.navController
            val themeValues = mainActivity.resources.getStringArray(R.array.pref_selected_theme_values)
            val themeTitles = mainActivity.resources.getStringArray(R.array.pref_selected_theme_titles)
            val lightLabel = themeTitles[themeValues.indexOf(KeyUtil.THEME_LIGHT)]
            val darkLabel = themeTitles[themeValues.indexOf(KeyUtil.THEME_DARK)]
            val title = mainActivity.getString(R.string.pref_title_app_theme)
            val lightDescription = mainActivity.getString(R.string.settings_choice_content_description, title, lightLabel)
            val darkDescription = mainActivity.getString(R.string.settings_choice_content_description, title, darkLabel)
            val languageValues = mainActivity.resources.getStringArray(R.array.pref_selected_language_values)
            val languageTitles = mainActivity.resources.getStringArray(R.array.pref_selected_language_titles)
            val languageLabel = languageTitles[languageValues.indexOf(settings.userLanguage)]
            val languageTitle = mainActivity.getString(R.string.pref_title_language)
            val languageSummary = mainActivity.getString(R.string.pref_title_language_summary)
            val listViewStyleTitles = mainActivity.resources.getStringArray(R.array.pref_selected_list_view_style_titles)
            val listViewStyleLabel = listViewStyleTitles[listViewStyleValues.indexOf(selectedListViewStyle)]
            val listViewStyleTitle = mainActivity.getString(R.string.pref_title_list_view_style)

            runOnUiThread { navController.navigate(R.id.appearanceSettingsFragment) }
            waitForIdle()

            val valueRows = onAllNodesWithTag("settings-value-row")
            valueRows.assertCountEquals(3)
            valueRows[0].assertHeightIsEqualTo(56.dp)
            valueRows[1].assertHeightIsEqualTo(74.dp)
            valueRows[2].assertHeightIsEqualTo(56.dp)
            onAllNodesWithTag("settings-value-row-value", useUnmergedTree = true).assertCountEquals(3)
            onAllNodesWithTag("settings-value-row-chevron", useUnmergedTree = true).assertCountEquals(3)
            for (label in listOf(languageTitle, languageSummary, languageLabel, listViewStyleTitle, listViewStyleLabel)) {
                onNodeWithText(label, useUnmergedTree = true)
                    .performScrollTo()
                    .assertIsDisplayed()
            }

            onNodeWithContentDescription(lightDescription)
                .assertIsDisplayed()
                .assertIsEnabled()
                .assertHasClickAction()
                .performClick()
            onNodeWithText(mainActivity.getString(R.string.Cancel)).assertIsDisplayed().performClick()
            waitForIdle()
            assertEquals(KeyUtil.THEME_LIGHT, settings.theme)

            onNodeWithContentDescription(lightDescription).performClick()
            onNodeWithText(darkLabel).assertIsDisplayed().performClick()
            waitForIdle()
            assertEquals(KeyUtil.THEME_DARK, settings.theme)

            runOnUiThread { navController.navigate(R.id.settingsHubFragment) }
            waitForIdle()
            runOnUiThread { navController.popBackStack() }
            waitForIdle()
            onNodeWithContentDescription(darkDescription).assertIsDisplayed()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun longSelectedValueKeepsChoiceLabelReadableAndDialogReachableAtLargeRtlTextScale() {
        val title = "List View Style"
        val summary = "Choose how media appears in lists."
        val value = "Compact (double-column layout)"
        val description = "$title, currently $value"

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            requireNotNull(activity).installComposeContent {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density = density.density, fontScale = 2f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    AniTrendTheme(theme = "light") {
                        Box(Modifier.width(360.dp).padding(horizontal = 16.dp)) {
                            SettingsSingleChoiceRow(
                                title = title,
                                summary = summary,
                                value = value,
                                options = listOf(value, "Grid"),
                                selectedIndex = 0,
                                enabled = true,
                                contentDescription = description,
                                onSelected = {},
                            )
                        }
                    }
                }
            }
            waitForIdle()

            onNodeWithText(title, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText(summary, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText(value, useUnmergedTree = true).assertIsDisplayed()

            for (text in listOf(title, summary, value)) {
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(text, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getTextLayoutResult ->
                        getTextLayoutResult(layouts)
                    }
                val textLayout = layouts.single()
                for (line in 0 until textLayout.lineCount) {
                    val lineText =
                        text.substring(
                            textLayout.getLineStart(line),
                            textLayout.getLineEnd(line, visibleEnd = true),
                        )
                    val visibleCharacters = lineText.count { !it.isWhitespace() }
                    assertTrue(
                        "large-text setting text should not wrap into single-character lines: $text",
                        visibleCharacters > 1,
                    )
                }
            }

            onNodeWithContentDescription(description)
                .assertIsDisplayed()
                .assertIsEnabled()
                .assertHasClickAction()
                .performClick()
            onNodeWithText("Grid").assertIsDisplayed()
        }
    }
}
