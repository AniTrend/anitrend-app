@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import co.anitrend.retrofit.graphql.model.GraphQLData
import co.anitrend.retrofit.graphql.model.GraphQLResponse
import co.anitrend.retrofit.graphql.model.request.GraphQLOperationRequest
import com.mxt.anitrend.R
import com.mxt.anitrend.graphql.generated.MediaBrowseData
import com.mxt.anitrend.graphql.generated.MediaBrowseVariables
import com.mxt.anitrend.graphql.generated.MediaFormat
import com.mxt.anitrend.graphql.generated.MediaSort
import com.mxt.anitrend.graphql.generated.MediaStatus
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.api.retro.anilist.BrowseService
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.list.MangaFragment
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import retrofit2.Response

@RunWith(AndroidJUnit4::class)
class MangaSectionRegressionTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun recentlyAddedHidesFilterAndDoesNotInheritMangaSettings() = withBrowseFixture { requests ->
        ActivityScenario.launch<MainActivity>(mainIntent()).use { scenario ->
            openMangaRoot(scenario)
            awaitRenderedMangaRequest(compose, requests, afterRequestCount = 0, recentlyAdded = false)

            lateinit var mangaFragment: MangaFragment
            scenario.onActivity { activity ->
                mangaFragment = currentMangaFragment(activity)
            }
            assertTrue("Manga List starts with Filter enabled", filterMenuVisible(scenario))

            val requestCountBeforeRecent = requests.size
            compose.onNodeWithText(getText(R.string.manga_title_recently_added))
                .assertIsDisplayed()
                .performClick()
            val recentRequest = awaitRenderedMangaRequest(
                compose,
                requests,
                afterRequestCount = requestCountBeforeRecent,
                recentlyAdded = true,
            )

            scenario.onActivity { activity ->
                assertSame("Section changes keep the current MangaFragment", mangaFragment, currentMangaFragment(activity))
            }
            val variables = recentRequest.variables
            assertEquals(
                "Recently Added excludes Settings fallbacks and keeps its own query and menu state",
                listOf(
                    MediaType.MANGA,
                    1,
                    KeyUtil.PAGING_LIMIT,
                    listOf(MediaSort.ID_DESC),
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    false,
                    false,
                ),
                listOf(
                    variables.type,
                    variables.page,
                    variables.perPage,
                    variables.sort,
                    variables.seasonYear,
                    variables.startDateLike,
                    variables.format,
                    variables.status,
                    variables.genres,
                    variables.tags,
                    variables.isAdult,
                    filterMenuVisible(scenario),
                ),
            )
        }
    }

    @Test
    fun mangaListRestoresFilterAndSettingsDefaultsAfterRecentlyAddedRecreation() = withBrowseFixture { requests ->
        ActivityScenario.launch<MainActivity>(mainIntent()).use { scenario ->
            openMangaRoot(scenario)
            awaitRenderedMangaRequest(compose, requests, afterRequestCount = 0, recentlyAdded = false)

            lateinit var initialMangaFragment: MangaFragment
            scenario.onActivity { activity ->
                initialMangaFragment = currentMangaFragment(activity)
            }
            val requestCountBeforeRecent = requests.size
            compose.onNodeWithText(getText(R.string.manga_title_recently_added))
                .assertIsDisplayed()
                .performClick()
            awaitRenderedMangaRequest(
                compose,
                requests,
                afterRequestCount = requestCountBeforeRecent,
                recentlyAdded = true,
            )
            scenario.onActivity { activity ->
                assertSame("Selecting Recently Added keeps the current MangaFragment", initialMangaFragment, currentMangaFragment(activity))
            }

            val requestCountBeforeRecreation = requests.size
            scenario.recreate()
            awaitRenderedMangaRequest(
                compose,
                requests,
                afterRequestCount = requestCountBeforeRecreation,
                recentlyAdded = true,
            )
            assertFalse("Recently Added remains non-filterable after restoration", filterMenuVisible(scenario))

            lateinit var restoredMangaFragment: MangaFragment
            scenario.onActivity { activity ->
                restoredMangaFragment = currentMangaFragment(activity)
            }
            val requestCountBeforeMangaList = requests.size
            compose.onNodeWithText(getText(R.string.manga_title_manga_list))
                .assertIsDisplayed()
                .performClick()
            val mangaListRequest = awaitRenderedMangaRequest(
                compose,
                requests,
                afterRequestCount = requestCountBeforeMangaList,
                recentlyAdded = false,
            )

            scenario.onActivity { activity ->
                assertSame("Returning to Manga List keeps the restored MangaFragment", restoredMangaFragment, currentMangaFragment(activity))
            }
            val variables = mangaListRequest.variables
            assertEquals(
                "Manga List immediately applies its Settings defaults and Filter state",
                listOf(
                    MediaType.MANGA,
                    1,
                    KeyUtil.PAGING_LIMIT,
                    listOf(MediaSort.POPULARITY_DESC),
                    null,
                    "2002%",
                    MediaFormat.MANGA,
                    MediaStatus.FINISHED,
                    listOf("Action"),
                    listOf("Manga"),
                    false,
                    true,
                ),
                listOf(
                    variables.type,
                    variables.page,
                    variables.perPage,
                    variables.sort,
                    variables.seasonYear,
                    variables.startDateLike,
                    variables.format,
                    variables.status,
                    variables.genres,
                    variables.tags,
                    variables.isAdult,
                    filterMenuVisible(scenario),
                ),
            )
        }
    }

    private fun withBrowseFixture(block: (CopyOnWriteArrayList<CapturedBrowseRequest>) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val koin = GlobalContext.get()
        val originalSettings = koin.get<Settings>()
        val originalBrowseRepository = koin.get<BrowseRepository>()
        val savedPreferenceKeys = BROWSE_SETTING_KEYS + context.getString(R.string.pref_key_display_adult_content)
        val savedPreferences = originalSettings.all.filterKeys { it in savedPreferenceKeys }
        val requests = CopyOnWriteArrayList<CapturedBrowseRequest>()
        val responseId = AtomicInteger()

        try {
            TestSessionUtil.setAuthenticated(context, authenticated = false)
            configureBrowseSettings(originalSettings)
            val browseService = mockk<BrowseService>()
            coEvery { browseService.getMediaBrowse(any()) } coAnswers {
                val variables = firstArg<GraphQLOperationRequest<MediaBrowseVariables>>().variables
                    ?: error("Browse request must supply typed variables")
                val id = responseId.incrementAndGet()
                val rowTitle = when {
                    variables.type == MediaType.MANGA && variables.sort == listOf(MediaSort.ID_DESC) -> "Recently Added fixture $id"
                    variables.type == MediaType.MANGA -> "Manga List fixture $id"
                    else -> "Anime fixture $id"
                }
                requests += CapturedBrowseRequest(variables, rowTitle)
                Response.success(
                    GraphQLResponse(
                        data = GraphQLData.Present(
                            MediaBrowseData(
                                page = MediaBrowseData.Page(
                                    media = listOf(catalogMedia(variables.type ?: MediaType.ANIME, id, rowTitle)),
                                    pageInfo = MediaBrowseData.PagePageInfo(
                                        currentPage = 1,
                                        hasNextPage = false,
                                        lastPage = 1,
                                        perPage = KeyUtil.PAGING_LIMIT,
                                        total = 1,
                                    ),
                                ),
                            ),
                        ),
                        errors = emptyList(),
                    ),
                )
            }
            koin.declare(BrowseRepository(browseService = browseService))
            block(requests)
        } finally {
            koin.declare(originalBrowseRepository)
            koin.declare(originalSettings)
            restorePreferences(originalSettings, savedPreferenceKeys, savedPreferences)
        }
    }

    private fun configureBrowseSettings(settings: Settings) {
        settings.isAuthenticated = false
        settings.displayAdultContent = false
        settings.seasonYear = 2002
        settings.mangaFormat = KeyUtil.MANGA
        settings.mediaStatus = KeyUtil.FINISHED
        settings.mediaSort = KeyUtil.POPULARITY
        settings.sortOrder = KeyUtil.DESC
        settings.selectedGenres = mapOf(0 to "Action")
        settings.selectedTags = mapOf(0 to "Manga")
    }

    private fun restorePreferences(
        settings: Settings,
        keys: Set<String>,
        savedPreferences: Map<String, *>,
    ) {
        val editor = settings.edit()
        keys.forEach(editor::remove)
        savedPreferences.forEach { (key, value) ->
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> error("Unsupported saved preference value for $key: $value")
            }
        }
        check(editor.commit())
    }

    private fun openMangaRoot(scenario: ActivityScenario<MainActivity>) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        scenario.onActivity { activity ->
            activity.findViewById<DrawerLayout>(R.id.drawer_layout)
                .openDrawer(GravityCompat.START, false)
        }
        compose.onNodeWithText(context.getString(R.string.drawer_title_manga))
            .assertIsDisplayed()
            .performClick()
        compose.waitUntil(timeoutMillis = 10_000L) {
            var isMangaRoot = false
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                isMangaRoot = host.navController.currentDestination?.id == R.id.mangaFragment
            }
            isMangaRoot
        }
    }

    private fun awaitRenderedMangaRequest(
        composeRule: androidx.compose.ui.test.junit4.ComposeTestRule,
        requests: List<CapturedBrowseRequest>,
        afterRequestCount: Int,
        recentlyAdded: Boolean,
    ): CapturedBrowseRequest {
        var matchedRequest: CapturedBrowseRequest? = null
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            matchedRequest = requests.drop(afterRequestCount).lastOrNull { request ->
                request.variables.type == MediaType.MANGA &&
                    (request.variables.sort == listOf(MediaSort.ID_DESC)) == recentlyAdded
            }
            matchedRequest?.let { request ->
                composeRule.onAllNodesWithText(request.rowTitle, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            } ?: false
        }
        return requireNotNull(matchedRequest)
    }

    private fun currentMangaFragment(activity: MainActivity): MangaFragment {
        val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
        assertEquals(R.id.mangaFragment, host.navController.currentDestination?.id)
        return host.childFragmentManager.fragments
            .filterIsInstance<MangaFragment>()
            .single { it.isVisible }
    }

    private fun filterMenuVisible(scenario: ActivityScenario<MainActivity>): Boolean {
        var visible = false
        scenario.onActivity { activity ->
            val toolbar = requireNotNull(activity.findViewById<Toolbar>(R.id.toolbar))
            visible = requireNotNull(toolbar.menu.findItem(R.id.action_filter)).isVisible
        }
        return visible
    }

    private fun getText(resourceId: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(resourceId)

    private fun catalogMedia(
        type: MediaType,
        id: Int,
        title: String,
    ): MediaBrowseData.PageMedia = MediaBrowseData.PageMedia(
        averageScore = 91,
        bannerImage = null,
        chapters = null,
        coverImage = null,
        endDate = null,
        episodes = null,
        format = if (type == MediaType.MANGA) MediaFormat.MANGA else MediaFormat.TV,
        id = id,
        isAdult = false,
        isFavourite = false,
        meanScore = 91,
        mediaListEntry = null,
        nextAiringEpisode = null,
        season = null,
        siteUrl = null,
        startDate = null,
        status = null,
        title = MediaBrowseData.PageMediaTitle(english = null, native = null, romaji = null, userPreferred = title),
        type = type,
        updatedAt = null,
        volumes = null,
    )

    private data class CapturedBrowseRequest(
        val variables: MediaBrowseVariables,
        val rowTitle: String,
    )

    private companion object {
        val BROWSE_SETTING_KEYS = setOf(
            KeyUtil.arg_seasonYear,
            "_sortOrder",
            "_mediaStatus",
            "_mangaFormat",
            "_mediaSort",
            "_genreFilter",
            "_tagFilter",
            "_isAuthenticated",
            "_freshInstall",
            "_versionCode",
        )

        fun mainIntent() = Intent(
            ApplicationProvider.getApplicationContext<Context>(),
            MainActivity::class.java,
        )
    }
}
