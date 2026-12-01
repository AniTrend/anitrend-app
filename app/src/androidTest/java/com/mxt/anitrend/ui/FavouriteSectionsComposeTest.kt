package com.mxt.anitrend.ui

import android.content.Intent
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.Favourite
import com.mxt.anitrend.model.entity.anilist.meta.TitleBase
import com.mxt.anitrend.data.store.favourite.FavouriteStore
import com.mxt.anitrend.data.store.favourite.FavouriteStoreChange
import com.mxt.anitrend.domain.favourite.model.FavouriteKey
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.view.fragment.favourite.FavouriteFragment
import com.mxt.anitrend.viewmodel.MediaFavouritesViewModel
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.koin.core.context.GlobalContext
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.util.KeyUtil
import org.junit.Before
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A late failure from an inactive favourite category must not replace the selected category. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FavouriteSectionsComposeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(
            InstrumentationRegistry.getInstrumentation().targetContext,
            authenticated = true,
        )
    }

    @After
    fun tearDown() {
        TestSessionUtil.setAuthenticated(
            InstrumentationRegistry.getInstrumentation().targetContext,
            authenticated = false,
        )
    }

    @Test
    fun lateAnimeFailureDoesNotReplaceCharacterTab() {
        val koin = GlobalContext.get()
        val originalRepository = koin.get<UserRepository>()
        val animeStarted = CompletableDeferred<Unit>()
        val animeResponse = CompletableDeferred<Result<ConnectionContainer<Favourite>>>()
        val repository = mockk<UserRepository>(relaxed = true)
        coEvery { repository.getAnimeFavourites(any(), any(), any(), any()) } coAnswers {
            animeStarted.complete(Unit)
            animeResponse.await()
        }
        val characterPage = PageContainer<CharacterBase>().apply {
            pageData = listOf(
                CharacterBase().apply {
                    id = 991L
                    name = TitleBase("Kept Character", null, null, null)
                },
            )
            pageInfo = PageInfo().apply { setHasNextPage(false) }
        }
        val characters = ConnectionContainer<Favourite>().apply {
            connection = Favourite().apply { this.characters = characterPage }
        }
        coEvery { repository.getCharacterFavourites(any(), any(), any(), any()) } returns Result.success(characters)
        koin.declare(repository)
        try {
            val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_FAVOURITES)
                .putExtra(KeyUtil.arg_id, 1L)
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil(10_000L) { animeStarted.isCompleted }
                var mediaViewModel: MediaFavouritesViewModel? = null
                scenario.onActivity { activity ->
                    val fragment = requireNotNull(findFavourite(activity.supportFragmentManager.fragments))
                    mediaViewModel = ViewModelProvider(fragment)[MediaFavouritesViewModel::class.java]
                }
                val charactersLabel = InstrumentationRegistry.getInstrumentation().targetContext
                    .getString(R.string.favorites_page_title_characters)
                composeRule.onNodeWithText(charactersLabel).performClick()
                composeRule.waitUntil(10_000L) {
                    composeRule.onAllNodesWithTag("character-row-card", useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                composeRule.onNodeWithText("Kept Character").assertIsDisplayed()
                animeResponse.complete(Result.failure(IllegalStateException("late anime failure")))
                composeRule.waitUntil(10_000L) {
                    mediaViewModel?.state?.value is MediaFavouritesViewModel.UiState.Error
                }
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                composeRule.waitForIdle()
                composeRule.onNodeWithText("Kept Character").assertIsDisplayed()
            }
        } finally {
            animeResponse.cancel()
            koin.declare(originalRepository)
        }
    }

    @Test
    fun committedFavouriteStateOverridesLoadedFlagsAndRendersStoreUpdates() {
        val koin = GlobalContext.get()
        val originalRepository = koin.get<UserRepository>()
        val favouriteStore = koin.get<FavouriteStore>()
        val repository = mockk<UserRepository>(relaxed = true)
        val mediaId = 711L
        val response = ConnectionContainer<Favourite>().apply {
            connection = Favourite().apply {
                anime = PageContainer<MediaBase>().apply {
                    pageData = listOf(media(id = mediaId, isFavourite = true))
                    pageInfo = PageInfo().apply { setHasNextPage(false) }
                }
            }
        }
        coEvery { repository.getAnimeFavourites(any(), any(), any(), any()) } returns Result.success(response)
        koin.declare(repository)

        try {
            runBlocking {
                favouriteStore.clear()
                favouriteStore.apply(
                    FavouriteStoreChange.FavouriteFlagReplaced(
                        key = FavouriteKey.Anime(mediaId),
                        isFavourite = false,
                        revision = 1L,
                    ),
                )
            }
            val intent = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_FAVOURITES)
                .putExtra(KeyUtil.arg_id, 1L)
            ActivityScenario.launch<MainActivity>(intent).use {
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val notFavourite = context.getString(R.string.text_item_not_in_favourites)
                val favourite = context.getString(R.string.text_item_in_favourites)
                val identity = hasText("Own favourite $mediaId")
                val notFavouriteCard = composeRule.onAllNodes(identity and hasContentDescription(notFavourite, substring = true))
                val favouriteCard = composeRule.onAllNodes(identity and hasContentDescription(favourite, substring = true))
                composeRule.waitUntil(10_000L) { notFavouriteCard.fetchSemanticsNodes().isNotEmpty() }

                runBlocking {
                    favouriteStore.apply(
                        FavouriteStoreChange.FavouriteFlagReplaced(
                            key = FavouriteKey.Anime(mediaId),
                            isFavourite = true,
                            revision = 2L,
                        ),
                    )
                }
                composeRule.waitUntil(10_000L) { favouriteCard.fetchSemanticsNodes().isNotEmpty() }
            }
        } finally {
            runBlocking { favouriteStore.clear() }
            koin.declare(originalRepository)
        }
    }

    private fun media(id: Long, isFavourite: Boolean): MediaBase = MediaBase().apply {
        this.id = id
        type = KeyUtil.ANIME
        title = MediaTitle(
            romajiRaw = null,
            englishRaw = null,
            originalRaw = null,
            userPreferredRaw = "Own favourite $id",
        )
        startDate = FuzzyDate(day = 1, month = 1, year = 2024)
        this.isFavourite = isFavourite
    }

    private fun findFavourite(fragments: List<Fragment>): FavouriteFragment? {
        for (fragment in fragments) {
            if (fragment is FavouriteFragment) return fragment
            findFavourite(fragment.childFragmentManager.fragments)?.let { return it }
        }
        return null
    }
}
