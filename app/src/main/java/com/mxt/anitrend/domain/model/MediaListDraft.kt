package com.mxt.anitrend.domain.model

import com.mxt.anitrend.graphql.generated.FuzzyDateInput
import com.mxt.anitrend.graphql.generated.MediaListStatus
import com.mxt.anitrend.model.entity.anilist.MediaList
import com.mxt.anitrend.model.entity.anilist.meta.FuzzyDate

data class MediaListDraft(
    val status: String?,
    val score: Float,
    val scoreRaw: Int?,
    val progress: Int,
    val progressVolumes: Int,
    val repeat: Int,
    val priority: Int,
    val isHidden: Boolean,
    val isHiddenFromStatusLists: Boolean,
    val notes: String?,
    val advancedScores: Map<String, Float>?,
    val customLists: List<String>?,
    val startedAt: FuzzyDate?,
    val completedAt: FuzzyDate?,
)

fun MediaList.toDraft(): MediaListDraft = MediaListDraft(
    status = status,
    score = score,
    scoreRaw = scoreRaw,
    progress = progress,
    progressVolumes = progressVolumes,
    repeat = repeat,
    priority = priority,
    isHidden = isHidden,
    isHiddenFromStatusLists = isHiddenFromStatusLists,
    notes = notes,
    advancedScores = advancedScores?.toMap(),
    customLists = customLists?.filter { it.isEnabled }?.mapNotNull { it.name },
    startedAt = startedAt?.copyOf(),
    completedAt = completedAt?.copyOf(),
)

fun MediaListDraft.toSaveMediaListEntryCommand(
    mediaId: Long,
    entryId: Long?,
): SaveMediaListEntryCommand = SaveMediaListEntryCommand(
    id = entryId?.takeIf { it > 0 }?.toInt(),
    mediaId = mediaId.takeIf { it > 0 },
    status = status?.toMediaListStatus(),
    score = score.toDouble(),
    scoreRaw = scoreRaw,
    progress = progress,
    progressVolumes = progressVolumes,
    repeat = repeat,
    priority = priority,
    isPrivate = isHidden,
    hiddenFromStatusLists = isHiddenFromStatusLists,
    customLists = customLists,
    advancedScores = advancedScores?.values?.map { it.toDouble() },
    notes = notes,
    startedAt = startedAt?.toInput(),
    completedAt = completedAt?.toInput(),
)

private fun String.toMediaListStatus(): MediaListStatus? = runCatching {
    MediaListStatus.valueOf(this)
}.getOrNull()

private fun FuzzyDate.toInput(): FuzzyDateInput = FuzzyDateInput(
    day = day,
    month = month,
    year = year,
)

private fun FuzzyDate.copyOf(): FuzzyDate = FuzzyDate(
    day = day,
    month = month,
    year = year,
)
