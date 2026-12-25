package com.mxt.anitrend.ui.dialog

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.mxt.anitrend.R
import com.mxt.anitrend.ui.designsystem.AniTrendLayout
import com.mxt.anitrend.ui.designsystem.AniTrendTheme

/** Owns one Compose dialog composition attached to the activity content lifecycle. */
internal class ComposeDialogHandle internal constructor(
    private val removeContent: () -> Unit,
) {
    private var dismissed = false

    fun dismiss() {
        if (dismissed) return
        dismissed = true
        removeContent()
    }
}

/** Attaches Compose dialog content to the activity root and returns its dismissal handle. */
internal fun showComposeDialog(
    activity: FragmentActivity,
    content: @Composable (onDismissRequest: () -> Unit) -> Unit,
): ComposeDialogHandle {
    check(!activity.isFinishing && !activity.isDestroyed) { "Cannot show a dialog for a destroyed Activity" }
    val root = requireNotNull(activity.findViewById<ViewGroup>(android.R.id.content)) {
        "Activity content must be installed before showing a dialog"
    }
    val composeView = ComposeView(activity).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }
    val handle = ComposeDialogHandle(
        removeContent = {
            (composeView.parent as? ViewGroup)?.removeView(composeView)
            composeView.disposeComposition()
        },
    )
    composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit

        override fun onViewDetachedFromWindow(view: View) {
            handle.dismiss()
        }
    })
    composeView.setContent {
        AniTrendTheme(theme = com.mxt.anitrend.ui.preferences.observedUiPreferences().theme) {
            content(handle::dismiss)
        }
    }
    root.addView(composeView, ViewGroup.LayoutParams(0, 0))
    return handle
}

/** Resolves the route Activity from a Fragment's themed Context wrapper. */
internal fun Context.fragmentActivity(): FragmentActivity {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is FragmentActivity) return context
        val base = context.baseContext
        if (base === context) break
        context = base
    }
    error("Compose dialogs require a FragmentActivity-backed Context")
}

@Composable
internal fun ComposeSheetScaffold(
    title: String?,
    onClose: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    footer: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .nestedScroll(rememberNestedScrollInteropConnection())
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = AniTrendLayout.compactSpacing),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            if (!title.isNullOrBlank()) {
                androidx.compose.material3.Text(
                    text = title,
                    modifier = androidx.compose.ui.Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                androidx.compose.foundation.layout.Spacer(
                    modifier = androidx.compose.ui.Modifier.weight(1f),
                )
            }
            androidx.compose.material3.IconButton(onClick = onClose) {
                androidx.compose.material3.Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_close_grey_600_24dp),
                    contentDescription = androidx.compose.ui.res.stringResource(R.string.Close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        content()
        footer()
    }
}
