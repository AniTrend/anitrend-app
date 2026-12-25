package com.mxt.anitrend.util.media

import android.content.Context
import com.mxt.anitrend.util.KeyUtil
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.junit.MockitoJUnitRunner

/**
 * Unit tests for [MediaDialogUtil].
 *
 * The FragmentActivity path cannot be exercised in unit tests because it
 * requires a real FragmentActivity with a supportFragmentManager.
 * These tests verify the context-guard behavior only.
 */
@RunWith(MockitoJUnitRunner.StrictStubs::class)
class MediaDialogUtilTest {

    @Test
    fun createSeriesManage_nonFragmentActivityContext_shouldNotThrow() {
        val context = mock(Context::class.java)
        // The non-FragmentActivity context is rejected before the sheet is opened.
        MediaDialogUtil.createSeriesManage(context, mediaId = 1L, mediaType = KeyUtil.ANIME)
    }
}
