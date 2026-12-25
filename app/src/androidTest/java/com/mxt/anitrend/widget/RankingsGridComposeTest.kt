@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.widget

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.text.RichMarkdownTextView
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.ui.media.RankingsGrid
import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RankingsGridComposeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val rankings = listOf(
        MediaRank(
            rank = 64,
            type = KeyUtil.RATED,
            format = KeyUtil.MANGA,
            year = 2015,
            season = KeyUtil.SUMMER,
            context = "Top Rank",
        ),
        MediaRank(
            rank = 1,
            type = KeyUtil.POPULAR,
            format = KeyUtil.TV,
            context = "Popular",
        ),
    )

    @Test
    fun rankRowsShowFormattedTextAndAccessibleTypeLabels() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            lateinit var hostActivity: ProgressLayoutTestActivity
            scenario.onActivity { hostActivity = it }
            installRankings(hostActivity)
            compose.waitForIdle()

            compose.onNodeWithContentDescription(context.getString(R.string.title_score), useUnmergedTree = true)
                .assertIsDisplayed()
            compose.onNodeWithContentDescription(context.getString(R.string.label_sort_popularity), useUnmergedTree = true)
                .assertIsDisplayed()
            scenario.onActivity { activity ->
                val captions = findRankCaptions(activity)
                assertEquals(2, captions.size)
                val season = activity.getString(R.string.seasons_title_summer)
                val manga = activity.getString(R.string.manga_format_manga)
                val television = activity.getString(R.string.anime_format_tv)
                assertEquals("#64 TOP RANK $season 2015 ($manga)", captions[0].text.toString().trim())
                assertEquals("#1 POPULAR ($television)", captions[1].text.toString().trim())
            }
        }
    }

    @Test
    fun cardAndCaptionClicksAndCardLongClickForwardTheSelectedRank() {
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            val clicked = mutableListOf<MediaRank>()
            val longClicked = mutableListOf<MediaRank>()
            lateinit var hostActivity: ProgressLayoutTestActivity
            scenario.onActivity { hostActivity = it }
            installRankings(
                activity = hostActivity,
                onRankClick = { clicked += it },
                onRankLongClick = { longClicked += it },
            )
            compose.waitForIdle()

            val ratedIcon = compose.onNodeWithContentDescription(
                context.getString(R.string.title_score),
                useUnmergedTree = true,
            ).assertIsDisplayed()
            ratedIcon.performTouchInput { click() }
            scenario.onActivity { activity -> findRankCaptions(activity).first().performClick() }
            ratedIcon.performTouchInput { longClick() }

            compose.runOnIdle {
                assertEquals(listOf(rankings.first(), rankings.first()), clicked)
                assertEquals(listOf(rankings.first()), longClicked)
            }
        }
    }

    private fun installRankings(
        activity: ProgressLayoutTestActivity,
        onRankClick: (MediaRank) -> Unit = {},
        onRankLongClick: (MediaRank) -> Unit = {},
    ) {
        val markwon = createPreviewMarkwon(activity)
        activity.installComposeContent {
            AniTrendTheme {
                RankingsGrid(
                    rankings = rankings,
                    markwon = markwon,
                    onRankClick = onRankClick,
                    onRankLongClick = onRankLongClick,
                )
            }
        }
    }

    private fun findRankCaptions(activity: ProgressLayoutTestActivity): List<RichMarkdownTextView> = buildList {
        fun visit(view: View) {
            if (view is RichMarkdownTextView) add(view)
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(activity.window.decorView)
    }
}
