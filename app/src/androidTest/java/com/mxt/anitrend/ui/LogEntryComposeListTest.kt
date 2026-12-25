package com.mxt.anitrend.ui

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.model.entity.log.LogEntry
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.logging.LogEntryList
import com.mxt.anitrend.ui.logging.LOG_ENTRY_ROW_TAG
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LogEntryComposeListTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun composeLogRowsRenderReversedOrder() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val entries = listOf(
                LogEntry(date = "2026-01-01", time = "00:00:00.000", level = LogEntry.Level.ERROR, message = "first error"),
                LogEntry(date = "2026-01-01", time = "00:00:01.000", level = LogEntry.Level.INFO, message = "first info"),
            )
            val state = androidx.compose.runtime.mutableStateOf(entries)
            runOnUiThread {
                hostActivity.setContentView(
                    androidx.compose.ui.platform.ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(
                            androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
                        )
                        setContent {
                            AniTrendTheme {
                                LogEntryList(entries = state.value)
                            }
                        }
                    },
                )
            }
            waitForIdle()

            assertEquals(listOf("first info", "first error"), visibleLogMessages())
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun composeLogRowsRenderAndTrackStateUpdates() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val entries = listOf(
                LogEntry(date = "2026-01-01", time = "00:00:00.000", level = LogEntry.Level.ERROR, message = "first error"),
                LogEntry(date = "2026-01-01", time = "00:00:01.000", level = LogEntry.Level.INFO, message = "first info"),
            )
            val replacement = listOf(
                LogEntry(date = "2026-01-01", time = "00:00:02.000", level = LogEntry.Level.WARNING, message = "replacement warning"),
            )
            val state = androidx.compose.runtime.mutableStateOf(entries)
            runOnUiThread {
                hostActivity.setContentView(
                    androidx.compose.ui.platform.ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(
                            androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
                        )
                        setContent {
                            AniTrendTheme {
                                LogEntryList(entries = state.value)
                            }
                        }
                    },
                )
            }
            waitForIdle()

            onNodeWithText("first error").assertIsDisplayed()
            onNodeWithText("first info").assertIsDisplayed()
            assertEquals(2, onAllNodesWithTag(LOG_ENTRY_ROW_TAG).fetchSemanticsNodes().size)
            assertEquals(listOf("first info", "first error"), visibleLogMessages())

            runOnUiThread { state.value = replacement }
            waitForIdle()

            onNodeWithText("replacement warning").assertIsDisplayed()
            assertEquals(1, onAllNodesWithTag(LOG_ENTRY_ROW_TAG).fetchSemanticsNodes().size)
            assertEquals(replacement, state.value)
        }
    }

    private fun SemanticsNodeInteractionsProvider.visibleLogMessages(): List<String> = onAllNodesWithTag(LOG_ENTRY_ROW_TAG, useUnmergedTree = true)
        .fetchSemanticsNodes()
        .sortedBy { it.boundsInRoot.top }
        .map { row -> row.rowTexts().last() }

    private fun SemanticsNode.rowTexts(): List<String> = buildList {
        config.getOrNull(SemanticsProperties.Text)
            ?.let { text -> add(text.joinToString(separator = "") { it.text }) }
        children.forEach { child -> addAll(child.rowTexts()) }
    }
}
