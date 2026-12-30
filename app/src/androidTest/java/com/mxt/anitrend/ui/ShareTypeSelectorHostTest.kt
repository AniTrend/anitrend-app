@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.index.MainActivity
import kotlin.time.Duration.Companion.minutes
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShareTypeSelectorHostTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun eachShareTypeChipDisplaysAndUpdatesItsSelectedState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)

        runAndroidComposeUiTest<MainActivity>(testTimeout = 3.minutes) {
            val mainActivity = requireNotNull(activity)
            val shareTypes = mainActivity.resources.getStringArray(R.array.post_share_types).toList()
            val shareIntent =
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "https://example.com")

            val launchIntent = Intent(mainActivity.intent)
            try {
                runOnUiThread {
                    mainActivity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply {
                        isAccessible = true
                    }.invoke(mainActivity, shareIntent)
                }
                waitForIdle()

                var selectedIndex = KeyUtil.PLAIN_TYPE
                onNodeWithText(shareTypes[selectedIndex]).assertIsDisplayed().assertIsSelected()

                for (index in shareTypes.indices) {
                    if (index == selectedIndex) continue

                    val selectedLabel = shareTypes[selectedIndex]
                    val nextLabel = shareTypes[index]
                    val horizontalSelector =
                        SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and
                            hasAnyDescendant(hasText(selectedLabel))

                    onNode(horizontalSelector, useUnmergedTree = true)
                        .performScrollToNode(hasText(nextLabel))
                    onNodeWithText(nextLabel)
                        .assertIsDisplayed()
                        .assertIsNotSelected()
                        .performClick()
                    waitForIdle()
                    onNodeWithText(nextLabel).assertIsSelected()
                    selectedIndex = index
                }
            } finally {
                runOnUiThread { mainActivity.intent = launchIntent }
            }
        }
    }
}
