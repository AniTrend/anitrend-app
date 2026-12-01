package com.mxt.anitrend.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mxt.anitrend.domain.model.NotificationItemUiModel
import com.mxt.anitrend.domain.model.NotificationRecord
import com.mxt.anitrend.domain.model.PageInfoRecord
import com.mxt.anitrend.domain.model.toNotificationItemUiModel
import com.mxt.anitrend.repository.UserRepository
import com.mxt.anitrend.util.KeyUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

class NotificationViewModel(
    private val userRepository: UserRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    data class PageRequest(
        val id: Long,
        val page: Int,
        val isRefresh: Boolean,
    )

    data class Snapshot(
        /** Compose-ready rows projected from server records and persisted history. */
        val notifications: List<NotificationItemUiModel> = emptyList(),
        val pageInfo: PageInfoRecord? = null,
        val lastLoadedPage: Int = 0,
        val nextPage: Int = 1,
        val hasMore: Boolean = true,
        val hasLoadedPage: Boolean = false,
        val lastPageUniqueCount: Int = 0,
    ) {
        companion object {
            val empty = Snapshot()
        }
    }

    sealed interface UiState {
        val snapshot: Snapshot

        data class Loading(
            override val snapshot: Snapshot,
            val request: PageRequest?,
        ) : UiState

        data class Success(
            override val snapshot: Snapshot,
            val request: PageRequest,
        ) : UiState

        data class Error(
            override val snapshot: Snapshot,
            val request: PageRequest,
            val message: String,
        ) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading(Snapshot.empty, request = null))
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile
    private var snapshot = Snapshot.empty
    private val pages = linkedMapOf<Int, List<NotificationRecord>>()
    private val readStateMutex = Mutex()
    private var nextRequestId = 1L

    @Volatile
    private var activeRequest: PageRequest? = null

    /**
     * Loads a notification page and publishes a complete immutable row snapshot.
     * Successful pages are owned by page number, so StateFlow replay only replaces
     * the fragment projection. Failed appends leave [Snapshot.nextPage] unchanged.
     */
    @Synchronized
    fun load(page: Int, isRefresh: Boolean) {
        if (activeRequest != null && !isRefresh) return
        if (page < 1 || (isRefresh && page != 1)) return
        if (!isRefresh && (!snapshot.hasMore || page != snapshot.nextPage)) return

        val request = PageRequest(
            id = nextRequestId++,
            page = page,
            isRefresh = isRefresh,
        )
        activeRequest = request
        _state.value = UiState.Loading(snapshot = snapshot, request = request)

        viewModelScope.launch(ioDispatcher) {
            try {
                val pageResult = userRepository.getUserNotifications(
                    page = request.page,
                    perPage = KeyUtil.PAGING_LIMIT,
                    resetNotificationCount = true,
                ).getOrThrow()
                if (activeRequest != request) return@launch

                val committed = readStateMutex.withLock {
                    if (activeRequest != request) return@withLock false
                    val candidatePages = if (request.isRefresh) {
                        linkedMapOf()
                    } else {
                        LinkedHashMap(pages)
                    }
                    candidatePages[request.page] = pageResult.notifications.toList()

                    val recordsById = linkedMapOf<Long, NotificationRecord>()
                    candidatePages.values.forEach { pageRecords ->
                        pageRecords.forEach { record -> recordsById[record.id] = record }
                    }
                    val visibleRows = recordsById.values.mapNotNull { record ->
                        record.toNotificationItemUiModel(isRead = false)
                    }
                    val previousIds = if (request.isRefresh) {
                        emptySet()
                    } else {
                        snapshot.notifications.mapTo(mutableSetOf()) { it.id }
                    }
                    val previousReadIds = if (request.isRefresh) {
                        emptySet()
                    } else {
                        snapshot.notifications.filter { it.isRead }.mapTo(mutableSetOf()) { it.id }
                    }
                    val readStateResult = userRepository.getNotificationReadState(
                        pageResult.notifications.map { it.id },
                    )
                    if (activeRequest != request) return@withLock false
                    val readState = readStateResult.getOrNull()
                    if (readState == null) {
                        Timber.w(readStateResult.exceptionOrNull(), "Unable to load notification read history")
                    }
                    var readIds = previousReadIds + readState?.readIds.orEmpty()

                    if (readState != null && !readState.hasHistory && visibleRows.isNotEmpty()) {
                        val seedIds = visibleRows.map { it.id }
                        if (activeRequest != request) return@withLock false
                        val seedResult = userRepository.saveNotificationReadIds(seedIds)
                        if (seedResult.isSuccess) {
                            readIds = readIds + seedIds
                        } else {
                            Timber.w(seedResult.exceptionOrNull(), "Unable to seed notification read history")
                        }
                    }
                    val pageIds = mutableSetOf<Long>()
                    val lastPageUniqueCount = pageResult.notifications.count { record ->
                        pageIds.add(record.id) && record.id !in previousIds
                    }
                    val updatedSnapshot = Snapshot(
                        notifications = visibleRows.map { item ->
                            item.copy(isRead = item.id in readIds)
                        },
                        pageInfo = pageResult.pageInfo,
                        lastLoadedPage = request.page,
                        nextPage = request.page + 1,
                        hasMore = pageResult.pageInfo?.hasNextPage ?: pageResult.notifications.isNotEmpty(),
                        hasLoadedPage = true,
                        lastPageUniqueCount = lastPageUniqueCount,
                    )

                    synchronized(this@NotificationViewModel) {
                        if (activeRequest != request) {
                            false
                        } else {
                            pages.clear()
                            pages.putAll(candidatePages)
                            snapshot = updatedSnapshot
                            activeRequest = null
                            _state.value = UiState.Success(snapshot = updatedSnapshot, request = request)
                            true
                        }
                    }
                }
                if (committed) {
                    userRepository.resetUnreadNotificationCount().onFailure { error ->
                        Timber.w(error, "Unable to reset cached unread notification count")
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (throwable: Throwable) {
                synchronized(this@NotificationViewModel) {
                    if (activeRequest == request) {
                        Timber.e(throwable, "NotificationViewModel load failed")
                        activeRequest = null
                        _state.value = UiState.Error(
                            snapshot = snapshot,
                            request = request,
                            message = throwable.message ?: "Failed to load notifications",
                        )
                    }
                }
            }
        }
    }

    /** Persists the selected notification and loaded rows for the same activity. */
    fun markAsRead(notificationId: Long) {
        viewModelScope.launch(ioDispatcher) {
            readStateMutex.withLock {
                val selected = snapshot.notifications.firstOrNull { it.id == notificationId } ?: return@withLock
                if (selected.isRead) return@withLock
                val activityId = selected.record.activityId?.takeIf { it != 0L }
                val ids = if (activityId == null) {
                    setOf(notificationId)
                } else {
                    snapshot.notifications
                        .asSequence()
                        .filter { it.record.activityId == activityId && !it.isRead }
                        .map { it.id }
                        .toSet()
                }
                persistReadFlags(ids)
            }
        }
    }

    /** Marks all currently loaded rows read only after their history write succeeds. */
    fun markAllAsRead() {
        viewModelScope.launch(ioDispatcher) {
            readStateMutex.withLock {
                persistReadFlags(snapshot.notifications.filterNot { it.isRead }.mapTo(mutableSetOf()) { it.id })
            }
        }
    }

    /** Refreshes persisted read flags without reseeding an empty history box. */
    fun refreshReadState() {
        viewModelScope.launch(ioDispatcher) {
            readStateMutex.withLock {
                if (snapshot.notifications.isEmpty()) return@withLock
                val readStateResult = userRepository.getNotificationReadState(
                    snapshot.notifications.map { it.id },
                )
                if (readStateResult.isFailure) {
                    Timber.w(readStateResult.exceptionOrNull(), "Unable to refresh notification read history")
                    return@withLock
                }
                val readIds = readStateResult.getOrThrow().readIds
                publishSnapshot(
                    snapshot.copy(
                        notifications = snapshot.notifications.map { item ->
                            item.copy(isRead = item.id in readIds)
                        },
                    ),
                )
            }
        }
    }
    private suspend fun persistReadFlags(ids: Set<Long>) {
        if (ids.isEmpty()) return
        val result = userRepository.saveNotificationReadIds(ids)
        if (result.isFailure) {
            Timber.w(result.exceptionOrNull(), "Unable to persist notification read state")
            return
        }
        publishSnapshot(
            snapshot.copy(
                notifications = snapshot.notifications.map { item ->
                    if (item.id in ids) item.copy(isRead = true) else item
                },
            ),
        )
    }

    private fun publishSnapshot(updatedSnapshot: Snapshot) {
        snapshot = updatedSnapshot
        _state.value = when (val current = _state.value) {
            is UiState.Loading -> current.copy(snapshot = updatedSnapshot)
            is UiState.Success -> current.copy(snapshot = updatedSnapshot)
            is UiState.Error -> current.copy(snapshot = updatedSnapshot)
        }
    }
}
