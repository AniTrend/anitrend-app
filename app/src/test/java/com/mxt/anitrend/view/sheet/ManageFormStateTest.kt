package com.mxt.anitrend.view.sheet

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mxt.anitrend.domain.model.toDraft
import com.mxt.anitrend.fixture.MediaListFixtures
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.viewmodel.MediaListMutationViewModel
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ManageFormStateTest {
    @Test
    fun `progress input rejects values above a known maximum and invalid characters`() {
        val original = form().withProgress(1)
        val maximum = original.withProgressInput(TextFieldValue("2"), maximum = 2)
        assertEquals(2, maximum.draft.progress)
        assertEquals(2, maximum.withProgressInput(TextFieldValue("3"), maximum = 2).draft.progress)
        assertEquals("2", maximum.withProgressInput(TextFieldValue("3"), maximum = 2).progressValue.text)
        assertEquals(1, original.withProgressInput(TextFieldValue("-1"), maximum = 2).draft.progress)
        assertEquals(0, original.withProgressInput(TextFieldValue(""), maximum = 2).draft.progress)
        assertEquals(25, original.withProgressInput(TextFieldValue("25"), maximum = 0).draft.progress)
    }

    @Test
    fun `volume and repeat edits retain independent draft fields`() {
        val edited = form().withProgress(4).withVolumesInput(TextFieldValue("3"), maximum = 3)
            .withRepeatInput(TextFieldValue("2"))
        assertEquals(4, edited.draft.progress)
        assertEquals(3, edited.draft.progressVolumes)
        assertEquals(2, edited.draft.repeat)
        assertEquals(3, edited.withVolumesInput(TextFieldValue("4"), maximum = 3).draft.progressVolumes)
        assertEquals(2, edited.withRepeatInput(TextFieldValue("-1")).draft.repeat)
    }

    @Test
    fun `score steps honor each AniList format without floating point drift or overflow`() {
        for (format in listOf(KeyUtil.POINT_100, KeyUtil.POINT_10_DECIMAL, KeyUtil.POINT_10, KeyUtil.POINT_5, KeyUtil.POINT_3)) {
            val specification = manageScoreFormat(format)
            var edited = form(format)
            repeat((specification.maximum / specification.step).toInt()) {
                edited = edited.withScoreStep(specification.step, specification)
            }
            assertEquals(format, specification.maximum, edited.draft.score, 0.001f)
            assertEquals(edited, edited.withScoreStep(specification.step, specification))
            val zero = form(format)
            assertEquals(zero, zero.withScoreStep(-specification.step, specification))
        }
    }

    @Test
    fun `decimal scores accept localized separator and percentage shorthand`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val decimal = form(KeyUtil.POINT_10_DECIMAL).withScore(TextFieldValue("7,5"))
            assertEquals(7.5f, decimal.draft.score, 0.001f)
            assertEquals("7,5", decimal.scoreValue.text)
            val shorthand = decimal.withScore(TextFieldValue("80"))
            assertEquals(8f, shorthand.draft.score, 0.001f)
            assertEquals("8,0", shorthand.scoreValue.text)
            assertEquals(shorthand.draft.score, shorthand.withScore(TextFieldValue("101")).draft.score, 0.001f)
            assertEquals(0f, shorthand.withScore(TextFieldValue("")).draft.score, 0.001f)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `notes selection does not dirty the draft but clearing existing notes requires discard confirmation`() {
        val initial = form().let { it.copy(initialDraft = it.draft.copy(notes = "note"), draft = it.draft.copy(notes = "note"), notesValue = TextFieldValue("note")) }
        val selected = initial.updateNotes(TextFieldValue("note", TextRange(1, 3)))
        assertFalse(selected.requiresDiscardConfirmation())
        assertEquals(TextRange(1, 3), selected.notesValue.selection)
        val cleared = selected.updateNotes(TextFieldValue(""))
        assertEquals("", cleared.draft.notes)
        assertTrue(cleared.requiresDiscardConfirmation())
        assertEquals("note", initial.draft.notes)
    }

    @Test
    fun `pending save retains its captured draft and failed save can accept edits again`() {
        val captured = form().withProgress(3).updateNotes(TextFieldValue("submitted notes"))
        val lateEdit = captured.withProgress(4).updateNotes(TextFieldValue("late notes"))

        val pendingForm = stageManageFormChange(captured, lateEdit, isPending = true)
        assertSame(captured, pendingForm)
        assertEquals(3, pendingForm?.draft?.progress)
        assertEquals("submitted notes", pendingForm?.draft?.notes)

        val afterFailure = stageManageFormChange(pendingForm, lateEdit, isPending = false)
        assertSame(lateEdit, afterFailure)
        assertEquals(4, afterFailure?.draft?.progress)
        assertEquals("late notes", afterFailure?.draft?.notes)
    }

    private fun form(format: String = KeyUtil.POINT_100): ManageFormState {
        val draft = MediaListFixtures.aMediaList().toDraft().copy(score = 0f, progress = 0, progressVolumes = 0, repeat = 0)
        return ManageFormState(
            request = MediaListMutationViewModel.ManageTargetRequest(10L, KeyUtil.ANIME, 20L, 1L),
            initialDraft = draft,
            draft = draft,
            scoreFormat = format,
            statusWarningResource = null,
            scoreValue = TextFieldValue("0"),
            progressValue = TextFieldValue("0"),
            volumesValue = TextFieldValue("0"),
            repeatValue = TextFieldValue("0"),
            notesValue = TextFieldValue(draft.notes.orEmpty()),
        )
    }
}
