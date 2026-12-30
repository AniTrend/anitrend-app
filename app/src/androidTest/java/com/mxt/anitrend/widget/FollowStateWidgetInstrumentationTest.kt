@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.user.UserRow
import com.mxt.anitrend.ui.user.UserRowUiState
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FollowStateWidgetInstrumentationTest {
    @Test
    @OptIn(ExperimentalTestApi::class)
    fun missingCurrentUserHidesFollowAction() {
        val user = UserBase(name = "Follow target", isFollowing = false).apply { id = 7L }

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                UserRow(
                                    state = UserRowUiState(
                                        model = user,
                                        name = user.name,
                                        avatar = user.avatar,
                                        isFollowing = false,
                                    ),
                                    currentUser = null,
                                    onToggleFollow = {},
                                    onClick = {},
                                )
                            }
                        }
                    },
                )
            }
            waitForIdle()

            onNodeWithText("Follow target").assertIsDisplayed()
            onNodeWithText(hostActivity.getString(R.string.follow)).assertDoesNotExist()
        }
    }
}
