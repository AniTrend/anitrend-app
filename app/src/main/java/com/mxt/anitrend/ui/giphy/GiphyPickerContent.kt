package com.mxt.anitrend.ui.giphy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.giphy.Giphy
import com.mxt.anitrend.viewmodel.GiphyViewModel

@Composable
internal fun GiphyPickerContent(
    title: String,
    state: GiphyViewModel.UiState,
    showTip: Boolean,
    onSelect: (Giphy) -> Unit,
    onPreview: (Giphy) -> Unit,
    onLoadMore: () -> Unit,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onDismissTip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val loadingDescription = stringResource(R.string.Loading)
    val closeDescription = stringResource(R.string.Close)
    val nestedScrollInterop = rememberNestedScrollInteropConnection()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .nestedScroll(nestedScrollInterop),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = closeDescription
                },
            ) {
                Text("×", style = MaterialTheme.typography.titleLarge)
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.action_search)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            trailingIcon = {
                TextButton(
                    onClick = { onSearch(query) },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_search))
                }
            },
        )

        if (showTip) {
            Snackbar(
                action = {
                    TextButton(
                        onClick = onDismissTip,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.Close))
                    }
                },
            ) {
                Column {
                    Text(stringResource(R.string.title_new_feature), style = MaterialTheme.typography.labelLarge)
                    Text(stringResource(R.string.text_giphy_feature), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        when (val current = state) {
            GiphyViewModel.UiState.Loading -> Box(
                modifier = Modifier.fillMaxSize().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp).semantics { contentDescription = loadingDescription },
                )
            }
            is GiphyViewModel.UiState.Error -> Column(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(current.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry, modifier = Modifier.padding(top = 12.dp).sizeIn(minHeight = 48.dp)) {
                    Text(stringResource(R.string.try_again))
                }
            }
            is GiphyViewModel.UiState.Success -> {
                current.refreshError?.let { error ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = error,
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Text(stringResource(R.string.try_again))
                        }
                    }
                }
                if (current.isRefreshing) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (current.container.data.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.layout_empty_response))
                        TextButton(onClick = onRetry, modifier = Modifier.sizeIn(minHeight = 48.dp)) {
                            Text(stringResource(R.string.try_again))
                        }
                    }
                } else {
                    GiphyGrid(
                        items = current.container.data,
                        modifier = Modifier.weight(1f),
                        listState = rememberLazyGridState(),
                        onSelect = onSelect,
                        onPreview = onPreview,
                        onLoadMore = onLoadMore,
                        onRetryAppend = onRetry,
                        isLoadingMore = current.isLoadingMore,
                        appendError = current.appendError,
                    )
                }
            }
        }
    }
}
