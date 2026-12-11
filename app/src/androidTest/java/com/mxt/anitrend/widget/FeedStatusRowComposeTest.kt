@file:Suppress("UndocumentedPublicClass", "UndocumentedPublicFunction", "UnstableApiUsage")

package com.mxt.anitrend.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.text.RichMarkdownTextView
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.feed.FeedItemLazyList
import com.mxt.anitrend.ui.feed.FeedRowCallbacks
import com.mxt.anitrend.ui.markdown.createPreviewMarkwon
import com.mxt.anitrend.util.KeyUtil
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedStatusRowComposeTest {
    private val avatarFixtureFiles = mutableListOf<File>()

    @After
    fun deleteAvatarFixtures() {
        avatarFixtureFiles.forEach { it.delete() }
        avatarFixtureFiles.clear()
    }

    private fun avatarUrl(context: Context, color: Int): String {
        val imageFile = solidImageFile(context, color, width = 32, height = 32)
        avatarFixtureFiles.add(imageFile)
        return Uri.fromFile(imageFile).toString()
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun otherUserStatusKeepsAccessibleActionsAndMarkdownInTheComposeList() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val activity = requireNotNull(activity)
            val localAvatarUrl = avatarUrl(activity, Color.BLUE)
            val expectedImageCenterColor = Color.BLUE
            val items = mutableStateOf(listOf(statusItem()))
            installStatusList(activity, items)
            waitForIdle()

            val profileDescription = activity.getString(R.string.description_comment_open_profile, STATUS_USER_NAME)
            val profileNode = onNodeWithContentDescription(profileDescription)
            profileNode.assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(activity.getString(R.string.title_view_likes)).assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(activity.getString(R.string.description_feed_open_comments)).assertIsDisplayed().assertHasClickAction()
            onNodeWithContentDescription(activity.getString(R.string.description_favourite_action_add))
                .assertIsDisplayed()
                .assertHasClickAction()
            onNodeWithContentDescription(activity.getString(R.string.edit_status_title)).assertDoesNotExist()
            onNodeWithContentDescription(activity.getString(R.string.dialog_title_delete_activity)).assertDoesNotExist()

            waitUntil("missing status avatar displays its fallback", 5_000L) {
                val image = profileNode.captureToImage().asAndroidBitmap()
                val isFallbackVisible = image.centerColorMatches(Color.rgb(255, 224, 74))
                image.recycle()
                isFallbackVisible
            }

            runOnUiThread { items.value = listOf(statusItem(avatarUrl = localAvatarUrl)) }
            waitUntil("local status avatar renders", 5_000L) {
                val image = profileNode.captureToImage().asAndroidBitmap()
                val isFixtureVisible = image.centerColorMatches(expectedImageCenterColor)
                image.recycle()
                isFixtureVisible
            }

            var markdownView: RichMarkdownTextView? = null
            waitUntil("status Markdown view is composed", 5_000L) {
                runOnUiThread {
                    markdownView =
                        findMarkdownTextViews(activity.findViewById(android.R.id.content))
                            .firstOrNull { it.text.toString().contains("A status with bold text") }
                }
                markdownView != null
            }
            val markdown = requireNotNull(markdownView)
            assertEquals("A status with bold text and AniList.", markdown.text.toString())
            assertTrue(markdown.isTextSelectable)
            assertNotNull(markdown.movementMethod)
            val clickableSpans =
                (markdown.text as Spanned).getSpans(0, markdown.text.length, ClickableSpan::class.java)
            assertTrue("Markdown links remain interactive", clickableSpans.isNotEmpty())
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun ownerStatusShowsEditDeleteAndCanonicalBusyStates() {
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val activity = requireNotNull(activity)
            val item = statusItem(body = null, canEdit = true, canDelete = true)
            val items = mutableStateOf(listOf(item))
            installStatusList(activity, items)
            waitForIdle()

            onNodeWithContentDescription(activity.getString(R.string.edit_status_title))
                .assertIsDisplayed()
                .assertHasClickAction()
            onNodeWithContentDescription(activity.getString(R.string.dialog_title_delete_activity))
                .assertIsDisplayed()
                .assertIsEnabled()
            val emptyBody = findMarkdownTextViews(activity.findViewById(android.R.id.content)).first()
            assertEquals("", emptyBody.text.toString())

            val favouriteDescription = activity.getString(R.string.description_favourite_action_add)
            val busyDescription = activity.getString(R.string.busy_please_wait)
            runOnUiThread { items.value = listOf(item.copy(isLikePending = true)) }
            waitForIdle()
            onNodeWithContentDescription(favouriteDescription).assertIsNotEnabled()
            onNodeWithContentDescription(busyDescription, useUnmergedTree = true).assertIsDisplayed()

            runOnUiThread { items.value = listOf(item.copy(isDeletePending = true)) }
            waitForIdle()
            onNodeWithContentDescription(activity.getString(R.string.dialog_title_delete_activity)).assertIsNotEnabled()
            onNodeWithContentDescription(busyDescription, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun deleteConfirmationCannotActAfterItsFeedLeavesTheComposeSnapshot() {
        val deletedFeedIds = CopyOnWriteArrayList<Long>()
        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val activity = requireNotNull(activity)
            val items = mutableStateOf(listOf(statusItem(id = 42L, canDelete = true)))
            installStatusList(activity, items, onDeleteFeed = deletedFeedIds::add)
            waitForIdle()

            val deleteDescription = activity.getString(R.string.dialog_title_delete_activity)
            val deleteLabel = activity.getString(R.string.Delete)
            onNodeWithContentDescription(deleteDescription).performClick()
            onNodeWithText(deleteLabel).assertIsDisplayed()

            runOnUiThread { items.value = listOf(statusItem(id = 43L, canDelete = true)) }
            waitForIdle()
            onNodeWithText(deleteLabel).assertDoesNotExist()

            onNodeWithContentDescription(deleteDescription).performClick()
            onNodeWithText(deleteLabel).performClick()
            runOnIdle { assertEquals(listOf(43L), deletedFeedIds.toList()) }
        }
    }

    @Test
    @OptIn(ExperimentalTestApi::class)
    fun messageListKeepsMarkdownIdentityLikesCommentsAndEditActions() {
        val openedProfiles = CopyOnWriteArrayList<Long>()
        val likesFeedIds = CopyOnWriteArrayList<Long>()
        val commentedFeedIds = CopyOnWriteArrayList<Long>()
        val editedFeedIds = CopyOnWriteArrayList<Long>()
        val message =
            statusItem(id = 44L, body = "A **message** [link](https://anilist.co)", canEdit = true).copy(
                type = KeyUtil.MESSAGE,
                messengerName = "Sender",
                messengerId = 11L,
                recipientName = "Recipient",
                recipientId = 12L,
            )

        runAndroidComposeUiTest<ProgressLayoutTestActivity> {
            val activity = requireNotNull(activity)
            installStatusList(
                activity = activity,
                items = mutableStateOf(listOf(message)),
                callbacks =
                FeedRowCallbacks(
                    onToggleLike = {},
                    onDelete = {},
                    onOpenMedia = { _, _ -> },
                    onOpenComments = { commentedFeedIds.add(it) },
                    onEdit = { editedFeedIds.add(it.id) },
                    onShowLikes = { likesFeedIds.add(it.id) },
                    onOpenProfile = { _, userId -> openedProfiles.add(userId) },
                    onLongPressMedia = { _, _ -> false },
                ),
            )
            waitForIdle()

            val markdown =
                findMarkdownTextViews(activity.findViewById(android.R.id.content))
                    .first { it.text.toString().contains("A message link") }
            assertEquals("A message link", markdown.text.toString())
            assertTrue((markdown.text as Spanned).getSpans(0, markdown.text.length, ClickableSpan::class.java).isNotEmpty())
            onNodeWithText("Recipient").assertIsDisplayed()
            onNodeWithText("Sender").assertIsDisplayed()

            val senderIdentity = onNodeWithContentDescription(
                activity.getString(R.string.description_comment_open_profile, "Sender"),
            )
            val recipientIdentity = onNodeWithContentDescription(
                activity.getString(R.string.description_comment_open_profile, "Recipient"),
            )
            val senderAvatar = senderIdentity.fetchSemanticsNode().boundsInRoot.center
            val recipientAvatar = recipientIdentity.fetchSemanticsNode().boundsInRoot.center
            val senderName = onNodeWithText("Sender").fetchSemanticsNode().boundsInRoot.center
            val recipientName = onNodeWithText("Recipient").fetchSemanticsNode().boundsInRoot.center
            assertTrue(
                "The visible sender name must stay with the sender profile target",
                abs(senderName.x - senderAvatar.x) + abs(senderName.y - senderAvatar.y) <
                    abs(senderName.x - recipientAvatar.x) + abs(senderName.y - recipientAvatar.y),
            )
            assertTrue(
                "The visible recipient name must stay with the recipient profile target",
                abs(recipientName.x - recipientAvatar.x) + abs(recipientName.y - recipientAvatar.y) <
                    abs(recipientName.x - senderAvatar.x) + abs(recipientName.y - senderAvatar.y),
            )
            senderIdentity.performClick()
            recipientIdentity.performClick()
            onNodeWithTag("feed-message-likes").performClick()
            onNodeWithTag("feed-message-comments").performClick()
            onNodeWithTag("feed-message-edit").performClick()
            runOnIdle {
                assertEquals(listOf(11L, 12L), openedProfiles.toList())
                assertEquals(listOf(44L), likesFeedIds.toList())
                assertEquals(listOf(44L), commentedFeedIds.toList())
                assertEquals(listOf(44L), editedFeedIds.toList())
            }
        }
    }

    private fun installStatusList(
        activity: ProgressLayoutTestActivity,
        items: MutableState<List<FeedItemUiModel>>,
        onDeleteFeed: (Long) -> Unit = {},
        callbacks: FeedRowCallbacks? = null,
    ) {
        val markwon = createPreviewMarkwon(activity)
        activity.installComposeContent {
            AniTrendTheme {
                FeedItemLazyList(
                    items = items.value,
                    listState = rememberLazyListState(),
                    callbacks = callbacks ?: FeedRowCallbacks(
                        onToggleLike = {},
                        onDelete = onDeleteFeed,
                        onOpenMedia = { _, _ -> },
                        onOpenComments = {},
                        onEdit = {},
                        onShowLikes = {},
                        onOpenProfile = { _, _ -> },
                        onLongPressMedia = { _, _ -> false },
                    ),
                    markwon = markwon,
                    onLoadMore = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    private fun findMarkdownTextViews(parent: ViewGroup): List<RichMarkdownTextView> = buildList {
        for (index in 0 until parent.childCount) {
            when (val child = parent.getChildAt(index)) {
                is RichMarkdownTextView -> add(child)
                is ViewGroup -> addAll(findMarkdownTextViews(child))
            }
        }
    }

    private fun statusItem(
        id: Long = 42L,
        body: String? = "A status with **bold text** and [AniList](https://anilist.co).",
        canEdit: Boolean = false,
        canDelete: Boolean = false,
        isLikePending: Boolean = false,
        isDeletePending: Boolean = false,
        avatarUrl: String? = null,
    ) = FeedItemUiModel(
        id = id,
        type = KeyUtil.TEXT,
        headline = STATUS_USER_NAME,
        body = body,
        likeCount = 3,
        isLikedByCurrentUser = false,
        replyCount = 2,
        canEdit = canEdit,
        canDelete = canDelete,
        isLikePending = isLikePending,
        isDeletePending = isDeletePending,
        createdAt = System.currentTimeMillis() / 1000L - 86_400L,
        userAvatarUrl = avatarUrl,
        userName = STATUS_USER_NAME,
        userId = 10L,
        messengerAvatarUrl = null,
        messengerName = null,
        messengerId = null,
        recipientAvatarUrl = null,
        recipientName = null,
        recipientId = null,
        mediaId = null,
        mediaType = null,
        mediaTitleEnglish = null,
        mediaTitleOriginal = null,
        mediaCoverImageUrl = null,
        hasLikes = true,
        likes = emptyList(),
        feedText = body,
    )

    private companion object {
        const val STATUS_USER_NAME = "AniTrend user"
    }
}

private fun Bitmap.centerColorMatches(expectedColor: Int): Boolean {
    val actualColor = getPixel(width / 2, height / 2)
    val tolerance = 24
    return abs(Color.red(actualColor) - Color.red(expectedColor)) <= tolerance &&
        abs(Color.green(actualColor) - Color.green(expectedColor)) <= tolerance &&
        abs(Color.blue(actualColor) - Color.blue(expectedColor)) <= tolerance
}
