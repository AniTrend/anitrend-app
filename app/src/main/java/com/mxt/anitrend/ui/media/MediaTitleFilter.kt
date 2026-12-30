package com.mxt.anitrend.ui.media

import com.mxt.anitrend.model.entity.base.MediaBase

/** Filters an already-loaded media snapshot without changing its paging source. */
internal fun filterMediaByTitle(items: List<MediaBase>, query: String): List<MediaBase> {
    val term = query.trim()
    if (term.isEmpty()) return items
    return items.filter { media ->
        val title = media.title
        title?.userPreferred?.contains(term, ignoreCase = true) == true ||
            title?.romaji?.contains(term, ignoreCase = true) == true ||
            title?.english?.contains(term, ignoreCase = true) == true ||
            title?.original?.contains(term, ignoreCase = true) == true
    }
}
