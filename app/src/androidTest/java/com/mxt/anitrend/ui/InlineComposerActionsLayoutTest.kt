@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.composer.ComposerContext
import com.mxt.anitrend.ui.composer.MarkdownComposer
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import com.mxt.anitrend.widget.installComposeContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InlineComposerActionsLayoutTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun narrowInlinePostKeepsItsCompleteLabel() = withSystemFont(1f) {
        assertReachablePost(LayoutDirection.Ltr)
    }

    @Test
    fun actualLargeTextKeepsInlinePostSeparateFromTools() = withSystemFont(2f) {
        assertReachablePost(LayoutDirection.Ltr)
    }

    @Test
    fun actualLargeRtlTextKeepsInlinePostSeparateFromTools() = withSystemFont(2f) {
        assertReachablePost(LayoutDirection.Rtl)
    }

    private fun assertReachablePost(direction: LayoutDirection) {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var host: ProgressLayoutTestActivity
            scenario.onActivity { host = it }
            val markwon = createPreviewMarkwon(host)
            host.installComposeContent {
                AniTrendTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        // The real 360dp Comment host has 16dp horizontal outer padding.
                        Box(Modifier.width(360.dp).padding(horizontal = 16.dp)) {
                            MarkdownComposer(
                                value = TextFieldValue("Unsubmitted comment"),
                                onValueChange = {},
                                markwon = markwon,
                                context = ComposerContext(heading = "Comment"),
                                onPickGif = {},
                                onSubmit = {},
                                onExpand = {},
                                inline = true,
                            )
                        }
                    }
                }
            }
            val label = context.getString(R.string.composer_post)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals("The inline submit word must not fracture between formatting controls", 1, layout.lineCount)
            assertTrue(
                "Every inline submit glyph must fit within the laid-out label",
                layout.getLineLeft(0) >= -1f && layout.getLineRight(0) <= layout.size.width + 1f,
            )
            assertFalse("The inline submit label must not be ellipsized", layout.isLineEllipsized(0))
            assertFalse("The inline submit label must not be clipped vertically", layout.didOverflowHeight)

            val post = compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val minimumTarget = 48f * host.resources.displayMetrics.density - 1f
            assertTrue("Post must retain a 48dp target", post.width >= minimumTarget && post.height >= minimumTarget)
            listOf(
                R.string.action_composer_format_bold,
                R.string.action_composer_format_italic,
                R.string.composer_add_link_description,
                R.string.action_attach,
                R.string.composer_more_actions_description,
            ).forEach { description ->
                val tool = compose.onNodeWithContentDescription(context.getString(description))
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue("Each formatting action must retain a 48dp target", tool.width >= minimumTarget && tool.height >= minimumTarget)
                assertFalse("Post must not overlap a formatting target", post.overlaps(tool))
            }
        }
    }

    private fun withSystemFont(scale: Float, block: () -> Unit) {
        val original = shell("settings get system font_scale")
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use {
            try {
                shell("settings put system font_scale $scale")
                compose.waitUntil(10_000L) { context.resources.configuration.fontScale == scale }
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
