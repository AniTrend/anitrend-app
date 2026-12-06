package com.mxt.anitrend.ui.feed

import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.widget.StatusDeleteWidgetState
import com.mxt.anitrend.domain.model.CommentReplyUiModel
import com.mxt.anitrend.domain.model.FeedItemUiModel
import com.mxt.anitrend.ui.favourite.FavouriteAction
import com.mxt.anitrend.ui.favourite.FavouriteActionState
import com.mxt.anitrend.ui.image.AniTrendAvatarImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.media.LOAD_MORE_VISIBLE_THRESHOLD
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.date.DateUtil
import io.noties.markwon.Markwon
import kotlinx.coroutines.flow.collect

internal data class FeedRowCallbacks(
    val onToggleLike: (Long) -> Unit,
    val onDelete: (Long) -> Unit,
    val onOpenMedia: (View, FeedItemUiModel) -> Unit,
    val onOpenComments: (Long) -> Unit,
    val onEdit: (FeedItemUiModel) -> Unit,
    val onShowLikes: (FeedItemUiModel) -> Unit,
    val onOpenProfile: (View, Long) -> Unit,
    val onLongPressMedia: (View, FeedItemUiModel) -> Boolean,
)

internal data class CommentReplyRowCallbacks(
    val onToggleLike: (Long) -> Unit,
    val onDelete: (Long) -> Unit,
    val onEdit: (Long) -> Unit,
    val onMention: (Long) -> Unit,
    val onShowLikes: (Long) -> Unit,
    val onOpenProfile: (View, Long) -> Unit,
)

/** Counts rows present in a complete store snapshot that were not in its prior snapshot. */
internal fun countNewFeedItems(
    previousIds: Set<Long>,
    snapshot: List<FeedItemUiModel>,
): Int {
    val seenIds = previousIds.toMutableSet()
    var newCount = 0
    snapshot.forEach { item ->
        if (seenIds.add(item.id)) newCount++
    }
    return newCount
}

@Composable
internal fun FeedItemLazyList(
    items: List<FeedItemUiModel>,
    listState: LazyListState,
    callbacks: FeedRowCallbacks,
    markwon: Markwon,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    loadMoreRevision: Int = 0,
) {
    LazyListLoadMoreEffect(listState, loadMoreRevision, onLoadMore)
    val targetView = LocalView.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
    ) {
        items(items, key = { it.id }) { item ->
            FeedItemRow(
                model = item,
                targetView = targetView,
                callbacks = callbacks,
                markwon = markwon,
                modifier =
                if (item.type == KeyUtil.MESSAGE) {
                    Modifier
                } else {
                    Modifier.padding(
                        start = dimensionResource(R.dimen.lg_margin),
                        top = dimensionResource(R.dimen.lg_margin),
                        end = dimensionResource(R.dimen.lg_margin),
                    )
                },
            )
        }
    }
}

@Composable
internal fun CommentThreadLazyList(
    feed: FeedItemUiModel?,
    replies: List<CommentReplyUiModel>,
    currentUserId: Long?,
    listState: LazyListState,
    feedCallbacks: FeedRowCallbacks,
    replyCallbacks: CommentReplyRowCallbacks,
    markwon: Markwon,
    modifier: Modifier = Modifier,
) {
    val targetView = LocalView.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
    ) {
        if (feed != null) {
            item(key = "origin:${feed.id}") {
                FeedItemRow(
                    model = feed,
                    targetView = targetView,
                    callbacks = feedCallbacks,
                    markwon = markwon,
                    modifier =
                    if (feed.type == KeyUtil.MESSAGE) {
                        Modifier.testTag("comment-origin-${feed.id}")
                    } else {
                        Modifier
                            .padding(
                                start = dimensionResource(R.dimen.lg_margin),
                                top = dimensionResource(R.dimen.lg_margin),
                                end = dimensionResource(R.dimen.lg_margin),
                            ).testTag("comment-origin-${feed.id}")
                    },
                )
            }
        }
        items(replies, key = { "reply:${it.id}" }) { reply ->
            CommentReplyRow(
                model = reply,
                createdAtText = remember(reply.createdAt) { DateUtil.getPrettyDateUnix(reply.createdAt) },
                isCurrentUser = reply.userId != null && reply.userId == currentUserId,
                markwon = markwon,
                onToggleLike = { replyCallbacks.onToggleLike(reply.id) },
                onDelete = { replyCallbacks.onDelete(reply.id) },
                onEdit = { replyCallbacks.onEdit(reply.id) },
                onMention = { replyCallbacks.onMention(reply.id) },
                onShowLikes = { replyCallbacks.onShowLikes(reply.id) },
                onOpenProfile = { reply.userId?.let { replyCallbacks.onOpenProfile(targetView, it) } },
                modifier =
                Modifier
                    .padding(all = dimensionResource(R.dimen.lg_margin))
                    .testTag("comment-reply-${reply.id}"),
            )
        }
    }
}

@Composable
private fun FeedItemRow(
    model: FeedItemUiModel,
    targetView: View,
    callbacks: FeedRowCallbacks,
    markwon: Markwon,
    modifier: Modifier,
) {
    val createdAtText = remember(model.createdAt) { DateUtil.getPrettyDateUnix(model.createdAt) }
    when {
        model.type == KeyUtil.TEXT -> {
            FeedStatusRow(
                model = model,
                createdAtText = createdAtText,
                markwon = markwon,
                onToggleLike = { callbacks.onToggleLike(model.id) },
                onShowLikes = { callbacks.onShowLikes(model) },
                onOpenComments = { callbacks.onOpenComments(model.id) },
                onEdit = { callbacks.onEdit(model) },
                onDelete = callbacks.onDelete,
                onOpenProfile = { model.userId?.let { callbacks.onOpenProfile(targetView, it) } },
                modifier = modifier,
            )
        }
        model.type == KeyUtil.MESSAGE -> {
            FeedMessageRow(
                model = model,
                createdAtText = createdAtText,
                markwon = markwon,
                targetView = targetView,
                callbacks = callbacks,
                modifier = modifier,
            )
        }
        else -> {
            FeedProgressRow(
                model = model,
                createdAtText = createdAtText,
                isListVariant = model.type == KeyUtil.MEDIA_LIST && !model.hasLikes,
                onToggleLike = { callbacks.onToggleLike(model.id) },
                onShowLikes = { callbacks.onShowLikes(model) },
                onOpenComments = { callbacks.onOpenComments(model.id) },
                onOpenProfile = { model.userId?.let { callbacks.onOpenProfile(targetView, it) } },
                onOpenMedia = { callbacks.onOpenMedia(targetView, model) },
                onLongPressMedia = { callbacks.onLongPressMedia(targetView, model) },
                onDelete = callbacks.onDelete,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun FeedMessageRow(
    model: FeedItemUiModel,
    createdAtText: String,
    markwon: Markwon,
    targetView: View,
    callbacks: FeedRowCallbacks,
    modifier: Modifier,
) {
    val toggleLike = remember(model.id, callbacks.onToggleLike) {
        { callbacks.onToggleLike(model.id) }
    }
    val delete = remember(model, callbacks.onDelete) {
        {
            if (model.canDelete && !model.isDeletePending) callbacks.onDelete(model.id)
        }
    }
    val edit = remember(model, callbacks.onEdit) {
        { if (model.canEdit) callbacks.onEdit(model) }
    }
    val showLikes = remember(model, callbacks.onShowLikes) {
        { callbacks.onShowLikes(model) }
    }
    val bodyShape = RoundedCornerShape(dimensionResource(R.dimen.mg_margin))
    val actionHeight =
        dimensionResource(R.dimen.widget_spinner_compact_size) +
            dimensionResource(R.dimen.lg_margin) * 2 +
            dimensionResource(R.dimen.xs_margin)
    val likesDescription = stringResource(R.string.title_view_likes)
    val commentsDescription = stringResource(R.string.description_feed_open_comments)
    val editDescription = stringResource(R.string.edit_status_title)
    val favouriteState =
        remember(model.likeCount, model.isLikedByCurrentUser, model.isLikePending) {
            FavouriteActionState(
                count = model.likeCount,
                isLiked = model.isLikedByCurrentUser,
                isEnabled = !model.isLikePending,
                isLoading = model.isLikePending,
            )
        }
    val deleteState =
        remember(model.isDeletePending) {
            StatusDeleteWidgetState(
                isEnabled = !model.isDeletePending,
                isLoading = model.isDeletePending,
            )
        }
    val headerColor = MaterialTheme.colorScheme.surfaceContainerLow
    val messengerName = model.messengerName ?: model.userName
    val messengerAvatarUrl = model.messengerAvatarUrl ?: model.userAvatarUrl
    val messengerId = model.messengerId ?: model.userId

    Card(
        modifier =
        modifier
            .fillMaxWidth()
            .padding(
                horizontal = dimensionResource(R.dimen.lg_margin),
                vertical = dimensionResource(R.dimen.lg_margin),
            ),
        shape = RoundedCornerShape(dimensionResource(R.dimen.lg_margin)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(dimensionResource(R.dimen.xs_margin), MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .background(headerColor)
                    .padding(dimensionResource(R.dimen.lg_margin)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FeedMessageAvatar(
                    imageUrl = messengerAvatarUrl,
                    name = messengerName,
                    testTag = "feed-message-messenger-avatar",
                    onClick = {
                        messengerId?.let { callbacks.onOpenProfile(targetView, it) }
                    },
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.lg_margin)))
                Text(
                    text = messengerName.orEmpty(),
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.lg_margin)))
                Icon(
                    painter = painterResource(R.drawable.ic_compare_arrows_white_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(dimensionResource(R.dimen.widget_spinner_compact_size)),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.lg_margin)))
                FeedMessageAvatar(
                    imageUrl = model.recipientAvatarUrl,
                    name = model.recipientName,
                    testTag = "feed-message-recipient-avatar",
                    onClick = {
                        model.recipientId?.let { callbacks.onOpenProfile(targetView, it) }
                    },
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.lg_margin)))
                Text(
                    text = model.recipientName.orEmpty(),
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.width(dimensionResource(R.dimen.lg_margin)))
                Text(
                    text = createdAtText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    softWrap = false,
                )
            }

            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.mg_margin)))
            Column(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(bodyShape)
                    .background(headerColor)
                    .padding(dimensionResource(R.dimen.lg_margin)),
            ) {
                MarkdownText(
                    markdown = model.body?.toString().orEmpty(),
                    markwon = markwon,
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            top = dimensionResource(R.dimen.md_margin),
                            bottom = dimensionResource(R.dimen.sm_margin),
                        ),
                )
            }
            Spacer(modifier = Modifier.height(dimensionResource(R.dimen.mg_margin)))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (model.hasLikes) {
                    Row(
                        modifier =
                        Modifier
                            .heightIn(min = actionHeight)
                            .clickable(role = Role.Button, onClick = showLikes)
                            .padding(dimensionResource(R.dimen.lg_margin))
                            .semantics(mergeDescendants = true) {
                                contentDescription = likesDescription
                            }
                            .testTag("feed-message-likes"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_people_grey_600_18dp),
                            contentDescription = null,
                            modifier = Modifier.size(dimensionResource(R.dimen.widget_spinner_compact_size)),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = model.likeCount.toString(),
                            modifier = Modifier.padding(start = dimensionResource(R.dimen.xs_margin)),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                FavouriteAction(
                    state = favouriteState,
                    onClick = toggleLike,
                    modifier = Modifier.testTag("feed-message-favourite"),
                )
                FeedCommentAction(
                    replyCount = model.replyCount,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    description = commentsDescription,
                    onClick = { callbacks.onOpenComments(model.id) },
                    minimumHeight = actionHeight,
                    modifier =
                    Modifier
                        .padding(start = dimensionResource(R.dimen.lg_margin))
                        .testTag("feed-message-comments"),
                    tint = MaterialTheme.colorScheme.primary,
                )
                if (model.canEdit) {
                    FeedActionIcon(
                        iconResource = R.drawable.ic_edit_green_600_18dp,
                        description = editDescription,
                        onClick = edit,
                        minimumHeight = actionHeight,
                        modifier =
                        Modifier
                            .padding(start = dimensionResource(R.dimen.lg_margin))
                            .testTag("feed-message-edit"),
                    )
                }
                if (model.canDelete) {
                    FeedDeleteAction(
                        state = deleteState,
                        onClick = delete,
                        modifier =
                        Modifier
                            .padding(start = dimensionResource(R.dimen.lg_margin))
                            .testTag("feed-message-delete"),
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedMessageAvatar(
    imageUrl: String?,
    name: String?,
    testTag: String,
    onClick: () -> Unit,
) {
    val profileDescription = stringResource(R.string.description_comment_open_profile, name.orEmpty())
    Box(
        modifier =
        Modifier
            .size(dimensionResource(R.dimen.avatar_ripple_radius))
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = profileDescription
            }
            .testTag(testTag),
    ) {
        AniTrendAvatarImage(
            imageUrl = imageUrl,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun LazyListLoadMoreEffect(
    listState: LazyListState,
    loadMoreRevision: Int,
    onLoadMore: () -> Unit,
) {
    val currentOnLoadMore = rememberUpdatedState(onLoadMore)
    LaunchedEffect(listState, loadMoreRevision) {
        snapshotFlow {
            val info = listState.layoutInfo
            LazyListLoadSample(
                totalItemCount = info.totalItemsCount,
                visibleItemCount = info.visibleItemsInfo.size,
                firstVisibleItem = info.visibleItemsInfo.firstOrNull()?.index ?: 0,
            )
        }.collect { sample ->
            if (
                sample.totalItemCount > 0 &&
                sample.totalItemCount - sample.visibleItemCount <=
                sample.firstVisibleItem + LOAD_MORE_VISIBLE_THRESHOLD
            ) {
                currentOnLoadMore.value()
            }
        }
    }
}

private data class LazyListLoadSample(
    val totalItemCount: Int,
    val visibleItemCount: Int,
    val firstVisibleItem: Int,
)
