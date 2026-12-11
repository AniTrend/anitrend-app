package com.mxt.anitrend.data.store.medialist

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface MediaListStore {
    val state: StateFlow<MediaListStoreState>

    suspend fun apply(change: MediaListStoreChange)

    suspend fun clear()

    fun observeQuery(key: MediaListQueryKey): Flow<MediaListQueryResult>
}
