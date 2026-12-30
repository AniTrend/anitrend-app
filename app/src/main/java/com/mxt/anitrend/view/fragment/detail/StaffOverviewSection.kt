package com.mxt.anitrend.view.fragment.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mxt.anitrend.R
import com.mxt.anitrend.model.entity.base.StaffBase
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.format.EnumLabels
import com.mxt.anitrend.ui.image.AniTrendImage
import com.mxt.anitrend.ui.markdown.MarkdownText
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState
import io.noties.markwon.Markwon

/** View-only Compose content for the staff overview tab. */
class StaffOverviewSection(
    private val onRetry: () -> Unit,
    private val markwon: Markwon,
    private val onImagePreview: (String?, Int) -> Unit,
) {
    private sealed interface State {
        data object Loading : State
        data class Content(val staff: StaffBase) : State
        data class Error(val message: String) : State
    }

    private var state by mutableStateOf<State>(State.Loading)
    private var composeView: ComposeView? = null

    /** Creates the section's Compose content view. */
    fun createView(inflater: LayoutInflater, container: ViewGroup?): View {
        val root = ComposeView(container?.context ?: inflater.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        root.setContent {
            AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
                when (val current = state) {
                    State.Loading -> StaffOverviewLoading()
                    is State.Error -> ErrorState(
                        message = current.message,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxSize(),
                    )
                    is State.Content -> StaffOverviewContent(
                        staff = current.staff,
                        markwon = markwon,
                        onImagePreview = onImagePreview,
                    )
                }
            }
        }
        composeView = root
        return root
    }

    /** Shows a geometry-matched initial placeholder. */
    fun renderLoading() {
        state = State.Loading
    }

    /** Renders [staff] in the overview. */
    fun render(staff: StaffBase) {
        state = State.Content(staff)
    }

    /** Shows [message] and exposes the route owner's retry action. */
    fun renderError(message: String) {
        state = State.Error(message)
    }

    /** Releases the Compose content and any retained model. */
    fun destroyView() {
        composeView?.disposeComposition()
        composeView = null
        state = State.Loading
    }
}

@Composable
private fun StaffOverviewLoading() {
    LoadingState(
        modifier = Modifier.fillMaxSize(),
        placeholder = {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Surface(
                            modifier = Modifier.size(width = 104.dp, height = 148.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {}
                        Spacer(Modifier.size(16.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.fillMaxWidth(0.86f).height(24.dp)) {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {}
                            }
                            Box(Modifier.fillMaxWidth(0.62f).height(16.dp)) {
                                Surface(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {}
                            }
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().height(144.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {}
            }
        },
    )
}

@Composable
private fun StaffOverviewContent(
    staff: StaffBase,
    markwon: Markwon,
    onImagePreview: (String?, Int) -> Unit,
) {
    val nestedScrollInterop = rememberNestedScrollInteropConnection()
    val languageLabel = EnumLabels.staffLanguage(staff.language)?.let { stringResource(it) }
    val originalName = staff.name?.original?.takeIf(String::isNotBlank)
    val alternatives = staff.name?.alternativeFormatted?.takeIf(String::isNotBlank)
    val description = staff.description?.takeIf(String::isNotBlank)

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .nestedScroll(nestedScrollInterop)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    AniTrendImage(
                        model = staff.image?.extraLarge ?: staff.image?.large,
                        contentDescription = stringResource(R.string.staff_image_description),
                        modifier = Modifier
                            .size(width = 104.dp, height = 148.dp)
                            .clickable(
                                role = Role.Button,
                                onClick = {
                                    onImagePreview(
                                        staff.image?.large,
                                        R.string.image_preview_error_staff_image,
                                    )
                                },
                            ),
                    )
                }
                Spacer(Modifier.size(16.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = staff.name?.fullName.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    originalName?.let { original ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.title_native_name),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SelectionContainer {
                                Text(
                                    text = original,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    languageLabel?.let { language ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.title_language),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SelectionContainer {
                                Text(
                                    text = language,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (alternatives != null || description != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    alternatives?.let {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.title_alternative_names),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            MarkdownText(markdown = it, markwon = markwon, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    description?.let {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.title_summary),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            MarkdownText(markdown = it, markwon = markwon, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        } else {
            EmptyState(
                title = stringResource(R.string.title_summary),
                message = stringResource(R.string.layout_empty_response),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
