package com.mxt.anitrend.view.fragment.detail

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.mxt.anitrend.navigation.model.UserScreenParam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.anilist.User
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.ui.chart.ChartDatum
import com.mxt.anitrend.ui.chart.ValueRingChart
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.image.AniTrendAvatarImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.profile.AboutPanelStats
import com.mxt.anitrend.ui.profile.AboutPanelStatsRow
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.util.media.MediaUtil
import com.mxt.anitrend.view.sheet.BottomSheetListUsers
import com.mxt.anitrend.viewmodel.UserOverviewViewModel
import io.noties.markwon.Markwon
import java.text.NumberFormat
import java.util.Locale

/**
 * Compose content for the profile overview. Its parent owns section selection and
 * this feature ViewModel owns profile data, optional counts, and follow mutations.
 */
class ProfileOverviewSection(
    private val activity: FragmentActivity,
    private val settings: Settings,
    private val markwon: Markwon,
    private val viewModel: UserOverviewViewModel,
    private val userId: Long,
    private val userName: String?,
    private val onOpenFavourites: (Long) -> Unit,
    private val onOpenUser: (UserScreenParam) -> Unit,
) {
    private var composeView: ComposeView? = null

    /** Creates the Compose overview and its lifecycle-bound state collectors. */
    fun createView(container: ViewGroup): View {
        val root = ComposeView(container.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        root.setContent {
            val state by viewModel.state.collectAsState()
            val optionalStats by viewModel.optionalStats.collectAsState()
            val isFollowing by viewModel.isFollowing.collectAsState()
            val followPending by viewModel.followPending.collectAsState()

            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                when (val current = state) {
                    UserOverviewViewModel.UiState.Loading -> ProfileOverviewLoading()
                    is UserOverviewViewModel.UiState.Error -> ErrorState(
                        message = current.message,
                        onRetry = { viewModel.load(userId, userName.orEmpty()) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    is UserOverviewViewModel.UiState.Success -> ProfileOverviewContent(
                        user = current.user,
                        optionalStats = optionalStats,
                        isFollowing = isFollowing,
                        followPending = followPending,
                        currentUser = viewModel.currentUserSnapshot,
                        markwon = markwon,
                        onFollow = viewModel::toggleFollow,
                        onRetryFollowers = viewModel::retryFollowersCount,
                        onRetryFollowing = viewModel::retryFollowingCount,
                        onRetryFavourites = viewModel::retryFavouritesCount,
                        onOpenFavourites = onOpenFavourites,
                        onImagePreview = { image, error ->
                            CompatUtil.imagePreview(activity.window.decorView, image, error)
                        },
                        onFollowers = { id, count ->
                            openUserList(id, count, KeyUtil.USER_FOLLOWERS_REQ, R.string.title_bottom_sheet_followers)
                        },
                        onFollowing = { id, count ->
                            openUserList(id, count, KeyUtil.USER_FOLLOWING_REQ, R.string.title_bottom_sheet_following)
                        },
                    )
                }
            }
        }
        composeView = root
        return root
    }

    /** Starts the feature-owned request after the overview has entered its host. */
    fun start() {
        viewModel.load(userId, userName.orEmpty())
    }

    /** Disposes Compose collectors immediately when the overview section is removed. */
    fun clear() {
        composeView?.disposeComposition()
        composeView = null
    }

    private fun openUserList(
        userId: Long,
        count: Int,
        requestType: Int,
        title: Int,
    ) {
        val sheet = BottomSheetListUsers.Builder()
            .setUserId(userId)
            .setModelCount(count)
            .setRequestType(requestType)
            .setOnUserClick(onOpenUser)
            .setTitle(title)
            .build()
        sheet.show(activity.supportFragmentManager, sheet.tag)
    }
}

@Composable
private fun ProfileOverviewLoading() {
    LoadingState(
        modifier = Modifier.fillMaxSize(),
        placeholder = {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(56.dp)
                                .clip(CircleShape)
                                .padding(4.dp),
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {}
                        }
                        Spacer(Modifier.width(12.dp))
                        repeat(3) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier.fillMaxWidth(0.7f).height(12.dp)
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .padding(1.dp),
                                ) {
                                    Surface(Modifier.fillMaxSize(), MaterialTheme.shapes.extraSmall, MaterialTheme.colorScheme.surfaceContainerHigh) {}
                                }
                                Box(
                                    Modifier.fillMaxWidth(0.45f).height(18.dp)
                                        .clip(MaterialTheme.shapes.extraSmall)
                                        .padding(1.dp),
                                ) {
                                    Surface(Modifier.fillMaxSize(), MaterialTheme.shapes.extraSmall, MaterialTheme.colorScheme.surfaceContainerHigh) {}
                                }
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {}
                }
            }
        },
    )
}

@Composable
private fun ProfileOverviewContent(
    user: User,
    optionalStats: UserOverviewViewModel.OptionalStats,
    isFollowing: Boolean?,
    followPending: Boolean,
    currentUser: UserBase?,
    markwon: Markwon,
    onFollow: (Long) -> Unit,
    onRetryFollowers: () -> Unit,
    onRetryFollowing: () -> Unit,
    onRetryFavourites: () -> Unit,
    onOpenFavourites: (Long) -> Unit,
    onImagePreview: (String?, Int) -> Unit,
    onFollowers: (Long, Int) -> Unit,
    onFollowing: (Long, Int) -> Unit,
) {
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val locale = Locale.getDefault()
    val about = user.about?.takeIf(String::isNotBlank)
    val topGenres = remember(user.statistics, locale) {
        user.statistics?.anime?.genres.orEmpty()
            .mapNotNull { genre ->
                val name = genre.genre?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                ChartDatum(
                    id = name,
                    label = name,
                    value = genre.count.toFloat(),
                    formattedValue = NumberFormat.getIntegerInstance(locale).format(genre.count),
                )
            }
            .sortedByDescending(ChartDatum::value)
            .take(5)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .nestedScroll(nestedScrollInterop)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AniTrendAvatarImage(
                        imageUrl = user.avatar?.large,
                        contentDescription = stringResource(R.string.profile_avatar_description),
                        modifier = Modifier
                            .size(56.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    onImagePreview(user.avatar?.large, R.string.image_preview_error_user_avatar)
                                },
                            ),
                    )
                    AboutPanelStatsRow(
                        stats = AboutPanelStats(
                            followingCount = optionalStats.following.countText(),
                            followersCount = optionalStats.followers.countText(),
                            favouritesCount = optionalStats.favourites.countText(),
                        ),
                        onFollowingClick = {
                            when (val state = optionalStats.following) {
                                UserOverviewViewModel.CountState.Loading -> Unit
                                UserOverviewViewModel.CountState.Failed -> onRetryFollowing()
                                is UserOverviewViewModel.CountState.Loaded -> onFollowing(user.id, state.total)
                            }
                        },
                        onFollowersClick = {
                            when (val state = optionalStats.followers) {
                                UserOverviewViewModel.CountState.Loading -> Unit
                                UserOverviewViewModel.CountState.Failed -> onRetryFollowers()
                                is UserOverviewViewModel.CountState.Loaded -> onFollowers(user.id, state.total)
                            }
                        },
                        onFavouritesClick = {
                            when (val state = optionalStats.favourites) {
                                UserOverviewViewModel.CountState.Loading -> Unit
                                UserOverviewViewModel.CountState.Failed -> onRetryFavourites()
                                is UserOverviewViewModel.CountState.Loaded -> onOpenFavourites(user.id)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                val showFollowAction = currentUser != null && currentUser.id != user.id
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = user.name.orEmpty(),
                        modifier = if (showFollowAction) {
                            Modifier.width(IntrinsicSize.Min)
                        } else {
                            Modifier.fillMaxWidth()
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (showFollowAction) {
                        Button(
                            onClick = { onFollow(user.id) },
                            enabled = !followPending,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            if (followPending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(
                                    text = stringResource(
                                        if (isFollowing ?: user.isFollowing) R.string.following else R.string.follow,
                                    ),
                                )
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.account_title_about),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (about == null) {
                    Text(
                        text = stringResource(R.string.layout_empty_response),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    MarkdownText(
                        markdown = about,
                        markwon = markwon,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.text_top_genres),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (topGenres.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.text_tap_on_item_below_to_view_stats),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    ValueRingChart(
                        data = topGenres,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                }
            } else {
                EmptyState(
                    title = stringResource(R.string.text_top_genres),
                    message = stringResource(R.string.layout_empty_response),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun UserOverviewViewModel.CountState.countText(): String {
    val locale = Locale.getDefault()
    return when (this) {
        UserOverviewViewModel.CountState.Loading -> stringResource(R.string.Loading)
        UserOverviewViewModel.CountState.Failed -> stringResource(R.string.Retry)
        is UserOverviewViewModel.CountState.Loaded -> remember(total, locale) {
            if (total == 0) {
                NumberFormat.getIntegerInstance(locale).format(total)
            } else {
                MediaUtil.getFormattedCount(total)
            }
        }
    }
}
