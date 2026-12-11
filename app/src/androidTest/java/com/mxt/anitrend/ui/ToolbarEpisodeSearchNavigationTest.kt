package com.mxt.anitrend.ui

import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.clearText
import androidx.test.espresso.action.ViewActions.typeText
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.search.MaterialSearchView
import com.mxt.anitrend.model.api.retro.crunchy.EpisodeService
import com.mxt.anitrend.model.entity.crunchy.Channel
import com.mxt.anitrend.model.entity.crunchy.Episode
import com.mxt.anitrend.model.entity.crunchy.Rss
import com.mxt.anitrend.repository.CrunchyrollRepository
import com.mxt.anitrend.ui.navigation.MAIN_NAV_DRAWER_LIST_TAG
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.list.WatchListFragment
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import retrofit2.Response

@RunWith(AndroidJUnit4::class)
class ToolbarEpisodeSearchNavigationTest {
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
    fun toolbarSearchFiltersEpisodesAndClosingRestoresCachedRows() {
        val koin = GlobalContext.get()
        val originalRepository = koin.get<CrunchyrollRepository>()
        val settings = koin.get<Settings>()
        val originalAuthentication = settings.isAuthenticated
        val feed = Rss(
            channel = Channel(
                episode =
                listOf(
                    Episode(title = "First show", link = "https://example.test/first"),
                    Episode(title = "Target show", link = "https://example.test/target"),
                ) + List(8) { Episode(title = "Other episode ${it + 1}", link = "https://example.test/other/$it") } +
                    Episode(title = "Zebra show", link = "https://example.test/zebra") +
                    List(15) { Episode(title = "Later episode ${it + 1}", link = "https://example.test/later/$it") },
            ),
        )
        val latestRequests = AtomicInteger()
        val service = object : EpisodeService {
            override suspend fun getPopularFeed(): Response<Rss> = Response.success(feed)
            override suspend fun getLatestFeed(): Response<Rss> {
                latestRequests.incrementAndGet()
                return Response.success(feed)
            }
            override suspend fun getRssByUrl(link: String?): Response<Rss> = Response.success(feed)
        }
        koin.declare(CrunchyrollRepository(feedService = service, crunchyrollService = service))
        settings.isAuthenticated = false
        try {
            val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_AIRING)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                scenario.onActivity { activity ->
                    val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    host.navController.navigate(
                        R.id.watchListFragment,
                        Bundle().apply {
                            putBoolean(WatchListFragment.ARG_FEED_ROUTE, true)
                        },
                    )
                }
                compose.waitUntil("episode rows render", 20_000L) {
                    textCount("First show") == 1 && textCount("Target show") == 1
                }
                val initialRequests = latestRequests.get()
                val searchShown = CountDownLatch(1)
                scenario.onActivity { activity ->
                    activity.findViewById<MaterialSearchView>(R.id.search_view)
                        .addOnSearchViewListener(object : MaterialSearchView.SearchViewListener {
                            override fun onSearchViewShown() {
                                searchShown.countDown()
                            }

                            override fun onSearchViewClosed() = Unit
                        })
                }
                onView(withId(R.id.action_search)).perform(click())
                assertTrue("native search reveal must finish before typing", searchShown.await(10, TimeUnit.SECONDS))
                onView(withId(R.id.searchTextView)).perform(typeText("target"))
                compose.waitUntil("native toolbar filters the active episode destination", 10_000L) {
                    textCount("First show") == 0 && textCount("Target show") == 1
                }
                compose.onNodeWithText("Target show").assertIsDisplayed()
                onView(withId(R.id.action_up_btn)).perform(click())
                compose.waitUntil("closing search restores cached episode rows", 10_000L) {
                    textCount("First show") == 1 && textCount("Target show") == 1
                }
                onView(withId(R.id.action_filter)).check(doesNotExist())
                compose.onNode(hasScrollToIndexAction() and !hasTestTag(MAIN_NAV_DRAWER_LIST_TAG))
                    .performScrollToIndex(6)
                compose.onNodeWithText("Other episode 5").assertIsDisplayed()
                val secondSearchShown = CountDownLatch(1)
                scenario.onActivity { activity ->
                    activity.findViewById<MaterialSearchView>(R.id.search_view)
                        .addOnSearchViewListener(object : MaterialSearchView.SearchViewListener {
                            override fun onSearchViewShown() {
                                secondSearchShown.countDown()
                            }

                            override fun onSearchViewClosed() = Unit
                        })
                }
                onView(withId(R.id.action_search)).perform(click())
                assertTrue("native search reveal must finish before typing", secondSearchShown.await(10, TimeUnit.SECONDS))
                onView(withId(R.id.searchTextView)).perform(typeText("z"))
                compose.waitUntil("intermediate search match renders", 10_000L) {
                    textCount("Zebra show") == 1
                }
                compose.onNodeWithText("Zebra show").assertIsDisplayed()
                onView(withId(R.id.searchTextView)).perform(typeText("zzzqx"))
                compose.waitUntil("empty episode search renders", 10_000L) {
                    textCount(ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.layout_empty_response)) == 1
                }
                onView(withId(R.id.searchTextView)).perform(clearText())
                compose.waitUntil("clearing search restores the prior episode viewport", 10_000L) {
                    textCount("Other episode 5") == 1
                }
                compose.onNodeWithText("Other episode 5").assertIsDisplayed()

                onView(withId(R.id.searchTextView)).perform(typeText("z"))
                compose.waitUntil("intermediate search match renders again", 10_000L) {
                    textCount("Zebra show") == 1
                }
                onView(withId(R.id.searchTextView)).perform(typeText("zzzqx"))
                compose.waitUntil("empty episode search renders again", 10_000L) {
                    textCount(ApplicationProvider.getApplicationContext<android.content.Context>().getString(R.string.layout_empty_response)) == 1
                }
                onView(withId(R.id.action_up_btn)).perform(click())
                compose.waitUntil("closing search restores the prior episode viewport", 10_000L) {
                    textCount("Other episode 5") == 1
                }
                compose.onNodeWithText("Other episode 5").assertIsDisplayed()
                assertEquals(initialRequests, latestRequests.get())
            }
        } finally {
            settings.isAuthenticated = originalAuthentication
            koin.declare(originalRepository)
        }
    }

    private fun textCount(text: String): Int = compose.onAllNodesWithText(text, useUnmergedTree = true)
        .fetchSemanticsNodes().size
}
