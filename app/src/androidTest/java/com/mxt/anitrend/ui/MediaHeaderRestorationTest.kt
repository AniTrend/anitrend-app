@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.view.children
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.appbar.AppBarLayout
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.domain.model.CharacterRecord
import com.mxt.anitrend.model.entity.anilist.MediaCharacter
import com.mxt.anitrend.model.entity.anilist.edge.CharacterEdge
import com.mxt.anitrend.model.entity.anilist.meta.TitleBase
import com.mxt.anitrend.model.entity.base.CharacterBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.ConnectionContainer
import com.mxt.anitrend.model.entity.container.body.EdgeContainer
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.repository.CharacterRepository
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.ui.navigation.MAIN_NAV_DRAWER_LIST_TAG
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.SINGLE_CHOICE_FILTER_CHIPS_TAG
import com.mxt.anitrend.view.activity.index.MainActivity
import io.mockk.coEvery
import io.mockk.mockk
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
@LargeTest
class MediaHeaderRestorationTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun prepareUnauthenticatedSession() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun collapsedMediaHeaderAndCharacterWindowAnchorSurviveOnwardBack() {
        exerciseRestoration(Reentry.BACK)
    }

    @Test
    fun collapsedMediaHeaderAndCharacterWindowAnchorSurviveForegroundRecreation() {
        exerciseRestoration(Reentry.FOREGROUND_RECREATION)
    }

    @Test
    fun collapsedMediaHeaderAndCharacterWindowAnchorSurviveRepeatedBackgroundRecreation() {
        exerciseRestoration(Reentry.BACKGROUND_RECREATION)
    }

    @Test
    fun terminalCharacterBodyGestureExposesLastRowWithoutBannerDrag() {
        exerciseRestoration(Reentry.BACK, terminalScroll = true)
    }

    private fun exerciseRestoration(reentry: Reentry, terminalScroll: Boolean = false) {
        val koin = GlobalContext.get()
        val originalMedia = koin.get<MediaRepository>()
        val originalCharacter = koin.get<CharacterRepository>()
        val media = mockk<MediaRepository>(relaxed = true)
        val character = mockk<CharacterRepository>(relaxed = true)
        coEvery { media.getMediaBaseRecord(any(), any(), any()) } returns Result.success(
            MediaDetailRecord(
                id = MEDIA_ID,
                idMal = null,
                titleUserPreferred = "Header restoration media",
                type = KeyUtil.ANIME,
                bannerImage = null,
                isFavourite = false,
                siteUrl = null,
                mediaListEntry = null,
            ),
        )
        coEvery { media.getMediaOverviewRecord(any(), any(), any(), any()) } returns
            Result.failure<MediaOverviewRecord>(IllegalStateException("Overview is not selected by this journey"))
        coEvery { media.getMediaCharacters(any(), any(), any(), any(), any(), any()) } returns
            Result.success(characterPage())
        coEvery { character.getCharacterBase(any()) } returns
            Result.failure<CharacterRecord>(IllegalStateException("Onward content is outside the caller restoration assertion"))
        coEvery { character.getCharacterOverview(any(), any()) } returns
            Result.failure<MediaCharacter>(IllegalStateException("Onward content is outside the caller restoration assertion"))
        koin.declare(media)
        koin.declare(character)
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA)
                .putScreenParam(MediaScreenParam(MEDIA_ID, KeyUtil.ANIME))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("Media is foreground", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                val sectionLabel = context.getString(R.string.anime_page_title_characters)
                val sectionChip = hasText(sectionLabel, ignoreCase = true) and
                    hasAnyAncestor(hasTestTag(SINGLE_CHOICE_FILTER_CHIPS_TAG))
                composeRule.onNodeWithTag(SINGLE_CHOICE_FILTER_CHIPS_TAG)
                    .performScrollToNode(hasText(sectionLabel, ignoreCase = true))
                composeRule.onNode(sectionChip).performClick()
                composeRule.waitUntil("Deterministic Characters are rendered", WAIT_TIMEOUT_MILLIS) {
                    composeRule.onAllNodes(hasText("Header character 1")).fetchSemanticsNodes().isNotEmpty()
                }
                val grid = hasScrollToIndexAction() and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and
                    !hasTestTag(MAIN_NAV_DRAWER_LIST_TAG)
                if (terminalScroll) {
                    composeRule.onNode(grid).performScrollToNode(hasText("Header character 30"))
                    lateinit var activity: MainActivity
                    lateinit var refresh: CustomSwipeRefreshLayout
                    val visible = android.graphics.Rect()
                    var headerBefore = 0
                    scenario.onActivity {
                        activity = it
                        mediaAppBar(it).setExpanded(true, false)
                        refresh = it.findViewById<ViewGroup>(R.id.media_section_container)
                            .children.single { child -> child.isShown }
                            .findViewById(R.id.refreshLayout)
                    }
                    composeRule.waitForIdle()
                    scenario.onActivity {
                        headerBefore = mediaAppBar(it).top
                        assertTrue("The character body has a visible native viewport", refresh.getGlobalVisibleRect(visible))
                    }
                    val listTop = composeRule.onNode(grid).fetchSemanticsNode().boundsInWindow.top
                    val visibleBodyHeight = visible.bottom - listTop
                    var headerAfter = headerBefore
                    var nativeLoading = false
                    try {
                        composeRule.onNode(grid).performTouchInput {
                            swipe(
                                start = Offset(center.x, visibleBodyHeight * 0.9f),
                                end = Offset(center.x, visibleBodyHeight * 0.1f),
                                durationMillis = 600,
                            )
                        }
                        InstrumentationRegistry.getInstrumentation().runOnMainSync {
                            headerAfter = mediaAppBar(activity).top
                            nativeLoading = refresh.isLoading()
                        }
                        assertTrue("A body gesture must collapse the expanded header", headerAfter < headerBefore)
                        assertFalse("The terminal gesture must not start native loading", nativeLoading)
                        composeRule.waitForIdle()
                        scenario.onActivity { assertTrue(refresh.getGlobalVisibleRect(visible)) }
                        val lastRow = composeRule.onNodeWithText("Header character 30").fetchSemanticsNode().boundsInWindow
                        assertTrue(
                            "The last character must be wholly within the native viewport: row=$lastRow viewport=$visible",
                            lastRow.top >= visible.top && lastRow.bottom <= visible.bottom,
                        )
                    } finally {
                        InstrumentationRegistry.getInstrumentation().runOnMainSync {
                            (refresh.parent as? ViewGroup)?.removeView(refresh)
                        }
                    }
                    return@use
                }
                scenario.onActivity { activity -> mediaAppBar(activity).setExpanded(false, false) }
                composeRule.waitForIdle()
                composeRule.onNode(grid).performScrollToNode(hasText(ANCHOR_TITLE))
                composeRule.onNodeWithText(ANCHOR_TITLE).assertIsDisplayed()
                val before = windowAnchor()
                var originalHeaderTop = 0
                scenario.onActivity { activity ->
                    originalHeaderTop = mediaAppBar(activity).top
                    assertTrue("The original banner is actually collapsed", originalHeaderTop < 0)
                }

                when (reentry) {
                    Reentry.FOREGROUND_RECREATION -> scenario.recreate()
                    Reentry.BACK, Reentry.BACKGROUND_RECREATION -> {
                        composeRule.onNodeWithText(ANCHOR_TITLE).performClick()
                        composeRule.waitUntil("Onward Character is foreground", WAIT_TIMEOUT_MILLIS) {
                            currentDestination(scenario) == R.id.characterFragment
                        }
                        if (reentry == Reentry.BACKGROUND_RECREATION) {
                            repeat(2) {
                                scenario.recreate()
                                composeRule.waitUntil("Onward Character survives recreation", WAIT_TIMEOUT_MILLIS) {
                                    currentDestination(scenario) == R.id.characterFragment
                                }
                            }
                        }
                        Espresso.pressBack()
                    }
                }
                composeRule.waitUntil("Media caller is foreground again", WAIT_TIMEOUT_MILLIS) {
                    currentDestination(scenario) == R.id.mediaFragment
                }
                composeRule.waitForIdle()
                composeRule.onNode(sectionChip).assertIsSelected()
                composeRule.onNodeWithText(ANCHOR_TITLE).assertIsDisplayed()
                val restored = windowAnchor()
                assertTrue(
                    "Immediate character window anchor must not move when the outer header restores: before=$before after=$restored",
                    abs(restored.top - before.top) <= 2f && abs(restored.left - before.left) <= 2f,
                )
                scenario.onActivity { activity ->
                    assertEquals("The native banner retains its collapse without corrective scrolling", originalHeaderTop, mediaAppBar(activity).top)
                }
            }
        } finally {
            koin.declare(originalMedia)
            koin.declare(originalCharacter)
        }
    }

    private fun windowAnchor(): Rect = composeRule.onNodeWithText(ANCHOR_TITLE).fetchSemanticsNode().boundsInWindow

    private fun mediaAppBar(activity: MainActivity): AppBarLayout = activity.findViewById<View>(R.id.media_banner).parent.parent as AppBarLayout

    private fun currentDestination(scenario: ActivityScenario<MainActivity>): Int? {
        var destination: Int? = null
        scenario.onActivity { activity ->
            destination = (activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment)
                .navController.currentDestination?.id
        }
        return destination
    }

    private fun characterPage(): ConnectionContainer<EdgeContainer<CharacterEdge>> = ConnectionContainer<EdgeContainer<CharacterEdge>>().apply {
        connection = EdgeContainer<CharacterEdge>().apply {
            edges = (1L..30L).map { id ->
                CharacterEdge().apply {
                    role = "MAIN"
                    node = CharacterBase().apply {
                        this.id = id
                        name = TitleBase("Header character $id", null, null, null)
                    }
                }
            }
            pageInfo = PageInfo(total = 30, perPage = 30, currentPage = 1, hasNextPageValue = false)
        }
    }

    private enum class Reentry { BACK, FOREGROUND_RECREATION, BACKGROUND_RECREATION }

    private companion object {
        const val MEDIA_ID = 20L
        const val ANCHOR_TITLE = "Header character 12"
        const val WAIT_TIMEOUT_MILLIS = 20_000L
    }
}
