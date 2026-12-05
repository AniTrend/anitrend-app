package com.mxt.anitrend.view.fragment.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.mxt.anitrend.navigation.model.TrailerScreenParam
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewRecord
import com.mxt.anitrend.domain.mediadetail.model.MediaOverviewTagRecord
import com.mxt.anitrend.model.entity.anilist.MediaTag
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.media.FeedSlideRow
import com.mxt.anitrend.ui.media.GenreGrid
import com.mxt.anitrend.ui.media.SeriesStatusIndicator
import com.mxt.anitrend.ui.media.TagGrid
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.DialogUtil
import com.mxt.anitrend.util.date.DateUtil
import com.mxt.anitrend.util.markdown.RegexUtil
import com.mxt.anitrend.viewmodel.MediaOverviewViewModel
import io.noties.markwon.Markwon
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

/** Compose-rendered controller for the media overview section. */
@Suppress("LongParameterList")
class MediaOverviewSection(
    private val viewModel: MediaOverviewViewModel,
    private val markwon: Markwon,
    private val mediaId: Long,
    private val mediaType: String?,
    private val onOpenGenre: (String) -> Unit,
    private val onOpenTag: (String) -> Unit,
    private val onOpenStudio: (Long) -> Unit,
    private val onPreviewCover: (String) -> Unit,
    private val onOpenTrailer: (TrailerScreenParam) -> Unit,
) {
    private var sectionView: ComposeView? = null
    private var collectionJob: Job? = null
    private val state = mutableStateOf(viewModel.state.value)
    private val displayData = mutableStateOf(viewModel.displayData.value)
    private var selected = false

    /** Creates the ComposeView host for the overview section. */
    fun inflate(inflater: LayoutInflater, container: ViewGroup?): View {
        val composeView = ComposeView(container?.context ?: inflater.context).apply {
            id = R.id.media_overview_section_content
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    when (val current = state.value) {
                        MediaOverviewViewModel.UiState.Loading -> LoadingState(
                            modifier = Modifier.fillMaxSize(),
                            placeholder = { MediaOverviewPlaceholder() },
                        )
                        is MediaOverviewViewModel.UiState.Error -> ErrorState(
                            message = current.message,
                            onRetry = { viewModel.load(mediaId, mediaType) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        is MediaOverviewViewModel.UiState.Success -> {
                            displayData.value?.let { data ->
                                MediaOverviewContent(
                                    record = current.record,
                                    displayData = data,
                                    markwon = markwon,
                                    onOpenGenre = onOpenGenre,
                                    onOpenTag = onOpenTag,
                                    onOpenStudio = onOpenStudio,
                                    onPreviewCover = onPreviewCover,
                                    onOpenTrailer = onOpenTrailer,
                                )
                            } ?: LoadingState(
                                modifier = Modifier.fillMaxSize(),
                                placeholder = { MediaOverviewPlaceholder() },
                            )
                        }
                    }
                }
            }
        }
        sectionView = composeView
        return composeView
    }

    /** Starts collecting overview state while the owning view is started. */
    fun start(owner: LifecycleOwner) {
        collectionJob?.cancel()
        collectionJob = owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect { state.value = it } }
                launch { viewModel.displayData.collect { displayData.value = it } }
            }
        }
    }

    /** Loads the overview once when the section is first selected. */
    fun select() {
        if (selected) return
        selected = true
        viewModel.load(mediaId, mediaType)
    }

    /** Disposes this section's composition and stops its collectors. */
    fun clear() {
        collectionJob?.cancel()
        collectionJob = null
        sectionView?.disposeComposition()
        sectionView = null
        state.value = viewModel.state.value
        displayData.value = viewModel.displayData.value
        selected = false
    }
}

@Composable
private fun MediaOverviewPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(AniTrendLayout.screenInset),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.sectionSpacing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
        ) {
            Box(
                modifier = Modifier
                    .width(dimensionResource(R.dimen.series_image_md))
                    .height(188.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
            ) {
                repeat(4) { index ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (index == 0) 0.8f else 0.65f)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
                    )
                }
            }
        }
        repeat(2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.large),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaOverviewContent(
    record: MediaOverviewRecord,
    displayData: MediaOverviewViewModel.MediaOverviewDisplayData,
    markwon: Markwon,
    onOpenGenre: (String) -> Unit,
    onOpenTag: (String) -> Unit,
    onOpenStudio: (Long) -> Unit,
    onPreviewCover: (String) -> Unit,
    onOpenTrailer: (TrailerScreenParam) -> Unit,
) {
    val context = LocalContext.current
    val tags = rememberOverviewTags(record.tags)
    val trailer = record.trailer?.takeIf { CompatUtil.equals(it.site, "youtube") }
    val coverUrl = record.coverImage?.extraLarge ?: record.coverImage?.large
    val description = record.description?.takeIf(String::isNotBlank)
    val title = stringResource(R.string.title_series_english_name)
    val titleNative = stringResource(R.string.title_series_japanese_name)
    val titleDescription = stringResource(R.string.title_series_description)
    val titleType = stringResource(R.string.title_series_type)
    val titleSeason = stringResource(R.string.title_series_season)
    val titleSource = stringResource(R.string.title_series_origin)
    val titleChapters = stringResource(R.string.title_total_chapters)
    val titleVolumes = stringResource(R.string.title_total_volumes)
    val titleEpisodes = stringResource(R.string.title_total_episodes)
    val titleDuration = stringResource(R.string.title_episode_duration)
    val titleHashtag = stringResource(R.string.title_hash_tag)
    val titleMeanScore = stringResource(R.string.title_series_score)
    val titleStudio = stringResource(R.string.title_main_studio)
    val titleNextEpisode = stringResource(R.string.title_next_episode)
    val titleStatus = stringResource(R.string.title_series_status)
    val tba = stringResource(R.string.TBA)
    val formatLabel = EnumLabels.mediaFormat(displayData.format)
    val statusLabel = EnumLabels.mediaStatus(displayData.status)
    val seasonText = displayData.seasonYear?.let { seasonYear ->
        EnumLabels.mediaSeason(seasonYear.season)?.let { season ->
            String.format(Locale.getDefault(), "%s %d", context.getString(season), seasonYear.year)
        }
    }
    val sourceText = EnumLabels.mediaSource(displayData.source)?.let(context::getString)
    val statusText = statusLabel?.let(context::getString)
    val nextAiringText = record.nextAiringEpisode?.let { airing -> DateUtil.getNextEpDate(airing) }
        ?: context.getString(EnumLabels.mediaStatus(displayData.status) ?: EnumLabels.unknown)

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
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
        ) {
            Row(
                modifier = Modifier.padding(AniTrendLayout.screenInset),
                horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                verticalAlignment = Alignment.Top,
            ) {
                if (!coverUrl.isNullOrBlank()) {
                    AniTrendImage(
                        model = coverUrl,
                        contentDescription = record.titleUserPreferred?.takeIf(String::isNotBlank)
                            ?: record.titleRomaji?.takeIf(String::isNotBlank)
                            ?: context.getString(R.string.title_activity_series),
                        modifier = Modifier
                            .width(dimensionResource(R.dimen.series_image_md))
                            .aspectRatio(0.68f)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(role = Role.Button) { onPreviewCover(coverUrl) },
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                ) {
                    record.titleRomaji?.takeIf(String::isNotBlank)?.let { titleRomaji ->
                        SelectableValue(titleRomaji, MaterialTheme.typography.titleMedium)
                    }
                    record.titleEnglish?.takeIf(String::isNotBlank)?.let { english ->
                        Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                            MetadataLabel(title)
                            SelectableValue(english)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
                        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
                    ) {
                        statusText?.let { text ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = CircleShape,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SeriesStatusIndicator(
                                        mediaStatus = displayData.status,
                                        modifier = Modifier.size(width = 5.dp, height = 18.dp).clip(CircleShape),
                                    )
                                    Text(text = text, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                        formatLabel?.let { label ->
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = String.format(Locale.getDefault(), "%s %s", titleType, context.getString(label)),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (trailer != null) {
            val trailerId = trailer.id.orEmpty()
            val playVideoLabel = stringResource(R.string.text_play_video)
            Box(
                modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = playVideoLabel
                },
            ) {
                FeedSlideRow(
                    imageUrl = trailer.thumbnail?.takeIf(String::isNotBlank)
                        ?: RegexUtil.getYoutubeThumb(RegexUtil.buildYoutube(trailerId)),
                    centerCrop = true,
                    showPlayback = true,
                    roundedCorners = false,
                    onClick = {
                        onOpenTrailer(TrailerScreenParam(trailerId = trailerId, site = trailer.site.orEmpty()))
                    },
                )
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier.padding(AniTrendLayout.screenInset),
                verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                ) {
                    DateField(
                        label = DateUtil.getStartTitle(record.startDate),
                        value = DateUtil.convertDate(record.startDate).takeIf { record.startDate?.isValidDate == true } ?: tba,
                        modifier = Modifier.weight(1f),
                    )
                    DateField(
                        label = DateUtil.getEndTitle(record.endDate),
                        value = DateUtil.convertDate(record.endDate).takeIf { record.endDate?.isValidDate == true } ?: tba,
                        modifier = Modifier.weight(1f),
                    )
                }
                record.titleOriginal?.takeIf(String::isNotBlank)?.let { original ->
                    MetadataField(
                        label = titleNative,
                        value = original,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing)) {
                    Text(
                        text = titleDescription,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    description?.let {
                        MarkdownText(
                            markdown = it,
                            markwon = markwon,
                            modifier = Modifier.fillMaxWidth().widthIn(max = AniTrendLayout.proseMaxWidth),
                        )
                    }
                }
            }
        }

        if (displayData.genres.isNotEmpty()) {
            GenreGrid(genres = displayData.genres, onOpenGenre = onOpenGenre)
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier.padding(AniTrendLayout.screenInset),
                verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
            ) {
                val seasonFields = listOfNotNull(
                    seasonText?.let { MetadataFieldData(titleSeason, it) },
                    sourceText?.let { MetadataFieldData(titleSource, it) },
                )
                MetadataGrid(seasonFields)

                if (displayData.isManga) {
                    MetadataGrid(
                        listOf(
                            MetadataFieldData(
                                titleChapters,
                                displayData.chapterCount?.let { context.getString(R.string.text_manga_chapters, it) } ?: tba,
                            ),
                            MetadataFieldData(
                                titleVolumes,
                                displayData.volumeCount?.let { context.getString(R.string.text_manga_volumes, it) } ?: tba,
                            ),
                        ),
                    )
                }

                if (displayData.isAnime) {
                    MetadataGrid(
                        listOf(
                            MetadataFieldData(
                                titleEpisodes,
                                displayData.episodeCount?.let { context.getString(R.string.text_anime_episodes, it) } ?: tba,
                            ),
                            MetadataFieldData(
                                titleDuration,
                                displayData.episodeDuration?.let { context.getString(R.string.text_anime_length, it) } ?: tba,
                            ),
                        ),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
                ) {
                    Column(
                        modifier = Modifier.weight(1f).heightIn(min = AniTrendLayout.touchTarget),
                        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
                    ) {
                        MetadataLabel(titleHashtag)
                        displayData.hashTagHtml?.let { hashtag ->
                            MarkdownText(markdown = hashtag, markwon = markwon)
                        } ?: SelectableValue(tba)
                    }
                    MetadataField(
                        label = titleMeanScore,
                        value = displayData.meanScore?.let { context.getString(R.string.text_anime_score, it) }
                            ?: stringResource(R.string.tba_placeholder),
                        modifier = Modifier.weight(1f),
                    )
                }

                if (displayData.isAnime) {
                    MetadataGrid(
                        listOf(
                            MetadataFieldData(
                                titleStudio,
                                displayData.mainStudioName ?: tba,
                                onClick = displayData.mainStudio?.id?.let { studioId -> { onOpenStudio(studioId) } },
                            ),
                            MetadataFieldData(titleNextEpisode, nextAiringText),
                        ),
                    )
                }

                statusText?.let {
                    MetadataGrid(listOf(MetadataFieldData(titleStatus, it)))
                }
            }
        }

        if (tags.isNotEmpty()) {
            TagGrid(
                tags = tags,
                onTagClick = { tag ->
                    DialogUtil.createTagMessage(
                        context = context,
                        title = tag.name.orEmpty(),
                        content = tag.description.orEmpty(),
                        isSpoiler = tag.isGeneralSpoiler || tag.isMediaSpoiler,
                        positive = R.string.More,
                        negative = R.string.Close,
                        onPositive = { onOpenTag(tag.name.orEmpty()) },
                        markwon = markwon,
                    )
                },
            )
        }
    }
}

private data class MetadataFieldData(
    val label: String,
    val value: String,
    val onClick: (() -> Unit)? = null,
)

@Composable
private fun MetadataGrid(fields: List<MetadataFieldData>) {
    Column(verticalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing)) {
        for (index in fields.indices step 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AniTrendLayout.relatedSpacing),
            ) {
                MetadataField(fields[index].label, fields[index].value, Modifier.weight(1f), fields[index].onClick)
                fields.getOrNull(index + 1)?.let { field ->
                    MetadataField(field.label, field.value, Modifier.weight(1f), field.onClick)
                } ?: Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MetadataField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val interaction = if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)
    Column(
        modifier = modifier.heightIn(min = AniTrendLayout.touchTarget).then(interaction),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
    ) {
        MetadataLabel(label)
        SelectableValue(value)
    }
}

@Composable
private fun DateField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.heightIn(min = AniTrendLayout.touchTarget),
        verticalArrangement = Arrangement.spacedBy(AniTrendLayout.compactSpacing),
    ) {
        MetadataLabel(label)
        SelectableValue(value)
    }
}

@Composable
private fun MetadataLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SelectableValue(
    text: String,
    style: androidx.compose.ui.text.TextStyle? = null,
) {
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(
            text = text,
            style = style ?: MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun rememberOverviewTags(records: List<MediaOverviewTagRecord>?): List<MediaTag> = remember(records) {
    records.orEmpty().map { record ->
        MediaTag(
            name = record.name,
            description = record.description,
            category = record.category,
            rank = record.rank,
            isGeneralSpoiler = record.isGeneralSpoiler,
            isMediaSpoiler = record.isGeneralSpoiler,
            isAdult = record.isAdult,
        ).apply { id = record.id }
    }
}
