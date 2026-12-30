package com.mxt.anitrend.data.mapper

import com.mxt.anitrend.domain.medialist.model.MediaListCollectionPageResult
import com.mxt.anitrend.domain.medialist.model.MediaListRecord
import com.mxt.anitrend.domain.model.AiringScheduleRecord
import com.mxt.anitrend.domain.model.FuzzyDateRecord
import com.mxt.anitrend.domain.model.MediaSummaryRecord
import com.mxt.anitrend.graphql.generated.MediaListCollectionData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Maps the generated `MediaListCollectionData` GraphQL types to the immutable
 * [MediaListCollectionPageResult] consumed by the media list store pipeline.
 *
 * The collection is flattened across all returned lists, preserving the legacy
 * `lists -> entries` structure. Generated Int ids are converted to domain Longs,
 * generated enums are exposed as their serialized `name` (matching the legacy
 * String-backed entity fields), and JSON scalar payloads are parsed for mutation
 * commands. Owner identity comes from the response user or actual entry IDs when
 * the container user is absent; ownerless empty collections and inconsistent entry
 * IDs are rejected instead of inferred from request hints. `scoreRaw` is intentionally
 * null because the collection operation does not request it, matching the legacy lane.
 */
fun MediaListCollectionData.MediaListCollection.toMediaListCollectionPageResult(): MediaListCollectionPageResult {
    val entries = lists.orEmpty()
        .flatMap { list -> list?.entries.orEmpty() }
        .filterNotNull()
    val ownerUserId = user?.id?.toLong()
        ?: entries.firstOrNull()?.userId?.toLong()
        ?: throw IllegalStateException("Media list collection owner is unavailable")
    check(ownerUserId > 0L) { "Media list collection owner ID must be positive" }
    check(entries.all { it.userId.toLong() == ownerUserId }) {
        "Media list collection entries have inconsistent owner IDs"
    }
    val ownerUserName = user?.name

    return MediaListCollectionPageResult(
        entries = entries.map { it.toMediaListRecord(ownerUserName = ownerUserName) },
        ownerUserId = ownerUserId,
        ownerUserName = ownerUserName,
    )
}

fun MediaListCollectionData.MediaListCollectionListsEntries.toMediaListRecord(
    revision: Long = 0L,
    ownerUserName: String? = null,
): MediaListRecord = MediaListRecord(
    id = id.toLong(),
    mediaId = mediaId.toLong(),
    status = status?.name,
    score = score ?: 0.0,
    scoreRaw = null,
    progress = progress ?: 0,
    progressVolumes = progressVolumes ?: 0,
    repeat = repeat ?: 0,
    priority = priority ?: 0,
    `private` = privateValue ?: false,
    hiddenFromStatusLists = hiddenFromStatusLists ?: false,
    customLists = customLists.toCustomListNames(),
    advancedScores = advancedScores.toAdvancedScores(),
    notes = notes,
    startedAt = startedAt?.toFuzzyDateRecord(),
    completedAt = completedAt?.toFuzzyDateRecord(),
    createdAt = createdAt?.toLong() ?: 0L,
    updatedAt = updatedAt?.toLong() ?: 0L,
    media = media?.toMediaSummaryRecord(),
    revision = revision,
    ownerUserId = userId.toLong(),
    ownerUserName = ownerUserName,
)

private fun MediaListCollectionData.MediaListCollectionListsEntriesMedia.toMediaSummaryRecord(): MediaSummaryRecord = MediaSummaryRecord(
    id = id.toLong(),
    titleUserPreferred = title?.userPreferred,
    titleRomaji = title?.romaji,
    titleEnglish = title?.english,
    titleOriginal = title?.native,
    coverImage = coverImage?.extraLarge ?: coverImage?.large ?: coverImage?.medium,
    bannerImage = bannerImage,
    type = type?.name,
    format = format?.name,
    episodes = episodes ?: 0,
    chapters = chapters ?: 0,
    volumes = volumes ?: 0,
    status = status?.name,
    siteUrl = siteUrl,
    isFavourite = isFavourite,
    startDate = startDate?.toFuzzyDateRecord(),
    nextAiringEpisode = nextAiringEpisode?.toAiringScheduleRecord(),
    averageScore = averageScore,
)

private fun MediaListCollectionData.MediaListCollectionListsEntriesStartedAt.toFuzzyDateRecord(): FuzzyDateRecord = FuzzyDateRecord(
    year = year,
    month = month,
    day = day,
)

private fun MediaListCollectionData.MediaListCollectionListsEntriesCompletedAt.toFuzzyDateRecord(): FuzzyDateRecord = FuzzyDateRecord(
    year = year,
    month = month,
    day = day,
)

private fun MediaListCollectionData.MediaListCollectionListsEntriesMediaStartDate.toFuzzyDateRecord(): FuzzyDateRecord = FuzzyDateRecord(
    year = year,
    month = month,
    day = day,
)

private fun MediaListCollectionData.MediaListCollectionListsEntriesMediaNextAiringEpisode.toAiringScheduleRecord(): AiringScheduleRecord = AiringScheduleRecord(
    airingAt = airingAt.toLong(),
    timeUntilAiring = timeUntilAiring.toLong(),
    episode = episode,
)

private fun JsonElement?.toCustomListNames(): List<String> = when (this) {
    is JsonArray -> {
        mapNotNull { element ->
            (element as? JsonPrimitive)
                ?.takeIf { it.isString }
                ?.content
        }
    }
    is JsonObject -> {
        entries.filter { (_, value) ->
            (value as? JsonPrimitive)?.booleanOrNull == true
        }.map { it.key }
    }
    else -> emptyList()
}

/**
 * Maps the GraphQL `Json` scalar payload of `advancedScores` into the domain map.
 * Absent, malformed, or wrong-shape payloads degrade to an empty map; non-numeric
 * values degrade to 0.0 for their key.
 */
private fun JsonElement?.toAdvancedScores(): Map<String, Double> {
    if (this !is JsonObject) return emptyMap()
    val scores = mutableMapOf<String, Double>()
    for ((key, value) in this) {
        scores[key] = (value as? JsonPrimitive)?.asScoreOrZero() ?: 0.0
    }
    return scores
}

/** Accepts only genuine JSON numbers; strings, booleans, and null degrade to 0.0. */
private fun JsonPrimitive.asScoreOrZero(): Double = if (isString) 0.0 else content.toDoubleOrNull() ?: 0.0
