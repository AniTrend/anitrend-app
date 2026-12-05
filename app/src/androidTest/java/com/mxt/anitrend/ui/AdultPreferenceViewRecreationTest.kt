package com.mxt.anitrend.ui

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import com.mxt.anitrend.model.entity.container.attribute.PageInfo
import com.mxt.anitrend.model.entity.container.body.PageContainer
import com.mxt.anitrend.repository.BrowseRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.fragment.list.MediaLatestList
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@RunWith(AndroidJUnit4::class)
class AdultPreferenceViewRecreationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun disablingAdultContentWhileViewIsRemovedInvalidatesRetainedLatestResults() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        assumeTrue("Adult-content control is a GitHub-flavor surface", context.resources.getBoolean(R.bool.display_adult_content_pref))
        val koin = GlobalContext.get()
        val settings = koin.get<Settings>()
        val key = context.getString(R.string.pref_key_display_adult_content)
        val hadPreference = settings.contains(key)
        val previous = settings.getBoolean(key, false)
        val authenticated = settings.isAuthenticated
        val originalRepository = koin.get<BrowseRepository>()
        val filters = CopyOnWriteArrayList<Boolean?>()
        val repository = mockk<BrowseRepository>(relaxed = true)
        coEvery { repository.getMediaBrowse(page = any(), perPage = any(), type = any(), sort = any(), isAdult = any()) } coAnswers {
            val filter = arg<Boolean?>(11)
            filters += filter
            Result.success(
                PageContainer<MediaBase>().apply {
                    pageData = listOf(
                        MediaBase().apply {
                            id = 1L
                            type = KeyUtil.ANIME
                            format = KeyUtil.TV
                            status = KeyUtil.FINISHED
                            title = MediaTitle(null, null, null, if (filter == false) "Restricted result" else "Unrestricted result")
                        },
                    )
                    pageInfo = PageInfo().apply { setHasNextPage(false) }
                },
            )
        }
        settings.isAuthenticated = false
        settings.edit(commit = true) { putBoolean(key, true) }
        koin.declare(repository)
        try {
            ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
                var containerId = View.NO_ID
                scenario.onActivity { host ->
                    val container = FrameLayout(host).apply { id = View.generateViewId() }
                    containerId = container.id
                    host.setContentView(container)
                    host.supportFragmentManager.beginTransaction().replace(
                        containerId,
                        MediaLatestList.newInstance(Bundle().apply { putString(KeyUtil.arg_mediaType, KeyUtil.ANIME) }),
                    ).commitNow()
                }
                compose.waitUntil("unrestricted query settles", 10_000) { filters.contains(null) }
                compose.onNodeWithText("Unrestricted result").assertIsDisplayed()
                scenario.onActivity { host ->
                    host.supportFragmentManager.beginTransaction().replace(containerId, Fragment()).addToBackStack("settings").commit()
                    host.supportFragmentManager.executePendingTransactions()
                    settings.edit(commit = true) { putBoolean(key, false) }
                }
                scenario.onActivity { it.supportFragmentManager.popBackStackImmediate() }
                compose.waitUntil("retained query applies disabled adult gate", 10_000) { filters.lastOrNull() == false }
                compose.waitForIdle()
                compose.onNodeWithText("Restricted result").assertIsDisplayed()
                compose.onNodeWithText("Unrestricted result").assertDoesNotExist()
            }
        } finally {
            koin.declare(originalRepository)
            settings.isAuthenticated = authenticated
            settings.edit(commit = true) { if (hadPreference) putBoolean(key, previous) else remove(key) }
        }
    }
}
