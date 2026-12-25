package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.data.DatabaseHelper
import com.mxt.anitrend.data.store.mutation.MutationResult
import com.mxt.anitrend.data.store.user.UserStore
import com.mxt.anitrend.databinding.BottomSheetListBinding
import com.mxt.anitrend.extension.parcelableArrayList
import com.mxt.anitrend.model.entity.base.UserBase
import com.mxt.anitrend.navigation.model.UserScreenParam
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.user.UserList
import com.mxt.anitrend.ui.user.UserRowUiState
import com.mxt.anitrend.util.KeyUtil

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.BottomSheetUsersViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
/** Bottom sheet displaying a supplied list of users. */
class BottomSheetUsers : BottomSheetBase<List<UserBase>>() {

    private var onUserClick: ((UserScreenParam) -> Unit)? = null
    private var userRows by mutableStateOf<List<UserRowUiState>>(emptyList(), referentialEqualityPolicy())
    private var searchText by mutableStateOf("")
    private var userCount: Int = 0

    private val databaseHelper: DatabaseHelper by inject()
    private val userStore: UserStore by inject()
    private val usersViewModel: BottomSheetUsersViewModel by viewModel()
    private val settings: Settings by inject()

    /** Factory and argument helpers for the users sheet. */
    companion object {
        private const val STATE_SEARCH_QUERY = "users_sheet_search_query"

        /** Creates a users sheet with the supplied arguments. */
        @JvmStatic
        fun newInstance(bundle: Bundle): BottomSheetUsers = BottomSheetUsers().apply {
            arguments = bundle
        }

        /**
         * Identity-preserving read of the users sheet payload.
         *
         * The bundle carries [UserSheetModel] entries (parcel-safe by construction,
         * see [UserBase.toUserSheetModel]) and is converted back to in-memory
         * [UserBase] items with their real ids, avatars, and initial follow state
         * restored. Reading [UserBase] directly from the bundle would zero every
         * `@IgnoredOnParcel` id and break follow dispatch and store rebinding.
         */
        @VisibleForTesting
        internal fun resolveUsers(bundle: Bundle?): List<UserBase>? = bundle?.parcelableArrayList<UserSheetModel>(KeyUtil.arg_list_model)
            ?.map(UserSheetModel::toUserBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val users = resolveUsers(arguments).orEmpty()
        userCount = users.size
        usersViewModel.setSourceUsers(users, userStore.state.value.usersById)
        searchText = savedInstanceState?.getString(STATE_SEARCH_QUERY).orEmpty()
        usersViewModel.setQuery(searchText)
        userRows = usersViewModel.filteredRows.value
        observeUserStore()
        observeUserRows()
    }

    /** Launches a follow mutation; the committed [UserStore] record updates row state. */
    private fun toggleFollow(userId: Long) {
        val operation = usersViewModel.toggleFollow(userId) ?: return
        lifecycleScope.launch {
            val result = operation.await()
            if (result is MutationResult.Failure) {
                context?.let {
                    Toast.makeText(it, result.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun observeUserStore() {
        lifecycleScope.launch {
            userStore.state.collect { state ->
                state.usersById.values.forEach(usersViewModel::rebindUserIfPresent)
            }
        }
    }

    private fun observeUserRows() {
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                usersViewModel.filteredRows.collect { rows ->
                    userRows = rows
                }
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val sheetBinding = BottomSheetListBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)
        sheetBinding.userListComposeView.apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val nestedScrollInterop = rememberNestedScrollInteropConnection()
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(Modifier.fillMaxSize()) {
                            UserSheetHeader(
                                title = getString(mTitle, userCount),
                                query = searchText,
                                onQueryChange = { value ->
                                    searchText = value
                                    usersViewModel.setQuery(value)
                                },
                                onSearch = {},
                                onClose = { closeDialog() },
                            )
                            Box(
                                Modifier.fillMaxWidth().weight(1f).nestedScroll(nestedScrollInterop),
                            ) {
                                if (userRows.isEmpty()) {
                                    EmptyState(
                                        title = stringResource(R.string.layout_empty_response),
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    UserList(
                                        modifier = Modifier.fillMaxSize(),
                                        items = userRows,
                                        listState = rememberLazyGridState(),
                                        currentUser = databaseHelper.currentUser,
                                        onUserClick = { userId ->
                                            onUserClick?.let { openUser ->
                                                openUser(UserScreenParam(userId))
                                                dismiss()
                                            }
                                        },
                                        onToggleFollow = ::toggleFollow,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        createBottomSheetBehavior(sheetBinding.root)
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_SEARCH_QUERY, searchText)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        onUserClick = null
    }

    /** Builds a users sheet and configures its navigation callback. */
    class Builder : BottomSheetBuilder() {
        private var onUserClick: ((UserScreenParam) -> Unit)? = null

        override fun build(): BottomSheetBase<*> = newInstance(bundle).also { instance ->
            instance.onUserClick = onUserClick
        }

        /** Sets the callback invoked when a user is selected. */
        fun setOnUserClick(listener: (UserScreenParam) -> Unit): Builder {
            onUserClick = listener
            return this
        }

        /**
         * Writes the user list through the parcel-safe [UserSheetModel] boundary.
         * [UserBase] itself cannot be parceled without losing its `@IgnoredOnParcel`
         * id (and avatar), so the identity is captured here while the entities are
         * still alive in memory and restored on read by [resolveUsers].
         */
        fun setModel(model: List<UserBase>): Builder {
            bundle.putParcelableArrayList(
                KeyUtil.arg_list_model,
                ArrayList(model.map(UserBase::toUserSheetModel)),
            )
            return this
        }
    }
}
