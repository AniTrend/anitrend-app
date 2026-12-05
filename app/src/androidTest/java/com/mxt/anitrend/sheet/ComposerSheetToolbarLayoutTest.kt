@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.sheet

import android.content.res.Configuration
import android.graphics.Rect
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposerSheetToolbarLayoutTest {
    @Test
    fun longRecipientTitleLeavesCloseReachableAtLargeText() {
        assertLongTitleDoesNotCoverClose(View.LAYOUT_DIRECTION_LTR)
    }

    @Test
    fun longRecipientTitleLeavesCloseReachableInRtlAtLargeText() {
        assertLongTitleDoesNotCoverClose(View.LAYOUT_DIRECTION_RTL)
    }

    private fun assertLongTitleDoesNotCoverClose(direction: Int) {
        val title = "Send a message to ImoutoHeadpat"
        ActivityScenario.launch(ProgressLayoutTestActivity::class.java).use { scenario ->
            scenario.onActivity { host ->
                val configuration = Configuration(host.resources.configuration).apply { fontScale = 2f }
                val context = ContextThemeWrapper(host.createConfigurationContext(configuration), host.theme)
                val toolbar = LayoutInflater.from(host).cloneInContext(context)
                    .inflate(R.layout.custom_sheet_toolbar, null)
                toolbar.layoutDirection = direction
                toolbar.findViewById<TextView>(R.id.toolbar_title).text = title
                host.setContentView(toolbar)
            }
            onView(withId(R.id.toolbar_title)).check { view, error ->
                if (error != null) throw error
                val titleView = view as TextView
                val close = titleView.rootView.findViewById<View>(R.id.toolbar_state)
                val titleBounds = Rect()
                val closeBounds = Rect()
                assertTrue("The complete title must remain visible", titleView.getGlobalVisibleRect(titleBounds))
                assertTrue("Close must remain visible", close.getGlobalVisibleRect(closeBounds))
                assertTrue(
                    "The title must not overlap the Close target",
                    titleBounds.right <= closeBounds.left || titleBounds.left >= closeBounds.right,
                )
                val layout = requireNotNull(titleView.layout)
                assertEquals("The complete recipient title must be laid out", title.length, layout.getLineEnd(layout.lineCount - 1))
                for (line in 0 until layout.lineCount) {
                    assertEquals("Large text must not be ellipsized", 0, layout.getEllipsisCount(line))
                }
                assertEquals("The title must not be clipped vertically", titleView.height, titleBounds.height())
                val minimumTarget = (48 * titleView.resources.displayMetrics.density).toInt()
                assertTrue("Close keeps its minimum touch width", closeBounds.width() >= minimumTarget)
                assertTrue("Close keeps its minimum touch height", closeBounds.height() >= minimumTarget)
            }
        }
    }
}
