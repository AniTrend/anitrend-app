package com.mxt.anitrend.view.sheet

import android.app.Dialog
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.R
import com.mxt.anitrend.base.custom.sheet.BottomSheetBase
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.model.entity.giphy.GiphyContainer
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.giphy.GiphyPickerContent
import com.mxt.anitrend.util.KeyUtil
import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.view.activity.base.GiphyPreviewActivity
import com.mxt.anitrend.viewmodel.GiphyViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

class BottomSheetGiphy : BottomSheetBase<GiphyContainer>() {
    private var composeView: ComposeView? = null
    private val pickerState = mutableStateOf<GiphyViewModel.UiState>(GiphyViewModel.UiState.Loading)
    private val showTip = mutableStateOf(false)
    private var tipHandled = false

    var onGiphySelected: ((Giphy) -> Unit)? = null
    private val giphyViewModel: GiphyViewModel by viewModel()
    private val settings: Settings by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                giphyViewModel.state.collect { state ->
                    pickerState.value = state
                    if (!tipHandled &&
                        state is GiphyViewModel.UiState.Success &&
                        state.container.data.isNotEmpty() &&
                        settings.shouldShowTipFor(KeyUtil.KEY_GIPHY_TIP)
                    ) {
                        tipHandled = true
                        showTip.value = true
                        settings.disableTipFor(KeyUtil.KEY_GIPHY_TIP)
                    }
                }
            }
        }
        giphyViewModel.loadIfNeeded()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        val content = ComposeView(requireContext()).apply {
            id = R.id.giphy_grid_compose_view
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                    GiphyPickerContent(
                        title = getString(mTitle.takeIf { it != 0 } ?: R.string.title_bottom_sheet_giphy),
                        state = pickerState.value,
                        showTip = showTip.value,
                        onSelect = { item ->
                            onGiphySelected?.invoke(item)
                            closeDialog()
                        },
                        onPreview = ::openPreview,
                        onLoadMore = giphyViewModel::loadMore,
                        onSearch = giphyViewModel::refresh,
                        onRetry = giphyViewModel::retry,
                        onClose = { closeDialog() },
                        onDismissTip = { showTip.value = false },
                    )
                }
            }
        }
        composeView = content
        dialog.setContentView(content)
        createBottomSheetBehavior(content)
        return dialog
    }

    private fun openPreview(item: Giphy) {
        activity?.let { host ->
            val sample = item.images[KeyUtil.GIPHY_LARGE_DOWN_SAMPLE]
            host.startActivity(GiphyPreviewActivity.newIntent(host, sample?.url ?: ""))
        }
    }

    override fun onDestroyView() {
        composeView?.disposeComposition()
        composeView = null
        super.onDestroyView()
    }
}
