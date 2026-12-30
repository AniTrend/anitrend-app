package com.mxt.anitrend.domain.model

import com.mxt.anitrend.util.KeyUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaListDraftCommandTest {
    private val draft = MediaListDraft(
        status = KeyUtil.PLANNING,
        score = 0f,
        scoreRaw = null,
        progress = 0,
        progressVolumes = 0,
        repeat = 0,
        priority = 0,
        isHidden = false,
        isHiddenFromStatusLists = false,
        notes = "",
        advancedScores = null,
        customLists = null,
        startedAt = null,
        completedAt = null,
    )

    @Test
    fun `unavailable optional fields remain omitted from save command`() {
        val command = draft.toSaveMediaListEntryCommand(mediaId = 42L, entryId = null)

        assertEquals(42L, command.mediaId)
        assertNull(command.id)
        assertNull(command.customLists)
        assertNull(command.advancedScores)
        assertEquals("", command.notes)
    }

    @Test
    fun `explicit empty optional fields remain present to clear configured values`() {
        val command = draft.copy(
            customLists = emptyList(),
            advancedScores = emptyMap(),
        ).toSaveMediaListEntryCommand(mediaId = 42L, entryId = 7L)

        assertEquals(7, command.id)
        assertEquals(emptyList<String?>(), command.customLists)
        assertEquals(emptyList<Double?>(), command.advancedScores)
    }
}
