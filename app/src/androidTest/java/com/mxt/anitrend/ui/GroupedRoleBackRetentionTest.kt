@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.domain.model.CharacterRecord
import com.mxt.anitrend.domain.model.StaffRecord
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.MediaCharacter
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.model.entity.group.RecyclerItem
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.model.CharacterScreenParam
import com.mxt.anitrend.navigation.model.StaffScreenParam
import com.mxt.anitrend.repository.CharacterRepository
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.repository.StaffRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import com.mxt.anitrend.view.fragment.detail.CharacterFragment
import com.mxt.anitrend.view.fragment.detail.MediaFragment
import com.mxt.anitrend.view.fragment.detail.StaffFragment
import com.mxt.anitrend.ui.navigation.MAIN_NAV_DRAWER_LIST_TAG
import com.mxt.anitrend.viewmodel.MediaFormatViewModel
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
@LargeTest
class GroupedRoleBackRetentionTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val detailGrid =
        hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
            !hasTestTag(MAIN_NAV_DRAWER_LIST_TAG)

    @Before
    fun prepareUnauthenticatedSession() {
        TestSessionUtil.setAuthenticated(
            ApplicationProvider.getApplicationContext(),
            authenticated = false,
        )
    }

    @Test
    fun characterAnimeRolesRetainThreePagesAndTvViewportAfterMediaBack() {
        exerciseCharacter(Reentry.MEDIA_BACK)
    }

    @Test
    fun staffMangaRolesRetainThreePagesAndGroupedViewportAfterMediaBack() {
        exerciseStaff(Reentry.MEDIA_BACK)
    }

    @Test
    fun characterAnimeRolesRetainThreePagesAndTvViewportAfterActivityRecreation() {
        exerciseCharacter(Reentry.ACTIVITY_RECREATION)
    }

    @Test
    fun staffMangaRolesRetainThreePagesAndGroupedViewportAfterActivityRecreation() {
        exerciseStaff(Reentry.ACTIVITY_RECREATION)
    }

    @Test
    fun characterRolesSurviveRepeatedRecreationWhileOnwardMediaIsForeground() {
        exerciseCharacter(Reentry.BACKGROUND_RECREATION)
    }

    @Test
    fun staffRolesSurviveRepeatedRecreationWhileOnwardMediaIsForeground() {
        exerciseStaff(Reentry.BACKGROUND_RECREATION)
    }

    @Test
    fun characterAnimeRolesRetainViewportAcrossOrientationChanges() {
        exerciseCharacter(Reentry.ORIENTATION_ROUND_TRIP)
    }

    @Test
    fun staffMangaRolesRetainViewportAcrossOrientationChanges() {
        exerciseStaff(Reentry.ORIENTATION_ROUND_TRIP)
    }

    @Test
    fun characterRoleQuerySwitchDoesNotAppendFromThePreviousViewport() {
        val repositories = installRepositories()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent =
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_CHARACTER)
                    .putScreenParam(CharacterScreenParam(CHARACTER_ID))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("Character destination is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.characterFragment && characterId(scenario) == CHARACTER_ID
                }
                val titles = context.resources.getStringArray(R.array.character_page_titles)
                selectRoleChip(titles[CHARACTER_ANIME_ROLE_INDEX])
                loadFirstThreePages(scenario, repositories.requests, RoleOwner.CHARACTER)
                requestFourthPage(scenario, repositories.requests, RoleOwner.CHARACTER, CHARACTER_ID, MediaType.ANIME)
                composeRule.onNode(detailGrid).performScrollToIndex(4 * KeyUtil.PAGING_LIMIT + 1)

                selectRoleChip(titles[2])
                composeRule.waitUntil("Manga role query is rendered", WAIT_TIMEOUT_MILLIS) {
                    currentRoleSnapshot(scenario, RoleOwner.CHARACTER)?.query?.mediaType == MediaType.MANGA
                }
                selectRoleChip(titles[CHARACTER_ANIME_ROLE_INDEX])
                composeRule.waitUntil("Anime role query is rendered again", WAIT_TIMEOUT_MILLIS) {
                    repositories.requests.count { it.mediaType == MediaType.ANIME && it.page == 1 } == 2 &&
                        currentRoleSnapshot(scenario, RoleOwner.CHARACTER)?.query?.mediaType == MediaType.ANIME
                }
                composeRule.waitForIdle()
                composeRule.onNodeWithText("Anime role media 1").assertIsDisplayed()
                val snapshot = requireNotNull(currentRoleSnapshot(scenario, RoleOwner.CHARACTER))
                assertEquals(1, snapshot.pageInfo?.currentPage)
                assertEquals(KeyUtil.PAGING_LIMIT, mediaIds(snapshot.items).size)
                assertEquals(
                    listOf(
                        MediaType.ANIME to 1,
                        MediaType.ANIME to 2,
                        MediaType.ANIME to 3,
                        MediaType.ANIME to 4,
                        MediaType.MANGA to 1,
                        MediaType.ANIME to 1,
                    ),
                    repositories.requests.map { it.mediaType to it.page },
                )
            }
        } finally {
            repositories.restore()
        }
    }

    private fun exerciseCharacter(reentry: Reentry) {
        val repositories = installRepositories()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent =
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_CHARACTER)
                    .putScreenParam(CharacterScreenParam(CHARACTER_ID))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("Character destination is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.characterFragment && characterId(scenario) == CHARACTER_ID
                }
                val roleLabel = context.resources.getStringArray(R.array.character_page_titles)[CHARACTER_ANIME_ROLE_INDEX]
                selectRoleChip(roleLabel)

                loadFirstThreePages(
                    scenario = scenario,
                    requests = repositories.requests,
                    owner = RoleOwner.CHARACTER,
                )
                val anchorTitle = if (reentry == Reentry.ORIENTATION_ROUND_TRIP) "Role media 49" else CHARACTER_TV_ANCHOR_TITLE
                composeRule.onNode(detailGrid).performScrollToNode(hasText(anchorTitle, ignoreCase = true))
                val before = captureViewport(anchorTitle)
                assertRequests(
                    requests = repositories.requests,
                    owner = RoleOwner.CHARACTER,
                    ownerId = CHARACTER_ID,
                    mediaType = MediaType.ANIME,
                    expectedPages = listOf(1, 2, 3),
                )
                assertCompleteSnapshot(
                    currentRoleSnapshot(scenario, RoleOwner.CHARACTER),
                    currentPage = 3,
                    itemCount = 3 * KeyUtil.PAGING_LIMIT,
                )

                returnToCharacter(scenario, reentry, anchorTitle, CHARACTER_TV_ANCHOR_ID)
                composeRule.waitForIdle()

                assertEquals(R.id.characterFragment, currentDestination(scenario))
                assertEquals(CHARACTER_ID, characterId(scenario))
                assertSelectedRoleChip(roleLabel)
                assertViewportRestored(anchorTitle, before)
                assertRequests(
                    requests = repositories.requests,
                    owner = RoleOwner.CHARACTER,
                    ownerId = CHARACTER_ID,
                    mediaType = MediaType.ANIME,
                    expectedPages = listOf(1, 2, 3),
                )
                assertCompleteSnapshot(
                    currentRoleSnapshot(scenario, RoleOwner.CHARACTER),
                    currentPage = 3,
                    itemCount = 3 * KeyUtil.PAGING_LIMIT,
                )
                requestFourthPage(
                    scenario = scenario,
                    requests = repositories.requests,
                    owner = RoleOwner.CHARACTER,
                    ownerId = CHARACTER_ID,
                    mediaType = MediaType.ANIME,
                )
                if (reentry == Reentry.ORIENTATION_ROUND_TRIP) {
                    assertLandscapeScrollSurvivesPortrait(scenario)
                }
            }
        } finally {
            repositories.restore()
        }
    }

    private fun exerciseStaff(reentry: Reentry) {
        val repositories = installRepositories()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent =
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_STAFF)
                    .putScreenParam(StaffScreenParam(STAFF_ID))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("Staff destination is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.staffFragment && staffId(scenario) == STAFF_ID
                }
                val roleLabel = context.resources.getStringArray(R.array.staff_page_titles)[STAFF_MANGA_ROLE_INDEX]
                selectRoleChip(roleLabel)

                loadFirstThreePages(
                    scenario = scenario,
                    requests = repositories.requests,
                    owner = RoleOwner.STAFF,
                )
                val anchorTitle = if (reentry == Reentry.ORIENTATION_ROUND_TRIP) "Role media 49" else STAFF_MANGA_ANCHOR_TITLE
                composeRule.onNode(detailGrid).performScrollToNode(hasText(anchorTitle, ignoreCase = true))
                val before = captureViewport(anchorTitle)
                assertRequests(
                    requests = repositories.requests,
                    owner = RoleOwner.STAFF,
                    ownerId = STAFF_ID,
                    mediaType = MediaType.MANGA,
                    expectedPages = listOf(1, 2, 3),
                )
                assertCompleteSnapshot(
                    currentRoleSnapshot(scenario, RoleOwner.STAFF),
                    currentPage = 3,
                    itemCount = 3 * KeyUtil.PAGING_LIMIT,
                )

                returnToStaff(scenario, reentry, anchorTitle, STAFF_MANGA_ANCHOR_ID)
                composeRule.waitForIdle()

                assertEquals(R.id.staffFragment, currentDestination(scenario))
                assertEquals(STAFF_ID, staffId(scenario))
                assertSelectedRoleChip(roleLabel)
                assertViewportRestored(anchorTitle, before)
                assertRequests(
                    requests = repositories.requests,
                    owner = RoleOwner.STAFF,
                    ownerId = STAFF_ID,
                    mediaType = MediaType.MANGA,
                    expectedPages = listOf(1, 2, 3),
                )
                assertCompleteSnapshot(
                    currentRoleSnapshot(scenario, RoleOwner.STAFF),
                    currentPage = 3,
                    itemCount = 3 * KeyUtil.PAGING_LIMIT,
                )
                requestFourthPage(
                    scenario = scenario,
                    requests = repositories.requests,
                    owner = RoleOwner.STAFF,
                    ownerId = STAFF_ID,
                    mediaType = MediaType.MANGA,
                )
                if (reentry == Reentry.ORIENTATION_ROUND_TRIP) {
                    assertLandscapeScrollSurvivesPortrait(scenario)
                }
            }
        } finally {
            repositories.restore()
        }
    }

    private fun returnToCharacter(
        scenario: ActivityScenario<MainActivity>,
        reentry: Reentry,
        anchorTitle: String,
        expectedMediaId: Long,
    ) {
        when (reentry) {
            Reentry.MEDIA_BACK, Reentry.BACKGROUND_RECREATION -> {
                composeRule.onNodeWithText(anchorTitle).performClick()
                composeRule.waitUntil("selected media destination is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment && mediaId(scenario) == expectedMediaId
                }
                if (reentry == Reentry.BACKGROUND_RECREATION) {
                    repeat(2) {
                        scenario.recreate()
                        composeRule.waitUntil("onward media survives recreation", WAIT_TIMEOUT_MILLIS) {
                            currentDestination(scenario) == R.id.mediaFragment && mediaId(scenario) == expectedMediaId
                        }
                    }
                }
                Espresso.pressBack()
            }
            Reentry.ACTIVITY_RECREATION -> scenario.recreate()
            Reentry.ORIENTATION_ROUND_TRIP -> rotateRoundTrip(scenario)
        }
        composeRule.waitUntil("Character caller is restored", WAIT_TIMEOUT_MILLIS) {
            currentDestination(scenario) == R.id.characterFragment && characterId(scenario) == CHARACTER_ID
        }
    }

    private fun returnToStaff(
        scenario: ActivityScenario<MainActivity>,
        reentry: Reentry,
        anchorTitle: String,
        expectedMediaId: Long,
    ) {
        when (reentry) {
            Reentry.MEDIA_BACK, Reentry.BACKGROUND_RECREATION -> {
                composeRule.onNodeWithText(anchorTitle).performClick()
                composeRule.waitUntil("selected media destination is open", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment && mediaId(scenario) == expectedMediaId
                }
                if (reentry == Reentry.BACKGROUND_RECREATION) {
                    repeat(2) {
                        scenario.recreate()
                        composeRule.waitUntil("onward media survives recreation", WAIT_TIMEOUT_MILLIS) {
                            currentDestination(scenario) == R.id.mediaFragment && mediaId(scenario) == expectedMediaId
                        }
                    }
                }
                Espresso.pressBack()
            }
            Reentry.ACTIVITY_RECREATION -> scenario.recreate()
            Reentry.ORIENTATION_ROUND_TRIP -> rotateRoundTrip(scenario)
        }
        composeRule.waitUntil("Staff caller is restored", WAIT_TIMEOUT_MILLIS) {
            currentDestination(scenario) == R.id.staffFragment && staffId(scenario) == STAFF_ID
        }
    }

    private fun rotateRoundTrip(scenario: ActivityScenario<MainActivity>) {
        rotateTo(scenario, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        rotateTo(scenario, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
    }

    private fun assertLandscapeScrollSurvivesPortrait(scenario: ActivityScenario<MainActivity>) {
        rotateTo(scenario, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        val movedAnchor = "Role media 80"
        composeRule.onNode(detailGrid).performScrollToNode(hasText(movedAnchor))
        composeRule.onNodeWithText(movedAnchor).assertIsDisplayed()
        rotateTo(scenario, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        composeRule.onNodeWithText(movedAnchor).assertIsDisplayed()
    }

    private fun rotateTo(scenario: ActivityScenario<MainActivity>, requested: Int, expected: Int) {
        var previousActivity = 0
        scenario.onActivity {
            previousActivity = System.identityHashCode(it)
            it.requestedOrientation = requested
        }
        composeRule.waitUntil("activity recreates in orientation $expected", WAIT_TIMEOUT_MILLIS) {
            var ready = false
            scenario.onActivity {
                ready = System.identityHashCode(it) != previousActivity && it.resources.configuration.orientation == expected
            }
            ready
        }
        composeRule.waitForIdle()
    }

    private fun selectRoleChip(label: String) {
        val labelMatcher = hasText(label, ignoreCase = true)
        composeRule.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG).performScrollToNode(labelMatcher)
        composeRule
            .onNode(labelMatcher and hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)))
            .performClick()
    }

    private fun assertSelectedRoleChip(label: String) {
        val labelMatcher = hasText(label, ignoreCase = true) and
            hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG))
        composeRule.onNode(labelMatcher).assertIsSelected()
    }

    private fun loadFirstThreePages(
        scenario: ActivityScenario<MainActivity>,
        requests: List<RoleMediaRequest>,
        owner: RoleOwner,
    ) {
        awaitPage(scenario, requests, owner, 1)
        composeRule.onNode(detailGrid).performScrollToIndex(KeyUtil.PAGING_LIMIT)
        awaitPage(scenario, requests, owner, 2)
        composeRule.onNode(detailGrid).performScrollToIndex(2 * KeyUtil.PAGING_LIMIT)
        awaitPage(scenario, requests, owner, 3)
    }

    private fun awaitPage(
        scenario: ActivityScenario<MainActivity>,
        requests: List<RoleMediaRequest>,
        owner: RoleOwner,
        page: Int,
    ) {
        composeRule.waitUntil("$owner media page $page is rendered", WAIT_TIMEOUT_MILLIS) {
            roleRequests(requests, owner).map { it.page } == (1..page).toList() &&
                currentRoleSnapshot(scenario, owner)?.let { state ->
                    state.pageInfo?.currentPage == page && mediaIds(state.items).size == page * KeyUtil.PAGING_LIMIT
                } == true
        }
    }

    private fun requestFourthPage(
        scenario: ActivityScenario<MainActivity>,
        requests: List<RoleMediaRequest>,
        owner: RoleOwner,
        ownerId: Long,
        mediaType: MediaType,
    ) {
        composeRule.onNode(detailGrid).performScrollToIndex(1 + 3 * KeyUtil.PAGING_LIMIT)
        composeRule.waitUntil("$owner media page four is rendered", WAIT_TIMEOUT_MILLIS) {
            roleRequests(requests, owner).map { it.page } == listOf(1, 2, 3, 4) &&
                currentRoleSnapshot(scenario, owner)?.let { state ->
                    state.pageInfo?.currentPage == 4 && mediaIds(state.items).size == 4 * KeyUtil.PAGING_LIMIT
                } == true
        }
        assertRequests(
            requests = requests,
            owner = owner,
            ownerId = ownerId,
            mediaType = mediaType,
            expectedPages = listOf(1, 2, 3, 4),
        )
    }

    private fun assertRequests(
        requests: List<RoleMediaRequest>,
        owner: RoleOwner,
        ownerId: Long,
        mediaType: MediaType,
        expectedPages: List<Int>,
    ) {
        val selectedRequests = roleRequests(requests, owner)
        assertEquals(expectedPages, selectedRequests.map { it.page })
        assertEquals(expectedPages.size, requests.size)
        selectedRequests.forEach { request ->
            assertEquals(ownerId, request.ownerId)
            assertEquals(mediaType, request.mediaType)
            assertEquals(null, request.onList)
        }
    }

    private fun roleRequests(requests: List<RoleMediaRequest>, owner: RoleOwner): List<RoleMediaRequest> = requests.filter { it.owner == owner }

    private fun assertCompleteSnapshot(
        state: MediaFormatViewModel.UiState.Success?,
        currentPage: Int,
        itemCount: Int,
    ) {
        assertNotNull("role ViewModel must expose its complete accepted snapshot", state)
        requireNotNull(state)
        assertEquals(currentPage, state.pageInfo?.currentPage)
        assertTrue("page $currentPage must remain continuable", state.pageInfo?.hasNextPage() == true)
        assertEquals((1L..itemCount.toLong()).toList(), mediaIds(state.items).sorted())
    }

    private fun mediaIds(items: List<RecyclerItem>): List<Long> = items.filterIsInstance<MediaBase>().map { it.id }

    private fun captureViewport(anchorTitle: String): Viewport {
        composeRule.onNodeWithText(anchorTitle).assertIsDisplayed()
        val anchorBounds = composeRule.onNodeWithText(anchorTitle).fetchSemanticsNode().boundsInRoot
        val gridNodes = composeRule.onAllNodes(detailGrid, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals("the visible detail collection has one vertical lazy grid", 1, gridNodes.size)
        val scrollOffset = gridNodes.single().config[SemanticsProperties.VerticalScrollAxisRange].value()
        return Viewport(anchorBounds, scrollOffset)
    }

    private fun assertViewportRestored(
        anchorTitle: String,
        previous: Viewport,
    ) {
        composeRule.onNodeWithText(anchorTitle).assertIsDisplayed()
        val restored = captureViewport(anchorTitle)
        assertTrue(
            "the stable row returns at the same visible y-position",
            abs(restored.anchorBounds.top - previous.anchorBounds.top) <= VIEWPORT_POSITION_TOLERANCE_PX,
        )
        assertTrue(
            "the stable row returns in the same grid column",
            abs(restored.anchorBounds.left - previous.anchorBounds.left) <= VIEWPORT_POSITION_TOLERANCE_PX,
        )
        assertTrue(
            "the detail grid restores its scroll offset",
            abs(restored.scrollOffset - previous.scrollOffset) <= VIEWPORT_POSITION_TOLERANCE_PX,
        )
    }

    private fun currentRoleSnapshot(
        scenario: ActivityScenario<MainActivity>,
        owner: RoleOwner,
    ): MediaFormatViewModel.UiState.Success? {
        var state: MediaFormatViewModel.UiState.Success? = null
        scenario.onActivity { activity ->
            val fragment = when (owner) {
                RoleOwner.CHARACTER -> findCharacterFragment(activity.supportFragmentManager.fragments)
                RoleOwner.STAFF -> findStaffFragment(activity.supportFragmentManager.fragments)
            }
            if (fragment != null) {
                state = ViewModelProvider(fragment)[MediaFormatViewModel::class.java]
                    .state
                    .value as? MediaFormatViewModel.UiState.Success
            }
        }
        return state
    }

    private fun currentDestination(scenario: ActivityScenario<MainActivity>): Int? {
        var destination: Int? = null
        scenario.onActivity { activity ->
            destination =
                (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment)
                    .navController
                    .currentDestination
                    ?.id
        }
        return destination
    }

    private fun characterId(scenario: ActivityScenario<MainActivity>): Long? {
        var id: Long? = null
        scenario.onActivity { activity ->
            val fragment = findCharacterFragment(activity.supportFragmentManager.fragments)
            id = CharacterFragment.fromBundle(fragment?.arguments)?.characterId
        }
        return id
    }

    private fun staffId(scenario: ActivityScenario<MainActivity>): Long? {
        var id: Long? = null
        scenario.onActivity { activity ->
            val fragment = findStaffFragment(activity.supportFragmentManager.fragments)
            id = StaffFragment.fromBundle(fragment?.arguments)?.staffId
        }
        return id
    }

    private fun mediaId(scenario: ActivityScenario<MainActivity>): Long? {
        var id: Long? = null
        scenario.onActivity { activity ->
            val fragment = findMediaFragment(activity.supportFragmentManager.fragments)
            id = MediaFragment.fromBundle(fragment?.arguments)?.mediaId
        }
        return id
    }

    private fun findCharacterFragment(fragments: List<androidx.fragment.app.Fragment>): CharacterFragment? {
        for (fragment in fragments) {
            if (fragment is CharacterFragment) return fragment
            findCharacterFragment(fragment.childFragmentManager.fragments)?.let { return it }
        }
        return null
    }

    private fun findStaffFragment(fragments: List<androidx.fragment.app.Fragment>): StaffFragment? {
        for (fragment in fragments) {
            if (fragment is StaffFragment) return fragment
            findStaffFragment(fragment.childFragmentManager.fragments)?.let { return it }
        }
        return null
    }

    private fun findMediaFragment(fragments: List<androidx.fragment.app.Fragment>): MediaFragment? {
        for (fragment in fragments) {
            if (fragment is MediaFragment) return fragment
            findMediaFragment(fragment.childFragmentManager.fragments)?.let { return it }
        }
        return null
    }

    private fun installRepositories(): RepositoryOverrides {
        val koin = GlobalContext.get()
        val originalCharacterRepository = koin.get<CharacterRepository>()
        val originalStaffRepository = koin.get<StaffRepository>()
        val originalMediaRepository = koin.get<MediaRepository>()
        val requests = CopyOnWriteArrayList<RoleMediaRequest>()
        val characterRepository = mockk<CharacterRepository>(relaxed = true)
        val staffRepository = mockk<StaffRepository>(relaxed = true)
        val mediaRepository = mockk<MediaRepository>(relaxed = true)

        coEvery { characterRepository.getCharacterBase(any()) } returns
            Result.failure<CharacterRecord>(IllegalStateException("Character base data is outside this route assertion"))
        coEvery { characterRepository.getCharacterOverview(any(), any()) } returns
            Result.failure<MediaCharacter>(IllegalStateException("Character overview is outside this route assertion"))
        coEvery {
            characterRepository.getCharacterMedia(
                id = any(),
                page = any(),
                perPage = any(),
                sort = any(),
                type = any(),
            )
        } coAnswers {
            val args = invocation.args
            val ownerId = args[0] as Long
            val page = requireNotNull(args[1] as? Int)
            val mediaType = args[4] as? MediaType
            requests += RoleMediaRequest(RoleOwner.CHARACTER, ownerId, mediaType, null, page)
            Result.success(groupedMediaPage(page, requireNotNull(mediaType)))
        }

        coEvery { staffRepository.getStaffBase(any()) } returns
            Result.failure<StaffRecord>(IllegalStateException("Staff base data is outside this route assertion"))
        coEvery { staffRepository.getStaffOverview(any(), any()) } returns
            Result.failure<StaffBase>(IllegalStateException("Staff overview is outside this route assertion"))
        coEvery {
            staffRepository.getStaffMedia(
                id = any(),
                onList = any(),
                page = any(),
                perPage = any(),
                sort = any(),
                type = any(),
            )
        } coAnswers {
            val args = invocation.args
            val ownerId = args[0] as Long
            val onList = args[1] as? Boolean
            val page = requireNotNull(args[2] as? Int)
            val mediaType = args[5] as? MediaType
            requests += RoleMediaRequest(RoleOwner.STAFF, ownerId, mediaType, onList, page)
            Result.success(groupedMediaPage(page, requireNotNull(mediaType)))
        }

        coEvery { mediaRepository.getMediaBaseRecord(any(), any(), any()) } returns
            Result.failure<MediaDetailRecord>(IllegalStateException("Media detail data is outside this route assertion"))
        coEvery { mediaRepository.getMediaOverviewRecord(any(), any(), any(), any()) } returns
            Result.failure<MediaOverviewRecord>(IllegalStateException("Media overview is outside this route assertion"))

        koin.declare(characterRepository)
        koin.declare(staffRepository)
        koin.declare(mediaRepository)
        return RepositoryOverrides(requests) {
            koin.declare(originalCharacterRepository)
            koin.declare(originalStaffRepository)
            koin.declare(originalMediaRepository)
        }
    }

    private fun groupedMediaPage(
        page: Int,
        mediaType: MediaType,
    ): ConnectionContainer<PageContainer<MediaBase>> {
        val firstId = (page - 1) * KeyUtil.PAGING_LIMIT + 1
        val format =
            when (mediaType) {
                MediaType.ANIME -> if (page <= 2) "MOVIE" else "TV"
                MediaType.MANGA -> if (page <= 2) "MANGA" else "NOVEL"
                else -> if (page <= 2) "MOVIE" else "TV"
            }
        val records =
            (firstId until firstId + KeyUtil.PAGING_LIMIT).map { id ->
                MediaBase().apply {
                    this.id = id.toLong()
                    title = MediaTitle(null, null, null, fixtureTitle(mediaType, page, id))
                    type = mediaType.name
                    this.format = format
                }
            }
        return ConnectionContainer<PageContainer<MediaBase>>().apply {
            connection =
                PageContainer<MediaBase>().apply {
                    pageData = records
                    pageInfo =
                        PageInfo(
                            total = 4 * KeyUtil.PAGING_LIMIT,
                            perPage = KeyUtil.PAGING_LIMIT,
                            currentPage = page,
                            hasNextPageValue = page < 4,
                        )
                }
        }
    }

    private fun fixtureTitle(
        mediaType: MediaType,
        page: Int,
        id: Int,
    ): String = when {
        mediaType == MediaType.ANIME && page == 1 && id == 1 -> "Anime role media 1"
        mediaType == MediaType.MANGA && page == 1 && id == 1 -> "Manga role media 1"
        mediaType == MediaType.ANIME && page == 3 && id.toLong() == CHARACTER_TV_ANCHOR_ID -> CHARACTER_TV_ANCHOR_TITLE
        mediaType == MediaType.MANGA && page == 3 && id.toLong() == STAFF_MANGA_ANCHOR_ID -> STAFF_MANGA_ANCHOR_TITLE
        else -> "Role media $id"
    }

    private data class RoleMediaRequest(
        val owner: RoleOwner,
        val ownerId: Long,
        val mediaType: MediaType?,
        val onList: Boolean?,
        val page: Int,
    )

    private data class RepositoryOverrides(
        val requests: CopyOnWriteArrayList<RoleMediaRequest>,
        val restore: () -> Unit,
    )

    private data class Viewport(
        val anchorBounds: Rect,
        val scrollOffset: Float,
    )

    private enum class RoleOwner {
        CHARACTER,
        STAFF,
    }

    private enum class Reentry {
        MEDIA_BACK,
        ACTIVITY_RECREATION,
        BACKGROUND_RECREATION,
        ORIENTATION_ROUND_TRIP,
    }

    private companion object {
        const val WAIT_TIMEOUT_MILLIS = 20_000L
        const val CHARACTER_ID = 1_309L
        const val STAFF_ID = 1_411L
        const val CHARACTER_ANIME_ROLE_INDEX = 1
        const val STAFF_MANGA_ROLE_INDEX = 2
        const val CHARACTER_TV_ANCHOR_ID = 43L
        const val STAFF_MANGA_ANCHOR_ID = 43L
        const val CHARACTER_TV_ANCHOR_TITLE = "TV role media 43"
        const val STAFF_MANGA_ANCHOR_TITLE = "Novel role media 43"
        const val VIEWPORT_POSITION_TOLERANCE_PX = 48f
    }
}
