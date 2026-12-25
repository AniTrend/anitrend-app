package com.mxt.anitrend.ui.media

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendTheme
import com.mxt.anitrend.ui.state.EmptyState
import com.mxt.anitrend.ui.state.ErrorState
import com.mxt.anitrend.ui.state.LoadingState

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 5f
private const val BUTTON_ZOOM_FACTOR = 1.5f

private enum class ImageLoadState {
    Loading,
    Loaded,
    Failed,
}

@Composable
internal fun ImagePreviewContent(
    imageUrl: String?,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onOpenOriginal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MediaImageViewer(
        model = imageUrl,
        title = stringResource(R.string.image_preview_title),
        contentDescription = stringResource(R.string.image_preview_title),
        closeIcon = R.drawable.ic_arrow_back_white_24dp,
        toggleToolbarOnImageTap = true,
        onClose = onClose,
        modifier = modifier,
        toolbarActions = {
            if (!imageUrl.isNullOrEmpty()) {
                ViewerAction(
                    iconResource = R.drawable.ic_cloud_download_white_24dp,
                    label = stringResource(R.string.image_preview_download),
                    onClick = onDownload,
                )
                ViewerAction(
                    iconResource = R.drawable.ic_share_white_24dp,
                    label = stringResource(R.string.image_preview_share),
                    onClick = onShare,
                )
                ViewerAction(
                    iconResource = R.drawable.ic_link_white_24dp,
                    label = stringResource(R.string.image_preview_link),
                    onClick = onOpenOriginal,
                )
            }
        },
    )
}

@Composable
internal fun GiphyPreviewContent(
    imageUrl: String?,
    isLightTheme: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MediaImageViewer(
        model = imageUrl,
        title = stringResource(R.string.title_giphy_preview),
        contentDescription = stringResource(R.string.title_giphy_preview),
        closeIcon = R.drawable.ic_close_grey_600_24dp,
        toggleToolbarOnImageTap = false,
        onClose = onClose,
        modifier = modifier,
        footerContent = {
            GiphyCredit(isLightTheme = isLightTheme)
        },
    )
}

@Composable
private fun MediaImageViewer(
    model: Any?,
    title: String,
    contentDescription: String,
    closeIcon: Int,
    toggleToolbarOnImageTap: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    toolbarActions: @Composable RowScope.() -> Unit = {},
    footerContent: @Composable BoxScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val previewPainter = if (LocalInspectionMode.current && model is Int) painterResource(model) else null
    val isPreviewFixture = previewPainter != null
    var retryCount by remember(model) { mutableIntStateOf(0) }
    val request = remember(context, model, retryCount, isPreviewFixture) {
        if (model == null || isPreviewFixture) null else ImageRequest.Builder(context).data(model).crossfade(350).build()
    }
    var loadState by remember(model, isPreviewFixture) {
        mutableStateOf(if (isPreviewFixture) ImageLoadState.Loaded else ImageLoadState.Loading)
    }
    var imageSize by remember(model, isPreviewFixture) {
        mutableStateOf(previewPainter?.intrinsicSize ?: Size.Unspecified)
    }
    var viewportSize by remember(model) { mutableStateOf(IntSize.Zero) }
    var imageScale by rememberSaveable(model) { mutableFloatStateOf(MIN_ZOOM) }
    var imageOffsetX by rememberSaveable(model) { mutableFloatStateOf(0f) }
    var imageOffsetY by rememberSaveable(model) { mutableFloatStateOf(0f) }
    var toolbarVisible by rememberSaveable(model) { mutableStateOf(true) }
    val density = LocalDensity.current
    val panStep = with(density) { 48.dp.toPx() }

    fun updatePan(offset: Offset) {
        val bounded = boundTranslation(offset, imageScale, imageSize, viewportSize)
        imageOffsetX = bounded.x
        imageOffsetY = bounded.y
    }

    fun zoomAt(point: Offset, requestedScale: Float) {
        val oldScale = imageScale
        val newScale = requestedScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (newScale == oldScale) return
        val centerOffset = Offset(
            point.x - viewportSize.width / 2f,
            point.y - viewportSize.height / 2f,
        )
        val scaleRatio = newScale / oldScale
        val anchoredOffset = centerOffset - (centerOffset - Offset(imageOffsetX, imageOffsetY)) * scaleRatio
        imageScale = newScale
        updatePan(anchoredOffset)
    }

    fun zoomIn() = zoomAt(
        point = Offset(viewportSize.width / 2f, viewportSize.height / 2f),
        requestedScale = imageScale * BUTTON_ZOOM_FACTOR,
    )

    fun zoomOut() = zoomAt(
        point = Offset(viewportSize.width / 2f, viewportSize.height / 2f),
        requestedScale = imageScale / BUTTON_ZOOM_FACTOR,
    )

    fun panBy(dx: Float, dy: Float) = updatePan(Offset(imageOffsetX + dx, imageOffsetY + dy))

    LaunchedEffect(imageScale, imageSize, viewportSize) {
        updatePan(Offset(imageOffsetX, imageOffsetY))
    }

    val zoomInLabel = stringResource(R.string.action_media_viewer_zoom_in)
    val zoomOutLabel = stringResource(R.string.action_media_viewer_zoom_out)
    val panLeftLabel = stringResource(R.string.action_media_viewer_pan_left)
    val panRightLabel = stringResource(R.string.action_media_viewer_pan_right)
    val panUpLabel = stringResource(R.string.action_media_viewer_pan_up)
    val panDownLabel = stringResource(R.string.action_media_viewer_pan_down)
    val closeLabel = stringResource(R.string.Close)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .clipToBounds()
            .onSizeChanged { viewportSize = it },
    ) {
        if (model == null) {
            EmptyState(
                title = stringResource(R.string.title_preview_unavailable),
                message = stringResource(R.string.layout_empty_response),
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            val imageModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = imageScale
                    scaleY = imageScale
                    translationX = imageOffsetX
                    translationY = imageOffsetY
                }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(model, toggleToolbarOnImageTap) {
                        detectTapGestures(
                            onTap = {
                                if (toggleToolbarOnImageTap) toolbarVisible = !toolbarVisible
                            },
                            onDoubleTap = { point ->
                                zoomAt(point, if (imageScale <= 1.05f) 2f else MIN_ZOOM)
                            },
                        )
                    }
                    .pointerInput(model) {
                        detectTransformGestures { centroid, pan, zoomChange, _ ->
                            val oldScale = imageScale
                            val newScale = (oldScale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            val centerOffset = Offset(
                                centroid.x - viewportSize.width / 2f,
                                centroid.y - viewportSize.height / 2f,
                            )
                            val scaleRatio = newScale / oldScale
                            val anchoredOffset = centerOffset - (centerOffset - Offset(imageOffsetX, imageOffsetY)) * scaleRatio + pan
                            imageScale = newScale
                            updatePan(anchoredOffset)
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyUp) {
                            false
                        } else {
                            when (event.nativeKeyEvent.keyCode) {
                                AndroidKeyEvent.KEYCODE_PLUS,
                                AndroidKeyEvent.KEYCODE_EQUALS,
                                -> {
                                    zoomIn()
                                    true
                                }
                                AndroidKeyEvent.KEYCODE_MINUS -> {
                                    zoomOut()
                                    true
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                                    panBy(panStep, 0f)
                                    true
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    panBy(-panStep, 0f)
                                    true
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                    panBy(0f, panStep)
                                    true
                                }
                                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                    panBy(0f, -panStep)
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                    .focusable(enabled = loadState == ImageLoadState.Loaded)
                    .semantics {
                        if (loadState == ImageLoadState.Loaded) {
                            this.contentDescription = contentDescription
                            role = Role.Image
                            customActions = listOf(
                                CustomAccessibilityAction(zoomInLabel) {
                                    zoomIn()
                                    true
                                },
                                CustomAccessibilityAction(zoomOutLabel) {
                                    zoomOut()
                                    true
                                },
                                CustomAccessibilityAction(panLeftLabel) {
                                    panBy(panStep, 0f)
                                    true
                                },
                                CustomAccessibilityAction(panRightLabel) {
                                    panBy(-panStep, 0f)
                                    true
                                },
                                CustomAccessibilityAction(panUpLabel) {
                                    panBy(0f, panStep)
                                    true
                                },
                                CustomAccessibilityAction(panDownLabel) {
                                    panBy(0f, -panStep)
                                    true
                                },
                            )
                        }
                    },
            ) {
                if (previewPainter != null) {
                    Image(
                        painter = previewPainter,
                        contentDescription = null,
                        modifier = imageModifier,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.Center,
                    )
                } else {
                    key(retryCount) {
                        AsyncImage(
                            model = request,
                            contentDescription = null,
                            modifier = imageModifier,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center,
                            onLoading = { loadState = ImageLoadState.Loading },
                            onSuccess = {
                                imageSize = it.painter.intrinsicSize
                                loadState = ImageLoadState.Loaded
                            },
                            onError = { loadState = ImageLoadState.Failed },
                        )
                    }
                }
            }

            when (loadState) {
                ImageLoadState.Loading -> LoadingState(
                    modifier = Modifier.align(Alignment.Center),
                    placeholder = {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    },
                )
                ImageLoadState.Failed -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.title_preview_unavailable),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    ErrorState(
                        message = stringResource(R.string.text_unknown_error),
                        onRetry = {
                            retryCount++
                            loadState = ImageLoadState.Loading
                        },
                    )
                }
                ImageLoadState.Loaded -> Unit
            }
        }
        AnimatedVisibility(
            visible = toolbarVisible,
            enter = fadeIn(animationSpec = tween(500)),
            exit = fadeOut(animationSpec = tween(500)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(
                        painter = painterResource(closeIcon),
                        contentDescription = closeLabel,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                toolbarActions()
            }
        }

        if (model != null && loadState == ImageLoadState.Loaded) {
            AnimatedVisibility(
                visible = toolbarVisible,
                enter = fadeIn(animationSpec = tween(500)),
                exit = fadeOut(animationSpec = tween(500)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(16.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        ZoomButton(label = zoomInLabel, enabled = imageScale < MAX_ZOOM, symbol = "+", onClick = ::zoomIn)
                        ZoomButton(label = zoomOutLabel, enabled = imageScale > MIN_ZOOM, symbol = "−", onClick = ::zoomOut)
                    }
                }
            }
        }

        footerContent()
    }
}

@Composable
private fun ViewerAction(
    iconResource: Int,
    label: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(
            painter = painterResource(iconResource),
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ZoomButton(
    label: String,
    enabled: Boolean,
    symbol: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Text(
            text = symbol,
            modifier = Modifier.semantics { contentDescription = label },
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun BoxScope.GiphyCredit(isLightTheme: Boolean) {
    Surface(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Image(
            painter = painterResource(
                if (isLightTheme) R.drawable.powered_by_giphy_dark else R.drawable.powered_by_giphy_light,
            ),
            contentDescription = stringResource(R.string.title_giphy_preview),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).height(34.dp),
            contentScale = ContentScale.Fit,
        )
    }
}

private fun boundTranslation(
    translation: Offset,
    scale: Float,
    imageSize: Size,
    viewportSize: IntSize,
): Offset {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || !imageSize.isSpecified || imageSize.isEmpty()) {
        return translation
    }
    val viewport = Size(viewportSize.width.toFloat(), viewportSize.height.toFloat())
    val fit = ContentScale.Fit.computeScaleFactor(imageSize, viewport)
    val maximumX = ((imageSize.width * fit.scaleX * scale - viewport.width) / 2f).coerceAtLeast(0f)
    val maximumY = ((imageSize.height * fit.scaleY * scale - viewport.height) / 2f).coerceAtLeast(0f)
    return Offset(
        x = translation.x.coerceIn(-maximumX, maximumX),
        y = translation.y.coerceIn(-maximumY, maximumY),
    )
}

@Preview(name = "Media viewer · Light", showBackground = true)
@Composable
private fun MediaImageViewerLightPreview() {
    MediaImageViewerPreview(theme = "light")
}

@Preview(name = "Media viewer · Dark", showBackground = true)
@Composable
private fun MediaImageViewerDarkPreview() {
    MediaImageViewerPreview(theme = "dark")
}

@Preview(name = "Media viewer · Black", showBackground = true)
@Composable
private fun MediaImageViewerBlackPreview() {
    MediaImageViewerPreview(theme = "black")
}

@Preview(name = "Giphy preview · Light", showBackground = true)
@Composable
private fun GiphyMediaImageViewerLightPreview() {
    GiphyMediaImageViewerPreview(theme = "light", isLightTheme = true)
}

@Preview(name = "Giphy preview · Dark", showBackground = true)
@Composable
private fun GiphyMediaImageViewerDarkPreview() {
    GiphyMediaImageViewerPreview(theme = "dark", isLightTheme = false)
}

@Preview(name = "Giphy preview · Black", showBackground = true)
@Composable
private fun GiphyMediaImageViewerBlackPreview() {
    GiphyMediaImageViewerPreview(theme = "black", isLightTheme = false)
}

@Composable
private fun GiphyMediaImageViewerPreview(theme: String, isLightTheme: Boolean) {
    AniTrendTheme(theme = theme) {
        MediaImageViewer(
            model = R.drawable.reg_bg,
            title = stringResource(R.string.title_giphy_preview),
            contentDescription = stringResource(R.string.title_giphy_preview),
            closeIcon = R.drawable.ic_close_grey_600_24dp,
            toggleToolbarOnImageTap = false,
            onClose = {},
            footerContent = {
                GiphyCredit(isLightTheme = isLightTheme)
            },
        )
    }
}

@Composable
private fun MediaImageViewerPreview(theme: String) {
    AniTrendTheme(theme = theme) {
        MediaImageViewer(
            model = R.drawable.reg_bg,
            title = stringResource(R.string.image_preview_title),
            contentDescription = stringResource(R.string.image_preview_title),
            closeIcon = R.drawable.ic_arrow_back_white_24dp,
            toggleToolbarOnImageTap = true,
            onClose = {},
            toolbarActions = {
                ViewerAction(
                    iconResource = R.drawable.ic_cloud_download_white_24dp,
                    label = stringResource(R.string.image_preview_download),
                    onClick = {},
                )
                ViewerAction(
                    iconResource = R.drawable.ic_share_white_24dp,
                    label = stringResource(R.string.image_preview_share),
                    onClick = {},
                )
            },
        )
    }
}
