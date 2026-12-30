@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import android.content.Context
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.base.custom.view.text.RichMarkdownTextView
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.ui.media.RankingsGrid
import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RankingsGridLargeTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val rankings = listOf(
        MediaRank(rank = 21, type = KeyUtil.RATED, format = KeyUtil.NOVEL, context = "highest rated all time", isAllTime = true),
        MediaRank(rank = 9, type = KeyUtil.POPULAR, format = KeyUtil.NOVEL, context = "most popular all time", isAllTime = true),
    )

    @Test
    fun defaultCaptionsKeepCompleteWords() = withSystemFont(1f) {
        assertWholeRankWords(LayoutDirection.Ltr)
    }

    @Test
    fun actualLargeTextKeepsCompleteRankingWords() = withSystemFont(2f) {
        assertWholeRankWords(LayoutDirection.Ltr)
    }

    @Test
    fun actualLargeRtlTextKeepsCompleteRankingWords() = withSystemFont(2f) {
        assertWholeRankWords(LayoutDirection.Rtl)
    }

    private fun assertWholeRankWords(direction: LayoutDirection) {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var host: ProgressLayoutTestActivity
            scenario.onActivity { host = it }
            val markwon = createPreviewMarkwon(host)
            host.installComposeContent {
                AniTrendTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Box(Modifier.width(328.dp).fillMaxHeight()) {
                            RankingsGrid(
                                rankings = rankings,
                                markwon = markwon,
                                onRankClick = {},
                                onRankLongClick = {},
                            )
                        }
                    }
                }
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithTag("rank-row-card").fetchSemanticsNodes().size == rankings.size
            }
            scenario.onActivity {
                host.window.decorView.layoutDirection =
                    if (direction == LayoutDirection.Rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
            compose.waitForIdle()
            scenario.onActivity {
                val captions = buildList {
                    fun visit(view: View) {
                        if (view is RichMarkdownTextView) add(view)
                        if (view is ViewGroup) {
                            for (index in 0 until view.childCount) visit(view.getChildAt(index))
                        }
                    }
                    visit(host.window.decorView)
                }
                check(captions.size == rankings.size) { "The complete ranking fixture must be laid out before inspecting words" }
                captions.forEach { caption ->
                    val text = caption.text.toString()
                    val layout = caption.layout
                    assertNotNull("Ranking caption must have an actual native text layout", layout)
                    for (line in 0 until layout.lineCount) {
                        assertEquals("A complete ranking caption must not be ellipsized", 0, layout.getEllipsisCount(line))
                        val end = layout.getLineEnd(line)
                        val breaksInsideWord = end > 0 &&
                            end < text.length &&
                            text[end - 1].isLetterOrDigit() &&
                            text[end].isLetterOrDigit()
                        assertFalse("Ranking word fractures at line $line in '$text': '${text.take(end)}'", breaksInsideWord)
                    }
                }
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
