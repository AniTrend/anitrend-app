@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.view.fragment.detail

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.util.media.MediaUtil
import com.mxt.anitrend.viewmodel.UserOverviewViewModel
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import java.text.NumberFormat
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileOverviewCountTextComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun countStatesShowLocalizedStatusAndDoNotInventZeroBeforeSuccess() {
        val countState = mutableStateOf<UserOverviewViewModel.CountState>(UserOverviewViewModel.CountState.Loading)

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                Text(countState.value.countText())
                            }
                        }
                    },
                )
            }
            waitForIdle()

            val loadingLabel = hostActivity.getString(R.string.Loading)
            val retryLabel = hostActivity.getString(R.string.Retry)
            val zeroCount = NumberFormat.getIntegerInstance(Locale.getDefault()).format(0)
            onNodeWithText(loadingLabel).assertIsDisplayed()
            onNodeWithText(zeroCount).assertDoesNotExist()

            runOnUiThread { countState.value = UserOverviewViewModel.CountState.Failed }
            waitForIdle()
            onNodeWithText(loadingLabel).assertDoesNotExist()
            onNodeWithText(retryLabel).assertIsDisplayed()
            onNodeWithText(zeroCount).assertDoesNotExist()

            runOnUiThread { countState.value = UserOverviewViewModel.CountState.Loaded(0) }
            waitForIdle()
            onNodeWithText(retryLabel).assertDoesNotExist()
            onNodeWithText(zeroCount).assertIsDisplayed()

            val formattedCount = MediaUtil.getFormattedCount(1_234)
            runOnUiThread { countState.value = UserOverviewViewModel.CountState.Loaded(1_234) }
            waitForIdle()
            onNodeWithText(formattedCount).assertIsDisplayed()
        }
    }
}
