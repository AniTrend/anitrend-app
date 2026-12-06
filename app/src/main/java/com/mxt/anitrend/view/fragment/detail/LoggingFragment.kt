package com.mxt.anitrend.view.fragment.detail

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.annotation.VisibleForTesting
import com.mxt.anitrend.view.activity.CommonActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.mxt.anitrend.BuildConfig
import com.mxt.anitrend.R
import com.mxt.anitrend.databinding.ContentLoggingBinding
import com.mxt.anitrend.model.entity.log.LogEntry
import com.mxt.anitrend.model.entity.log.LogFilter
import com.mxt.anitrend.model.entity.log.LogUiState
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.logging.LogEntryList
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.InlineRetrySnackbar
import com.mxt.anitrend.ui.state.LoadingState

import com.mxt.anitrend.util.Settings
import com.mxt.anitrend.viewmodel.LoggingViewModel
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import timber.log.Timber

/**
 * Navigation 2 destination for the local application log.
 *
 * The ViewModel owns log loading and mutation. This Fragment only binds the
 * immutable state, handles the screen menu, and requests platform permissions.
 */
@Suppress("TooManyFunctions") // Logging lifecycle, filtering, and export actions stay centralized.
class LoggingFragment : Fragment() {
    private val settings: Settings by inject()

    private var _binding: ContentLoggingBinding? = null
    private val binding get() = requireNotNull(_binding)
    private var renderedEntries by mutableStateOf(emptyList<LogEntry>())
    private var logState by mutableStateOf<LogUiState>(LogUiState.Loading)
    private var activeFilter by mutableStateOf(LogFilter.All)

    @VisibleForTesting
    internal val loggingViewModel: LoggingViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ContentLoggingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        configureLogScreen()
        observeViewModel()
    }

    private fun configureLogScreen() {
        binding.logScreen.setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed,
        )
        binding.logScreen.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.text_about_general_information),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            SelectionContainer {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = stringResource(
                                            R.string.text_about_application_version,
                                            buildSupportVersion(),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = "${Build.MANUFACTURER} ${Build.MODEL}",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        items(LogFilter.values().toList(), key = { it.name }) { filter ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = {
                                    activeFilter = filter
                                    loggingViewModel.setFilter(filter)
                                },
                                label = { Text(stringResource(filter.labelResource())) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                        when (val state = logState) {
                            LogUiState.Loading ->
                                if (renderedEntries.isEmpty()) {
                                    LoadingState(
                                        modifier = Modifier.fillMaxSize(),
                                        placeholder = { LogLoadingPlaceholder() },
                                    )
                                } else {
                                    LogEntryList(entries = renderedEntries)
                                }
                            is LogUiState.Success ->
                                if (renderedEntries.isEmpty()) {
                                    EmptyState(
                                        title = stringResource(R.string.layout_empty_response),
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    LogEntryList(entries = renderedEntries)
                                }
                            is LogUiState.Error ->
                                if (renderedEntries.isEmpty()) {
                                    ErrorState(
                                        message = state.message,
                                        onRetry = loggingViewModel::load,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Column(Modifier.fillMaxSize()) {
                                        Box(Modifier.weight(1f)) {
                                            LogEntryList(entries = renderedEntries)
                                        }
                                        InlineRetrySnackbar(
                                            message = state.message,
                                            onRetry = loggingViewModel::load,
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        )
                                    }
                                }
                        }
                    }
                }
            }
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                loggingViewModel.state.collect { state ->
                    logState = state
                    when (state) {
                        LogUiState.Loading -> Unit
                        is LogUiState.Success -> {
                            renderedEntries = state.entries
                            activeFilter = state.filter
                        }
                        is LogUiState.Error -> Unit
                    }
                }
            }
        }
    }

    private fun buildSupportVersion(): String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    private fun buildSupportMetadata(): String {
        val version = buildSupportVersion()
        val device = "${Build.MANUFACTURER} ${Build.MODEL}"
        val android = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        return buildString {
            appendLine("# $version")
            appendLine("# $device")
            appendLine("# $android")
            appendLine()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
        inflater.inflate(R.menu.logging_menu, menu)
        super.onCreateOptionsMenu(menu, inflater)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_clear_log -> loggingViewModel.clear()
            R.id.action_save_log -> if (requestWritePermission()) {
                performSaveToDownloads()
            }
            R.id.action_share_log -> shareLog()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun shareLog() {
        viewLifecycleOwner.lifecycleScope.launch {
            val shareFile = loggingViewModel.buildShareFile()
            val intent = Intent(Intent.ACTION_SEND).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(
                    Intent.EXTRA_STREAM,
                    FileProvider.getUriForFile(
                        requireContext(),
                        "${requireContext().packageName}.provider",
                        shareFile,
                    ),
                )
                type = "text/plain"
            }
            startActivity(
                Intent.createChooser(
                    intent,
                    getString(R.string.abc_shareactionprovider_share_with),
                ),
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_PERMISSION) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                performSaveToDownloads()
            } else {
                (requireActivity() as CommonActivity).showSnackbarMessage(
                    getString(R.string.error_logging_save_report),
                )
            }
        }
    }

    private fun performSaveToDownloads() {
        val contentResolver = requireContext().applicationContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch {
            loggingViewModel.saveToDownloads(contentResolver)
                .onFailure {
                    Timber.e(it)
                    (requireActivity() as CommonActivity).showSnackbarMessage(
                        getString(R.string.error_logging_save_report),
                    )
                }
                .onSuccess {
                    (requireActivity() as CommonActivity).showSnackbarMessage(
                        "${getString(R.string.text_post_information)}: ${getString(R.string.bug_report_saved)}",
                    )
                }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!loggingViewModel.isLogLoadComplete) {
            loggingViewModel.load()
        }
    }

    private fun requestWritePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        if (ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        requestPermissions(
            arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            REQUEST_PERMISSION,
        )
        return false
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    /** Saved-state and logging destination helpers. */
    companion object {
        private const val REQUEST_PERMISSION = 102
    }
}

@Composable
private fun LogLoadingPlaceholder() {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(8) { index ->
            Box(
                Modifier
                    .fillMaxWidth(if (index % 4 == 0) 0.56f else 0.92f)
                    .height(14.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.extraSmall),
            )
        }
    }
}

private fun LogFilter.labelResource(): Int = when (this) {
    LogFilter.All -> R.string.log_filter_all
    LogFilter.Error -> R.string.log_filter_error
    LogFilter.Warning -> R.string.log_filter_warning
    LogFilter.Info -> R.string.log_filter_info
    LogFilter.Debug -> R.string.log_filter_debug
}
