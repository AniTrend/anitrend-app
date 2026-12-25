package com.mxt.anitrend.repository

import com.mxt.anitrend.graphql.generated.MediaListBrowseData
import com.mxt.anitrend.graphql.generated.MediaListData
import com.mxt.anitrend.graphql.generated.MediaListStatus
import com.mxt.anitrend.graphql.generated.MediaWithListData
import com.mxt.anitrend.graphql.generated.SaveMediaListEntryData
import com.mxt.anitrend.repository.mapper.toMediaBaseEntity
import com.mxt.anitrend.repository.mapper.toMediaListBrowsePage
import com.mxt.anitrend.repository.mapper.toMediaListEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseMapperMediaListOwnerTest {
    @Test
    fun `MediaListBrowse maps the wire owner into legacy entity`() {
        val page = MediaListBrowseData(
            page = MediaListBrowseData.Page(
                mediaList = listOf(
                    MediaListBrowseData.PageMediaList(
                        advancedScores = null,
                        completedAt = null,
                        createdAt = null,
                        customLists = null,
                        hiddenFromStatusLists = null,
                        id = 41355734,
                        media = null,
                        mediaId = 1535,
                        notes = null,
                        priority = null,
                        privateValue = null,
                        progress = null,
                        progressVolumes = null,
                        repeat = null,
                        score = null,
                        startedAt = null,
                        status = MediaListStatus.CURRENT,
                        updatedAt = null,
                        userId = 42,
                    ),
                ),
                pageInfo = null,
            ),
        ).toMediaListBrowsePage()

        assertEquals(42L, page.pageData.single().userId)
    }

    @Test
    fun `MediaList query maps the wire owner into legacy entity`() {
        val mediaList = MediaListData(
            mediaList = MediaListData.MediaList(
                advancedScores = null,
                completedAt = null,
                createdAt = null,
                customLists = null,
                hiddenFromStatusLists = null,
                id = 41355734,
                media = null,
                mediaId = 1535,
                notes = null,
                priority = null,
                privateValue = null,
                progress = null,
                progressVolumes = null,
                repeat = null,
                score = null,
                startedAt = null,
                status = MediaListStatus.CURRENT,
                updatedAt = null,
                userId = 42,
            ),
        ).toMediaListEntity()

        assertEquals(42L, mediaList.userId)
    }

    @Test
    fun `MediaWithList maps the full nested entry wire owner into legacy entity`() {
        val media = MediaWithListData(
            media = MediaWithListData.Media(
                averageScore = null,
                chapters = null,
                coverImage = null,
                endDate = null,
                episodes = null,
                format = null,
                id = 1535,
                isAdult = null,
                isFavourite = false,
                meanScore = null,
                mediaListEntry = MediaWithListData.MediaMediaListEntry(
                    advancedScores = null,
                    completedAt = null,
                    createdAt = null,
                    customLists = null,
                    hiddenFromStatusLists = null,
                    id = 41355734,
                    mediaId = 1535,
                    notes = null,
                    priority = null,
                    privateValue = null,
                    progress = null,
                    progressVolumes = null,
                    repeat = null,
                    score = null,
                    startedAt = null,
                    status = MediaListStatus.CURRENT,
                    updatedAt = null,
                    userId = 42,
                ),
                nextAiringEpisode = null,
                season = null,
                startDate = null,
                status = null,
                title = null,
                type = null,
                volumes = null,
            ),
        ).toMediaBaseEntity()

        assertEquals(42L, media.mediaListEntry?.userId)
    }

    @Test
    fun `SaveMediaListEntry maps the wire owner into legacy entity`() {
        val mediaList = SaveMediaListEntryData(
            saveMediaListEntry = SaveMediaListEntryData.SaveMediaListEntry(
                advancedScores = null,
                completedAt = null,
                createdAt = null,
                customLists = null,
                hiddenFromStatusLists = null,
                id = 41355734,
                media = null,
                mediaId = 1535,
                notes = null,
                priority = null,
                privateValue = null,
                progress = null,
                progressVolumes = null,
                repeat = null,
                score = null,
                startedAt = null,
                status = MediaListStatus.CURRENT,
                updatedAt = null,
                userId = 42,
            ),
        ).toMediaListEntity()

        assertEquals(42L, mediaList.userId)
    }
}
