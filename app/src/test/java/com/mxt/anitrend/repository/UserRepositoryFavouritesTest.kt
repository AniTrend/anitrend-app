package com.mxt.anitrend.repository

import co.anitrend.retrofit.graphql.model.GraphQLData
import co.anitrend.retrofit.graphql.model.request.GraphQLOperationRequest
import co.anitrend.retrofit.graphql.model.GraphQLResponse
import co.anitrend.retrofit.graphql.model.GraphQLResponseError
import com.mxt.anitrend.graphql.generated.AnimeFavourites
import com.mxt.anitrend.graphql.generated.AnimeFavouritesVariables
import com.mxt.anitrend.graphql.generated.MangaFavourites
import com.mxt.anitrend.graphql.generated.MangaFavouritesVariables
import com.mxt.anitrend.graphql.generated.MediaFavouriteFlags
import com.mxt.anitrend.graphql.generated.AnimeFavouritesData
import com.mxt.anitrend.graphql.generated.MangaFavouritesData
import com.mxt.anitrend.graphql.generated.MediaFavouriteFlagsData
import com.mxt.anitrend.graphql.generated.MediaFavouriteFlagsVariables
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.api.retro.anilist.UserService
import com.mxt.anitrend.base.interfaces.dao.BoxQuery
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class UserRepositoryFavouritesTest {
    private lateinit var service: UserService
    private lateinit var repository: UserRepository

    @Before
    fun setUp() {
        service = Mockito.mock(UserService::class.java)
        repository = UserRepository(
            userService = service,
            boxQuery = Mockito.mock(BoxQuery::class.java),
            ioDispatcher = UnconfinedTestDispatcher(),
        )
    }

    @Test
    fun animeFavouritesUseViewerFlagsJoinedByMediaIdentity() = runTest {
        stubAnimePage()
        stubFlags(
            expectedIds = setOf(21, 22),
            response = GraphQLResponse(
                data = GraphQLData.Present(
                    MediaFavouriteFlagsData(
                        page = MediaFavouriteFlagsData.Page(
                            media = listOf(
                                MediaFavouriteFlagsData.PageMedia(id = 22, isFavourite = false),
                                MediaFavouriteFlagsData.PageMedia(id = 21, isFavourite = true),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val result = repository.getAnimeFavourites(id = 99L).getOrThrow()

        assertEquals(
            listOf(21L to true, 22L to false),
            result.connection.anime?.pageData.orEmpty().map { it.id to it.isFavourite },
        )
    }

    @Test
    fun mangaFavouritesDoNotTreatOwnerMembershipAsViewerState() = runTest {
        val request = Mockito.argThat<GraphQLOperationRequest<MangaFavouritesVariables>> { candidate ->
            candidate?.variables?.id == 1
        } ?: MangaFavourites.request(id = 1)
        Mockito.`when`(service.getMangaFavourites(request)).thenReturn(
            Response.success(GraphQLResponse(data = GraphQLData.Present(mangaData()))),
        )
        stubFlags(
            expectedIds = setOf(31, 32),
            response = GraphQLResponse(
                data = GraphQLData.Present(
                    MediaFavouriteFlagsData(
                        page = MediaFavouriteFlagsData.Page(
                            media = listOf(
                                MediaFavouriteFlagsData.PageMedia(id = 32, isFavourite = true),
                                MediaFavouriteFlagsData.PageMedia(id = 31, isFavourite = false),
                            ),
                        ),
                    ),
                ),
            ),
        )

        val result = repository.getMangaFavourites(id = 1L).getOrThrow()

        assertEquals(
            listOf(31L to false, 32L to true),
            result.connection.manga?.pageData.orEmpty().map { it.id to it.isFavourite },
        )
    }

    @Test
    fun viewerFlagFailureDoesNotPublishUntrustedFavouriteCards() = runTest {
        stubAnimePage()
        stubFlags(
            expectedIds = setOf(21, 22),
            response = GraphQLResponse(
                data = GraphQLData.Absent,
                errors = listOf(GraphQLResponseError(message = "Viewer flag read unavailable")),
            ),
        )

        assertTrue(repository.getAnimeFavourites(id = 99L).isFailure)
    }

    @Test
    fun incompleteViewerFlagsCannotBePublishedAsFalse() = runTest {
        stubAnimePage()
        stubFlags(
            expectedIds = setOf(21, 22),
            response = GraphQLResponse(
                data = GraphQLData.Present(
                    MediaFavouriteFlagsData(
                        page = MediaFavouriteFlagsData.Page(
                            media = listOf(
                                MediaFavouriteFlagsData.PageMedia(id = 22, isFavourite = false),
                            ),
                        ),
                    ),
                ),
            ),
        )

        assertTrue(repository.getAnimeFavourites(id = 99L).isFailure)
    }

    private suspend fun stubAnimePage() {
        val request = Mockito.argThat<GraphQLOperationRequest<AnimeFavouritesVariables>> { candidate ->
            candidate?.variables?.id == 99
        } ?: AnimeFavourites.request(id = 99)
        Mockito.`when`(service.getAnimeFavourites(request)).thenReturn(
            Response.success(GraphQLResponse(data = GraphQLData.Present(animeData()))),
        )
    }

    private suspend fun stubFlags(expectedIds: Set<Int>, response: GraphQLResponse<MediaFavouriteFlagsData>) {
        val request = Mockito.argThat<GraphQLOperationRequest<MediaFavouriteFlagsVariables>> { candidate ->
            candidate?.variables?.mediaIds?.toSet() == expectedIds &&
                (candidate.variables?.perPage ?: 0) >= expectedIds.size
        } ?: MediaFavouriteFlags.request(mediaIds = expectedIds.toList(), perPage = expectedIds.size)
        Mockito.`when`(service.getMediaFavouriteFlags(request)).thenReturn(Response.success(response))
    }

    private fun animeData(): AnimeFavouritesData = AnimeFavouritesData(
        user = AnimeFavouritesData.User(
            favourites = AnimeFavouritesData.UserFavourites(
                anime = AnimeFavouritesData.UserFavouritesAnime(
                    nodes = listOf(animeNode(21, false), animeNode(22, true)),
                    pageInfo = null,
                ),
            ),
        ),
    )

    private fun mangaData(): MangaFavouritesData = MangaFavouritesData(
        user = MangaFavouritesData.User(
            favourites = MangaFavouritesData.UserFavourites(
                manga = MangaFavouritesData.UserFavouritesManga(
                    nodes = listOf(mangaNode(31, true), mangaNode(32, false)),
                    pageInfo = null,
                ),
            ),
        ),
    )

    private fun animeNode(id: Int, isFavourite: Boolean) = AnimeFavouritesData.UserFavouritesAnimeNodes(
        averageScore = null,
        bannerImage = null,
        chapters = null,
        coverImage = null,
        endDate = null,
        episodes = null,
        format = null,
        id = id,
        isAdult = false,
        isFavourite = isFavourite,
        meanScore = null,
        mediaListEntry = null,
        nextAiringEpisode = null,
        season = null,
        siteUrl = null,
        startDate = null,
        status = null,
        title = null,
        type = MediaType.ANIME,
        updatedAt = null,
        volumes = null,
    )

    private fun mangaNode(id: Int, isFavourite: Boolean) = MangaFavouritesData.UserFavouritesMangaNodes(
        averageScore = null,
        bannerImage = null,
        chapters = null,
        coverImage = null,
        endDate = null,
        episodes = null,
        format = null,
        id = id,
        isAdult = false,
        isFavourite = isFavourite,
        meanScore = null,
        mediaListEntry = null,
        nextAiringEpisode = null,
        season = null,
        siteUrl = null,
        startDate = null,
        status = null,
        title = null,
        type = MediaType.MANGA,
        updatedAt = null,
        volumes = null,
    )
}
