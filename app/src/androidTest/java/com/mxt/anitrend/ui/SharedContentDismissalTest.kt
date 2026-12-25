package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.mxt.anitrend.R
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.SharedContentFragment
import com.mxt.anitrend.viewmodel.FeedComposerViewModel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Dismissal policy for the ACTION_SEND share composer (NFR-005, NFR-011).
 *
 * SharedContentFragment is a destination in MainActivity's root nav graph, so
 * hide dismissal must pop through the NavController: the controller's back
 * stack stays consistent and the previous destination is restored without
 * finishing the task. These tests reuse the MainActivityExternalIngressTest
 * harness (TestSessionUtil, the warm onNewIntent seam, and the nav host
 * accessor) and assert the resulting back stack and task state.
 */
@RunWith(AndroidJUnit4::class)
class SharedContentDismissalTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(
            ApplicationProvider.getApplicationContext(),
            authenticated = false,
        )
    }

    @Test
    fun warmShareIntentHideDismissalReturnsToPreviousDestination() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            scenario.onActivity { activity ->
                val intent = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "https://example.com")
                // Seam note: same ActivityScenario limitation as
                // MainActivityExternalIngressTest; a warm ACTION_SEND cannot
                // be delivered through the platform dispatch, so the
                // production override is invoked directly.
                activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply {
                    isAccessible = true
                }.invoke(activity, intent)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                assertEquals(R.id.sharedContentFragment, navController(activity).currentDestination?.id)
                // Hide the sheet exactly like a drag-to-dismiss or the toolbar
                // close action: the behavior state transition is what the
                // fragment's dismissal policy reacts to. The Material settle
                // animation dispatches STATE_HIDDEN when the animation ends,
                // so the pop is polled instead of assumed after one idle sync.
                val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                BottomSheetBehavior.from(sheet).state = BottomSheetBehavior.STATE_HIDDEN
            }
            awaitDestination(scenario, R.id.animeFragment)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                val controller = navController(activity)
                // The destination is popped, not the task.
                assertEquals(R.id.animeFragment, controller.currentDestination?.id)
                assertFalse("hide dismissal must not finish the task", activity.isFinishing)
                activity.setIntent(launchIntent)
                activity.finish()
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    @Test
    fun systemBackRequiresDiscardConfirmationBeforeReturningToPreviousDestination() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    val intent = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "https://example.com")
                    // Seam note: same ActivityScenario limitation as the hide
                    // test; a warm ACTION_SEND cannot be delivered through
                    // the platform dispatch, so invoke production onNewIntent.
                    activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply {
                        isAccessible = true
                    }.invoke(activity, intent)
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                compose.onNodeWithText("https://example.com").performTextReplacement("https://example.com/changed")
                compose.waitForIdle()

                scenario.onActivity { activity ->
                    val controller = navController(activity)
                    assertEquals(R.id.sharedContentFragment, controller.currentDestination?.id)
                    assertEquals(R.id.animeFragment, controller.previousBackStackEntry?.destination?.id)
                    activity.onBackPressedDispatcher.onBackPressed()
                }

                val discardTitle = context.getString(R.string.title_composer_discard)
                compose.waitUntil(timeoutMillis = 5_000L) {
                    compose.onAllNodesWithText(discardTitle).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(discardTitle).assertIsDisplayed()
                // ActivityScenario requires its original launch Intent after warm onNewIntent.
                scenario.onActivity { activity -> activity.intent = launchIntent }
                scenario.recreate()
                compose.waitUntil(timeoutMillis = 5_000L) {
                    compose.onAllNodesWithText(discardTitle).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(discardTitle).assertIsDisplayed()
                val keep = compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing))
                val discard = compose.onNodeWithText(context.getString(R.string.action_composer_discard))
                assertFalse(discard.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) == true)
                if (keep.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Focused) != true) {
                    InstrumentationRegistry.getInstrumentation().uiAutomation
                        .executeShellCommand("input keyevent KEYCODE_TAB").use { descriptor ->
                            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
                        }
                }
                keep.assertIsFocused().performClick()
                compose.waitUntil(timeoutMillis = 5_000L) {
                    compose.onAllNodesWithText(discardTitle).fetchSemanticsNodes().isEmpty()
                }
                compose.onNodeWithText(discardTitle).assertDoesNotExist()
                compose.onNodeWithText("https://example.com/changed").assertIsDisplayed()
                scenario.onActivity { activity ->
                    assertEquals(R.id.sharedContentFragment, navController(activity).currentDestination?.id)
                    assertFalse("keeping the draft must leave the task active", activity.isFinishing)
                }

                compose.onNodeWithText(context.getString(R.string.Close)).performClick()
                compose.waitUntil(timeoutMillis = 5_000L) {
                    compose.onAllNodesWithText(discardTitle).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(discardTitle).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
                compose.onNodeWithText("https://example.com/changed").assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.composer_post)).assertIsDisplayed()
                scenario.onActivity { activity ->
                    val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                    assertEquals(BottomSheetBehavior.STATE_EXPANDED, BottomSheetBehavior.from(sheet).state)
                }

                scenario.onActivity { activity -> activity.onBackPressedDispatcher.onBackPressed() }
                compose.waitUntil(timeoutMillis = 5_000L) {
                    compose.onAllNodesWithText(discardTitle).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(discardTitle).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                // Warm delivery changes the Intent filter used by ActivityScenario's lifecycle monitor.
                // Reset its launcher Intent after checking that discard already committed navigation.
                scenario.onActivity { activity ->
                    assertEquals(R.id.animeFragment, navController(activity).currentDestination?.id)
                    activity.intent = launchIntent
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    assertNotNull(
                        "recreated activity must expose its restored NavHost",
                        activity.supportFragmentManager.findFragmentById(R.id.main_nav_host),
                    )
                }
                awaitDestination(scenario, R.id.animeFragment)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()

                scenario.onActivity { activity ->
                    val controller = navController(activity)
                    assertEquals(R.id.animeFragment, controller.currentDestination?.id)
                    assertFalse("confirming discard must not finish the task", activity.isFinishing)
                }
            } finally {
                scenario.onActivity { activity ->
                    if (!activity.isFinishing) {
                        activity.setIntent(launchIntent)
                        activity.finish()
                    }
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            }
        }
    }

    @Test
    fun keyboardKeepAfterRecreationRestoresSharedEditorTraversal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun sendKey(key: String) {
            instrumentation.uiAutomation.executeShellCommand("input keyevent $key").use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
            }
        }

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            try {
                deliverSharedContent(scenario)
                val (draft, _) = createDirtyWebsiteDraft(scenario)
                compose.onNodeWithText(draft).performClick().assertIsFocused()
                compose.onNodeWithText(draft).performTextInputSelection(TextRange(draft.length))
                hideSharedIme(scenario)
                var closeFocused = false
                repeat(20) {
                    if (!closeFocused) {
                        val now = SystemClock.uptimeMillis()
                        val shift = KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_ON
                        fun event(action: Int, keyCode: Int, metaState: Int) = KeyEvent(
                            now, now, action, keyCode, 0, metaState,
                            KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD,
                        )
                        var injected = true
                        listOf(
                            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT, 0),
                            event(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, shift),
                            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT, shift),
                            event(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, 0),
                        ).forEach { keyEvent ->
                            injected = instrumentation.uiAutomation.injectInputEvent(keyEvent, true) && injected
                        }
                        assertTrue("keyboard input must be delivered", injected)
                        compose.waitForIdle()
                        closeFocused = focusedControl(context.getString(R.string.Close))
                    }
                }
                assertTrue("reverse keyboard traversal must reach Close", closeFocused)
                assertEquals("keyboard traversal must not alter the draft", draft, composerState(scenario).value.text)
                sendKey("KEYCODE_ENTER")
                compose.waitUntil(timeoutMillis = 10_000L) { hasDiscardGuard() }

                scenario.onActivity { it.intent = launchIntent }
                scenario.recreate()
                instrumentation.waitForFocusedWindowContainingText(
                    text = context.getString(R.string.title_composer_discard),
                    windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
                    timeoutMillis = 10_000L,
                )
                compose.waitUntil(timeoutMillis = 10_000L) {
                    focusedControl(context.getString(R.string.action_composer_keep_editing))
                }
                sendKey("KEYCODE_ENTER")
                compose.waitUntil(timeoutMillis = 10_000L) { !hasDiscardGuard() }
                assertEquals("Keep editing must retain the exact draft", draft, composerState(scenario).value.text)
                compose.waitUntil(timeoutMillis = 10_000L) {
                    var focused = false
                    scenario.onActivity { focused = it.window.decorView.hasWindowFocus() }
                    focused
                }

                var editorFocused = false
                repeat(20) {
                    if (!editorFocused) {
                        sendKey("KEYCODE_TAB")
                        compose.waitForIdle()
                        editorFocused = compose.onAllNodesWithText(draft).fetchSemanticsNodes()
                            .any { it.config.getOrNull(SemanticsProperties.Focused) == true }
                    }
                }
                assertTrue("keyboard traversal must reach the retained shared editor", editorFocused)
                val before = composerState(scenario).value
                val expected = before.text.replaceRange(before.selection.min, before.selection.max, "Z")
                instrumentation.sendStringSync("Z")
                compose.waitUntil(timeoutMillis = 5_000L) {
                    composerState(scenario).value.text == expected
                }

                hideSharedIme(scenario)
                compose.onNodeWithText(context.getString(R.string.Close)).performClick()
                compose.waitUntil(timeoutMillis = 10_000L) { hasDiscardGuard() }
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                awaitDestination(scenario, R.id.animeFragment)
            } finally {
                cleanupSharedActivity(scenario, launchIntent)
            }
        }
    }

    @Test
    fun dirtyWebsiteDraftAt200PercentKeepsEditorReachableAfterBodyBoundaryGuard() {
        val originalFontScale = readSystemSetting("system", "font_scale")
        val originalShowImeWithHardwareKeyboard =
            readSystemSetting("secure", SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        var primaryFailure: Throwable? = null

        try {
            setSystemSetting("system", "font_scale", "2.0")
            setSystemSetting("secure", SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING, "1")
            ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
                try {
                    deliverSharedContent(scenario)
                    val (draft, selection) = createDirtyWebsiteDraft(scenario)

                    val editor = compose.onNodeWithText(draft).performScrollTo()
                    editor.performClick()
                    editor.performTextInputSelection(selection)
                    compose.waitForIdle()

                    val imeReady = runCatching {
                        compose.waitUntil(timeoutMillis = 10_000L) {
                            val geometry = sheetGeometry(scenario)
                            geometry.fontScale == 2f &&
                                geometry.imeVisible &&
                                geometry.imeBottom > 0
                        }
                    }.isSuccess
                    assertTrue(
                        "Main shared form must expose a real docked IME at 200% before the body gesture; " +
                            sheetGeometry(scenario).describe(),
                        imeReady,
                    )
                    assertSharedDraftAndCaller(
                        scenario = scenario,
                        draft = draft,
                        selection = selection,
                        requireImeReachability = true,
                    )

                    val bodyTrace = performSharedBodyBoundaryGestures(scenario, draft)
                    val guardedAndExpanded = runCatching {
                        compose.waitUntil(timeoutMillis = 10_000L) {
                            hasDiscardGuard() &&
                                sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED
                        }
                    }.isSuccess
                    assertTrue(
                        "a downward body-to-native boundary gesture on the dirty Website draft must guard " +
                            "dismissal and leave the sheet expanded; body=$bodyTrace; " +
                            sheetGeometry(scenario).describe(),
                        guardedAndExpanded,
                    )

                    compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing))
                        .performClick()
                    val keepRestored = runCatching {
                        compose.waitUntil(timeoutMillis = 10_000L) {
                            !hasDiscardGuard() &&
                                sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED &&
                                sheetGeometry(scenario).imeVisible
                        }
                    }.isSuccess
                    assertTrue(
                        "Keep editing must restore the reachable expanded editor without hiding the docked IME; " +
                            sheetGeometry(scenario).describe(),
                        keepRestored,
                    )
                    assertSharedDraftAndCaller(
                        scenario = scenario,
                        draft = draft,
                        selection = selection,
                        requireImeReachability = true,
                    )

                    val caret = TextRange(8)
                    compose.onNodeWithText(draft).performScrollTo().performClick().assertIsFocused()
                        .performTextInputSelection(caret)
                    InstrumentationRegistry.getInstrumentation().sendStringSync("UATKEEP")
                    val editedDraft = draft.replaceRange(caret.start, caret.end, "UATKEEP")
                    val editedSelection = TextRange(caret.start + "UATKEEP".length)
                    compose.waitUntil(timeoutMillis = 5_000L) {
                        composerState(scenario).value.text == editedDraft
                    }
                    assertEquals(editedDraft, composerState(scenario).value.text)
                    assertEquals(editedSelection, composerState(scenario).value.selection)

                    compose.onNodeWithText(context.getString(R.string.Close)).performClick()
                    compose.waitUntil(timeoutMillis = 10_000L) { hasDiscardGuard() }
                    Espresso.pressBack()
                    compose.waitUntil(timeoutMillis = 10_000L) { !hasDiscardGuard() }
                    var previousActivity: MainActivity? = null
                    scenario.onActivity {
                        previousActivity = it
                        it.intent = launchIntent
                    }
                    setSystemSetting("system", "font_scale", "1.85")
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        var recreated = false
                        scenario.onActivity {
                            recreated = it !== previousActivity && it.resources.configuration.fontScale == 1.85f
                        }
                        recreated
                    }
                    hideSharedIme(scenario)
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        var ready = false
                        scenario.onActivity {
                            ready = it.window.decorView.hasWindowFocus() && !it.window.decorView.isLayoutRequested
                        }
                        ready
                    }
                    scenario.onActivity { activity ->
                        val composeHost = activity.findViewById<ComposeView>(R.id.design_bottom_sheet)
                        assertTrue("the visible shared host must accept keyboard focus", composeHost.requestFocus())
                    }
                    val traversalFailure = runCatching {
                        val close = compose.onNodeWithText(context.getString(R.string.Close))
                        InstrumentationRegistry.getInstrumentation().uiAutomation
                            .executeShellCommand("input keyevent KEYCODE_TAB").use { descriptor ->
                                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
                            }
                        close.performSemanticsAction(SemanticsActions.RequestFocus) { request -> request() }
                        close.assertIsFocused()
                        close.performKeyInput { pressKey(Key.Tab) }
                    }.exceptionOrNull()
                    if (traversalFailure != null) {
                        val geometry = sheetGeometry(scenario)
                        assertTrue(
                            "keyboard focus traversal must keep the shared form on screen; ${geometry.describe()}",
                            geometry.sheetTop < geometry.rootHeight,
                        )
                        throw traversalFailure
                    }
                    val completedFrames = CountDownLatch(1)
                    val sheetTop = AtomicInteger()
                    val rootHeight = AtomicInteger()
                    scenario.onActivity { activity ->
                        val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                        val root = activity.findViewById<View>(R.id.container)
                        val choreographer = Choreographer.getInstance()
                        var frames = 0
                        choreographer.postFrameCallback(object : Choreographer.FrameCallback {
                            override fun doFrame(frameTimeNanos: Long) {
                                sheetTop.set(sheet.top)
                                rootHeight.set(root.height)
                                frames++
                                if (sheet.top >= root.height || frames >= 120) {
                                    completedFrames.countDown()
                                } else {
                                    choreographer.postFrameCallback(this)
                                }
                            }
                        })
                    }
                    assertTrue("keyboard focus traversal must settle", completedFrames.await(10, TimeUnit.SECONDS))
                    assertTrue(
                        "keyboard focus traversal must keep the shared form on screen: " +
                            "sheetTop=${sheetTop.get()} rootHeight=${rootHeight.get()}",
                        sheetTop.get() < rootHeight.get(),
                    )
                    assertSharedDraftAndCaller(
                        scenario = scenario,
                        draft = editedDraft,
                        selection = editedSelection,
                        requireImeReachability = false,
                    )
                } catch (failure: Throwable) {
                    primaryFailure = failure
                    throw failure
                } finally {
                    cleanupSharedActivity(scenario, launchIntent)
                }
            }
        } catch (failure: Throwable) {
            if (primaryFailure == null) primaryFailure = failure
            throw failure
        } finally {
            restoreSystemSettings(
                primaryFailure = primaryFailure,
                originalShowImeWithHardwareKeyboard = originalShowImeWithHardwareKeyboard,
                originalFontScale = originalFontScale,
            )
        }
    }

    @Test
    fun mouseWheelScrollsSharedContentWithoutMovingTheNativeSheet() {
        val originalFontScale = readSystemSetting("system", "font_scale")
        val originalShowImeWithHardwareKeyboard =
            readSystemSetting("secure", SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        var primaryFailure: Throwable? = null
        try {
            ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
                try {
                    setSystemSetting("system", "font_scale", "2.0")
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        var fontScale = 0f
                        scenario.onActivity { activity -> fontScale = activity.resources.configuration.fontScale }
                        fontScale == 2f
                    }
                    deliverSharedContent(scenario)
                    val (draft, selection) = createDirtyWebsiteDraft(scenario)
                    hideSharedIme(scenario)
                    assertSharedDraftAndCaller(scenario, draft, selection, requireImeReachability = false)
                    val body = compose.onNode(sharedBodyScroll(draft), useUnmergedTree = true)
                    val initialRange = body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                    assertTrue("the shared body must have scrollable content", initialRange.maxValue() > 0f)
                    body.performSemanticsAction(SemanticsActions.ScrollBy) { scrollBy ->
                        scrollBy(0f, -initialRange.maxValue())
                    }
                    compose.waitForIdle()
                    val bodyNode = body.fetchSemanticsNode()
                    val beforeWheel = bodyNode.config[SemanticsProperties.VerticalScrollAxisRange].value()
                    assertTrue("the shared body must start at its top: offset=$beforeWheel", beforeWheel <= 1f)
                    val initialWheelTop = sheetGeometry(scenario).sheetTop
                    val wheelDirection = 0.25f
                    val visible = bodyNode.boundsInRoot
                    val origin = bodyNode.positionInRoot
                    val wheelPoint = Offset(visible.right - origin.x - 1f, visible.center.y - origin.y)
                    body.performMouseInput {
                        moveTo(wheelPoint)
                        scroll(wheelDirection)
                    }
                    compose.waitUntil(timeoutMillis = 5_000L) {
                        body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() > beforeWheel + 1f
                    }
                    val afterWheel = body.fetchSemanticsNode()
                        .config[SemanticsProperties.VerticalScrollAxisRange].value()
                    val maxWheelOffset = body.fetchSemanticsNode()
                        .config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
                    assertTrue(
                        "the first wheel event must leave content away from both boundaries: " +
                            "offset=$afterWheel max=$maxWheelOffset",
                        afterWheel > 1f && afterWheel < maxWheelOffset - 1f,
                    )
                    body.performMouseInput { scroll(-wheelDirection / 2f) }
                    val reverseObserved = runCatching {
                        compose.waitUntil(timeoutMillis = 5_000L) {
                            body.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() <
                                afterWheel - 1f ||
                                sheetGeometry(scenario).sheetTop != initialWheelTop ||
                                hasDiscardGuard()
                        }
                    }.isSuccess
                    val afterReverseWheel = body.fetchSemanticsNode()
                        .config[SemanticsProperties.VerticalScrollAxisRange].value()
                    val wheelGeometry = sheetGeometry(scenario)
                    assertTrue(
                        "reverse wheel must move the scrolled content: before=$afterWheel " +
                            "after=$afterReverseWheel; ${wheelGeometry.describe()}",
                        reverseObserved && afterReverseWheel < afterWheel - 1f,
                    )
                    assertEquals("wheel input must not drag the native sheet", BottomSheetBehavior.STATE_EXPANDED, wheelGeometry.state)
                    assertEquals("wheel input must not displace the native sheet", initialWheelTop, wheelGeometry.sheetTop)
                } catch (failure: Throwable) {
                    primaryFailure = failure
                    throw failure
                } finally {
                    cleanupSharedActivity(scenario, launchIntent)
                }
            }
        } catch (failure: Throwable) {
            if (primaryFailure == null) primaryFailure = failure
            throw failure
        } finally {
            restoreSystemSettings(
                primaryFailure = primaryFailure,
                originalShowImeWithHardwareKeyboard = originalShowImeWithHardwareKeyboard,
                originalFontScale = originalFontScale,
            )
        }
    }

    @Test
    fun programmaticCollapsedDirtySharedFormGuardsKeepAndGuardBack() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            try {
                deliverSharedContent(scenario)
                val (draft, selection) = createDirtyWebsiteDraft(scenario)
                hideSharedIme(scenario)

                scenario.onActivity { activity ->
                    val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                    BottomSheetBehavior.from(sheet).state = BottomSheetBehavior.STATE_COLLAPSED
                }
                val collapsedGuarded = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        hasDiscardGuard() ||
                            sheetGeometry(scenario).state == BottomSheetBehavior.STATE_COLLAPSED
                    }
                }.isSuccess
                assertTrue(
                    "explicit stable Collapsed must reach the dirty-draft guard rather than strand the " +
                        "shared form; ${sheetGeometry(scenario).describe()}",
                    collapsedGuarded,
                )
                val guardExpanded = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        hasDiscardGuard() &&
                            sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED
                    }
                }.isSuccess
                assertTrue(
                    "programmatic Collapsed must show the guard and restore expansion; " +
                        sheetGeometry(scenario).describe(),
                    guardExpanded,
                )

                Espresso.pressBack()
                val backRestored = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        !hasDiscardGuard() &&
                            sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED
                    }
                }.isSuccess
                assertTrue(
                    "Back from the discard guard must leave the dirty form expanded; " +
                        sheetGeometry(scenario).describe(),
                    backRestored,
                )
                assertSharedDraftAndCaller(
                    scenario = scenario,
                    draft = draft,
                    selection = selection,
                    requireImeReachability = false,
                )

                scenario.onActivity { activity ->
                    val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                    BottomSheetBehavior.from(sheet).state = BottomSheetBehavior.STATE_COLLAPSED
                }
                val secondGuardExpanded = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        hasDiscardGuard() &&
                            sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED
                    }
                }.isSuccess
                assertTrue(
                    "a second explicit Collapsed must remain guarded; ${sheetGeometry(scenario).describe()}",
                    secondGuardExpanded,
                )
                compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing))
                    .performClick()
                val keepRestored = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        !hasDiscardGuard() &&
                            sheetGeometry(scenario).state == BottomSheetBehavior.STATE_EXPANDED
                    }
                }.isSuccess
                assertTrue(
                    "Keep editing after explicit Collapsed must restore the form; " +
                        sheetGeometry(scenario).describe(),
                    keepRestored,
                )
                assertSharedDraftAndCaller(
                    scenario = scenario,
                    draft = draft,
                    selection = selection,
                    requireImeReachability = false,
                )
            } finally {
                cleanupSharedActivity(scenario, launchIntent)
            }
        }
    }

    @Test
    fun transientCollapsedSharedHierarchyRestoresExpandedWithoutDiscardIntent() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            try {
                deliverSharedContent(scenario)
                val (draft, selection) = createDirtyWebsiteDraft(scenario)
                hideSharedIme(scenario)

                var stateAtRecreation = BottomSheetBehavior.STATE_EXPANDED
                var geometryAtRecreation = "not captured"
                var savedConfirmation: Boolean? = null
                var savedSheetState: Int? = null
                val lifecycleObserver = object : FragmentManager.FragmentLifecycleCallbacks() {
                    override fun onFragmentSaveInstanceState(
                        fm: FragmentManager,
                        f: Fragment,
                        outState: Bundle,
                    ) {
                        if (f is SharedContentFragment) {
                            savedConfirmation = if (outState.containsKey("discard_confirmation")) {
                                outState.getBoolean("discard_confirmation")
                            } else {
                                null
                            }
                            savedSheetState = f.view?.findViewById<View>(R.id.design_bottom_sheet)
                                ?.let { BottomSheetBehavior.from(it).state }
                        }
                    }
                }
                scenario.onActivity { activity ->
                    activity.supportFragmentManager.registerFragmentLifecycleCallbacks(lifecycleObserver, true)
                    val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
                    val behavior = BottomSheetBehavior.from(sheet)
                    behavior.state = BottomSheetBehavior.STATE_COLLAPSED
                    stateAtRecreation = behavior.state
                    geometryAtRecreation = sheetGeometry(activity).describe()
                    // ActivityScenario requires its original launch Intent after warm onNewIntent.
                    activity.intent = launchIntent
                }
                assertEquals(
                    "fixture must save a real native settling state whose Material hierarchy restore " +
                        "normalizes to Collapsed; $geometryAtRecreation",
                    BottomSheetBehavior.STATE_SETTLING,
                    stateAtRecreation,
                )
                scenario.recreate()

                val restoreFailure = runCatching {
                    compose.waitUntil(timeoutMillis = 10_000L) {
                        var sharedExpanded = false
                        scenario.onActivity { activity ->
                            sharedExpanded =
                                navController(activity).currentDestination?.id == R.id.sharedContentFragment &&
                                BottomSheetBehavior.from(
                                    activity.findViewById(R.id.design_bottom_sheet),
                                ).state == BottomSheetBehavior.STATE_EXPANDED
                        }
                        sharedExpanded && !hasDiscardGuard()
                    }
                }.exceptionOrNull()
                var destinationAtFailure: Int? = null
                val guardAtFailure = if (restoreFailure == null) {
                    null
                } else {
                    runCatching {
                        scenario.onActivity {
                            destinationAtFailure = navController(it).currentDestination?.id
                        }
                    }
                    runCatching { hasDiscardGuard() }.getOrNull()
                }
                assertTrue(
                    "restoring a transient native position must normalize to Expanded without " +
                        "inventing a discard attempt; savedConfirmation=$savedConfirmation " +
                        "savedSheetState=$savedSheetState destination=$destinationAtFailure " +
                        "guard=$guardAtFailure failure=$restoreFailure; ${sheetGeometry(scenario).describe()}",
                    restoreFailure == null,
                )
                assertSharedDraftAndCaller(
                    scenario = scenario,
                    draft = draft,
                    selection = selection,
                    requireImeReachability = false,
                )
            } finally {
                cleanupSharedActivity(scenario, launchIntent)
            }
        }
    }

    private fun navController(activity: MainActivity): androidx.navigation.NavController {
        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        return host.navController
    }

    private fun host(activity: MainActivity): NavHostFragment = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment

    /** Waits through native dismissal and NavHost replacement during recreation. */
    private fun awaitDestination(
        scenario: ActivityScenario<MainActivity>,
        destinationId: Int,
    ) {
        val deadline = SystemClock.uptimeMillis() + DISMISSAL_TIMEOUT_MS
        var currentDestinationId: Int? = null
        while (SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { activity ->
                val restoredHost = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as? NavHostFragment
                currentDestinationId = restoredHost?.navController?.currentDestination?.id
            }
            if (currentDestinationId == destinationId) {
                return
            }
            Thread.sleep(250)
        }
        assertEquals(
            "destination $destinationId not reached within $DISMISSAL_TIMEOUT_MS ms, was $currentDestinationId",
            destinationId,
            currentDestinationId,
        )
    }
    private fun deliverSharedContent(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val intent = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, SHARED_URL)
            activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java).apply {
                isAccessible = true
            }.invoke(activity, intent)
        }
        compose.waitUntil(timeoutMillis = 10_000L) {
            var isSharedDestination = false
            scenario.onActivity { activity ->
                isSharedDestination =
                    navController(activity).currentDestination?.id == R.id.sharedContentFragment
            }
            isSharedDestination
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        assertEquals(
            "shared destination must retain the original caller; ${sheetGeometry(scenario).describe()}",
            R.id.animeFragment,
            scenarioCaller(scenario),
        )
    }

    private fun createDirtyWebsiteDraft(
        scenario: ActivityScenario<MainActivity>,
    ): Pair<String, TextRange> {
        compose.onNodeWithText(contextString(R.string.post_share_type_website)).performClick()
        compose.onNodeWithText(contextString(R.string.Apply)).performClick()

        val appliedWebsite = "[$SHARED_URL]($SHARED_URL)"
        compose.onNodeWithText(appliedWebsite).assertIsDisplayed()
        val appliedState = composerState(scenario)
        assertEquals(
            "Website must apply the shared URL as link markup; ${sheetGeometry(scenario).describe()}",
            appliedWebsite,
            appliedState.value.text,
        )
        assertEquals(KeyUtil.LINK_TYPE, appliedState.shareType)
        assertEquals(SHARED_URL, appliedState.sharedValue.text)

        val draft = appliedWebsite.padEnd(DIRTY_DRAFT_LENGTH, 'x')
        compose.onNodeWithText(appliedWebsite).performScrollTo().performTextReplacement(draft)
        compose.onNodeWithText(draft).performTextInputSelection(SHARED_DRAFT_SELECTION)
        compose.waitForIdle()
        val editedState = composerState(scenario)
        assertEquals(draft, editedState.value.text)
        assertEquals(SHARED_DRAFT_SELECTION, editedState.value.selection)
        assertEquals(SHARED_URL, editedState.sharedValue.text)
        assertEquals(KeyUtil.LINK_TYPE, editedState.shareType)
        assertTrue("the exact 95-character Website draft must be dirty", editedState.isDirty)
        assertEquals(DIRTY_DRAFT_LENGTH, draft.length)
        return draft to SHARED_DRAFT_SELECTION
    }

    private fun assertSharedDraftAndCaller(
        scenario: ActivityScenario<MainActivity>,
        draft: String,
        selection: TextRange,
        requireImeReachability: Boolean,
    ) {
        val initialGeometry = sheetGeometry(scenario)
        assertEquals(
            "shared form must be expanded; ${initialGeometry.describe()}",
            BottomSheetBehavior.STATE_EXPANDED,
            initialGeometry.state,
        )
        val initialState = composerState(scenario)
        assertEquals(
            "exact dirty editor text must survive; ${initialGeometry.describe()}",
            draft,
            initialState.value.text,
        )
        assertEquals(
            "exact editor selection must survive; ${initialGeometry.describe()}",
            selection,
            initialState.value.selection,
        )
        assertEquals(SHARED_URL, initialState.sharedValue.text)
        assertEquals(KeyUtil.LINK_TYPE, initialState.shareType)
        assertTrue("retained Website draft must remain dirty", initialState.isDirty)

        assertOriginalCaller(scenario)
        val editor = compose.onNodeWithText(draft).performScrollTo()
        editor.assertIsDisplayed().assertIsEnabled().assertHasClickAction()
        val editorBounds = editor.fetchSemanticsNode().boundsInWindow
        val geometry = sheetGeometry(scenario)
        if (requireImeReachability) {
            val minimumTouchHeight = MIN_TOUCH_TARGET_DP *
                ApplicationProvider.getApplicationContext<android.content.Context>()
                    .resources.displayMetrics.density
            assertTrue(
                "the docked IME must remain visible with a positive bottom inset; " +
                    "editorBounds=$editorBounds; ${geometry.describe()}",
                geometry.imeVisible && geometry.imeBottom > 0,
            )
            assertTrue(
                "the editor must expose at least a 48dp touch viewport above the IME; " +
                    "minimumHeight=$minimumTouchHeight editorBounds=$editorBounds; ${geometry.describe()}",
                editorBounds.height >= minimumTouchHeight &&
                    editorBounds.bottom <= geometry.imeTop,
            )
            editor.performClick().assertIsFocused()
            editor.performTextInputSelection(selection)
            compose.waitForIdle()
            assertEquals(
                "the focused editor must still accept selection input; ${sheetGeometry(scenario).describe()}",
                selection,
                composerState(scenario).value.selection,
            )
        }
    }

    private fun assertOriginalCaller(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val controller = navController(activity)
            assertEquals(
                "shared form must remain the current destination",
                R.id.sharedContentFragment,
                controller.currentDestination?.id,
            )
            assertEquals(
                "shared form must retain its original Anime caller",
                R.id.animeFragment,
                controller.previousBackStackEntry?.destination?.id,
            )
            assertFalse("preserving a shared draft must not finish the task", activity.isFinishing)
        }
    }

    private fun scenarioCaller(scenario: ActivityScenario<MainActivity>): Int? {
        var caller: Int? = null
        scenario.onActivity { activity ->
            caller = navController(activity).previousBackStackEntry?.destination?.id
        }
        return caller
    }

    private fun composerState(activity: MainActivity): FeedComposerViewModel.UiState {
        val fragment = host(activity).childFragmentManager.fragments
            .filterIsInstance<SharedContentFragment>()
            .single()
        return ViewModelProvider(fragment).get(FeedComposerViewModel::class.java).state.value
    }

    private fun composerState(scenario: ActivityScenario<MainActivity>): FeedComposerViewModel.UiState {
        var state: FeedComposerViewModel.UiState? = null
        scenario.onActivity { activity -> state = composerState(activity) }
        return requireNotNull(state)
    }

    private fun sharedBodyScroll(draft: String): SemanticsMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
        hasAnyDescendant(hasText(draft))

    private fun performSharedBodyBoundaryGestures(
        scenario: ActivityScenario<MainActivity>,
        draft: String,
    ): String {
        val body = compose.onNode(sharedBodyScroll(draft), useUnmergedTree = true)
        val offsets = mutableListOf<Float>()
        repeat(MAX_BODY_BOUNDARY_SWIPES) {
            if (hasDiscardGuard()) return "guard shown before gesture; offsets=$offsets"
            val node = body.fetchSemanticsNode()
            val before = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
            val visible = node.boundsInRoot
            val position = node.positionInRoot
            val edgeX = visible.right - position.x - 1f
            val swipeFailure = runCatching {
                body.performTouchInput {
                    swipe(
                        start = Offset(edgeX, visible.top - position.y + 1f),
                        end = Offset(edgeX, visible.bottom - position.y - 1f),
                    )
                }
            }.exceptionOrNull()
            if (swipeFailure != null) {
                return "body-edge swipe failed=${swipeFailure.javaClass.simpleName}: " +
                    "${swipeFailure.message}; offsets=$offsets"
            }
            val settled = runCatching {
                compose.waitUntil(timeoutMillis = 5_000L) {
                    val state = sheetGeometry(scenario).state
                    hasDiscardGuard() ||
                        (
                            state != BottomSheetBehavior.STATE_DRAGGING &&
                                state != BottomSheetBehavior.STATE_SETTLING
                            )
                }
            }.isSuccess
            if (!settled) return "native sheet did not settle; offsets=$offsets"
            if (hasDiscardGuard()) return "guard shown; offsets=$offsets"

            val geometry = sheetGeometry(scenario)
            if (geometry.state == BottomSheetBehavior.STATE_COLLAPSED ||
                geometry.state == BottomSheetBehavior.STATE_HIDDEN
            ) {
                return "native sheet settled without guard; offsets=$offsets; ${geometry.describe()}"
            }
            val after = body.fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange].value()
            offsets += before
            offsets += after
            if (geometry.state != BottomSheetBehavior.STATE_EXPANDED) {
                return "unexpected native outcome; offsets=$offsets; ${geometry.describe()}"
            }
        }
        return "guard absent after $MAX_BODY_BOUNDARY_SWIPES downward body-edge gestures; " +
            "offsets=$offsets; ${sheetGeometry(scenario).describe()}"
    }

    private fun hasDiscardGuard(): Boolean = compose.onAllNodesWithText(contextString(R.string.title_composer_discard))
        .fetchSemanticsNodes().isNotEmpty()

    private fun focusedControl(label: String): Boolean = compose.onAllNodes(
        isFocused() and (hasText(label) or hasAnyDescendant(hasText(label))),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    private fun hideSharedIme(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val inputMethodManager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputMethodManager?.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        compose.waitUntil(timeoutMillis = 5_000L) {
            val geometry = sheetGeometry(scenario)
            !geometry.imeVisible || geometry.imeBottom == 0
        }
    }

    private fun cleanupSharedActivity(
        scenario: ActivityScenario<MainActivity>,
        launchIntent: Intent,
    ) {
        scenario.onActivity { activity ->
            val inputMethodManager = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            inputMethodManager?.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
            activity.setIntent(launchIntent)
        }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun sheetGeometry(scenario: ActivityScenario<MainActivity>): SharedSheetGeometry {
        var geometry: SharedSheetGeometry? = null
        scenario.onActivity { activity -> geometry = sheetGeometry(activity) }
        return requireNotNull(geometry)
    }

    private fun sheetGeometry(activity: MainActivity): SharedSheetGeometry {
        val sheet = activity.findViewById<View>(R.id.design_bottom_sheet)
        val root = activity.findViewById<View>(R.id.container)
        val decor = activity.window.decorView
        val insets = ViewCompat.getRootWindowInsets(decor)
        val imeBottom = insets?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val state = BottomSheetBehavior.from(sheet).state
        return SharedSheetGeometry(
            state = state,
            stateLabel = when (state) {
                BottomSheetBehavior.STATE_DRAGGING -> "DRAGGING"
                BottomSheetBehavior.STATE_SETTLING -> "SETTLING"
                BottomSheetBehavior.STATE_EXPANDED -> "EXPANDED"
                BottomSheetBehavior.STATE_COLLAPSED -> "COLLAPSED"
                BottomSheetBehavior.STATE_HIDDEN -> "HIDDEN"
                else -> "UNKNOWN"
            },
            sheetTop = sheet.top,
            sheetHeight = sheet.height,
            rootHeight = root.height,
            windowHeight = decor.height,
            imeVisible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true,
            imeBottom = imeBottom,
            imeTop = decor.height - imeBottom,
            fontScale = activity.resources.configuration.fontScale,
        )
    }

    private data class SharedSheetGeometry(
        val state: Int,
        val stateLabel: String,
        val sheetTop: Int,
        val sheetHeight: Int,
        val rootHeight: Int,
        val windowHeight: Int,
        val imeVisible: Boolean,
        val imeBottom: Int,
        val imeTop: Int,
        val fontScale: Float,
    ) {
        fun describe(): String = "state=$stateLabel($state) sheetTop=$sheetTop sheetHeight=$sheetHeight " +
            "rootHeight=$rootHeight windowHeight=$windowHeight fontScale=$fontScale " +
            "imeVisible=$imeVisible imeBottomPx=$imeBottom imeTopWindowPx=$imeTop"
    }

    private fun readSystemSetting(namespace: String, key: String): String = InstrumentationRegistry.getInstrumentation().uiAutomation
        .executeShellCommand("settings get $namespace $key").use { descriptor ->
            ParcelFileDescriptor.AutoCloseInputStream(descriptor)
                .use { it.readBytes().decodeToString().trim() }
        }

    private fun setSystemSetting(namespace: String, key: String, value: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("settings put $namespace $key $value").use { descriptor ->
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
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
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("settings delete $namespace $key").use { descriptor ->
                    ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
                }
        } else {
            setSystemSetting(namespace, key, originalValue)
        }
        check(readSystemSetting(namespace, key) == originalValue) {
            "Failed to restore $namespace.$key: expected=$originalValue " +
                "actual=${readSystemSetting(namespace, key)}"
        }
    }

    private fun contextString(resourceId: Int): String = ApplicationProvider.getApplicationContext<android.content.Context>().getString(resourceId)

    private companion object {
        const val SHARED_URL = "https://example.com"
        const val DIRTY_DRAFT_LENGTH = 95
        const val MIN_TOUCH_TARGET_DP = 48f
        const val MAX_BODY_BOUNDARY_SWIPES = 8
        const val SHOW_IME_WITH_HARDWARE_KEYBOARD_SETTING = "show_ime_with_hard_keyboard"
        const val UNSET_SETTING = "null"
        val SHARED_DRAFT_SELECTION = TextRange(8, 24)
        const val DISMISSAL_TIMEOUT_MS = 30_000L
    }
}
