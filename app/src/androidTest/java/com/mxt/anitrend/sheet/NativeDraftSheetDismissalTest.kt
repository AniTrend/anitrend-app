@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog as isComposeDialog
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.DialogFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Root
import androidx.test.espresso.action.CoordinatesProvider
import androidx.test.espresso.action.GeneralClickAction
import androidx.test.espresso.action.GeneralLocation
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.action.Tap
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.medialist.interactor.DeleteMediaListEntryInteractor
import com.mxt.anitrend.domain.medialist.interactor.IncrementMediaProgressInteractor
import com.mxt.anitrend.domain.medialist.interactor.SaveMediaListEntryInteractor
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.graphql.generated.ScoreFormat
import com.mxt.anitrend.model.entity.anilist.MediaList
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.navigation.model.FeedComposerScreenParam
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.sheet.BottomSheetComposer
import com.mxt.anitrend.view.sheet.BottomSheetSeriesManage
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class NativeDraftSheetDismissalTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val verticalList = hasScrollToIndexAction() and
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @Test
    fun dirtyManageSelectionSurvivesNativeHideUntilDiscardIsConfirmed() {
        withManageSheet { scenario, sheet ->
            val completed = context.getString(requireNotNull(EnumLabels.mediaListStatus(KeyUtil.COMPLETED)))
            compose.onNodeWithText(completed).performClick()
            assertGuardedNativeHide(
                scenario = scenario,
                sheet = sheet,
                assertDraft = { compose.onNodeWithText(completed).assertIsSelected() },
                title = R.string.title_media_list_manage_discard,
                keep = R.string.action_media_list_manage_keep_editing,
                discard = R.string.action_media_list_manage_discard,
            )
        }
    }

    @Test
    fun keyboardOpenedManageConfirmationKeepsTheDraftOnRepeatedEnter() {
        withLargeText {
            withManageSheet { scenario, sheet ->
                val draft = "Keyboard-safe manage draft"
                val original = hasText("Original notes") and hasSetTextAction()
                compose.onNode(verticalList).performScrollToNode(hasText("Original notes"))
                touchNode(original)
                compose.onNode(original).performTextReplacement(draft)
                androidx.test.espresso.Espresso.closeSoftKeyboard()

                val cancel = compose.onNodeWithText(context.getString(R.string.Cancel))
                repeat(40) {
                    if (cancel.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) != true) {
                        shell("input keycombination KEYCODE_SHIFT_LEFT KEYCODE_TAB")
                        compose.waitForIdle()
                    }
                }
                cancel.assertIsFocused()
                shell("input keyevent KEYCODE_ENTER")
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithText(context.getString(R.string.title_media_list_manage_discard))
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(context.getString(R.string.action_media_list_manage_keep_editing))
                    .assertIsFocused()
                shell("input keyevent KEYCODE_ENTER")
                compose.onNodeWithText(context.getString(R.string.title_media_list_manage_discard)).assertDoesNotExist()
                compose.onNode(verticalList).performScrollToNode(hasText(draft))
                compose.onNode(hasText(draft) and hasSetTextAction()).assertIsDisplayed()
                scenario.onActivity {
                    assertTrue("Keep editing must retain the native sheet", sheet.dialog?.isShowing == true)
                }
            }
        }
    }

    @Test
    fun dirtyNotesHeaderDragRequiresConfirmationAndKeepsAnEditableDraft() {
        withManageSheet { scenario, sheet ->
            val draft = "Notes-only native drag draft"
            compose.onNode(verticalList).performScrollToNode(hasText("Original notes"))
            compose.onNode(hasText("Original notes") and hasSetTextAction()).performTextReplacement(draft)
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            compose.onNode(verticalList).performScrollToIndex(0)
            compose.waitForIdle()
            val before = compose.onNode(verticalList).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertEquals("the form is at its top before native header input", 0f, before, 0f)
            onView(isAssignableFrom(ComposeView::class.java)).inRoot(focusedDialogRoot).perform(
                GeneralSwipeAction(
                    Swipe.SLOW,
                    CoordinatesProvider { view ->
                        val content = requireNotNull((view as ComposeView).getChildAt(0))
                        val origin = IntArray(2)
                        content.getLocationOnScreen(origin)
                        floatArrayOf(origin[0] + content.width / 2f, origin[1] + 14f * view.resources.displayMetrics.density)
                    },
                    CoordinatesProvider { view ->
                        val content = requireNotNull((view as ComposeView).getChildAt(0))
                        val origin = IntArray(2)
                        content.getLocationOnScreen(origin)
                        floatArrayOf(origin[0] + content.width / 2f, origin[1] + content.height * 0.8f)
                    },
                    Press.FINGER,
                ),
            )
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText(context.getString(R.string.title_media_list_manage_discard)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(context.getString(R.string.title_media_list_manage_discard)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.action_media_list_manage_keep_editing)).performClick()
            compose.onNode(verticalList).performScrollToNode(hasText(draft))
            compose.onNode(hasText(draft) and hasSetTextAction()).performTextReplacement("$draft kept")
            compose.onNode(hasText("$draft kept") and hasSetTextAction()).assertIsDisplayed()
            scenario.onActivity {
                assertTrue("Keep editing retains the native window", sheet.dialog?.isShowing == true)
                assertEquals(BottomSheetBehavior.STATE_EXPANDED, (sheet.requireDialog() as BottomSheetDialog).behavior.state)
            }
        }
    }

    @Test
    fun midFormDownwardTouchScrollsManageContentWithoutDismissing() {
        withManageSheet { scenario, sheet ->
            compose.onNode(verticalList).performScrollToNode(hasText("Original notes"))
            compose.waitForIdle()
            val before = compose.onNode(verticalList).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("form must be scrolled before the gesture", before > 0f)
            var top = 0
            scenario.onActivity {
                top = sheet.requireDialog().findViewById<View>(com.google.android.material.R.id.design_bottom_sheet).top
            }
            onView(isAssignableFrom(ComposeView::class.java)).inRoot(isDialog()).perform(
                GeneralSwipeAction(
                    Swipe.SLOW,
                    GeneralLocation.translate(GeneralLocation.TOP_CENTER, 0f, 0.45f),
                    GeneralLocation.translate(GeneralLocation.BOTTOM_CENTER, 0f, -0.35f),
                    Press.FINGER,
                ),
            )
            compose.waitForIdle()
            scenario.onActivity {
                assertTrue("mid-form touch must not dismiss the sheet", sheet.dialog?.isShowing == true)
                assertEquals(top, sheet.requireDialog().findViewById<View>(com.google.android.material.R.id.design_bottom_sheet).top)
                assertEquals(BottomSheetBehavior.STATE_EXPANDED, (sheet.requireDialog() as BottomSheetDialog).behavior.state)
            }
            val after = compose.onNode(verticalList).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            assertTrue("downward touch must move toward earlier form fields", after < before)
        }
    }

    @Test
    fun largeCalendarKeepsWeekdayInkSeparateFromTheSelectedDate() {
        withLargeText {
            withManageSheet(
                configureMedia = { mediaListEntry?.startedAt = FuzzyDate(day = 1, month = 11, year = 2026) },
            ) { _, _ ->
                val started = hasContentDescription(context.getString(R.string.dialog_title_started_at), substring = true) and hasClickAction()
                compose.onNode(verticalList).performScrollToNode(started)
                touchNode(started)
                val inPicker = hasAnyAncestor(isComposeDialog())
                val locale = context.resources.configuration.locales[0]
                val sunday = java.text.DateFormatSymbols(locale).weekdays[java.util.Calendar.SUNDAY]
                val weekday = compose.onNode(inPicker and hasContentDescription(sunday), useUnmergedTree = true)
                    .fetchSemanticsNode().boundsInRoot
                val selected = compose.onNode(
                    inPicker and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true),
                ).fetchSemanticsNode().boundsInRoot
                val dialog = compose.onNode(isComposeDialog())
                val origin = dialog.fetchSemanticsNode().boundsInRoot.topLeft
                val pixels = dialog.captureToImage().toPixelMap()
                val weekdayBounds = weekday.translate(-origin.x, -origin.y)
                val selectedBounds = selected.translate(-origin.x, -origin.y)
                fun colorsIn(bounds: androidx.compose.ui.geometry.Rect): Map<Int, Int> {
                    val counts = HashMap<Int, Int>()
                    for (y in bounds.top.toInt() until bounds.bottom.toInt()) {
                        for (x in bounds.left.toInt() until bounds.right.toInt()) {
                            val color = pixels[x, y].toArgb()
                            counts[color] = (counts[color] ?: 0) + 1
                        }
                    }
                    return counts
                }
                val background = pixels[weekdayBounds.left.toInt(), weekdayBounds.center.y.toInt()].toArgb()
                val weekdayInk = colorsIn(weekdayBounds).filterKeys { it != background }.maxBy { it.value }.key
                val selectedFill = colorsIn(selectedBounds).filterKeys { it != background && it != weekdayInk }
                    .maxBy { it.value }.key
                var lastWeekdayInk = -1
                var firstSelectionFill = pixels.height
                for (y in weekdayBounds.top.toInt() until selectedBounds.center.y.toInt()) {
                    for (x in selectedBounds.left.toInt() until selectedBounds.right.toInt()) {
                        val color = pixels[x, y].toArgb()
                        if (color == weekdayInk) lastWeekdayInk = maxOf(lastWeekdayInk, y)
                        if (color == selectedFill) firstSelectionFill = minOf(firstSelectionFill, y)
                    }
                }
                assertTrue("the actual weekday glyph must be visible", lastWeekdayInk >= 0)
                assertTrue("the selected date circle must be visible", firstSelectionFill < pixels.height)
                assertTrue(
                    "weekday ink must end above the selected date circle: ink=$lastWeekdayInk circle=$firstSelectionFill",
                    lastWeekdayInk < firstSelectionFill,
                )
                touchNode(inPicker and hasText(context.getString(R.string.Cancel)) and hasClickAction())
            }
        }
    }

    @Test
    fun numericDatePickerReturnsToVisibleManageAfterRecreation() {
        withLargeText {
            val originalIme = shell("settings get secure show_ime_with_hard_keyboard")
            try {
                shell("settings put secure show_ime_with_hard_keyboard 1")
                withManageSheet(
                    configureMedia = {
                        title = MediaTitle(null, null, null, "Is It Wrong to Try to Pick Up Girls in a Dungeon?")
                        mediaListEntry?.apply {
                            status = KeyUtil.COMPLETED
                            notes = null
                            startedAt = null
                            completedAt = FuzzyDate(day = 11, month = 6, year = 2018)
                        }
                    },
                ) { scenario, initialSheet ->
                    val instrumentation = InstrumentationRegistry.getInstrumentation()
                    fun actualImeIsVisible(): Boolean {
                        val state = shell("dumpsys input_method")
                        val shown = requireNotNull(Regex("""\bmInputShown=(true|false)\b""").find(state)) {
                            "Input method service did not expose its actual input-shown state"
                        }
                        return shown.groupValues[1] == "true"
                    }
                    val finishLabel = context.getString(R.string.dialog_title_completed_at)
                    val finishControl = hasContentDescription(finishLabel, substring = true) and hasClickAction()
                    val inPicker = hasAnyAncestor(isComposeDialog())
                    var sheet = initialSheet
                    fun manageWindowIsReady(): Boolean {
                        var ready = false
                        scenario.onActivity {
                            val dialog = sheet.requireDialog() as BottomSheetDialog
                            val decor = dialog.window!!.decorView
                            ready = decor.hasWindowFocus() &&
                                !decor.isLayoutRequested &&
                                dialog.behavior.state == BottomSheetBehavior.STATE_EXPANDED
                        }
                        return ready
                    }
                    try {
                        compose.onNode(verticalList).performScrollToNode(finishControl)
                        touchNode(finishControl)
                        touchNode(inPicker and hasText("12", substring = true) and hasClickAction())
                        touchNode(inPicker and hasText(context.getString(R.string.Apply)) and hasClickAction())
                        compose.waitUntil(10_000L) {
                            compose.onAllNodes(isComposeDialog()).fetchSemanticsNodes().isEmpty() && manageWindowIsReady()
                        }

                        scenario.recreate()
                        scenario.onActivity { activity ->
                            sheet = activity.supportFragmentManager.findFragmentByTag("manage-native-regression") as BottomSheetSeriesManage
                        }
                        compose.waitUntil(10_000L) {
                            compose.onAllNodes(isComposeDialog()).fetchSemanticsNodes().isEmpty() && manageWindowIsReady()
                        }
                        touchNode(hasText(context.getString(R.string.Cancel)) and hasClickAction())
                        touchNode(inPicker and hasText(context.getString(R.string.action_media_list_manage_keep_editing)) and hasClickAction())
                        compose.waitUntil(10_000L) {
                            compose.onAllNodes(isComposeDialog()).fetchSemanticsNodes().isEmpty() && manageWindowIsReady()
                        }

                        compose.onNode(verticalList).performScrollToNode(finishControl)
                        touchNode(finishControl)
                        touchNode(
                            inPicker and hasContentDescription(
                                context.getString(androidx.compose.material3.R.string.m3c_date_picker_switch_to_input_mode),
                            ),
                        )
                        val input = inPicker and hasSetTextAction()
                        val inputMethodManager = requireNotNull(context.getSystemService(InputMethodManager::class.java))
                        var pickerDecor: View? = null
                        onView(isRoot()).inRoot(focusedDialogRoot).check { view, _ -> pickerDecor = requireNotNull(view) }
                        compose.waitUntil(10_000L) {
                            val composeInputFocused = compose.onAllNodes(input).fetchSemanticsNodes().singleOrNull()
                                ?.config?.getOrNull(SemanticsProperties.Focused) == true
                            var servedInputReady = false
                            scenario.onActivity {
                                val decor = pickerDecor
                                val focusedView = decor?.findFocus()
                                servedInputReady = decor?.hasWindowFocus() == true &&
                                    focusedView != null &&
                                    inputMethodManager.isActive(focusedView) &&
                                    inputMethodManager.isAcceptingText
                            }
                            composeInputFocused && servedInputReady && actualImeIsVisible()
                        }
                        val pickerLocale = requireNotNull(pickerDecor).resources.configuration.locales[0]
                        val expectedInput = "06132018"
                        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_MOVE_END)
                        repeat(10) { instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DEL) }
                        requireNotNull(KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(expectedInput.toCharArray()))
                            .forEach { instrumentation.sendKeySync(it) }
                        compose.waitForIdle()
                        assertEquals(
                            "Physical date input must reach the focused picker before Apply",
                            expectedInput,
                            compose.onNode(input).fetchSemanticsNode().config[SemanticsProperties.InputText].text,
                        )
                        touchNode(inPicker and hasText(context.getString(R.string.Apply)) and hasClickAction())
                        compose.waitUntil(10_000L) {
                            !actualImeIsVisible() && manageWindowIsReady()
                        }
                        var visible = false
                        var geometry = ""
                        scenario.onActivity {
                            val dialog = sheet.requireDialog() as BottomSheetDialog
                            val parent = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)!!
                            val rect = Rect()
                            visible = parent.isShown && parent.getGlobalVisibleRect(rect) && rect.height() > 0
                            geometry = "state=${dialog.behavior.state} top=${parent.top} bottom=${parent.bottom} measured=${parent.measuredWidth}x${parent.measuredHeight} visible=$rect showing=${dialog.isShowing}"
                        }
                        assertTrue("Numeric date Apply must restore a visible native manage form: $geometry", visible)
                        assertWholeFooterLabels(listOf(R.string.Cancel, R.string.action_remove, R.string.action_save))
                        touchNode(hasText(context.getString(R.string.Cancel)) and hasClickAction())
                        touchNode(inPicker and hasText(context.getString(R.string.action_media_list_manage_keep_editing)) and hasClickAction())
                        assertWholeFooterLabels(listOf(R.string.Cancel, R.string.action_remove, R.string.action_save))
                        compose.onNode(verticalList).performScrollToNode(finishControl)
                        touchNode(finishControl)
                        val expectedDateMillis = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            clear()
                            set(2018, Calendar.JUNE, 13, 12, 0, 0)
                        }.timeInMillis
                        val expectedDayDescription = requireNotNull(
                            DatePickerDefaults.dateFormatter().formatDate(
                                expectedDateMillis,
                                pickerLocale,
                                forContentDescription = true,
                            ),
                        )
                        val selectedDate = inPicker and hasText(expectedDayDescription) and hasClickAction()
                        compose.onNode(selectedDate).assertIsSelected()
                        touchNode(inPicker and hasText(context.getString(R.string.Cancel)) and hasClickAction())
                    } finally {
                        scenario.onActivity {
                            sheet.dismissAllowingStateLoss()
                        }
                    }
                }
            } finally {
                if (originalIme == "null") {
                    shell("settings delete secure show_ime_with_hard_keyboard")
                } else {
                    shell("settings put secure show_ime_with_hard_keyboard $originalIme")
                }
            }
        }
    }

    @Test
    fun dirtyComposerSurvivesNativeHideUntilDiscardIsConfirmed() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            val sheet = BottomSheetComposer.Builder()
                .setRequestMode(KeyUtil.MUT_SAVE_TEXT_FEED)
                .setComposerParam(FeedComposerScreenParam(draftText = "Original draft"))
                .setTitle(R.string.menu_title_new_activity_post)
                .build() as BottomSheetComposer
            scenario.onActivity { sheet.showNow(it.supportFragmentManager, "composer-native-hide") }
            compose.onNodeWithText("Original draft").performTextReplacement("Changed draft")
            assertGuardedNativeHide(
                scenario = scenario,
                sheet = sheet,
                assertDraft = { compose.onNodeWithText("Changed draft").performScrollTo().assertIsDisplayed() },
                title = R.string.title_composer_discard,
                keep = R.string.action_composer_keep_editing,
                discard = R.string.action_composer_discard,
            )
        }
    }

    @Test
    fun dirtyMessageConfirmationSurvivesActivityRecreation() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            var sheet = BottomSheetComposer.Builder()
                .setRequestMode(KeyUtil.MUT_SAVE_MESSAGE_FEED)
                .setComposerParam(
                    FeedComposerScreenParam(
                        recipientId = 123L,
                        recipientName = "Test recipient",
                        draftText = "Original draft",
                    ),
                )
                .setTitle(R.string.text_message_to)
                .build() as BottomSheetComposer
            scenario.onActivity { sheet.showNow(it.supportFragmentManager, "message-confirmation-recreation") }
            compose.onNodeWithText("Original draft").performTextReplacement("Changed draft")
            scenario.onActivity {
                (sheet.requireDialog() as BottomSheetDialog).behavior.state = BottomSheetBehavior.STATE_HIDDEN
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText(context.getString(R.string.title_composer_discard)).fetchSemanticsNodes().isNotEmpty()
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                sheet = activity.supportFragmentManager.findFragmentByTag("message-confirmation-recreation") as BottomSheetComposer
            }
            compose.onNodeWithText(context.getString(R.string.title_composer_discard)).assertIsDisplayed()
            val keep = compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing))
            val discard = compose.onNodeWithText(context.getString(R.string.action_composer_discard))
            assertFalse(discard.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true)
            if (keep.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) != true) {
                shell("input keyevent KEYCODE_TAB")
            }
            keep.assertIsFocused().performClick()
            compose.onNodeWithText("Changed draft").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.text_message_to, "Test recipient")).assertIsDisplayed()
            scenario.onActivity {
                (sheet.requireDialog() as BottomSheetDialog).behavior.state = BottomSheetBehavior.STATE_HIDDEN
            }
            compose.waitUntil(10_000L) {
                compose.onAllNodesWithText(context.getString(R.string.action_composer_discard)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
            compose.waitUntil(10_000L) { !sheet.isAdded }
        }
    }

    private fun assertGuardedNativeHide(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        sheet: DialogFragment,
        assertDraft: () -> Unit,
        title: Int,
        keep: Int,
        discard: Int,
    ) {
        compose.waitForIdle()
        assertDraft()
        scenario.onActivity {
            (sheet.requireDialog() as BottomSheetDialog).behavior.state = BottomSheetBehavior.STATE_HIDDEN
        }
        compose.waitUntil(10_000L) {
            compose.onAllNodesWithText(context.getString(title)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(context.getString(title)).assertIsDisplayed()
        scenario.onActivity { assertTrue(sheet.isAdded && sheet.dialog?.isShowing == true) }
        compose.onNodeWithText(context.getString(keep)).performClick()
        assertDraft()
        scenario.onActivity {
            (sheet.requireDialog() as BottomSheetDialog).behavior.state = BottomSheetBehavior.STATE_HIDDEN
        }
        compose.waitUntil(10_000L) {
            compose.onAllNodesWithText(context.getString(title)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(context.getString(discard)).performClick()
        compose.waitUntil(10_000L) { !sheet.isAdded }
    }

    @Test
    fun largeTextExistingEntryActionsKeepWholeLabelsAndSeparateTargets() {
        withLargeText {
            withManageSheet { _, _ ->
                assertWholeFooterLabels(listOf(R.string.Cancel, R.string.action_remove, R.string.action_save))
            }
        }
    }

    @Test
    fun largeTextNewEntryActionsReserveTheFullAddToListLabel() {
        withLargeText {
            withManageSheet(includeEntry = false) { _, _ ->
                assertWholeFooterLabels(listOf(R.string.Cancel, R.string.action_add_to_list))
                compose.onNodeWithText(context.getString(R.string.action_remove)).assertDoesNotExist()
            }
        }
    }

    @Test
    fun largeTextPrivacyCaptionKeepsTheSwitchSeparateInLtr() {
        assertPrivacyCaptionAndSwitchDoNotOverlap(LayoutDirection.Ltr)
    }

    @Test
    fun largeTextPrivacyCaptionKeepsTheSwitchSeparateInRtl() {
        assertPrivacyCaptionAndSwitchDoNotOverlap(LayoutDirection.Rtl)
    }

    private val focusedDialogRoot = object : TypeSafeMatcher<Root>() {
        override fun describeTo(description: Description) {
            description.appendText("the focused native dialog window")
        }

        override fun matchesSafely(root: Root): Boolean = isDialog().matches(root) && root.decorView.hasWindowFocus()
    }

    private fun touchNode(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000L) { compose.onNode(matcher).isDisplayed() }
        val node = compose.onNode(matcher).assertIsDisplayed().fetchSemanticsNode()
        onView(isAssignableFrom(AbstractComposeView::class.java)).inRoot(focusedDialogRoot).perform(
            GeneralClickAction(
                Tap.SINGLE,
                CoordinatesProvider { view ->
                    val boundsRoot = node.boundsInRoot
                    val composeRoot = requireNotNull((view as AbstractComposeView).getChildAt(0))
                    val screenOrigin = IntArray(2)
                    composeRoot.getLocationOnScreen(screenOrigin)
                    floatArrayOf(
                        screenOrigin[0] + boundsRoot.center.x,
                        screenOrigin[1] + boundsRoot.center.y,
                    )
                },
                Press.FINGER,
                InputDevice.SOURCE_TOUCHSCREEN,
                0,
            ),
        )
    }

    private fun assertPrivacyCaptionAndSwitchDoNotOverlap(direction: LayoutDirection) {
        withLargeText {
            withManageSheet { scenario, sheet ->
                scenario.onActivity {
                    sheet.requireDialog().window!!.decorView.layoutDirection =
                        if (direction == LayoutDirection.Rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                }
                val caption = context.getString(R.string.dialog_title_hidden_from_status_lists)
                compose.onNode(verticalList).performScrollToNode(hasText(caption))
                val label = compose.onNodeWithText(caption, useUnmergedTree = true).assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
                val layout = layouts.single()
                assertEquals(direction, layout.layoutInput.layoutDirection)
                assertEquals(caption.length, layout.getLineEnd(layout.lineCount - 1))
                repeat(layout.lineCount) { line ->
                    assertFalse("privacy caption must not be ellipsized", layout.isLineEllipsized(line))
                    assertTrue(
                        "privacy caption glyphs remain within the measured label",
                        layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f,
                    )
                }
                val captionBounds = label.fetchSemanticsNode().boundsInRoot
                val toggle = compose.onAllNodes(isToggleable(), useUnmergedTree = true).fetchSemanticsNodes().single {
                    val bounds = it.boundsInRoot
                    bounds.top < captionBounds.bottom && bounds.bottom > captionBounds.top
                }.touchBoundsInRoot
                assertFalse("the complete privacy caption must not cover its switch", captionBounds.overlaps(toggle))
                val minimumTarget = 48f * context.resources.displayMetrics.density
                assertTrue("privacy switch retains touch width", toggle.width >= minimumTarget)
                assertTrue("privacy switch retains touch height", toggle.height >= minimumTarget)
            }
        }
    }

    private fun assertWholeFooterLabels(labels: List<Int>) {
        val bounds = labels.map { resource ->
            val label = context.getString(resource)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(label) and hasAnyAncestor(hasClickAction()), useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
            assertEquals("$label must keep its natural label width at200%", 1, layouts.single().lineCount)
            val labelLayout = layouts.single()
            val glyphWidth = labelLayout.getLineRight(0) - labelLayout.getLineLeft(0)
            assertTrue(
                "$label glyphs fit its measured width: size=${labelLayout.size}, glyphWidth=$glyphWidth",
                glyphWidth <= labelLayout.size.width + 1f,
            )
            assertFalse("$label must not be ellipsized", labelLayout.isLineEllipsized(0))
            compose.onNode(hasText(label) and hasClickAction()).assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
        }
        val minimumTarget = 48f * context.resources.displayMetrics.density
        bounds.forEachIndexed { index, target ->
            assertTrue("footer action $index retains touch height", target.height >= minimumTarget)
            assertTrue("footer action $index retains touch width", target.width >= minimumTarget)
            bounds.drop(index + 1).forEach { other ->
                assertFalse("footer targets remain independent", target.overlaps(other))
            }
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
                if (original == "null") {
                    shell("settings delete system font_scale")
                } else {
                    shell("settings put system font_scale $original")
                }
                compose.waitUntil(10_000L) {
                    context.resources.configuration.fontScale == (original.toFloatOrNull() ?: 1f)
                }
            }
        }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText().trim() }

    private fun withManageSheet(
        includeEntry: Boolean = true,
        configureMedia: MediaBase.() -> Unit = {},
        block: (ActivityScenario<ProgressLayoutTestActivity>, BottomSheetSeriesManage) -> Unit,
    ) {
        val koin = GlobalContext.get()
        val originalUserRepository = koin.get<UserRepository>()
        val originalBrowseRepository = koin.get<BrowseRepository>()
        val settings = koin.get<Settings>()
        val authenticated = settings.isAuthenticated
        // Resolve repository-capturing singletons before replacing the load dependencies.
        koin.get<SaveMediaListEntryInteractor>()
        koin.get<DeleteMediaListEntryInteractor>()
        koin.get<IncrementMediaProgressInteractor>()
        val userRepository = mockk<UserRepository>()
        val browseRepository = mockk<BrowseRepository>()
        val user = User().apply {
            id = 42L
            mediaListOptions.scoreFormat = ScoreFormat.POINT_100.name
        }
        val fixtureMediaId = if (includeEntry) MEDIA_ID else MEDIA_ID + 1L
        val media = MediaBase().apply {
            id = fixtureMediaId
            type = MediaType.ANIME.name
            title = MediaTitle(null, null, null, "Manage fixture")
            episodes = 24
            mediaListEntry = if (includeEntry) {
                MediaList().apply {
                    id = 9_900_077L
                    mediaId = fixtureMediaId
                    userId = user.id
                    status = KeyUtil.CURRENT
                    progress = 7
                    notes = "Original notes"
                    startedAt = FuzzyDate(day = 0, month = 5, year = 2024)
                }
            } else {
                null
            }
        }
        media.configureMedia()
        every { userRepository.cachedCurrentUser } returns user
        coEvery {
            browseRepository.getMediaWithList(
                id = fixtureMediaId,
                type = MediaType.ANIME,
                onList = null,
                scoreFormat = ScoreFormat.POINT_100,
            )
        } returns Result.success(media)
        koin.declare(userRepository)
        koin.declare(browseRepository)
        settings.isAuthenticated = true
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                val sheet = BottomSheetSeriesManage.newInstance(fixtureMediaId, MediaType.ANIME.name)
                scenario.onActivity { sheet.showNow(it.supportFragmentManager, "manage-native-regression") }
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithText(context.getString(R.string.dialog_title_score)).fetchSemanticsNodes().isNotEmpty()
                }
                block(scenario, sheet)
            }
        } finally {
            koin.declare(originalUserRepository)
            koin.declare(originalBrowseRepository)
            settings.isAuthenticated = authenticated
        }
    }

    private companion object {
        const val MEDIA_ID = 9_900_005L
    }
}
