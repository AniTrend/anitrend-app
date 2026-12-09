@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.ImageButton
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.espresso.Root
import androidx.test.espresso.action.GeneralSwipeAction
import androidx.test.espresso.action.Press
import androidx.test.espresso.action.Swipe
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.pressBack
import androidx.test.espresso.action.ViewActions.swipeDown
import androidx.test.espresso.matcher.RootMatchers.isDialog as isEspressoDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.data.mapper.toFeedRecord
import com.mxt.anitrend.data.store.feed.FeedStore
import com.mxt.anitrend.data.store.feed.FeedStoreChange
import com.mxt.anitrend.data.store.feed.InMemoryFeedStore
import com.mxt.anitrend.model.entity.anilist.FeedList
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.navigation.extension.navigateToComment
import com.mxt.anitrend.navigation.model.CommentScreenParam
import com.mxt.anitrend.repository.FeedDetailResult
import com.mxt.anitrend.repository.FeedRepository
import com.mxt.anitrend.view.activity.index.MainActivity
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import org.hamcrest.Description
import org.hamcrest.TypeSafeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class CommentDraftNavigationTest {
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
    fun toolbarUpKeepsDraftAndSelectionAcrossConfirmationAndRecreationThenReturnsToCallerOnDiscard() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                enterDraft(DRAFT_TEXT, DRAFT_SELECTION)

                clickToolbarUp(scenario)
                awaitDiscardConfirmation(context)
                assertCommentAndCaller(scenario, caller)

                scenario.recreate()
                compose.waitForIdle()
                awaitDiscardConfirmation(context)
                assertCommentAndCaller(scenario, caller)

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
                compose.waitForIdle()
                assertCommentAndCaller(scenario, caller)
                assertDraftAndSelection(DRAFT_TEXT, DRAFT_SELECTION)

                clickToolbarUp(scenario)
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                awaitDestination(scenario, caller.destinationId)
                scenario.onActivity { activity ->
                    val controller = navController(activity)
                    assertEquals(caller.entryId, controller.currentBackStackEntry?.id)
                    assertFalse(activity.isFinishing)
                }
            }
        }
    }

    @Test
    fun systemBackKeepsDraftAndSelectionThenExplicitDiscardReturnsToExactCaller() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                enterDraft(DRAFT_TEXT, NONTERMINAL_CARET)
                assertDraftAndSelection(DRAFT_TEXT, NONTERMINAL_CARET)

                dispatchBack()
                awaitDiscardConfirmation(context)
                assertCommentAndCaller(scenario, caller)

                compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
                compose.waitForIdle()
                assertCommentAndCaller(scenario, caller)
                assertDraftAndSelection(DRAFT_TEXT, NONTERMINAL_CARET)

                dispatchBack()
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                awaitDestination(scenario, caller.destinationId)
                scenario.onActivity { activity ->
                    assertEquals(caller.entryId, navController(activity).currentBackStackEntry?.id)
                    assertFalse(activity.isFinishing)
                }
            }
        }
    }

    @Test
    fun dialogBackCancelsExitIntentAndExpandedSheetBackRemainsSheetOwned() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                enterDraft(DRAFT_TEXT, NONTERMINAL_CARET)
                assertDraftAndSelection(DRAFT_TEXT, NONTERMINAL_CARET)

                dispatchBack()
                awaitDiscardConfirmation(context)
                dispatchBack()
                awaitDiscardConfirmationClosed(context)
                assertCommentAndCaller(scenario, caller)
                assertDraftAndSelection(DRAFT_TEXT, NONTERMINAL_CARET)

                expandComposer(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_write)).assertIsDisplayed()
                dispatchBack()
                awaitDiscardConfirmation(context)
                assertCommentAndCaller(scenario, caller)

                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                compose.waitForIdle()
                assertCommentAndCaller(scenario, caller)
                compose.onNodeWithText(DRAFT_TEXT).assertDoesNotExist()
            }
        }
    }

    @Test
    fun nativePreviewDismissKeepRestoresVisibleExpandedEditingWithoutLeavingCaller() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                enterDraft(DRAFT_TEXT, NONTERMINAL_CARET)
                clickToolbarUp(scenario)
                awaitDiscardConfirmation(context)
                dispatchBack()
                awaitDiscardConfirmationClosed(context)
                assertCommentAndCaller(scenario, caller)

                Espresso.closeSoftKeyboard()
                expandComposer(context)
                compose.onNodeWithText(context.getString(R.string.action_preview)).performClick()
                compose.waitForIdle()
                compose.onNodeWithText(context.getString(R.string.action_preview)).assertIsSelected()

                swipeExpandedPreviewDown()
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
                compose.waitForIdle()

                compose.onNodeWithText(context.getString(R.string.action_preview)).assertIsDisplayed().assertIsSelected()
                compose.onNodeWithText(context.getString(R.string.action_composer_write)).performClick()
                val expandedEditor = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                expandedEditor.assertIsDisplayed()
                assertEquals(
                    NONTERMINAL_CARET,
                    expandedEditor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
                )
                expandedEditor.performTextInput("!")
                val editedText = "Reply d!raft"
                assertEquals(editedText, expandedEditor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
                assertCommentAndCaller(scenario, caller)

                dispatchBack()
                awaitDiscardConfirmation(context)
                dispatchBack()
                awaitDiscardConfirmationClosed(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_write)).assertIsDisplayed()
                compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).assertIsDisplayed()

                dispatchBack()
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                compose.waitForIdle()
                assertCommentAndCaller(scenario, caller)
                compose.onNodeWithText(editedText).assertDoesNotExist()
            }
        }
    }

    @Test
    fun selectedReplyTextSurvivesPreviewAndNativeDismissKeep() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                expandComposer(context)
                val editor = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                editor.performTextInput("ABCDEFGH")
                editor.performTextInputSelection(TextRange(0, 2))
                compose.onNodeWithText(context.getString(R.string.action_preview)).performClick()
                compose.waitForIdle()

                swipeExpandedPreviewDown()
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
                compose.waitForIdle()
                compose.onNodeWithText(context.getString(R.string.action_composer_write)).performClick()

                val restoredEditor = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
                assertEquals(
                    TextRange(0, 2),
                    restoredEditor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
                )
                restoredEditor.performTextInput("Z")
                assertEquals("ZCDEFGH", restoredEditor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
                assertCommentAndCaller(scenario, caller)

                dispatchBack()
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                compose.waitForIdle()
                assertCommentAndCaller(scenario, caller)
            }
        }
    }

    @Test
    fun whitespaceOnlyDraftKeepsTheExistingNoConfirmationBackPolicy() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                val caller = pushComment(scenario)
                val placeholder = context.getString(R.string.text_hint_comment)
                compose.onNodeWithText(placeholder).performTextInput(" ")
                compose.waitForIdle()
                compose.onNodeWithText(placeholder).assertDoesNotExist()

                dispatchBack()
                awaitDestination(scenario, caller.destinationId)
                compose.onNodeWithText(context.getString(R.string.title_composer_discard)).assertDoesNotExist()
                scenario.onActivity { activity ->
                    assertEquals(caller.entryId, navController(activity).currentBackStackEntry?.id)
                    assertFalse(activity.isFinishing)
                }
            }
        }
    }

    @Test
    fun coldExternalCommentBackDiscardsDraftAndFinishesTheExternalTask() {
        withCommentFixture {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val externalIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://anilist.co/activity/$FEED_ID"),
            ).setClass(context, MainActivity::class.java)
            ActivityScenario.launch<MainActivity>(externalIntent).use { scenario ->
                awaitDestination(scenario, R.id.commentFragment)
                awaitDraftEditor(context)
                enterDraft(DRAFT_TEXT, DRAFT_SELECTION)

                clickToolbarUp(scenario)
                awaitDiscardConfirmation(context)
                compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                compose.waitUntil(timeoutMillis = UI_TIMEOUT_MS) {
                    scenario.state == Lifecycle.State.DESTROYED
                }
                assertEquals(Lifecycle.State.DESTROYED, scenario.state)
            }
        }
    }

    @Test
    fun offlineRetryRemainsReachableWithImeAndPreservesTheDraftAfterRecovery() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val originalFontScale = shell("settings get system font_scale")
        val originalShowIme = shell("settings get secure show_ime_with_hard_keyboard")
        try {
            shell("settings put system font_scale 2.0")
            shell("settings put secure show_ime_with_hard_keyboard 1")
            compose.waitUntil(10_000L) { context.resources.configuration.fontScale == 2f }
            withOfflineCommentFixture { failNext ->
                ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                    val caller = pushComment(scenario)
                    compose.waitUntil(UI_TIMEOUT_MS) {
                        compose.onAllNodesWithText(OFFLINE_ERROR).fetchSemanticsNodes().isNotEmpty()
                    }
                    val placeholder = context.getString(R.string.text_hint_comment)
                    compose.onNodeWithText(placeholder).performClick().performTextInput(DRAFT_TEXT)
                    compose.onNodeWithText(DRAFT_TEXT).performTextInputSelection(DRAFT_SELECTION)
                    compose.waitUntil(10_000L) {
                        var visible = false
                        scenario.onActivity { activity ->
                            val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
                            visible = insets?.isVisible(WindowInsetsCompat.Type.ime()) == true &&
                                (insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0)
                        }
                        visible
                    }

                    val retry = compose.onNode(hasText(context.getString(R.string.try_again)) and hasClickAction())
                    retry.performScrollTo().assertIsDisplayed()
                    val retryBounds = retry.fetchSemanticsNode().boundsInRoot
                    val minimumTarget = 48f * context.resources.displayMetrics.density - 1f
                    assertTrue("Retry must have a complete 48dp visible target", retryBounds.height >= minimumTarget)
                    retry.performClick()
                    compose.waitUntil(UI_TIMEOUT_MS) {
                        compose.onAllNodesWithText(OFFLINE_RECIPIENT).fetchSemanticsNodes().isNotEmpty()
                    }
                    assertDraftAndSelection(DRAFT_TEXT, DRAFT_SELECTION)

                    failNext.set(true)
                    Espresso.onView(withId(R.id.refreshLayout)).perform(swipeDown())
                    compose.waitUntil(UI_TIMEOUT_MS) {
                        compose.onAllNodesWithText(OFFLINE_ERROR).fetchSemanticsNodes().isNotEmpty()
                    }
                    val origin = compose.onNodeWithTag("comment-origin-$FEED_ID")
                        .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                    assertTrue("The retained thread must keep a visible viewport", origin.height >= minimumTarget)
                    compose.onNodeWithText(OFFLINE_ERROR, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                    val retainedRetry = compose.onNode(hasText(context.getString(R.string.try_again)) and hasClickAction())
                    retainedRetry.performScrollTo().assertIsDisplayed()
                    assertTrue(
                        "The retained-error Retry target must be fully visible",
                        retainedRetry.fetchSemanticsNode().boundsInRoot.height >= minimumTarget,
                    )
                    retainedRetry.performClick()
                    compose.waitUntil(UI_TIMEOUT_MS) {
                        compose.onAllNodesWithText(OFFLINE_ERROR).fetchSemanticsNodes().isEmpty()
                    }
                    assertDraftAndSelection(DRAFT_TEXT, DRAFT_SELECTION)

                    clickToolbarUp(scenario)
                    awaitDiscardConfirmation(context)
                    compose.onNodeWithText(context.getString(R.string.action_composer_keep_editing)).performClick()
                    assertDraftAndSelection(DRAFT_TEXT, DRAFT_SELECTION)
                    clickToolbarUp(scenario)
                    awaitDiscardConfirmation(context)
                    compose.onNodeWithText(context.getString(R.string.action_composer_discard)).performClick()
                    awaitDestination(scenario, caller.destinationId)
                }
            }
        } finally {
            if (originalShowIme == "null") {
                shell("settings delete secure show_ime_with_hard_keyboard")
            } else {
                shell("settings put secure show_ime_with_hard_keyboard $originalShowIme")
            }
            if (originalFontScale == "null") {
                shell("settings delete system font_scale")
            } else {
                shell("settings put system font_scale $originalFontScale")
            }
            compose.waitUntil(10_000L) {
                context.resources.configuration.fontScale == (originalFontScale.toFloatOrNull() ?: 1f)
            }
        }
    }

    private fun withCommentFixture(block: () -> Unit) {
        val koin = GlobalContext.get()
        val originalStore = koin.get<FeedStore>()
        val originalRepository = koin.get<FeedRepository>()
        val isolatedStore: FeedStore = InMemoryFeedStore()
        val feed = FeedList(
            id = FEED_ID,
            type = "TEXT",
            status = "watched",
            text = "Fixture activity",
            replyCount = 0,
        )
        val feedRecord = feed.toFeedRecord(revision = 1L)
        val repository: FeedRepository = mockk()

        runBlocking {
            isolatedStore.apply(
                FeedStoreChange.FeedDetailLoaded(
                    feed = feedRecord,
                    replies = emptyList(),
                ),
            )
        }
        coEvery {
            repository.getFeedListReplyRecords(FEED_ID, false, true, any(), any())
        } returns Result.success(FeedDetailResult(feed = feedRecord, replies = emptyList()))

        koin.declare(isolatedStore)
        koin.declare(repository)
        try {
            block()
        } finally {
            koin.declare(originalRepository)
            koin.declare(originalStore)
        }
    }

    private fun withOfflineCommentFixture(block: (AtomicBoolean) -> Unit) {
        val koin = GlobalContext.get()
        val originalStore = koin.get<FeedStore>()
        val originalRepository = koin.get<FeedRepository>()
        val isolatedStore: FeedStore = InMemoryFeedStore()
        val feed = FeedList(
            id = FEED_ID,
            type = "TEXT",
            status = "watched",
            text = "Fixture activity",
            replyCount = 0,
            user = UserBase(name = OFFLINE_RECIPIENT).apply { id = 7L },
        )
        val feedRecord = feed.toFeedRecord(revision = 1L)
        val repository: FeedRepository = mockk()
        val failNext = AtomicBoolean(true)
        coEvery {
            repository.getFeedListReplyRecords(FEED_ID, false, true, any(), any())
        } coAnswers {
            if (failNext.getAndSet(false)) {
                Result.failure<FeedDetailResult>(IllegalStateException(OFFLINE_ERROR))
            } else {
                isolatedStore.apply(FeedStoreChange.FeedDetailLoaded(feed = feedRecord, replies = emptyList()))
                Result.success(FeedDetailResult(feed = feedRecord, replies = emptyList()))
            }
        }

        koin.declare(isolatedStore)
        koin.declare(repository)
        try {
            block(failNext)
        } finally {
            koin.declare(originalRepository)
            koin.declare(originalStore)
        }
    }

    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command),
    ).bufferedReader().use { it.readText().trim() }

    private fun pushComment(scenario: ActivityScenario<MainActivity>): CallerEntry {
        var caller: CallerEntry? = null
        scenario.onActivity { activity ->
            val controller = navController(activity)
            val entry = controller.currentBackStackEntry
            assertNotNull("MainActivity must expose its real starting destination", entry)
            caller = CallerEntry(
                entryId = checkNotNull(entry).id,
                destinationId = checkNotNull(entry.destination.id),
            )
            controller.navigateToComment(CommentScreenParam(FEED_ID))
        }
        awaitDestination(scenario, R.id.commentFragment)
        awaitDraftEditor(ApplicationProvider.getApplicationContext())
        return checkNotNull(caller)
    }

    private fun enterDraft(text: String, selection: TextRange) {
        val placeholder = ApplicationProvider.getApplicationContext<android.content.Context>()
            .getString(R.string.text_hint_comment)
        compose.onNodeWithText(placeholder).performTextInput(text)
        compose.onNodeWithText(text).performTextInputSelection(selection)
        compose.waitForIdle()
    }

    private fun assertDraftAndSelection(text: String, expectedSelection: TextRange) {
        val editor = compose.onNodeWithText(text)
        editor.assertIsDisplayed()
        val actualSelection = editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
        assertEquals(
            "selection for ${text.length}-character draft",
            expectedSelection,
            actualSelection,
        )
    }

    private fun expandComposer(context: android.content.Context) {
        val expandLabel = context.getString(R.string.description_composer_expand)
        val visibleExpandAction = compose.onAllNodesWithText(expandLabel).fetchSemanticsNodes().isNotEmpty()
        if (!visibleExpandAction) {
            compose.onNodeWithContentDescription(
                context.getString(R.string.composer_more_actions_description),
            ).performClick()
        }
        compose.onNodeWithText(expandLabel).performClick()
        compose.waitForIdle()
    }

    private fun swipeExpandedPreviewDown() {
        Espresso.onView(isRoot()).inRoot(isEspressoDialog()).perform(
            GeneralSwipeAction(
                Swipe.FAST,
                { view ->
                    val location = IntArray(2)
                    view.getLocationOnScreen(location)
                    floatArrayOf(location[0] + view.width * 0.91f, location[1] + view.height * 0.40f)
                },
                { view ->
                    val location = IntArray(2)
                    view.getLocationOnScreen(location)
                    floatArrayOf(location[0] + view.width * 0.91f, location[1] + view.height * 0.93f)
                },
                Press.FINGER,
            ),
        )
    }

    private fun clickToolbarUp(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val navigationButton = toolbarNavButton(activity)
            assertNotNull("Comment destination must expose toolbar Up", navigationButton)
            assertTrue(navigationButton!!.isShown)
            navigationButton.performClick()
        }
    }

    private fun toolbarNavButton(activity: Activity): ImageButton? {
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        val method = Toolbar::class.java.getDeclaredMethod("getNavButtonView")
        method.isAccessible = true
        return method.invoke(toolbar) as? ImageButton
    }

    private val focusedWindowRoot = object : TypeSafeMatcher<Root>() {
        override fun describeTo(description: Description) {
            description.appendText("the focused native window")
        }

        override fun matchesSafely(root: Root): Boolean = root.decorView.hasWindowFocus()
    }

    private fun dispatchBack() {
        Espresso.onView(isRoot()).inRoot(focusedWindowRoot).perform(closeSoftKeyboard())
        Espresso.onView(isRoot()).inRoot(focusedWindowRoot).perform(pressBack())
    }

    private fun awaitDraftEditor(context: android.content.Context) {
        val placeholder = context.getString(R.string.text_hint_comment)
        compose.waitUntil(timeoutMillis = UI_TIMEOUT_MS) {
            compose.onAllNodesWithText(placeholder).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitDiscardConfirmation(context: android.content.Context) {
        val title = context.getString(R.string.title_composer_discard)
        compose.waitUntil(timeoutMillis = UI_TIMEOUT_MS) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(title).assertIsDisplayed()
        InstrumentationRegistry.getInstrumentation().waitForFocusedWindowContainingText(
            text = title,
            windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
            timeoutMillis = UI_TIMEOUT_MS,
        )
    }

    private fun awaitDiscardConfirmationClosed(context: android.content.Context) {
        val title = context.getString(R.string.title_composer_discard)
        compose.waitUntil(timeoutMillis = UI_TIMEOUT_MS) {
            compose.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    private fun awaitDestination(
        scenario: ActivityScenario<MainActivity>,
        destinationId: Int,
    ) {
        compose.waitUntil(timeoutMillis = UI_TIMEOUT_MS) {
            var currentDestination: Int? = null
            scenario.onActivity { activity ->
                currentDestination = navController(activity).currentDestination?.id
            }
            currentDestination == destinationId
        }
    }

    private fun assertCommentAndCaller(
        scenario: ActivityScenario<MainActivity>,
        caller: CallerEntry,
    ) {
        scenario.onActivity { activity ->
            val controller = navController(activity)
            assertEquals(R.id.commentFragment, controller.currentDestination?.id)
            assertEquals(caller.entryId, controller.previousBackStackEntry?.id)
            assertFalse(activity.isFinishing)
        }
    }

    private fun navController(activity: MainActivity): NavController = (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment).navController

    private data class CallerEntry(
        val entryId: String,
        val destinationId: Int,
    )

    private companion object {
        const val FEED_ID = 1L
        const val UI_TIMEOUT_MS = 5_000L
        const val DRAFT_TEXT = "Reply draft"
        const val OFFLINE_RECIPIENT = "Retry Fixture"
        const val OFFLINE_ERROR = "Unable to resolve host \"graphql.anilist.co\": No address associated with hostname"
        val DRAFT_SELECTION = TextRange(2, 7)
        val NONTERMINAL_CARET = TextRange(7)
    }
}
