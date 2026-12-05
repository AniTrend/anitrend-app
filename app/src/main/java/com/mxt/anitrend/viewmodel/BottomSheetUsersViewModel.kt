package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.domain.model.ToggleUserFollowCommand
import com.mxt.anitrend.domain.model.UserRecord
import com.mxt.anitrend.domain.user.interactor.ToggleUserFollowInteractor
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.ui.user.UserRowUiState
import java.util.Locale
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BottomSheetUsersViewModel(
    private val toggleUserFollowInteractor: ToggleUserFollowInteractor,
) : ViewModel() {

    private val _sourceRows = MutableStateFlow<List<UserRowUiState>>(emptyList())

    private val _query = MutableStateFlow("")
    internal val query: StateFlow<String> = _query.asStateFlow()

    private val _filteredRows = MutableStateFlow<List<UserRowUiState>>(emptyList())
    internal val filteredRows: StateFlow<List<UserRowUiState>> = _filteredRows.asStateFlow()
    private val _pendingFollowIds = MutableStateFlow<Set<Long>>(emptySet())
    private val followPendingLock = Any()
    internal val pendingFollowIds: StateFlow<Set<Long>> = _pendingFollowIds.asStateFlow()

    fun setSourceUsers(users: List<UserBase>, canonicalUsersById: Map<Long, UserRecord>) {
        _sourceRows.value = users.map { user ->
            UserRowUiState(
                model = user,
                name = user.name,
                avatar = user.avatar,
                isFollowing = canonicalUsersById[user.id]?.isFollowing ?: user.isFollowing,
            )
        }
        updateFilteredRows()
    }

    fun toggleFollow(userId: Long): Deferred<MutationResult>? {
        synchronized(followPendingLock) {
            if (userId in _pendingFollowIds.value) return null
            _pendingFollowIds.value = _pendingFollowIds.value + userId
        }
        updateFilteredRows()
        return viewModelScope.async {
            try {
                toggleUserFollowInteractor(ToggleUserFollowCommand(userId = userId))
            } finally {
                synchronized(followPendingLock) {
                    _pendingFollowIds.value = _pendingFollowIds.value - userId
                }
                updateFilteredRows()
            }
        }
    }

    fun setQuery(query: String?) {
        _query.value = query.orEmpty()
        updateFilteredRows()
    }

    /** Converges matching projections only after their authoritative store record commits. */
    fun rebindUserIfPresent(record: UserRecord): Boolean {
        val rows = _sourceRows.value
        var updatedRows: MutableList<UserRowUiState>? = null

        for (index in rows.indices) {
            val row = rows[index]
            if (row.model.id != record.id) continue

            if (row.isFollowing != record.isFollowing) {
                val updated = updatedRows ?: rows.toMutableList().also { updatedRows = it }
                updated[index] = row.copy(isFollowing = record.isFollowing)
            }
        }

        val updated = updatedRows ?: return false
        _sourceRows.value = updated
        updateFilteredRows()
        return true
    }

    private fun updateFilteredRows() {
        val rows = _sourceRows.value
        val filter = _query.value.lowercase(Locale.getDefault())
        val filtered =
            if (filter.isBlank()) {
                rows
            } else {
                rows.filter { row ->
                    row.name?.lowercase(Locale.getDefault())?.contains(filter) == true
                }
            }
        val pendingIds = _pendingFollowIds.value
        _filteredRows.value = filtered.map { row ->
            val isPending = row.model.id in pendingIds
            if (row.isFollowPending == isPending) row else row.copy(isFollowPending = isPending)
        }
    }
}
