package com.mxt.anitrend.sheet

import android.os.ParcelFileDescriptor
import android.view.View
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.sheet.BottomSheetMediaFilter
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BottomSheetMediaFilterLayoutTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun defaultSingleChoiceActionsKeepWholeIndependentTargets() {
        withSheet(multiSelect = false) { _, _ -> assertFooter(LayoutDirection.Ltr) }
    }

    @Test
    fun largeSingleChoiceActionsKeepWholeLabelsAndReachableOptions() {
        withLargeText {
            withSheet(multiSelect = false) { _, _ -> assertFooter(LayoutDirection.Ltr) }
        }
    }

    @Test
    fun largeRtlChecklistActionsKeepWholeLabelsAndReachableOptions() {
        withLargeText {
            withSheet(multiSelect = true, direction = LayoutDirection.Rtl) { _, _ ->
                assertFooter(LayoutDirection.Rtl)
            }
        }
    }

    @Test
    fun downwardDragWithinFilterOptionsScrollsWithoutMovingTheNativeSheet() {
        withSheet(multiSelect = false, manyOptions = true) { scenario, sheet ->
            val list = compose.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(12)
            compose.waitForIdle()
            val body = list.fetchSemanticsNode().boundsInRoot
            val before = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("options must be scrolled before the native gesture", before > 0f)
            var originalTop = 0
            scenario.onActivity {
                originalTop = sheet.requireDialog().findViewById<View>(com.google.android.material.R.id.design_bottom_sheet).top
            }
            onView(isAssignableFrom(ComposeView::class.java)).perform(
                GeneralSwipeAction(
                    Swipe.SLOW,
                    { view ->
                        val location = IntArray(2)
                        view.getLocationOnScreen(location)
                        floatArrayOf(location[0] + body.center.x, location[1] + body.top + body.height * 0.35f)
                    },
                    { view ->
                        val location = IntArray(2)
                        view.getLocationOnScreen(location)
                        floatArrayOf(location[0] + body.center.x, location[1] + body.top + body.height * 0.70f)
                    },
                    Press.FINGER,
                ),
            )
            compose.waitForIdle()
            assertTrue("mid-list scrolling must not dismiss the filter", sheet.dialog?.isShowing == true)
            val after = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("the option list must consume the downward gesture: before=$before after=$after", after < before)
            scenario.onActivity {
                val dialog = sheet.requireDialog() as BottomSheetDialog
                val nativeSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
                assertEquals("the native sheet must stay in place", originalTop, nativeSheet.top)
                assertEquals(BottomSheetBehavior.STATE_EXPANDED, dialog.behavior.state)
            }
        }
    }

    private fun assertFooter(direction: LayoutDirection) {
        compose.waitForIdle()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val minimum = 48f * context.resources.displayMetrics.density
        val actions = listOf(R.string.Reset, R.string.Cancel, R.string.Apply).map { resource ->
            val label = context.getString(resource)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(label) and hasAnyAncestor(hasClickAction()), useUnmergedTree = true)
                .assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            val layout = layouts.single()
            assertEquals("$label must retain natural width rather than fracture", 1, layout.lineCount)
            assertEquals(direction, layout.layoutInput.layoutDirection)
            assertFalse("$label must not be ellipsized", layout.isLineEllipsized(0))
            assertTrue("$label glyphs must fit", layout.getLineRight(0) - layout.getLineLeft(0) <= layout.size.width + 1f)
            compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
        }
        actions.forEachIndexed { index, action ->
            assertTrue("the full action stays inside the native viewport", action.left >= root.left - 1f && action.right <= root.right + 1f && action.top >= root.top - 1f && action.bottom <= root.bottom + 1f)
            assertTrue("actions retain independent48dp targets", action.width >= minimum && action.height >= minimum)
            actions.drop(index + 1).forEach { other -> assertFalse("action targets must not overlap", action.overlaps(other)) }
        }
        val body = compose.onNode(hasScrollToIndexAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("options retain a usable scroll viewport", body.height >= minimum)
        assertTrue("footer never covers the option viewport", body.bottom <= actions.minOf { it.top } + 1f)
    }

    private fun withSheet(
        multiSelect: Boolean,
        direction: LayoutDirection = LayoutDirection.Ltr,
        manyOptions: Boolean = false,
        block: (ActivityScenario<ProgressLayoutTestActivity>, BottomSheetMediaFilter) -> Unit,
    ) {
        val options = if (manyOptions || multiSelect) {
            (1..36).map { "Option $it" }
        } else {
            KeyUtil.MediaListSortType.map { context.getString(EnumLabels.sort(it) ?: EnumLabels.unknown) }
        }
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            val sheet = BottomSheetMediaFilter.newInstance(
                title = R.string.app_filter_sort,
                options = options,
                selectedIndices = listOf(4),
                multiSelect = multiSelect,
                requestId = "filter-layout",
            )
            scenario.onActivity { activity ->
                sheet.showNow(activity.supportFragmentManager, "filter-layout")
            }
            compose.onNode(hasText(context.getString(R.string.app_filter_sort))).assertIsDisplayed()
            scenario.onActivity {
                sheet.requireDialog().window!!.decorView.layoutDirection =
                    if (direction == LayoutDirection.Rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            }
            compose.waitForIdle()
            block(scenario, sheet)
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
