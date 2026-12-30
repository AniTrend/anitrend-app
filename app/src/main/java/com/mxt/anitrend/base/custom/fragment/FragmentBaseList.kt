package com.mxt.anitrend.base.custom.fragment

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.view.container.CustomSwipeRefreshLayout
import com.mxt.anitrend.databinding.FragmentListBinding
import com.mxt.anitrend.ui.paging.ManualPageState
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState
import com.mxt.anitrend.util.CompatUtil
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.graphql.GraphUtil

/**
 * Created by max on 2017/09/12.
 * Abstract fragment list base class
 */
abstract class FragmentBaseList<M, C> :
    FragmentBase<M, C>(),
    CustomSwipeRefreshLayout.OnRefreshAndLoadListener,
    SharedPreferences.OnSharedPreferenceChangeListener {

    protected var isLimit: Boolean = false
    protected lateinit var swipeRefreshLayout: CustomSwipeRefreshLayout
    private var composeHost: ComposeView? = null
    protected val listComposeView: ComposeView
        get() = requireNotNull(composeHost)

    /** Page bookkeeping only; Compose hosts own viewport detection and request gating. */
    protected val pageState = ManualPageState()

    private sealed interface ListSurface {
        data object Loading : ListSurface
        data object Content : ListSurface
        data class Empty(val message: String) : ListSurface
        data class Error(val message: String) : ListSurface
    }

    private val listSurface = mutableStateOf<ListSurface>(ListSurface.Content)
    private val retainedError = mutableStateOf<String?>(null)
    private var retryRetainedError: (() -> Unit)? = null
    private var hasContent = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentListBinding.inflate(inflater, container, false)
        setupListHost(binding)
        return binding.root
    }

    /** Configures the retained native refresh boundary around one Compose content root. */
    protected fun setupListHost(binding: FragmentListBinding) {
        swipeRefreshLayout = binding.refreshLayout
        composeHost = binding.container
        listComposeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        swipeRefreshLayout.setOnRefreshAndLoadListener(this)
        activity?.let { CompatUtil.configureSwipeRefreshLayout(swipeRefreshLayout, it) }
    }

    @Composable
    protected fun ListSurfaceContent(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize()) {
            when (val state = listSurface.value) {
                ListSurface.Loading -> LoadingState(Modifier.fillMaxSize())
                ListSurface.Content -> {
                    val error = retainedError.value
                    if (error == null) {
                        content()
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f)) { content() }
                            InlineRetrySnackbar(
                                message = error,
                                onRetry = ::retryRetainedError,
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                            )
                        }
                    }
                }
                is ListSurface.Empty ->
                    EmptyState(
                        title = state.message,
                        actionLabel = stringResource(R.string.try_again),
                        onAction = ::retryFromSurface,
                        modifier = Modifier.fillMaxSize(),
                    )
                is ListSurface.Error ->
                    ErrorState(
                        message = state.message,
                        onRetry = ::retryFromSurface,
                        modifier = Modifier.fillMaxSize(),
                    )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KeyUtil.key_pagination, isPager)
        outState.putInt(KeyUtil.arg_page, pageState.currentPage)
        outState.putInt(KeyUtil.arg_page_offset, pageState.currentOffset)
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        savedInstanceState?.let { state ->
            isPager = state.getBoolean(KeyUtil.key_pagination)
            pageState.currentPage = state.getInt(KeyUtil.arg_page)
            pageState.currentOffset = state.getInt(KeyUtil.arg_page_offset)
        }
    }

    override fun showError(error: String) {
        super.showError(error)
        finishRefreshIndicators()
        if (hasContent) {
            val retry = if (pageState.currentPage > 1 && isPager) {
                ::retryCurrentPage
            } else {
                ::retryFirstPage
            }
            showRetainedError(error, retry)
        } else {
            listSurface.value = ListSurface.Error(error)
        }
    }

    override fun showEmpty(message: String) {
        super.showEmpty(message)
        finishRefreshIndicators()
        if (pageState.currentPage > 1 && isPager && hasContent) {
            showRetainedError(getString(R.string.text_unable_to_load_next_page), ::retryCurrentPage)
        } else {
            hasContent = false
            retainedError.value = null
            retryRetainedError = null
            listSurface.value = ListSurface.Empty(message)
        }
    }

    fun showContent() {
        hasContent = true
        retainedError.value = null
        retryRetainedError = null
        listSurface.value = ListSurface.Content
    }

    fun showLoading() {
        if (!hasContent) listSurface.value = ListSurface.Loading
    }

    /** Clears a prior query's rows before a new identity starts loading. */
    protected fun clearListContent() {
        hasContent = false
        retainedError.value = null
        retryRetainedError = null
        listSurface.value = ListSurface.Loading
    }

    private fun retryFromSurface() {
        finishRefreshIndicators()
        if (pageState.currentPage > 1 && isPager) {
            retryCurrentPage()
        } else {
            showLoading()
            onRefresh()
        }
    }

    private fun retryCurrentPage() {
        finishRefreshIndicators()
        swipeRefreshLayout.setLoading(true)
        makeRequest()
    }

    private fun retryFirstPage() {
        finishRefreshIndicators()
        showLoading()
        onRefresh()
    }

    private fun showRetainedError(message: String, retry: () -> Unit) {
        retainedError.value = message
        retryRetainedError = retry
    }

    private fun retryRetainedError() {
        val retry = retryRetainedError ?: return
        retainedError.value = null
        retryRetainedError = null
        retry()
    }

    private fun finishRefreshIndicators() {
        if (swipeRefreshLayout.isRefreshing()) swipeRefreshLayout.setRefreshing(false)
        if (swipeRefreshLayout.isLoading()) swipeRefreshLayout.setLoading(false)
    }

    fun setLimitReached() {
        if (pageState.currentPage != 0) {
            swipeRefreshLayout.setLoading(false)
            isLimit = true
        }
    }

    override fun onDestroyView() {
        if (::swipeRefreshLayout.isInitialized) {
            swipeRefreshLayout.setOnRefreshAndLoadListener(null)
            swipeRefreshLayout.scrollBoundary = null
        }
        composeHost?.disposeComposition()
        composeHost = null
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        if (key != null && isFilterableEnabled && GraphUtil.isKeyFilter(key)) {
            clearListContent()
            onRefresh()
        }
    }

    override fun onRefresh() {
        isLimit = false
        pageState.onRefreshPage()
        showLoading()
        makeRequest()
    }

    override fun onLoad() = Unit

    protected fun setSwipeRefreshLayoutEnabled(state: Boolean) {
        swipeRefreshLayout.setPermitRefresh(state)
    }

    abstract override fun onChanged(value: C?)
}
