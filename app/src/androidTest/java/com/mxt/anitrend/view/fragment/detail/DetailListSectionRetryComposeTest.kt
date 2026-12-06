@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.view.fragment.detail

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.TestSessionUtil
import com.mxt.anitrend.ui.detail.DetailGridRow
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
}
