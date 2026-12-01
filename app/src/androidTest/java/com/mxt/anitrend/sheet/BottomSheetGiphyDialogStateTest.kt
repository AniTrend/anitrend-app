package com.mxt.anitrend.sheet

import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.model.api.retro.base.GiphyService
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.model.entity.giphy.GiphyContainer
import com.mxt.anitrend.model.entity.giphy.Pagination
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.sheet.BottomSheetGiphy
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import retrofit2.Response

@RunWith(AndroidJUnit4::class)
class BottomSheetGiphyDialogStateTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun deferredFailureRetryAndSelectionReachTheComposePicker() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val koin = GlobalContext.get()
        val original = koin.get<GiphyService>()
        val service = mockk<GiphyService>()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var recovered = false
        val gifTitle = "Selected GIF"
        val gif = Giphy(id = "kept", title = gifTitle)
        coEvery { service.getTrending(any(), any(), any(), any()) } coAnswers {
            if (!recovered) {
                started.complete(Unit)
                release.await()
                throw IOException("GIF connection failed")
            }
            Response.success(GiphyContainer(listOf(gif), Pagination(total_count = 1, count = 1)))
        }
        koin.declare(service)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                lateinit var sheet: BottomSheetGiphy
                var selected: Giphy? = null
                scenario.onActivity { host ->
                    sheet = BottomSheetGiphy().apply {
                        arguments = Bundle().apply { putInt(KeyUtil.arg_title, R.string.title_giphy_preview) }
                        onGiphySelected = { selected = it }
                    }
                    sheet.showNow(host.supportFragmentManager, "giphy")
                }
                compose.waitUntil(10_000L) { started.isCompleted }
                compose.onNodeWithContentDescription(context.getString(R.string.Loading)).assertIsDisplayed()

                release.complete(Unit)
                val errorMessage = "GIF connection failed"
                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithText(errorMessage).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(errorMessage).assertIsDisplayed()
                recovered = true
                val retryLabel = context.getString(R.string.try_again)
                compose.onNodeWithText(retryLabel).assertIsDisplayed().performClick()

                compose.waitUntil(10_000L) {
                    compose.onAllNodesWithContentDescription(gifTitle).fetchSemanticsNodes().isNotEmpty()
                }
                val tutorialTitle = context.getString(R.string.title_new_feature)
                if (compose.onAllNodesWithText(tutorialTitle).fetchSemanticsNodes().isNotEmpty()) {
                    compose.onNodeWithText(context.getString(R.string.text_giphy_feature)).assertIsDisplayed()
                    compose.onNodeWithText(context.getString(R.string.Close)).performClick()
                    compose.waitForIdle()
                }
                compose.onNodeWithContentDescription(gifTitle).assertIsDisplayed().performClick()
                compose.waitUntil(10_000L) { selected?.id == "kept" }
                assertEquals("kept", selected?.id)
                coVerify(exactly = 2) { service.getTrending(any(), any(), any(), any()) }
            }
        } finally {
            release.cancel()
            koin.declare(original)
        }
    }
}
