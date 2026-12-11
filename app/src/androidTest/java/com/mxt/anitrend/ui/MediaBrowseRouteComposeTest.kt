@file:Suppress("UnstableApiUsage", "UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.ui.mediabrowse.MEDIA_BROWSE_CARD_TAG
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.list.MediaBrowseFragment
import com.mxt.anitrend.viewmodel.MediaBrowseViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.hamcrest.Matchers.not
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class MediaBrowseRouteComposeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var originalRepository: BrowseRepository
    private lateinit var browseTestRepository: BrowseRepository

    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(
            ApplicationProvider.getApplicationContext(),
            authenticated = false,
        )
        originalRepository = GlobalContext.get().get()
        browseTestRepository = mockk()
        coEvery {
            browseTestRepository.getMediaBrowse(
                any(), 1, any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(),
            )
        } returns Result.success(pageContainer())
        coEvery {
            browseTestRepository.getMediaBrowse(
                any(), 2, any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(),
            )
        } returns Result.success(pageTwoContainer())
        GlobalContext.get().declare(browseTestRepository)
    }

    @After
    fun tearDown() {
        GlobalContext.get().declare(originalRepository)
    }

    @Test
    fun routedBrowseShowsComposeMediaAndOpensTheSelectedMediaDestination() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val launchIntent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA_BROWSE)
            .putExtra(KeyUtil.arg_mediaType, KeyUtil.ANIME)

        ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
            composeRule.waitUntil(60_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Routed Browse Target 0").assertIsDisplayed()
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(R.id.mediaBrowseFragment, host.navController.currentDestination?.id)
            }

            composeRule.onNodeWithText("Routed Browse Target 0").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(R.id.mediaFragment, host.navController.currentDestination?.id)
                assertEquals(501L, host.navController.currentBackStackEntry?.arguments?.getLong(KeyUtil.arg_id))
                assertEquals(KeyUtil.ANIME, host.navController.currentBackStackEntry?.arguments?.getString(KeyUtil.arg_mediaType))
            }
        }
    }

    @Test
    fun statusFilterHeadingMatchesTheBrowseMediaType() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        listOf(
            KeyUtil.ANIME to R.string.anime,
            KeyUtil.MANGA to R.string.manga,
        ).forEach { (mediaType, title) ->
            val launchIntent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA_BROWSE)
                .putExtra(KeyUtil.arg_mediaType, mediaType)

            ActivityScenario.launch<MainActivity>(launchIntent).use { scenario ->
                composeRule.waitUntil(60_000L) {
                    var currentType: String? = null
                    scenario.onActivity { activity ->
                        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                        currentType = host.navController.currentBackStackEntry?.arguments?.getString(KeyUtil.arg_mediaType)
                    }
                    currentType == mediaType &&
                        composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                            .fetchSemanticsNodes().isNotEmpty()
                }
                onView(withId(R.id.action_filter)).perform(click())
                onView(withText(context.getString(R.string.menu_title_status))).perform(click())
                composeRule.onNodeWithText(context.getString(title)).assertIsDisplayed()
                composeRule.onNodeWithText(context.getString(R.string.Cancel)).performClick()
            }
        }
    }

    @Test
    fun rootDiscoveryKeepsResultsVisibleBelowSeasonChips() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            composeRule.waitUntil(60_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Routed Browse Target 0").assertIsDisplayed()
            onView(withId(R.id.action_search)).perform(click())
            onView(withId(R.id.searchTextView)).perform(replaceText("  rOuTeD  "))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().size == 2
            }
            composeRule.onNodeWithText("Routed Browse Target 0").assertIsDisplayed()

            onView(withId(R.id.searchTextView)).perform(replaceText("native-filter"))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithText(context.getString(R.string.layout_empty_response)).assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.try_again)).assertDoesNotExist()
            coVerify(exactly = 1) {
                browseTestRepository.getMediaBrowse(
                    any(), any(), any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }

            scenario.recreate()
            composeRule.waitForIdle()
            onView(withId(R.id.search_layout)).check(matches(isDisplayed()))
            onView(withId(R.id.searchTextView)).check(matches(withText("native-filter")))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            }

            onView(withId(R.id.searchTextView)).perform(replaceText(""))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            closeSoftKeyboard()
            composeRule.onNodeWithText("Routed Browse Target 0").performClick()
            composeRule.waitForIdle()
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                assertEquals(R.id.mediaFragment, host.navController.currentDestination?.id)
                assertEquals(501L, host.navController.currentBackStackEntry?.arguments?.getLong(KeyUtil.arg_id))
            }
            onView(withId(R.id.search_layout)).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun queryEditsAndClearDoNotAppendUntilUserScrolls() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            composeRule.waitUntil(60_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            coVerify(exactly = 1) {
                browseTestRepository.getMediaBrowse(
                    any(), 1, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }
            onView(withId(R.id.action_search)).perform(click())
            onView(withId(R.id.searchTextView)).perform(replaceText("routed"))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().size == 2
            }
            composeRule.waitForIdle()
            coVerify(exactly = 0) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }

            onView(withId(R.id.searchTextView)).perform(replaceText(""))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
            coVerify(exactly = 0) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }
            closeSoftKeyboard()

            composeRule.onNode(
                hasScrollToIndexAction() and hasAnyDescendant(hasTestTag(MEDIA_BROWSE_CARD_TAG)),
            ).performScrollToIndex(29)
            coVerify(timeout = 20_000, exactly = 1) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }
            composeRule.waitUntil(20_000L) {
                var loaded = false
                scenario.onActivity { activity ->
                    val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    val browse = host.childFragmentManager.primaryNavigationFragment as MediaBrowseFragment
                    val state = ViewModelProvider(browse)[MediaBrowseViewModel::class.java].state.value
                    loaded = state is MediaBrowseViewModel.UiState.Success && 2 in state.loadedPages
                }
                loaded
            }
            composeRule.onNode(
                hasScrollToIndexAction() and hasAnyDescendant(hasTestTag(MEDIA_BROWSE_CARD_TAG)),
            ).performScrollToIndex(30)
            composeRule.onNodeWithText("Next Page Browse Series").assertIsDisplayed()
        }
    }

    @Test
    fun lastItemQueryRequiresForwardScrollForPageTwo() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use {
            composeRule.waitUntil(60_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            coVerify(exactly = 1) {
                browseTestRepository.getMediaBrowse(
                    any(), 1, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }

            onView(withId(R.id.action_search)).perform(click())
            onView(withId(R.id.searchTextView)).perform(replaceText("Unrelated Browse Series 29"))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithTag(MEDIA_BROWSE_CARD_TAG, useUnmergedTree = true)
                    .fetchSemanticsNodes().size == 1
            }
            composeRule.onNodeWithText("Unrelated Browse Series 29").assertIsDisplayed()
            coVerify(exactly = 0) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }

            onView(withId(R.id.searchTextView)).perform(replaceText(""))
            composeRule.waitUntil(10_000L) {
                composeRule.onAllNodesWithText("Unrelated Browse Series 29")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitForIdle()
            coVerify(exactly = 0) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }
            closeSoftKeyboard()

            val browseGrid = composeRule.onNode(
                hasScrollToIndexAction() and hasAnyDescendant(hasTestTag(MEDIA_BROWSE_CARD_TAG)),
            )
            browseGrid.performScrollToIndex(0)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Routed Browse Target 0").assertIsDisplayed()
            coVerify(exactly = 0) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }

            browseGrid.performScrollToIndex(29)
            coVerify(timeout = 20_000, exactly = 1) {
                browseTestRepository.getMediaBrowse(
                    any(), 2, any(), any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any(), any(), any(),
                )
            }
        }
    }

    private fun pageContainer(): PageContainer<MediaBase> = PageContainer<MediaBase>().apply {
        pageData = List(30) { index ->
            MediaBase().apply {
                id = 501L + index
                type = KeyUtil.ANIME
                title = MediaTitle(
                    null,
                    null,
                    null,
                    if (index < 2) "Routed Browse Target $index" else "Unrelated Browse Series $index",
                )
                status = KeyUtil.RELEASING
                format = KeyUtil.TV
                episodes = 12
                averageScore = 85
            }
        }
        pageInfo = PageInfo(total = 31, perPage = KeyUtil.PAGING_LIMIT, currentPage = 1).apply {
            setHasNextPage(true)
        }
    }

    private fun pageTwoContainer(): PageContainer<MediaBase> = PageContainer<MediaBase>().apply {
        pageData = listOf(
            MediaBase().apply {
                id = 900L
                type = KeyUtil.ANIME
                title = MediaTitle(null, null, null, "Next Page Browse Series")
                status = KeyUtil.RELEASING
                format = KeyUtil.TV
                episodes = 12
                averageScore = 84
            },
        )
        pageInfo = PageInfo(total = 31, perPage = KeyUtil.PAGING_LIMIT, currentPage = 2).apply {
            setHasNextPage(false)
        }
    }
}
