@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.view.fragment.detail

import android.content.res.Configuration
import android.view.View
import android.widget.FrameLayout
import android.os.LocaleList
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.data.store.user.InMemoryUserStore
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.UserOverviewViewModel
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.noties.markwon.Markwon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileOverviewIdentityComposeTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    @Suppress("DEPRECATION")
    fun largeRtlProfileNameStaysOnOneLineAndFollowRemainsReachable() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val host = requireNotNull(activity)
            val originalConfiguration = Configuration(host.resources.configuration)
            val profileConfiguration = Configuration(originalConfiguration).apply {
                fontScale = 2f
                setLocales(LocaleList.forLanguageTags("ar"))
            }
            host.resources.updateConfiguration(profileConfiguration, host.resources.displayMetrics)
            assertEquals(2f, host.resources.configuration.fontScale)
            assertEquals("ar", host.resources.configuration.locales[0].language)

            val userId = 48L
            val profileName = "OtakuShinichi"
            val user = User().apply {
                id = userId
                name = profileName
                isFollowing = true
            }
            val currentUser = User().apply {
                id = userId + 1
                name = "Viewer"
            }
            val userRepository = mockk<UserRepository>(relaxed = true)
            every { userRepository.cachedCurrentUser } returns currentUser
            coEvery { userRepository.getUserOverview(id = userId, userName = null, asHtml = false) } returns Result.success(user)
            coEvery { userRepository.getFollowing(id = userId, perPage = 1) } returns Result.failure(IllegalStateException())
            coEvery { userRepository.getFollowers(id = userId, perPage = 1) } returns Result.failure(IllegalStateException())
            coEvery { userRepository.getFavouritesCount(id = userId, perPage = 1) } returns Result.failure(IllegalStateException())

            val overviewViewModel = UserOverviewViewModel(
                userRepository = userRepository,
                toggleUserFollowInteractor = mockk<ToggleUserFollowInteractor>(relaxed = true),
                userStore = InMemoryUserStore(),
            )
            val viewModelStore = ViewModelStore().apply { put("profile-overview", overviewViewModel) }
            val section = ProfileOverviewSection(
                activity = host,
                settings = Settings(host),
                markwon = Markwon.builder(host).build(),
                viewModel = overviewViewModel,
                userId = userId,
                userName = null,
                onOpenFavourites = {},
                onOpenUser = {},
            )

            runOnUiThread {
                val container = FrameLayout(host).apply {
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    addView(
                        section.createView(this),
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT,
                        ),
                    )
                }
                host.setContentView(container)
                section.start()
            }

            try {
                waitUntil(timeoutMillis = 5_000) {
                    onAllNodesWithText(profileName, useUnmergedTree = true)
                        .fetchSemanticsNodes().isNotEmpty()
                }
                val layouts = mutableListOf<TextLayoutResult>()
                onNodeWithText(profileName, useUnmergedTree = true)
                    .assertIsDisplayed()
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action -> action(layouts) }
                val nameLayout = layouts.single()
                assertEquals(2f, nameLayout.layoutInput.density.fontScale)
                assertEquals(LayoutDirection.Rtl, nameLayout.layoutInput.layoutDirection)
                assertEquals(1, nameLayout.lineCount)
                assertFalse(nameLayout.isLineEllipsized(0))
                assertEquals(profileName.length, nameLayout.getLineEnd(0))
                assertTrue(nameLayout.getLineRight(0) - nameLayout.getLineLeft(0) <= nameLayout.size.width + 1f)

                val followNodes = onAllNodesWithText(host.getString(R.string.following))
                val followBounds = followNodes.fetchSemanticsNodes().map { it.touchBoundsInRoot }
                val followIndex = followBounds.indices.maxByOrNull { followBounds[it].top }
                    ?: error("Follow action is not exposed")
                val followTarget = followNodes[followIndex]
                    .assertIsDisplayed()
                    .assertHasClickAction()
                    .fetchSemanticsNode().touchBoundsInRoot
                val minimumTarget = 48f * host.resources.displayMetrics.density
                assertTrue(followTarget.width >= minimumTarget)
                assertTrue(followTarget.height >= minimumTarget)
            } finally {
                runOnUiThread {
                    viewModelStore.clear()
                    host.resources.updateConfiguration(originalConfiguration, host.resources.displayMetrics)
                }
            }
        }
    }
}
