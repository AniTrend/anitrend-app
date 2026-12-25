package com.mxt.anitrend.ui.settings

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

/** Creates one lifecycle-owned Compose root for a settings Fragment destination. */
internal fun settingsComposeView(
    context: Context,
    content: @Composable () -> Unit,
): ComposeView = ComposeView(context).apply {
    id = View.generateViewId()
    layoutParams =
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent(content)
}
