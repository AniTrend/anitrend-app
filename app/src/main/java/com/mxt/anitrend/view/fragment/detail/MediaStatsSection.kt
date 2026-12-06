package com.mxt.anitrend.view.fragment.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.graphql.generated.MediaType
import com.mxt.anitrend.model.entity.anilist.Media
import com.mxt.anitrend.model.entity.anilist.MediaRank
import com.mxt.anitrend.model.entity.anilist.meta.ScoreDistribution
import com.mxt.anitrend.model.entity.anilist.meta.StatusDistribution
import com.mxt.anitrend.ui.chart.ChartDatum
import com.mxt.anitrend.ui.chart.ValueBarChart
import com.mxt.anitrend.ui.chart.ValueDonutChart
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.media.LinkGrid
import com.mxt.anitrend.ui.media.RankingsGrid
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.media.MediaUtil
import com.mxt.anitrend.viewmodel.MediaStatsViewModel
import io.noties.markwon.Markwon
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Compose-rendered statistics controller for the media detail section. */
@Suppress("LongParameterList")
class MediaStatsSection(
    private val markwon: Markwon,
    private val mediaStatsViewModel: MediaStatsViewModel,
    private val mediaId: Long,
    @KeyUtil.MediaType private val mediaType: String?,
    private val isAdultContent: Boolean,
    private val onOpenRank: (MediaRank, Media) -> Unit,
    private val onOpenExternalLink: (String) -> Unit,
    private val onCopyExternalLink: (String) -> Unit,
) {
    private var sectionView: ComposeView? = null
    private var collectionJob: Job? = null
    private val state = mutableStateOf(mediaStatsViewModel.state.value)
    private var selected = false

    /** Creates the ComposeView host for statistics. */
    fun inflate(
        inflater: LayoutInflater,
        container: ViewGroup?,
    ): View {
        val composeView = ComposeView(container?.context ?: inflater.context).apply {
            id = R.id.media_stats_section_content
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    when (val current = state.value) {
                        MediaStatsViewModel.UiState.Loading -> LoadingState(
                            Modifier.fillMaxSize(),
                            placeholder = { MediaStatsPlaceholder() },
                        )
                        is MediaStatsViewModel.UiState.Error -> ErrorState(
                            message = current.message,
                            onRetry = ::loadStats,
                            modifier = Modifier.fillMaxSize(),
                        )
                        is MediaStatsViewModel.UiState.Success -> MediaStatsContent(
                            media = current.media,
                            markwon = markwon,
                            onRankClick = { rank -> onOpenRank(rank, current.media) },
                            onOpenExternalLink = onOpenExternalLink,
                            onCopyExternalLink = onCopyExternalLink,
                        )
                    }
                }
            }
        }
        sectionView = composeView
        return composeView
    }

    /** Starts collecting statistics state while the owning view is started. */
    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mediaStatsViewModel.state.collect { state.value = it }
            }
        }
    }

    /** Loads statistics once when the section is first selected. */
    fun select() {
        if (selected) return
        selected = true
        loadStats()
    }

    private fun loadStats() {
        val type = mediaType?.let { runCatching { MediaType.valueOf(it) }.getOrNull() }
        mediaStatsViewModel.load(mediaId = mediaId, type = type, isAdult = if (isAdultContent) null else false)
    }

    /** Disposes this section's composition and stops its collector. */
    fun clear() {
        collectionJob?.cancel()
        collectionJob = null
        sectionView?.disposeComposition()
        sectionView = null
        state.value = mediaStatsViewModel.state.value
        selected = false
    }
}

@Composable
private fun MediaStatsPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
    ) {
        repeat(2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(208.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large),
            )
        }
        repeat(3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium),
            )
        }
    }
}

@Composable
private fun MediaStatsContent(
    media: Media,
    markwon: Markwon,
    onRankClick: (MediaRank) -> Unit,
    onOpenExternalLink: (String) -> Unit,
    onCopyExternalLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val scoreDistribution = media.stats?.scoreDistribution.orEmpty()
    val statusDistribution = media.stats?.statusDistribution.orEmpty()
    val scoreData = remember(scoreDistribution) { scoreDistribution.toChartData() }
    val statusData = remember(context, statusDistribution) { statusDistribution.toChartData(context) }
    val clipboardManager = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = AniTrendLayout.contentMaxWidth)
            .nestedScroll(rememberNestedScrollInteropConnection())
            .verticalScroll(rememberScrollState())
            .padding(AniTrendLayout.screenInset),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
    ) {
        media.externalLinks?.takeIf { it.isNotEmpty() }?.let { links ->
            LinkGrid(
                links = links,
                onLinkClick = { link -> link.url?.let(onOpenExternalLink) },
                onLinkLongClick = { link ->
                    link.url?.let { url ->
                        clipboardManager?.setPrimaryClip(ClipData.newPlainText("", url))
                        onCopyExternalLink(url)
                    }
                },
            )
        }

        if (scoreData.isNotEmpty()) {
            DistributionSection(title = stringResource(R.string.title_score_distribution)) {
                ValueBarChart(data = scoreData)
            }
        }

        if (statusData.isNotEmpty()) {
            DistributionSection(title = stringResource(R.string.title_series_stats)) {
                ValueDonutChart(data = statusData)
            }
        }

        media.rankings?.takeIf { it.isNotEmpty() }?.let { rankings ->
            RankingsGrid(
                rankings = rankings,
                markwon = markwon,
                onRankClick = onRankClick,
                onRankLongClick = {},
            )
        }
    }
}

@Composable
private fun DistributionSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(AniTrendLayout.screenInset),
            verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

private fun List<ScoreDistribution>.toChartData(): List<ChartDatum> = map { distribution ->
    ChartDatum(
        id = "score:${distribution.score}",
        label = distribution.score.toString(),
        value = distribution.amount.toFloat(),
        formattedValue = MediaUtil.getFormattedCount(distribution.amount),
    )
}

private fun List<StatusDistribution>.toChartData(context: Context): List<ChartDatum> = map { distribution ->
    ChartDatum(
        id = "status:${distribution.status}",
        label = context.getString(EnumLabels.mediaListStatus(distribution.status) ?: EnumLabels.unknown),
        value = distribution.amount.toFloat(),
        formattedValue = MediaUtil.getFormattedCount(distribution.amount),
    )
}.sortedBy(ChartDatum::label)
