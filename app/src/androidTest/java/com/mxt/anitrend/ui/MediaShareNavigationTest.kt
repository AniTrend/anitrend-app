@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.navigation.fragment.NavHostFragment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.mediadetail.model.MediaDetailRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.navigation.extension.putScreenParam
import com.mxt.anitrend.navigation.model.MediaScreenParam
import com.mxt.anitrend.repository.MediaRepository
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.view.activity.index.MainActivity
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

@LargeTest
@RunWith(AndroidJUnit4::class)
class MediaShareNavigationTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun setUp() {
        TestSessionUtil.setAuthenticated(ApplicationProvider.getApplicationContext(), authenticated = false)
    }

    @Test
    fun rootShareSendsCampaignAsTextWithoutRestrictingReceiversToAUrlScheme() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
            val sent = captureShare {
                scenario.onActivity { activity ->
                    activity.findViewById<Toolbar>(R.id.toolbar).showOverflowMenu()
                }
                onView(withText(R.string.drawer_title_share)).perform(click())
            }
            assertEquals(Intent.ACTION_SEND, sent.action)
            assertEquals("text/plain", sent.type)
            assertNull(sent.data)
            assertEquals(context.getString(R.string.campaign_link), sent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    @Test
    fun mediaShareSendsSelectedMediaInsteadOfTheApplicationCampaign() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val koin = GlobalContext.get()
        val originalMedia = koin.get<MediaRepository>()
        val media = mockk<MediaRepository>(relaxed = true)
        coEvery { media.getMediaBaseRecord(any(), any(), any()) } returns Result.success(
            MediaDetailRecord(
                id = 1L,
                idMal = null,
                titleUserPreferred = "Share fixture",
                type = KeyUtil.ANIME,
                bannerImage = null,
                isFavourite = false,
                siteUrl = "https://anilist.co/anime/1",
                mediaListEntry = null,
            ),
        )
        coEvery { media.getMediaOverviewRecord(any(), any(), any(), any()) } returns
            Result.failure<MediaOverviewRecord>(IllegalStateException("Overview is outside this test"))
        koin.declare(media)
        try {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, MainActivity.ROUTE_MEDIA)
                .putScreenParam(MediaScreenParam(1L, KeyUtil.ANIME))
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                composeRule.waitUntil("Media detail is rendered", 10_000) {
                    composeRule.onAllNodes(hasText("Share fixture")).fetchSemanticsNodes().isNotEmpty()
                }
                scenario.onActivity { activity ->
                    val host = activity.supportFragmentManager.findFragmentById(R.id.main_nav_host) as NavHostFragment
                    assertEquals(R.id.mediaFragment, host.navController.currentDestination?.id)
                }
                val sent = captureShare { onView(withId(R.id.action_share)).perform(click()) }
                assertEquals(Intent.ACTION_SEND, sent.action)
                assertEquals("text/plain", sent.type)
                assertNull(sent.data)
                assertEquals("Share fixture - https://anilist.co/anime/1", sent.getStringExtra(Intent.EXTRA_TEXT))
            }
        } finally {
            koin.declare(originalMedia)
        }
    }

    private fun captureShare(action: () -> Unit): Intent {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val captured = AtomicReference<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                captured.set(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            action()
            composeRule.waitUntil("Share chooser is launched", 10_000) { captured.get() != null }
            @Suppress("DEPRECATION")
            val sent = captured.get().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull("Chooser must contain a share intent", sent)
            return requireNotNull(sent)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
