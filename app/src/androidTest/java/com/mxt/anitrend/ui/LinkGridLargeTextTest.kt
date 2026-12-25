@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.model.entity.anilist.ExternalLink
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.LinkGrid
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import com.mxt.anitrend.widget.installComposeContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LinkGridLargeTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun repeatedSiteAndDestinationStayReadableAtLargeText() = withLargeText {
        assertReadableLink(LayoutDirection.Ltr)
    }

    @Test
    fun repeatedSiteAndDestinationStayReadableAtLargeRtlText() = withLargeText {
        assertReadableLink(LayoutDirection.Rtl)
    }

    private fun assertReadableLink(direction: LayoutDirection) {
        val destination = "https://example.com/series/naruto-dubbed"
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var host: ProgressLayoutTestActivity
            scenario.onActivity { host = it }
            host.installComposeContent {
                AniTrendTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Box(Modifier.width(328.dp)) {
                            LinkGrid(
                                links = listOf(
                                    ExternalLink(url = destination, site = "Official Site"),
                                    ExternalLink(url = "https://example.com/series/naruto-subbed", site = "Official Site"),
                                ),
                                onLinkClick = {},
                                onLinkLongClick = {},
                            )
                        }
                    }
                }
            }
            val label = compose.onAllNodesWithText("Official Site", useUnmergedTree = true)[0].assertIsDisplayed()
            val labelLayouts = mutableListOf<TextLayoutResult>()
            label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(labelLayouts) }
            val labelLayout = labelLayouts.single()
            assertEquals("The service name must retain its complete single-line label", 1, labelLayout.lineCount)
            assertFalse("The service name must not be ellipsized", labelLayout.isLineEllipsized(0))
            assertEquals("The complete service name must be laid out", "Official Site".length, labelLayout.getLineEnd(0))
            assertTrue(
                "Every service-name glyph must fit in its text bounds",
                labelLayout.getLineLeft(0) >= -1f && labelLayout.getLineRight(0) <= labelLayout.size.width + 1f,
            )
            assertFalse("The service name must not be clipped vertically", labelLayout.didOverflowHeight)

            val url = compose.onNodeWithText(destination, useUnmergedTree = true).assertIsDisplayed()
            val urlLayouts = mutableListOf<TextLayoutResult>()
            url.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(urlLayouts) }
            val urlLayout = urlLayouts.single()
            assertEquals("The complete destination must be laid out", destination.length, urlLayout.getLineEnd(urlLayout.lineCount - 1))
            assertFalse("The destination must not be clipped", urlLayout.didOverflowWidth || urlLayout.didOverflowHeight)
        }
    }

    private fun withLargeText(block: () -> Unit) {
        val original = shell("settings get system font_scale")
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use {
            try {
                shell("settings put system font_scale 2.0")
                compose.waitUntil(10_000L) { context.resources.configuration.fontScale == 2f }
                block()
            } finally {
                if (original == "null") shell("settings delete system font_scale") else shell("settings put system font_scale $original")
                compose.waitUntil(10_000L) { context.resources.configuration.fontScale == (original.toFloatOrNull() ?: 1f) }
            }
        }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText().trim() }
}
