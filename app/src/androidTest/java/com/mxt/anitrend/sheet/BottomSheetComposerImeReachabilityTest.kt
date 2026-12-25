@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.navigation.model.FeedComposerScreenParam
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.sheet.BottomSheetComposer
import com.mxt.anitrend.viewmodel.FeedComposerViewModel
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class BottomSheetComposerImeReachabilityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var lastBodyTouchEvidence = "no body-edge gesture"
    private var lastEditorViewportEvidence = "no editor viewport sampled"
    private var failureStage = "test setup"
    private var lastImeInsetsEvidence = "IME insets not sampled"
    private var lastNativeHeaderGeometry = "native header bounds not sampled"
    private var diagnosticViewModel: FeedComposerViewModel? = null

    @Test
    fun longRecipientEditorFocusesWithDockedImeAndPreservesDraftAt200Percent() {
        val originalFontScale = readSystemSetting("system", "font_scale")
        val originalShowImeWithHardwareKeyboard =
            readSystemSetting("secure", SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING)
        val draft = LONG_RECIPIENT_DRAFT
        var primaryFailure: Throwable? = null
        val minimumTouchViewport = MIN_TOUCH_TARGET_DP * context.resources.displayMetrics.density

        try {
            failureStage = "set default scale and show the real software IME"
            setSystemSetting("system", "font_scale", "1.0")
            setShowImeWithHardwareKeyboard(1)
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                try {
                    failureStage = "open native message composer and enter the draft at default scale"
                    val sheet = newMessageComposer()
                    scenario.onActivity { activity ->
                        sheet.showNow(activity.supportFragmentManager, COMPOSER_TAG)
                        diagnosticViewModel = ViewModelProvider(sheet).get(FeedComposerViewModel::class.java)
                    }
                    waitForComposer(scenario)
                    assertEquals(1f, activityFontScale(scenario), 0f)

                    val placeholder = context.getString(R.string.text_hint_comment)
                    compose.onNodeWithText(placeholder, substring = true)
                        .performClick()
                        .performTextInput(draft)
                    compose.waitForIdle()
                    assertDraftAndSelection(scenario, draft)
                    Espresso.closeSoftKeyboard()

                    failureStage = "apply 200-percent text scale and retain the draft"
                    setSystemSetting("system", "font_scale", "2.0")
                    compose.waitUntil(10_000L) {
                        activityFontScale(scenario) == 2f && composerIsShowing(scenario)
                    }
                    compose.waitForIdle()
                    assertDraftAndSelection(scenario, draft)
                    assertNativeHeaderAndCloseTarget(scenario)

                    failureStage = "read the complete recipient identity in the scrollable body"
                    val identity = context.getString(R.string.text_message_to, LONG_RECIPIENT)
                    val identityReadable = scrollBodyUntilIdentityReadable(identity, scenario)
                    assertTrue(
                        "the complete recipient identity must remain readable in the scrollable body: $lastBodyTouchEvidence",
                        identityReadable,
                    )
                    compose.onNodeWithText(identity, useUnmergedTree = true).assertIsDisplayed()

                    failureStage = "prepare a 48dp editor viewport at 200 percent without the IME"
                    val editorViewportReady = scrollBodyUntilEditorViewport(
                        scenario = scenario,
                        draft = draft,
                        minimumVisibleHeight = minimumTouchViewport,
                    )
                    assertTrue(
                        "the editable field must expose a usable touch viewport before focus: $lastBodyTouchEvidence; $lastEditorViewportEvidence",
                        editorViewportReady,
                    )

                    failureStage = "focus the editor and settle the docked IME"
                    lastBodyTouchEvidence = "phase=IME-focus; no post-focus body gesture"
                    lastEditorViewportEvidence = "phase=IME-focus; awaiting input focus and Compose idle"
                    val editor = compose.onNodeWithText(draft)
                    editor.performClick()
                    compose.waitUntil(10_000L) { imeIsVisible(scenario) }
                    compose.waitForIdle()
                    editor.assertIsDisplayed()
                        .assertIsEnabled()
                        .assertHasClickAction()
                        .assertIsFocused()
                    val editorBounds = editor.fetchSemanticsNode().boundsInRoot
                    lastEditorViewportEvidence =
                        "phase=IME-focus; visibleBounds=$editorBounds; minimumHeight=$minimumTouchViewport"
                    assertTrue(
                        "focused editor must retain a 48dp visible touch viewport: $lastEditorViewportEvidence",
                        editorBounds.height >= minimumTouchViewport,
                    )
                    compose.onNodeWithText(context.getString(R.string.action_send)).assertIsDisplayed()
                    assertDraftText(scenario, draft)

                    failureStage = "seed end selection for draft guard retention"
                    editor.performTextInputSelection(TextRange(draft.length))
                    compose.waitForIdle()
                    assertDraftAndSelection(scenario, draft)

                    failureStage = "close then keep the exact draft"
                    tapNativeClose(scenario)
                    waitForDiscardConfirmation()
                    keepEditingAndWaitForEditor(scenario, draft, minimumTouchViewport)

                    failureStage = "system Back then keep the exact draft"
                    Espresso.closeSoftKeyboard()
                    compose.waitUntil(10_000L) { !imeIsVisible(scenario) }
                    Espresso.pressBack()
                    waitForDiscardConfirmation()
                    keepEditingAndWaitForEditor(scenario, draft, minimumTouchViewport)

                    failureStage = "close then discard the exact draft"
                    tapNativeClose(scenario)
                    waitForDiscardConfirmation()
                    compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                    compose.waitUntil(10_000L) { !composerIsAdded(scenario) }
                } catch (failure: Throwable) {
                    primaryFailure = failure
                    captureFailureEvidence(failureStage, failure, diagnosticViewModel?.state?.value)
                    throw failure
                } finally {
                    runCleanupPreservingPrimary(primaryFailure) {
                        cleanupComposerWithoutEspresso(scenario)
                    }
                }
            }
        } catch (failure: Throwable) {
            if (primaryFailure == null) {
                primaryFailure = failure
                captureFailureEvidence(failureStage, failure, diagnosticViewModel?.state?.value)
            }
            throw failure
        } finally {
            restoreSystemSettings(
                primaryFailure = primaryFailure,
                originalShowImeWithHardwareKeyboard = originalShowImeWithHardwareKeyboard,
                originalFontScale = originalFontScale,
            )
        }
    }

    private fun tapNativeClose(scenario: ActivityScenario<ProgressLayoutTestActivity>) {
        onView(withId(R.id.toolbar_state)).inRoot(isDialog()).check(matches(isDisplayed()))
        val bounds = Rect()
        scenario.onActivity { activity ->
            val close = requireNotNull(currentComposer(activity)?.dialog?.findViewById<View>(R.id.toolbar_state))
            assertTrue("native Close must have visible bounds", close.getGlobalVisibleRect(bounds))
        }
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                action,
                bounds.exactCenterX(),
                bounds.exactCenterY(),
                0,
            )
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                // Unlike Espresso's InputManager path, UiAutomation waits for native window surfaces.
                assertTrue("native Close touch must be injected", instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }

    private fun cleanupComposerWithoutEspresso(scenario: ActivityScenario<ProgressLayoutTestActivity>) {
        scenario.onActivity { activity ->
            val sheet = currentComposer(activity) ?: return@onActivity
            val decorView = sheet.dialog?.window?.decorView
            if (decorView != null) {
                val inputMethodManager =
                    decorView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                inputMethodManager?.hideSoftInputFromWindow(decorView.windowToken, 0)
            }
            sheet.dismissAllowingStateLoss()
        }
    }

    private fun runCleanupPreservingPrimary(
        primaryFailure: Throwable?,
        cleanup: () -> Unit,
    ) {
        try {
            cleanup()
        } catch (cleanupFailure: Throwable) {
            if (primaryFailure != null) {
                if (cleanupFailure !== primaryFailure) primaryFailure.addSuppressed(cleanupFailure)
            } else {
                throw cleanupFailure
            }
        }
    }

    private fun restoreSystemSettings(
        primaryFailure: Throwable?,
        originalShowImeWithHardwareKeyboard: String,
        originalFontScale: String,
    ) {
        var restoreFailure: Throwable? = null
        fun restore(action: () -> Unit) {
            try {
                action()
            } catch (failure: Throwable) {
                val priorFailure = primaryFailure ?: restoreFailure
                if (priorFailure == null) {
                    restoreFailure = failure
                } else if (failure !== priorFailure) {
                    priorFailure.addSuppressed(failure)
                }
            }
        }

        restore {
            restoreSystemSetting(
                "secure",
                SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING,
                originalShowImeWithHardwareKeyboard,
            )
        }
        restore { restoreSystemSetting("system", "font_scale", originalFontScale) }
        if (primaryFailure == null) restoreFailure?.let { throw it }
    }

    private fun restoreSystemSetting(namespace: String, key: String, originalValue: String) {
        if (originalValue == UNSET_SETTING) {
            instrumentation.uiAutomation.executeShellCommand("settings delete $namespace $key").use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            }
        } else {
            setSystemSetting(namespace, key, originalValue)
        }
        val restoredValue = readSystemSetting(namespace, key)
        check(restoredValue == originalValue) {
            "Failed to restore $namespace.$key: expected=$originalValue actual=$restoredValue"
        }
    }

    private fun captureFailureEvidence(
        stage: String,
        primaryFailure: Throwable,
        ownerState: FeedComposerViewModel.UiState?,
    ) {
        val ownerValue = ownerState?.value
        val ownerEvidence = ownerValue?.let {
            "length=${it.text.length} selection=${textRangeEvidence(it.selection)} " +
                "composition=${textRangeEvidence(it.composition)}"
        } ?: "unavailable"
        val semanticsEvidence = "not-read-during-failure-capture"
        val screenshotFile = File(context.cacheDir, FAILURE_SCREENSHOT_FILE)
        val screenshotPath = try {
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            try {
                FileOutputStream(screenshotFile).use { output ->
                    check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
                }
            } finally {
                screenshot.recycle()
            }
            screenshotFile.absolutePath
        } catch (captureFailure: Throwable) {
            if (captureFailure !== primaryFailure) primaryFailure.addSuppressed(captureFailure)
            "unavailable"
        }
        val sanitizedRecord =
            "stage=$stage primary=${primaryFailure.javaClass.simpleName} " +
                "bodyTouch=$lastBodyTouchEvidence editorViewport=$lastEditorViewportEvidence " +
                "owner=[$ownerEvidence] ime=[$lastImeInsetsEvidence] nativeHeader=[$lastNativeHeaderGeometry] " +
                "semantics=[$semanticsEvidence] screenshot=$screenshotPath"
        try {
            File(context.cacheDir, FAILURE_LOG_FILE).writeText(sanitizedRecord)
        } catch (captureFailure: Throwable) {
            if (captureFailure !== primaryFailure) primaryFailure.addSuppressed(captureFailure)
        }
        try {
            Log.e(FAILURE_LOG_TAG, sanitizedRecord)
        } catch (captureFailure: Throwable) {
            if (captureFailure !== primaryFailure) primaryFailure.addSuppressed(captureFailure)
        }
    }

    private fun textRangeEvidence(range: TextRange?): String = range?.let { "${it.start}..${it.end}" } ?: "none"

    private fun newMessageComposer(): BottomSheetComposer = BottomSheetComposer.Builder()
        .setRequestMode(KeyUtil.MUT_SAVE_MESSAGE_FEED)
        .setComposerParam(
            FeedComposerScreenParam(
                recipientId = 364_951L,
                recipientName = LONG_RECIPIENT,
            ),
        )
        .setTitle(R.string.text_message_to)
        .build() as BottomSheetComposer

    private fun waitForComposer(scenario: ActivityScenario<ProgressLayoutTestActivity>) {
        compose.waitUntil(10_000L) {
            composerIsShowing(scenario) &&
                compose.onAllNodesWithText(context.getString(R.string.text_hint_comment)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun assertNativeHeaderAndCloseTarget(scenario: ActivityScenario<ProgressLayoutTestActivity>) {
        onView(withId(R.id.toolbar_title)).inRoot(isDialog()).check(matches(isDisplayed()))
        onView(withId(R.id.toolbar_state)).inRoot(isDialog()).check(matches(isDisplayed()))

        scenario.onActivity { activity ->
            val sheet = requireNotNull(currentComposer(activity))
            val title = requireNotNull(sheet.requireDialog().findViewById<TextView>(R.id.toolbar_title))
            val close = requireNotNull(sheet.requireDialog().findViewById<View>(R.id.toolbar_state))
            val titleBounds = android.graphics.Rect()
            val closeBounds = android.graphics.Rect()
            assertTrue(title.getGlobalVisibleRect(titleBounds))
            assertTrue(close.getGlobalVisibleRect(closeBounds))
            lastNativeHeaderGeometry = "title=$titleBounds close=$closeBounds"
            assertTrue(
                "the sheet title must not overlap the independent Close target",
                titleBounds.right <= closeBounds.left || titleBounds.left >= closeBounds.right,
            )
            assertTrue(
                "Close must retain a 48dp target at 200% text scale",
                close.width / activity.resources.displayMetrics.density >= 48f,
            )
        }
    }
    private fun scrollBodyUntilIdentityReadable(
        identity: String,
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
    ): Boolean {
        val bodyScroll = composerBodyScroll(identity)
        var touched = false
        lastBodyTouchEvidence = "phase=identity; no body gesture"
        repeat(MAX_BODY_EDGE_SWIPES) {
            if (identityIsReadable(identity)) {
                if (!touched) lastBodyTouchEvidence = "phase=identity; already readable; no touch needed"
                return true
            }

            val body = compose.onNode(bodyScroll, useUnmergedTree = true)
            val before = body.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
            if (!performBodyEdgeSwipe(scenario, bodyScroll, identity, protectEditableTarget = false, swipeUp = false)) {
                return false
            }
            touched = true
            compose.waitForIdle()
            val after = body.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
            lastBodyTouchEvidence += "; scrollOffset=$before->$after"
            if (after >= before && !identityIsReadable(identity)) return false
        }
        return identityIsReadable(identity)
    }

    private fun identityIsReadable(identity: String): Boolean {
        val node = compose.onAllNodesWithText(identity, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .singleOrNull() ?: return false
        return node.boundsInRoot.width >= node.size.width.toFloat() &&
            node.boundsInRoot.height >= node.size.height.toFloat()
    }

    private fun scrollBodyUntilEditorViewport(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        draft: String,
        minimumVisibleHeight: Float,
    ): Boolean {
        val bodyScroll = composerBodyScroll(draft)
        var touched = false
        lastBodyTouchEvidence = "phase=editor-viewport; no body gesture"
        lastEditorViewportEvidence = "phase=editor-viewport; no field sample"
        repeat(MAX_BODY_EDGE_SWIPES) {
            val inputNodes = compose.onAllNodesWithText(draft).fetchSemanticsNodes()
            val input = inputNodes.singleOrNull()
            if (input == null) {
                lastEditorViewportEvidence = "phase=editor-viewport; input nodes=${inputNodes.size}"
                return false
            }
            val visibleBounds = input.boundsInRoot
            lastEditorViewportEvidence =
                "phase=editor-viewport; visibleBounds=$visibleBounds; minimumHeight=$minimumVisibleHeight"
            if (visibleBounds.height >= minimumVisibleHeight) {
                if (!touched) lastBodyTouchEvidence = "phase=editor-viewport; 48dp area already visible; no touch needed"
                return true
            }

            val body = compose.onNode(bodyScroll, useUnmergedTree = true)
            val before = body.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
            if (!performBodyEdgeSwipe(scenario, bodyScroll, draft, protectEditableTarget = true, swipeUp = true)) {
                return false
            }
            touched = true
            compose.waitForIdle()
            val after = body.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
            val updatedInput = compose.onAllNodesWithText(draft).fetchSemanticsNodes().singleOrNull()
            val updatedBounds = updatedInput?.boundsInRoot
            lastBodyTouchEvidence += "; scrollOffset=$before->$after; editorBounds=$updatedBounds"
            lastEditorViewportEvidence =
                "phase=editor-viewport; visibleBounds=$updatedBounds; minimumHeight=$minimumVisibleHeight"
            if (after <= before && (updatedBounds?.height ?: 0f) < minimumVisibleHeight) return false
        }
        val finalInput = compose.onAllNodesWithText(draft).fetchSemanticsNodes().singleOrNull()
        val finalBounds = finalInput?.boundsInRoot
        lastEditorViewportEvidence =
            "phase=editor-viewport; visibleBounds=$finalBounds; minimumHeight=$minimumVisibleHeight"
        return (finalBounds?.height ?: 0f) >= minimumVisibleHeight
    }

    private fun performBodyEdgeSwipe(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        bodyScroll: SemanticsMatcher,
        targetText: String,
        protectEditableTarget: Boolean,
        swipeUp: Boolean,
    ): Boolean {
        val body = compose.onNode(bodyScroll, useUnmergedTree = true)
        val bodyNode = body.fetchSemanticsNode()
        val protectedBounds = if (protectEditableTarget) {
            val targetNodes = compose.onAllNodesWithText(targetText).fetchSemanticsNodes()
            val target = targetNodes.singleOrNull()
            if (target == null) {
                lastBodyTouchEvidence = "phase=$failureStage; editable target nodes=${targetNodes.size}"
                return false
            }
            target.boundsInWindow
        } else {
            null
        }

        var gestureInsetLeft = 0f
        var gestureInsetRight = 0f
        var gestureInsetsAvailable = false
        scenario.onActivity { activity ->
            val decorView = currentComposer(activity)?.dialog?.window?.decorView
            val gestures = decorView
                ?.let { ViewCompat.getRootWindowInsets(it) }
                ?.getInsets(WindowInsetsCompat.Type.systemGestures())
            if (gestures != null) {
                gestureInsetLeft = gestures.left.toFloat()
                gestureInsetRight = gestures.right.toFloat()
                gestureInsetsAvailable = true
            }
        }

        val bodyBounds = bodyNode.boundsInWindow
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInWindow
        if (!gestureInsetsAvailable) {
            lastBodyTouchEvidence = "phase=$failureStage; system-gesture bounds unavailable; body=$bodyBounds"
            return false
        }

        val safeLeft = maxOf(bodyBounds.left, rootBounds.left + gestureInsetLeft)
        val safeRight = minOf(bodyBounds.right, rootBounds.right - gestureInsetRight)
        if (safeRight <= safeLeft) {
            lastBodyTouchEvidence = "phase=$failureStage; no safe horizontal body area; body=$bodyBounds"
            return false
        }

        val touchXInWindow = if (!protectEditableTarget ||
            protectedBounds == null ||
            protectedBounds.height <= 0f
        ) {
            safeLeft + (safeRight - safeLeft) / 2f
        } else {
            val leftGap = protectedBounds.left - safeLeft
            val rightGap = safeRight - protectedBounds.right
            when {
                leftGap > 0f && leftGap >= rightGap -> safeLeft + leftGap / 2f
                rightGap > 0f -> protectedBounds.right + rightGap / 2f
                else -> {
                    lastBodyTouchEvidence =
                        "phase=$failureStage; no safe body edge outside editable bounds; body=$bodyBounds input=$protectedBounds"
                    return false
                }
            }
        }

        val bodyPosition = bodyNode.positionInWindow
        val localTop = bodyBounds.top - bodyPosition.y
        val localBottom = bodyBounds.bottom - bodyPosition.y
        if (bodyBounds.height <= EDGE_INTERIOR_PIXELS * 2f) {
            lastBodyTouchEvidence = "phase=$failureStage; body too short for an edge swipe; body=$bodyBounds"
            return false
        }

        val startY = if (swipeUp) localBottom - EDGE_INTERIOR_PIXELS else localTop + EDGE_INTERIOR_PIXELS
        val endY = if (swipeUp) localTop + EDGE_INTERIOR_PIXELS else localBottom - EDGE_INTERIOR_PIXELS
        val start = Offset(touchXInWindow - bodyPosition.x, startY)
        val end = Offset(touchXInWindow - bodyPosition.x, endY)
        lastBodyTouchEvidence =
            "phase=$failureStage; touch=$start->$end; body=$bodyBounds; input=$protectedBounds"
        body.performTouchInput { swipe(start = start, end = end) }
        return true
    }

    private fun composerBodyScroll(descendantText: String): SemanticsMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
        hasAnyDescendant(hasText(descendantText))

    private fun assertDraftAndSelection(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        expected: String,
    ) {
        assertTrue("the sheet remains open while preserving a draft", composerIsShowing(scenario))
        val state = composerState(scenario)
        assertEquals(expected, state.value.text)
        assertEquals(TextRange(expected.length), state.value.selection)
    }
    private fun assertDraftText(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        expected: String,
    ) {
        assertTrue("the sheet remains open while preserving a draft", composerIsShowing(scenario))
        assertEquals(expected, composerState(scenario).value.text)
    }

    private fun composerState(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
    ): FeedComposerViewModel.UiState {
        var state: FeedComposerViewModel.UiState? = null
        scenario.onActivity { activity ->
            val sheet = requireNotNull(currentComposer(activity))
            val viewModel = ViewModelProvider(sheet).get(FeedComposerViewModel::class.java)
            diagnosticViewModel = viewModel
            state = viewModel.state.value
        }
        return requireNotNull(state)
    }

    private fun currentComposer(activity: ProgressLayoutTestActivity): BottomSheetComposer? = activity.supportFragmentManager.findFragmentByTag(COMPOSER_TAG) as? BottomSheetComposer

    private fun composerIsShowing(scenario: ActivityScenario<ProgressLayoutTestActivity>): Boolean {
        var showing = false
        scenario.onActivity { activity -> showing = currentComposer(activity)?.dialog?.isShowing == true }
        return showing
    }

    private fun composerIsAdded(scenario: ActivityScenario<ProgressLayoutTestActivity>): Boolean {
        var added = false
        scenario.onActivity { activity ->
            added = activity.supportFragmentManager.findFragmentByTag(COMPOSER_TAG)?.isAdded == true
        }
        return added
    }

    private fun activityFontScale(scenario: ActivityScenario<ProgressLayoutTestActivity>): Float {
        var fontScale = 0f
        scenario.onActivity { activity -> fontScale = activity.resources.configuration.fontScale }
        return fontScale
    }

    private fun imeIsVisible(scenario: ActivityScenario<ProgressLayoutTestActivity>): Boolean {
        var visible = false
        scenario.onActivity { activity ->
            val decorView = currentComposer(activity)?.dialog?.window?.decorView
            val insets = decorView?.let { ViewCompat.getRootWindowInsets(it) }
            val imeBottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            visible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true && imeBottom > 0
            lastImeInsetsEvidence = "visible=$visible bottomPx=$imeBottom"
        }
        return visible
    }

    private fun waitForDiscardConfirmation() {
        compose.waitUntil(10_000L) {
            compose.onAllNodesWithText(context.getString(R.string.title_composer_discard))
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(context.getString(R.string.title_composer_discard)).assertIsDisplayed()
    }
    private fun keepEditingAndWaitForEditor(
        scenario: ActivityScenario<ProgressLayoutTestActivity>,
        draft: String,
        minimumVisibleHeight: Float,
    ) {
        compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
        compose.waitUntil(10_000L) {
            val discardGuardGone = compose.onAllNodesWithText(
                context.getString(R.string.title_composer_discard),
            ).fetchSemanticsNodes().isEmpty()
            val editor = compose.onAllNodesWithText(draft).fetchSemanticsNodes().singleOrNull()
            var nativeWindowReady = false
            scenario.onActivity { activity ->
                val sheet = currentComposer(activity)
                val decor = sheet?.dialog?.window?.decorView
                nativeWindowReady = sheet?.dialog?.isShowing == true &&
                    decor?.isAttachedToWindow == true &&
                    decor.hasWindowFocus()
            }
            discardGuardGone &&
                nativeWindowReady &&
                (editor?.boundsInRoot?.height ?: 0f) >= minimumVisibleHeight
        }
        assertDraftAndSelection(scenario, draft)
    }

    private fun setFontScale(scale: Float) {
        setSystemSetting("system", "font_scale", scale.toString())
    }

    private fun setShowImeWithHardwareKeyboard(value: Int) {
        setSystemSetting("secure", SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING, value.toString())
    }

    private fun setSystemSetting(namespace: String, key: String, value: String) {
        instrumentation.uiAutomation.executeShellCommand("settings put $namespace $key $value").use { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
    }
    private fun readSystemSetting(namespace: String, key: String): String = instrumentation.uiAutomation.executeShellCommand("settings get $namespace $key").use { descriptor ->
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes().decodeToString().trim() }
    }

    private companion object {
        const val COMPOSER_TAG = "composer-ime-reachability"
        const val LONG_RECIPIENT = "ImoutoHeadpat364951"
        const val SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING = "show_ime_with_hard_keyboard"
        const val FAILURE_LOG_TAG = "ComposerImeRegression"
        const val FAILURE_LOG_FILE = "composer-ime-regression-failure.log"
        const val FAILURE_SCREENSHOT_FILE = "composer-ime-regression-failure.png"
        const val LONG_RECIPIENT_DRAFT =
            "UAT19 **message draft only**. Long recipient message content stays inside the body. END19"
        const val MAX_BODY_EDGE_SWIPES = 8
        const val MIN_TOUCH_TARGET_DP = 48f
        const val EDGE_INTERIOR_PIXELS = 1f
        const val UNSET_SETTING = "null"
    }
}
