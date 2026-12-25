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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.ui.chart.ChartDatum
import com.mxt.anitrend.ui.chart.ValueDonutChart
import com.mxt.anitrend.ui.chart.ValueRingChart
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import com.mxt.anitrend.widget.installComposeContent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ValueChartLargeTextTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val data = listOf(
        ChartDatum("completed", "Completed", 578200f, "578.2 K"),
        ChartDatum("planning", "Planning", 25000f, "25 K"),
    )

    @Test
    fun mediaDonutKeepsSelectedValuesOutsideRingAtLargeText() = withSystemFont(2f) {
        assertSelectedValues(LayoutDirection.Ltr, ring = false)
    }

    @Test
    fun mediaDonutKeepsSelectedValuesOutsideRingAtLargeRtlText() = withSystemFont(2f) {
        assertSelectedValues(LayoutDirection.Rtl, ring = false)
    }

    @Test
    fun profileRingKeepsSelectedValuesOutsideRingAtLargeText() = withSystemFont(2f) {
        assertSelectedValues(LayoutDirection.Ltr, ring = true)
    }

    @Test
    fun profileRingKeepsSelectedValuesOutsideRingAtLargeRtlText() = withSystemFont(2f) {
        assertSelectedValues(LayoutDirection.Rtl, ring = true)
    }

    private fun assertSelectedValues(direction: LayoutDirection, ring: Boolean) {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var host: ProgressLayoutTestActivity
            scenario.onActivity { host = it }
            host.installComposeContent {
                AniTrendTheme {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        Box(Modifier.width(328.dp)) {
                            if (ring) ValueRingChart(data) else ValueDonutChart(data)
                        }
                    }
                }
            }
            val summary = data.joinToString("; ") { "${it.label}: ${it.formattedValue} (${it.value})" }
            val chart = compose.onNodeWithContentDescription(summary).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            fun assertSelectedText(text: String) {
                val node = compose.onAllNodesWithText(text, useUnmergedTree = true)[0].assertIsDisplayed()
                val bounds = node.fetchSemanticsNode().boundsInRoot
                val layouts = mutableListOf<TextLayoutResult>()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertFalse("Selected text must not overlap the chart", bounds.overlaps(chart))
                assertFalse(
                    "Selected '$text' must not overflow horizontally: size=${layout.size}, " +
                        "bounds=$bounds, constraints=${layout.layoutInput.constraints}, " +
                        "lines=${(0 until layout.lineCount).map { layout.getLineLeft(it) to layout.getLineRight(it) }}",
                    layout.didOverflowWidth,
                )
                assertFalse("Selected text must not overflow vertically", layout.didOverflowHeight)
                assertTrue("Selected text must not be ellipsized", (0 until layout.lineCount).none(layout::isLineEllipsized))
            }
            assertSelectedText("Completed")
            assertSelectedText("578.2 K")
            compose.onNode(hasText("Planning") and hasClickAction()).performClick()
            assertSelectedText("Planning")
            assertSelectedText("25 K")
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
