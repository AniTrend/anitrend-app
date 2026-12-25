package com.mxt.anitrend.ui.media

import com.mxt.anitrend.model.entity.anilist.meta.MediaTitle
import com.mxt.anitrend.model.entity.base.MediaBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class MediaTitleFilterTest {
    @Test
    fun `blank query returns the original snapshot`() {
        val items = listOf(MediaBase())

        assertSame(items, filterMediaByTitle(items, "  "))
    }

    @Test
    fun `query matches all available title variants ignoring case and surrounding whitespace`() {
        val media = MediaBase().apply {
            id = 1L
            title = MediaTitle("Romaji title", "English title", "Original title", "Preferred title")
        }
        val untitled = MediaBase().apply { id = 2L }
        val items = listOf(media, untitled)

        listOf(" ROMAJI ", " english ", " ORIGINAL ", " preferred ").forEach { query ->
            assertEquals(listOf(media), filterMediaByTitle(items, query))
        }
        assertEquals(emptyList<MediaBase>(), filterMediaByTitle(items, "not found"))
    }
}
