@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction")

package com.mxt.anitrend.ui

import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.media.ImagePreviewContent
import com.mxt.anitrend.widget.ProgressLayoutTestActivity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaImageViewerComposeTest {

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun zoomedImagePansWithinBoundsAndReverseDragChangesTheCrop() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val hostActivity = requireNotNull(activity)
            val imageDescription = hostActivity.getString(R.string.image_preview_title)
            val zoomInLabel = hostActivity.getString(R.string.action_media_viewer_zoom_in)
            val zoomOutLabel = hostActivity.getString(R.string.action_media_viewer_zoom_out)
            val imageUrl = "android.resource://${hostActivity.packageName}/${R.drawable.reg_bg}"

            runOnUiThread {
                hostActivity.setContentView(
                    ComposeView(hostActivity).apply {
                        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                        setContent {
                            AniTrendTheme {
                                ImagePreviewContent(
                                    imageUrl = imageUrl,
                                    onClose = {},
                                    onDownload = {},
                                    onShare = {},
                                    onOpenOriginal = {},
                                )
                            }
                        }
                    },
                )
            }

            waitUntil("the bundled image finishes loading", 5_000L) {
                onAllNodesWithContentDescription(imageDescription, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            mainClock.advanceTimeBy(400)
            waitForIdle()

            val viewer = onNodeWithContentDescription(imageDescription, useUnmergedTree = true)
            viewer.assertIsDisplayed()
            onNodeWithContentDescription(zoomInLabel).performClick()
            onNodeWithContentDescription(zoomOutLabel).assertIsEnabled()

            viewer.performTouchInput { swipeLeft() }
            val atLeftBound = viewer.capturePixels()

            viewer.performTouchInput { swipeLeft() }
            assertArrayEquals(
                "another drag beyond the image edge must stay clamped",
                atLeftBound,
                viewer.capturePixels(),
            )

            viewer.performTouchInput { swipeRight() }
            assertFalse(
                "a reverse drag must pan the zoomed image back across its bounds",
                atLeftBound.contentEquals(viewer.capturePixels()),
            )
        }
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.capturePixels(): IntArray {
        val bitmap = captureToImage().asAndroidBitmap()
        return try {
            val cropWidth = bitmap.width / 2
            val cropHeight = bitmap.height / 2
            IntArray(cropWidth * cropHeight).also { pixels ->
                bitmap.getPixels(pixels, 0, cropWidth, bitmap.width / 4, bitmap.height / 4, cropWidth, cropHeight)
            }
        } finally {
            bitmap.recycle()
        }
    }
}
