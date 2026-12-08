@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.ui.TestSessionUtil
import com.mxt.anitrend.ui.detail.DetailGridRow
import com.mxt.anitrend.ui.detail.DetailGridScrollPosition
import com.mxt.anitrend.ui.detail.DetailListGrid
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetailListSectionRetryComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun longAppendErrorKeepsRetrySeparateAndRetriesTheFailedPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val requestedPages = mutableListOf<Int>()
        val message = "Unable to resolve host \"graphql.anilist.co\": No address associated with hostname"
        val retryLabel = context.getString(R.string.try_again)

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val host = requireNotNull(activity)
            lateinit var section: DetailListSection
            section = DetailListSection(onLoadPage = { page ->
                requestedPages.add(page)
                host.window.decorView.post {
                    section.renderSnapshot(
                        items = listOf(DetailGridRow.Header("loaded-group", "Loaded content", 1)),
                        pageInfo = null,
                        isEmpty = false,
                        emissionIdentity = Any(),
                    )
                }
            })
            runOnUiThread {
                host.setContentView(section.createView(LayoutInflater.from(host), null))
                section.bindQueryState(
                    items = listOf(DetailGridRow.Header("loaded-group", "Loaded content", 1)),
                    pageInfo = null,
                    currentPage = 2,
                    hasLoaded = true,
                    isLoading = false,
                    errorMessage = message,
                    canRequestNextPage = false,
                    emissionIdentity = Any(),
                )
            }
            waitForIdle()

            onNodeWithText("Loaded content").assertIsDisplayed()
            val messageBounds = onNodeWithText(message, useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val retryBounds = onNodeWithText(retryLabel, useUnmergedTree = true)
                .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue("Long error text must not overlap the retry action", messageBounds.bottom <= retryBounds.top)
            val pixels = onNodeWithText(retryLabel, useUnmergedTree = true).captureToImage().toPixelMap()
            val background = pixels[0, 0].luminance()
            val hasReadableForeground = (0 until pixels.width).any { x ->
                (0 until pixels.height).any { y ->
                    val foreground = pixels[x, y].luminance()
                    (maxOf(foreground, background) + 0.05f) / (minOf(foreground, background) + 0.05f) >= 4.5f
                }
            }
            assertTrue("Retry text must contrast with its snackbar background", hasReadableForeground)

            onNodeWithText(retryLabel).assertHasClickAction().performClick()
            runOnIdle { assertEquals(listOf(2), requestedPages) }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun incompleteRestoredViewportLoadsTheNextPageBeforeRestoringItsAnchor() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        TestSessionUtil.setAuthenticated(context, authenticated = false)
        val requestedPages = mutableListOf<Int>()
        val savedState =
            Bundle().apply {
                putInt("role.firstVisibleItemIndex", 2)
                putInt("role.firstVisibleItemScrollOffset", 0)
            }

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val host = requireNotNull(activity)
            lateinit var section: DetailListSection
            section = DetailListSection(onLoadPage = { page ->
                requestedPages.add(page)
                host.window.decorView.post {
                    section.bindQueryState(
                        items =
                        listOf(
                            DetailGridRow.Header("first", "First page", 0),
                            DetailGridRow.Header("second", "Second page", 0),
                            DetailGridRow.Header("anchor", "Deferred anchor", 0),
                        ),
                        pageInfo = PageInfo(total = 3, perPage = 1, currentPage = 2, hasNextPageValue = false),
                        currentPage = 2,
                        hasLoaded = true,
                        isLoading = false,
                        errorMessage = null,
                        canRequestNextPage = false,
                        emissionIdentity = Any(),
                    )
                }
            })
            runOnUiThread {
                host.setContentView(section.createView(LayoutInflater.from(host), null))
                section.restoreState(savedState, "role")
                section.bindQueryState(
                    items = listOf(DetailGridRow.Header("first", "First page", 0)),
                    pageInfo = PageInfo(total = 3, perPage = 1, currentPage = 1, hasNextPageValue = true),
                    currentPage = 1,
                    hasLoaded = true,
                    isLoading = false,
                    errorMessage = null,
                    canRequestNextPage = true,
                    emissionIdentity = Any(),
                )
            }
            waitUntil("Deferred anchor is restored", 10_000L) {
                onAllNodesWithText("Deferred anchor").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Deferred anchor").assertIsDisplayed()
            runOnIdle { assertEquals(listOf(2), requestedPages) }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun restoringAResetViewportDoesNotLoadFromThePreviousGridPosition() {
        val gridState = LazyGridState()
        val visible = mutableStateOf(true)
        val pending = mutableStateOf<DetailGridScrollPosition?>(null)
        val rows = (0 until 30).map { DetailGridRow.Header("row:$it", "Row $it", 0) }
        var loadRequests = 0

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val host = requireNotNull(activity)
            runOnUiThread {
                val composeHost = ComposeView(host)
                composeHost.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                composeHost.setContent {
                    AniTrendTheme {
                        if (visible.value) {
                            DetailListGrid(
                                rows = rows,
                                gridState = gridState,
                                callbackTarget = composeHost,
                                onLoadMore = { loadRequests++ },
                                pendingScrollPosition = pending.value,
                                onScrollPositionRestored = { pending.value = null },
                            )
                        }
                    }
                }
                host.setContentView(composeHost)
            }
            onNode(hasScrollToIndexAction()).performScrollToIndex(29)
            runOnIdle { visible.value = false }
            waitForIdle()
            runOnIdle {
                loadRequests = 0
                pending.value = DetailGridScrollPosition(0, 0)
                visible.value = true
            }
            waitForIdle()
            onNodeWithText("Row 0").assertIsDisplayed()
            runOnIdle { assertEquals(0, loadRequests) }
        }
    }
}
