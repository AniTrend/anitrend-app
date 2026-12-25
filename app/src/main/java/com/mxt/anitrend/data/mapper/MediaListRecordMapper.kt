package com.mxt.anitrend.data.mapper

import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.model.entity.anilist.meta.CustomList
import com.mxt.anitrend.model.entity.anilist.MediaList

fun MediaList.toMediaListRecord(
    revision: Long = 0L,
    ownerUserName: String? = null,
): MediaListRecord {
    require(userId > 0L) { "MediaList owner ID must be positive" }
    return MediaListRecord(
        id = id,
        mediaId = mediaId,
        status = status,
        score = score.toDouble(),
        scoreRaw = scoreRaw,
        progress = progress,
        progressVolumes = progressVolumes,
        repeat = repeat,
        priority = priority,
        `private` = isHidden,
        hiddenFromStatusLists = isHiddenFromStatusLists,
        customLists = customLists.orEmpty().filter { it.isEnabled }.mapNotNull { it.name }.toList(),
        advancedScores = advancedScores.orEmpty().mapValues { it.value.toDouble() }.toMap(),
        notes = notes,
        startedAt = startedAt?.toFuzzyDateRecord(),
        completedAt = completedAt?.toFuzzyDateRecord(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        media = media.toMediaSummaryRecord(),
        revision = revision,
        ownerUserId = userId,
        ownerUserName = ownerUserName,
    )
}

fun MediaListRecord.toMediaList(): MediaList = MediaList().apply {
    id = this@toMediaList.id
    mediaId = this@toMediaList.mediaId
    userId = this@toMediaList.ownerUserId
    status = this@toMediaList.status
    score = this@toMediaList.score.toFloat()
    scoreRaw = this@toMediaList.scoreRaw
    progress = this@toMediaList.progress
    progressVolumes = this@toMediaList.progressVolumes
    repeat = this@toMediaList.repeat
    priority = this@toMediaList.priority
    notes = this@toMediaList.notes
    isHidden = this@toMediaList.private
    isHiddenFromStatusLists = this@toMediaList.hiddenFromStatusLists
    advancedScores = this@toMediaList.advancedScores.mapValues { it.value.toFloat() }
    customLists = this@toMediaList.customLists.map { name ->
        CustomList(name = name, isEnabled = true)
    }
    startedAt = this@toMediaList.startedAt?.toFuzzyDate()
    completedAt = this@toMediaList.completedAt?.toFuzzyDate()
    createdAt = this@toMediaList.createdAt
    updatedAt = this@toMediaList.updatedAt
    media = this@toMediaList.media?.toMediaBase() ?: media
}
